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
    private static final String MOB_KEY = "mob-occlusion";
    private static final String INVENTORY_CACHE_KEY = "inventory-static-layer-cache";

    private static volatile boolean sectionRenderCacheEnabled = false;
    private static volatile boolean sixFaceBlockCheckEnabled = false;
    private static volatile boolean blockEntityCullingEnabled = true;
    private static volatile boolean mobOcclusionEnabled = true;
    // Experimental static inventory layer caching is opt-in and defaults to OFF.
    private static volatile boolean inventoryStaticLayerCacheEnabled = false;
    private static volatile boolean playerPresent;
    private static volatile boolean spectator;
    private static Path configPath;

    private VisibilityConfig() {}

    public static void load(Minecraft client) {
        configPath = client.gameDirectory.toPath().resolve("config").resolve("pingmod.properties");
        Path source = Files.exists(configPath) ? configPath : backupPath();
        if (!Files.exists(source)) {
            applyLegacyDefault(true);
            updateRenderers();
            return;
        }
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(source)) {
            properties.load(input);
            boolean legacy = Boolean.parseBoolean(properties.getProperty(LEGACY_KEY, "true"));
            sectionRenderCacheEnabled = Boolean.parseBoolean(properties.getProperty(SECTION_CACHE_KEY, "false"));
            sixFaceBlockCheckEnabled = Boolean.parseBoolean(properties.getProperty(SIX_FACE_KEY, Boolean.toString(legacy)));
            blockEntityCullingEnabled = Boolean.parseBoolean(properties.getProperty(BLOCK_ENTITY_KEY, Boolean.toString(legacy)));
            mobOcclusionEnabled = Boolean.parseBoolean(properties.getProperty(MOB_KEY, Boolean.toString(legacy)));
            inventoryStaticLayerCacheEnabled = Boolean.parseBoolean(properties.getProperty(INVENTORY_CACHE_KEY, "false"));
        } catch (IOException | IllegalArgumentException exception) {
            PingMod.LOGGER.warn("Could not read Ping Mod settings from {}.", source, exception);
            applyLegacyDefault(true);
        }
        updateRenderers();
    }

    private static void applyLegacyDefault(boolean value) {
        sectionRenderCacheEnabled = false;
        // Vanilla already performs per-face occlusion while building chunk meshes.
        // Keep the extra whole-block six-neighbor shortcut opt-in for fresh configs.
        sixFaceBlockCheckEnabled = false;
        blockEntityCullingEnabled = value;
        mobOcclusionEnabled = value;
    }

    public static boolean isSectionRenderCacheEnabled() { return sectionRenderCacheEnabled; }
    public static boolean isSixFaceBlockCheckEnabled() { return sixFaceBlockCheckEnabled; }
    public static boolean isBlockEntityCullingEnabled() { return blockEntityCullingEnabled; }
    public static boolean isMobOcclusionEnabled() { return mobOcclusionEnabled; }
    public static boolean isInventoryStaticLayerCacheEnabled() { return inventoryStaticLayerCacheEnabled; }

    // Compatibility aliases for older menu/integration code.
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
        if (sectionRenderCacheEnabled != value) { sectionRenderCacheEnabled = value; save(); }
    }
    public static void setSixFaceBlockCheckEnabled(boolean value) {
        if (sixFaceBlockCheckEnabled != value) {
            sixFaceBlockCheckEnabled = value;
            updateRenderers();
            save();
        }
    }
    public static void setBlockEntityCullingEnabled(boolean value) {
        if (blockEntityCullingEnabled != value) { blockEntityCullingEnabled = value; save(); }
    }
    public static void setMobOcclusionEnabled(boolean value) {
        if (mobOcclusionEnabled != value) { mobOcclusionEnabled = value; save(); }
    }
    public static void setInventoryStaticLayerCacheEnabled(boolean value) {
        if (inventoryStaticLayerCacheEnabled != value) { inventoryStaticLayerCacheEnabled = value; save(); }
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
        properties.setProperty(SECTION_CACHE_KEY, Boolean.toString(sectionRenderCacheEnabled));
        properties.setProperty(SIX_FACE_KEY, Boolean.toString(sixFaceBlockCheckEnabled));
        properties.setProperty(BLOCK_ENTITY_KEY, Boolean.toString(blockEntityCullingEnabled));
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