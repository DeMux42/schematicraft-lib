package com.schematicraft.lib.client.preview;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.schematicraft.lib.core.CellBox;
import com.schematicraft.lib.core.OwnedParts;
import com.schematicraft.lib.core.PreviewShelf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

final class PreviewMesh implements PreviewShelf.Mesh {
    private final CellBox box;
    private final Map<RenderType, VertexBuffer> buffers = new HashMap<>();
    private final OwnedParts parts;

    private PreviewMesh(CellBox box, OwnedParts parts) {
        this.box = box;
        this.parts = parts;
    }

    @Nullable
    static PreviewMesh of(CompoundTag template) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return null;
        TemplateBlocks blocks = TemplateBlocks.of(template);
        return OwnedParts.build(gpu -> {
            PreviewMesh mesh = new PreviewMesh(blocks.box(), gpu);
            OwnedParts memory = new OwnedParts();
            try {
                bake(blocks, level, memory).forEach((type, builder) ->
                        mesh.upload(type, builder.build()));
            } finally {
                memory.release();
            }
            return mesh.buffers.isEmpty() ? null : mesh;
        });
    }

    private static Map<RenderType, BufferBuilder> bake(TemplateBlocks blocks, Level level,
                                                       OwnedParts memory) {
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        RandomSource random = RandomSource.create();
        Map<RenderType, BufferBuilder> builders = new HashMap<>();
        for (TemplateBlocks.Block block : blocks.blocks()) {
            RenderType type = ItemBlockRenderTypes.getChunkRenderType(block.state());
            BufferBuilder builder = builders.computeIfAbsent(type, added -> {
                ByteBufferBuilder bytes = new ByteBufferBuilder(added.bufferSize());
                memory.own(bytes::close);
                return new BufferBuilder(bytes, added.mode(), added.format());
            });
            BakedModel model = dispatcher.getBlockModel(block.state());
            PoseStack pose = new PoseStack();
            pose.translate(block.pos().getX(), block.pos().getY(), block.pos().getZ());
            try {
                dispatcher.getModelRenderer().tesselateBlock(level, model, block.state(),
                        block.pos(), pose, builder, false, random,
                        block.state().getSeed(block.pos()), OverlayTexture.NO_OVERLAY,
                        model.getModelData(level, block.pos(), block.state(), ModelData.EMPTY),
                        type);
            } catch (RuntimeException ignored) {
            }
        }
        return builders;
    }

    private void upload(RenderType type, @Nullable MeshData vertices) {
        if (vertices == null) return;
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        parts.own(buffer::close);
        buffer.bind();
        try {
            buffer.upload(vertices);
        } finally {
            VertexBuffer.unbind();
        }
        buffers.put(type, buffer);
    }

    CellBox box() {
        return box;
    }

    void draw(Matrix4f pose) {
        for (RenderType type : RenderType.chunkBufferLayers()) {
            VertexBuffer buffer = buffers.get(type);
            if (buffer == null) continue;
            type.setupRenderState();
            try {
                buffer.bind();
                buffer.drawWithShader(pose, RenderSystem.getProjectionMatrix(),
                        RenderSystem.getShader());
            } finally {
                VertexBuffer.unbind();
                type.clearRenderState();
            }
        }
    }

    @Override
    public void release() {
        parts.release();
        buffers.clear();
    }
}
