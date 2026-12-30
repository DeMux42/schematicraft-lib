package com.schematicraft.lib.client.gui;

import com.mojang.logging.LogUtils;
import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.core.ApiFailure;
import com.schematicraft.lib.core.IngameDownload;
import com.schematicraft.lib.core.SchematicDataCache;
import com.schematicraft.lib.core.SchematicEntry;
import com.schematicraft.lib.network.SchematiCraftAPIWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;

final class SchematicLoader implements GuardedLoad.Host {
    interface Display {
        void loadStarted();
        void loadStopped();
        void loadRefused(String reason);
        void loadFailed(String reason);
    }

    private static final Logger LOGGER = LogUtils.getLogger();

    private final Screen screen;
    private final EditorJourney journey;
    private final Display display;
    private final GuardedLoad load =
            new GuardedLoad(this, ClientAccount.session(), Minecraft.getInstance());

    SchematicLoader(Screen screen, EditorJourney journey, Display display) {
        this.screen = screen;
        this.journey = journey;
        this.display = display;
    }

    boolean isRunning() {
        return load.isRunning();
    }

    void detach() {
        load.detach();
    }

    void start(SchematicEntry schematic, @Nullable String paletteId) {
        load.start(request(schematic, paletteId));
    }

    @Nullable
    String refusal(SchematicEntry schematic) {
        return load.refusal(request(schematic, null));
    }

    private static GuardedLoad.Request request(SchematicEntry schematic,
                                               @Nullable String paletteId) {
        return new GuardedLoad.Request(schematic.id(),
                schematic.title() != null ? schematic.title() : "schematic",
                schematic.blockCount(), paletteId);
    }

    @Nullable
    @Override
    public String blocker() {
        return journey.loadBlocker();
    }

    @Override
    public LoadLimits limits() {
        return LibraryScreen.getLoadLimits(journey.target());
    }

    @Override
    public String targetName() {
        return journey.target().getDisplayName();
    }

    @Override
    public CompletableFuture<IngameDownload.Payload> download(GuardedLoad.Request request,
                                                              boolean confirm) {
        TargetDevice target = journey.target();
        return SchematiCraftAPIWrapper.get().download(request.schematicId(), request.paletteId(),
                target.getDownloadFormat(), target.getDownloadEditor(), confirm,
                limits().maxBytes());
    }

    @Override
    public void started() {
        display.loadStarted();
    }

    @Override
    public void stopped() {
        display.loadStopped();
    }

    @Override
    public void refused(String reason) {
        display.loadRefused(reason);
    }

    @Override
    public void failed(Throwable failure) {
        String refusal = IngameDownload.refusalOf(failure);
        display.loadFailed(refusal != null ? refusal : Words.DOWNLOAD_FAILED);

        IngameDownload.TooLarge tooLarge =
                IngameDownload.causeOf(failure, IngameDownload.TooLarge.class);
        if (tooLarge != null) {
            SchematiCraftAPIWrapper.get().submitFailureFeedback(tooLarge.downloadId, "other",
                    "Refused before parsing: " + tooLarge.bytes
                            + " bytes exceeds client limit " + tooLarge.limit
                            + " for target " + journey.target().getType());
        }
        SchematiCraftAPIWrapper.get().rejectInvalidKey(
                ClientAccount.session().generation(), ApiFailure.of(failure));
    }

    @Override
    public void losesContent(IngameDownload.Loss loss, Runnable loadAnyway) {
        display.loadStopped();
        Minecraft.getInstance().setScreen(new ConfirmLossScreen(screen, loss, loadAnyway));
    }

    @Override
    public void ready(GuardedLoad.Request request, IngameDownload.Payload payload) {
        if (request.paletteId() == null) {
            SchematicDataCache.get().put(request.schematicId(), payload.data());
        }
        LibraryScreen.LoadResult result = dispatch(payload.data(), request.title());
        if (result.success()) {
            if (result.confirmed()) {
                SchematiCraftAPIWrapper.get().submitSuccessFeedback(payload.downloadId());
            }
            warnAfterClosing(request, result);
            journey.returnToOrigin();
            return;
        }
        String reason = result.reason() != null
                ? result.reason() : "Could not load into " + targetName();
        LOGGER.warn("Load failed for {}: {}", request.schematicId(), reason);
        display.loadFailed(reason);
        SchematiCraftAPIWrapper.get().submitFailureFeedback(payload.downloadId(),
                "import_error_or_crash",
                "Load failed. Target: " + journey.target().getType() + ". Reason: " + reason);
    }

    private LibraryScreen.LoadResult dispatch(byte[] data, String title) {
        LibraryScreen.LoadHandler handler = LibraryScreen.getLoadHandler(journey.target());
        if (handler == null) {
            return LibraryScreen.LoadResult.failure(
                    "Loading is not available for " + targetName());
        }
        try {
            return handler.load(journey.target(), data, title);
        } catch (RuntimeException e) {
            LOGGER.error("Load failed", e);
            return LibraryScreen.LoadResult.failure();
        }
    }

    private void warnAfterClosing(GuardedLoad.Request request, LibraryScreen.LoadResult result) {
        String warning;
        if (result.hasDroppedBlocks()) {
            LOGGER.warn("Dropped block types: {}", result.droppedBlockTypes());
            warning = result.droppedBlockTypes().size() + " unknown block types dropped";
        } else if (limits().exceedsSoft(request.blockCount())) {
            warning = String.format("%,d blocks, may be slow to paste", request.blockCount());
        } else {
            return;
        }
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        player.displayClientMessage(Component.literal(
                (result.confirmed() ? "Loaded into " : "Sent to ")
                        + journey.target().getLoadedLabel() + ": " + request.title()
                        + " (" + warning + ")"), false);
    }
}
