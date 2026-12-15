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
            } catch (IOException | NumberFormatException exception) {
                PingMod.LOGGER.warn("Could not read Ping Mod memory settings.", exception);
                enabled = false;
                targetGb = 4;
            }
        }
        save();
    }

    public static boolean isEnabled() { return enabled; }
    public static int getTargetGb() { return targetGb; }
    public static long getCurrentMaxHeapGb() {
        return Math.max(1L, Runtime.getRuntime().maxMemory() / (1024L * 1024L * 1024L));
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
            try (var output = Files.newOutputStream(configPath)) {
                properties.store(output, "Ping Mod memory target");
            }

            Path instructions = configPath.resolveSibling("pingmod-memory-arguments.txt");
            String content = enabled
                ? "Ping Mod Memory Target: " + targetGb + " GB\n"
                    + "Add this JVM argument in your Minecraft launcher's Java/JVM arguments:\n"
                    + "-Xmx" + targetGb + "G\n\n"
                    + "Restart the launcher and Minecraft after changing it.\n"
                    + "Ping Mod cannot change the maximum heap of an already-running Java process.\n"
                    + "Current maximum heap when this file was written: " + getCurrentMaxHeapGb() + " GB.\n"
                : "Ping Mod Memory Boost is OFF. No JVM argument was generated.\n";
            Files.writeString(instructions, content);
        } catch (IOException exception) {
            PingMod.LOGGER.warn("Could not save Ping Mod memory target.", exception);
        }
    }
}
