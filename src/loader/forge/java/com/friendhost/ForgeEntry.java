package com.friendhost;

import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;

@Mod(Hooks.MODID)
public class ForgeEntry {
    public ForgeEntry() {
        MinecraftForge.EVENT_BUS.addListener(ForgeEntry::onScreenInit);
    }

    private static void onScreenInit(ScreenEvent.Init.Post event) {
        Hooks.onScreenInit(event.getScreen(), event::addListener);
    }
}
