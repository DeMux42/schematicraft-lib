package com.schematicraft.lib.core;

import com.schematicraft.api.SchematiCraftAPI;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.FileSystemException;

public record ApiFailure(Kind kind, String message) {
    private static final int MAX_BODY_CHARS = 500;

    public enum Kind { INVALID_KEY, THROTTLED, UNAVAILABLE, OTHER }

    public static final class HttpStatus extends RuntimeException {
        public final int status;
        public final String body;

        public HttpStatus(int status, String body) {
            super("HTTP " + status + ": " + IngameDownload.plain(body, MAX_BODY_CHARS));
            this.status = status;
            this.body = body;
        }
    }

    public static ApiFailure of(Throwable ex) {
        Throwable root = root(ex);
        if (root instanceof SchematiCraftAPI.QuotaExceededException) {
            return new ApiFailure(Kind.OTHER, rootMessage(ex));
        }
        if (root instanceof SchematiCraftAPI.APIException api) {
            return ofStatus(api.statusCode, rootMessage(ex));
        }
        if (root instanceof HttpStatus http) {
            return ofStatus(http.status, rootMessage(ex));
        }
        return new ApiFailure(root instanceof IOException ? Kind.UNAVAILABLE : Kind.OTHER,
                rootMessage(ex));
    }

    public static boolean mayPass(Throwable ex) {
        Kind kind = of(ex).kind();
        boolean refusedHere = IngameDownload.causeOf(ex, IllegalStateException.class) != null
                || IngameDownload.causeOf(ex, FileSystemException.class) != null;
        return kind == Kind.THROTTLED || kind == Kind.UNAVAILABLE && !refusedHere;
    }

    private static ApiFailure ofStatus(int status, String message) {
        return switch (status) {
            case 401 -> new ApiFailure(Kind.INVALID_KEY, message);
            case 429 -> new ApiFailure(Kind.THROTTLED, IngameDownload.refusal(429, null));
            default -> new ApiFailure(status >= 500 ? Kind.UNAVAILABLE : Kind.OTHER, message);
        };
    }

    @Nullable
    public static String uploadRefusal(Throwable ex) {
        if (IngameDownload.causeOf(ex, SchematiCraftAPI.RateLimitException.class) != null) {
            return IngameDownload.refusal(429, null);
        }
        SchematiCraftAPI.APIException api =
                IngameDownload.causeOf(ex, SchematiCraftAPI.APIException.class);
        if (api != null) return IngameDownload.serverMessage(api.statusCode, api.body);
        IllegalStateException local = IngameDownload.causeOf(ex, IllegalStateException.class);
        return local != null ? local.getMessage() : null;
    }

    public static String rootMessage(Throwable ex) {
        Throwable root = root(ex);
        return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
    }

    private static Throwable root(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null) root = root.getCause();
        return root;
    }
}
