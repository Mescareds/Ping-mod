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
    private static final double MAX_RENDER_DISTANCE = 96.0;
    private static final double MAX_RENDER_DISTANCE_SQUARED = MAX_RENDER_DISTANCE * MAX_RENDER_DISTANCE;

    private static volatile boolean enabled = false;
    // One immutable snapshot is published per tick; each particle needs only one volatile read.
    private static volatile PlayerPosition playerPosition;
    private static Path configPath;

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
        save();
    }

    /** Refreshes the player position once per tick for the per-particle hot path. */
    public static void updatePlayerPosition(Minecraft client) {
        if (!enabled || client.player == null) {
            playerPosition = null;
            return;
        }
        playerPosition = new PlayerPosition(
            client.player.getX(),
            client.player.getY(),
            client.player.getZ()
        );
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
        double dy = position.y < bounds.minY ? bounds.minY - position.y
            : position.y > bounds.maxY ? position.y - bounds.maxY : 0.0;
        double dz = position.z < bounds.minZ ? bounds.minZ - position.z
            : position.z > bounds.maxZ ? position.z - bounds.maxZ : 0.0;

        return dx * dx + dy * dy + dz * dz > MAX_RENDER_DISTANCE_SQUARED;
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
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(temporaryPath);
            } catch (IOException ignored) {
                // A leftover temporary file is safe and is replaced on the next save.
            }
        }
    }
}
