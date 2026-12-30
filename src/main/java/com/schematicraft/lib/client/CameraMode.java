package com.schematicraft.lib.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.schematicraft.lib.client.gui.Words;
import com.schematicraft.lib.core.BackgroundWork;
import com.schematicraft.lib.core.CameraSession;
import com.schematicraft.lib.core.ScreenshotSaver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;

public class CameraMode {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int ESC_KEY = 256;
    private static final int FLASH_DURATION_TICKS = 15;
    private static final Path FOLDER = Path.of("schematicraft_screenshots");
    private static final ScreenshotSaver SAVER = new ScreenshotSaver(BackgroundWork.FILES,
            task -> Minecraft.getInstance().execute(task), System::currentTimeMillis,
            failure -> LOGGER.warn("Screenshot could not be saved", failure));

    private record Frame(NativeImage pixels) implements ScreenshotSaver.Image {
        private static Frame read(RenderTarget screen) {
            NativeImage pixels = new NativeImage(screen.width, screen.height, false);
            try {
                screen.bindRead();
                pixels.downloadTexture(0, false);
                screen.unbindRead();
                return new Frame(pixels);
            } catch (RuntimeException e) {
                pixels.close();
                throw e;
            }
        }

        @Override
        public void writeTo(Path file) throws IOException {
            pixels.flipY();
            pixels.writeToFile(file);
        }

        @Override
        public void close() {
            pixels.close();
        }
    }

    private static boolean eventsRegistered = false;
    @Nullable private static CameraSession session;
    private static boolean wasHudHidden;
    private static int flashTimer = 0;

    public static void registerEvents() {
        if (eventsRegistered) return;
        eventsRegistered = true;
        NeoForge.EVENT_BUS.addListener(CameraMode::onRenderGuiLayer);
        NeoForge.EVENT_BUS.addListener(CameraMode::onMouseClick);
        NeoForge.EVENT_BUS.addListener(CameraMode::onKeyInput);
        NeoForge.EVENT_BUS.addListener(CameraMode::onScreenOpening);
        LOGGER.info("CameraMode events registered");
    }

    public static boolean isActive() {
        return session != null;
    }

    public static void start(CameraSession.Destination destination) {
        if (session != null) return;
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(null);
        session = new CameraSession(destination, Words.CAPTURE_FAILED);
        flashTimer = 0;
        wasHudHidden = mc.options.hideGui;
        mc.options.hideGui = true;
    }

    public static void cancel() {
        end(ended -> { });
    }

    private static void end(Consumer<CameraSession> outcome) {
        CameraSession ended = session;
        if (ended == null) return;
        session = null;
        Minecraft.getInstance().options.hideGui = wasHudHidden;
        outcome.accept(ended);
    }

    private static void onScreenOpening(ScreenEvent.Opening event) {
        if (session == null || event.getNewScreen() == null) return;
        boolean pausedByEsc = event.getNewScreen() instanceof PauseScreen
                && InputConstants.isKeyDown(
                        Minecraft.getInstance().getWindow().getWindow(), ESC_KEY);
        if (pausedByEsc) {
            event.setCanceled(true);
        } else {
            end(CameraSession::interrupt);
        }
    }

    public static void onRenderGuiLayer(RenderGuiLayerEvent.Post event) {
        if (session == null) return;
        if (session.takeArmed()) {
            captureScreenshot(session);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        GuiGraphics g = event.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();

        int bc = 0x40FFFFFF;
        g.fill(0, 0, w, 2, bc);
        g.fill(0, h - 2, w, h, bc);
        g.fill(0, 0, 2, h, bc);
        g.fill(w - 2, 0, w, h, bc);

        int gc = 0x15FFFFFF;
        g.fill(w / 3, 0, w / 3 + 1, h, gc);
        g.fill(2 * w / 3, 0, 2 * w / 3 + 1, h, gc);
        g.fill(0, h / 3, w, h / 3 + 1, gc);
        g.fill(0, 2 * h / 3, w, 2 * h / 3 + 1, gc);

        int cx = w / 2, cy = h / 2;
        g.fill(cx - 8, cy, cx + 8, cy + 1, 0x40FFFFFF);
        g.fill(cx, cy - 8, cx + 1, cy + 8, 0x40FFFFFF);

        if (flashTimer > 0) {
            int alpha = Math.min(255, flashTimer * (200 / FLASH_DURATION_TICKS));
            g.fill(0, 0, w, h, (alpha << 24) | 0xFFFFFF);
            flashTimer--;
        }

        g.fill(0, h - 22, w, h - 2, 0x80000000);
        g.drawCenteredString(mc.font, session.caption(System.currentTimeMillis()),
                w / 2, h - 18, 0xFFFFFF);
    }

    public static void onMouseClick(InputEvent.MouseButton.Pre event) {
        if (session == null) return;
        if (event.getButton() != 0 || event.getAction() != 1) return;
        event.setCanceled(true);
        session.arm(System.currentTimeMillis());
    }

    public static void onKeyInput(InputEvent.Key event) {
        if (event.getKey() == ESC_KEY && event.getAction() == 1) {
            end(CameraSession::finish);
        }
    }

    private static void captureScreenshot(CameraSession target) {
        long now = System.currentTimeMillis();
        target.captured(now);
        Frame frame;
        try {
            frame = Frame.read(Minecraft.getInstance().getMainRenderTarget());
        } catch (RuntimeException e) {
            LOGGER.warn("Screenshot could not be read", e);
            target.failed(now);
            return;
        }
        SAVER.save(frame, FOLDER.resolve("sc_" + now + ".png"), target);
        flashTimer = FLASH_DURATION_TICKS;
    }
}
