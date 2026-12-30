package com.schematicraft.lib.client.preview;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import com.schematicraft.lib.core.CellBox;
import com.schematicraft.lib.core.PreviewShelf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;

import javax.annotation.Nullable;

public final class SchematicPreviewRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long MAX_TEMPLATE_BYTES = 96L * 1024 * 1024;
    private static final SchematicPreviewRenderer INSTANCE = new SchematicPreviewRenderer();

    public static SchematicPreviewRenderer get() { return INSTANCE; }

    private final PreviewShelf<CompoundTag, PreviewMesh> shelf = new PreviewShelf<>(
            MAX_TEMPLATE_BYTES, PreviewMesh::of,
            failure -> LOGGER.debug("No 3D preview: {}", failure.getMessage()));

    private float autoRotationAngle = 0f;
    private float interactiveRotX = 20f;
    private float interactiveRotY = 0f;
    private float interactiveZoom = 1f;

    private SchematicPreviewRenderer() {}

    public void remember(String schematicId, @Nullable CompoundTag template) {
        shelf.remember(schematicId, template, template == null ? 0 : template.sizeInBytes());
    }

    public boolean isReady(String schematicId) {
        return shelf.meshFor(schematicId) != null;
    }

    public void renderAutoRotate(GuiGraphics graphics, String schematicId,
                                 int x, int y, int w, int h) {
        autoRotationAngle = (autoRotationAngle + 0.4f) % 360f;
        render(graphics, schematicId, x, y, w, h, 20f, autoRotationAngle, 1f);
    }

    public void renderInteractive(GuiGraphics graphics, String schematicId,
                                  int x, int y, int w, int h) {
        render(graphics, schematicId, x, y, w, h,
                interactiveRotX, interactiveRotY, interactiveZoom);
    }

    public void drag(float dx, float dy) {
        interactiveRotY += dx * 0.5f;
        interactiveRotX += dy * 0.5f;
        interactiveRotX = Math.max(-90f, Math.min(90f, interactiveRotX));
    }

    public void zoom(float delta) {
        interactiveZoom *= (1f + delta * 0.1f);
        interactiveZoom = Math.max(0.2f, Math.min(5f, interactiveZoom));
    }

    public void resetView() {
        interactiveRotX = 20f;
        interactiveRotY = 0f;
        interactiveZoom = 1f;
    }

    public void releaseMesh() {
        shelf.releaseMesh();
    }

    public void clear() {
        shelf.clear();
    }

    private void render(GuiGraphics graphics, String schematicId, int x, int y, int w, int h,
                        float rotX, float rotY, float zoom) {
        PreviewMesh mesh = shelf.meshFor(schematicId);
        if (mesh == null) return;
        var window = Minecraft.getInstance().getWindow();
        double scale = window.getGuiScale();
        PoseStack pose = graphics.pose();

        RenderSystem.backupProjectionMatrix();
        pose.pushPose();
        try {
            RenderSystem.viewport((int) Math.round(x * scale),
                    (int) Math.round(window.getHeight() - (y + h) * scale),
                    (int) Math.round(w * scale), (int) Math.round(h * scale));
            RenderSystem.setProjectionMatrix(new Matrix4f().setPerspective(
                            (float) Math.toRadians(60), (float) w / h, 0.1f, 1000f),
                    VertexSorting.ORTHOGRAPHIC_Z);
            aim(pose, mesh.box(), rotX, rotY, zoom);
            RenderSystem.applyModelViewMatrix();
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            mesh.draw(pose.last().pose());
        } catch (RuntimeException e) {
            LOGGER.warn("3D preview could not be drawn", e);
            shelf.giveUpOnMesh();
        } finally {
            pose.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.viewport(0, 0, window.getWidth(), window.getHeight());
            RenderSystem.restoreProjectionMatrix();
        }
    }

    private static void aim(PoseStack pose, CellBox box, float rotX, float rotY, float zoom) {
        pose.setIdentity();
        pose.translate(0, 0, -box.longestSide() * 2.0f / zoom);
        pose.mulPose(new Quaternionf()
                .rotateX((float) Math.toRadians(rotX))
                .rotateY((float) Math.toRadians(rotY)));
        pose.translate(-box.width() / 2f, -box.height() / 2f, -box.length() / 2f);
    }
}
