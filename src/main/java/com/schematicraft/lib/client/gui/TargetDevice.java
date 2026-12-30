package com.schematicraft.lib.client.gui;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.function.Supplier;

public final class TargetDevice {
    public record Type(String id) {
        public Type {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Target id is required");
            }
        }

        public static Type of(String id) {
            return new Type(id);
        }
    }

    public enum Mode {
        SERVER,
        CLIENT_ONLY
    }

    public static final Type NONE = Type.of("schematicraft:none");

    private final Type type;
    private final Mode mode;
    private final Supplier<String> loadBlocker;
    private final boolean blocked;
    @Nullable private final String helpUrl;

    private TargetDevice(Type type, Mode mode, Supplier<String> loadBlocker,
                         boolean blocked, @Nullable String helpUrl) {
        this.type = Objects.requireNonNull(type);
        this.mode = Objects.requireNonNull(mode);
        this.loadBlocker = Objects.requireNonNull(loadBlocker);
        this.blocked = blocked;
        this.helpUrl = helpUrl;
    }

    public static TargetDevice of(Type type, Mode mode) {
        return of(type, mode, () -> null);
    }

    public static TargetDevice of(Type type, Mode mode, Supplier<String> loadBlocker) {
        return new TargetDevice(type, mode, loadBlocker, false, null);
    }

    public static TargetDevice none() {
        return of(NONE, Mode.CLIENT_ONLY);
    }

    public static TargetDevice blocked(Type type, String reason, @Nullable String helpUrl) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A blocked target needs a reason");
        }
        return new TargetDevice(type, Mode.CLIENT_ONLY, () -> reason, true, helpUrl);
    }

    public Type getType() { return type; }
    public Mode getMode() { return mode; }
    public boolean isAvailable() {
        return !blocked && !NONE.equals(type) && entry() != null;
    }

    public boolean isBlocked() {
        return blocked && entry() != null;
    }

    @Nullable public String loadBlocker() { return loadBlocker.get(); }
    @Nullable public String helpUrl() { return helpUrl; }

    private TargetCatalog.Entry entry() {
        return TargetCatalog.get(type);
    }

    public String getDisplayName() {
        TargetCatalog.Entry entry = entry();
        return entry != null ? entry.label() : "no target";
    }

    public String getLoadButtonText() {
        TargetCatalog.Entry entry = entry();
        return entry != null ? entry.loadButtonText() : "No target";
    }

    public String getDestinationHint() {
        TargetCatalog.Entry entry = entry();
        return entry != null ? entry.destinationHint() : "";
    }

    public String getLoadedLabel() {
        TargetCatalog.Entry entry = entry();
        return entry != null ? entry.loadedLabel() : "";
    }

    public String getDownloadFormat() {
        TargetCatalog.Entry entry = entry();
        return entry != null ? entry.downloadFormat() : "";
    }

    public String getDownloadEditor() {
        TargetCatalog.Entry entry = entry();
        return entry != null ? entry.downloadEditor() : "";
    }

    public String getModeLabel() {
        return mode == Mode.SERVER ? "Server" : "Client-only";
    }
}
