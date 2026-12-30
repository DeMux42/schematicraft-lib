package com.schematicraft.lib.core;

import com.schematicraft.lib.core.LibraryLayout.Bar;
import com.schematicraft.lib.core.LibraryLayout.Box;
import com.schematicraft.lib.core.LibraryLayout.Card;
import com.schematicraft.lib.core.LibraryLayout.Flat;
import com.schematicraft.lib.core.LibraryLayout.Line;
import com.schematicraft.lib.core.LibraryLayout.StatusBar;
import com.schematicraft.lib.core.LibraryLayout.Tabs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

public final class LibraryLayoutCheck {
    private static final Checks CHECKS = new Checks("LibraryLayoutCheck");
    private static final int[] WIDTHS = {320, 427, 480, 640, 960};
    private static final int[] HEIGHTS = {240, 270, 360, 540};
    private static final String LONG = "An Extraordinarily Long Name That Never Seems To End Here";
    private static final List<String> TOOLS =
            List.of("Template Manager", "Copy/Paste Gadget", "Schematic Table", LONG);
    private static final List<String> TITLES =
            List.of("Hut", "Feryon Medieval House", LONG + " " + LONG, "\uD83C\uDFF0".repeat(90));
    private static final String DETAILS = "by BuilderName  4,210 blocks  24x31x19";
    private static final String HINTS =
            "Type: filter | Arrows: navigate | Enter: load | Esc: back";

    private static final ToIntFunction<String> GAME = text -> text.chars().map(c ->
            "!',.:;i|".indexOf(c) >= 0 ? 2 : "`l".indexOf(c) >= 0 ? 3
                    : " I[]t\"()*{}".indexOf(c) >= 0 ? 4 : "<>fk".indexOf(c) >= 0 ? 5
                    : "@~".indexOf(c) >= 0 ? 7 : 6).sum();
    private static final ToIntFunction<String> WIDE_FONT = text -> GAME.applyAsInt(text) * 3 / 2;

    public static void main(String[] args) {
        for (int width : WIDTHS) {
            for (int height : HEIGHTS) {
                for (ToIntFunction<String> font : List.of(GAME, WIDE_FONT)) {
                    everythingFits(width, height, font);
                }
            }
        }
        matchesThePictures();
        columnsFollowTheWidth();
        hiddenBundlesAreReachable();
        shorteningIsClean();
        CHECKS.finish();
    }

    private static void everythingFits(int width, int height, ToIntFunction<String> font) {
        LibraryLayout layout = new LibraryLayout(width, height, font);
        String size = width + "x" + height + (font == GAME ? "" : " wide font");
        for (String tool : TOOLS) {
            for (String title : TITLES) {
                for (boolean own : new boolean[] {false, true}) {
                    Scene scene = new Scene(size + " " + tool + " " + title + " own " + own,
                            width, height, font);
                    Card upload = layout.upload("Upload from " + tool, true);
                    scene.card("upload", upload);
                    Box search = layout.search(upload);
                    scene.box("search", search);
                    scene.text(search, layout.searchHint("Search public schematics", search));
                    Tabs tabs = layout.tabs("Discover", "My Library", "All",
                            List.of("Medieval", LONG, "Farms", "Starter base", tool, title),
                            "API key");
                    if (tabs.apiKey().box().right() != width - 6) {
                        scene.problems.add("the key button is not at the right end");
                    }
                    scene.box("separator", tabs.separator());
                    for (Flat tab : all(tabs)) scene.flat("tab " + tab.label(), tab);
                    scene.box("grid", layout.grid());
                    scene.box("scrollbar", layout.scrollbar());
                    scene.bar(layout.bar(title, DETAILS, "Load into Template", tool, 2,
                            "Palette", own ? "Add screenshots" : null), layout.barTop(), own);
                    for (String status : List.of("", "Downloading...", tool + title)) {
                        scene.status(layout.status("1024 schematics", HINTS, status));
                    }
                    scene.finish();
                }
            }
        }
        Line message = layout.barMessage("Select a schematic first");
        CHECKS.eq("the empty bar's message fits at " + size, true, message.x() >= 0
                && message.x() + font.applyAsInt(message.text()) <= width
                && message.y() > layout.barTop() && message.y() + 8 < height - 14);
        RowLayout.Metrics tiles = layout.tiles();
        CHECKS.eq("the tiles end inside the grid at " + size, true, tiles.left()
                + tiles.columns() * (tiles.cellWidth() + tiles.gap()) - tiles.gap()
                <= layout.grid().right());
        CHECKS.eq("one full row is visible at " + size, true,
                layout.grid().h() >= tiles.cellHeight());
    }

    private static List<Flat> all(Tabs tabs) {
        List<Flat> all = new ArrayList<>(List.of(tabs.discover(), tabs.library(), tabs.all()));
        all.addAll(tabs.bundles());
        if (tabs.more() != null) all.add(tabs.more());
        all.add(tabs.plus());
        all.add(tabs.apiKey());
        return all;
    }

    private static final class Scene {
        private final String name;
        private final int width;
        private final int height;
        private final ToIntFunction<String> font;
        private final Map<String, Box> boxes = new LinkedHashMap<>();
        private final List<String> problems = new ArrayList<>();

        private Scene(String name, int width, int height, ToIntFunction<String> font) {
            this.name = name;
            this.width = width;
            this.height = height;
            this.font = font;
        }

        private void box(String what, Box box) {
            if (box.x() < 0 || box.y() < 0 || box.right() > width || box.bottom() > height
                    || box.w() <= 0 || box.h() <= 0) {
                problems.add(what + " leaves the screen: " + box);
            }
            boxes.forEach((other, placed) -> {
                if (overlap(box, placed)) problems.add(what + " covers " + other);
            });
            boxes.put(what, box);
        }

        private Box text(Box within, Line line) {
            Box box = new Box(line.x(), line.y(), font.applyAsInt(line.text()), 8);
            if (box.x() <= within.x() || box.right() > within.right()
                    || box.y() <= within.y() || box.bottom() >= within.bottom()) {
                problems.add("'" + line.text() + "' does not fit " + within + ": " + box);
            }
            return box;
        }

        private void flat(String what, Flat flat) {
            box(what, flat.box());
            text(flat.box(), flat.label());
        }

        private void card(String what, Card card) {
            box(what, card.box());
            List<Box> parts = new ArrayList<>(card.icons());
            parts.add(new Box(card.arrowX(), card.arrowY() - 1, 6, 11));
            parts.add(text(card.box(), card.action()));
            if (card.detail() != null) parts.add(text(card.box(), card.detail()));
            for (int i = 0; i < parts.size(); i++) {
                if (!inside(parts.get(i), card.box())) problems.add(what + " spills " + parts.get(i));
                for (int j = 0; j < i; j++) {
                    if (overlap(parts.get(i), parts.get(j))) problems.add(what + " part " + i
                            + " covers part " + j);
                }
            }
        }

        private void bar(Bar bar, int top, boolean own) {
            Box area = new Box(0, top, width, LibraryLayout.BOTTOM_BAR_H);
            if (bar.preview() != null) box("preview", bar.preview());
            if ((bar.preview() != null) != (width >= 440)) problems.add("the preview's width rule");
            box("title", text(area, bar.title()));
            if (bar.details() != null) box("details", text(area, bar.details()));
            card("load", bar.load());
            flat("palette", bar.palette());
            if ((bar.addScreenshots() != null) != own) problems.add("whose build it is");
            if (own) flat("add screenshots", bar.addScreenshots());
            if (bar.load().icons().size() != (bar.load().box().w() > 150 ? 2 : 1)) {
                problems.add("the second icon's rule");
            }
        }

        private void status(StatusBar status) {
            Box area = new Box(0, height - 14, width, 14);
            Box count = status.count() == null ? null : text(area, status.count());
            Box message = status.message() == null ? null : text(area, status.message());
            if (count != null && message != null && overlap(count, message)) {
                problems.add("the count covers " + status.message());
            }
        }

        private void finish() {
            CHECKS.eq(name, List.of(), problems);
        }
    }

    private static boolean overlap(Box a, Box b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    private static boolean inside(Box part, Box whole) {
        return part.x() >= whole.x() && part.right() <= whole.right()
                && part.y() >= whole.y() && part.bottom() <= whole.bottom();
    }

    private static void matchesThePictures() {
        LibraryLayout wide = new LibraryLayout(480, 270, GAME);
        CHECKS.eq("search at 480", new Box(6, 22, 266, 20),
                wide.search(wide.upload("Upload from Template Manager", true)));
        Bar bar = wide.bar("Hut", DETAILS, "Load into Template", "Template Manager", 2,
                "Palette", "Add screenshots");
        CHECKS.eq("preview at 480", new Box(4, 210, 71, 42), bar.preview());
        CHECKS.eq("Load at 480", new Box(81, 223, 200, 28), bar.load().box());
        CHECKS.eq("Palette at 480", new Box(285, 223, 56, 28), bar.palette().box());
        CHECKS.eq("Add screenshots at 480", new Box(345, 223, 100, 28),
                bar.addScreenshots().box());

        LibraryLayout narrow = new LibraryLayout(320, 240, GAME);
        CHECKS.eq("search at 320", new Box(6, 22, 106, 20),
                narrow.search(narrow.upload("Upload from Template Manager", true)));
        Bar small = narrow.bar("Hut", DETAILS, "Load into Template", "Template Manager", 2,
                "Palette", "Add screenshots");
        CHECKS.eq("Load at 320", new Box(6, 193, 158, 28), small.load().box());
        CHECKS.eq("Load keeps its words at 320", "Load into Template",
                small.load().action().text());
        CHECKS.eq("Palette at 320", new Box(168, 193, 50, 28), small.palette().box());
        CHECKS.eq("Add screenshots at 320", new Box(222, 193, 92, 28),
                small.addScreenshots().box());
    }

    private static void columnsFollowTheWidth() {
        int[] columns = {4, 5, 6, 8, 8};
        for (int i = 0; i < WIDTHS.length; i++) {
            RowLayout.Metrics tiles = new LibraryLayout(WIDTHS[i], 270, GAME).tiles();
            CHECKS.eq("columns at " + WIDTHS[i], columns[i], tiles.columns());
            CHECKS.eq("tiles are wide enough at " + WIDTHS[i], true, tiles.cellWidth() >= 72);
        }
    }

    private static void hiddenBundlesAreReachable() {
        List<String> bundles = List.of("Medieval", "Redstone", "Farms", "Starter base", "Spawn");
        Tabs narrow = new LibraryLayout(320, 240, GAME)
                .tabs("Discover", "My Library", "All", bundles, "API key");
        CHECKS.eq("one bundle fits at 320", 1, narrow.bundles().size());
        CHECKS.eq("the rest go behind the menu", "...", narrow.more().label().text());
        Tabs wide = new LibraryLayout(640, 360, GAME)
                .tabs("Discover", "My Library", "All", bundles, "API key");
        CHECKS.eq("all bundles fit at 640", 5, wide.bundles().size());
        CHECKS.eq("then there is no menu", null, wide.more());
        for (int width = 320; width <= 960; width++) {
            Tabs tabs = new LibraryLayout(width, 240, GAME)
                    .tabs("Discover", "My Library", "All", bundles, "API key");
            CHECKS.eq("the key button is clear of the plus at " + width, true,
                    tabs.plus().box().right() < tabs.apiKey().box().x());
        }
        Box anchor = new LibraryLayout(320, 240, GAME).bundleMenuAnchor(narrow.more());
        CHECKS.eq("the menu stays on screen", true, anchor.x() >= 0 && anchor.right() <= 320);
    }

    private static void shorteningIsClean() {
        CHECKS.eq("text that fits is kept", "Farms", LibraryLayout.cut("Farms", 30, GAME));
        CHECKS.eq("no space before the dots", "My...", LibraryLayout.cut("My Library", 25, GAME));
        CHECKS.eq("no half character", "...",
                LibraryLayout.cut("\uD83C\uDFF0\uD83C\uDFF0", 14, GAME));
        CHECKS.eq("no room, no text", "", LibraryLayout.cut("Farms", 5, GAME));
    }
}
