package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.BundleEntry;
import com.schematicraft.lib.core.Checks;
import com.schematicraft.lib.core.DiscoverSearch;
import com.schematicraft.lib.core.DiscoverSearch.Enter;
import com.schematicraft.lib.core.DiscoverState;
import com.schematicraft.lib.core.DoubleClick;
import com.schematicraft.lib.core.FocusRing;
import com.schematicraft.lib.core.HeldKeys;
import com.schematicraft.lib.core.LibraryState;
import com.schematicraft.lib.core.RowLayout;
import com.schematicraft.lib.core.SchematicEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class GridBindingCheck {
    private static final Checks CHECKS = new Checks("GridBindingCheck");
    private static final RowLayout.Metrics METRICS = new RowLayout.Metrics(4, 6, 20, 30, 14, 2);
    private static final int VIEW_H = 100;
    private static final int KEY_G = 71;
    private static final int KEY_N = 78;
    private static final int KEY_W = 87;

    public static void main(String[] args) {
        typingFiltersTheLibraryAtOnce();
        publicSearchWaitsForItsOwnResults();
        oneCharacterIsSentOnlyOnPurpose();
        aFailedPageKeepsTheResultsAndRetries();
        aNewSearchReplacesTheOneInFlight();
        doubleClickFollowsTheBuildNotThePlace();
        selectionFollowsTheBuildAcrossRefresh();
        backRestoresEachScope();
        bundleCyclingWraps();
        rowsMatchTheirTiles();
        partialRowsMoveAndPage();
        focusSkipsDisabledActions();
        onlyTheOpeningKeyIsIgnored();
        CHECKS.finish();
    }

    private static void typingFiltersTheLibraryAtOnce() {
        GridState grid = library(List.of(), build("a", "Apple"), build("b", "Barn"));
        grid.setSelectedIndex(0);
        grid.setSearchText("B");
        CHECKS.eq("Enter right after typing loads the match", "b", selected(grid));
        grid.setSearchText("Bz");
        CHECKS.eq("no match selects nothing", null, selected(grid));
        grid.setSearchText("");
        CHECKS.eq("clearing shows everything", 2, grid.getSchematicCount());
    }

    private static void publicSearchWaitsForItsOwnResults() {
        DiscoverState state = feed(build("old", "Old"));
        DiscoverSearch search = new DiscoverSearch(state);
        GridState grid = grid();
        grid.setSelectedIndex(0);
        search.edit(1000);
        CHECKS.eq("nothing is sent at 649 ms", null, search.nextRequest("castle", 1649));
        CHECKS.eq("Enter sends the typed query", Enter.SUBMIT, search.enter("castle"));
        CHECKS.eq("the query is sent at 651 ms", "castle", search.nextRequest("castle", 1651));
        long ticket = state.beginFetch("castle", 1);
        grid.clearSelection();
        grid.refresh();
        CHECKS.eq("old tiles go when the search starts", 0, grid.getSchematicCount());
        CHECKS.eq("the old build is not selected", null, selected(grid));
        CHECKS.eq("Enter waits while searching", Enter.WAIT, search.enter("castle"));
        state.addPage(ticket, List.of(build("c", "Castle")), 1, false, 1);
        CHECKS.eq("Enter loads its own results", Enter.LOAD, search.enter("castle"));
        CHECKS.eq("spaces do not make a new query", Enter.LOAD, search.enter(" castle "));
    }

    private static void oneCharacterIsSentOnlyOnPurpose() {
        DiscoverState state = feed(build("old", "Old"));
        DiscoverSearch search = new DiscoverSearch(state);
        search.edit(0);
        CHECKS.eq("one character is not sent alone", null, search.nextRequest("b", 5000));
        CHECKS.eq("Enter still means search", Enter.SUBMIT, search.enter("b"));
        search.submit();
        CHECKS.eq("Enter sends one character", "b", search.nextRequest("b", 5000));
    }

    private static void aFailedPageKeepsTheResultsAndRetries() {
        DiscoverState state = feed(build("one", "One"));
        DiscoverSearch search = new DiscoverSearch(state);
        long ticket = state.beginFetch("", 2);
        CHECKS.eq("results stay usable while paging", Enter.LOAD, search.enter(""));
        state.setError(ticket, "ConnectException");
        CHECKS.eq("Enter retries a failed page", Enter.RETRY, search.enter(""));
        CHECKS.eq("a failure is not asked again alone", null, search.nextRequest("", 99999));
        CHECKS.eq("page one stays", 1, grid().getSchematicCount());
    }

    private static void aNewSearchReplacesTheOneInFlight() {
        DiscoverState state = feed(build("old", "Old"));
        DiscoverSearch search = new DiscoverSearch(state);
        long first = state.beginFetch("cas", 1);
        search.edit(0);
        search.submit();
        CHECKS.eq("one request at a time", null, search.nextRequest("castle", 5000));
        state.addPage(first, List.of(build("x", "Cascade")), 1, false, 1);
        CHECKS.eq("late results do not become the answer", Enter.SUBMIT, search.enter("castle"));
        CHECKS.eq("the newest query goes next", "castle", search.nextRequest("castle", 5000));
        long second = state.beginFetch("castle", 1);
        CHECKS.eq("superseded results are refused", false,
                state.addPage(first, List.of(build("x", "Cascade")), 1, false, 1));
        CHECKS.eq("current results are kept", true,
                state.addPage(second, List.of(build("c", "Castle")), 1, false, 1));
    }

    private static void doubleClickFollowsTheBuildNotThePlace() {
        GridState grid = library(List.of(), build("a", "A"), build("b", "B"));
        DoubleClick clicks = new DoubleClick();
        CHECKS.eq("first click selects", false, clicks.click(grid.keyAt(0), 0));
        put(List.of(), build("b", "B"), build("a", "A"));
        grid.refresh();
        CHECKS.eq("another build in the same place", false, clicks.click(grid.keyAt(0), 100));
        CHECKS.eq("the same build twice", true, clicks.click(grid.keyAt(0), 200));
        CHECKS.eq("a third click starts over", false, clicks.click(grid.keyAt(0), 250));
        CHECKS.eq("two slow clicks", false, clicks.click(grid.keyAt(0), 700));
    }

    private static void selectionFollowsTheBuildAcrossRefresh() {
        GridState grid = library(List.of(), build("a", "A"), build("b", "B"));
        grid.setSelectedIndex(1);
        put(List.of(), build("new", "New"), build("a", "A"), build("b", "B"));
        grid.refresh();
        CHECKS.eq("the same build stays selected", "b", selected(grid));
        put(List.of(), build("a", "A"), build("c", "C"));
        grid.refresh();
        CHECKS.eq("a deleted build selects nothing", null, selected(grid));
    }

    private static void backRestoresEachScope() {
        BundleEntry castles = bundle("k", builds("k", 40));
        GridState grid = library(List.of(bundle("j", builds("j", 1)), castles));
        feed(builds("p", 40));
        grid.openBundle(1);
        grid.setSelectedIndex(30);
        grid.revealSelection();
        int offset = grid.getScrollOffset();
        grid.setScope(GridState.Scope.DISCOVER);
        grid.setSearchText("tower");
        CHECKS.eq("the bundle's place is not shared", 0, grid.getScrollOffset());

        GridState reopened = grid();
        CHECKS.eq("back opens the same scope", GridState.Scope.DISCOVER, reopened.getScope());
        CHECKS.eq("with its own text", "tower", reopened.getSearchText());
        reopened.setScope(GridState.Scope.MY_LIBRARY);
        CHECKS.eq("the library keeps its own text", "", reopened.getSearchText());
        CHECKS.eq("the bundle is remembered", 1, reopened.getActiveBundleIndex());
        CHECKS.eq("the build is remembered", "k30", selected(reopened));
        CHECKS.eq("the scroll is remembered", offset, reopened.getScrollOffset());

        put(List.of(castles, bundle("j", builds("j", 1))));
        reopened.refresh();
        CHECKS.eq("the bundle is found after a reorder", 0, reopened.getActiveBundleIndex());
        List<SchematicEntry> longer = new ArrayList<>(List.of(builds("n", 4)));
        longer.addAll(castles.schematics());
        put(List.of(new BundleEntry("k", "k", null, longer)));
        reopened.refresh();
        CHECKS.eq("the same row stays in view", offset + 32, reopened.getScrollOffset());

        GridState.forgetAccount();
        CHECKS.eq("a new account starts clean", "", grid().getSearchText());
        reopened.setLayout(METRICS, VIEW_H);
        CHECKS.eq("a tab shown again is the one to come back to",
                GridState.Scope.MY_LIBRARY, grid().getScope());
    }

    private static void bundleCyclingWraps() {
        GridState grid = library(List.of(bundle("j", builds("j", 1)), bundle("k", builds("k", 1))));
        List<Integer> seen = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            grid.cycleBundle(1);
            seen.add(grid.getActiveBundleIndex());
        }
        CHECKS.eq("forward wraps to All", List.of(0, 1, -1), seen);
        grid.cycleBundle(-1);
        CHECKS.eq("backward wraps to the last", 1, grid.getActiveBundleIndex());
    }

    private static void rowsMatchTheirTiles() {
        RowLayout layout = partialRows();
        CHECKS.eq("tiles are counted once", 12, layout.tileCount());
        CHECKS.eq("height covers every row", 2 * 16 + 4 * 32, layout.contentHeight());
        CHECKS.eq("a click finds its tile", 5, layout.tileAt(6 + 22, 16 + 32 + 5));
        CHECKS.eq("a header is not a tile", -1, layout.tileAt(10, 5));
        CHECKS.eq("a gap is not a tile", -1, layout.tileAt(6 + 21, 20));
        CHECKS.eq("an empty cell is not a tile", -1, layout.tileAt(6 + 44, 16 + 32 + 5));
        CHECKS.eq("only rows in view are drawn", 2, layout.visible(20, 60).size());
        RowLayout large = RowLayout.of(new boolean[100_000], METRICS);
        CHECKS.eq("a large library draws a screenful", 4, large.visible(320_000, 320_100).size());
    }

    private static void partialRowsMoveAndPage() {
        RowLayout layout = partialRows();
        CHECKS.eq("down keeps the column past a short row", 9, layout.move(3, 0, 1));
        CHECKS.eq("down enters a short row", 4, layout.move(0, 0, 1));
        CHECKS.eq("up keeps the column", 3, layout.move(9, 0, -1));
        CHECKS.eq("down from the last full row", 11, layout.move(9, 0, 1));
        CHECKS.eq("the last tile stays", 11, layout.move(11, 0, 1));
        CHECKS.eq("left stops at the start", 0, layout.move(0, -1, 0));
        CHECKS.eq("page down moves the selection", 8, layout.page(2, 100, 1));
        CHECKS.eq("page down always moves", 4, layout.page(0, 1, 1));
        CHECKS.eq("page up returns to the top", 1, layout.page(11, 1000, -1));
    }

    private static void focusSkipsDisabledActions() {
        CHECKS.eq("skips a disabled action", 2, FocusRing.next(0, 1, 5, i -> i != 1));
        CHECKS.eq("wraps to the grid", -1, FocusRing.next(4, 1, 5, i -> true));
        CHECKS.eq("backward reaches the last", 4, FocusRing.next(-1, -1, 5, i -> true));
        CHECKS.eq("nothing enabled stays on the grid", -1, FocusRing.next(-1, 1, 5, i -> false));
    }

    private static void onlyTheOpeningKeyIsIgnored() {
        HeldKeys keys = new HeldKeys(Set.of(KEY_N, KEY_W));
        CHECKS.eq("the opening letter is dropped", true, keys.ignoresText());
        CHECKS.eq("its repeats are dropped", true, keys.ignoresPress(KEY_N));
        CHECKS.eq("another key works while it is held", false, keys.ignoresPress(KEY_G));
        CHECKS.eq("and types its letter", false, keys.ignoresText());
        CHECKS.eq("the held key repeats again", true, keys.ignoresPress(KEY_W));
        keys.release(KEY_N);
        CHECKS.eq("released, the opening key types", false, keys.ignoresPress(KEY_N));
        keys.keepOnly(key -> false);
        CHECKS.eq("a missed release cannot block a key", false, keys.ignoresPress(KEY_W));
        CHECKS.eq("a mouse opening drops nothing", false, new HeldKeys(Set.of()).ignoresText());
    }

    private static RowLayout partialRows() {
        boolean[] headers = new boolean[14];
        headers[0] = true;
        headers[7] = true;
        return RowLayout.of(headers, METRICS);
    }

    private static GridState grid() {
        GridState grid = new GridState();
        grid.setLayout(METRICS, VIEW_H);
        return grid;
    }

    private static GridState library(List<BundleEntry> bundles, SchematicEntry... unbundled) {
        GridState.forgetAccount();
        put(bundles, unbundled);
        GridState grid = grid();
        grid.setScope(GridState.Scope.MY_LIBRARY);
        return grid;
    }

    private static void put(List<BundleEntry> bundles, SchematicEntry... unbundled) {
        LibraryState library = LibraryState.get();
        library.completeLoad(library.beginLoad(), bundles, List.of(unbundled));
    }

    private static DiscoverState feed(SchematicEntry... results) {
        if (LibraryState.get().getBundles().isEmpty()) GridState.forgetAccount();
        DiscoverState state = DiscoverState.get();
        state.reset();
        state.addPage(state.beginFetch("", 1), List.of(results), 1, true, 99);
        return state;
    }

    private static SchematicEntry build(String id, String title) {
        return new SchematicEntry(id, title);
    }

    private static SchematicEntry[] builds(String prefix, int count) {
        SchematicEntry[] out = new SchematicEntry[count];
        for (int i = 0; i < count; i++) out[i] = build(prefix + i, prefix + i);
        return out;
    }

    private static BundleEntry bundle(String id, SchematicEntry... schematics) {
        return new BundleEntry(id, id, null, List.of(schematics));
    }

    private static String selected(GridState grid) {
        SchematicEntry entry = grid.getSelectedSchematic();
        return entry == null ? null : entry.id();
    }
}
