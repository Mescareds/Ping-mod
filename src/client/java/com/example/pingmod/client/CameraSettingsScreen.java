package com.example.pingmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

final class CameraSettingsScreen extends OptionsSubScreen {
    CameraSettingsScreen(Screen parent) {
        super(parent, Minecraft.getInstance().options, Component.translatable("options.pingmod.camera"));
    }

    @Override
    protected void addOptions() {
        PingOptions.addCameraOptions(list);
    }
}
