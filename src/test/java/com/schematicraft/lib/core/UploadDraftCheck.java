package com.schematicraft.lib.core;

import com.schematicraft.api.SchematiCraftAPI;

import java.io.IOException;
import java.net.ConnectException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class UploadDraftCheck {
    private static final Checks CHECKS = new Checks("UploadDraftCheck");
    private static final UploadDraft.Build<String> COPY_A =
            new UploadDraft.Build<>("gadget", "copy-a", "House");
    private static final UploadDraft.Build<String> COPY_B =
            new UploadDraft.Build<>("gadget", "copy-b", "Tower");
    private static final Path SHOT = Path.of("shot.png");
    private static final byte[] PNG_START = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] PNG_END =
            {0, 0, 0, 0, 'I', 'E', 'N', 'D', (byte) 0xAE, 'B', 0x60, (byte) 0x82};

    private static final class Bench implements UploadSender.Host<String> {
        private final UploadDesk<String> desk = new UploadDesk<>();
        private final AccountSession account = new AccountSession(new AccountSession.Store() {
            @Override public String key() { return "sk_test_a"; }
            @Override public void save(String key) { }
            @Override public void forgetAccountData() { desk.clear(); }
        });
        private final Queue<Runnable> clientThread = new ArrayDeque<>();
        private final UploadSender<String> sender =
                new UploadSender<>(desk, account, clientThread::add, this);
        private final List<UploadRequest> sent = new ArrayList<>();
        private final List<CompletableFuture<UploadOutcome>> answers = new ArrayList<>();
        private final List<String> events = new ArrayList<>();

        private CompletableFuture<UploadOutcome> submit(UploadRequest request) {
            sent.add(request);
            answers.add(new CompletableFuture<>());
            return answers.get(answers.size() - 1);
        }

        private void send() {
            sender.send(desk.draft(), this::submit);
        }

        private void runClientThread() {
            while (!clientThread.isEmpty()) clientThread.poll().run();
        }

        @Override
        public void uploaded(UploadDraft<String> done, UploadRequest request,
                             UploadOutcome outcome) {
            events.add(outcome + " " + request.title());
        }

        @Override
        public void failed(UploadDraft<String> kept, Throwable failure) {
            kept.sendingFailed("no");
            events.add("failed");
        }
    }

    private static Bench titled(String title) {
        Bench bench = new Bench();
        bench.desk.startOver(COPY_A, "b1");
        bench.desk.draft().setTitle(title);
        return bench;
    }

    public static void main(String[] args) throws IOException {
        sendsTheBuildAndBundleThePlayerChose();
        asksBeforeAnotherBuildReplacesWork();
        keepsTheDraftWhenAnUploadFails();
        sendsOnceHoweverOftenItIsAsked();
        ignoresAnswersFromAnEndedSession();
        readsTheServersAnswer();
        resolvesBundlesById();
        explainsRefusals();
        spotsUnreadableScreenshots();
        neverCreatesABundleTwice();
        CHECKS.finish();
    }

    private static void sendsTheBuildAndBundleThePlayerChose() {
        Bench bench = titled(" House ");
        bench.desk.draft().imageBeingSaved();
        bench.desk.draft().imageSaved(SHOT);
        bench.send();
        UploadRequest first = bench.sent.get(0);
        CHECKS.eq("the request names the bound copy", "copy-a", first.buildId());
        CHECKS.eq("the title is trimmed", "House", first.title());
        CHECKS.eq("a new draft starts in the open bundle", "b1", first.bundleId());
        bench.desk.draft().removeImage(SHOT);
        CHECKS.eq("later edits do not change what was sent", List.of(SHOT), first.images());

        Bench unbundled = titled("House");
        unbundled.desk.draft().setBundleId(null);
        CHECKS.eq("choosing Unbundled counts as a change", true,
                unbundled.desk.draft().isChanged());
        unbundled.send();
        CHECKS.eq("Unbundled is sent as chosen", null, unbundled.sent.get(0).bundleId());

        Bench unbound = new Bench();
        unbound.desk.startOver(null, null);
        unbound.desk.draft().setTitle("House");
        unbound.send();
        CHECKS.eq("nothing is sent without a chosen build", 0, unbound.sent.size());
        Bench untitled = titled("  ");
        untitled.send();
        CHECKS.eq("nothing is sent without a title", 0, untitled.sent.size());
    }

    private static void asksBeforeAnotherBuildReplacesWork() {
        Bench bench = new Bench();
        bench.desk.startOver(COPY_A, "b1");
        CHECKS.eq("an untouched draft holds no work", false, bench.desk.holdsWork());
        CHECKS.eq("an untouched draft switches build", true, bench.desk.pick(COPY_B));
        CHECKS.eq("the new build is bound", COPY_B, bench.desk.draft().build());

        bench.desk.draft().imageBeingSaved();
        bench.desk.draft().imageSaved(SHOT);
        CHECKS.eq("a changed draft holds work", true, bench.desk.holdsWork());
        CHECKS.eq("a changed draft refuses another build", false, bench.desk.pick(COPY_A));
        CHECKS.eq("the refused build is not bound", COPY_B, bench.desk.draft().build());
        CHECKS.eq("the screenshots stay", List.of(SHOT), bench.desk.draft().images());
        UploadDraft.Build<String> reopened = new UploadDraft.Build<>("table", "copy-b", "Tower");
        CHECKS.eq("the same build can be picked again", true, bench.desk.pick(reopened));
        CHECKS.eq("picking it again takes the live source", "table",
                bench.desk.draft().build().source());

        Bench typedFirst = new Bench();
        typedFirst.desk.draft().setTitle("House");
        CHECKS.eq("a first choice never asks", true, typedFirst.desk.pick(COPY_A));
        CHECKS.eq("a first choice keeps the title", "House", typedFirst.desk.draft().title());
    }

    private static void keepsTheDraftWhenAnUploadFails() {
        Bench bench = titled("House");
        bench.desk.draft().imageBeingSaved();
        bench.desk.draft().imageSaved(SHOT);
        bench.send();
        bench.answers.get(0).completeExceptionally(new ConnectException("down"));
        bench.runClientThread();
        CHECKS.eq("the failure is reported", List.of("failed"), bench.events);
        CHECKS.eq("the title stays", "House", bench.desk.draft().title());
        CHECKS.eq("the screenshots stay after a failure", List.of(SHOT),
                bench.desk.draft().images());
        bench.send();
        CHECKS.eq("a retry clears the old failure", null, bench.desk.draft().failure());
        bench.answers.get(1).complete(UploadOutcome.SAVED);
        bench.runClientThread();
        CHECKS.eq("the retry succeeds", List.of("failed", "SAVED House"), bench.events);
        CHECKS.eq("a finished draft is gone", false, bench.desk.holdsWork());

        Bench throwing = titled("House");
        throwing.sender.send(throwing.desk.draft(), request -> {
            throw new IllegalStateException("Template slot changed.");
        });
        throwing.runClientThread();
        CHECKS.eq("a source that throws is a failed upload", List.of("failed"), throwing.events);
        CHECKS.eq("a source that throws unlocks the draft", false,
                throwing.desk.draft().isSending());
    }

    private static void sendsOnceHoweverOftenItIsAsked() {
        Bench bench = titled("House");
        bench.send();
        bench.send();
        CHECKS.eq("a second press sends nothing", 1, bench.sent.size());
        CHECKS.eq("a draft on its way cannot change build", false, bench.desk.pick(COPY_B));
        bench.answers.get(0).complete(UploadOutcome.SAVED);
        bench.runClientThread();
        bench.send();
        CHECKS.eq("a finished draft cannot be sent again", 1, bench.sent.size());
    }

    private static void ignoresAnswersFromAnEndedSession() {
        Bench bench = titled("House");
        bench.send();
        bench.account.end();
        CHECKS.eq("ending the session clears the draft", false, bench.desk.holdsWork());
        bench.desk.startOver(COPY_B, null);
        bench.desk.draft().setTitle("Tower");
        bench.answers.get(0).complete(UploadOutcome.SAVED);
        bench.runClientThread();
        CHECKS.eq("a late success is not announced", List.of(), bench.events);
        CHECKS.eq("a late success leaves the next draft alone", "Tower",
                bench.desk.draft().title());

        UploadDraft<String> replaced = bench.desk.draft();
        bench.desk.startOver(COPY_A, null);
        CHECKS.eq("only the open draft can finish", false, bench.desk.finish(replaced));
    }

    private static void readsTheServersAnswer() {
        CHECKS.eq("a duplicate is found through whitespace", UploadOutcome.DUPLICATE,
                ApiJsonParser.parseUpload("{ \"id\": \"s1\", \"isDuplicate\" : true }", "b1"));
        CHECKS.eq("a title cannot pose as a duplicate", UploadOutcome.SAVED,
                ApiJsonParser.parseUpload(
                        "{\"title\":\"\\\"isDuplicate\\\":true\",\"isDuplicate\":false}", null));
        CHECKS.eq("the requested bundle was used", UploadOutcome.SAVED,
                ApiJsonParser.parseUpload("{\"id\":\"s1\",\"bundleId\":\"b1\"}", "b1"));
        CHECKS.eq("a missing bundle is noticed", UploadOutcome.SAVED_WITHOUT_BUNDLE,
                ApiJsonParser.parseUpload("{\"id\":\"s1\"}", "b1"));
        CHECKS.eq("Unbundled misses nothing", UploadOutcome.SAVED,
                ApiJsonParser.parseUpload("{\"id\":\"s1\"}", null));
        CHECKS.eq("an unreadable success is still a success", UploadOutcome.SAVED,
                ApiJsonParser.parseUpload("<html>", "b1"));
    }

    private static void resolvesBundlesById() {
        LibraryState library = LibraryState.get();
        BundleEntry farm = new BundleEntry("b1", "Farm", null, List.of());
        BundleEntry city = new BundleEntry("b2", "City", null, List.of());
        library.completeLoad(library.beginLoad(), List.of(farm, city), List.of());
        CHECKS.eq("a bundle is found by its id", "City", library.findBundleOption("b2").name());
        library.completeLoad(library.beginLoad(), List.of(city, farm), List.of());
        CHECKS.eq("a reorder keeps the choice", "City", library.findBundleOption("b2").name());
        library.completeLoad(library.beginLoad(), List.of(farm), List.of());
        CHECKS.eq("a lost bundle is not replaced", null, library.findBundleOption("b2"));
        CHECKS.eq("Unbundled is a real choice", null,
                library.findBundleOption(null).id());
        library.reset();
    }

    private static void explainsRefusals() {
        CHECKS.eq("a server refusal is shown", "Not your bundle",
                ApiFailure.uploadRefusal(new CompletionException(new RuntimeException(
                        new SchematiCraftAPI.APIException(
                                "HTTP 403", "{\"message\":\"Not your bundle\"}", 403)))));
        CHECKS.eq("a server error has no words of its own", null,
                ApiFailure.uploadRefusal(new SchematiCraftAPI.APIException(
                        "HTTP 500", "oops", 500)));
        CHECKS.eq("an editor refusal is shown", "Template slot changed.",
                ApiFailure.uploadRefusal(new CompletionException(
                        new IllegalStateException("Template slot changed."))));
        CHECKS.eq("a lost connection has no words of its own", null,
                ApiFailure.uploadRefusal(new CompletionException(new ConnectException("down"))));
    }

    private static void spotsUnreadableScreenshots() throws IOException {
        Path file = Files.createTempFile("schematicraft_check_", ".png");
        try {
            CHECKS.eq("an empty file is unreadable", false, PngFile.isComplete(file));
            Files.write(file, PNG_START);
            CHECKS.eq("a cut off file is unreadable", false, PngFile.isComplete(file));
            byte[] whole = new byte[PNG_START.length + PNG_END.length];
            System.arraycopy(PNG_START, 0, whole, 0, PNG_START.length);
            System.arraycopy(PNG_END, 0, whole, PNG_START.length, PNG_END.length);
            Files.write(file, whole);
            CHECKS.eq("a whole file is readable", true, PngFile.isComplete(file));
        } finally {
            Files.deleteIfExists(file);
        }
        CHECKS.eq("a deleted file is unreadable", false, PngFile.isComplete(file));
    }

    private static final class BundleBench implements BundleCreation.Host {
        private final AccountSession account = new Bench().account;
        private final Queue<Runnable> clientThread = new ArrayDeque<>();
        private final BundleCreation creation =
                new BundleCreation(this, account, clientThread::add);
        private final List<String> events = new ArrayList<>();
        private boolean online;

        private void submit() {
            creation.submit("Farm");
            while (!clientThread.isEmpty()) clientThread.poll().run();
        }

        @Override
        public CompletableFuture<String> create(String name) {
            events.add("create " + name);
            return CompletableFuture.completedFuture("{\"id\":\"b9\"}");
        }

        @Override
        public CompletableFuture<Void> refresh() {
            events.add("refresh");
            return online ? CompletableFuture.completedFuture(null)
                    : CompletableFuture.failedFuture(new ConnectException("down"));
        }

        @Override public void createFailed(Throwable failure) { events.add("create failed"); }
        @Override public void refreshFailed() { events.add("refresh failed"); }
        @Override public void finished(String bundleId) { events.add("finished " + bundleId); }
    }

    private static void neverCreatesABundleTwice() {
        BundleBench bench = new BundleBench();
        bench.submit();
        CHECKS.eq("a lost refresh says so", List.of("create Farm", "refresh", "refresh failed"),
                bench.events);
        bench.events.clear();
        bench.online = true;
        bench.submit();
        CHECKS.eq("a retry only refreshes", List.of("refresh", "finished b9"), bench.events);
    }
}
