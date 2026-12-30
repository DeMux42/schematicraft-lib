package com.schematicraft.lib.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;

import javax.annotation.Nullable;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class IngameDownload {
    private IngameDownload() {}

    private static final Pattern RELEASE =
            Pattern.compile("^(1\\.\\d{1,2}(\\.\\d{1,2})?|[2-9]\\d\\.\\d{1,2}(\\.\\d{1,2})?)$");

    private static final Map<String, String> FACETS = Map.of(
            "blocks", "Blocks",
            "blocks.modded", "Modded blocks",
            "block_entities", "Block data",
            "items", "Items",
            "entities", "Entities");

    public static final int MAX_MESSAGES = 4;
    public static final int MAX_MESSAGE_CHARS = 200;

    public static final int MAX_ERROR_BYTES = 256 * 1024;

    @Nullable
    public static String release(@Nullable String versionName) {
        if (versionName == null) return null;
        String v = versionName.trim();
        return RELEASE.matcher(v).matches() ? v : null;
    }

    public static String query(String format, String targetEditor, @Nullable String release,
                               @Nullable String paletteId, boolean confirm) {
        StringBuilder q = new StringBuilder("format=").append(enc(format))
                .append("&targetEditor=").append(enc(targetEditor));
        if (release != null) q.append("&targetVersion=").append(enc(release));
        if (paletteId != null) q.append("&paletteId=").append(enc(paletteId));
        if (confirm) q.append("&confirm=true");
        return q.toString();
    }

    public record Loss(List<String> lost, List<String> messages) {
        public List<String> lostLines() {
            List<String> out = new ArrayList<>();
            for (String facet : lost) {
                out.add(FACETS.getOrDefault(facet, facet.replace('_', ' ')) + " not kept");
            }
            return out;
        }
    }

    public static final class ConfirmLoss extends RuntimeException {
        public final Loss loss;

        public ConfirmLoss(Loss loss) {
            super("Some of this build does not carry over");
            this.loss = loss;
        }
    }

    public record Payload(@Nullable String downloadId, byte[] data) {}

    public static final class TooLarge extends RuntimeException {
        @Nullable public final String downloadId;
        public final long bytes;
        public final long limit;

        TooLarge(@Nullable String downloadId, long bytes, long limit) {
            super("Too large to load safely: " + formatBytes(bytes)
                    + " (limit " + formatBytes(limit) + ")");
            this.downloadId = downloadId;
            this.bytes = bytes;
            this.limit = limit;
        }

        private static String formatBytes(long bytes) {
            if (bytes >= 1024L * 1024L) {
                return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
            }
            return Math.max(1L, bytes / 1024L) + " KB";
        }
    }

    public static Payload readPayload(Path file, @Nullable String downloadId, long maxBytes)
            throws IOException {
        long bytes = Files.size(file);
        if (maxBytes > 0 && bytes > maxBytes) throw new TooLarge(downloadId, bytes, maxBytes);
        return new Payload(downloadId, Files.readAllBytes(file));
    }

    @Nullable
    public static Loss parseConfirmLoss(int status, @Nullable String body) {
        if (status != 409 || body == null) return null;
        try {
            JsonElement root = JsonParser.parseString(body);
            if (!root.isJsonObject()) return null;
            JsonObject o = root.getAsJsonObject();
            if (!"CONFIRM_LOSS".equals(string(o.get("error")))) return null;
            List<String> messages = new ArrayList<>();
            JsonElement report = o.get("report");
            if (report != null && report.isJsonObject()) {
                for (String m : strings(report.getAsJsonObject().get("messages"))) {
                    if (messages.size() == MAX_MESSAGES) break;
                    String plain = plain(m, MAX_MESSAGE_CHARS);
                    if (!plain.isEmpty()) messages.add(plain);
                }
            }
            return new Loss(strings(o.get("lost")), messages);
        } catch (JsonParseException | IllegalStateException e) {
            return null;
        }
    }

    @Nullable
    public static Loss lossOf(@Nullable Throwable ex) {
        ConfirmLoss confirm = causeOf(ex, ConfirmLoss.class);
        return confirm != null ? confirm.loss : null;
    }

    @Nullable
    public static <T extends Throwable> T causeOf(@Nullable Throwable ex, Class<T> type) {
        for (Throwable c = ex; c != null; c = c.getCause()) {
            if (type.isInstance(c)) return type.cast(c);
        }
        return null;
    }

    @Nullable
    public static String refusal(int status, @Nullable String body) {
        return switch (status) {
            case 409 -> "Schematic is still being analyzed. Try again in a moment.";
            case 402 -> "Download quota exceeded.";
            case 429 -> "Too many requests. Wait a moment.";
            default -> serverMessage(status, body);
        };
    }

    @Nullable
    public static String refusalOf(@Nullable Throwable ex) {
        TooLarge tooLarge = causeOf(ex, TooLarge.class);
        if (tooLarge != null) return tooLarge.getMessage();
        ApiFailure.HttpStatus http = causeOf(ex, ApiFailure.HttpStatus.class);
        return http != null ? refusal(http.status, http.body) : null;
    }

    @Nullable
    public static String serverMessage(int status, @Nullable String body) {
        if (status < 400 || status >= 500 || body == null) return null;
        try {
            JsonElement root = JsonParser.parseString(body);
            if (!root.isJsonObject()) return null;
            String message = string(root.getAsJsonObject().get("message"));
            String words = message == null ? "" : plain(message, MAX_MESSAGE_CHARS);
            return words.isEmpty() ? null : words;
        } catch (JsonParseException e) {
            return null;
        }
    }

    public static String plain(String s, int max) {
        String t = s.replaceAll("\u00a7.?", "")
                .replaceAll("[\\p{Cntrl}\\s]+", " ")
                .trim();
        return t.length() <= max ? t : t.substring(0, max - 3).trim() + "...";
    }

    private static List<String> strings(@Nullable JsonElement e) {
        List<String> out = new ArrayList<>();
        if (e == null || !e.isJsonArray()) return out;
        JsonArray arr = e.getAsJsonArray();
        for (JsonElement item : arr) {
            String s = string(item);
            if (s != null) out.add(s);
        }
        return out;
    }

    @Nullable
    private static String string(@Nullable JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()
                ? e.getAsString() : null;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
