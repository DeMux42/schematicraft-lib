package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.core.ApiFailure;
import com.schematicraft.lib.core.BlockMapping;
import com.schematicraft.lib.core.PaletteEntry;
import com.schematicraft.lib.core.PaletteFetch;
import com.schematicraft.lib.core.SchematicEntry;
import com.schematicraft.lib.network.SchematiCraftAPIWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public class PaletteScreen extends DialogScreen implements SchematicLoader.Display {
    private static final int COLS = 4;
    private static final int CARD_GAP = 6;
    private static final int CARD_PADDING = 8;
    private static final int HEADER_H = 30;
    private static final int FOOTER_H = 40;
    private static final int RETRY_W = 60;
    private static final int MAPPING_ROW_H = 14;
    private static final int MAX_VISIBLE_MAPPINGS = 6;

    private final SchematicEntry schematic;
    private final EditorJourney journey;
    private final SchematicLoader loader;
    private final long session = ClientAccount.session().generation();
    private final PaletteFetch fetch = new PaletteFetch();
    private int selectedIndex = -1;
    private boolean downloadFailed = false;
    private String statusText = "";
    private int scrollOffset = 0;
    private int maxScroll = 0;

    private int gridTop;
    private int gridBottom;
    private int cardW;
    private int cardH;

    private Button applyButton;
    private Button retryButton;

    public PaletteScreen(SchematicEntry schematic, EditorJourney journey) {
        super(Component.literal("Palettes"));
        this.schematic = schematic;
        this.journey = journey;
        this.loader = new SchematicLoader(this, journey, this);
    }

    @Override
    protected void init() {
        gridTop = HEADER_H;
        gridBottom = this.height - FOOTER_H;
        int gridWidth = this.width - CARD_PADDING * 2;
        cardW = (gridWidth - CARD_GAP * (COLS - 1)) / COLS;
        cardH = 120;
        recomputeScroll();

        int btnY = this.height - FOOTER_H + 10;
        int centerX = this.width / 2;

        this.addRenderableWidget(Button.builder(Component.literal("Back"), b -> goBack())
                .bounds(centerX - 130, btnY, 60, 20).build());

        applyButton = Button.builder(Component.empty(), b -> downloadWithPalette())
                .bounds(centerX - 60, btnY, 190, 20).build();
        this.addRenderableWidget(applyButton);

        retryButton = Button.builder(Component.literal(Words.RETRY), b -> loadPalettes())
                .bounds(centerX - RETRY_W / 2, this.height / 2 + 6, RETRY_W, 20).build();
        this.addRenderableWidget(retryButton);

        if (fetch.needsLoad()) loadPalettes();
        updateButtons();
    }

    private void updateButtons() {
        applyButton.active = selectedIndex >= 0 && !loader.isRunning();
        applyButton.setMessage(Component.literal(loader.isRunning() ? "Downloading..."
                : downloadFailed ? Words.RETRY : "Download with Palette"));
        retryButton.visible = fetch.failure() != null;
    }

    private void goBack() {
        Minecraft.getInstance().setScreen(new LibraryScreen(journey));
    }

    @Override
    public void tick() {
        super.tick();
        if (!ClientAccount.session().isCurrent(session)) goBack();
    }

    @Override
    public void removed() {
        loader.detach();
        fetch.detach();
    }

    private void loadPalettes() {
        long ticket = fetch.begin();
        SchematiCraftAPIWrapper.get().loadPalettes(schematic.id()).whenCompleteAsync((found, ex) -> {
            if (ex == null) {
                if (!fetch.complete(ticket, found)) return;
                recomputeScroll();
            } else {
                ApiFailure failure = ApiFailure.of(ex);
                if (!fetch.fail(ticket, failure)) return;
                SchematiCraftAPIWrapper.get().rejectInvalidKey(session, failure);
            }
            updateButtons();
        }, Minecraft.getInstance());
        updateButtons();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, GuiColors.SCREEN_BG);

        renderHeader(graphics);

        if (fetch.isLoading()) {
            graphics.drawCenteredString(this.font, "Loading palettes...",
                    this.width / 2, this.height / 2, GuiColors.TEXT_SECONDARY);
        } else if (fetch.failure() != null) {
            boolean throttled = fetch.failure().kind() == ApiFailure.Kind.THROTTLED;
            graphics.drawCenteredString(this.font,
                    throttled ? fetch.failure().message() : Words.PALETTES_FAILED,
                    this.width / 2, this.height / 2 - 8, GuiColors.ERROR);
        } else if (fetch.palettes().isEmpty()) {
            graphics.drawCenteredString(this.font, "No palettes for this schematic",
                    this.width / 2, this.height / 2 - 6, GuiColors.TEXT_SECONDARY);
            graphics.drawCenteredString(this.font, "Create palettes on schematicraft.com",
                    this.width / 2, this.height / 2 + 6, GuiColors.TEXT_DIM);
        } else {
            renderPaletteGrid(graphics, mouseX, mouseY);
        }

        graphics.fill(0, this.height - FOOTER_H, this.width, this.height - FOOTER_H + 1,
                GuiColors.BORDER_SEPARATOR);

        if (!statusText.isEmpty()) {
            graphics.drawCenteredString(this.font, statusText,
                    this.width / 2, this.height - FOOTER_H - 12, GuiColors.ERROR);
        }

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void loadStarted() {
        statusText = "";
        downloadFailed = false;
        updateButtons();
    }

    @Override
    public void loadStopped() {
        updateButtons();
    }

    @Override
    public void loadRefused(String reason) {
        statusText = reason;
        updateButtons();
    }

    @Override
    public void loadFailed(String reason) {
        statusText = reason;
        downloadFailed = true;
        updateButtons();
    }

    private void renderHeader(GuiGraphics graphics) {
        graphics.fill(0, 0, this.width, HEADER_H, GuiColors.PANEL_BG);
        graphics.fill(0, HEADER_H - 1, this.width, HEADER_H, GuiColors.BORDER_SEPARATOR);

        String title = "Palettes for: " + (schematic.title() != null ? schematic.title() : "Untitled");
        graphics.drawString(this.font, title, CARD_PADDING, (HEADER_H - this.font.lineHeight) / 2, GuiColors.SELECTED, false);
    }

    private void renderPaletteGrid(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.enableScissor(0, gridTop, this.width, gridBottom);

        int y = gridTop + CARD_PADDING - scrollOffset;

        List<PaletteEntry> palettes = fetch.palettes();
        for (int i = 0; i < palettes.size(); i++) {
            int col = i % COLS;
            int cardX = CARD_PADDING + col * (cardW + CARD_GAP);
            int cardY = y;

            if (cardY + cardH > gridTop && cardY < gridBottom) {
                renderPaletteCard(graphics, palettes.get(i), cardX, cardY, i, mouseX, mouseY);
            }

            if (col == COLS - 1) {
                y += cardH + CARD_GAP;
            }
        }

        graphics.disableScissor();
    }

    private void renderPaletteCard(GuiGraphics graphics, PaletteEntry palette,
                                    int x, int y, int index, int mouseX, int mouseY) {
        boolean selected = index == selectedIndex;
        boolean hovered = mouseX >= x && mouseX < x + cardW && mouseY >= y && mouseY < y + cardH;

        int bg = selected ? GuiColors.TILE_SELECTED_BG : (hovered ? GuiColors.TILE_HOVER_BG : GuiColors.TILE_BG);
        int border = selected ? GuiColors.TILE_SELECTED_BORDER : (hovered ? GuiColors.TILE_HOVER_BORDER : GuiColors.TILE_BORDER);
        graphics.fill(x, y, x + cardW, y + cardH, bg);
        drawBorder(graphics, x, y, cardW, cardH, border);

        String name = palette.name() != null ? palette.name() : "Unnamed";
        graphics.drawString(this.font, truncate(name, cardW - 8),
                x + 4, y + 4, selected ? GuiColors.SELECTED : GuiColors.TEXT_PRIMARY, false);

        graphics.drawString(this.font, Words.mappings(palette.mappingCount()),
                x + 4, y + 16, GuiColors.TEXT_DIM, false);

        String vis = palette.visibility();
        int visColor = "public".equals(vis) ? GuiColors.SUCCESS : GuiColors.TEXT_DIM;
        graphics.drawString(this.font, vis, x + cardW - this.font.width(vis) - 4, y + 4, visColor, false);

        int mappingY = y + 30;
        List<BlockMapping> mappings = palette.mappings();
        int shown = Math.min(mappings.size(), MAX_VISIBLE_MAPPINGS);
        for (int i = 0; i < shown; i++) {
            BlockMapping m = mappings.get(i);
            String line = shortBlockName(m.original()) + " to " + shortBlockName(m.replacement());
            graphics.drawString(this.font, truncate(line, cardW - 8),
                    x + 4, mappingY + i * MAPPING_ROW_H, GuiColors.TEXT_SECONDARY, false);
        }
        if (mappings.size() > shown) {
            graphics.drawString(this.font, "+" + (mappings.size() - shown) + " more",
                    x + 4, mappingY + shown * MAPPING_ROW_H, GuiColors.TEXT_DIM, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (mouseY >= gridTop && mouseY < gridBottom && button == 0) {
            int clickedIndex = getCardIndexAt(mouseX, mouseY);
            if (clickedIndex >= 0 && clickedIndex < fetch.palettes().size()) {
                selectedIndex = clickedIndex;
                downloadFailed = false;
                clearFocus();
                updateButtons();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseY >= gridTop && mouseY < gridBottom) {
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int)(scrollY * 30)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    boolean handleKey(int keyCode) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            goBack();
            return true;
        }
        if (isEnter(keyCode) && selectedIndex >= 0 && !(getFocused() instanceof Button)) {
            downloadWithPalette();
            return true;
        }
        return false;
    }

    private void downloadWithPalette() {
        loader.start(schematic, fetch.palettes().get(selectedIndex).id());
    }

    private int getCardIndexAt(double mouseX, double mouseY) {
        int relY = (int) mouseY - gridTop - CARD_PADDING + scrollOffset;
        int relX = (int) mouseX - CARD_PADDING;
        if (relX < 0 || relY < 0) return -1;

        int col = relX / (cardW + CARD_GAP);
        int row = relY / (cardH + CARD_GAP);
        if (col >= COLS) return -1;

        return row * COLS + col;
    }

    private void recomputeScroll() {
        int rows = (fetch.palettes().size() + COLS - 1) / COLS;
        int contentH = rows * (cardH + CARD_GAP) + CARD_PADDING * 2;
        int viewH = gridBottom - gridTop;
        maxScroll = Math.max(0, contentH - viewH);
        scrollOffset = Math.min(scrollOffset, maxScroll);
    }

    private String shortBlockName(String fullName) {
        if (fullName == null) return "?";
        if (fullName.startsWith("minecraft:")) return fullName.substring(10);
        return fullName;
    }

    private String truncate(String text, int maxPixelWidth) {
        if (text == null) return "";
        if (this.font.width(text) <= maxPixelWidth) return text;
        String ellipsis = "\u2026";
        int available = maxPixelWidth - this.font.width(ellipsis);
        if (available <= 0) return ellipsis;
        int lo = 0, hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (this.font.width(text.substring(0, mid)) <= available) lo = mid; else hi = mid - 1;
        }
        return text.substring(0, lo) + ellipsis;
    }

    private static void drawBorder(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }
}
