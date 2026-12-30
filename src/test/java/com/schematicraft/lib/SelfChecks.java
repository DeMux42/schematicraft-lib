package com.schematicraft.lib;

import com.schematicraft.lib.client.ScreenshotsCheck;
import com.schematicraft.lib.client.gui.GridBindingCheck;
import com.schematicraft.lib.client.gui.GuardedLoadCheck;
import com.schematicraft.lib.core.AccountSessionCheck;
import com.schematicraft.lib.core.CameraSessionCheck;
import com.schematicraft.lib.core.IngameDownloadCheck;
import com.schematicraft.lib.core.LibraryLayoutCheck;
import com.schematicraft.lib.core.PopupListCheck;
import com.schematicraft.lib.core.PreviewShelfCheck;
import com.schematicraft.lib.core.ScreenshotAdderCheck;
import com.schematicraft.lib.core.ScreenshotSaverCheck;
import com.schematicraft.lib.core.ThumbnailStoreCheck;
import com.schematicraft.lib.core.UploadDraftCheck;

public final class SelfChecks {
    public static void main(String[] args) throws Exception {
        IngameDownloadCheck.main(args);
        AccountSessionCheck.main(args);
        GridBindingCheck.main(args);
        GuardedLoadCheck.main(args);
        UploadDraftCheck.main(args);
        CameraSessionCheck.main(args);
        PopupListCheck.main(args);
        LibraryLayoutCheck.main(args);
        PreviewShelfCheck.main(args);
        ThumbnailStoreCheck.main(args);
        ScreenshotSaverCheck.main(args);
        ScreenshotAdderCheck.main(args);
        ScreenshotsCheck.main(args);
    }
}
