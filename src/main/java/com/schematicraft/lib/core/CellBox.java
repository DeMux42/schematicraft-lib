package com.schematicraft.lib.core;

public record CellBox(int width, int height, int length) {
    public static CellBox between(int[] start, int[] end) {
        return new CellBox(span(start[0], end[0]), span(start[1], end[1]), span(start[2], end[2]));
    }

    private static int span(int from, int to) {
        return Math.addExact(Math.absExact(Math.subtractExact(to, from)), 1);
    }

    public boolean holds(int cells) {
        return cells % length == 0 && (long) width * height == cells / length;
    }

    public int x(int cell) { return cell % width; }
    public int y(int cell) { return cell / width % height; }
    public int z(int cell) { return cell / width / height; }

    public int longestSide() {
        return Math.max(width, Math.max(height, length));
    }
}
