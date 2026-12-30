package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class UploadDraft<S> {
    public record Build<S>(S source, String id, String label) {}

    @Nullable private final String startingBundleId;
    private final List<Path> images = new ArrayList<>();
    @Nullable private Build<S> build;
    @Nullable private String bundleId;
    private String title = "";
    private String description = "";
    private boolean sending;
    private int imagesBeingSaved;
    private boolean imageLost;
    @Nullable private String failure;

    UploadDraft(@Nullable Build<S> build, @Nullable String startingBundleId) {
        this.build = build;
        this.startingBundleId = startingBundleId;
        this.bundleId = startingBundleId;
    }

    @Nullable public Build<S> build() { return build; }
    @Nullable public String startingBundleId() { return startingBundleId; }
    @Nullable public String bundleId() { return bundleId; }
    public String title() { return title; }
    public String description() { return description; }
    public List<Path> images() { return Collections.unmodifiableList(images); }
    public int imageCount() { return images.size() + imagesBeingSaved; }
    public boolean isSavingImages() { return imagesBeingSaved > 0; }
    public boolean hasLostImage() { return imageLost; }
    public boolean isSending() { return sending; }
    @Nullable public String failure() { return failure; }

    public boolean isChanged() {
        return !title.isBlank() || !description.isBlank() || imageCount() > 0
                || !Objects.equals(bundleId, startingBundleId);
    }

    void bind(Build<S> picked) {
        build = picked;
    }

    public void setTitle(String text) { title = text; }
    public void setDescription(String text) { description = text; }
    public void setBundleId(@Nullable String id) { bundleId = id; }

    public void imageBeingSaved() {
        imagesBeingSaved++;
        imageLost = false;
    }

    public void imageSaved(Path image) {
        imagesBeingSaved--;
        images.add(image);
    }

    public void imageLost(boolean shown) {
        imagesBeingSaved--;
        imageLost = !shown;
    }

    public void removeImage(Path image) { images.remove(image); }

    @Nullable
    public UploadRequest startSending() {
        if (sending || isSavingImages() || build == null || title.isBlank()) return null;
        sending = true;
        imageLost = false;
        failure = null;
        return new UploadRequest(build.id(), title.trim(), description.trim(),
                bundleId, List.copyOf(images));
    }

    public void sendingFailed(String reason) {
        sending = false;
        failure = reason;
    }
}
