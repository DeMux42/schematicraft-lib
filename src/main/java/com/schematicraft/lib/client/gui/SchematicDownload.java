package com.schematicraft.lib.client.gui;

import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;

public record SchematicDownload(@Nullable String downloadId, byte[] data,
                                @Nullable CompoundTag template) {}
