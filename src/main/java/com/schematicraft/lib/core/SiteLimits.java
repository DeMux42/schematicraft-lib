package com.schematicraft.lib.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.LongSupplier;

public final class SiteLimits {
    public static final String PATH = "/api/limits";

    private static final long KEEP_MS = 60 * 60 * 1000L;
    private static final long RETRY_MS = 5 * 60 * 1000L;

    private final Function<String, CompletableFuture<String>> fetch;
    private final LongSupplier clock;
    private volatile Map<String, Integer> values = Map.of();
    private String server = "";
    private long nextFetchMs;

    public SiteLimits(Function<String, CompletableFuture<String>> fetch, LongSupplier clock) {
        this.fetch = fetch;
        this.clock = clock;
    }

    public synchronized void refresh(String serverUrl) {
        long now = clock.getAsLong();
        if (!serverUrl.equals(server)) {
            server = serverUrl;
            values = Map.of();
        } else if (now < nextFetchMs) {
            return;
        }
        nextFetchMs = now + RETRY_MS;
        CompletableFuture<String> answer;
        try {
            answer = fetch.apply(serverUrl + PATH);
        } catch (RuntimeException e) {
            return;
        }
        answer.thenAccept(body -> accept(serverUrl, body));
    }

    private synchronized void accept(String serverUrl, String body) {
        Map<String, Integer> parsed = parse(body);
        if (parsed.isEmpty() || !serverUrl.equals(server)) return;
        values = parsed;
        nextFetchMs = clock.getAsLong() + KEEP_MS;
    }

    public int value(String name, int fallback) {
        return values.getOrDefault(name, fallback);
    }

    private static Map<String, Integer> parse(String body) {
        Map<String, Integer> out = new HashMap<>();
        try {
            for (JsonElement entry : JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("limits")) {
                if (!entry.isJsonObject()) continue;
                JsonObject limit = entry.getAsJsonObject();
                JsonElement name = limit.get("name");
                JsonElement value = limit.get("value");
                if (name == null || value == null || !name.isJsonPrimitive() || !value.isJsonPrimitive()
                        || !value.getAsJsonPrimitive().isNumber()) continue;
                double number = value.getAsDouble();
                if (number >= 1 && number <= Integer.MAX_VALUE && number == Math.floor(number)) {
                    out.put(name.getAsString(), (int) number);
                }
            }
        } catch (RuntimeException e) {
            return Map.of();
        }
        return out;
    }
}
