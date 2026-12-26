package com.example.pingmod.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import com.example.pingmod.PingMod;
import net.minecraft.client.Minecraft;

/** Heap usage reporting and optional adaptive render distance. */
public final class MemoryConfig {
    private static boolean adaptiveRenderDistanceEnabled;
    private static long nextCheckNanos;
    private static int lowMemoryChecks;
    private static int preferredRenderDistance = -1;
    private static int lastAppliedRenderDistance = -1;
    private static Path configPath;

    private MemoryConfig() {}

    public static void load(Minecraft client) {
        Path configDir = client.gameDirectory.toPath().resolve("config");
        configPath = configDir.resolve("pingmod-memory.properties");
        if (Files.exists(configPath)) {
            Properties properties = new Properties();
            try (var input = Files.newInputStream(configPath)) {
                properties.load(input);
                adaptiveRenderDistanceEnabled = Boolean.parseBoolean(properties.getProperty("adaptive-render-distance", "false"));
            } catch (IOException | IllegalArgumentException exception) {
                PingMod.LOGGER.warn("Could not read Ping Mod memory settings.", exception);
                adaptiveRenderDistanceEnabled = false;
            }
        } else {
            adaptiveRenderDistanceEnabled = false;
        }
        if (!Files.exists(configPath)) save();
    }

    public static long getUsedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return Math.max(0L, (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L));
    }

    public static long getMaxHeapMb() {
        return Math.max(1L, Runtime.getRuntime().maxMemory() / (1024L * 1024L));
    }

    public static int getHeapUsagePercent() {
        return (int) Math.min(100L, getUsedHeapMb() * 100L / getMaxHeapMb());
    }

    public static boolean isAdaptiveRenderDistanceEnabled() {
        return adaptiveRenderDistanceEnabled;
    }

    public static void setAdaptiveRenderDistanceEnabled(boolean value) {
        if (adaptiveRenderDistanceEnabled != value) {
            adaptiveRenderDistanceEnabled = value;
            nextCheckNanos = 0L;
            lowMemoryChecks = 0;
            if (value) {
                preferredRenderDistance = -1;
                lastAppliedRenderDistance = -1;
            }
            save();
        }
    }

    /** Optional heap-pressure safeguard; it never resizes the Java heap. */
    public static void updateAdaptiveRenderDistance(Minecraft client) {
        if (!adaptiveRenderDistanceEnabled || client.player == null || client.level == null) {
            // Restore the user's preferred distance when the feature is disabled
            // OR when they leave a world. Do not leave the reduced distance active
            // on the title screen or carry it into the next world.
            if (lastAppliedRenderDistance >= 0) {
                restorePreferredRenderDistance(client);
            }
            return;
        }
        long now = System.nanoTime();
        if (now < nextCheckNanos) return;
        nextCheckNanos = now + 10_000_000_000L;

        int current = client.options.renderDistance().get();
        if (lastAppliedRenderDistance < 0 || current != lastAppliedRenderDistance) {
            preferredRenderDistance = current;
            lastAppliedRenderDistance = current;
            lowMemoryChecks = 0;
        }

        int next = current;
        int usage = getHeapUsagePercent();
        if (usage >= 85) {
            lowMemoryChecks = 0;
            next = Math.min(current, Math.max(2, preferredRenderDistance - 2));
        } else if (usage < 65 && current < preferredRenderDistance) {
            // Require three consecutive low-pressure samples before restoring chunks.
            if (++lowMemoryChecks >= 3) {
                next = Math.min(preferredRenderDistance, current + 1);
                lowMemoryChecks = 0;
            }
        } else {
            lowMemoryChecks = 0;
        }

        if (next != current) {
            client.options.renderDistance().set(next);
            client.options.save();
            lastAppliedRenderDistance = next;
        }
    }

    private static void restorePreferredRenderDistance(Minecraft client) {
        if (preferredRenderDistance >= 2
                && client.options.renderDistance().get() == lastAppliedRenderDistance) {
            client.options.renderDistance().set(preferredRenderDistance);
            client.options.save();
        }
        preferredRenderDistance = -1;
        lastAppliedRenderDistance = -1;
        nextCheckNanos = 0L;
        lowMemoryChecks = 0;
    }

    private static void save() {
        if (configPath == null) return;
        try {
            Files.createDirectories(configPath.getParent());
            Properties properties = new Properties();
            properties.setProperty("adaptive-render-distance", Boolean.toString(adaptiveRenderDistanceEnabled));
            try (var output = Files.newOutputStream(configPath)) {
                properties.store(output, "Ping Mod memory settings");
            }

        } catch (IOException exception) {
            PingMod.LOGGER.warn("Could not save Ping Mod memory settings.", exception);
        }
    }
}
