package com.schematicraft.lib;

import com.schematicraft.lib.client.gui.GridBindingCheck;
import com.schematicraft.lib.client.gui.GuardedLoadCheck;
import com.schematicraft.lib.core.AccountSessionCheck;
import com.schematicraft.lib.core.IngameDownloadCheck;

public final class SelfChecks {
    public static void main(String[] args) {
        IngameDownloadCheck.main(args);
        AccountSessionCheck.main(args);
        GridBindingCheck.main(args);
        GuardedLoadCheck.main(args);
    }
}
