package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.BundleEntry;
import com.schematicraft.lib.core.DiscoverState;
import com.schematicraft.lib.core.FocusRing;
import com.schematicraft.lib.core.LibraryState;
import com.schematicraft.lib.core.RowLayout;
import com.schematicraft.lib.core.SchematicEntry;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class GridState {

    public enum Scope { DISCOVER, MY_LIBRARY }

    public sealed interface DisplayEntry permits BundleHeaderEntry, SchematicTileEntry {}

    public record BundleHeaderEntry(String bundleId, String name, int count) implements DisplayEntry {}
    public record SchematicTileEntry(SchematicEntry schematic, String bundleId) implements DisplayEntry {
        public TileKey key() { return new TileKey(bundleId, schematic.id()); }
    }

    public record TileKey(@Nullable String bundleId, String schematicId) {}

    public record BundleTabInfo(String id, String name) {}

    private static final int MAX_BUNDLE_TABS = 7;
    private static final int ALL_BUNDLES = -1;

    private static final class View {
        private String text = "";
        @Nullable private String bundleId = null;
        @Nullable private TileKey selected = null;
        private int scrollOffset = 0;
        @Nullable private TileKey anchor = null;
        private int anchorDelta = 0;
    }

    private static Scope lastScope = Scope.DISCOVER;
    private static View discoverView = new View();
    private static View libraryView = new View();

    private Scope scope = lastScope;
    private List<BundleTabInfo> bundleTabs = List.of();
    private List<DisplayEntry> displayList = List.of();
    private List<SchematicTileEntry> tiles = List.of();
    private RowLayout.Metrics metrics = new RowLayout.Metrics(1, 0, 1, 1, 1, 0);
    private RowLayout layout = RowLayout.of(new boolean[0], metrics);
    private int viewHeight = 0;
    private int selectedIndex = -1;

    private String statusText = "";
    private int statusColor = GuiColors.SUCCESS;
    private long statusClearAt = 0;

    public static void forgetAccount() {
        lastScope = Scope.DISCOVER;
        discoverView = new View();
        libraryView = new View();
    }

    private View view() {
        return isDiscover() ? discoverView : libraryView;
    }

    public Scope getScope() { return scope; }

    public boolean isDiscover() { return scope == Scope.DISCOVER; }

    public void setScope(Scope scope) {
        if (this.scope == scope) return;
        this.scope = scope;
        lastScope = scope;
        refresh();
    }

    public List<BundleTabInfo> getPinnedBundles() { return bundleTabs; }

    public int getActiveBundleIndex() {
        for (int i = 0; i < bundleTabs.size(); i++) {
            if (bundleTabs.get(i).id().equals(libraryView.bundleId)) return i;
        }
        return ALL_BUNDLES;
    }

    public void openBundle(int index) {
        libraryView.bundleId = index == ALL_BUNDLES ? null : bundleTabs.get(index).id();
        rebuild();
        selectFirst();
    }

    public void cycleBundle(int step) {
        openBundle(FocusRing.next(getActiveBundleIndex(), step, bundleTabs.size(), i -> true));
    }

    public void setLayout(RowLayout.Metrics metrics, int viewHeight) {
        this.metrics = metrics;
        this.viewHeight = viewHeight;
        refresh();
    }

    public void setViewHeight(int viewHeight) {
        if (this.viewHeight == viewHeight) return;
        this.viewHeight = viewHeight;
        setScrollOffset(view().scrollOffset);
    }

    public void refresh() {
        rebuild();
        View view = view();
        int anchor = indexOf(view.anchor);
        setScrollOffset(anchor >= 0
                ? layout.topOf(anchor) + view.anchorDelta : view.scrollOffset);
    }

    private void rebuild() {
        LibraryState library = LibraryState.get();
        bundleTabs = library.getBundles().stream()
                .limit(MAX_BUNDLE_TABS)
                .map(b -> new BundleTabInfo(b.id(), b.name()))
                .toList();

        displayList = isDiscover() ? discoverEntries() : libraryEntries(library);
        boolean[] headers = new boolean[displayList.size()];
        List<SchematicTileEntry> shown = new ArrayList<>();
        for (int i = 0; i < headers.length; i++) {
            if (displayList.get(i) instanceof SchematicTileEntry tile) shown.add(tile);
            else headers[i] = true;
        }
        tiles = shown;
        layout = RowLayout.of(headers, metrics);
        selectedIndex = indexOf(view().selected);
    }

    private static List<DisplayEntry> discoverEntries() {
        List<DisplayEntry> result = new ArrayList<>();
        for (SchematicEntry s : DiscoverState.get().getResults()) {
            result.add(new SchematicTileEntry(s, null));
        }
        return result;
    }

    private List<DisplayEntry> libraryEntries(LibraryState library) {
        String filter = libraryView.text.toLowerCase(Locale.ROOT).trim();
        int active = getActiveBundleIndex();
        List<DisplayEntry> result = new ArrayList<>();
        for (BundleEntry bundle : library.getBundles()) {
            if (active == ALL_BUNDLES) {
                addGroup(result, bundle.id(), bundle.name(), bundle.schematics(), filter, true);
            } else if (bundle.id().equals(bundleTabs.get(active).id())) {
                addGroup(result, bundle.id(), bundle.name(), bundle.schematics(), filter, false);
            }
        }
        if (active == ALL_BUNDLES) {
            addGroup(result, null, "Unbundled", library.getUnbundled(), filter, true);
        }
        return result;
    }

    private static void addGroup(List<DisplayEntry> result, @Nullable String bundleId, String name,
                                 List<SchematicEntry> schematics, String filter, boolean titled) {
        List<SchematicEntry> matching = schematics.stream()
                .filter(s -> filter.isEmpty() || s.title() != null
                        && s.title().toLowerCase(Locale.ROOT).contains(filter))
                .toList();
        if (matching.isEmpty()) return;
        if (titled) result.add(new BundleHeaderEntry(bundleId, name, matching.size()));
        for (SchematicEntry s : matching) result.add(new SchematicTileEntry(s, bundleId));
    }

    private int indexOf(@Nullable TileKey key) {
        if (key == null) return -1;
        for (int i = 0; i < tiles.size(); i++) {
            if (Objects.equals(tiles.get(i).key(), key)) return i;
        }
        return -1;
    }

    public List<DisplayEntry> getDisplayList() { return Collections.unmodifiableList(displayList); }

    public RowLayout getLayout() { return layout; }

    public int getSelectedIndex() { return selectedIndex; }

    public void setSelectedIndex(int index) {
        selectedIndex = Math.max(-1, Math.min(index, tiles.size() - 1));
        view().selected = selectedIndex < 0 ? null : tiles.get(selectedIndex).key();
    }

    public void selectFirst() {
        startAt(0);
    }

    public void clearSelection() {
        startAt(-1);
    }

    private void startAt(int index) {
        setSelectedIndex(index);
        view().anchor = null;
        setScrollOffset(0);
    }

    @Nullable
    public TileKey keyAt(int index) {
        return index >= 0 && index < tiles.size() ? tiles.get(index).key() : null;
    }

    @Nullable
    public SchematicEntry getSelectedSchematic() {
        return selectedIndex < 0 ? null : tiles.get(selectedIndex).schematic();
    }

    @Nullable
    public String getSelectedBundleId() {
        return selectedIndex < 0 ? null : tiles.get(selectedIndex).bundleId();
    }

    public int getSchematicCount() { return tiles.size(); }

    public void moveSelection(int dx, int dy) {
        if (tiles.isEmpty()) return;
        setSelectedIndex(selectedIndex < 0 ? 0 : layout.move(selectedIndex, dx, dy));
        revealSelection();
    }

    public void pageSelection(int direction) {
        if (tiles.isEmpty()) return;
        setSelectedIndex(selectedIndex < 0 ? 0
                : layout.page(selectedIndex, viewHeight, direction));
        revealSelection();
    }

    public void revealSelection() {
        if (selectedIndex < 0) return;
        int top = layout.topOf(selectedIndex);
        int offset = view().scrollOffset;
        if (top < offset) {
            setScrollOffset(top);
        } else if (top + metrics.cellHeight() > offset + viewHeight) {
            setScrollOffset(top + metrics.cellHeight() - viewHeight);
        }
    }

    public int getMaxScroll() {
        return Math.max(0, layout.contentHeight() - viewHeight);
    }

    public int getScrollOffset() { return view().scrollOffset; }

    public void setScrollOffset(int offset) {
        View view = view();
        view.scrollOffset = Math.max(0, Math.min(offset, getMaxScroll()));
        if (tiles.isEmpty()) return;
        int first = view.scrollOffset == 0 ? -1 : layout.firstTileFrom(view.scrollOffset);
        view.anchor = keyAt(first);
        view.anchorDelta = first < 0 ? 0 : view.scrollOffset - layout.topOf(first);
    }

    public void scroll(int delta) {
        setScrollOffset(view().scrollOffset + delta);
    }

    public String getSearchText() { return view().text; }

    public boolean setSearchText(String text) {
        View view = view();
        if (text.equals(view.text)) return false;
        view.text = text;
        if (!isDiscover()) {
            rebuild();
            selectFirst();
        }
        return true;
    }

    public String getStatusText() { return statusText; }

    public int getStatusColor() { return statusColor; }

    public void setStatus(String text, int color, int durationMs) {
        this.statusText = text;
        this.statusColor = color;
        this.statusClearAt = durationMs > 0 ? System.currentTimeMillis() + durationMs : 0;
    }

    public void clearStatus() { this.statusText = ""; this.statusClearAt = 0; }

    public void tickStatus() {
        if (statusClearAt > 0 && System.currentTimeMillis() >= statusClearAt) {
            clearStatus();
        }
    }
}
