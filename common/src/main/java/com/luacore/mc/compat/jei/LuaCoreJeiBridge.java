package com.luacore.mc.compat.jei;

import com.luacore.mc.platform.PlatformServices;

/**
 * Classload-safe guard for refreshing live JEI runtime without hard-depending on JEI classes.
 */
public final class LuaCoreJeiBridge {
    private LuaCoreJeiBridge() {}

    public static void refreshIfLoaded() {
        if (PlatformServices.INSTANCE.isModLoaded("jei")) {
            LuaCoreJeiPlugin.refreshLive();
        }
    }
}
