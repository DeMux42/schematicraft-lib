package com.schematicraft.lib.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class EditorJourney {
    @FunctionalInterface
    public interface HeldResolver {
        @Nullable EditorJourney resolve(Player player);
    }

    private static final List<HeldResolver> HELD_RESOLVERS =
            new CopyOnWriteArrayList<>();

    private final TargetDevice target;
    @Nullable private final UploadSource uploadSource;
    @Nullable private final Screen returnScreen;
    @Nullable private String openingNotice;

    public EditorJourney(TargetDevice target, @Nullable UploadSource uploadSource,
                         @Nullable Screen returnScreen,
                         @Nullable String openingNotice) {
        this.target = target;
        this.uploadSource = uploadSource;
        this.returnScreen = returnScreen;
        this.openingNotice = openingNotice;
    }

    public static EditorJourney browse() {
        return new EditorJourney(TargetDevice.none(), null, null, null);
    }
    public TargetDevice target() { return target; }
    @Nullable public UploadSource uploadSource() { return uploadSource; }

    @Nullable
    public String takeOpeningNotice() {
        String notice = openingNotice;
        openingNotice = null;
        return notice;
    }

    @Nullable
    public String loadBlocker() {
        if (!target.isAvailable() && !target.isBlocked()) return noTargetMessage();
        if (isTargetGone()) return Words.TARGET_CHANGED;
        return target.loadBlocker();
    }

    private static String noTargetMessage() {
        List<TargetCatalog.Entry> entries = TargetCatalog.all();
        if (entries.isEmpty()) {
            return "No editor integrations are active";
        }
        if (entries.size() == 1) {
            return "No target here. " + entries.get(0).howToUse();
        }
        return "No target here. Open a supported editor screen or hold a supported item.";
    }

    private boolean isTargetGone() {
        TargetCatalog.Entry entry = TargetCatalog.get(target.getType());
        return entry != null && entry.hasReceiver() && isOriginClosed();
    }

    private boolean isOriginClosed() {
        Player player = Minecraft.getInstance().player;
        return returnScreen instanceof AbstractContainerScreen<?> container
                && (player == null || player.containerMenu != container.getMenu());
    }

    public EditorJourney resolveLive() {
        if (!isTargetGone()) return this;
        EditorJourney held = resolveHeld();
        return new EditorJourney(held.target, held.uploadSource, held.returnScreen,
                target.getDisplayName() + " closed. Reopen it to load or upload.");
    }

    public void returnToOrigin() {
        Minecraft.getInstance().setScreen(isOriginClosed() ? null : returnScreen);
    }

    public static void registerHeldResolver(HeldResolver resolver) {
        HELD_RESOLVERS.add(resolver);
    }

    public static EditorJourney resolveHeld() {
        Player player = Minecraft.getInstance().player;
        if (player == null) return browse();

        for (HeldResolver resolver : HELD_RESOLVERS) {
            try {
                EditorJourney journey = resolver.resolve(player);
                if (journey != null) return journey;
            } catch (RuntimeException ignored) {
            }
        }
        return browse();
    }
}
