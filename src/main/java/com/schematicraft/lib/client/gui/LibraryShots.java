package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.core.CameraSession;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;

final class LibraryShots implements CameraSession.Destination {
    private final EditorJourney journey;
    private final long account = ClientAccount.session().generation();
    private int saved;
    private int saving;
    private boolean finished;

    LibraryShots(EditorJourney journey) {
        this.journey = journey;
    }

    @Override
    public int count() {
        return saved + saving;
    }

    @Override
    public void saving() {
        saving++;
    }

    @Override
    public void saved(Path screenshot) {
        saving--;
        saved++;
        announceWhenAllAreSaved();
    }

    @Override
    public void lost(boolean shown) {
        saving--;
        if (!shown && ClientAccount.session().isCurrent(account)) {
            LibraryScreen.announce(Words.CAPTURE_FAILED, GuiColors.ERROR);
        }
    }

    @Override
    public void finished() {
        finished = true;
        announceWhenAllAreSaved();
        Minecraft.getInstance().setScreen(new LibraryScreen(journey));
    }

    @Override
    public void interrupted() { }

    private void announceWhenAllAreSaved() {
        if (finished && saving == 0 && saved > 0
                && ClientAccount.session().isCurrent(account)) {
            LibraryScreen.announce("Screenshots captured", GuiColors.SUCCESS);
        }
    }
}
