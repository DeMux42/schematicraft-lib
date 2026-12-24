package com.schematicraft.lib.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

public final class SiteLimitsCheck {
    private static final String IMAGES = "count.upload.images";
    private static int checks;

    private static long now;
    private static final List<String> asked = new ArrayList<>();
    private static CompletableFuture<String> answer;

    public static void main(String[] args) {
        SiteLimits limits = limits();
        eq(5, limits.value(IMAGES, 5));
        limits.refresh("https://site");
        eq(List.of("https://site/api/limits"), asked);
        eq(5, limits.value(IMAGES, 5));
        answer.complete(body("{\"name\":\"" + IMAGES + "\",\"value\":8,\"unit\":\"images\"}"));
        eq(8, limits.value(IMAGES, 5));

        limits.refresh("https://site");
        eq(1, asked.size());
        now += 60 * 60 * 1000L;
        answer = new CompletableFuture<>();
        limits.refresh("https://site");
        eq(2, asked.size());
        answer.completeExceptionally(new java.io.IOException("offline"));
        eq(8, limits.value(IMAGES, 5));
        limits.refresh("https://site");
        eq(2, asked.size());

        answer = new CompletableFuture<>();
        limits.refresh("https://other");
        eq(5, limits.value(IMAGES, 5));

        eq(5, answered(CompletableFuture.failedFuture(new java.io.IOException("offline"))));
        eq(5, answered(CompletableFuture.completedFuture(body(
                "{\"name\":\"size.upload.file\",\"value\":50}"))));
        for (String malformed : List.of(
                "", "<html>Not found</html>", "{", "[]", "null", "{}", "{\"limits\":{}}",
                body("1,null,{}"),
                body("{\"name\":\"" + IMAGES + "\",\"value\":\"8\"}"),
                body("{\"name\":\"" + IMAGES + "\",\"value\":0}"),
                body("{\"name\":\"" + IMAGES + "\",\"value\":2.5}"),
                body("{\"name\":\"" + IMAGES + "\",\"value\":1e20}"))) {
            eq(5, answered(CompletableFuture.completedFuture(malformed)));
        }

        SiteLimits badAddress = new SiteLimits(url -> {
            throw new IllegalArgumentException(url);
        }, () -> now);
        badAddress.refresh("not a url");
        eq(5, badAddress.value(IMAGES, 5));

        System.out.println("SiteLimitsCheck: " + checks + " checks passed");
    }

    private static SiteLimits limits() {
        answer = new CompletableFuture<>();
        return new SiteLimits(url -> {
            asked.add(url);
            return answer;
        }, () -> now);
    }

    private static int answered(CompletableFuture<String> response) {
        SiteLimits limits = new SiteLimits(url -> response, () -> now);
        limits.refresh("https://site");
        return limits.value(IMAGES, 5);
    }

    private static String body(String entries) {
        return "{\"limits\":[" + entries + "]}";
    }

    private static void eq(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("check " + checks + ": expected <" + expected
                    + "> but was <" + actual + ">");
        }
    }
}
