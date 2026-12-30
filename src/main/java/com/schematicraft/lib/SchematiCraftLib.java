package com.schematicraft.lib;

import com.schematicraft.lib.config.ModConfig;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

public class SchematiCraftLib {
    public static final Logger LOGGER = LogUtils.getLogger();

    private static boolean initialized = false;

    public static void init() {
        if (initialized) return;
        initialized = true;
        LOGGER.info("Schematicraft Lib initializing");
        ModConfig.init();
        if (FMLEnvironment.dist.isClient()) {
            com.schematicraft.lib.client.CameraMode.registerEvents();
        }
    }
}
