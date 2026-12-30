package com.schematicraft.lib.core;

import com.schematicraft.api.SchematiCraftAPI;
import com.schematicraft.lib.client.gui.Words;

import java.net.ConnectException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;

public final class AccountSessionCheck {
    private static final Checks CHECKS = new Checks("AccountSessionCheck");
    private static final SchematicEntry PRIVATE_A = new SchematicEntry("a1", "Private A");

    private static final class FakeStore implements AccountSession.Store {
        private String key = "sk_test_a";
        private final List<String> saves = new ArrayList<>();

        @Override public String key() { return key; }

        @Override public void save(String key) {
            this.key = key;
            saves.add(key);
        }

        @Override public void forgetAccountData() {
            LibraryState.get().reset();
            DiscoverState.get().reset();
        }
    }

    public static void main(String[] args) {
        failedOrCanceledCandidateIsNeverSaved();
        replacingTheKeyDropsTheOldAccount();
        delayedAnswersFromTheOldAccountAreIgnored();
        rejectionClearsOnlyItsOwnKey();
        revalidatingTheSameKeyKeepsTheLibrary();
        offlineLibraryWaitsForRetry();
        offlineDiscoverWaitsForRetry();
        failuresAreTyped();
        unexpectedShapesAreNotEmptyResults();
        anOlderServerMarksOnlyUnbundledBuildsAsOwn();
        theServerSaysWhichBuildsAreOwn();
        countsAddedScreenshots();
        CHECKS.finish();
    }

    private static LibraryState loaded(String json) {
        LibraryState library = LibraryState.get();
        library.reset();
        ApiJsonParser.LibraryData data = ApiJsonParser.parseLibrary(json);
        library.completeLoad(library.beginLoad(), data.bundles(), data.unbundled());
        return library;
    }

    private static void theServerSaysWhichBuildsAreOwn() {
        LibraryState library = loaded("{\"bundles\":[{\"id\":\"b\",\"schematics\":["
                + "{\"id\":\"mine\",\"isOwner\":true},{\"id\":\"theirs\",\"isOwner\":false}]}],"
                + "\"unbundled\":[{\"id\":\"loose\",\"isOwner\":true},"
                + "{\"id\":\"saved\",\"isOwner\":false}]}");
        CHECKS.eq("an own build in a bundle", true, library.isKnownToOwn("mine"));
        CHECKS.eq("a stranger's build in a bundle", false, library.isKnownToOwn("theirs"));
        CHECKS.eq("an own build outside bundles", true, library.isKnownToOwn("loose"));
        CHECKS.eq("a stranger's build outside bundles", false, library.isKnownToOwn("saved"));
        library.reset();
    }

    private static void anOlderServerMarksOnlyUnbundledBuildsAsOwn() {
        LibraryState library = loaded("{\"bundles\":[{\"id\":\"b\",\"schematics\":"
                + "[{\"id\":\"theirs\"}]}],\"unbundled\":[{\"id\":\"a1\"}]}");
        CHECKS.eq("an unbundled build is own", true, library.isKnownToOwn("a1"));
        CHECKS.eq("a bundled build may be a stranger's", false, library.isKnownToOwn("theirs"));
        CHECKS.eq("a build outside the library is not own", false, library.isKnownToOwn("x"));
        library.reset();
        CHECKS.eq("nothing is own after the account ends", false, library.isKnownToOwn("a1"));
    }

    private static void countsAddedScreenshots() {
        CHECKS.eq("the server's count is used", 2,
                ApiJsonParser.parseAddedScreenshots("{\"added\":2}", 3));
        CHECKS.eq("an accepted request without a count is still a success", 3,
                ApiJsonParser.parseAddedScreenshots("", 3));
        CHECKS.eq("one", "Added 1 screenshot.", Words.screenshotsAdded(1));
        CHECKS.eq("several", "Added 2 screenshots.", Words.screenshotsAdded(2));
    }

    private static void failedOrCanceledCandidateIsNeverSaved() {
        FakeStore store = new FakeStore();
        AccountSession session = new AccountSession(store);
        session.beginAttempt();
        CHECKS.eq("testing a key saves nothing", List.of(), store.saves);
        long canceled = session.beginAttempt();
        session.cancelAttempt();
        CHECKS.eq("a canceled key is refused", false, session.commit(canceled, "sk_test_b"));
        long superseded = session.beginAttempt();
        session.beginAttempt();
        CHECKS.eq("a superseded key is refused", false, session.commit(superseded, "sk_test_b"));
        CHECKS.eq("the old key survives", "sk_test_a", store.key);
    }

    private static void replacingTheKeyDropsTheOldAccount() {
        AccountSession session = new AccountSession(new FakeStore());
        loadPrivateLibrary();
        DiscoverState discover = DiscoverState.get();
        discover.addPage(discover.beginFetch("castle", 1), List.of(PRIVATE_A), 1, true, 40);
        long before = LibraryState.get().revision();
        CHECKS.eq("the new key is accepted", true,
                session.commit(session.beginAttempt(), "sk_test_b"));
        CHECKS.eq("old library is gone", List.of(), LibraryState.get().getUnbundled());
        CHECKS.eq("old bundles are gone", List.of(), LibraryState.get().getBundles());
        CHECKS.eq("library loads again", true, LibraryState.get().needsLoad());
        CHECKS.eq("open grids are told", true, LibraryState.get().revision() != before);
        CHECKS.eq("old query is gone", "", discover.getQuery());
        CHECKS.eq("old results are gone", List.of(), discover.getResults());
    }

    private static void delayedAnswersFromTheOldAccountAreIgnored() {
        FakeStore store = new FakeStore();
        AccountSession session = new AccountSession(store);
        long generationA = session.generation();
        LibraryState library = LibraryState.get();
        DiscoverState discover = DiscoverState.get();
        library.reset();
        discover.reset();
        long libraryA = library.beginLoad();
        long discoverA = discover.beginFetch("castle", 1);
        session.commit(session.beginAttempt(), "sk_test_b");
        long libraryB = library.beginLoad();

        CHECKS.eq("late library is refused", false,
                library.completeLoad(libraryA, List.of(), List.of(PRIVATE_A)));
        CHECKS.eq("late library adds nothing", List.of(), library.getUnbundled());
        CHECKS.eq("late error is refused", false, library.failLoad(libraryA, "HTTP 401"));
        CHECKS.eq("the new load is still running", true, library.isLibraryLoading());
        CHECKS.eq("late search is refused", false,
                discover.addPage(discoverA, List.of(PRIVATE_A), 1, false, 1));
        CHECKS.eq("late search adds nothing", List.of(), discover.getResults());
        CHECKS.eq("late rejection is refused", false, session.reject(generationA));
        CHECKS.eq("the new key survives", "sk_test_b", store.key);
        CHECKS.eq("late navigation is refused", false, session.isCurrent(generationA));
        CHECKS.eq("the new load completes", true,
                library.completeLoad(libraryB, List.of(), List.of()));
    }

    private static void rejectionClearsOnlyItsOwnKey() {
        FakeStore store = new FakeStore();
        AccountSession session = new AccountSession(store);
        loadPrivateLibrary();
        CHECKS.eq("a current rejection counts", true, session.reject(session.generation()));
        CHECKS.eq("the rejected key is cleared", "", store.key);
        CHECKS.eq("its library is gone", List.of(), LibraryState.get().getUnbundled());
    }

    private static void revalidatingTheSameKeyKeepsTheLibrary() {
        FakeStore store = new FakeStore();
        AccountSession session = new AccountSession(store);
        loadPrivateLibrary();
        CHECKS.eq("the same key is accepted", true,
                session.commit(session.beginAttempt(), "sk_test_a"));
        CHECKS.eq("nothing is written", List.of(), store.saves);
        CHECKS.eq("the library stays", List.of(PRIVATE_A), LibraryState.get().getUnbundled());
    }

    private static void offlineLibraryWaitsForRetry() {
        LibraryState library = LibraryState.get();
        loadPrivateLibrary();
        library.invalidateLibrary();
        int requests = 0;
        for (int tick = 0; tick < 100; tick++) {
            if (library.needsLoad()) {
                requests++;
                library.failLoad(library.beginLoad(), "ConnectException");
            }
        }
        CHECKS.eq("offline library sends one request", 1, requests);
        CHECKS.eq("the failure is kept", "ConnectException", library.getLibraryError());
        CHECKS.eq("the same account's builds stay", List.of(PRIVATE_A), library.getUnbundled());
        library.completeLoad(library.beginLoad(), List.of(), List.of());
        CHECKS.eq("a real empty library is a success", null, library.getLibraryError());
        CHECKS.eq("a real empty library is loaded", true, library.isLibraryLoaded());
    }

    private static void offlineDiscoverWaitsForRetry() {
        DiscoverState discover = DiscoverState.get();
        discover.reset();
        int requests = 0;
        for (int tick = 0; tick < 100; tick++) {
            if (discover.needsLoad()) {
                requests++;
                discover.setError(discover.beginFetch("", 1), "ConnectException");
            }
        }
        CHECKS.eq("offline feed sends one request", 1, requests);
        discover.addPage(discover.beginFetch("", 1), List.of(PRIVATE_A), 1, true, 40);
        CHECKS.eq("a loaded feed can page", true, discover.canLoadMore());
        discover.setError(discover.beginFetch("", 2), "ConnectException");
        CHECKS.eq("a failed page waits", false, discover.canLoadMore());
        CHECKS.eq("retry asks for the failed page", 2, discover.getRequestedPage());
        CHECKS.eq("page one stays", List.of(PRIVATE_A), discover.getResults());
    }

    private static void failuresAreTyped() {
        CHECKS.eq("401 from the client", ApiFailure.Kind.INVALID_KEY,
                kind(new SchematiCraftAPI.APIException("no", "", 401)));
        CHECKS.eq("401 from a direct call", ApiFailure.Kind.INVALID_KEY,
                kind(new ApiFailure.HttpStatus(401, "no")));
        CHECKS.eq("403 keeps the key", ApiFailure.Kind.OTHER,
                kind(new ApiFailure.HttpStatus(403, "blocked")));
        CHECKS.eq("429 is throttling", ApiFailure.Kind.THROTTLED,
                kind(new ApiFailure.HttpStatus(429, "slow")));
        CHECKS.eq("429 from the client is throttling", ApiFailure.Kind.THROTTLED,
                kind(new SchematiCraftAPI.RateLimitException("slow", 5)));
        CHECKS.eq("a spent quota is not throttling", ApiFailure.Kind.OTHER,
                kind(new SchematiCraftAPI.QuotaExceededException("spent", "", 429)));
        CHECKS.eq("503 is unavailable", ApiFailure.Kind.UNAVAILABLE,
                kind(new ApiFailure.HttpStatus(503, "down")));
        CHECKS.eq("no network is unavailable", ApiFailure.Kind.UNAVAILABLE,
                kind(new ConnectException()));
        CHECKS.eq("a bare exception still has words", "ConnectException",
                ApiFailure.of(new CompletionException(new ConnectException())).message());
        CHECKS.eq("a 404 body naming 401 is not a rejection", ApiFailure.Kind.OTHER,
                kind(new ApiFailure.HttpStatus(404, "HTTP 401")));
    }

    private static void unexpectedShapesAreNotEmptyResults() {
        CHECKS.eq("empty library parses", List.of(),
                ApiJsonParser.parseLibrary("{\"bundles\":[],\"unbundled\":[]}").bundles());
        CHECKS.fails("library without lists", () -> ApiJsonParser.parseLibrary("{}"));
        CHECKS.eq("empty search parses", List.of(),
                ApiJsonParser.parseSearchPage("{\"results\":[]}").results());
        CHECKS.fails("search without results", () -> ApiJsonParser.parseSearchPage("{}"));
        CHECKS.eq("empty palettes parse", List.of(), ApiJsonParser.parsePalettes("[]"));
        CHECKS.fails("palettes without a list", () -> ApiJsonParser.parsePalettes("{}"));
    }

    private static ApiFailure.Kind kind(Exception cause) {
        return ApiFailure.of(new CompletionException(new RuntimeException(cause))).kind();
    }

    private static void loadPrivateLibrary() {
        LibraryState library = LibraryState.get();
        library.reset();
        library.completeLoad(library.beginLoad(), List.of(), List.of(PRIVATE_A));
    }
}
