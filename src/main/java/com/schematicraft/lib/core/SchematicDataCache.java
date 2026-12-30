package com.schematicraft.lib.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SchematicDataCache {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final long MAX_CACHE_BYTES = 96L * 1024 * 1024;

    private static final long MAX_ENTRY_BYTES = 48L * 1024 * 1024;

    private static final SchematicDataCache INSTANCE = new SchematicDataCache();

    public static SchematicDataCache get() { return INSTANCE; }

    private final Object lock = new Object();

    private final LinkedHashMap<String, byte[]> cache = new LinkedHashMap<>(16, 0.75f, true);

    private long cachedBytes = 0L;

    private SchematicDataCache() {}

    public void put(String schematicId, byte[] data) {
        if (schematicId == null || data == null) {
            return;
        }

        if (data.length > MAX_ENTRY_BYTES) {
            LOGGER.debug("Not caching schematic {}: {} bytes exceeds the per-entry limit",
                    schematicId, data.length);
            return;
        }

        synchronized (lock) {
            byte[] previous = cache.put(schematicId, data);
            if (previous != null) {
                cachedBytes -= previous.length;
            }
            cachedBytes += data.length;

            Iterator<Map.Entry<String, byte[]>> it = cache.entrySet().iterator();
            while (cachedBytes > MAX_CACHE_BYTES && it.hasNext()) {
                Map.Entry<String, byte[]> oldest = it.next();
                if (oldest.getKey().equals(schematicId)) {
                    continue;
                }
                cachedBytes -= oldest.getValue().length;
                it.remove();
            }
        }

        LOGGER.debug("Cached schematic {}: {} bytes", schematicId, data.length);
    }

    @Nullable
    public byte[] get(String schematicId) {
        synchronized (lock) {
            return cache.get(schematicId);
        }
    }

    public boolean has(String schematicId) {
        synchronized (lock) {
            return cache.containsKey(schematicId);
        }
    }

    public void invalidate(String schematicId) {
        synchronized (lock) {
            byte[] removed = cache.remove(schematicId);
            if (removed != null) {
                cachedBytes -= removed.length;
            }
        }
    }

    public void clear() {
        synchronized (lock) {
            cache.clear();
            cachedBytes = 0L;
        }
    }

    public List<String> extractBlockList(String schematicId) {
        byte[] data = get(schematicId);
        if (data == null) return List.of();
        return extractBlockListFromData(data);
    }

    public static List<String> extractBlockListFromData(byte[] data) {
        List<String> blocks = new ArrayList<>();
        try {
            String json = new String(data);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();

            if (!root.has("statePosArrayList")) {
                LOGGER.debug("No statePosArrayList in cached data");
                return blocks;
            }

            String snbt = root.get("statePosArrayList").getAsString();

            int searchFrom = 0;
            while (true) {
                int nameIdx = snbt.indexOf("Name:\"", searchFrom);
                if (nameIdx == -1) break;
                int start = nameIdx + 6;
                int end = snbt.indexOf("\"", start);
                if (end == -1) break;
                String blockName = snbt.substring(start, end);
                if (!blockName.equals("minecraft:air") && !blocks.contains(blockName)) {
                    blocks.add(blockName);
                }
                searchFrom = end + 1;
            }

            LOGGER.debug("Extracted {} unique blocks from schematic", blocks.size());
        } catch (Exception e) {
            LOGGER.warn("Failed to extract block list: {}", e.getMessage());
        }
        return blocks;
    }
}
