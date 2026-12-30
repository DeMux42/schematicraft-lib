package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.List;

public final class PaletteFetch {
    private List<PaletteEntry> palettes = List.of();
    @Nullable private ApiFailure failure;
    private boolean loading;
    private boolean loaded;
    private long ticket;

    public List<PaletteEntry> palettes() { return palettes; }
    @Nullable public ApiFailure failure() { return failure; }
    public boolean isLoading() { return loading; }

    public boolean needsLoad() {
        return !loaded && !loading && failure == null;
    }

    public long begin() {
        loading = true;
        failure = null;
        return ++ticket;
    }

    public boolean complete(long fetch, List<PaletteEntry> found) {
        if (fetch != ticket) return false;
        palettes = found;
        loading = false;
        loaded = true;
        return true;
    }

    public boolean fail(long fetch, ApiFailure reason) {
        if (fetch != ticket) return false;
        failure = reason;
        loading = false;
        return true;
    }

    public void detach() {
        ticket++;
        loading = false;
    }
}
