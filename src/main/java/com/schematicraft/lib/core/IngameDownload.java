package com.schematicraft.lib.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;

import javax.annotation.Nullable;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
        for (Throwable c = ex; c != null; c = c.getCause()) {
            if (c instanceof ConfirmLoss confirm) return confirm.loss;
        }
        return null;
    }

    public static String failure(int status, @Nullable String body) {
        return switch (status) {
            case 409 -> "Schematic is still being analyzed. Try again in a moment.";
            case 402 -> "Download quota exceeded.";
            case 429 -> "Too many requests. Wait a moment.";
            default -> "HTTP " + status + ": " + plain(body == null ? "" : body, 500);
        };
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
