package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

public final class ThumbnailStore<I, T> {
    public interface Host<I, T> {
        @Nullable I load(String url) throws Exception;
        T register(I image);
        void discard(I image);
        void release(T texture);
        long bytes(I image);
    }

    public static final int MAX_PENDING = 32;
    private static final int MAX_FAILURES = 256;
    private static final long FIRST_RETRY_MS = 5_000;
    private static final long LAST_RETRY_MS = 5 * 60_000;

    private record Held<T>(T texture, long bytes) {}

    private record Failure(String url, long waitMs, long retryAt) {}

    private static final class Request {
        private final String key;
        private final String url;
        private volatile boolean revoked;

        private Request(String key, String url) {
            this.key = key;
            this.url = url;
        }
    }

    private final Host<I, T> host;
    private final Executor workers;
    private final Executor clientThread;
    private final LongSupplier clock;
    private final long maxBytes;

    private final LinkedHashMap<String, Held<T>> held = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<String, Request> pending = new HashMap<>();
    private final Map<String, Failure> failures = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Failure> eldest) {
            return size() > MAX_FAILURES;
        }
    };
    private long heldBytes;

    public ThumbnailStore(Host<I, T> host, Executor workers, Executor clientThread,
                          LongSupplier clock, long maxBytes) {
        this.host = host;
        this.workers = workers;
        this.clientThread = clientThread;
        this.clock = clock;
        this.maxBytes = maxBytes;
    }

    @Nullable
    public T get(String key, String url) {
        Held<T> found = held.get(key);
        if (found != null) return found.texture();
        if (!pending.containsKey(key) && pending.size() < MAX_PENDING && mayTry(key, url)) {
            Request request = new Request(key, url);
            pending.put(key, request);
            workers.execute(() -> fetch(request));
        }
        return null;
    }

    private boolean mayTry(String key, String url) {
        Failure failure = failures.get(key);
        return failure == null || !failure.url().equals(url)
                || clock.getAsLong() >= failure.retryAt();
    }

    private void fetch(Request request) {
        if (request.revoked) return;
        I image = null;
        try {
            image = host.load(request.url);
        } catch (Exception ignored) {
        } finally {
            I loaded = image;
            clientThread.execute(() -> arrive(request, loaded));
        }
    }

    private void arrive(Request request, @Nullable I image) {
        if (request.revoked) {
            if (image != null) host.discard(image);
            return;
        }
        pending.remove(request.key);
        if (image == null) {
            failed(request);
            return;
        }
        long bytes = host.bytes(image);
        T texture;
        try {
            texture = host.register(image);
        } catch (RuntimeException e) {
            host.discard(image);
            failed(request);
            return;
        }
        failures.remove(request.key);
        held.put(request.key, new Held<>(texture, bytes));
        heldBytes += bytes;
        evictOldest();
    }

    private void failed(Request request) {
        Failure before = failures.remove(request.key);
        long wait = before == null || !before.url().equals(request.url) ? FIRST_RETRY_MS
                : Math.min(LAST_RETRY_MS, before.waitMs() * 4);
        failures.put(request.key, new Failure(request.url, wait, clock.getAsLong() + wait));
    }

    private void evictOldest() {
        Iterator<Held<T>> oldest = held.values().iterator();
        while (heldBytes > maxBytes && held.size() > 1) {
            Held<T> evicted = oldest.next();
            oldest.remove();
            heldBytes -= evicted.bytes();
            host.release(evicted.texture());
        }
    }

    public void clear() {
        pending.values().forEach(request -> request.revoked = true);
        pending.clear();
        failures.clear();
        held.values().forEach(entry -> host.release(entry.texture()));
        held.clear();
        heldBytes = 0;
    }
}
