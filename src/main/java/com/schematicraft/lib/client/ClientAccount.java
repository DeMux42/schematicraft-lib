package com.schematicraft.lib.client;

import com.schematicraft.lib.client.gui.LibraryScreen;
import com.schematicraft.lib.client.gui.UploadScreen;
import com.schematicraft.lib.client.preview.SchematicPreviewRenderer;
import com.schematicraft.lib.config.ModConfig;
import com.schematicraft.lib.core.AccountSession;
import com.schematicraft.lib.core.DiscoverState;
import com.schematicraft.lib.core.LibraryState;
import com.schematicraft.lib.core.SchematicDataCache;

public final class ClientAccount {
    private static final AccountSession SESSION = new AccountSession(new AccountSession.Store() {
        @Override
        public String key() {
            return ModConfig.getApiKey();
        }

        @Override
        public void save(String key) {
            ModConfig.setApiKey(key);
        }

        @Override
        public void forgetAccountData() {
            LibraryState.get().reset();
            DiscoverState.get().reset();
            LibraryScreen.forgetAccount();
            UploadScreen.clearDraft();
            CameraMode.cancel();
            SchematicDataCache.get().clear();
            SchematicPreviewRenderer.get().clear();
            ThumbnailCache.get().clear();
        }
    });

    private ClientAccount() {}

    public static AccountSession session() {
        return SESSION;
    }
}
