package com.friendhost;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/** Minecraft 1.20.1: ServerData takes a boolean, connect takes 5 arguments. */
final class Compat {
    private Compat() {}

    static void connect(Screen parent, Minecraft mc, String address) {
        ServerData data = new ServerData("Friend's world", address, false);
        ConnectScreen.startConnecting(parent, mc, ServerAddress.parseString(address), data, false);
    }
}
