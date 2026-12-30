package com.schematicraft.lib.client.screen;

import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.client.gui.EditorJourney;
import com.schematicraft.lib.client.gui.LibraryScreen;
import com.schematicraft.lib.client.gui.SchematicraftScreen;
import com.schematicraft.lib.config.ModConfig;
import com.schematicraft.lib.network.SchematiCraftAPIWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;

public class ApiKeyScreen extends Screen implements SchematicraftScreen {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    @Nullable
    private final Screen parent;
    private final boolean opensLibraryWhenConnected;
    private EditBox apiKeyField;
    private Button validateButton;
    private String typedKey = "";
    private String statusMessage = "";
    private boolean validating = false;

    public ApiKeyScreen(@Nullable Screen parent) {
        super(Component.literal("Schematicraft API Key"));
        this.parent = parent;
        this.opensLibraryWhenConnected = parent == null && !ModConfig.hasApiKey();
    }

    private static final class UnspokenKeyField extends EditBox {
        UnspokenKeyField(Font font, int x, int y, int width, int height, Component label) {
            super(font, x, y, width, height, label);
        }

        @Override
        protected MutableComponent createNarrationMessage() {
            return Component.translatable("gui.narrate.editBox", getMessage(), "");
        }
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int centerY = this.height / 2;

        apiKeyField = new UnspokenKeyField(this.font, centerX - 120, centerY - 20, 240, 20,
                Component.literal("API Key"));
        apiKeyField.setMaxLength(128);
        apiKeyField.setValue(typedKey);
        apiKeyField.setResponder(text -> typedKey = text);
        apiKeyField.setFormatter((text, offset) ->
                FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY));
        apiKeyField.setHint(Component.literal(
                ModConfig.hasApiKey() ? "Key saved. Enter a new key to replace it." : "sk_live_..."));
        this.addRenderableWidget(apiKeyField);
        this.setInitialFocus(apiKeyField);

        validateButton = Button.builder(
                Component.literal("Validate"),
                btn -> validateAndSave()
        ).bounds(centerX - 120, centerY + 10, 115, 20).build();
        validateButton.active = !validating;
        this.addRenderableWidget(validateButton);

        this.addRenderableWidget(Button.builder(
                Component.literal("Cancel"),
                btn -> onClose()
        ).bounds(centerX + 5, centerY + 10, 115, 20).build());
    }

    private void validateAndSave() {
        String key = typedKey.trim();
        if (key.isEmpty()) {
            statusMessage = "\u00a7cPlease enter an API key";
            return;
        }
        if (!key.startsWith("sk_")) {
            statusMessage = "\u00a7cAPI key must start with sk_";
            return;
        }

        validating = true;
        statusMessage = "\u00a7eValidating...";
        validateButton.active = false;

        long attempt = ClientAccount.session().beginAttempt();
        SchematiCraftAPIWrapper.get().checkKey(key).whenCompleteAsync((tier, ex) -> {
            if (ex != null) {
                LOGGER.warn("API key validation failed: {}", ex.getClass().getSimpleName());
                if (!ClientAccount.session().isActiveAttempt(attempt)) return;
                validating = false;
                validateButton.active = true;
                statusMessage = "\u00a7cValidation failed. Check the key and try again.";
                return;
            }
            if (!ClientAccount.session().commit(attempt, key)) return;
            validating = false;
            typedKey = "";
            statusMessage = "\u00a7aConnected as " + tier + " user";
            LOGGER.info("API key validated for user tier: {}", tier);
            continueLaunch();
        }, Minecraft.getInstance());
    }

    private void continueLaunch() {
        Minecraft.getInstance().setScreen(opensLibraryWhenConnected
                ? new LibraryScreen(EditorJourney.resolveHeld())
                : parent);
    }

    @Override
    public void removed() {
        ClientAccount.session().cancelAttempt();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        graphics.drawCenteredString(this.font, this.title, centerX, centerY - 50, 0xFFFFFF);

        graphics.drawCenteredString(this.font,
                Component.literal("Enter your API key from schematicraft.com"),
                centerX, centerY - 38, 0xAAAAAA);

        graphics.drawCenteredString(this.font,
                Component.literal("Sends to " + ModConfig.getServerHost()),
                centerX, centerY - 28, 0x888888);

        if (!statusMessage.isEmpty()) {
            graphics.drawCenteredString(this.font, statusMessage, centerX, centerY + 36, 0xFFFFFF);
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
