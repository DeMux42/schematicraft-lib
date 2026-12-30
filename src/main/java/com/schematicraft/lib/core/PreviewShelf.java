package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

public final class PreviewShelf<T, M extends PreviewShelf.Mesh> {
    public interface Mesh {
        void release();
    }

    private record Kept<T>(T template, long bytes) {}

    private final long maxBytes;
    private final Function<T, M> builder;
    private final Consumer<RuntimeException> buildFailed;
    private final LinkedHashMap<String, Kept<T>> templates = new LinkedHashMap<>(16, 0.75f, true);
    private long bytes;
    @Nullable private T attempted;
    @Nullable private M mesh;

    public PreviewShelf(long maxBytes, Function<T, M> builder,
                        Consumer<RuntimeException> buildFailed) {
        this.maxBytes = maxBytes;
        this.builder = builder;
        this.buildFailed = buildFailed;
    }

    public void remember(String id, @Nullable T template, long templateBytes) {
        Kept<T> previous = templates.remove(id);
        if (previous != null) dropped(previous);
        if (template == null || templateBytes > maxBytes) return;
        templates.put(id, new Kept<>(template, templateBytes));
        bytes += templateBytes;
        Iterator<Kept<T>> oldest = templates.values().iterator();
        while (bytes > maxBytes) {
            Kept<T> evicted = oldest.next();
            oldest.remove();
            dropped(evicted);
        }
    }

    private void dropped(Kept<T> kept) {
        bytes -= kept.bytes();
        if (kept.template() == attempted) releaseMesh();
    }

    @Nullable
    public M meshFor(String id) {
        Kept<T> kept = templates.get(id);
        if (kept == null) return null;
        if (kept.template() != attempted) {
            releaseMesh();
            attempted = kept.template();
            try {
                mesh = builder.apply(attempted);
            } catch (RuntimeException e) {
                buildFailed.accept(e);
            }
        }
        return mesh;
    }

    public void giveUpOnMesh() {
        M broken = mesh;
        mesh = null;
        if (broken != null) broken.release();
    }

    public void releaseMesh() {
        attempted = null;
        giveUpOnMesh();
    }

    public void clear() {
        templates.clear();
        bytes = 0;
        releaseMesh();
    }
}
