package com.schematicraft.lib.client.preview;

import com.schematicraft.lib.core.CellBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

public record TemplateBlocks(CellBox box, List<Block> blocks) {
    public record Block(BlockPos pos, BlockState state) {}

    public static final int MAX_BLOCKS = 32_768;

    public static TemplateBlocks of(CompoundTag template) {
        CellBox box = CellBox.between(corner(template, "startpos"), corner(template, "endpos"));
        int[] cells = template.getIntArray("statelist");
        if (!box.holds(cells.length)) {
            throw new IllegalArgumentException("Blocks do not fill the template");
        }
        List<BlockState> palette = palette(template.getList("blockstatemap", Tag.TAG_COMPOUND));
        List<Block> blocks = new ArrayList<>();
        for (int cell = 0; cell < cells.length; cell++) {
            BlockState state = palette.get(cells[cell]);
            if (state.isAir()) continue;
            if (blocks.size() == MAX_BLOCKS) {
                throw new IllegalArgumentException("Too many blocks to preview");
            }
            blocks.add(new Block(new BlockPos(box.x(cell), box.y(cell), box.z(cell)), state));
        }
        return new TemplateBlocks(box, blocks);
    }

    private static int[] corner(CompoundTag template, String name) {
        CompoundTag corner = template.getCompound(name);
        return new int[] {corner.getInt("X"), corner.getInt("Y"), corner.getInt("Z")};
    }

    private static List<BlockState> palette(ListTag entries) {
        List<BlockState> palette = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            palette.add(NbtUtils.readBlockState(
                    BuiltInRegistries.BLOCK.asLookup(), entries.getCompound(i)));
        }
        return palette;
    }
}
