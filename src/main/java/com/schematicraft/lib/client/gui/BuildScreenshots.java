package com.schematicraft.lib.client.gui;

import com.mojang.logging.LogUtils;
import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.core.CameraSession;
import com.schematicraft.lib.core.ScreenshotAdder;
import com.schematicraft.lib.network.SchematiCraftAPIWrapper;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

final class BuildScreenshots implements ScreenshotAdder.Host {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final ScreenshotAdder ADDER = new ScreenshotAdder(new BuildScreenshots(),
            ClientAccount.session(), task -> Minecraft.getInstance().execute(task));

    BuildScreenshots() {}

    static CameraSession.Destination cameraFor(String schematicId, EditorJourney journey) {
        return ADDER.batchFor(schematicId,
                () -> Minecraft.getInstance().setScreen(new LibraryScreen(journey)));
    }

    @Override
    public CompletableFuture<Integer> send(String schematicId, List<Path> screenshots) {
        return SchematiCraftAPIWrapper.get().addScreenshots(schematicId, screenshots);
    }

    @Override
    public void added(int count, boolean someWereLost) {
        SchematiCraftAPIWrapper.get().refreshLibrary();
        if (someWereLost) {
            LibraryScreen.announce(Words.screenshotsAdded(count) + " " + Words.CAPTURE_FAILED,
                    GuiColors.WARNING);
        } else {
            LibraryScreen.announce(Words.screenshotsAdded(count), GuiColors.SUCCESS);
        }
    }

    @Override
    public void failed(Throwable failure, boolean canRetry) {
        LOGGER.warn("Screenshots could not be added", failure);
        if (!canRetry) LibraryScreen.announce(Words.ADD_FAILED, GuiColors.ERROR);
    }

    @Override
    public void allWereLost() {
        LibraryScreen.announce(Words.CAPTURE_FAILED, GuiColors.ERROR);
    }
}
