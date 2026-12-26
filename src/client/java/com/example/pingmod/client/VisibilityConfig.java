package com.example.pingmod.client;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import com.example.pingmod.PingMod;
import net.minecraft.client.Minecraft;
import net.fabricmc.loader.api.FabricLoader;

public final class VisibilityConfig {
    private static final String LEGACY_KEY = "hide-covered-blocks";
    private static final String SIX_FACE_KEY = "six-face-block-check";
    private static final String BLOCK_ENTITY_KEY = "block-entity-culling";
    private static final String MOB_KEY = "mob-occlusion";

    private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
    // Keep the menu preference separate from what chunk workers can see.
    private static final int SIX_FACE = 1;
    private static final int LEAVES = 2;
    private static final long REBUILD_DELAY_NANOS = 200_000_000L;
    private static volatile int appliedFlags;
    private static boolean rebuildPending;
    private static long rebuildDeadline;
    private static boolean sixFaceBlockCheckEnabled;
    private static volatile boolean blockEntityCullingEnabled = false;
    private static volatile boolean mobOcclusionEnabled = false;
    private static boolean leafCullingEnabled;
    private static Path configPath;
    private static boolean pendingSliderSave;
    private static long sliderSaveDeadline;

    public static void flushPendingSliderSave(boolean force) {
        if (pendingSliderSave && (force || System.nanoTime() - sliderSaveDeadline >= 0)) save();
    }

    private VisibilityConfig() {}

    public static void load(Minecraft client) {
        configPath = client.gameDirectory.toPath().resolve("config").resolve("pingmod.properties");
        pendingSliderSave = false;
        Properties settings = read(configPath);
        if (settings == null) settings = read(backupPath());
        if (settings == null) settings = new Properties();
        String legacy = settings.getProperty(LEGACY_KEY, "false");
        sixFaceBlockCheckEnabled = Boolean.parseBoolean(settings.getProperty(SIX_FACE_KEY, legacy));
        blockEntityCullingEnabled = Boolean.parseBoolean(settings.getProperty(BLOCK_ENTITY_KEY, legacy));
        leafCullingEnabled = Boolean.parseBoolean(settings.getProperty("leaf-culling", "false"));
        mobOcclusionEnabled = Boolean.parseBoolean(settings.getProperty(MOB_KEY, "false"));
        applyRenderSettings(client);
    }

    private static Properties read(Path source) {
        if (Files.notExists(source)) return null;
        try (InputStream input = Files.newInputStream(source)) {
            Properties settings = new Properties();
            settings.load(input);
            boolean recognized = false;
            for (String key : new String[]{LEGACY_KEY, SIX_FACE_KEY, BLOCK_ENTITY_KEY, MOB_KEY, "leaf-culling"}) {
                String value = settings.getProperty(key);
                if (value == null) continue;
                recognized = true;
                value = value.trim();
                if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                    throw new IllegalArgumentException("Invalid boolean for " + key);
                }
                settings.setProperty(key, value);
            }
            if (!recognized) throw new IllegalArgumentException("No visibility settings found");
            return settings;
        } catch (IOException | IllegalArgumentException exception) {
            PingMod.LOGGER.warn("Could not read Ping Mod settings from {}.", source, exception);
            return null;
        }
    }

    public static boolean areCompileOptimizationsEnabled() { return (appliedFlags & SIX_FACE) != 0; }
    public static boolean shouldCullLeaves() { return (appliedFlags & LEAVES) != 0; }
    public static boolean isSixFaceAvailable() { return !SODIUM; }
    public static boolean isSixFaceBlockCheckEnabled() { return !SODIUM && sixFaceBlockCheckEnabled; }
    public static boolean isBlockEntityCullingEnabled() { return blockEntityCullingEnabled; }
    public static boolean isMobOcclusionEnabled() { return mobOcclusionEnabled; }

    // Compatibility aliases for older menu/integration code.
    public static boolean isLeafCullingEnabled() { return leafCullingEnabled; }
    public static void setLeafCullingEnabled(boolean value) {
        if (leafCullingEnabled != value) {
            leafCullingEnabled = value;
            scheduleRebuild();
            save();
        }
    }

    public static void setSixFaceBlockCheckEnabled(boolean value) {
        if (!SODIUM && sixFaceBlockCheckEnabled != value) {
            sixFaceBlockCheckEnabled = value;
            scheduleRebuild();
            save();
        }
    }
    public static void setBlockEntityCullingEnabled(boolean value) {
        if (blockEntityCullingEnabled != value) { blockEntityCullingEnabled = value; save(); }
    }
    public static void setMobOcclusionEnabled(boolean value) {
        if (mobOcclusionEnabled != value) { mobOcclusionEnabled = value; save(); }
    }

    private static void scheduleRebuild() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            applyRenderSettings(client);
            return;
        }
        rebuildPending = true;
        rebuildDeadline = System.nanoTime() + REBUILD_DELAY_NANOS;
    }

    public static void flushPendingRebuild(Minecraft client, boolean force) {
        if (rebuildPending && (force || client.level == null || System.nanoTime() - rebuildDeadline >= 0)) {
            applyRenderSettings(client);
        }
    }

    private static void applyRenderSettings(Minecraft client) {
        rebuildPending = false;
        int flags = (isSixFaceBlockCheckEnabled() ? SIX_FACE : 0) | (leafCullingEnabled ? LEAVES : 0);
        if (flags == appliedFlags) return;
        appliedFlags = flags;
        if (client.level != null) client.levelExtractor.allChanged();
    }

    private static Path backupPath() {
        return configPath.resolveSibling(configPath.getFileName() + ".bak");
    }

    private static void save() {
        if (configPath == null) return;
        Properties properties = new Properties();
        properties.setProperty("leaf-culling", Boolean.toString(leafCullingEnabled));
        properties.setProperty(SIX_FACE_KEY, Boolean.toString(sixFaceBlockCheckEnabled));
        properties.setProperty(BLOCK_ENTITY_KEY, Boolean.toString(blockEntityCullingEnabled));
        properties.setProperty(MOB_KEY, Boolean.toString(mobOcclusionEnabled));
        try {
            // Validate the current file again in case it changed after startup.
            Properties previous = read(configPath);
            if (previous != null) ConfigFiles.save(backupPath(), previous, "Ping Mod backup");
            ConfigFiles.save(configPath, properties, "Ping Mod client settings");
            pendingSliderSave = false;
        } catch (IOException exception) {
            pendingSliderSave = true;
            sliderSaveDeadline = System.nanoTime() + 5_000_000_000L;
            PingMod.LOGGER.warn("Could not save Ping Mod settings; will retry in five seconds.", exception);
        }
    }
}
