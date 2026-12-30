package com.schematicraft.lib.core;

import com.google.gson.*;
import java.util.ArrayList;
import java.util.List;

public class ApiJsonParser {

    public static LibraryData parseLibrary(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        List<BundleEntry> bundles = new ArrayList<>();
        List<SchematicEntry> unbundled = new ArrayList<>();

        for (JsonElement be : requiredArray(root, "bundles")) {
            JsonObject b = be.getAsJsonObject();
            List<SchematicEntry> schems = new ArrayList<>();
            JsonArray schemsArr = b.getAsJsonArray("schematics");
            if (schemsArr != null) {
                for (JsonElement se : schemsArr) {
                    schems.add(parseSchematic(se.getAsJsonObject(), false));
                }
            }
            bundles.add(new BundleEntry(
                    str(b, "id"), str(b, "name"),
                    str(b, "description"), schems));
        }

        for (JsonElement se : requiredArray(root, "unbundled")) {
            unbundled.add(parseSchematic(se.getAsJsonObject(), true));
        }

        return new LibraryData(bundles, unbundled);
    }

    public record SearchPage(List<SchematicEntry> results, int page,
                            boolean hasMore, int total) {}

    public static SearchPage parseSearchPage(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        List<SchematicEntry> out = new ArrayList<>();

        for (JsonElement re : requiredArray(root, "results")) {
            if (!re.isJsonObject()) continue;
            JsonObject r = re.getAsJsonObject();
            out.add(new SchematicEntry(
                    str(r, "id"),
                    str(r, "title"),
                    str(r, "description"),
                    ownerName(r),
                    str(r, "thumbnailUrl"),
                    intVal(r, "downloads"),
                    true,
                    intVal(r, "blockCount"),
                    dim(r, "width"), dim(r, "height"), dim(r, "length"), false));
        }

        return new SearchPage(out,
                root.has("page") ? intVal(root, "page") : 1,
                boolVal(root, "hasMore"),
                intVal(root, "total"));
    }

    private static String ownerName(JsonObject obj) {
        if (obj.has("owner") && obj.get("owner").isJsonObject()) {
            return str(obj.getAsJsonObject("owner"), "username");
        }
        return str(obj, "ownerName");
    }

    public static String parseStatusTier(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (root.has("user")) {
            JsonObject user = root.getAsJsonObject("user");
            return str(user, "tier");
        }
        return "unknown";
    }

    public static String parseBundleId(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        return str(root, "id");
    }

    public static UploadOutcome parseUpload(String json, String requestedBundleId) {
        JsonObject saved;
        try {
            saved = JsonParser.parseString(json).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            return UploadOutcome.SAVED;
        }
        if (boolVal(saved, "isDuplicate")) return UploadOutcome.DUPLICATE;
        return requestedBundleId == null || requestedBundleId.equals(str(saved, "bundleId"))
                ? UploadOutcome.SAVED : UploadOutcome.SAVED_WITHOUT_BUNDLE;
    }

    public static int parseAddedScreenshots(String json, int sent) {
        try {
            return JsonParser.parseString(json).getAsJsonObject().get("added").getAsInt();
        } catch (RuntimeException e) {
            return sent;
        }
    }

    private static JsonArray requiredArray(JsonObject root, String key) {
        JsonElement value = root.get(key);
        if (value == null || !value.isJsonArray()) {
            throw new JsonParseException((String) null);
        }
        return value.getAsJsonArray();
    }

    private static SchematicEntry parseSchematic(JsonObject obj, boolean ownUnlessTold) {
        return new SchematicEntry(
                str(obj, "id"), str(obj, "title"),
                str(obj, "description"), null,
                str(obj, "thumbnailUrl"),
                intVal(obj, "downloadCount"),
                boolVal(obj, "isPublished"),
                intVal(obj, "blockCount"),
                dim(obj, "width"), dim(obj, "height"), dim(obj, "length"),
                obj.has("isOwner") ? boolVal(obj, "isOwner") : ownUnlessTold);
    }

    private static int dim(JsonObject obj, String key) {
        if (obj.has("dimensions") && obj.get("dimensions").isJsonObject()) {
            return intVal(obj.getAsJsonObject("dimensions"), key);
        }
        return 0;
    }

    private static String str(JsonObject obj, String key) {
        if (obj.has(key) && !obj.get(key).isJsonNull()) return obj.get(key).getAsString();
        return null;
    }

    private static int intVal(JsonObject obj, String key) {
        if (obj.has(key) && !obj.get(key).isJsonNull()) return obj.get(key).getAsInt();
        return 0;
    }

    private static boolean boolVal(JsonObject obj, String key) {
        if (obj.has(key) && !obj.get(key).isJsonNull()) return obj.get(key).getAsBoolean();
        return false;
    }

    public record LibraryData(List<BundleEntry> bundles, List<SchematicEntry> unbundled) {}

    public static List<PaletteEntry> parsePalettes(String json) {
        List<PaletteEntry> palettes = new ArrayList<>();
        JsonElement root = JsonParser.parseString(json);

        JsonArray arr = root.isJsonArray()
                ? root.getAsJsonArray()
                : requiredArray(root.getAsJsonObject(), "palettes");

        for (JsonElement pe : arr) {
            palettes.add(parsePalette(pe.getAsJsonObject()));
        }
        return palettes;
    }

    private static PaletteEntry parsePalette(JsonObject obj) {
        List<BlockMapping> mappings = new ArrayList<>();
        JsonArray mappingsArr = obj.getAsJsonArray("mappings");
        if (mappingsArr != null) {
            for (JsonElement me : mappingsArr) {
                JsonObject m = me.getAsJsonObject();
                mappings.add(new BlockMapping(
                        str(m, "id") != null ? str(m, "id") : "m-" + mappings.size(),
                        str(m, "original"),
                        str(m, "replacement"),
                        !m.has("isValid") || boolVal(m, "isValid")
                ));
            }
        }

        return new PaletteEntry(
                str(obj, "id"),
                str(obj, "name"),
                str(obj, "createdBy"),
                str(obj, "schematicId"),
                mappings,
                str(obj, "visibility") != null ? str(obj, "visibility") : "private",
                str(obj, "scope") != null ? str(obj, "scope") : "template",
                intVal(obj, "revision")
        );
    }
}
