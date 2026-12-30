package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.AccountSession;
import com.schematicraft.lib.core.ApiFailure;
import com.schematicraft.lib.core.Checks;
import com.schematicraft.lib.core.IngameDownload;
import com.schematicraft.lib.core.PaletteEntry;
import com.schematicraft.lib.core.PaletteFetch;
import com.schematicraft.lib.core.ScrollBody;
import com.schematicraft.lib.core.TempFiles;

import java.net.ConnectException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;

public final class GuardedLoadCheck {
    private static final Checks CHECKS = new Checks("GuardedLoadCheck");
    private static final int HARD_LIMIT = 500_000;
    private static final int BOX_LIMIT = 512_000;
    private static final IngameDownload.Payload PAYLOAD =
            new IngameDownload.Payload("d1", new byte[] {1});
    private static final IngameDownload.Loss LOSS =
            new IngameDownload.Loss(List.of("entities"), List.of("Armor stands stay behind."));

    private record Sent(String schematicId, String paletteId, boolean confirm) {}

    private static final class Bench
            implements GuardedLoad.Host<IngameDownload.Payload, String> {
        private final AccountSession account = new AccountSession(new AccountSession.Store() {
            @Override public String key() { return "sk_test_a"; }
            @Override public void save(String key) { }
            @Override public void forgetAccountData() { }
        });
        private final Queue<Runnable> clientThread = new ArrayDeque<>();
        private final GuardedLoad<IngameDownload.Payload, String> load =
                new GuardedLoad<>(this, account, clientThread::add);
        private final List<Sent> sent = new ArrayList<>();
        private final List<CompletableFuture<IngameDownload.Payload>> answers = new ArrayList<>();
        private final List<String> dispatched = new ArrayList<>();
        private final List<CompletableFuture<String>> placing = new ArrayList<>();
        private final List<BooleanSupplier> wanted = new ArrayList<>();
        private final List<String> placed = new ArrayList<>();
        private boolean placesSlowly;
        private final List<String> events = new ArrayList<>();
        private String blocker;
        private Runnable loadAnyway;

        @Override public String blocker() { return blocker; }
        @Override public LoadLimits limits() { 
            return new LoadLimits(100_000, HARD_LIMIT,
                    BOX_LIMIT * LoadLimits.BYTES_PER_CELL, 8);
        }
        @Override public String targetName() { return "Table"; }
        @Override public CompletableFuture<IngameDownload.Payload> download(
                GuardedLoad.Request request, boolean confirm) {
            sent.add(new Sent(request.schematicId(), request.paletteId(), confirm));
            answers.add(new CompletableFuture<>());
            return answers.get(answers.size() - 1);
        }
        @Override public void started() { events.add("started"); }
        @Override public void stopped() { events.add("stopped"); }
        @Override public void refused(String reason) { events.add(reason); }
        @Override public void failed(Throwable failure) { events.add("failed"); }
        @Override public void losesContent(IngameDownload.Loss loss, Runnable retry) {
            events.add("asked");
            loadAnyway = retry;
            load.detach();
        }
        @Override public CompletableFuture<String> place(GuardedLoad.Request request,
                IngameDownload.Payload download, BooleanSupplier stillWanted) {
            dispatched.add(request.schematicId() + "/" + request.paletteId());
            wanted.add(stillWanted);
            placing.add(placesSlowly ? new CompletableFuture<>()
                    : CompletableFuture.completedFuture("written"));
            return placing.get(placing.size() - 1);
        }
        @Override public void placed(GuardedLoad.Request request,
                IngameDownload.Payload download, String result) {
            placed.add(result);
        }

        private void start(String paletteId, int blockCount) {
            start(paletteId, blockCount, 0);
        }

        private void start(String paletteId, int blockCount, long boxCells) {
            load.start(new GuardedLoad.Request("s1", "Castle", blockCount, boxCells, paletteId));
        }

        private void answer(int index) {
            answers.get(index).complete(PAYLOAD);
            runClientThread();
        }

        private void fail(int index, Throwable failure) {
            answers.get(index).completeExceptionally(new CompletionException(failure));
            runClientThread();
        }

        private void runClientThread() {
            while (!clientThread.isEmpty()) clientThread.remove().run();
        }
    }

    public static void main(String[] args) {
        for (String paletteId : new String[] {null, "p1"}) {
            knownCountStopsBeforeTheRequest(paletteId);
            knownBoxStopsBeforeTheRequest(paletteId);
            blockedTargetSendsNothing(paletteId);
            repeatedActivationLoadsOnce(paletteId);
            leavingDropsTheAnswer(paletteId);
            anAccountChangeDropsTheAnswer(paletteId);
            targetIsCheckedAgainBeforeDispatch(paletteId);
            lossIsAskedOnceAndKeepsTheRequest(paletteId);
            aPlainAnswerNeverWarns(paletteId);
        }
        aLateAnswerCannotEndANewerLoad();
        placingIsPartOfTheLoad();
        leavingWhilePlacingDropsTheResult();
        bytesAreMeasuredBeforeReading();
        temporaryFilesAreAlwaysDeleted();
        offlinePalettesAreNotAnEmptyList();
        oneMappingIsSingular();
        longLossNotesStayAboveTheButtons();
        CHECKS.finish();
    }

    private static void knownCountStopsBeforeTheRequest(String paletteId) {
        Bench bench = new Bench();
        bench.start(paletteId, HARD_LIMIT + 1);
        CHECKS.eq("over the cap sends nothing", List.of(), bench.sent);
        CHECKS.eq("over the cap says why",
                List.of(String.format("Too big for Table: %,d blocks, limit %,d",
                        HARD_LIMIT + 1, HARD_LIMIT)), bench.events);
        bench.start(paletteId, HARD_LIMIT);
        CHECKS.eq("at the cap is asked for", 1, bench.sent.size());
        Bench unknown = new Bench();
        unknown.start(paletteId, 0);
        CHECKS.eq("an unknown count is asked for", 1, unknown.sent.size());
    }

    private static void knownBoxStopsBeforeTheRequest(String paletteId) {
        Bench bench = new Bench();
        bench.start(paletteId, 1_024, 100L * 60 * 100);
        CHECKS.eq("a mostly empty box over the cap sends nothing", List.of(), bench.sent);
        CHECKS.eq("the box says why",
                List.of("Too big for Table: 2.3 MB (limit 2.0 MB)"), bench.events);
        bench.start(paletteId, 1_024, BOX_LIMIT + 1);
        CHECKS.eq("one cell over sends nothing", List.of(), bench.sent);
        bench.start(paletteId, 1_024, BOX_LIMIT);
        CHECKS.eq("a box at the cap is asked for", 1, bench.sent.size());
        CHECKS.eq("without a box limit any box is asked for", null,
                LoadLimits.UNLIMITED.refusal(1_024, Long.MAX_VALUE, "Table"));
    }

    private static void blockedTargetSendsNothing(String paletteId) {
        Bench bench = new Bench();
        bench.blocker = "No target here.";
        bench.start(paletteId, 10);
        CHECKS.eq("no target sends nothing", List.of(), bench.sent);
        CHECKS.eq("no target says why", List.of("No target here."), bench.events);
    }

    private static void repeatedActivationLoadsOnce(String paletteId) {
        Bench bench = new Bench();
        bench.start(paletteId, 10);
        bench.start(paletteId, 10);
        CHECKS.eq("a second activation sends nothing", 1, bench.sent.size());
        CHECKS.eq("the load is running", true, bench.load.isRunning());
        bench.answer(0);
        CHECKS.eq("one dispatch", List.of("s1/" + paletteId), bench.dispatched);
        CHECKS.eq("the load ended", false, bench.load.isRunning());
    }

    private static void leavingDropsTheAnswer(String paletteId) {
        Bench bench = new Bench();
        bench.start(paletteId, 10);
        bench.load.detach();
        bench.answer(0);
        CHECKS.eq("nothing is loaded after leaving", List.of(), bench.dispatched);
        CHECKS.eq("nothing is shown after leaving", List.of("started"), bench.events);
        Bench failing = new Bench();
        failing.start(paletteId, 10);
        failing.load.detach();
        failing.fail(0, new IngameDownload.ConfirmLoss(LOSS));
        CHECKS.eq("a late question is not asked", List.of("started"), failing.events);
    }

    private static void anAccountChangeDropsTheAnswer(String paletteId) {
        Bench bench = new Bench();
        bench.start(paletteId, 10);
        bench.account.end();
        bench.answer(0);
        CHECKS.eq("an old account loads nothing", List.of(), bench.dispatched);
        CHECKS.eq("the wait ends", List.of("started", "stopped"), bench.events);

        Bench asked = new Bench();
        asked.start(paletteId, 10);
        asked.fail(0, new IngameDownload.ConfirmLoss(LOSS));
        asked.account.end();
        asked.loadAnyway.run();
        CHECKS.eq("an old question sends nothing", 1, asked.sent.size());
    }

    private static void targetIsCheckedAgainBeforeDispatch(String paletteId) {
        Bench bench = new Bench();
        bench.start(paletteId, 10);
        bench.blocker = Words.TARGET_CHANGED;
        bench.answer(0);
        CHECKS.eq("a changed target gets nothing", List.of(), bench.dispatched);
        CHECKS.eq("a changed target says so",
                List.of("started", Words.TARGET_CHANGED), bench.events);
    }

    private static void lossIsAskedOnceAndKeepsTheRequest(String paletteId) {
        Bench canceled = new Bench();
        canceled.start(paletteId, 10);
        canceled.fail(0, new IngameDownload.ConfirmLoss(LOSS));
        CHECKS.eq("the loss is asked about", List.of("started", "asked"), canceled.events);
        CHECKS.eq("cancel loads nothing", List.of(), canceled.dispatched);
        CHECKS.eq("cancel sends nothing", 1, canceled.sent.size());

        Bench confirmed = new Bench();
        confirmed.start(paletteId, 10);
        confirmed.fail(0, new IngameDownload.ConfirmLoss(LOSS));
        confirmed.loadAnyway.run();
        confirmed.loadAnyway.run();
        CHECKS.eq("the repeat keeps the palette and stops asking",
                List.of(new Sent("s1", paletteId, true), new Sent("s1", paletteId, false)),
                confirmed.sent);
        confirmed.answer(1);
        CHECKS.eq("the repeat loads", List.of("s1/" + paletteId), confirmed.dispatched);
    }

    private static void aPlainAnswerNeverWarns(String paletteId) {
        Bench bench = new Bench();
        bench.start(paletteId, 10);
        bench.answer(0);
        CHECKS.eq("no report, no question", List.of("started"), bench.events);
        Bench pending = new Bench();
        pending.start(paletteId, 10);
        pending.fail(0, new ApiFailure.HttpStatus(409, "{\"error\":\"ANALYSIS_PENDING\"}"));
        CHECKS.eq("another 409 is a failure", List.of("started", "failed"), pending.events);
    }

    private static void aLateAnswerCannotEndANewerLoad() {
        Bench bench = new Bench();
        bench.start(null, 10);
        bench.load.detach();
        bench.start("p2", 10);
        bench.answer(0);
        CHECKS.eq("the newer load is still running", true, bench.load.isRunning());
        CHECKS.eq("the old answer loads nothing", List.of(), bench.dispatched);
        bench.answer(1);
        CHECKS.eq("the newer load lands", List.of("s1/p2"), bench.dispatched);
    }

    private static Bench placing() {
        Bench bench = new Bench();
        bench.placesSlowly = true;
        bench.start(null, 10);
        bench.answer(0);
        return bench;
    }

    private static void placingIsPartOfTheLoad() {
        Bench bench = placing();
        CHECKS.eq("still running while the file is written", true, bench.load.isRunning());
        CHECKS.eq("the file is wanted", true, bench.wanted.get(0).getAsBoolean());
        bench.start(null, 10);
        CHECKS.eq("no second download meanwhile", 1, bench.sent.size());
        bench.placing.get(0).complete("written");
        CHECKS.eq("nothing is shown off the client thread", List.of(), bench.placed);
        bench.runClientThread();
        CHECKS.eq("the result is shown", List.of("written"), bench.placed);
        CHECKS.eq("the load ended after the write", false, bench.load.isRunning());

        Bench broken = placing();
        broken.placing.get(0).completeExceptionally(new IllegalStateException());
        broken.runClientThread();
        CHECKS.eq("a failed write is a failure", List.of("started", "failed"), broken.events);
        CHECKS.eq("and ends the load", false, broken.load.isRunning());
    }

    private static void leavingWhilePlacingDropsTheResult() {
        Bench left = placing();
        left.load.detach();
        CHECKS.eq("a closed screen wants no file", false, left.wanted.get(0).getAsBoolean());
        left.placing.get(0).complete("written");
        left.runClientThread();
        CHECKS.eq("a closed screen shows nothing", List.of(), left.placed);

        Bench gone = placing();
        gone.account.end();
        CHECKS.eq("a disconnect wants no file", false, gone.wanted.get(0).getAsBoolean());
        gone.placing.get(0).complete("written");
        gone.runClientThread();
        CHECKS.eq("a disconnect shows nothing", List.of(), gone.placed);
        CHECKS.eq("the wait ends", List.of("started", "stopped"), gone.events);

        Bench again = placing();
        again.load.detach();
        again.start("p2", 10);
        CHECKS.eq("a newer load does not revive the old file", false,
                again.wanted.get(0).getAsBoolean());
    }

    private static void bytesAreMeasuredBeforeReading() {
        CHECKS.eq("at the byte limit is read", 8, readBytes(8, 8));
        CHECKS.eq("one byte over is refused",
                "Too large to load safely: 1 KB (limit 1 KB)", readBytes(9, 8));
        CHECKS.eq("no limit reads", 9, readBytes(9, 0));
    }

    private static Object readBytes(int size, long limit) {
        try {
            return TempFiles.use("sc_check_", ".json", file -> {
                Files.write(file, new byte[size]);
                return IngameDownload.readPayload(file, "d1", limit).data().length;
            });
        } catch (Exception e) {
            return IngameDownload.refusalOf(new CompletionException(e));
        }
    }

    private static void temporaryFilesAreAlwaysDeleted() {
        List<Path> used = new ArrayList<>();
        try {
            TempFiles.use("sc_check_", ".nbt", used::add);
            TempFiles.use("sc_check_", ".nbt", file -> {
                used.add(file);
                throw new ConnectException();
            });
        } catch (Exception expected) {
            CHECKS.eq("the failure comes through", ConnectException.class, expected.getClass());
        }
        CHECKS.eq("both files were used", 2, used.size());
        CHECKS.eq("no file is left", List.of(),
                used.stream().filter(Files::exists).toList());
    }

    private static void offlinePalettesAreNotAnEmptyList() {
        PaletteFetch fetch = new PaletteFetch();
        int requests = 0;
        for (int tick = 0; tick < 100; tick++) {
            if (fetch.needsLoad()) {
                requests++;
                fetch.fail(fetch.begin(), ApiFailure.of(new ConnectException()));
            }
        }
        CHECKS.eq("offline palettes send one request", 1, requests);
        CHECKS.eq("offline palettes are a failure", ApiFailure.Kind.UNAVAILABLE,
                fetch.failure().kind());
        long late = fetch.begin();
        CHECKS.eq("a resize while loading asks nothing", false, fetch.needsLoad());
        long retry = fetch.begin();
        CHECKS.eq("a late failure is ignored", false,
                fetch.fail(late, ApiFailure.of(new ConnectException())));
        CHECKS.eq("retry finds none", true, fetch.complete(retry, List.<PaletteEntry>of()));
        CHECKS.eq("a real empty list is no failure", null, fetch.failure());
        CHECKS.eq("a real empty list is final", false, fetch.needsLoad());
    }

    private static void oneMappingIsSingular() {
        CHECKS.eq("no mappings", "0 mappings", Words.mappings(0));
        CHECKS.eq("one mapping", "1 mapping", Words.mappings(1));
        CHECKS.eq("two mappings", "2 mappings", Words.mappings(2));
    }

    private static void longLossNotesStayAboveTheButtons() {
        ScrollBody body = ScrollBody.of(240, 20, 20, 18 * 11);
        CHECKS.eq("notes end above the buttons", true, body.bottom() <= body.footerTop());
        CHECKS.eq("the buttons stay on screen", true, body.footerTop() + 20 <= 240);
        CHECKS.eq("the last line can be reached", 18 * 11,
                body.maxScroll() + body.bottom() - body.top());
        CHECKS.eq("scrolling stops at the end", body.maxScroll(), body.clamp(10_000));
        ScrollBody shortBody = ScrollBody.of(240, 20, 20, 2 * 11);
        CHECKS.eq("short notes do not scroll", 0, shortBody.maxScroll());
    }
}
