package com.example.pingmod.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

import com.example.pingmod.PingMod;
import net.minecraft.client.Minecraft;

public final class VisibilityConfig {
    private static final String LEGACY_KEY = "hide-covered-blocks";
    private static final String SECTION_CACHE_KEY = "section-render-cache";
    private static final String SIX_FACE_KEY = "six-face-block-check";
    private static final String BLOCK_ENTITY_KEY = "block-entity-culling";
    private static final String REAR_KEY = "rear-culling";
    private static final String MOB_KEY = "mob-occlusion";
    private static final String INVENTORY_CACHE_KEY = "inventory-static-layer-cache";

    private static volatile boolean sectionRenderCacheEnabled = false;
    private static volatile boolean sixFaceBlockCheckEnabled = false;
    private static volatile boolean blockEntityCullingEnabled = false;
    private static volatile boolean rearCullingEnabled = true;
    private static volatile boolean mobOcclusionEnabled = false;
    // Experimental static inventory layer caching is opt-in and defaults to OFF.
    private static volatile boolean inventoryStaticLayerCacheEnabled = false;
    // One cheap hot-path flag avoids ThreadLocal/cache work for every compiled block
    // when both compile-time optimizations are disabled.
    private static volatile boolean compileOptimizationsEnabled = false;
    private static volatile boolean leafCullingEnabled = false;
    private static volatile int leafCullingDistance = 16;
    private static volatile boolean smoothCameraEnabled;
    private static volatile int smoothCameraStrength = 20;
    private static volatile boolean motionBlurEnabled;
    private static volatile int motionBlurStrength = 15;
    private static volatile boolean playerPresent;
    private static volatile boolean spectator;
    private static Path configPath;

    private VisibilityConfig() {}

    public static void load(Minecraft client) {
        configPath = client.gameDirectory.toPath().resolve("config").resolve("pingmod.properties");
        Path source = Files.exists(configPath) ? configPath : backupPath();
        if (!Files.exists(source)) {
            applyLegacyDefault(false);
            updateRenderers();
            return;
        }
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(source)) {
            properties.load(input);
            smoothCameraEnabled = Boolean.parseBoolean(properties.getProperty("smooth-camera", "false"));
            smoothCameraStrength = readPercent(properties, "smooth-camera-strength", 20);
            motionBlurEnabled = Boolean.parseBoolean(properties.getProperty("motion-blur", "false"));
            motionBlurStrength = readPercent(properties, "motion-blur-strength", 15);
            leafCullingEnabled = Boolean.parseBoolean(properties.getProperty("leaf-culling", "false"));
            try {
                leafCullingDistance = clampLeafDistance(Integer.parseInt(properties.getProperty("leaf-culling-distance", "16")));
            } catch (NumberFormatException ignored) {
                leafCullingDistance = 16;
            }
            boolean legacy = Boolean.parseBoolean(properties.getProperty(LEGACY_KEY, "false"));
            sectionRenderCacheEnabled = Boolean.parseBoolean(properties.getProperty(SECTION_CACHE_KEY, "false"));
            sixFaceBlockCheckEnabled = Boolean.parseBoolean(properties.getProperty(SIX_FACE_KEY, Boolean.toString(legacy)));
            blockEntityCullingEnabled = Boolean.parseBoolean(properties.getProperty(BLOCK_ENTITY_KEY, Boolean.toString(legacy)));
            rearCullingEnabled = Boolean.parseBoolean(properties.getProperty(REAR_KEY, "true"));
            mobOcclusionEnabled = Boolean.parseBoolean(properties.getProperty(MOB_KEY, "false"));
            inventoryStaticLayerCacheEnabled = Boolean.parseBoolean(properties.getProperty(INVENTORY_CACHE_KEY, "false"));
        } catch (IOException | IllegalArgumentException exception) {
            PingMod.LOGGER.warn("Could not read Ping Mod settings from {}.", source, exception);
            applyLegacyDefault(false);
        }
        updateCompileOptimizationFlag();
        updateRenderers();
    }

    private static void applyLegacyDefault(boolean value) {
        sectionRenderCacheEnabled = false;
        // Vanilla already performs per-face occlusion while building chunk meshes.
        // Keep the extra whole-block six-neighbor shortcut opt-in for fresh configs.
        sixFaceBlockCheckEnabled = false;
        blockEntityCullingEnabled = value;
        rearCullingEnabled = true;
        mobOcclusionEnabled = false;
        updateCompileOptimizationFlag();
    }

    private static void updateCompileOptimizationFlag() {
        compileOptimizationsEnabled = sectionRenderCacheEnabled || sixFaceBlockCheckEnabled;
    }

    public static boolean areCompileOptimizationsEnabled() { return compileOptimizationsEnabled; }
    public static boolean isSectionRenderCacheEnabled() { return sectionRenderCacheEnabled; }
    public static boolean isSixFaceBlockCheckEnabled() { return sixFaceBlockCheckEnabled; }
    public static boolean isBlockEntityCullingEnabled() { return blockEntityCullingEnabled; }
    public static boolean isRearCullingEnabled() { return rearCullingEnabled; }
    public static boolean isMobOcclusionEnabled() { return mobOcclusionEnabled; }
    public static boolean isInventoryStaticLayerCacheEnabled() { return inventoryStaticLayerCacheEnabled; }

    // Compatibility aliases for older menu/integration code.
    private static int clampLeafDistance(int value) { return Math.max(0, Math.min(128, value)); }
    public static int getLeafCullingDistance() { return leafCullingDistance; }
    public static void setLeafCullingDistance(int value) {
        int distance = clampLeafDistance(value);
        if (leafCullingDistance != distance) {
            leafCullingDistance = distance;
            save();
        }
    }
    public static boolean isLeafCullingEnabled() { return leafCullingEnabled; }
    public static void setLeafCullingEnabled(boolean value) {
        if (leafCullingEnabled != value) {
            leafCullingEnabled = value;
            updateRenderers();
            save();
        }
    }
    public static boolean isEnabled() { return sixFaceBlockCheckEnabled; }
    public static boolean shouldFilterCoveredBlocks() { return sixFaceBlockCheckEnabled; }
    public static boolean shouldFilterCoveredMobs() {
        return mobOcclusionEnabled && playerPresent && !spectator;
    }

    public static void updateRenderContext(boolean hasPlayer, boolean isSpectator) {
        playerPresent = hasPlayer;
        spectator = isSpectator;
    }

    public static void setEnabled(boolean value) { setSixFaceBlockCheckEnabled(value); }
    public static void setSectionRenderCacheEnabled(boolean value) {
        if (sectionRenderCacheEnabled != value) {
            sectionRenderCacheEnabled = value;
            updateCompileOptimizationFlag();
            save();
        }
    }
    public static void setSixFaceBlockCheckEnabled(boolean value) {
        if (sixFaceBlockCheckEnabled != value) {
            sixFaceBlockCheckEnabled = value;
            updateCompileOptimizationFlag();
            updateRenderers();
            save();
        }
    }
    public static void setBlockEntityCullingEnabled(boolean value) {
        if (blockEntityCullingEnabled != value) { blockEntityCullingEnabled = value; save(); }
    }
    public static void setRearCullingEnabled(boolean value) {
        if (rearCullingEnabled != value) { rearCullingEnabled = value; save(); }
    }
    public static void setMobOcclusionEnabled(boolean value) {
        if (mobOcclusionEnabled != value) { mobOcclusionEnabled = value; save(); }
    }
    public static void setInventoryStaticLayerCacheEnabled(boolean value) {
        if (inventoryStaticLayerCacheEnabled != value) { inventoryStaticLayerCacheEnabled = value; save(); }
    }

    private static int clampPercent(int value) { return Math.max(0, Math.min(100, value)); }
    private static int readPercent(Properties properties, String key, int fallback) {
        try { return clampPercent(Integer.parseInt(properties.getProperty(key, Integer.toString(fallback)))); }
        catch (NumberFormatException ignored) { return fallback; }
    }
    public static boolean isSmoothCameraEnabled() { return smoothCameraEnabled; }
    public static int getSmoothCameraStrength() { return smoothCameraStrength; }
    public static boolean isMotionBlurEnabled() { return motionBlurEnabled; }
    public static int getMotionBlurStrength() { return motionBlurStrength; }
    public static void setSmoothCameraEnabled(boolean value) {
        if (smoothCameraEnabled != value) { smoothCameraEnabled = value; save(); }
    }
    public static void setSmoothCameraStrength(int value) {
        value = clampPercent(value);
        if (smoothCameraStrength != value) { smoothCameraStrength = value; save(); }
    }
    public static void setMotionBlurEnabled(boolean value) {
        if (motionBlurEnabled != value) { motionBlurEnabled = value; save(); }
    }
    public static void setMotionBlurStrength(int value) {
        value = clampPercent(value);
        if (motionBlurStrength != value) { motionBlurStrength = value; save(); }
    }

    private static void updateRenderers() {
        Minecraft client = Minecraft.getInstance();
        if (client.level != null) client.levelExtractor.allChanged();
    }

    private static Path backupPath() {
        return configPath.resolveSibling(configPath.getFileName() + ".bak");
    }

    private static void save() {
        if (configPath == null) return;
        Path temporaryPath = configPath.resolveSibling(configPath.getFileName() + ".tmp");
        Properties properties = new Properties();
        properties.setProperty("smooth-camera", Boolean.toString(smoothCameraEnabled));
        properties.setProperty("smooth-camera-strength", Integer.toString(smoothCameraStrength));
        properties.setProperty("motion-blur", Boolean.toString(motionBlurEnabled));
        properties.setProperty("motion-blur-strength", Integer.toString(motionBlurStrength));
        properties.setProperty("leaf-culling-distance", Integer.toString(leafCullingDistance));
        properties.setProperty("leaf-culling", Boolean.toString(leafCullingEnabled));
        properties.setProperty(SECTION_CACHE_KEY, Boolean.toString(sectionRenderCacheEnabled));
        properties.setProperty(SIX_FACE_KEY, Boolean.toString(sixFaceBlockCheckEnabled));
        properties.setProperty(BLOCK_ENTITY_KEY, Boolean.toString(blockEntityCullingEnabled));
        properties.setProperty(REAR_KEY, Boolean.toString(rearCullingEnabled));
        properties.setProperty(MOB_KEY, Boolean.toString(mobOcclusionEnabled));
        properties.setProperty(INVENTORY_CACHE_KEY, Boolean.toString(inventoryStaticLayerCacheEnabled));
        try {
            Files.createDirectories(configPath.getParent());
            if (Files.exists(configPath)) Files.copy(configPath, backupPath(), StandardCopyOption.REPLACE_EXISTING);
            try (OutputStream output = Files.newOutputStream(temporaryPath)) {
                properties.store(output, "Ping Mod client settings");
            }
            try {
                Files.move(temporaryPath, configPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryPath, configPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            PingMod.LOGGER.warn("Could not save Ping Mod settings; the selection remains active for this session.", exception);
            try { Files.deleteIfExists(temporaryPath); } catch (IOException ignored) {}
        }
    }
}