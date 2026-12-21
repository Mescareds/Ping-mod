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
    // The current instance's Java heap limit is the upper bound, even if the
    // computer has more physical RAM. Keep non-whole allocations exact.
    private static final int MAX_MB = (int) Math.min(Integer.MAX_VALUE, getMaxHeapMb());
    private static final int MIN_MB = Math.min(2048, MAX_MB);
    private static final int STEP_MB = 256;
    private static boolean enabled;
    private static int targetMb = Math.min(4096, MAX_MB);
    private static boolean adaptiveRenderDistanceEnabled;
    private static long nextCheckNanos;
    private static int preferredRenderDistance = -1;
    private static int lastAppliedRenderDistance = -1;
    private static Path configPath;

    private MemoryConfig() {}

    public static void load(Minecraft client) {
        loadDirectory(client.gameDirectory.toPath().resolve("config"));
    }

    static void loadDirectory(Path configDir) {
        configPath = configDir.resolve("pingmod-memory.properties");
        enabled = false;
        targetMb = Math.min(4096, MAX_MB);
        adaptiveRenderDistanceEnabled = false;
        if (Files.exists(configPath)) {
            Properties properties = new Properties();
            try (var input = Files.newInputStream(configPath)) {
                properties.load(input);
                enabled = Boolean.parseBoolean(properties.getProperty("enabled", "false"));
                // Accept the original whole-GB settings as well as fractional targets.
                targetMb = clamp(properties.containsKey("target-mb")
                    ? Integer.parseInt(properties.getProperty("target-mb"))
                    : 1024L * Integer.parseInt(properties.getProperty("target-gb", "4")));
                adaptiveRenderDistanceEnabled = Boolean.parseBoolean(properties.getProperty("adaptive-render-distance", "false"));
            } catch (IOException | IllegalArgumentException exception) {
                PingMod.LOGGER.warn("Could not read Ping Mod memory settings.", exception);
                enabled = false;
                targetMb = Math.min(4096, MAX_MB);
                adaptiveRenderDistanceEnabled = false;
            }
        }
        save();
    }

    public static boolean isEnabled() { return enabled; }
    public static int getTargetMb() { return targetMb; }
    public static int getMaximumMb() { return MAX_MB; }

    public static int sliderValue(double fraction) {
        double ratio = Math.clamp(fraction, 0.0, 1.0);
        if (ratio == 1.0) return MAX_MB;
        double distance = ratio * (MAX_MB - MIN_MB);
        long regular = Math.round(distance / STEP_MB) * STEP_MB;
        // Include an exact endpoint even when the heap isn't a multiple of the step.
        if (MAX_MB - MIN_MB - distance < Math.abs(regular - distance)) return MAX_MB;
        return clamp(MIN_MB + regular);
    }

    public static double sliderPosition(int value) {
        return MAX_MB == MIN_MB ? 1.0 : (clamp(value) - MIN_MB) / (double) (MAX_MB - MIN_MB);
    }

    public static String targetLabel(int value) {
        if (value % 1024 == 0 && MAX_MB % 1024 == 0) {
            return "RAM " + value / 1024 + " / " + MAX_MB / 1024 + " GB";
        }
        return "RAM " + value + " / " + MAX_MB + " MB";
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

    public static void setEnabled(boolean value) {
        if (enabled != value) {
            enabled = value;
            save();
        }
    }

    public static void setTargetMb(int value) {
        int safeValue = clamp(value);
        if (targetMb != safeValue) {
            targetMb = safeValue;
            save();
        }
    }

    private static int clamp(long value) {
        return (int) Math.clamp(value, MIN_MB, MAX_MB);
    }

    private static void save() {
        if (configPath == null) return;
        try {
            Files.createDirectories(configPath.getParent());
            Properties properties = new Properties();
            properties.setProperty("enabled", Boolean.toString(enabled));
            if (targetMb % 1024 == 0) properties.setProperty("target-gb", Integer.toString(targetMb / 1024));
            else properties.setProperty("target-mb", Integer.toString(targetMb));
            properties.setProperty("adaptive-render-distance", Boolean.toString(adaptiveRenderDistanceEnabled));
            try (var output = Files.newOutputStream(configPath)) {
                properties.store(output, "Ping Mod memory target");
            }

            Path instructions = configPath.resolveSibling("pingmod-memory-arguments.txt");
            String content = enabled
                ? "Ping Mod startup heap target is " + targetMb + " MB.\n"
                    + "In Modrinth, set this instance's memory allocation to " + targetMb + " MB.\n"
                    + "For launchers using JVM arguments, replace the existing -Xmx option with\n"
                    + "-Xmx" + targetMb + "M\n\n"
                    + "Fully restart Minecraft for it to take effect.\n"
                    + "This file cannot change memory while Minecraft is running.\n"
                    + "The current maximum heap is " + MAX_MB + " MB.\n"
                : "Ping Mod startup heap target is OFF. No JVM argument was generated.\n";
            Files.writeString(instructions, content);
        } catch (IOException exception) {
            PingMod.LOGGER.warn("Could not save Ping Mod memory target.", exception);
        }
    }
}
