package com.example.pingmod;

import com.example.pingmod.client.BlockEntityOcclusionCheck;
import com.example.pingmod.client.CoveredBlocksScreen;
import com.example.pingmod.client.MobOcclusionCheck;
import com.example.pingmod.client.MemoryConfig;
import com.example.pingmod.client.ParticleCullingConfig;
import com.example.pingmod.client.VisibilityConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

public class PingModClient implements ClientModInitializer {
    private static boolean mobOcclusionWasEnabled;
    private static boolean blockEntityCullingWasEnabled;

    private static void clearWorldCaches() {
        MobOcclusionCheck.clearCache();
        BlockEntityOcclusionCheck.clearCache();
        ParticleCullingConfig.clearPlayerPosition();
        mobOcclusionWasEnabled = false;
        blockEntityCullingWasEnabled = false;
    }

    @Override
    public void onInitializeClient() {
        Minecraft client = Minecraft.getInstance();
        VisibilityConfig.load(client);
        ParticleCullingConfig.load(client);
        MemoryConfig.load(client);

        ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (VisibilityConfig.isMobOcclusionEnabled()) MobOcclusionCheck.onEntityUntracked(entity);
        });
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((instance, level) -> clearWorldCaches());
        ClientPlayConnectionEvents.DISCONNECT.register((listener, instance) -> instance.execute(() -> {
            // A delayed callback from the previous server must not clear a new session.
            var current = instance.getConnection();
            if (current != null && current != listener) return;
            clearWorldCaches();
            MemoryConfig.restorePreferredRenderDistance(instance);
        }));
        ClientLifecycleEvents.CLIENT_STOPPING.register(instance -> {
            clearWorldCaches();
            MemoryConfig.restorePreferredRenderDistance(instance);
            VisibilityConfig.flushPendingSliderSave(true);
            ParticleCullingConfig.flushPendingSave(true);
        });
        ClientTickEvents.END_CLIENT_TICK.register(clientInstance -> {
            VisibilityConfig.flushPendingRebuild(clientInstance, false);
            VisibilityConfig.flushPendingSliderSave(false);
            ParticleCullingConfig.flushPendingSave(false);
            // Avoid maintaining visibility caches on every tick when their
            // optional render filters are disabled. Clear only on the transition
            // to OFF so the disabled path stays allocation- and scan-free.
            boolean mobOcclusionEnabled = VisibilityConfig.isMobOcclusionEnabled();
            if (mobOcclusionEnabled) {
                MobOcclusionCheck.updateContext(clientInstance);
            } else if (mobOcclusionWasEnabled) {
                MobOcclusionCheck.clearCache();
            }
            mobOcclusionWasEnabled = mobOcclusionEnabled;

            boolean blockEntityCullingEnabled = VisibilityConfig.isBlockEntityCullingEnabled();
            if (blockEntityCullingEnabled) {
                BlockEntityOcclusionCheck.updateContext(clientInstance.level);
            } else if (blockEntityCullingWasEnabled) {
                BlockEntityOcclusionCheck.clearCache();
            }
            blockEntityCullingWasEnabled = blockEntityCullingEnabled;

            if (ParticleCullingConfig.isEnabled()) {
                ParticleCullingConfig.updatePlayerPosition(clientInstance);
            }
            MemoryConfig.updateAdaptiveRenderDistance(clientInstance);
        });

        ScreenEvents.AFTER_INIT.register((clientInstance, screen, scaledWidth, scaledHeight) -> {
            ScreenEvents.remove(screen).register(removed -> {
                VisibilityConfig.flushPendingRebuild(clientInstance, true);
                VisibilityConfig.flushPendingSliderSave(true);
                ParticleCullingConfig.flushPendingSave(true);
            });
            if (!(screen instanceof TitleScreen)) {
                return;
            }

            AbstractWidget optionsButton = null;
            AbstractWidget quitButton = null;
            String optionsLabel = Component.translatable("menu.options").getString();
            String quitLabel = Component.translatable("menu.quit").getString();

            for (var child : screen.children()) {
                if (child instanceof AbstractWidget widget) {
                    String label = widget.getMessage().getString();
                    if (label.equals(optionsLabel)) {
                        optionsButton = widget;
                    } else if (label.equals(quitLabel)) {
                        quitButton = widget;
                    }
                }
            }

            if (optionsButton == null || quitButton == null) {
                PingMod.LOGGER.warn("Could not place the HCB title-screen button; vanilla buttons were not found.");
                return;
            }

            int centerX = scaledWidth / 2;
            int buttonY = optionsButton.getY();
            optionsButton.setWidth(70);
            optionsButton.setX(centerX - 100);
            quitButton.setWidth(68);
            quitButton.setX(centerX + 32);

            Screens.getWidgets(screen).add(
                Button.builder(Component.translatable("options.pingmod.titleScreenButton"),
                    button -> clientInstance.gui.setScreen(new CoveredBlocksScreen(screen)))
                    .bounds(centerX - 27, buttonY, 56, optionsButton.getHeight())
                    .build()
            );
        });

        PingMod.LOGGER.info("Ping Mod client initialized");
    }
}
