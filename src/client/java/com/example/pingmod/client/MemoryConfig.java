package com.example.pingmod.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import com.example.pingmod.PingMod;
import net.minecraft.client.Minecraft;

/**
 * Stores a requested heap target and writes the matching JVM argument for the
 * user to apply in their launcher. A running JVM's maximum heap cannot be
 * resized by a mod.
 */
public final class MemoryConfig {
    private static final int MIN_GB = 2;
    private static final int MAX_GB = 8;
    private static boolean enabled;
    private static int targetGb = 4;
    private static boolean adaptiveRenderDistanceEnabled;
    private static long nextCheckNanos;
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
                enabled = Boolean.parseBoolean(properties.getProperty("enabled", "false"));
                targetGb = Math.min(clamp(Integer.parseInt(properties.getProperty("target-gb", "4"))), getRecommendedMaximumGb());
                adaptiveRenderDistanceEnabled = Boolean.parseBoolean(properties.getProperty("adaptive-render-distance", "false"));
            } catch (IOException | NumberFormatException exception) {
                PingMod.LOGGER.warn("Could not read Ping Mod memory settings.", exception);
                enabled = false;
                targetGb = Math.min(4, getRecommendedMaximumGb());
                adaptiveRenderDistanceEnabled = false;
            }
        } else {
            targetGb = Math.min(4, getRecommendedMaximumGb());
            adaptiveRenderDistanceEnabled = false;
        }
        // Existing settings and launcher instructions do not need rewriting on
        // every launch. Generate missing files and persist changes from setters.
        if (!Files.exists(configPath)
                || !Files.exists(configPath.resolveSibling("pingmod-memory-arguments.txt"))) {
            save();
        }
    }

    public static boolean isEnabled() { return enabled; }
    public static int getTargetGb() { return targetGb; }
    public static long getCurrentMaxHeapGb() {
        return Math.max(1L, Runtime.getRuntime().maxMemory() / (1024L * 1024L * 1024L));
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
        }

        int next = current;
        int usage = getHeapUsagePercent();
        if (usage >= 85) {
            next = Math.max(2, preferredRenderDistance - 2);
        } else if (usage < 65 && current < preferredRenderDistance) {
            next = Math.min(preferredRenderDistance, current + 1);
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
    }

    public static int getRecommendedMaximumGb() {
        long totalBytes = Runtime.getRuntime().maxMemory();
        try {
            var bean = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (bean instanceof com.sun.management.OperatingSystemMXBean extended) {
                totalBytes = extended.getTotalMemorySize();
            }
        } catch (LinkageError | SecurityException ignored) {
            // Use the conservative fallback below if OS memory information is unavailable.
        }
        long totalGb = Math.max(4L, totalBytes / (1024L * 1024L * 1024L));
        return (int) Math.max(MIN_GB, Math.min(MAX_GB, totalGb - 4L));
    }

    public static void setEnabled(boolean value) {
        if (enabled != value) {
            enabled = value;
            save();
        }
    }

    public static void setTargetGb(int value) {
        int safeValue = Math.min(clamp(value), getRecommendedMaximumGb());
        if (targetGb != safeValue) {
            targetGb = safeValue;
            save();
        }
    }

    private static int clamp(int value) {
        return Math.max(MIN_GB, Math.min(MAX_GB, value));
    }

    private static void save() {
        if (configPath == null) return;
        try {
            Files.createDirectories(configPath.getParent());
            Properties properties = new Properties();
            properties.setProperty("enabled", Boolean.toString(enabled));
            properties.setProperty("target-gb", Integer.toString(targetGb));
            properties.setProperty("adaptive-render-distance", Boolean.toString(adaptiveRenderDistanceEnabled));
            try (var output = Files.newOutputStream(configPath)) {
                properties.store(output, "Ping Mod memory target");
            }

            Path instructions = configPath.resolveSibling("pingmod-memory-arguments.txt");
            String content = enabled
                ? "Ping Mod startup heap target: " + targetGb + " GB\n"
                    + "Copy this JVM argument into your launcher's Java/JVM arguments:\n"
                    + "-Xmx" + targetGb + "G\n\n"
                    + "Fully restart Minecraft for it to take effect.\n"
                    + "This file cannot change memory while Minecraft is running.\n"
                    + "Current maximum heap: " + getCurrentMaxHeapGb() + " GB.\n"
                : "Ping Mod startup heap target is OFF. No JVM argument was generated.\n";
            Files.writeString(instructions, content);
        } catch (IOException exception) {
            PingMod.LOGGER.warn("Could not save Ping Mod memory target.", exception);
        }
    }
}
