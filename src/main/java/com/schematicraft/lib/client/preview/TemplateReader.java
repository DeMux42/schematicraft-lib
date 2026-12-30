package com.schematicraft.lib.client.preview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;

public final class TemplateReader {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TEMPLATE_FORMAT = "json";
    private static final String TEMPLATE = "statePosArrayList";

    private TemplateReader() {}

    @Nullable
    public static CompoundTag read(String format, byte[] data) {
        if (!TEMPLATE_FORMAT.equals(format)) return null;
        try {
            JsonObject root = JsonParser.parseString(new String(data, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            if (!root.has(TEMPLATE)) {
                LOGGER.warn("Unsupported template format");
                return null;
            }
            CompoundTag template = TagParser.parseTag(root.get(TEMPLATE).getAsString());
            if (!template.contains("blockstatemap") || !template.contains("statelist")) {
                LOGGER.warn("Template is missing its blocks");
                return null;
            }
            return template;
        } catch (CommandSyntaxException | RuntimeException e) {
            LOGGER.error("Template could not be read: {}", e.getMessage());
            return null;
        }
    }
}
