package com.schematicraft.lib.client.preview;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public record PreviewBlockData(
        List<BlockEntry> blocks,
        float midX, float midY, float midZ,
        float maxExtent
) {
    public record BlockEntry(BlockPos pos, BlockState state) {}

    public boolean isEmpty() { return blocks == null || blocks.isEmpty(); }
    public int blockCount() { return blocks != null ? blocks.size() : 0; }
}
