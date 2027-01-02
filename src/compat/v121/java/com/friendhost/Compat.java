package com.friendhost;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/** Minecraft 1.21.x: connect takes an extra (nullable) transfer state. */
final class Compat {
    private Compat() {}

    static void connect(Screen parent, Minecraft mc, String address) {
        ServerData data = new ServerData("Friend's world", address, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(parent, mc, ServerAddress.parseString(address), data, false, null);
    }
}
