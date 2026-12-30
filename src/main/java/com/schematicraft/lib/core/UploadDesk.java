package com.schematicraft.lib.core;

import javax.annotation.Nullable;

public final class UploadDesk<S> {
    private UploadDraft<S> draft = new UploadDraft<>(null, null);

    public UploadDraft<S> draft() {
        return draft;
    }

    public boolean holdsWork() {
        return draft.isSending() || draft.isChanged();
    }

    public void startOver(@Nullable UploadDraft.Build<S> build, @Nullable String bundleId) {
        draft = new UploadDraft<>(build, bundleId);
    }

    public void clear() {
        startOver(null, null);
    }

    public boolean pick(UploadDraft.Build<S> picked) {
        UploadDraft.Build<S> bound = draft.build();
        if (bound != null && !bound.id().equals(picked.id()) && holdsWork()) return false;
        draft.bind(picked);
        return true;
    }

    public boolean finish(UploadDraft<S> sent) {
        if (sent != draft) return false;
        clear();
        return true;
    }
}
