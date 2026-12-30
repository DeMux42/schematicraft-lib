package com.schematicraft.lib.client.gui;

import com.mojang.logging.LogUtils;
import com.schematicraft.lib.client.CameraMode;
import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.client.ThumbnailCache;
import com.schematicraft.lib.client.preview.SchematicPreviewRenderer;
import com.schematicraft.lib.client.screen.ApiKeyScreen;
import com.schematicraft.lib.config.ModConfig;
import com.schematicraft.lib.core.ApiFailure;
import com.schematicraft.lib.core.BundleEntry;
import com.schematicraft.lib.core.DiscoverSearch;
import com.schematicraft.lib.core.DiscoverState;
import com.schematicraft.lib.core.DoubleClick;
import com.schematicraft.lib.core.FocusRing;
import com.schematicraft.lib.core.HeldKeys;
import com.schematicraft.lib.core.ImageScale;
import com.schematicraft.lib.core.LibraryLayout;
import com.schematicraft.lib.core.LibraryState;
import com.schematicraft.lib.core.RowLayout;
import com.schematicraft.lib.core.SchematicEntry;
import com.schematicraft.lib.network.SchematiCraftAPIWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

public class LibraryScreen extends Screen implements SchematicraftScreen, SchematicLoader.Display {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int TOOLTIP_WRAP_W = 220;
    private static final int SOURCE_REFRESH_TICKS = 10;
    private static final int NUMBERED_BUNDLES = 7;
    private static final int SCROLLBAR_THUMB_MIN_H = 20;
    private static final double DRAG_THRESHOLD = 3;
    private static final int RETRY_PAD = 12;
    private static final int RETRY_H = 20;
    private static final int FAILURE_STRIP_H = 36;

    private LibraryLayout layout;
    private LibraryLayout.Tabs tabs;
    private LibraryLayout.Card uploadCard;
    @Nullable private LibraryLayout.Bar bar;
    private LibraryLayout.StatusBar statusBar;
    private LibraryLayout.Box grid;
    private LibraryLayout.Box scrollbar;
    private RowLayout.Metrics tiles;

    private final GridState gridState = new GridState();
    private final EditorJourney journey;
    private final TargetDevice targetDevice;
    private final SchematicLoader loader;
    @Nullable private String loadBlocker;

    private EditBox searchField;
    private Button retryButton;

    private final DiscoverSearch discoverSearch = new DiscoverSearch(DiscoverState.get());
    private HeldKeys heldKeys = new HeldKeys(Set.of());

    private final DoubleClick tileClicks = new DoubleClick();
    private boolean uploadReady = false;
    private int sourceRefreshIn = 0;

    private List<Component> pendingTooltip = null;
    private int tooltipX, tooltipY;

    @Nullable private PopupMenu moreBundles;

    private long libraryRevision = -1;
    private long discoverRevision = -1;
    private long accountGeneration = ClientAccount.session().generation();
    private boolean showsLibraryProgress = false;

    private boolean previewExpanded = false;
    private boolean previewPressed = false;
    private double previewDragged = 0;

    private static final int ACTION_NONE = FocusRing.NONE;
    private static final int ACTION_UPLOAD = 0;
    private static final int ACTION_RETRY = 1;
    private static final int ACTION_LOAD = 2;
    private static final int ACTION_PALETTE = 3;
    private static final int ACTION_ADD_SCREENSHOTS = 4;
    private static final int ACTION_SCOPE = 5;
    private static final int ACTION_MORE_BUNDLES = 6;
    private static final int ACTION_API_KEY = 7;
    private static final int ACTION_COUNT = 8;
    private int actionFocus = ACTION_NONE;
    private GridState.Scope focusedScope = GridState.Scope.DISCOVER;

    public LibraryScreen(EditorJourney journey) {
        super(Component.literal("Schematicraft Library"));
        this.journey = journey.resolveLive();
        this.targetDevice = this.journey.target();
        this.loader = new SchematicLoader(this, this.journey, this);
    }

    public LibraryScreen() {
        this(EditorJourney.resolveHeld());
    }

    @Override
    protected void init() {
        super.init();

        moreBundles = null;
        layout = new LibraryLayout(this.width, this.height, this.font::width);
        grid = layout.grid();
        scrollbar = layout.scrollbar();
        tiles = layout.tiles();

        LibraryLayout.Box search = layout.search(uploadCard());
        searchField = new EditBox(this.font, search.x(), search.y(), search.w(), search.h(),
                Component.literal(""));
        searchField.setMaxLength(100);
        searchField.setValue(gridState.getSearchText());
        searchField.setResponder(text -> {
            if (!gridState.setSearchText(text)) return;
            discoverSearch.edit(System.currentTimeMillis());
            gridState.setViewHeight(gridViewHeight());
            actionFocus = ACTION_NONE;
        });
        searchField.setCanLoseFocus(false);
        searchField.setFocused(true);
        this.addRenderableWidget(searchField);
        this.setInitialFocus(searchField);

        int retryW = this.font.width(Words.RETRY) + RETRY_PAD;
        retryButton = Button.builder(Component.literal(Words.RETRY), b -> retryVisibleFailure())
                .bounds((this.width - retryW) / 2, 0, retryW, RETRY_H).build();

        if (LibraryState.get().needsLoad() && ModConfig.hasApiKey()) loadLibrary();
        gridState.setLayout(tiles, gridViewHeight());
        refreshReadiness();
        arrange();

        if (handoffStatus != null) {
            setStatus(handoffStatus, handoffStatusColor, handoffStatusDurationMs);
            handoffStatus = null;
        } else {
            String notice = journey.takeOpeningNotice();
            if (notice != null) setStatus(notice, GuiColors.WARNING, 8000);
        }
    }

    private void arrange() {
        tabs = layout.tabs("Discover", "My Library", "All",
                gridState.getPinnedBundles().stream().map(GridState.BundleTabInfo::name).toList(),
                Words.API_KEY);
        uploadCard = uploadCard();
        searchField.setWidth(layout.search(uploadCard).w());

        SchematicEntry selected = gridState.getSelectedSchematic();
        bar = selected == null ? null : layout.bar(titleOf(selected), detailsOf(selected),
                targetDevice.getLoadButtonText(), loadDetail(), loadIcons().size(),
                "Palette", isOwn(selected) ? Words.ADD_SCREENSHOTS : null);

        int count = gridState.getSchematicCount();
        statusBar = layout.status(count + " schematic" + (count != 1 ? "s" : ""),
                "Type: filter | Arrows: navigate | Enter: load | Esc: back",
                gridState.getStatusText());
        if (actionFocus != ACTION_NONE && !isActionShown(actionFocus)) actionFocus = ACTION_NONE;
    }

    private LibraryLayout.Card uploadCard() {
        return layout.upload(uploadLabel(), !uploadIcon().isEmpty());
    }

    private String searchHint() {
        return gridState.isDiscover() ? Words.SEARCH_HINT : Words.LIBRARY_SEARCH_HINT;
    }

    private static String titleOf(SchematicEntry schematic) {
        return schematic.title() != null ? schematic.title() : "Untitled";
    }

    private static boolean isOwn(@Nullable SchematicEntry schematic) {
        return schematic != null && LibraryState.get().isKnownToOwn(schematic.id());
    }

    private String detailsOf(SchematicEntry selected) {
        List<String> details = new ArrayList<>();
        if (gridState.isDiscover()) {
            details.add(selected.ownerName() != null ? "by " + selected.ownerName() : "public");
        } else {
            String bundleId = gridState.getSelectedBundleId();
            String bundleName = bundleId != null ? findBundleName(bundleId) : "Unbundled";
            if (bundleName != null) details.add(bundleName);
        }
        if (selected.hasBlockCount()) details.add(formatCount(selected.blockCount()) + " blocks");
        if (selected.hasDimensions()) details.add(selected.dimensionsLabel());
        return String.join("  ", details);
    }

    @Nullable
    private TargetCatalog.Entry targetEntry() {
        return TargetCatalog.get(targetDevice.getType());
    }

    private String loadDetail() {
        TargetCatalog.Entry entry = targetEntry();
        if (entry == null) return "Browse only";
        if (loadBlocker == null) return entry.label();
        boolean awaitsItem = targetDevice.isAvailable() && entry.hasReceiver()
                && !Words.TARGET_CHANGED.equals(loadBlocker) && entry.receiverStack().isEmpty();
        return awaitsItem ? entry.receiver().emptyHint() : Words.UNAVAILABLE;
    }

    private List<ItemStack> loadIcons() {
        TargetCatalog.Entry entry = targetEntry();
        if (entry == null) return List.of(ItemStack.EMPTY);
        return targetDevice.isAvailable() && entry.hasReceiver()
                ? List.of(entry.icon(), entry.receiverStack()) : List.of(entry.icon());
    }

    @Nullable
    private UploadSource shownUploadSource() {
        var draftBuild = UploadScreen.DESK.draft().build();
        return UploadScreen.DESK.holdsWork() && draftBuild != null
                ? draftBuild.source() : journey.uploadSource();
    }

    private ItemStack uploadIcon() {
        UploadSource source = shownUploadSource();
        if (source != null) return source.icon();
        TargetCatalog.Entry entry = targetEntry();
        return entry != null ? entry.icon() : ItemStack.EMPTY;
    }

    private String uploadLabel() {
        if (UploadScreen.DESK.holdsWork()) return Words.RESUME_UPLOAD;
        UploadSource source = journey.uploadSource();
        TargetCatalog.Entry entry = targetEntry();
        String tool = source != null ? source.displayName() : entry != null ? entry.label() : null;
        return tool == null ? "Upload" : "Upload from " + tool;
    }

    private static String handoffStatus = null;
    private static int handoffStatusColor = GuiColors.SUCCESS;
    private static int handoffStatusDurationMs = 4000;

    public static void queueStatus(String text, int color, int durationMs) {
        handoffStatus = text;
        handoffStatusColor = color;
        handoffStatusDurationMs = durationMs;
    }

    static void announce(String text, int color) {
        if (Minecraft.getInstance().screen instanceof LibraryScreen library) {
            library.setStatus(text, color, 4000);
        } else {
            queueStatus(text, color, 4000);
        }
    }

    public static void forgetAccount() {
        handoffStatus = null;
        GridState.forgetAccount();
        BuildScreenshots.ADDER.clear();
    }

    @Override
    public void tick() {
        super.tick();

        heldKeys.keepOnly(KeysHeldAtOpen::isDown);
        if (--sourceRefreshIn <= 0) refreshReadiness();

        if (LibraryState.get().needsLoad() && ModConfig.hasApiKey()) loadLibrary();
        syncGrid();
        if (gridState.isDiscover()) tickDiscover();
        gridState.setViewHeight(gridViewHeight());
        gridState.tickStatus();
    }

    @Override
    public void added() {
        heldKeys = KeysHeldAtOpen.capture();
    }

    private void refreshReadiness() {
        sourceRefreshIn = SOURCE_REFRESH_TICKS;
        UploadSource source = journey.uploadSource();
        uploadReady = source != null && source.isReady();
        loadBlocker = journey.loadBlocker();
    }

    private int gridViewHeight() {
        boolean coversTiles = visibleFailure() != null && gridState.getSchematicCount() > 0;
        return coversTiles ? grid.h() - FAILURE_STRIP_H : grid.h();
    }

    private boolean syncGrid() {
        long generation = ClientAccount.session().generation();
        LibraryState library = LibraryState.get();
        DiscoverState discover = DiscoverState.get();
        boolean accountChanged = accountGeneration != generation;
        boolean libraryChanged = libraryRevision != library.revision();
        boolean discoverChanged = discoverRevision != discover.revision();
        if (!accountChanged && !libraryChanged && !discoverChanged) return false;

        accountGeneration = generation;
        libraryRevision = library.revision();
        discoverRevision = discover.revision();
        moreBundles = null;
        if (accountChanged) {
            previewExpanded = false;
            showScopeText();
        }

        gridState.refresh();
        gridState.setViewHeight(gridViewHeight());
        if (gridState.getSelectedIndex() < 0) gridState.setSelectedIndex(0);
        if (libraryChanged) endLibraryProgress(library);
        return true;
    }

    private void endLibraryProgress(LibraryState library) {
        if (library.isLibraryLoading() || !showsLibraryProgress) return;
        showsLibraryProgress = false;
        if (!gridState.isDiscover()) gridState.clearStatus();
    }

    private void tickDiscover() {
        if (DiscoverState.get().needsLoad() && ModConfig.hasApiKey()) {
            fetchDiscover("", 1);
            return;
        }
        String query = discoverSearch.nextRequest(
                gridState.getSearchText(), System.currentTimeMillis());
        if (query != null) fetchDiscover(query, 1);
    }

    private void submitDiscoverSearch() {
        discoverSearch.submit();
        tickDiscover();
    }

    private void fetchDiscover(String query, int page) {
        if (!ModConfig.hasApiKey()) return;

        DiscoverState discover = DiscoverState.get();
        long ticket = discover.beginFetch(query, page);
        long session = ClientAccount.session().generation();
        if (page <= 1) {
            gridState.clearSelection();
            setStatus(query.isEmpty() ? "Loading popular schematics..." : "Searching...",
                    GuiColors.INFO, 0);
        }
        syncGrid();

        String sort = query.isEmpty() ? "popular" : null;

        SchematiCraftAPIWrapper.get().searchPublic(query, page, sort)
                .whenComplete((result, ex) -> Minecraft.getInstance().execute(() -> {
                    if (ex != null) {
                        failDiscover(ticket, session, ApiFailure.of(ex));
                        return;
                    }
                    if (!discover.addPage(ticket, result.results(), result.page(),
                            result.hasMore(), result.total())) return;
                    if (gridState.isDiscover()) gridState.clearStatus();
                }));
    }

    private void failDiscover(long ticket, long session, ApiFailure failure) {
        String message = failure.kind() == ApiFailure.Kind.THROTTLED
                ? "Too many searches, wait a moment" : Words.SEARCH_FAILED;
        if (!DiscoverState.get().setError(ticket, message)) return;
        if (gridState.isDiscover()) gridState.clearStatus();
        SchematiCraftAPIWrapper.get().rejectInvalidKey(session, failure);
    }

    @Nullable
    private String visibleFailure() {
        String listFailure = listFailure();
        if (listFailure != null) return listFailure;
        return BuildScreenshots.ADDER.hasFailed() ? Words.ADD_FAILED : null;
    }

    @Nullable
    private String listFailure() {
        if (!ModConfig.hasApiKey()) return null;
        if (gridState.isDiscover()) return DiscoverState.get().getError();
        return LibraryState.get().getLibraryError() != null ? Words.LIBRARY_FAILED : null;
    }

    private void retryVisibleFailure() {
        if (listFailure() != null) {
            retryFailedRequest();
        } else {
            BuildScreenshots.ADDER.retry();
        }
    }

    private void retryFailedRequest() {
        if (gridState.isDiscover()) {
            DiscoverState discover = DiscoverState.get();
            fetchDiscover(discover.getQuery(), discover.getRequestedPage());
        } else {
            loadLibrary();
        }
    }

    private void maybeLoadMoreDiscover() {
        DiscoverState discover = DiscoverState.get();
        if (!gridState.isDiscover() || !discover.canLoadMore()) return;

        if (gridState.getScrollOffset() >= gridState.getMaxScroll() - tiles.cellHeight()) {
            fetchDiscover(discover.getQuery(), discover.getPage() + 1);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        journey.returnToOrigin();
    }

    @Override
    public void removed() {
        loader.detach();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        pendingTooltip = null;
        syncGrid();
        arrange();

        graphics.fill(0, 0, this.width, this.height, GuiColors.SCREEN_BG);

        renderTabBar(graphics, mouseX, mouseY);

        super.render(graphics, mouseX, mouseY, partialTick);
        if (searchField.getValue().isEmpty()) {
            drawLine(graphics, layout.searchHint(searchHint(), layout.search(uploadCard)),
                    GuiColors.SEARCH_HINT);
        }

        renderUpload(graphics, mouseX, mouseY);

        renderGrid(graphics, mouseX, mouseY);

        renderBottomBar(graphics, mouseX, mouseY);

        renderStatusBar(graphics, mouseX, mouseY);

        if (moreBundles != null) {
            moreBundles.render(graphics, this.font);
        } else if (pendingTooltip != null && !previewExpanded) {
            graphics.renderComponentTooltip(this.font, pendingTooltip, tooltipX, tooltipY);
        }

        renderPreviewOverlay(graphics, mouseX, mouseY);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    private void renderTabBar(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(0, 0, this.width, LibraryLayout.TAB_BAR_H, GuiColors.PANEL_BG);
        graphics.fill(0, LibraryLayout.TAB_BAR_H - 1, this.width, LibraryLayout.TAB_BAR_H,
                GuiColors.BORDER_SEPARATOR);
        LibraryLayout.Box line = tabs.separator();
        graphics.fill(line.x(), line.y(), line.right(), line.bottom(), GuiColors.BORDER_SEPARATOR);

        boolean inLibrary = !gridState.isDiscover();
        int active = gridState.getActiveBundleIndex();
        renderTab(graphics, tabs.discover(), !inLibrary,
                GuiColors.TILE_SELECTED_BG, GuiColors.SELECTED, mouseX, mouseY);
        renderTab(graphics, tabs.library(), inLibrary,
                GuiColors.TILE_SELECTED_BG, GuiColors.SELECTED, mouseX, mouseY);
        renderBundleTab(graphics, tabs.all(), inLibrary && active == -1, mouseX, mouseY);
        if (tabs.all().box().contains(mouseX, mouseY)) {
            scheduleTooltip(List.of(
                    Component.literal("All schematics"),
                    Component.literal("\u00a78Ctrl+Tab / Ctrl+Shift+Tab to cycle")
            ), mouseX, mouseY);
        }

        List<GridState.BundleTabInfo> bundles = gridState.getPinnedBundles();
        for (int i = 0; i < tabs.bundles().size(); i++) {
            LibraryLayout.Flat tab = tabs.bundles().get(i);
            renderBundleTab(graphics, tab, inLibrary && active == i, mouseX, mouseY);
            if (tab.box().contains(mouseX, mouseY)) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(bundles.get(i).name()));
                if (i < NUMBERED_BUNDLES) {
                    lines.add(Component.literal("\u00a78Ctrl+" + (i + 1) + " to jump"));
                }
                scheduleTooltip(lines, mouseX, mouseY);
            }
        }
        if (tabs.more() != null) {
            renderBundleTab(graphics, tabs.more(),
                    inLibrary && active >= tabs.bundles().size(), mouseX, mouseY);
        }
        renderBundleTab(graphics, tabs.plus(), false, mouseX, mouseY);
        if (tabs.plus().box().contains(mouseX, mouseY)) {
            scheduleTooltip(List.of(Component.literal("New bundle")), mouseX, mouseY);
        }
        renderFlat(graphics, tabs.apiKey(), ACTION_API_KEY);
        if (tabs.apiKey().box().contains(mouseX, mouseY)) {
            scheduleTooltip(List.of(Component.literal(Words.CHANGE_API_KEY)), mouseX, mouseY);
        }

        if (actionFocus == ACTION_SCOPE) {
            drawBorder(graphics, (focusedScope == GridState.Scope.DISCOVER
                    ? tabs.discover() : tabs.library()).box(), GuiColors.SELECTED);
        } else if (actionFocus == ACTION_MORE_BUNDLES) {
            drawBorder(graphics, tabs.more().box(), GuiColors.SELECTED);
        }
    }

    private void renderBundleTab(GuiGraphics graphics, LibraryLayout.Flat tab, boolean active,
                                 int mouseX, int mouseY) {
        renderTab(graphics, tab, active,
                GuiColors.BUNDLE_TAB_ACTIVE_BG, GuiColors.BUNDLE_TAB_ACTIVE, mouseX, mouseY);
    }

    private void renderTab(GuiGraphics graphics, LibraryLayout.Flat tab, boolean active,
                           int activeFill, int activeText, int mouseX, int mouseY) {
        LibraryLayout.Box box = tab.box();
        if (active || box.contains(mouseX, mouseY)) {
            graphics.fill(box.x(), box.y(), box.right(), box.bottom(),
                    active ? activeFill : GuiColors.TILE_HOVER_BG);
        }
        drawLine(graphics, tab.label(), active ? activeText : GuiColors.TEXT_SECONDARY);
    }

    private void openMoreBundles() {
        int first = tabs.bundles().size();
        int active = gridState.isDiscover() ? -1 : gridState.getActiveBundleIndex();
        List<PopupMenu.Row> rows = new ArrayList<>();
        List<GridState.BundleTabInfo> bundles = gridState.getPinnedBundles();
        for (int i = first; i < bundles.size(); i++) {
            int bundle = i;
            rows.add(new PopupMenu.Row(bundles.get(i).name(),
                    i == active ? GuiColors.BUNDLE_TAB_ACTIVE : GuiColors.TEXT_PRIMARY,
                    () -> selectBundle(bundle)));
        }
        LibraryLayout.Box anchor = layout.bundleMenuAnchor(tabs.more());
        moreBundles = new PopupMenu(anchor.x(), anchor.right(), anchor.y(), anchor.bottom(),
                this.height, rows, Math.max(0, active - first));
    }

    private void closeMoreBundlesAndPick(int row) {
        PopupMenu closing = moreBundles;
        moreBundles = null;
        if (row >= 0) closing.pick(row);
    }

    private void switchScope(GridState.Scope scope) {
        if (gridState.getScope() == scope) return;

        gridState.setScope(scope);
        gridState.setViewHeight(gridViewHeight());
        actionFocus = ACTION_NONE;
        tileClicks.reset();
        gridState.clearStatus();
        showScopeText();
        if (gridState.getSelectedIndex() < 0) gridState.setSelectedIndex(0);
    }

    private void showScopeText() {
        if (searchField == null) return;
        searchField.setValue(gridState.getSearchText());
    }

    private void renderGrid(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.enableScissor(0, grid.y(), scrollbar.x(), grid.bottom());

        List<GridState.DisplayEntry> displayList = gridState.getDisplayList();
        int scrollOffset = gridState.getScrollOffset();

        for (RowLayout.Row row : gridState.getLayout()
                .visible(scrollOffset, scrollOffset + grid.h())) {
            int y = grid.y() - scrollOffset + row.top();
            if (displayList.get(row.firstEntry()) instanceof GridState.BundleHeaderEntry header) {
                graphics.fill(grid.x(), y + 2, grid.right(), y + LibraryLayout.BUNDLE_HEADER_H - 2,
                        GuiColors.BUNDLE_HEADER_DIM);
                graphics.drawString(this.font, truncateToWidth(
                                header.name() + " (" + header.count() + ")", grid.w() - 8),
                        grid.x() + 4, y + 4, GuiColors.BUNDLE_HEADER, false);
                continue;
            }
            for (int i = 0; i < row.tiles(); i++) {
                renderTile(graphics,
                        (GridState.SchematicTileEntry) displayList.get(row.firstEntry() + i),
                        tiles.left() + i * (tiles.cellWidth() + tiles.gap()), y,
                        row.firstTile() + i, mouseX, mouseY);
            }
        }

        String failure = visibleFailure();
        boolean listFailed = listFailure() != null;
        if (!listFailed && displayList.isEmpty()) renderGridPlaceholder(graphics);
        if (failure != null) {
            renderFailure(graphics, failure, listFailed && displayList.isEmpty(), mouseX, mouseY);
        } else if (!displayList.isEmpty() && gridState.isDiscover()
                && DiscoverState.get().isLoading()) {
            graphics.drawCenteredString(this.font, "Loading more...",
                    this.width / 2, grid.bottom() - 14, GuiColors.TEXT_DIM);
        }

        graphics.disableScissor();

        renderScrollbar(graphics, mouseX, mouseY);
    }

    private void renderFailure(GuiGraphics graphics, String failure, boolean centered,
                               int mouseX, int mouseY) {
        int top = centered
                ? grid.y() + (grid.h() - FAILURE_STRIP_H) / 2
                : grid.bottom() - FAILURE_STRIP_H;
        if (!centered) {
            graphics.fill(0, top, scrollbar.x(), grid.bottom(), GuiColors.STATUS_BAR_BG);
        }
        graphics.drawCenteredString(this.font,
                truncateToWidth(failure, grid.w()), this.width / 2, top + 3, GuiColors.ERROR);
        retryButton.setY(top + FAILURE_STRIP_H - RETRY_H - 1);
        retryButton.setFocused(actionFocus == ACTION_RETRY);
        retryButton.render(graphics, mouseX, mouseY, 0);
    }

    private void renderGridPlaceholder(GuiGraphics graphics) {
        int cx = this.width / 2;
        int cy = grid.y() + grid.h() / 2;

        if (!ModConfig.hasApiKey()) {
            graphics.drawCenteredString(this.font, "Set your API key to get started",
                    cx, cy, GuiColors.TEXT_SECONDARY);
            return;
        }

        if (gridState.isDiscover()) {
            DiscoverState d = DiscoverState.get();
            if (!d.isLoaded()) {
                graphics.drawCenteredString(this.font, "Loading public schematics...",
                        cx, cy, GuiColors.TEXT_SECONDARY);
            } else if (!d.getQuery().isEmpty()) {
                graphics.drawCenteredString(this.font, truncateToWidth(
                                "No public schematics match \"" + d.getQuery() + "\"", grid.w()),
                        cx, cy - 6, GuiColors.TEXT_SECONDARY);
                graphics.drawCenteredString(this.font, "Clear the box to browse popular builds",
                        cx, cy + 6, GuiColors.TEXT_DIM);
            } else {
                graphics.drawCenteredString(this.font, "No public schematics found",
                        cx, cy, GuiColors.TEXT_SECONDARY);
            }
            return;
        }

        if (!gridState.getSearchText().isEmpty()) {
            graphics.drawCenteredString(this.font, "Nothing in your library matches",
                    cx, cy, GuiColors.TEXT_SECONDARY);
        } else if (LibraryState.get().isLibraryLoading()) {
            graphics.drawCenteredString(this.font, "Loading your library...",
                    cx, cy, GuiColors.TEXT_SECONDARY);
        } else {
            graphics.drawCenteredString(this.font, "Your library is empty",
                    cx, cy - 6, GuiColors.TEXT_SECONDARY);
            if (uploadReady) {
                graphics.drawCenteredString(this.font, "Upload a build, or grab one from Discover",
                        cx, cy + 6, GuiColors.TEXT_DIM);
            }
        }
    }

    private void renderTile(GuiGraphics graphics, GridState.SchematicTileEntry tile,
                            int x, int y, int schematicIdx, int mouseX, int mouseY) {
        SchematicEntry schematic = tile.schematic();
        boolean selected = schematicIdx == gridState.getSelectedIndex();
        boolean hovered = getTileIndexAt(mouseX, mouseY) == schematicIdx;
        int tileSize = tiles.cellWidth();
        int tileThumbH = LibraryLayout.pictureHeight(tileSize);

        int bg = selected ? GuiColors.TILE_SELECTED_BG
                : (hovered ? GuiColors.TILE_HOVER_BG : GuiColors.TILE_BG);
        int border = selected ? GuiColors.TILE_SELECTED_BORDER
                : (hovered ? GuiColors.TILE_HOVER_BORDER : GuiColors.TILE_BORDER);

        graphics.fill(x, y, x + tileSize, y + tileThumbH, bg);
        drawBorder(graphics, new LibraryLayout.Box(x, y, tileSize, tileThumbH), border);

        ResourceLocation tex = ThumbnailCache.get().getTexture(
                schematic.id(), schematic.thumbnailUrl());
        if (tex != null) {
            graphics.blit(tex, x + 1, y + 1, 0, 0,
                    tileSize - 2, tileThumbH - 2, tileSize - 2, tileThumbH - 2);
        } else {
            graphics.fill(x + 1, y + 1, x + tileSize - 1, y + tileThumbH - 1, 0xFF0A0A0A);
            if (schematic.thumbnailUrl() != null && !schematic.thumbnailUrl().isEmpty()) {
                int dotCount = (int) ((System.currentTimeMillis() / 500) % 4);
                String dots = ".".repeat(dotCount);
                graphics.drawCenteredString(this.font, dots,
                        x + tileSize / 2, y + tileThumbH / 2 - 4, GuiColors.TEXT_DIM);
            } else {
                graphics.drawCenteredString(this.font, "No image",
                        x + tileSize / 2, y + tileThumbH / 2 - 4, GuiColors.TEXT_DIM);
            }
        }

        String name = titleOf(schematic);
        LoadLimits tileLimits = getLoadLimits(targetDevice);
        boolean tileTooBig = tileLimits.isTooBig(schematic.blockCount(), schematic.boxCells());
        boolean tileOverSoft = schematic.hasBlockCount()
                && tileLimits.exceedsSoft(schematic.blockCount());
        if (schematic.hasBlockCount()) {
            name += " (" + formatCountShort(schematic.blockCount()) + ")";
        }
        String truncated = truncateToWidth(name, tileSize - 4);
        int nameColor = tileTooBig ? GuiColors.ERROR
                : (selected ? GuiColors.SELECTED
                : (hovered ? GuiColors.HOVER_TEXT
                : (tileOverSoft ? GuiColors.WARNING : GuiColors.TILE_NAME)));
        graphics.drawString(this.font, truncated, x + 2, y + tileThumbH + 2, nameColor, false);

        if (hovered) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(Component.literal(titleOf(schematic)));
            if (schematic.description() != null && !schematic.description().isEmpty()) {
                tooltip.add(Component.literal(
                        "\u00a77" + truncate(schematic.description(), 50)));
            }
            if (tile.bundleId() != null) {
                String bundleName = findBundleName(tile.bundleId());
                if (bundleName != null) {
                    tooltip.add(Component.literal("\u00a7eBundle: " + bundleName));
                }
            }
            if (schematic.downloadCount() > 0) {
                tooltip.add(Component.literal(
                        "\u00a78" + schematic.downloadCount() + " downloads"));
            }
            if (schematic.hasDimensions()) {
                tooltip.add(Component.literal("\u00a78" + schematic.dimensionsLabel()));
            }
            if (schematic.hasBlockCount()) {
                LoadLimits limits = getLoadLimits(targetDevice);
                int count = schematic.blockCount();
                if (limits.isTooBig(count, schematic.boxCells())) {
                    tooltip.add(Component.literal("\u00a7c" + formatCount(count)
                            + " blocks, too big for " + targetDevice.getDisplayName()));
                } else if (limits.exceedsSoft(count)) {
                    tooltip.add(Component.literal("\u00a7e" + formatCount(count)
                            + " blocks, above " + targetDevice.getDisplayName() + " limit"));
                } else {
                    tooltip.add(Component.literal("\u00a78" + formatCount(count) + " blocks"));
                }
            }
            scheduleTooltip(tooltip, mouseX, mouseY);
        }
    }

    private void renderScrollbar(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(scrollbar.x(), scrollbar.y(), scrollbar.right(), scrollbar.bottom(),
                GuiColors.SCROLLBAR_TRACK);

        int maxScroll = gridState.getMaxScroll();
        if (maxScroll <= 0) return;

        int thumbHeight = Math.max(SCROLLBAR_THUMB_MIN_H,
                scrollbar.h() * grid.h() / (grid.h() + maxScroll));
        int thumbY = scrollbar.y() + (scrollbar.h() - thumbHeight)
                * gridState.getScrollOffset() / maxScroll;
        LibraryLayout.Box thumb = new LibraryLayout.Box(
                scrollbar.x(), thumbY, scrollbar.w(), thumbHeight);
        graphics.fill(thumb.x(), thumb.y(), thumb.right(), thumb.bottom(),
                thumb.contains(mouseX, mouseY)
                        ? GuiColors.SCROLLBAR_THUMB_HOVER : GuiColors.SCROLLBAR_THUMB);
    }

    private void renderUpload(GuiGraphics graphics, int mouseX, int mouseY) {
        boolean resumes = UploadScreen.DESK.holdsWork();
        boolean enabled = resumes || uploadReady;
        ButtonColors colors = enabled ? ButtonColors.UPLOAD : ButtonColors.DISABLED;
        renderCard(graphics, uploadCard, colors, colors.text(), false, enabled,
                List.of(uploadIcon()));
        renderFocusRing(graphics, ACTION_UPLOAD, uploadCard.box());
        if (!uploadCard.box().contains(mouseX, mouseY)) return;

        UploadSource source = shownUploadSource();
        List<Component> lines = new ArrayList<>();
        if (!enabled) {
            lines.add(Component.literal("Upload unavailable"));
            lines.add(Component.literal("\u00a78" + (source == null
                    ? "No upload source here" : source.emptyHint())));
        } else if (source != null
                && (resumes || !uploadCard.action().text().equals(uploadLabel()))) {
            lines.add(Component.literal("From " + source.displayName()));
        }
        lines.add(Component.literal("\u00a78Shortcut: Ctrl+U"));
        scheduleTooltip(lines, mouseX, mouseY);
    }

    private void renderBottomBar(GuiGraphics graphics, int mouseX, int mouseY) {
        int barY = layout.barTop();
        graphics.fill(0, barY, this.width, this.height - LibraryLayout.STATUS_BAR_H,
                GuiColors.BOTTOM_BAR_BG);
        graphics.fill(0, barY, this.width, barY + 1, GuiColors.BORDER_SEPARATOR);

        SchematicEntry selected = gridState.getSelectedSchematic();
        if (bar == null || selected == null) {
            drawLine(graphics, layout.barMessage(Words.SELECT_FIRST), GuiColors.TILE_NAME);
            return;
        }

        if (bar.preview() != null) renderPreview(graphics, selected, bar.preview(), mouseX, mouseY);
        drawLine(graphics, bar.title(), GuiColors.SELECTED);
        if (bar.details() != null) drawLine(graphics, bar.details(), detailsColor(selected));

        renderLoad(graphics, selected, mouseX, mouseY);

        renderFlat(graphics, bar.palette(), ACTION_PALETTE);
        if (bar.palette().box().contains(mouseX, mouseY)) {
            scheduleTooltip(List.of(
                    Component.literal("Change block palette"),
                    Component.literal("\u00a78Swap blocks before loading"),
                    Component.literal("\u00a78Shortcut: Ctrl+P")
            ), mouseX, mouseY);
        }
        if (bar.addScreenshots() != null) {
            renderFlat(graphics, bar.addScreenshots(), ACTION_ADD_SCREENSHOTS);
            if (bar.addScreenshots().box().contains(mouseX, mouseY)) {
                scheduleTooltip(List.of(Component.literal("\u00a78" + Words.CAMERA_SHORTCUT)),
                        mouseX, mouseY);
            }
        }
    }

    private void renderPreview(GuiGraphics graphics, SchematicEntry selected,
                               LibraryLayout.Box preview, int mouseX, int mouseY) {
        graphics.fill(preview.x(), preview.y(), preview.right(), preview.bottom(), 0xFF0A0A0A);
        if (!canExpandPreview()) {
            renderThumbnailPreview(graphics, selected, preview);
            return;
        }
        graphics.flush();
        SchematicPreviewRenderer.get().renderAutoRotate(graphics, selected.id(),
                preview.x() + 1, preview.y() + 1, preview.w() - 2, preview.h() - 2);
        if (preview.contains(mouseX, mouseY)) {
            drawBorder(graphics, preview, GuiColors.SELECTED);
            scheduleTooltip(List.of(Component.literal("Click to expand")), mouseX, mouseY);
        }
    }

    private int detailsColor(SchematicEntry selected) {
        LoadLimits limits = getLoadLimits(targetDevice);
        if (limits.isTooBig(selected.blockCount(), selected.boxCells())) return GuiColors.ERROR;
        return limits.exceedsSoft(selected.blockCount()) ? GuiColors.WARNING : GuiColors.TILE_NAME;
    }

    private void renderLoad(GuiGraphics graphics, SchematicEntry selected, int mouseX, int mouseY) {
        String refusal = visibleLoadRefusal(selected);
        boolean enabled = refusal == null && !loader.isRunning();
        boolean warns = loadBlocker != null && targetEntry() != null;
        renderCard(graphics, bar.load(), enabled ? ButtonColors.PRIMARY : ButtonColors.DISABLED,
                warns ? GuiColors.WARNING : enabled ? GuiColors.TEXT_PRIMARY : GuiColors.TILE_NAME,
                true, enabled, loadIcons());
        renderFocusRing(graphics, ACTION_LOAD, bar.load().box());
        if (!bar.load().box().contains(mouseX, mouseY)) return;

        if (refusal == null) {
            scheduleTooltip(List.of(
                    Component.literal(targetDevice.getLoadButtonText()),
                    Component.literal("\u00a77" + targetDevice.getDestinationHint()),
                    Component.literal("\u00a78Enter to load"),
                    Component.literal("\u00a78Mode: " + targetDevice.getModeLabel())
            ), mouseX, mouseY);
        } else {
            List<Component> lines = wrapTooltip(refusal);
            if (setupHelpUrl() != null) {
                lines.add(Component.literal("\u00a7b" + Words.SETUP_HELP));
            }
            scheduleTooltip(lines, mouseX, mouseY);
        }
    }

    private void renderFlat(GuiGraphics graphics, LibraryLayout.Flat button, int action) {
        renderButton(graphics, button.box(), ButtonColors.PLAIN);
        drawLine(graphics, button.label(), ButtonColors.PLAIN.text());
        renderFocusRing(graphics, action, button.box());
    }

    private void renderFocusRing(GuiGraphics graphics, int action, LibraryLayout.Box box) {
        if (actionFocus != action) return;
        graphics.renderOutline(box.x() - 1, box.y() - 1, box.w() + 2, box.h() + 2,
                GuiColors.SELECTED);
    }

    private record ButtonColors(int fill, int border, int text) {
        static final ButtonColors PRIMARY = new ButtonColors(GuiColors.BTN_PRIMARY_BG,
                GuiColors.BTN_PRIMARY_BORDER, GuiColors.BTN_PRIMARY_TEXT);
        static final ButtonColors UPLOAD = new ButtonColors(GuiColors.BTN_UPLOAD_BG,
                GuiColors.BTN_UPLOAD_BORDER, GuiColors.BTN_UPLOAD_TEXT);
        static final ButtonColors PLAIN = new ButtonColors(GuiColors.BTN_BG,
                GuiColors.BTN_BORDER, GuiColors.BTN_TEXT);
        static final ButtonColors DISABLED = new ButtonColors(GuiColors.BTN_DISABLED_BG,
                GuiColors.BTN_DISABLED_BORDER, GuiColors.BTN_DISABLED_TEXT);
    }

    private static void renderButton(GuiGraphics graphics, LibraryLayout.Box box,
                                     ButtonColors colors) {
        graphics.fill(box.x(), box.y(), box.right(), box.bottom(), colors.fill());
        drawBorder(graphics, box, colors.border());
    }

    private void renderCard(GuiGraphics graphics, LibraryLayout.Card card, ButtonColors colors,
                            int detailColor, boolean pointsDown, boolean enabled,
                            List<ItemStack> stacks) {
        renderButton(graphics, card.box(), colors);
        renderArrow(graphics, card.arrowX(), card.arrowY(), pointsDown, colors.text());
        for (int i = 0; i < card.icons().size(); i++) {
            LibraryLayout.Box icon = card.icons().get(i);
            if (i > 0) {
                graphics.fill(icon.x() - 4, icon.y() + 7, icon.x() - 1, icon.y() + 9,
                        enabled ? GuiColors.SUCCESS : GuiColors.LINK_OFF);
            }
            renderSlot(graphics, icon, stacks.get(i), enabled);
        }
        drawLine(graphics, card.action(), colors.text());
        if (card.detail() != null) drawLine(graphics, card.detail(), detailColor);
    }

    private void renderSlot(GuiGraphics graphics, LibraryLayout.Box slot, ItemStack stack,
                            boolean enabled) {
        if (!stack.isEmpty()) {
            if (enabled) {
                graphics.fill(slot.x() - 1, slot.y() - 1, slot.right() + 1, slot.bottom() + 1,
                        GuiColors.SLOT_READY);
            }
            if (!previewExpanded) graphics.renderItem(stack, slot.x(), slot.y());
            return;
        }
        boolean hasTarget = targetEntry() != null;
        graphics.fill(slot.x(), slot.y(), slot.right(), slot.bottom(), GuiColors.SLOT_EMPTY);
        drawBorder(graphics, slot, GuiColors.SLOT_BORDER);
        String glyph = hasTarget ? "+" : "-";
        graphics.drawString(this.font, glyph,
                slot.x() + slot.w() / 2 - this.font.width(glyph) / 2, slot.y() + 4,
                hasTarget ? GuiColors.WARNING : GuiColors.TEXT_DIM, false);
    }

    private static void renderArrow(GuiGraphics graphics, int x, int y, boolean pointsDown,
                                    int color) {
        graphics.fill(x + 2, y, x + 4, y + 9, color);
        for (int row = 0; row < 3; row++) {
            int rowY = pointsDown ? y + 9 - row : y - 1 + row;
            graphics.fill(x + 2 - row, rowY, x + 4 + row, rowY + 1, color);
        }
    }

    private void renderStatusBar(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = this.height - LibraryLayout.STATUS_BAR_H;
        graphics.fill(0, y, this.width, this.height, GuiColors.STATUS_BAR_BG);
        graphics.fill(0, y, this.width, y + 1, GuiColors.BORDER_SEPARATOR);

        String status = gridState.getStatusText();
        if (statusBar.count() != null) drawLine(graphics, statusBar.count(), GuiColors.TEXT_DIM);
        if (statusBar.message() != null) {
            drawLine(graphics, statusBar.message(),
                    status.isEmpty() ? GuiColors.TEXT_DIM : gridState.getStatusColor());
            if (mouseY >= y && !status.isEmpty() && !statusBar.message().text().equals(status)) {
                scheduleTooltip(wrapTooltip(status), mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
        if (heldKeys.ignoresPress(keyCode)) return true;
        boolean gridWasOutdated = syncGrid();

        if (moreBundles != null) {
            handleMoreBundlesKey(keyCode);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (previewExpanded) {
                closePreview();
                return true;
            }
            if (actionFocus != ACTION_NONE) {
                actionFocus = ACTION_NONE;
                return true;
            }
            if (searchField != null && !searchField.getValue().isEmpty()) {
                clearSearch();
                return true;
            }
            this.onClose();
            return true;
        }
        if (previewExpanded) return true;

        if (ctrl && keyCode == GLFW.GLFW_KEY_TAB) {
            if (gridState.isDiscover()) {
                selectBundle(shift ? gridState.getPinnedBundles().size() - 1 : -1);
            } else {
                gridState.cycleBundle(shift ? -1 : 1);
                actionFocus = ACTION_NONE;
            }
            return true;
        }
        if (ctrl && keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_7) {
            int idx = keyCode - GLFW.GLFW_KEY_1;
            if (idx < gridState.getPinnedBundles().size()) {
                selectBundle(idx);
            }
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_U) {
            openUploadScreen();
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_K) {
            if (!gridWasOutdated) addScreenshots();
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_P) {
            openPaletteScreen();
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_TAB) {
            cycleActionFocus(shift ? -1 : 1);
            return true;
        }

        if (actionFocus == ACTION_SCOPE
                && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT)) {
            focusedScope = keyCode == GLFW.GLFW_KEY_LEFT
                    ? GridState.Scope.DISCOVER : GridState.Scope.MY_LIBRARY;
            narrateFocus();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            moveGrid(-1, 0);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            moveGrid(1, 0);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_UP) {
            moveGrid(0, -1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN) {
            moveGrid(0, 1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
            gridState.pageSelection(keyCode == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1);
            afterGridMove();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_HOME || keyCode == GLFW.GLFW_KEY_END) {
            gridState.setSelectedIndex(keyCode == GLFW.GLFW_KEY_HOME
                    ? 0 : gridState.getSchematicCount() - 1);
            gridState.revealSelection();
            afterGridMove();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (!gridWasOutdated) activate();
            return true;
        }

        if (searchField != null) {
            return searchField.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (heldKeys.ignoresText() || previewExpanded || moreBundles != null) return true;

        if (searchField != null) {
            return searchField.charTyped(codePoint, modifiers);
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        heldKeys.release(keyCode);
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    private void handleMoreBundlesKey(int keyCode) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            moreBundles = null;
        } else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            closeMoreBundlesAndPick(moreBundles.highlighted());
        } else {
            moreBundles.moveHighlight(keyCode);
            narrate(Component.literal(moreBundles.highlightedLabel()));
        }
    }

    private void activate() {
        if (actionFocus != ACTION_NONE) {
            activateFocusedAction();
        } else if (gridState.isDiscover()) {
            switch (discoverSearch.enter(gridState.getSearchText())) {
                case SUBMIT -> submitDiscoverSearch();
                case RETRY -> retryFailedRequest();
                case LOAD -> loadSelectedSchematic();
                case WAIT -> { }
            }
        } else if (listFailure() != null) {
            retryFailedRequest();
        } else {
            loadSelectedSchematic();
        }
    }

    private void clearSearch() {
        searchField.setValue("");
        if (gridState.isDiscover()) submitDiscoverSearch();
    }

    private void moveGrid(int dx, int dy) {
        gridState.moveSelection(dx, dy);
        afterGridMove();
    }

    private void narrateSelection() {
        SchematicEntry selected = gridState.getSelectedSchematic();
        if (selected == null) return;
        narrate(Component.literal(Words.selectedBuild(titleOf(selected),
                gridState.getSelectedIndex() + 1, gridState.getSchematicCount())));
    }

    private void narrateFocus() {
        narrate(switch (actionFocus) {
            case ACTION_UPLOAD -> buttonNarration(uploadLabel());
            case ACTION_RETRY -> buttonNarration(Words.RETRY);
            case ACTION_LOAD -> buttonNarration(
                    targetDevice.getLoadButtonText() + ", " + loadDetail());
            case ACTION_PALETTE -> buttonNarration("Palette");
            case ACTION_ADD_SCREENSHOTS -> buttonNarration(Words.ADD_SCREENSHOTS);
            case ACTION_SCOPE -> Component.translatable("gui.narrate.tab",
                    focusedScope == GridState.Scope.DISCOVER ? "Discover" : "My Library");
            case ACTION_MORE_BUNDLES -> buttonNarration(Words.MORE_BUNDLES);
            case ACTION_API_KEY -> buttonNarration(Words.API_KEY);
            default -> Component.literal(searchHint());
        });
    }

    private static Component buttonNarration(String label) {
        return Component.translatable("gui.narrate.button", label);
    }

    private static void narrate(Component message) {
        Minecraft.getInstance().getNarrator().sayNow(message);
    }

    private void afterGridMove() {
        narrateSelection();
        actionFocus = ACTION_NONE;
        maybeLoadMoreDiscover();
    }

    private void cycleActionFocus(int direction) {
        actionFocus = FocusRing.next(actionFocus, direction, ACTION_COUNT, this::isActionEnabled);
        focusedScope = gridState.getScope();
        narrateFocus();
    }

    private boolean isActionEnabled(int action) {
        return isActionShown(action) && switch (action) {
            case ACTION_LOAD -> !loader.isRunning()
                    && visibleLoadRefusal(gridState.getSelectedSchematic()) == null;
            case ACTION_UPLOAD -> uploadReady || UploadScreen.DESK.holdsWork();
            default -> true;
        };
    }

    private boolean isActionShown(int action) {
        SchematicEntry selected = gridState.getSelectedSchematic();
        return switch (action) {
            case ACTION_LOAD, ACTION_PALETTE -> selected != null;
            case ACTION_ADD_SCREENSHOTS -> isOwn(selected);
            case ACTION_RETRY -> visibleFailure() != null;
            case ACTION_MORE_BUNDLES -> tabs.more() != null;
            default -> true;
        };
    }

    private void activateFocusedAction() {
        switch (actionFocus) {
            case ACTION_LOAD -> loadSelectedSchematic();
            case ACTION_UPLOAD -> openUploadScreen();
            case ACTION_ADD_SCREENSHOTS -> addScreenshots();
            case ACTION_MORE_BUNDLES -> openMoreBundles();
            case ACTION_API_KEY -> openApiKeyScreen();
            case ACTION_PALETTE -> openPaletteScreen();
            case ACTION_RETRY -> {
                retryVisibleFailure();
                actionFocus = ACTION_NONE;
            }
            case ACTION_SCOPE -> {
                switchScope(focusedScope);
                actionFocus = ACTION_NONE;
            }
            default -> { }
        }
    }

    private void closePreview() {
        previewExpanded = false;
        previewPressed = false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (previewExpanded) {
            previewPressed = true;
            previewDragged = 0;
            return true;
        }
        if (syncGrid()) return true;
        if (moreBundles != null) {
            closeMoreBundlesAndPick(moreBundles.rowAt(mouseX, mouseY));
            return true;
        }

        if (mouseY < LibraryLayout.TAB_BAR_H) {
            handleTabBarClick(mouseX, mouseY);
            return true;
        }
        if (uploadCard.box().contains(mouseX, mouseY)) {
            openUploadScreen();
            return true;
        }

        if (visibleFailure() != null && retryButton.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }

        if (mouseY >= grid.y() && mouseY < grid.bottom()) {
            int tileIdx = getTileIndexAt(mouseX, mouseY);
            if (tileIdx >= 0 && button == 0) {
                actionFocus = ACTION_NONE;
                gridState.setSelectedIndex(tileIdx);
                narrateSelection();
                if (tileClicks.click(gridState.keyAt(tileIdx), System.currentTimeMillis())) {
                    loadSelectedSchematic();
                }
                return true;
            }
        }

        if (mouseY >= layout.barTop()) {
            handleBottomBarClick(mouseX, mouseY);
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
                                  double scrollX, double scrollY) {
        if (previewExpanded) {
            SchematicPreviewRenderer.get().zoom((float) scrollY);
            return true;
        }
        if (moreBundles != null) {
            moreBundles.scroll(-(int) Math.signum(scrollY));
            moreBundles.hover(mouseX, mouseY);
            return true;
        }
        if (mouseY >= grid.y() && mouseY < grid.bottom()) {
            int scrollAmount = (int) (-scrollY * (tiles.cellHeight() + tiles.gap()));
            gridState.scroll(scrollAmount);
            maybeLoadMoreDiscover();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        if (moreBundles != null) moreBundles.hover(mouseX, mouseY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button,
                                 double dragX, double dragY) {
        if (previewExpanded && button == 0) {
            previewDragged += Math.abs(dragX) + Math.abs(dragY);
            SchematicPreviewRenderer.get().drag((float) dragX, (float) dragY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (previewExpanded) {
            if (previewPressed && previewDragged < DRAG_THRESHOLD) closePreview();
            previewPressed = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void loadLibrary() {
        showsLibraryProgress = true;
        if (!gridState.isDiscover()) setStatus("Loading library...", GuiColors.INFO, 0);
        SchematiCraftAPIWrapper.get().loadLibrary();
    }

    @Nullable
    private String visibleLoadRefusal(@Nullable SchematicEntry selected) {
        if (loadBlocker != null) return loadBlocker;
        if (selected == null) return Words.SELECT_FIRST;
        return getLoadLimits(targetDevice).refusal(selected.blockCount(), selected.boxCells(),
                targetDevice.getDisplayName());
    }

    private void loadSelectedSchematic() {
        SchematicEntry selected = gridState.getSelectedSchematic();
        if (selected == null) {
            setStatus(Words.SELECT_FIRST, GuiColors.WARNING, 2000);
            return;
        }
        loader.start(selected, null);
    }

    @Override
    public void loadStarted() {
        setStatus("Downloading...", GuiColors.INFO, 0);
    }

    @Override
    public void loadStopped() {
        gridState.clearStatus();
    }

    @Override
    public void loadRefused(String reason) {
        setStatus(reason, GuiColors.WARNING, 8000);
        refreshReadiness();
    }

    @Override
    public void loadFailed(String reason) {
        setStatus(reason, GuiColors.ERROR, 8000);
    }

    public record LoadResult(boolean success, boolean confirmed,
                             List<String> droppedBlockTypes, @Nullable String reason) {
        public static LoadResult saved() {
            return new LoadResult(true, true, List.of(), null);
        }
        public static LoadResult dispatched(List<String> droppedBlockTypes) {
            return new LoadResult(true, false, droppedBlockTypes, null);
        }
        public static LoadResult failure(String reason) {
            return new LoadResult(false, false, List.of(), reason);
        }
        public static LoadResult failure() {
            return failure(null);
        }
        public boolean hasDroppedBlocks() {
            return !droppedBlockTypes.isEmpty();
        }
    }

    @FunctionalInterface
    public interface LoadHandler {
        CompletableFuture<LoadResult> load(TargetDevice target, SchematicDownload download,
                                           String schematicName, BooleanSupplier wanted);
    }

    private static final java.util.Map<TargetDevice.Type, LoadHandler> loadHandlers =
            new java.util.HashMap<>();

    public static void setLoadHandler(TargetDevice.Type type, LoadHandler handler) {
        loadHandlers.put(type, handler);
    }

    private static final java.util.Map<TargetDevice.Type, LoadLimits> loadLimits =
            new java.util.HashMap<>();

    public static void setLoadLimits(TargetDevice.Type type, LoadLimits limits) {
        loadLimits.put(type, limits);
    }

    public static LoadLimits getLoadLimits(TargetDevice target) {
        return loadLimits.getOrDefault(target.getType(), LoadLimits.UNLIMITED);
    }

    private static String formatCount(int count) {
        return String.format("%,d", count);
    }

    private static String formatCountShort(int count) {
        if (count >= 1_000_000) {
            return String.format("%.1fM", count / 1_000_000.0);
        }
        if (count >= 1_000) {
            return (count / 1000) + "k";
        }
        return String.valueOf(count);
    }

    @Nullable
    public static LoadHandler getLoadHandler(TargetDevice target) {
        return loadHandlers.get(target.getType());
    }

    private void addScreenshots() {
        SchematicEntry selected = gridState.getSelectedSchematic();
        if (isOwn(selected)) {
            CameraMode.start(BuildScreenshots.cameraFor(selected.id(), journey));
        }
    }

    private void openUploadScreen() {
        if (!UploadScreen.DESK.holdsWork()) {
            UploadSource source = journey.uploadSource();
            if (source == null) {
                setStatus(Words.NO_UPLOAD_SOURCE, GuiColors.WARNING, 3000);
                return;
            }
            if (!source.isReady()) {
                setStatus(source.emptyHint(), GuiColors.WARNING, 4000);
                return;
            }
        }
        UploadScreen.open(journey, openBundleId());
    }

    @Nullable
    private String openBundleId() {
        int index = gridState.getActiveBundleIndex();
        return gridState.isDiscover() || index < 0
                ? null : gridState.getPinnedBundles().get(index).id();
    }

    private void openPaletteScreen() {
        SchematicEntry selected = gridState.getSelectedSchematic();
        if (selected == null) {
            setStatus(Words.SELECT_FIRST, GuiColors.WARNING, 2000);
            return;
        }
        Minecraft.getInstance().setScreen(new PaletteScreen(selected, journey));
    }

    private void openApiKeyScreen() {
        Minecraft.getInstance().setScreen(new ApiKeyScreen(new LibraryScreen(journey)));
    }

    private void handleTabBarClick(double mouseX, double mouseY) {
        if (tabs.discover().box().contains(mouseX, mouseY)) {
            switchScope(GridState.Scope.DISCOVER);
        } else if (tabs.library().box().contains(mouseX, mouseY)) {
            switchScope(GridState.Scope.MY_LIBRARY);
        } else if (tabs.all().box().contains(mouseX, mouseY)) {
            selectBundle(-1);
        } else if (tabs.more() != null && tabs.more().box().contains(mouseX, mouseY)) {
            openMoreBundles();
        } else if (tabs.plus().box().contains(mouseX, mouseY)) {
            Minecraft.getInstance().setScreen(
                    new NewBundleScreen(new LibraryScreen(journey), null));
        } else if (tabs.apiKey().box().contains(mouseX, mouseY)) {
            openApiKeyScreen();
        } else {
            for (int i = 0; i < tabs.bundles().size(); i++) {
                if (tabs.bundles().get(i).box().contains(mouseX, mouseY)) {
                    selectBundle(i);
                    return;
                }
            }
        }
    }

    private void selectBundle(int index) {
        switchScope(GridState.Scope.MY_LIBRARY);
        gridState.openBundle(index);
        actionFocus = ACTION_NONE;
    }

    private void handleBottomBarClick(double mouseX, double mouseY) {
        if (bar == null) return;
        if (canExpandPreview() && bar.preview().contains(mouseX, mouseY)) {
            togglePreviewExpand();
        } else if (bar.load().box().contains(mouseX, mouseY)) {
            if (setupHelpUrl() != null) {
                ConfirmLinkScreen.confirmLinkNow(this, setupHelpUrl());
            } else {
                loadSelectedSchematic();
            }
        } else if (bar.palette().box().contains(mouseX, mouseY)) {
            openPaletteScreen();
        } else if (bar.addScreenshots() != null
                && bar.addScreenshots().box().contains(mouseX, mouseY)) {
            addScreenshots();
        }
    }

    @Nullable
    private String setupHelpUrl() {
        return targetDevice.isBlocked() ? targetDevice.helpUrl() : null;
    }

    private boolean canExpandPreview() {
        SchematicEntry selected = gridState.getSelectedSchematic();
        return bar != null && bar.preview() != null && selected != null
                && SchematicPreviewRenderer.get().isReady(selected.id());
    }

    private int getTileIndexAt(double mouseX, double mouseY) {
        if (mouseY < grid.y() || mouseY >= grid.y() + gridViewHeight()) return -1;
        return gridState.getLayout().tileAt((int) mouseX,
                (int) mouseY - grid.y() + gridState.getScrollOffset());
    }

    private void togglePreviewExpand() {
        previewExpanded = !previewExpanded;
        previewPressed = false;
        if (previewExpanded) {
            SchematicPreviewRenderer.get().resetView();
        }
    }

    private void renderPreviewOverlay(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!previewExpanded) return;

        var renderer = SchematicPreviewRenderer.get();
        SchematicEntry selected = gridState.getSelectedSchematic();
        if (selected == null || !renderer.isReady(selected.id())) {
            previewExpanded = false;
            return;
        }

        graphics.fill(0, 0, this.width, this.height, 0xC0000000);

        int pw = (int) (this.width * 0.6);
        int ph = (int) (this.height * 0.6);
        int px = (this.width - pw) / 2;
        int py = (this.height - ph) / 2;

        graphics.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, GuiColors.BORDER_SEPARATOR);
        graphics.fill(px, py, px + pw, py + ph, 0xFF0A0A0A);

        graphics.flush();
        renderer.renderInteractive(graphics, selected.id(), px, py, pw, ph);

        graphics.drawCenteredString(this.font, "Drag to rotate, scroll to zoom, click/Esc to close",
                this.width / 2, py + ph + 8, GuiColors.TEXT_DIM);
    }

    private void renderThumbnailPreview(GuiGraphics graphics, SchematicEntry selected,
                                         LibraryLayout.Box preview) {
        ThumbnailCache.Thumbnail image = ThumbnailCache.get().get(
                selected.id(), selected.thumbnailUrl());
        if (image != null) {
            ImageScale.Size fitted = ImageScale.fit(image.width(), image.height(),
                    preview.w() - 2, preview.h() - 2);
            graphics.blit(image.location(), preview.x() + (preview.w() - fitted.width()) / 2,
                    preview.y() + (preview.h() - fitted.height()) / 2, 0, 0,
                    fitted.width(), fitted.height(), fitted.width(), fitted.height());
        } else {
            graphics.drawCenteredString(this.font, "Preview",
                    preview.x() + preview.w() / 2, preview.y() + preview.h() / 2 - 4,
                    GuiColors.TEXT_DIM);
        }
    }

    private void setStatus(String text, int color, int durationMs) {
        gridState.setStatus(text, color, durationMs);
    }

    private List<Component> wrapTooltip(String text) {
        List<Component> lines = new ArrayList<>();
        for (FormattedText line : this.font.getSplitter()
                .splitLines(text, TOOLTIP_WRAP_W, Style.EMPTY)) {
            lines.add(Component.literal(line.getString()));
        }
        return lines;
    }

    private void scheduleTooltip(List<Component> lines, int x, int y) {
        this.pendingTooltip = lines;
        this.tooltipX = x;
        this.tooltipY = y;
    }

    private void drawLine(GuiGraphics graphics, LibraryLayout.Line line, int color) {
        graphics.drawString(this.font, line.text(), line.x(), line.y(), color, false);
    }

    private static void drawBorder(GuiGraphics graphics, LibraryLayout.Box box, int color) {
        graphics.renderOutline(box.x(), box.y(), box.w(), box.h(), color);
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        return text.length() <= maxLen ? text : text.substring(0, maxLen - 1) + "\u2026";
    }

    private String truncateToWidth(String text, int maxWidth) {
        return LibraryLayout.cut(text, maxWidth, this.font::width);
    }

    @Nullable
    private String findBundleName(String bundleId) {
        if (bundleId == null) return null;
        for (BundleEntry b : LibraryState.get().getBundles()) {
            if (b.id().equals(bundleId)) return b.name();
        }
        return null;
    }
}
