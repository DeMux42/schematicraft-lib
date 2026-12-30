package com.schematicraft.lib.core;

import com.schematicraft.api.SchematiCraftAPI;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class ScreenshotAdderCheck {
    private static final Checks CHECKS = new Checks("ScreenshotAdderCheck");
    private static final Path ONE = Path.of("1.png");
    private static final Path TWO = Path.of("2.png");

    private static final class World implements ScreenshotAdder.Host, AccountSession.Store {
        private final AccountSession account = new AccountSession(this);
        private final ScreenshotAdder adder =
                new ScreenshotAdder(this, account, Runnable::run);
        private final List<String> sent = new ArrayList<>();
        private final List<CompletableFuture<Integer>> answers = new ArrayList<>();
        private final List<String> shown = new ArrayList<>();
        private int opened;
        private boolean refusesToStart;

        private CameraSession.Destination camera(String build) {
            return adder.batchFor(build, () -> opened++);
        }

        private void fail(int request) {
            answers.get(request).completeExceptionally(new SocketTimeoutException());
        }

        @Override public CompletableFuture<Integer> send(String build, List<Path> screenshots) {
            if (refusesToStart) throw new IllegalStateException("not started");
            sent.add(build + " " + screenshots);
            answers.add(new CompletableFuture<>());
            return answers.getLast();
        }
        @Override public void added(int count, boolean someWereLost) {
            shown.add("added " + count + (someWereLost ? ", some lost" : ""));
        }
        @Override public void failed(Throwable failure, boolean canRetry) {
            shown.add(canRetry ? "failed" : "refused");
        }
        @Override public void allWereLost() { shown.add("all lost"); }
        @Override public String key() { return "a"; }
        @Override public void save(String key) { }
        @Override public void forgetAccountData() { adder.clear(); }
    }

    public static void main(String[] args) {
        waitsForPendingSaves();
        sendsNothingWithoutPictures();
        reportsLostPictures();
        resendsOnlyWhenAsked();
        keepsOnlyWhatMayStillPass();
        keepsEachBuildsPicturesApart();
        staysWithTheAccount();
        CHECKS.finish();
    }

    private static CameraSession.Destination shoot(World world, String build, Path shot) {
        CameraSession.Destination camera = world.camera(build);
        camera.saving();
        camera.saved(shot);
        return camera;
    }

    private static void waitsForPendingSaves() {
        World world = new World();
        CameraSession.Destination camera = world.camera("a");
        camera.saving();
        camera.saving();
        CHECKS.eq("pending pictures count", 2, camera.count());
        camera.saved(ONE);
        CHECKS.eq("nothing is sent while the camera is open", List.of(), world.sent);
        camera.finished();
        CHECKS.eq("the library opens at once", 1, world.opened);
        CHECKS.eq("nothing is sent before the last save", List.of(), world.sent);
        camera.saved(TWO);
        CHECKS.eq("all pictures are sent once", List.of("a [1.png, 2.png]"), world.sent);
        world.answers.get(0).complete(2);
        CHECKS.eq("the result is shown", List.of("added 2"), world.shown);

        World interrupted = new World();
        shoot(interrupted, "a", ONE).interrupted();
        CHECKS.eq("an interrupted camera still sends", List.of("a [1.png]"), interrupted.sent);
        CHECKS.eq("an interrupted camera opens nothing", 0, interrupted.opened);
    }

    private static void sendsNothingWithoutPictures() {
        World world = new World();
        world.camera("a").finished();
        CHECKS.eq("no pictures, no request", List.of(), world.sent);
        CHECKS.eq("no pictures, no message", List.of(), world.shown);
    }

    private static void reportsLostPictures() {
        World world = new World();
        CameraSession.Destination camera = world.camera("a");
        camera.saving();
        camera.saving();
        camera.finished();
        camera.lost(false);
        camera.saved(ONE);
        world.answers.get(0).complete(1);
        CHECKS.eq("a lost picture is said", List.of("added 1, some lost"), world.shown);

        World empty = new World();
        CameraSession.Destination none = empty.camera("a");
        none.saving();
        none.finished();
        none.lost(false);
        CHECKS.eq("losing every picture is said", List.of("all lost"), empty.shown);
        CHECKS.eq("losing every picture sends nothing", List.of(), empty.sent);

        World told = new World();
        CameraSession.Destination seen = told.camera("a");
        seen.saving();
        seen.lost(true);
        seen.finished();
        CHECKS.eq("a loss shown by the camera is not repeated", List.of(), told.shown);
    }

    private static void resendsOnlyWhenAsked() {
        World world = new World();
        shoot(world, "a", ONE).finished();
        CHECKS.eq("nothing to retry while sending", false, world.adder.hasFailed());
        world.adder.retry();
        CHECKS.eq("a retry while sending sends nothing", 1, world.sent.size());
        world.fail(0);
        CHECKS.eq("a failure is not resent by itself", 1, world.sent.size());
        CHECKS.eq("a failure can be retried", true, world.adder.hasFailed());
        world.adder.retry();
        world.adder.retry();
        CHECKS.eq("two presses resend the same pictures once",
                List.of("a [1.png]", "a [1.png]"), world.sent);
        world.answers.get(1).complete(1);
        CHECKS.eq("nothing is left to retry", false, world.adder.hasFailed());
        CHECKS.eq("both results are shown", List.of("failed", "added 1"), world.shown);

        World broken = new World();
        broken.refusesToStart = true;
        shoot(broken, "a", ONE).finished();
        CHECKS.eq("a request that cannot start is said once", List.of("refused"), broken.shown);
        CHECKS.eq("and is not kept", false, broken.adder.hasFailed());
    }

    private static void keepsOnlyWhatMayStillPass() {
        keeps(true, "no connection", new IOException("unreachable"));
        keeps(true, "a timeout", new SocketTimeoutException());
        keeps(true, "429", new SchematiCraftAPI.RateLimitException("slow down", 10));
        for (int status : new int[] {500, 503}) keeps(true, "" + status, answer(status));
        for (int status : new int[] {400, 401, 403, 404, 413, 415}) {
            keeps(false, "" + status, answer(status));
        }
        keeps(false, "an unreadable picture",
                new IllegalStateException("unreadable", new IOException("bad file")));
        keeps(false, "a missing picture", new NoSuchFileException("1.png"));
    }

    private static Exception answer(int status) {
        return new SchematiCraftAPI.APIException("HTTP " + status, "", status);
    }

    private static void keeps(boolean kept, String what, Exception failure) {
        World world = new World();
        shoot(world, "a", ONE).finished();
        world.answers.get(0).completeExceptionally(new RuntimeException(failure));
        CHECKS.eq(what + " keeps the pictures", kept, world.adder.hasFailed());
        CHECKS.eq(what + " is said once", List.of(kept ? "failed" : "refused"), world.shown);
        world.adder.retry();
        CHECKS.eq(what + " is sent again on Retry", kept ? 2 : 1, world.sent.size());
    }

    private static void keepsEachBuildsPicturesApart() {
        World world = new World();
        shoot(world, "a", ONE).finished();
        shoot(world, "b", TWO).finished();
        world.fail(0);
        world.fail(1);
        world.adder.retry();
        CHECKS.eq("each picture goes back to its own build",
                List.of("a [1.png]", "b [2.png]", "a [1.png]", "b [2.png]"), world.sent);
    }

    private static void staysWithTheAccount() {
        World leaving = new World();
        CameraSession.Destination camera = leaving.camera("a");
        camera.saving();
        leaving.account.end();
        camera.interrupted();
        camera.saved(ONE);
        CHECKS.eq("another account never sends them", List.of(), leaving.sent);

        World waiting = new World();
        shoot(waiting, "a", ONE).finished();
        waiting.account.end();
        waiting.fail(0);
        CHECKS.eq("a late failure is not kept", false, waiting.adder.hasFailed());
        CHECKS.eq("a late failure is not shown", List.of(), waiting.shown);

        World failed = new World();
        shoot(failed, "a", ONE).finished();
        failed.fail(0);
        failed.account.end();
        failed.adder.retry();
        CHECKS.eq("another account cannot retry", 1, failed.sent.size());
    }
}
