package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.core.CameraSession;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;

final class LibraryShots implements CameraSession.Destination {
    private final EditorJourney journey;
    private final long account = ClientAccount.session().generation();
    private int count;

    LibraryShots(EditorJourney journey) {
        this.journey = journey;
    }

    @Override
    public int count() {
        return count;
    }

    @Override
    public void saving() {
        count++;
    }

    @Override
    public void saved(Path screenshot) { }

    @Override
    public void lost(boolean shown) {
        count--;
        if (!shown && ClientAccount.session().isCurrent(account)) {
            LibraryScreen.announce(Words.CAPTURE_FAILED, GuiColors.ERROR);
        }
    }

    @Override
    public void finished() {
        Minecraft.getInstance().setScreen(new LibraryScreen(journey));
    }

    @Override
    public void interrupted() { }
}
