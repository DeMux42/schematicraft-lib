package com.schematicraft.lib.client.gui;

import com.mojang.logging.LogUtils;
import com.schematicraft.lib.client.CameraMode;
import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.core.ApiFailure;
import com.schematicraft.lib.core.BackgroundWork;
import com.schematicraft.lib.core.CameraSession;
import com.schematicraft.lib.core.LibraryState;
import com.schematicraft.lib.core.PngFile;
import com.schematicraft.lib.core.UploadDesk;
import com.schematicraft.lib.core.UploadDraft;
import com.schematicraft.lib.core.UploadOutcome;
import com.schematicraft.lib.core.UploadRequest;
import com.schematicraft.lib.core.UploadSender;
import com.schematicraft.lib.network.SchematiCraftAPIWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

public class UploadScreen extends DialogScreen {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final UploadDesk<UploadSource> DESK = new UploadDesk<>();
    private static final UploadSender<UploadSource> SENDER = new UploadSender<>(
            DESK, ClientAccount.session(),
            task -> Minecraft.getInstance().execute(task), new Outcomes());

    private static final int FIELD_W = 240;
    private static final int ROW_H = 22;
    private static final int SHOT_BTN_W = 22;
    private static final int SHOT_GAP = 2;
    private static final int LINE_H = 11;
    private static final int SOURCE_REFRESH_TICKS = 10;

    private final EditorJourney journey;
    private final UploadDraft<UploadSource> draft = DESK.draft();

    private List<UploadSource.Candidate> candidates = List.of();
    private boolean buildAvailable;
    private int sourceRefreshIn;
    private Set<Path> unreadable = Set.of();
    private boolean imagesChecked;
    private boolean titleMissing;
    @Nullable private PopupMenu popup;

    private EditBox titleField;
    private EditBox descField;
    private Button buildButton;
    private Button bundleButton;
    private Button cameraButton;
    private final List<Button> shotButtons = new ArrayList<>();
    private Button uploadButton;

    private record Status(String text, int color) {}

    private record DraftShots(UploadDraft<UploadSource> draft, EditorJourney journey)
            implements CameraSession.Destination {
        @Override
        public int count() {
            return draft.imageCount();
        }

        @Override
        public void saving() {
            draft.imageBeingSaved();
        }

        @Override
        public void saved(Path screenshot) {
            draft.imageSaved(screenshot);
        }

        @Override
        public void lost(boolean shown) {
            draft.imageLost(shown);
        }

        @Override
        public void finished() {
            Minecraft.getInstance().setScreen(new UploadScreen(journey));
        }

        @Override
        public void interrupted() {
            if (!draft.isChanged()) return;
            Minecraft.getInstance().gui.getChat()
                    .addMessage(Component.literal(Words.CAMERA_CLOSED));
        }
    }

    private static final class Outcomes implements UploadSender.Host<UploadSource> {
        @Override
        public void uploaded(UploadDraft<UploadSource> sent, UploadRequest request,
                             UploadOutcome outcome) {
            SchematiCraftAPIWrapper.get().refreshLibrary();
            switch (outcome) {
                case SAVED -> LibraryScreen.announce(
                        Words.UPLOADED + request.title(), GuiColors.SUCCESS);
                case DUPLICATE -> LibraryScreen.announce(
                        Words.DUPLICATE + request.title(), GuiColors.WARNING);
                case SAVED_WITHOUT_BUNDLE -> LibraryScreen.announce(
                        Words.BUNDLE_MISSED, GuiColors.WARNING);
            }
            UploadScreen form = openFormFor(sent);
            if (form != null) form.leave();
        }

        @Override
        public void failed(UploadDraft<UploadSource> kept, Throwable failure) {
            LOGGER.warn("Upload failed", failure);
            String refusal = ApiFailure.uploadRefusal(failure);
            String words = refusal != null ? refusal : Words.UPLOAD_FAILED;
            kept.sendingFailed(words);
            UploadScreen form = openFormFor(kept);
            if (form == null) {
                LibraryScreen.announce(words, GuiColors.ERROR);
            } else {
                form.checkImages();
            }
        }

        @Nullable
        private static UploadScreen openFormFor(UploadDraft<UploadSource> draft) {
            return Minecraft.getInstance().screen instanceof UploadScreen form
                    && form.draft == draft ? form : null;
        }
    }

    private UploadScreen(EditorJourney journey) {
        super(Component.literal("Upload Build"));
        this.journey = journey.resolveLive();
    }

    static void open(EditorJourney journey, @Nullable String bundleId) {
        if (!DESK.holdsWork()) {
            DESK.startOver(preferredBuild(journey.uploadSource()), bundleId);
        }
        Minecraft.getInstance().setScreen(new UploadScreen(journey));
    }

    @Nullable
    private static UploadDraft.Build<UploadSource> preferredBuild(@Nullable UploadSource source) {
        String id = source == null ? null : source.preferredCandidateId();
        if (id == null) return null;
        return source.listCandidates().stream()
                .filter(candidate -> candidate.id().equals(id))
                .findFirst().map(candidate -> buildOf(source, candidate)).orElse(null);
    }

    private static UploadDraft.Build<UploadSource> buildOf(UploadSource source,
                                                           UploadSource.Candidate candidate) {
        return new UploadDraft.Build<>(source, candidate.id(), candidate.label());
    }

    @Override
    protected void init() {
        popup = null;
        shotButtons.clear();
        int x = (this.width - FIELD_W) / 2;
        int y = 50;

        titleField = textField(x, y, 200, "Title (required)", draft.title());
        titleField.setResponder(text -> {
            draft.setTitle(text);
            titleMissing = false;
        });
        y += ROW_H;

        descField = textField(x, y, 500, "Description (optional)", draft.description());
        descField.setResponder(draft::setDescription);
        y += ROW_H + 4;

        buildButton = button(x, y, FIELD_W, 18, b -> openBuildPopup());
        y += ROW_H;
        bundleButton = button(x, y, FIELD_W, 18, b -> openBundlePopup());
        y += ROW_H;

        List<Path> images = draft.images();
        int shotsW = images.size() * (SHOT_BTN_W + SHOT_GAP);
        cameraButton = button(x, y, FIELD_W - shotsW, 18,
                b -> CameraMode.start(new DraftShots(draft, journey)));
        int shotX = x + FIELD_W - shotsW + SHOT_GAP;
        for (Path image : images) {
            Button shot = button(shotX, y, SHOT_BTN_W, 18, b -> removeImage(image));
            shot.setTooltip(Tooltip.create(Component.literal(Words.REMOVE_SCREENSHOT)));
            shotButtons.add(shot);
            shotX += SHOT_BTN_W + SHOT_GAP;
        }
        y += ROW_H + 6;

        uploadButton = button(x, y, FIELD_W / 2 - 2, 20, b -> upload());
        button(x + FIELD_W / 2 + 2, y, FIELD_W / 2 - 2, 20, b -> cancel())
                .setMessage(Component.literal("Cancel"));

        checkImages();
        refreshSource();
        updateControls();
    }

    private EditBox textField(int x, int y, int maxLength, String hint, String value) {
        EditBox field = new EditBox(this.font, x, y, FIELD_W, 18, Component.literal(hint));
        field.setMaxLength(maxLength);
        field.setHint(Component.literal(hint));
        field.setValue(value);
        return this.addRenderableWidget(field);
    }

    private Button button(int x, int y, int w, int h, Button.OnPress press) {
        return this.addRenderableWidget(
                Button.builder(Component.empty(), press).bounds(x, y, w, h).build());
    }

    @Override
    protected void setInitialFocus() {
        this.setInitialFocus(titleField);
    }

    @Override
    public void tick() {
        super.tick();
        if (draft != DESK.draft()) {
            leave();
            return;
        }
        if (shotButtons.size() < draft.images().size()) showSavedImages();
        if (--sourceRefreshIn <= 0) refreshSource();
        updateControls();
    }

    private void showSavedImages() {
        boolean writingDescription = descField.isFocused();
        this.rebuildWidgets();
        if (writingDescription) this.setFocused(descField);
    }

    private void refreshSource() {
        sourceRefreshIn = SOURCE_REFRESH_TICKS;
        UploadSource source = journey.uploadSource();
        candidates = source == null ? List.of() : source.listCandidates();
        UploadDraft.Build<UploadSource> build = draft.build();
        buildAvailable = build != null && build.source().stillUploadable(build.id());
    }

    private void checkImages() {
        List<Path> images = List.copyOf(draft.images());
        imagesChecked = images.isEmpty();
        if (imagesChecked) return;
        CompletableFuture.supplyAsync(() -> images.stream()
                        .filter(image -> !PngFile.isComplete(image))
                        .collect(Collectors.toSet()), BackgroundWork.FILES)
                .thenAcceptAsync(found -> {
                    if (!images.equals(draft.images())) return;
                    unreadable = found;
                    imagesChecked = true;
                }, Minecraft.getInstance());
    }

    private boolean isBundleKnown() {
        return LibraryState.get().findBundleOption(draft.bundleId()) != null;
    }

    private boolean canUpload() {
        return !draft.isSending() && !draft.isSavingImages() && buildAvailable
                && imagesChecked && unreadable.isEmpty() && isBundleKnown();
    }

    private void updateControls() {
        boolean editable = !draft.isSending();
        titleField.setEditable(editable);
        descField.setEditable(editable);
        buildButton.active = editable && (!candidates.isEmpty() || buildAvailable);
        buildButton.setMessage(Component.literal(buildLabel() + " \u25be"));
        bundleButton.active = editable;
        bundleButton.setMessage(Component.literal(bundleLabel() + " \u25be"));

        List<Path> images = draft.images();
        cameraButton.active = editable;
        int count = draft.imageCount();
        cameraButton.setMessage(Component.literal(count == 0 ? Words.TAKE_SCREENSHOTS
                : count + (count == 1 ? " screenshot" : " screenshots")));
        for (int i = 0; i < shotButtons.size(); i++) {
            shotButtons.get(i).active = editable;
            shotButtons.get(i).setMessage(Component.literal(
                    (unreadable.contains(images.get(i)) ? "\u00a7c" : "") + (i + 1) + " \u00d7"));
        }

        uploadButton.active = canUpload();
        uploadButton.setMessage(Component.literal(
                draft.failure() != null ? Words.RETRY : "Upload"));
    }

    private String buildLabel() {
        UploadDraft.Build<UploadSource> build = draft.build();
        if (build == null) return Words.CHOOSE_BUILD;
        return candidates.stream()
                .filter(candidate -> candidate.id().equals(build.id()))
                .findFirst().map(UploadScreen::describe).orElse(build.label());
    }

    private static String describe(UploadSource.Candidate candidate) {
        return candidate.detail() == null ? candidate.label()
                : candidate.label() + "  " + candidate.detail();
    }

    private String bundleLabel() {
        LibraryState.BundleOption option =
                LibraryState.get().findBundleOption(draft.bundleId());
        return option == null ? Words.CHOOSE_BUNDLE : "Bundle: " + option.name();
    }

    private void openBuildPopup() {
        refreshSource();
        UploadDraft.Build<UploadSource> bound = draft.build();
        List<PopupMenu.Row> rows = new ArrayList<>();
        int selected = 0;
        boolean boundIsListed = false;
        for (UploadSource.Candidate candidate : candidates) {
            boolean isBound = bound != null && bound.id().equals(candidate.id());
            if (isBound) {
                selected = rows.size();
                boundIsListed = true;
            }
            UploadDraft.Build<UploadSource> build = buildOf(journey.uploadSource(), candidate);
            rows.add(row(describe(candidate), isBound, () -> pickBuild(build)));
        }
        if (buildAvailable && !boundIsListed) {
            rows.add(0, row(bound.label(), true, () -> { }));
        }
        if (!rows.isEmpty()) popup = popupAt(buildButton, rows, selected);
    }

    private void openBundlePopup() {
        List<PopupMenu.Row> rows = new ArrayList<>();
        int selected = 0;
        for (LibraryState.BundleOption option : LibraryState.get().getBundleOptions()) {
            boolean isChosen = Objects.equals(option.id(), draft.bundleId());
            if (isChosen) selected = rows.size();
            rows.add(row(option.name(), isChosen, () -> draft.setBundleId(option.id())));
        }
        rows.add(new PopupMenu.Row("+ New bundle", GuiColors.INFO,
                () -> Minecraft.getInstance().setScreen(
                        new NewBundleScreen(this, draft::setBundleId))));
        popup = popupAt(bundleButton, rows, selected);
    }

    private PopupMenu popupAt(Button anchor, List<PopupMenu.Row> rows, int selected) {
        return new PopupMenu(anchor.getX(), anchor.getRight(), anchor.getY(), anchor.getBottom(),
                this.height, rows, selected);
    }

    private static PopupMenu.Row row(String label, boolean chosen, Runnable pick) {
        return new PopupMenu.Row(label,
                chosen ? GuiColors.SELECTED : GuiColors.TEXT_PRIMARY, pick);
    }

    private void pickBuild(UploadDraft.Build<UploadSource> picked) {
        if (DESK.pick(picked)) {
            refreshSource();
            return;
        }
        Minecraft.getInstance().setScreen(new DiscardDraftScreen(
                () -> Minecraft.getInstance().setScreen(this),
                () -> {
                    if (draft == DESK.draft()) {
                        DESK.startOver(picked, draft.startingBundleId());
                    }
                    Minecraft.getInstance().setScreen(new UploadScreen(journey));
                }));
    }

    private void removeImage(Path image) {
        draft.removeImage(image);
        this.rebuildWidgets();
    }

    private void upload() {
        titleMissing = draft.title().isBlank();
        refreshSource();
        if (!titleMissing && canUpload()) {
            SENDER.send(draft, draft.build().source()::submit);
        }
        updateControls();
    }

    private void cancel() {
        if (draft.isSending() || !draft.isChanged()) {
            leave();
            return;
        }
        Minecraft.getInstance().setScreen(new DiscardDraftScreen(this::leave, () -> {
            if (draft == DESK.draft()) DESK.clear();
            leave();
        }));
    }

    private void leave() {
        Minecraft.getInstance().setScreen(new LibraryScreen(journey));
    }

    @Nullable
    private Status status() {
        if (draft.isSending()) return new Status("Uploading...", GuiColors.INFO);
        if (draft.build() == null && candidates.isEmpty()) {
            UploadSource source = journey.uploadSource();
            return new Status(source == null ? Words.NO_UPLOAD_SOURCE : source.emptyHint(),
                    GuiColors.WARNING);
        }
        if (draft.build() != null && !buildAvailable) {
            return new Status(Words.BUILD_UNAVAILABLE, GuiColors.WARNING);
        }
        if (!unreadable.isEmpty()) {
            return new Status(Words.UNREADABLE_SCREENSHOT, GuiColors.ERROR);
        }
        if (titleMissing) return new Status("Title required", GuiColors.ERROR);
        if (draft.hasLostImage()) return new Status(Words.CAPTURE_FAILED, GuiColors.ERROR);
        return draft.failure() == null ? null : new Status(draft.failure(), GuiColors.ERROR);
    }

    private String heading() {
        UploadSource source = draft.build() != null
                ? draft.build().source() : journey.uploadSource();
        return source == null ? "Upload build" : "Upload from " + source.displayName();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, GuiColors.SCREEN_BG);

        graphics.fill(0, 0, this.width, 30, GuiColors.PANEL_BG);
        graphics.fill(0, 29, this.width, 30, GuiColors.BORDER_SEPARATOR);
        graphics.drawString(this.font, heading(), 8, 6, GuiColors.SELECTED, false);
        graphics.drawString(this.font, "Shared publicly only if you choose to on the website",
                8, 18, GuiColors.TEXT_DIM, false);

        boolean covered = popup != null;
        super.render(graphics, covered ? -1 : mouseX, covered ? -1 : mouseY, partialTick);

        Status status = status();
        if (status != null) {
            int y = uploadButton.getBottom() + 8;
            for (FormattedCharSequence line : this.font.split(
                    Component.literal(status.text()), this.width - 16)) {
                graphics.drawCenteredString(this.font, line, this.width / 2, y, status.color());
                y += LINE_H;
            }
        }
        if (popup != null) popup.render(graphics, this.font);
    }

    private void closePopupAndPick(int row) {
        PopupMenu closing = popup;
        popup = null;
        if (row >= 0) closing.pick(row);
        updateControls();
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        if (popup != null) popup.hover(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (popup == null) return super.mouseClicked(mouseX, mouseY, button);
        closePopupAndPick(popup.rowAt(mouseX, mouseY));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (popup == null) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        popup.scroll(-(int) Math.signum(scrollY));
        popup.hover(mouseX, mouseY);
        return true;
    }

    @Override
    boolean handleKey(int keyCode) {
        if (popup != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                popup = null;
            } else if (isEnter(keyCode)) {
                closePopupAndPick(popup.highlighted());
            } else {
                popup.moveHighlight(keyCode);
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            leave();
            return true;
        }
        if (isEnter(keyCode) && titleField.isFocused()) {
            upload();
            return true;
        }
        return false;
    }

    public static void clearPendingState() {
        ClientAccount.session().end();
    }

    public static void clearDraft() {
        DESK.clear();
    }
}
