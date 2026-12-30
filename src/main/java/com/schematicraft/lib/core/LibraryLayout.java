package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

public final class LibraryLayout {
    public static final int TAB_BAR_H = 20;
    public static final int BOTTOM_BAR_H = 50;
    public static final int STATUS_BAR_H = 14;
    public static final int ICON = 16;
    public static final int BUNDLE_HEADER_H = 16;
    public static final String MORE = "...";
    public static final String PLUS = "+";

    private static final int EDGE = 6;
    private static final int GAP = 4;
    private static final int WIDE = 440;
    private static final int TEXT_H = 8;

    private static final int TAB_Y = 3;
    private static final int TAB_H = 14;
    private static final int TAB_GAP = 2;
    private static final int TAB_NAME_W = 72;
    private static final int TABS_END_W = 36;
    private static final int MENU_W = 120;

    private static final int SEARCH_Y = 22;
    private static final int SEARCH_H = 20;
    private static final int SEARCH_MIN_W = 80;

    private static final int GRID_Y = 44;
    private static final int GRID_INSET = 2;
    private static final int SCROLLBAR_W = 6;
    private static final int SCROLLBAR_MARGIN = 2;
    private static final int TILE_GAP = 3;
    private static final int TILE_MIN_W = 72;
    private static final int TILE_NAME_H = 12;
    private static final int MIN_COLUMNS = 3;
    private static final int MAX_COLUMNS = 8;

    private static final int PREVIEW_H = BOTTOM_BAR_H - 8;
    private static final int PREVIEW_W = 71;
    private static final int DETAILS_MIN_W = 70;
    private static final int BUTTON_Y = 17;
    private static final int BUTTON_H = 28;
    private static final int LOAD_MAX_W = 200;
    private static final int ONE_ICON_W = 150;
    private static final int ICON_STEP = 21;

    public record Box(int x, int y, int w, int h) {
        public int right() { return x + w; }
        public int bottom() { return y + h; }
        public boolean contains(double px, double py) {
            return px >= x && px < right() && py >= y && py < bottom();
        }
    }

    public record Line(String text, int x, int y) {}

    public record Flat(Box box, Line label) {}

    public record Card(Box box, int arrowX, int arrowY, List<Box> icons,
                       Line action, @Nullable Line detail) {}

    public record Tabs(Flat discover, Flat library, Box separator, Flat all,
                       List<Flat> bundles, @Nullable Flat more, Flat plus, Flat apiKey) {}

    public record Bar(@Nullable Box preview, Line title, @Nullable Line details,
                      Card load, Flat palette, @Nullable Flat addScreenshots) {}

    public record StatusBar(@Nullable Line count, @Nullable Line message) {}

    private final int width;
    private final int height;
    private final ToIntFunction<String> ruler;

    public LibraryLayout(int width, int height, ToIntFunction<String> ruler) {
        this.width = width;
        this.height = height;
        this.ruler = ruler;
    }

    public static String cut(String text, int maxWidth, ToIntFunction<String> ruler) {
        if (ruler.applyAsInt(text) <= maxWidth) return text;
        int room = maxWidth - ruler.applyAsInt(MORE);
        if (room < 0) return "";
        int low = 0;
        int high = text.length();
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (ruler.applyAsInt(text.substring(0, middle)) <= room) low = middle;
            else high = middle - 1;
        }
        if (low > 0 && Character.isHighSurrogate(text.charAt(low - 1))) low--;
        return text.substring(0, low).stripTrailing() + MORE;
    }

    private String cut(String text, int maxWidth) {
        return cut(text, maxWidth, ruler);
    }

    private int widthOf(String text) {
        return ruler.applyAsInt(text);
    }

    private boolean isWide() {
        return width >= WIDE;
    }

    public Tabs tabs(String discover, String library, String all, List<String> bundles,
                     String apiKey) {
        Flat first = tab(discover, EDGE);
        Flat second = tab(library, first.box().right() + TAB_GAP);
        Box separator = new Box(second.box().right() + TAB_GAP, TAB_Y + 2, 1, TAB_H - 4);
        Flat third = tab(all, separator.x() + 5);
        Flat key = tab(apiKey, width - EDGE - tabWidth(apiKey));

        List<Flat> shown = new ArrayList<>();
        int x = third.box().right() + TAB_GAP;
        for (String bundle : bundles) {
            Flat tab = tab(cut(bundle, TAB_NAME_W), x);
            if (tab.box().right() + TABS_END_W + GAP > key.box().x()) break;
            shown.add(tab);
            x = tab.box().right() + TAB_GAP;
        }
        Flat more = shown.size() < bundles.size() ? tab(MORE, x) : null;
        return new Tabs(first, second, separator, third, shown, more,
                tab(PLUS, more == null ? x : more.box().right() + TAB_GAP), key);
    }

    private int tabWidth(String label) {
        return widthOf(label) + 8;
    }

    private Flat tab(String label, int x) {
        return new Flat(new Box(x, TAB_Y, tabWidth(label), TAB_H),
                new Line(label, x + 4, TAB_Y + 3));
    }

    public Box bundleMenuAnchor(Flat more) {
        int x = Math.min(more.box().x(), width - EDGE - MENU_W);
        return new Box(x, TAB_Y, MENU_W, TAB_H);
    }

    public Card upload(String label, boolean hasIcon) {
        int textAt = hasIcon ? 37 : 16;
        String shown = cut(label, width - EDGE * 3 - SEARCH_MIN_W - textAt - EDGE);
        int w = textAt + widthOf(shown) + EDGE;
        int x = width - EDGE - w;
        return new Card(new Box(x, SEARCH_Y, w, SEARCH_H), x + EDGE, SEARCH_Y + 5,
                hasIcon ? List.of(new Box(x + 16, SEARCH_Y + 2, ICON, ICON)) : List.of(),
                new Line(shown, x + textAt, SEARCH_Y + 6), null);
    }

    public Box search(Card upload) {
        return new Box(EDGE, SEARCH_Y, upload.box().x() - EDGE * 2, SEARCH_H);
    }

    public Line searchHint(String hint, Box search) {
        return new Line(cut(hint, search.w() - 10), search.x() + 4,
                search.y() + (SEARCH_H - TEXT_H) / 2);
    }

    public Box grid() {
        int top = GRID_Y + GRID_INSET;
        return new Box(EDGE, top, width - EDGE * 2 - SCROLLBAR_W, barTop() - top);
    }

    public Box scrollbar() {
        return new Box(width - SCROLLBAR_W - SCROLLBAR_MARGIN, GRID_Y,
                SCROLLBAR_W, barTop() - GRID_Y);
    }

    public RowLayout.Metrics tiles() {
        int across = grid().w();
        int columns = Math.max(MIN_COLUMNS, Math.min(MAX_COLUMNS,
                (across + TILE_GAP) / (TILE_MIN_W + TILE_GAP)));
        int tileWidth = (across - TILE_GAP * (columns - 1)) / columns;
        return new RowLayout.Metrics(columns, EDGE, tileWidth,
                pictureHeight(tileWidth) + TILE_NAME_H, BUNDLE_HEADER_H, TILE_GAP);
    }

    public static int pictureHeight(int tileWidth) {
        return tileWidth * 9 / 16;
    }

    public int barTop() {
        return height - BOTTOM_BAR_H - STATUS_BAR_H;
    }

    public Line barMessage(String text) {
        return new Line(text, width / 2 - widthOf(text) / 2, barTop() + 21);
    }

    public Bar bar(String title, String details, String action, String target, int icons,
                   String palette, @Nullable String addScreenshots) {
        int top = barTop();
        Box preview = isWide() ? new Box(GAP, top + 4, PREVIEW_W, PREVIEW_H) : null;
        int left = preview == null ? EDGE : preview.right() + EDGE;
        int room = width - EDGE - left;

        Line titleLine = new Line(cut(title, room), left, top + 5);
        int detailsAt = left + widthOf(titleLine.text()) + 10;
        Line detailsLine = room - widthOf(titleLine.text()) > DETAILS_MIN_W
                ? new Line(cut(details, width - EDGE - detailsAt), detailsAt, top + 5) : null;

        int y = top + BUTTON_Y;
        int paletteW = isWide() ? 56 : 50;
        int addW = addScreenshots == null ? 0 : isWide() ? 100 : 92;
        int loadW = room - paletteW - GAP - (addW == 0 ? 0 : addW + GAP);
        if (isWide()) loadW = Math.min(loadW, LOAD_MAX_W);
        Card load = load(new Box(left, y, loadW, BUTTON_H), action, target,
                loadW > ONE_ICON_W ? icons : 1);
        Flat paletteButton = button(palette, load.box().right() + GAP, y, paletteW);
        return new Bar(preview, titleLine, detailsLine, load, paletteButton,
                addScreenshots == null ? null
                        : button(addScreenshots, paletteButton.box().right() + GAP, y, addW));
    }

    private Card load(Box box, String action, String target, int iconCount) {
        List<Box> icons = new ArrayList<>();
        int x = box.x() + 17;
        for (int i = 0; i < iconCount; i++) {
            icons.add(new Box(x, box.y() + 6, ICON, ICON));
            x += ICON_STEP;
        }
        int room = box.right() - x - 3;
        return new Card(box, box.x() + EDGE, box.y() + 10, icons,
                new Line(cut(action, room), x + 1, box.y() + 5),
                new Line(cut(target, room), x + 1, box.y() + 16));
    }

    private Flat button(String label, int x, int y, int w) {
        String shown = cut(label, w - 2);
        return new Flat(new Box(x, y, w, BUTTON_H), new Line(shown,
                x + w / 2 - widthOf(shown) / 2, y + (BUTTON_H - TEXT_H) / 2));
    }

    public StatusBar status(String count, String hints, String status) {
        int y = height - STATUS_BAR_H + 3;
        Line countLine = new Line(count, EDGE, y);
        if (status.isEmpty()) {
            boolean fits = widthOf(hints) + widthOf(count) + 24 < width;
            return new StatusBar(countLine, fits
                    ? new Line(hints, width - widthOf(hints) - EDGE, y) : null);
        }
        int left = EDGE + widthOf(count) + EDGE * 2;
        boolean fitsBeside = left + widthOf(status) <= width - EDGE;
        String shown = cut(status, width - EDGE * 2);
        int centered = width / 2 - widthOf(shown) / 2;
        return new StatusBar(fitsBeside ? countLine : null,
                new Line(shown, fitsBeside ? Math.max(left, centered) : centered, y));
    }
}
