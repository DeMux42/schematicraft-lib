package com.schematicraft.lib;

import com.schematicraft.lib.client.gui.GridBindingCheck;
import com.schematicraft.lib.client.gui.GuardedLoadCheck;
import com.schematicraft.lib.core.AccountSessionCheck;
import com.schematicraft.lib.core.CameraSessionCheck;
import com.schematicraft.lib.core.IngameDownloadCheck;
import com.schematicraft.lib.core.PopupListCheck;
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
    }
}
