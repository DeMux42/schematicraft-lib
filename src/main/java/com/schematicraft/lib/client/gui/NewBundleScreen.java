package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.core.BundleCreation;
import com.schematicraft.lib.network.SchematiCraftAPIWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public class NewBundleScreen extends DialogScreen implements BundleCreation.Host {
    private static final int FIELD_W = 220;

    @Nullable private final Screen parent;
    @Nullable private final Consumer<String> onCreated;
    private final BundleCreation creation = new BundleCreation(
            this, ClientAccount.session(), Minecraft.getInstance());

    private EditBox nameField;
    private String typedName = "";
    private Button createButton;
    private String statusText = "";
    private int statusColor = GuiColors.TEXT_DIM;

    public NewBundleScreen(@Nullable Screen parent, @Nullable Consumer<String> onCreated) {
        super(Component.literal("New Bundle"));
        this.parent = parent;
        this.onCreated = onCreated;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int y = this.height / 2 - 20;

        nameField = new EditBox(this.font, centerX - FIELD_W / 2, y, FIELD_W, 18,
                Component.literal(""));
        nameField.setMaxLength(100);
        nameField.setHint(Component.literal("Bundle name"));
        nameField.setValue(typedName);
        nameField.setResponder(text -> typedName = text);
        this.addRenderableWidget(nameField);

        createButton = Button.builder(Component.empty(), b -> submit())
                .bounds(centerX - FIELD_W / 2, y + 26, FIELD_W / 2 - 2, 20).build();
        this.addRenderableWidget(createButton);

        this.addRenderableWidget(Button.builder(Component.literal("Cancel"),
                b -> close())
                .bounds(centerX + 2, y + 26, FIELD_W / 2 - 2, 20).build());
        updateControls();
    }

    @Override
    protected void setInitialFocus() {
        this.setInitialFocus(creation.isCreated() ? createButton : nameField);
    }

    private void updateControls() {
        nameField.setEditable(!creation.isWorking() && !creation.isCreated());
        createButton.active = !creation.isWorking();
        createButton.setMessage(Component.literal(
                creation.isCreated() ? Words.RETRY : "Create"));
    }

    private void submit() {
        if (creation.isWorking()) return;
        String name = typedName.trim();
        if (name.isEmpty()) {
            showStatus("Name required", GuiColors.ERROR);
            return;
        }
        showStatus("Creating...", GuiColors.INFO);
        creation.submit(name);
        updateControls();
    }

    private void showStatus(String text, int color) {
        statusText = text;
        statusColor = color;
    }

    @Override
    public CompletableFuture<String> create(String name) {
        return SchematiCraftAPIWrapper.get().createBundle(name, null);
    }

    @Override
    public CompletableFuture<Void> refresh() {
        return SchematiCraftAPIWrapper.get().refreshLibrary();
    }

    @Override
    public void createFailed(Throwable failure) {
        showStatus("Failed: " + SchematiCraftAPIWrapper.rootMessage(failure), GuiColors.ERROR);
        updateControls();
    }

    @Override
    public void refreshFailed() {
        showStatus(Words.BUNDLE_REFRESH_FAILED, GuiColors.ERROR);
        updateControls();
    }

    @Override
    public void finished(@Nullable String bundleId) {
        if (Minecraft.getInstance().screen != this) return;
        if (onCreated != null && bundleId != null) onCreated.accept(bundleId);
        close();
    }

    private void close() {
        Minecraft.getInstance().setScreen(parent != null ? parent : new LibraryScreen());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, GuiColors.SCREEN_BG);

        graphics.drawCenteredString(this.font, "New bundle",
                this.width / 2, this.height / 2 - 44, GuiColors.SELECTED);

        super.render(graphics, mouseX, mouseY, partialTick);

        if (!statusText.isEmpty()) {
            graphics.drawCenteredString(this.font, statusText,
                    this.width / 2, this.height / 2 + 54, statusColor);
        }
    }

    @Override
    boolean handleKey(int keyCode) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        if (isEnter(keyCode) && nameField.isFocused()) {
            submit();
            return true;
        }
        return false;
    }
}
