package com.example.pingmod.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.AABB;

public final class ParticleCullingConfig {
    private static final String ENABLED_KEY = "cull-distant-particles";
    private static final String DISTANCE_KEY = "particle-distance-chunks";
    private static int distanceChunks = 6;
    private static volatile double distanceSquared = 9216.0;

    private static volatile boolean enabled = false;
    // One immutable snapshot is published per tick; each particle needs only one volatile read.
    private static volatile PlayerPosition playerPosition;
    private static Path configPath;
    private static boolean pendingSave;
    private static long saveDeadline;

    public static void flushPendingSave(boolean force) {
        if (pendingSave && (force || System.nanoTime() - saveDeadline >= 0)) save();
    }

    private ParticleCullingConfig() {
    }

    public static void load(Minecraft client) {
        configPath = client.gameDirectory.toPath().resolve("config").resolve("pingmod-particles.properties");
        if (!Files.exists(configPath)) {
            return;
        }

        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(configPath)) {
            properties.load(input);
            enabled = Boolean.parseBoolean(properties.getProperty(ENABLED_KEY, "false"));
            try { applyDistance(Integer.parseInt(properties.getProperty(DISTANCE_KEY, "6"))); }
            catch (NumberFormatException ignored) { applyDistance(6); }
        } catch (IOException | IllegalArgumentException exception) {
            enabled = false;
        }
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        if (enabled == value) {
            return;
        }
        enabled = value;
        if (!value) playerPosition = null;
        save();
    }

    public static int getDistanceChunks() { return distanceChunks; }

    private static void applyDistance(int value) {
        applyClampedDistance(Math.max(1, Math.min(128, value)));
    }

    private static void applyClampedDistance(int value) {
        distanceChunks = value;
        double blocks = distanceChunks * 16.0;
        distanceSquared = blocks * blocks;
    }

    public static void setDistanceChunks(int value) {
        int clamped = Math.max(1, Math.min(128, value));
        if (distanceChunks == clamped) return;
        applyClampedDistance(clamped);
        pendingSave = true;
        saveDeadline = System.nanoTime() + 1_000_000_000L;
    }

    /** Refreshes the player position once per tick for the per-particle hot path. */
    public static void updatePlayerPosition(Minecraft client) {
        if (client.player == null) {
            if (playerPosition != null) playerPosition = null;
            return;
        }
        double x = client.player.getX();
        double y = client.player.getY();
        double z = client.player.getZ();
        PlayerPosition previous = playerPosition;
        if (previous == null || previous.x != x || previous.y != y || previous.z != z) {
            playerPosition = new PlayerPosition(x, y, z);
        }
    }

    public static boolean shouldCull(SingleQuadParticle particle) {
        if (!enabled) {
            return false;
        }
        PlayerPosition position = playerPosition;
        if (position == null) {
            return false;
        }

        AABB bounds = particle.getBoundingBox();
        double dx = position.x < bounds.minX ? bounds.minX - position.x
            : position.x > bounds.maxX ? position.x - bounds.maxX : 0.0;
        double limit = distanceSquared;
        double squared = dx * dx;
        if (squared > limit) return true;

        double dz = position.z < bounds.minZ ? bounds.minZ - position.z
            : position.z > bounds.maxZ ? position.z - bounds.maxZ : 0.0;
        squared += dz * dz;
        if (squared > limit) return true;

        double dy = position.y < bounds.minY ? bounds.minY - position.y
            : position.y > bounds.maxY ? position.y - bounds.maxY : 0.0;
        return squared + dy * dy > limit;
    }

    private record PlayerPosition(double x, double y, double z) {
    }

    private static void save() {
        if (configPath == null) {
            return;
        }

        Path temporaryPath = configPath.resolveSibling(configPath.getFileName() + ".tmp");
        Properties properties = new Properties();
        properties.setProperty(ENABLED_KEY, Boolean.toString(enabled));
        properties.setProperty(DISTANCE_KEY, Integer.toString(distanceChunks));

        try {
            Files.createDirectories(configPath.getParent());
            try (OutputStream output = Files.newOutputStream(temporaryPath)) {
                properties.store(output, "Ping Mod particle settings");
            }
            try {
                Files.move(temporaryPath, configPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryPath, configPath, StandardCopyOption.REPLACE_EXISTING);
            }
            pendingSave = false;
        } catch (IOException exception) {
            pendingSave = true;
            saveDeadline = System.nanoTime() + 5_000_000_000L;
            try {
                Files.deleteIfExists(temporaryPath);
            } catch (IOException ignored) {
                // A leftover temporary file is safe and is replaced on the next save.
            }
        }
    }
}
