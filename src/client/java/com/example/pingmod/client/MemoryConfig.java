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
    // Preserve the old preference for downgrades. This build never adjusts view distance.
    private static boolean adaptiveRenderDistanceEnabled;
    private static Path configPath;

    private MemoryConfig() {}

    // Only the settings screens use the launcher helper. Delay its OS query and
    // file I/O until a menu first reads or changes a stored preference.
    private static synchronized void loadIfNeeded() {
        if (configPath != null) return;
        Path configDir = Minecraft.getInstance().gameDirectory.toPath().resolve("config");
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
        save();
    }

    public static boolean isEnabled() {
        loadIfNeeded();
        return enabled;
    }

    public static int getTargetGb() {
        loadIfNeeded();
        return targetGb;
    }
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
        loadIfNeeded();
        if (enabled != value) {
            enabled = value;
            save();
        }
    }

    public static void setTargetGb(int value) {
        loadIfNeeded();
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
