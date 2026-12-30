package com.schematicraft.lib.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public final class PreviewShelfCheck {
    private static final Checks CHECKS = new Checks("PreviewShelfCheck");
    private static final int FRAMES = 100;

    private record Template(String build) {}

    private static final class Mesh implements PreviewShelf.Mesh {
        private final String build;
        private final Set<String> live;

        private Mesh(String build, Set<String> live) {
            this.build = build;
            this.live = live;
            live.add(build);
        }

        @Override
        public void release() {
            live.remove(build);
        }
    }

    private static final class Bench {
        private final Set<String> live = new TreeSet<>();
        private final List<String> builds = new ArrayList<>();
        private final List<String> reads = new ArrayList<>();
        private final List<String> failures = new ArrayList<>();
        private final PreviewShelf<Template, Mesh> shelf = new PreviewShelf<>(100,
                this::build, failure -> failures.add(failure.getMessage()));

        private Mesh build(Template template) {
            builds.add(template.build());
            if (template.build().startsWith("broken")) {
                throw new IllegalStateException(template.build());
            }
            return template.build().startsWith("empty") ? null : new Mesh(template.build(), live);
        }

        private void download(String id, String build, long bytes) {
            reads.add(build);
            shelf.remember(id, build == null ? null : new Template(build), bytes);
        }

        private String drawn(String id) {
            Mesh mesh = null;
            for (int frame = 0; frame < FRAMES; frame++) mesh = shelf.meshFor(id);
            return mesh == null ? null : mesh.build;
        }
    }

    public static void main(String[] args) {
        eachDownloadIsBuiltOnce();
        oneBuildNeverDrawsForAnother();
        aNewDownloadReplacesTheOldOne();
        evictionReleasesTheMesh();
        clearingReleasesEverything();
        reloadedResourcesRebuildTheMesh();
        aHalfBuiltMeshIsReleased();
        cellsFollowTheTemplateOrder();
        CHECKS.finish();
    }

    private static void eachDownloadIsBuiltOnce() {
        Bench bench = new Bench();
        bench.download("a", "castle", 10);
        bench.download("b", "broken", 10);
        bench.download("c", "empty", 10);
        bench.download("d", null, 0);
        CHECKS.eq("a valid build is drawn", "castle", bench.drawn("a"));
        CHECKS.eq("a broken build shows its image", null, bench.drawn("b"));
        CHECKS.eq("an empty build shows its image", null, bench.drawn("c"));
        CHECKS.eq("an unsupported build shows its image", null, bench.drawn("d"));
        CHECKS.eq("one attempt each, whatever the outcome",
                List.of("castle", "broken", "empty"), bench.builds);
        CHECKS.eq("drawing reads nothing", 4, bench.reads.size());
        CHECKS.eq("the failure is reported once", List.of("broken"), bench.failures);
    }

    private static void oneBuildNeverDrawsForAnother() {
        for (String other : new String[] {"tower", "broken", "empty", null}) {
            Bench bench = new Bench();
            bench.download("a", "castle", 10);
            bench.download("b", other, 10);
            bench.drawn("a");
            CHECKS.eq("B after A, B is " + other, "tower".equals(other) ? "tower" : null,
                    bench.drawn("b"));
            CHECKS.eq("never downloaded after A", null, bench.drawn("z"));
            CHECKS.eq("back to A after " + other, "castle", bench.drawn("a"));
            CHECKS.eq("one mesh is alive after " + other, Set.of("castle"), bench.live);
        }
    }

    private static void aNewDownloadReplacesTheOldOne() {
        Bench bench = new Bench();
        bench.download("a", "castle", 10);
        bench.drawn("a");
        bench.download("a", "castle 2", 10);
        CHECKS.eq("the old mesh goes at once", Set.of(), bench.live);
        CHECKS.eq("the new download is drawn", "castle 2", bench.drawn("a"));
        bench.download("a", null, 0);
        CHECKS.eq("an unreadable update draws nothing old", null, bench.drawn("a"));
        CHECKS.eq("and holds no mesh", Set.of(), bench.live);
    }

    private static void evictionReleasesTheMesh() {
        Bench bench = new Bench();
        bench.download("a", "castle", 60);
        bench.drawn("a");
        bench.download("b", "tower", 60);
        CHECKS.eq("an evicted build has no mesh", Set.of(), bench.live);
        CHECKS.eq("an evicted build is not drawn", null, bench.drawn("a"));
        CHECKS.eq("the newest is kept", "tower", bench.drawn("b"));
        bench.download("c", "city", 101);
        CHECKS.eq("one over the limit is not kept", null, bench.drawn("c"));
        CHECKS.eq("and evicts nothing", "tower", bench.drawn("b"));
    }

    private static void clearingReleasesEverything() {
        Bench bench = new Bench();
        bench.download("a", "castle", 60);
        bench.drawn("a");
        bench.shelf.clear();
        CHECKS.eq("no mesh after a disconnect", Set.of(), bench.live);
        CHECKS.eq("no build after a disconnect", null, bench.drawn("a"));
        bench.download("b", "tower", 60);
        CHECKS.eq("the space is free again", "tower", bench.drawn("b"));
    }

    private static void reloadedResourcesRebuildTheMesh() {
        Bench bench = new Bench();
        bench.download("a", "castle", 10);
        bench.drawn("a");
        bench.shelf.releaseMesh();
        CHECKS.eq("a reload releases the mesh", Set.of(), bench.live);
        CHECKS.eq("the next frame draws again", "castle", bench.drawn("a"));
        CHECKS.eq("without another read", 1, bench.reads.size());
        bench.shelf.giveUpOnMesh();
        CHECKS.eq("a mesh that cannot be drawn is not retried", null, bench.drawn("a"));
        CHECKS.eq("and is released", Set.of(), bench.live);
    }

    private static void aHalfBuiltMeshIsReleased() {
        List<String> released = new ArrayList<>();
        CHECKS.fails("the failure comes through", () -> OwnedParts.build(parts -> {
            parts.own(() -> released.add("first buffer"));
            parts.own(() -> released.add("second buffer"));
            throw new IllegalStateException("out of memory");
        }));
        CHECKS.eq("finished buffers are released", List.of("first buffer", "second buffer"),
                released);
        released.clear();
        OwnedParts whole = OwnedParts.build(parts -> {
            parts.own(() -> released.add("buffer"));
            return parts;
        });
        CHECKS.eq("a whole mesh keeps its buffers", List.of(), released);
        whole.release();
        whole.release();
        CHECKS.eq("and releases them once", List.of("buffer"), released);
    }

    private static void cellsFollowTheTemplateOrder() {
        CellBox box = CellBox.between(new int[] {3, 1, -3}, new int[] {0, 0, 0});
        CHECKS.eq("corners in any order", new CellBox(4, 2, 4), box);
        CHECKS.eq("x runs first", List.of(1, 0, 0), List.of(box.x(1), box.y(1), box.z(1)));
        CHECKS.eq("then y", List.of(0, 1, 0), List.of(box.x(4), box.y(4), box.z(4)));
        CHECKS.eq("then z", List.of(0, 0, 1), List.of(box.x(8), box.y(8), box.z(8)));
        CHECKS.eq("a full template", true, box.holds(32));
        CHECKS.eq("a cell missing", false, box.holds(31));
        CHECKS.eq("a huge box is no match", false,
                new CellBox(1 << 30, 1 << 30, 16).holds(0x7FFFFFF0));
        CHECKS.fails("corners past the number range", () -> CellBox.between(
                new int[] {Integer.MIN_VALUE, 0, 0}, new int[] {Integer.MAX_VALUE, 0, 0}));
    }
}
