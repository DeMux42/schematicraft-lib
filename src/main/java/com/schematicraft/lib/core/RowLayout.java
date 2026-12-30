package com.schematicraft.lib.core;

import java.util.ArrayList;
import java.util.List;

public final class RowLayout {
    public record Metrics(int columns, int left, int cellWidth, int cellHeight,
                          int headerHeight, int gap) {}

    public record Row(int top, int height, int firstEntry, int firstTile, int tiles) {
        public boolean isHeader() { return tiles == 0; }
    }

    private final Metrics metrics;
    private final List<Row> rows;
    private final int tileCount;
    private final int contentHeight;

    private RowLayout(Metrics metrics, List<Row> rows, int tileCount, int contentHeight) {
        this.metrics = metrics;
        this.rows = rows;
        this.tileCount = tileCount;
        this.contentHeight = contentHeight;
    }

    public static RowLayout of(boolean[] headers, Metrics metrics) {
        List<Row> rows = new ArrayList<>();
        int top = 0;
        int tile = 0;
        int entry = 0;
        while (entry < headers.length) {
            int first = entry;
            int height;
            if (headers[entry]) {
                height = metrics.headerHeight();
                entry++;
                rows.add(new Row(top, height, first, tile, 0));
            } else {
                height = metrics.cellHeight();
                while (entry < headers.length && !headers[entry]
                        && entry - first < metrics.columns()) entry++;
                rows.add(new Row(top, height, first, tile, entry - first));
                tile += entry - first;
            }
            top += height + metrics.gap();
        }
        return new RowLayout(metrics, rows, tile, top);
    }

    public int tileCount() { return tileCount; }
    public int contentHeight() { return contentHeight; }

    public List<Row> visible(int top, int bottom) {
        int from = firstRowEndingAfter(top);
        int to = from;
        while (to < rows.size() && rows.get(to).top() < bottom) to++;
        return rows.subList(from, to);
    }

    public int tileAt(int x, int y) {
        int index = firstRowEndingAfter(y);
        if (index == rows.size() || x < metrics.left()) return -1;
        Row row = rows.get(index);
        int step = metrics.cellWidth() + metrics.gap();
        int column = (x - metrics.left()) / step;
        boolean inGap = (x - metrics.left()) % step >= metrics.cellWidth();
        if (y < row.top() || inGap || column >= row.tiles()) return -1;
        return row.firstTile() + column;
    }

    public int firstTileFrom(int top) {
        for (int i = firstRowEndingAfter(top); i < rows.size(); i++) {
            if (!rows.get(i).isHeader()) return rows.get(i).firstTile();
        }
        return -1;
    }

    public int topOf(int tile) {
        return rows.get(rowOf(tile)).top();
    }

    public int move(int tile, int dx, int dy) {
        if (dy == 0) {
            int moved = tile + dx;
            return moved >= 0 && moved < tileCount ? moved : tile;
        }
        int start = rowOf(tile);
        int column = tile - rows.get(start).firstTile();
        int nearest = -1;
        for (int i = start + dy; i >= 0 && i < rows.size(); i += dy) {
            Row row = rows.get(i);
            if (row.isHeader()) continue;
            if (column < row.tiles()) return row.firstTile() + column;
            if (nearest < 0) nearest = row.firstTile() + row.tiles() - 1;
        }
        return nearest >= 0 ? nearest : tile;
    }

    public int page(int tile, int distance, int direction) {
        int start = rowOf(tile);
        int column = tile - rows.get(start).firstTile();
        int origin = rows.get(start).top();
        int landed = tile;
        for (int i = start + direction; i >= 0 && i < rows.size(); i += direction) {
            Row row = rows.get(i);
            if (row.isHeader()) continue;
            if (landed != tile && Math.abs(row.top() - origin) > distance) break;
            landed = row.firstTile() + Math.min(column, row.tiles() - 1);
        }
        return landed;
    }

    private int rowOf(int tile) {
        int low = 0;
        int high = rows.size() - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            Row row = rows.get(middle);
            if (row.firstTile() + row.tiles() > tile) high = middle; else low = middle + 1;
        }
        return low;
    }

    private int firstRowEndingAfter(int y) {
        int low = 0;
        int high = rows.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            Row row = rows.get(middle);
            if (row.top() + row.height() > y) high = middle; else low = middle + 1;
        }
        return low;
    }
}
