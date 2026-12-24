package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.BundleEntry;
import com.schematicraft.lib.core.LibraryState;
import com.schematicraft.lib.core.SchematicEntry;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Data model for the tile grid. Holds the filtered/sorted view of schematics,
 * selection state, scroll position, and active bundle filter.
 *
 * Completely separate from rendering. The TileGridWidget reads from this.
 * Persists across init() calls (screen resize) so scroll position is preserved.
 */
public class GridState {

    /**
     * Which set of schematics the grid is showing.
     *
     * These behave differently on purpose. MY_LIBRARY is fully loaded, so the
     * search box filters it locally and instantly. DISCOVER is a server query, so
     * the search box submits instead of filtering, and results arrive by page.
     */
    public enum Scope { DISCOVER, MY_LIBRARY }

    /** An entry in the flat display list: either a bundle header or a schematic tile. */
    public sealed interface DisplayEntry permits BundleHeaderEntry, SchematicTileEntry {}

    public record BundleHeaderEntry(String bundleId, String name, int count, boolean pinned) implements DisplayEntry {}
    public record SchematicTileEntry(SchematicEntry schematic, String bundleId) implements DisplayEntry {}

    private static Scope lastScope = Scope.DISCOVER;

    private Scope scope = lastScope;

    private static int lastActiveBundleIndex = -1;
    private final List<BundleTabInfo> pinnedBundles = new ArrayList<>();
    private int activeBundleIndex = lastActiveBundleIndex;

    private List<DisplayEntry> displayList = Collections.emptyList();

    private int selectedIndex = -1;

    private int scrollOffset = 0;

    private String searchText = "";
    private boolean searchActive = false;

    private String statusText = "";
    private int statusColor = GuiColors.SUCCESS;
    private long statusClearAt = 0;

    public GridState() {
        rebuildPinnedBundles();
    }

    public Scope getScope() { return scope; }

    public boolean isDiscover() { return scope == Scope.DISCOVER; }

    /**
     * Switches scope. Selection, scroll, and the search box are per-scope
     * concepts, so they reset rather than carrying a library filter into a server
     * query or vice versa.
     */
    public void setScope(Scope scope) {
        if (this.scope == scope) return;
        this.scope = scope;
        lastScope = scope;
        this.selectedIndex = -1;
        this.scrollOffset = 0;
        this.searchText = "";
        rebuildDisplayList();
    }

    public record BundleTabInfo(String id, String name) {}

    public List<BundleTabInfo> getPinnedBundles() { return Collections.unmodifiableList(pinnedBundles); }

    public int getActiveBundleIndex() { return activeBundleIndex; }

    /** -1 = All, 0+ = pinned bundle index */
    public void setActiveBundleIndex(int index) {
        this.activeBundleIndex = index;
        lastActiveBundleIndex = index;
        this.scrollOffset = 0;
        this.selectedIndex = -1;
        rebuildDisplayList();
    }

    public void nextBundle() {
        int max = pinnedBundles.size() - 1;
        setActiveBundleIndex(Math.min(activeBundleIndex + 1, max));
    }

    public void prevBundle() {
        setActiveBundleIndex(Math.max(activeBundleIndex - 1, -1));
    }

    public void pinBundle(String bundleId, String name) {
        if (pinnedBundles.stream().noneMatch(b -> b.id().equals(bundleId))) {
            pinnedBundles.add(new BundleTabInfo(bundleId, name));
        }
    }

    public void unpinBundle(String bundleId) {
        pinnedBundles.removeIf(b -> b.id().equals(bundleId));
        if (activeBundleIndex >= pinnedBundles.size()) {
            activeBundleIndex = -1;
        }
    }

    public boolean isBundlePinned(String bundleId) {
        return pinnedBundles.stream().anyMatch(b -> b.id().equals(bundleId));
    }

    private void rebuildPinnedBundles() {
        pinnedBundles.clear();
        List<BundleEntry> bundles = LibraryState.get().getBundles();
        for (int i = 0; i < Math.min(7, bundles.size()); i++) {
            BundleEntry b = bundles.get(i);
            pinnedBundles.add(new BundleTabInfo(b.id(), b.name()));
        }

        if (activeBundleIndex >= pinnedBundles.size()) {
            activeBundleIndex = -1;
            lastActiveBundleIndex = -1;
        }
    }

    public List<DisplayEntry> getDisplayList() { return displayList; }

    public void rebuildDisplayList() {
        List<DisplayEntry> result = new ArrayList<>();
        LibraryState state = LibraryState.get();
        String filter = searchText.toLowerCase().trim();

        if (scope == Scope.DISCOVER) {
            for (SchematicEntry s : com.schematicraft.lib.core.DiscoverState.get().getResults()) {
                result.add(new SchematicTileEntry(s, null));
            }
            this.displayList = result;
            if (selectedIndex >= getSchematicCount()) {
                selectedIndex = getSchematicCount() - 1;
            }
            return;
        }

        if (activeBundleIndex == -1) {
            for (BundleEntry bundle : state.getBundles()) {
                List<SchematicEntry> filtered = filterSchematics(bundle.schematics(), filter);
                if (!filtered.isEmpty()) {
                    result.add(new BundleHeaderEntry(bundle.id(), bundle.name(), filtered.size(),
                            isBundlePinned(bundle.id())));
                    for (SchematicEntry s : filtered) {
                        result.add(new SchematicTileEntry(s, bundle.id()));
                    }
                }
            }
            List<SchematicEntry> unbundledFiltered = filterSchematics(state.getUnbundled(), filter);
            if (!unbundledFiltered.isEmpty()) {
                result.add(new BundleHeaderEntry(null, "Unbundled", unbundledFiltered.size(), false));
                for (SchematicEntry s : unbundledFiltered) {
                    result.add(new SchematicTileEntry(s, null));
                }
            }
        } else {
            if (activeBundleIndex < pinnedBundles.size()) {
                String targetId = pinnedBundles.get(activeBundleIndex).id();
                for (BundleEntry bundle : state.getBundles()) {
                    if (bundle.id().equals(targetId)) {
                        List<SchematicEntry> filtered = filterSchematics(bundle.schematics(), filter);
                        for (SchematicEntry s : filtered) {
                            result.add(new SchematicTileEntry(s, bundle.id()));
                        }
                        break;
                    }
                }
            }
        }

        this.displayList = result;

        if (selectedIndex >= getSchematicCount()) {
            selectedIndex = getSchematicCount() - 1;
        }
    }

    private List<SchematicEntry> filterSchematics(List<SchematicEntry> schematics, String filter) {
        if (filter.isEmpty()) return schematics;
        List<SchematicEntry> result = new ArrayList<>();
        for (SchematicEntry s : schematics) {
            String title = s.title() != null ? s.title().toLowerCase() : "";
            if (title.contains(filter)) {
                result.add(s);
            }
        }
        return result;
    }

    public int getSelectedIndex() { return selectedIndex; }

    public void setSelectedIndex(int index) {
        this.selectedIndex = Math.max(-1, Math.min(index, getSchematicCount() - 1));
    }

    @Nullable
    public SchematicEntry getSelectedSchematic() {
        if (selectedIndex < 0) return null;
        int schematicIdx = 0;
        for (DisplayEntry entry : displayList) {
            if (entry instanceof SchematicTileEntry tile) {
                if (schematicIdx == selectedIndex) return tile.schematic();
                schematicIdx++;
            }
        }
        return null;
    }

    @Nullable
    public String getSelectedBundleId() {
        if (selectedIndex < 0) return null;
        int schematicIdx = 0;
        for (DisplayEntry entry : displayList) {
            if (entry instanceof SchematicTileEntry tile) {
                if (schematicIdx == selectedIndex) return tile.bundleId();
                schematicIdx++;
            }
        }
        return null;
    }

    public int getSchematicCount() {
        int count = 0;
        for (DisplayEntry entry : displayList) {
            if (entry instanceof SchematicTileEntry) count++;
        }
        return count;
    }

    /** Move selection by delta in the grid (handles row wrapping and bundle headers). */
    public void moveSelection(int cols, int dx, int dy) {
        int count = getSchematicCount();
        if (count == 0) return;

        if (selectedIndex < 0) {
            selectedIndex = 0;
            return;
        }

        if (dy == 0) {
            int newIndex = selectedIndex + dx;
            if (newIndex >= 0 && newIndex < count) {
                selectedIndex = newIndex;
            }
            return;
        }

        int col = 0;
        int row = 0;
        int schematicIdx = 0;
        int[] rows = new int[count];
        int[] colsArr = new int[count];

        for (DisplayEntry entry : displayList) {
            if (entry instanceof BundleHeaderEntry) {
                if (col > 0) {
                    row++;
                    col = 0;
                }
                row++;
            } else if (entry instanceof SchematicTileEntry) {
                rows[schematicIdx] = row;
                colsArr[schematicIdx] = col;
                schematicIdx++;

                col++;
                if (col >= cols) {
                    col = 0;
                    row++;
                }
            }
        }

        int currentRow = rows[selectedIndex];
        int currentCol = colsArr[selectedIndex];
        int targetRow = currentRow + dy;
        int targetCol = currentCol;

        int exactIdx = -1;
        for (int i = 0; i < count; i++) {
            if (rows[i] == targetRow && colsArr[i] == targetCol) {
                exactIdx = i;
                break;
            }
        }

        if (exactIdx >= 0) {
            selectedIndex = exactIdx;
        } else {
            int searchRow = targetRow + dy;
            int maxRow = rows[count - 1];
            int minRow = rows[0];
            int bestIdx = -1;

            while (searchRow >= minRow && searchRow <= maxRow) {
                for (int i = 0; i < count; i++) {
                    if (rows[i] == searchRow && colsArr[i] == targetCol) {
                        bestIdx = i;
                        break;
                    }
                }
                if (bestIdx != -1) break;
                searchRow += dy;
            }

            if (bestIdx >= 0) {
                selectedIndex = bestIdx;
            } else {
                int fallbackIdx = -1;
                int fallbackRow = targetRow;
                while (fallbackRow >= minRow && fallbackRow <= maxRow) {
                    int lastOnRow = -1;
                    for (int i = 0; i < count; i++) {
                        if (rows[i] == fallbackRow) {
                            lastOnRow = i;
                        }
                    }
                    if (lastOnRow >= 0) {
                        fallbackIdx = lastOnRow;
                        break;
                    }
                    fallbackRow += dy;
                }
                if (fallbackIdx >= 0) {
                    selectedIndex = fallbackIdx;
                }
            }
        }
    }

    public int getScrollOffset() { return scrollOffset; }
    public void setScrollOffset(int offset) { this.scrollOffset = Math.max(0, offset); }

    public void scroll(int delta) {
        this.scrollOffset = Math.max(0, scrollOffset + delta);
    }

    public void clampScroll(int maxScroll) {
        this.scrollOffset = Math.min(scrollOffset, Math.max(0, maxScroll));
    }

    public String getSearchText() { return searchText; }

    public void setSearchText(String text) {
        if (!text.equals(this.searchText)) {
            this.searchText = text;
            this.scrollOffset = 0;
            rebuildDisplayList();
        }
    }

    public boolean isSearchActive() { return searchActive; }
    public void setSearchActive(boolean active) { this.searchActive = active; }

    public String getStatusText() { return statusText; }

    public int getStatusColor() { return statusColor; }

    /** Shows a status message. A duration of 0 means it stays until replaced. */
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

    /** Called when library data changes (loaded, refreshed). */
    public void onLibraryUpdated() {
        rebuildPinnedBundles();
        rebuildDisplayList();
    }
}
