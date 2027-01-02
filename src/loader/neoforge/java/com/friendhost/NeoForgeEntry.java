package com.friendhost;

import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(Hooks.MODID)
public class NeoForgeEntry {
    public NeoForgeEntry() {
        // Client-only mod: do nothing on a dedicated server.
        if (FMLEnvironment.dist.isClient()) {
            NeoForge.EVENT_BUS.addListener(NeoForgeEntry::onScreenInit);
        }
    }

    private static void onScreenInit(ScreenEvent.Init.Post event) {
        Hooks.onScreenInit(event.getScreen(), event::addListener);
    }
}
