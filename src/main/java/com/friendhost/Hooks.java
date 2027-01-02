package com.friendhost;

import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Loader-independent logic. Each loader entrypoint calls this when a screen is initialised. */
public final class Hooks {
    public static final String MODID = "friendhost";

    private Hooks() {}

    public static void onScreenInit(Screen screen, Consumer<AbstractWidget> addWidget) {
        Minecraft mc = Minecraft.getInstance();
        HostManager.checkStopped();

        if (screen instanceof PauseScreen && mc.getSingleplayerServer() != null) {
            addWidget.accept(Button.builder(
                    Component.literal("Host for friends"),
                    b -> mc.setScreen(new HostScreen(screen)))
                    .bounds(6, 6, 120, 20).build());
        } else if (screen instanceof TitleScreen) {
            addWidget.accept(Button.builder(
                    Component.literal("Join with code"),
                    b -> mc.setScreen(new JoinScreen(screen)))
                    .bounds(6, 6, 100, 20).build());
        }
    }
}
