package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

public class LibraryState {
    private static final LibraryState INSTANCE = new LibraryState();

    private List<BundleEntry> bundles = List.of();
    private List<SchematicEntry> unbundled = List.of();
    private boolean libraryLoaded = false;
    private boolean libraryLoading = false;
    private String libraryError = null;
    private long ticket = 0;
    private long revision = 0;

    private LibraryState() {}

    public static LibraryState get() { return INSTANCE; }

    public synchronized List<BundleEntry> getBundles() { return bundles; }
    public synchronized List<SchematicEntry> getUnbundled() { return unbundled; }
    public synchronized boolean isKnownToOwn(String schematicId) {
        return Stream.concat(unbundled.stream(),
                        bundles.stream().flatMap(bundle -> bundle.schematics().stream()))
                .anyMatch(schematic -> schematic.isOwn() && schematic.id().equals(schematicId));
    }

    public synchronized boolean isLibraryLoaded() { return libraryLoaded; }
    public synchronized boolean isLibraryLoading() { return libraryLoading; }
    @Nullable public synchronized String getLibraryError() { return libraryError; }
    public synchronized long revision() { return revision; }

    public synchronized boolean needsLoad() {
        return !libraryLoaded && !libraryLoading && libraryError == null;
    }

    public synchronized long beginLoad() {
        libraryLoading = true;
        libraryError = null;
        revision++;
        return ++ticket;
    }

    public synchronized boolean completeLoad(long loadTicket, List<BundleEntry> bundles,
                                             List<SchematicEntry> unbundled) {
        if (loadTicket != ticket) return false;
        this.bundles = bundles;
        this.unbundled = unbundled;
        libraryLoaded = true;
        libraryLoading = false;
        libraryError = null;
        revision++;
        return true;
    }

    public synchronized boolean failLoad(long loadTicket, String error) {
        if (loadTicket != ticket) return false;
        libraryLoading = false;
        libraryError = error;
        revision++;
        return true;
    }

    public synchronized void invalidateLibrary() {
        ticket++;
        revision++;
        libraryLoaded = false;
        libraryLoading = false;
        libraryError = null;
    }

    public synchronized void reset() {
        invalidateLibrary();
        bundles = List.of();
        unbundled = List.of();
    }

    public synchronized List<BundleOption> getBundleOptions() {
        List<BundleOption> options = new ArrayList<>();
        options.add(new BundleOption(null, "Unbundled"));
        for (BundleEntry b : bundles) {
            options.add(new BundleOption(b.id(), b.name()));
        }
        return options;
    }

    @Nullable
    public BundleOption findBundleOption(@Nullable String id) {
        return getBundleOptions().stream()
                .filter(option -> Objects.equals(option.id(), id))
                .findFirst().orElse(null);
    }

    public record BundleOption(String id, String name) {}
}
