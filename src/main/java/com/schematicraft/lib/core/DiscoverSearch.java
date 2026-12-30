package com.schematicraft.lib.core;

import javax.annotation.Nullable;

public final class DiscoverSearch {
    public enum Enter { SUBMIT, RETRY, WAIT, LOAD }

    private static final int IDLE_MS = 650;
    private static final int MIN_IDLE_QUERY = 2;

    private final DiscoverState state;
    private long editedAt;
    private boolean submitted;

    public DiscoverSearch(DiscoverState state) {
        this.state = state;
    }

    public void edit(long now) {
        editedAt = now;
        submitted = false;
    }

    public void submit() {
        submitted = true;
    }

    public Enter enter(String text) {
        if (isPending(text)) return Enter.SUBMIT;
        if (state.getError() != null) return Enter.RETRY;
        return state.isLoaded() ? Enter.LOAD : Enter.WAIT;
    }

    @Nullable
    public String nextRequest(String text, long now) {
        if (!isPending(text)) {
            submitted = false;
            return null;
        }
        if (state.isLoading()) return null;
        String query = text.trim();
        boolean searchable = query.isEmpty() || query.length() >= MIN_IDLE_QUERY;
        if (!submitted && !(searchable && now - editedAt > IDLE_MS)) return null;
        submitted = false;
        return query;
    }

    private boolean isPending(String text) {
        return !text.trim().equals(state.getQuery());
    }
}
