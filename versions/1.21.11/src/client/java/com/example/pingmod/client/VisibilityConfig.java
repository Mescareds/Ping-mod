package com.example.pingmod.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Properties;

import com.example.pingmod.PingMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

public final class VisibilityConfig {
    private static final String ENABLED_KEY = "hide-covered-blocks";
    private static final String SECTION_CACHE_KEY = "section-render-cache";
    private static final String SIX_FACE_KEY = "six-face-block-check";
    private static final String BLOCK_ENTITY_KEY = "block-entity-culling";
    private static final String MOB_KEY = "mob-occlusion";
    private static final ThreadLocal<BlockPos.MutableBlockPos> NEIGHBOR_POS =
        ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final ThreadLocal<CompileCache> COMPILE_CACHE = new ThreadLocal<>();

    private static volatile boolean sectionRenderCacheEnabled = true;
    private static volatile boolean sixFaceBlockCheckEnabled = true;
    private static volatile boolean blockEntityCullingEnabled = true;
    private static volatile boolean mobOcclusionEnabled = true;
    private static volatile boolean playerPresent;
    private static volatile boolean spectator;
    private static volatile boolean compileOptimizationsEnabled = true;
    private static Path configPath;

    private VisibilityConfig() {
    }

    public static void load(Minecraft client) {
        configPath = client.gameDirectory.toPath().resolve("config").resolve("pingmod.properties");
        if (read(configPath)) {
            return;
        }

        Path backupPath = backupPath();
        if (Files.exists(backupPath) && read(backupPath)) {
            PingMod.LOGGER.warn("Loaded Ping Mod settings from backup file.");
        } else {
            sectionRenderCacheEnabled = sixFaceBlockCheckEnabled = blockEntityCullingEnabled = mobOcclusionEnabled = false;
        }
        updateCompileOptimizationFlag();
        updateRenderFlag();
    }

    private static boolean read(Path path) {
        if (!Files.exists(path)) {
            return false;
        }

        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(path)) {
            properties.load(input);
            boolean legacy = Boolean.parseBoolean(properties.getProperty(ENABLED_KEY, "false"));
            sectionRenderCacheEnabled = Boolean.parseBoolean(properties.getProperty(SECTION_CACHE_KEY, Boolean.toString(legacy)));
            sixFaceBlockCheckEnabled = Boolean.parseBoolean(properties.getProperty(SIX_FACE_KEY, Boolean.toString(legacy)));
            blockEntityCullingEnabled = Boolean.parseBoolean(properties.getProperty(BLOCK_ENTITY_KEY, Boolean.toString(legacy)));
            mobOcclusionEnabled = Boolean.parseBoolean(properties.getProperty(MOB_KEY, Boolean.toString(legacy)));
            updateCompileOptimizationFlag();
            updateRenderFlag();
            return true;
        } catch (IOException | IllegalArgumentException exception) {
            PingMod.LOGGER.warn("Could not read Ping Mod settings from {}.", path, exception);
            return false;
        }
    }

    private static void updateCompileOptimizationFlag() {
        compileOptimizationsEnabled = sectionRenderCacheEnabled || sixFaceBlockCheckEnabled;
    }

    public static boolean areCompileOptimizationsEnabled() { return compileOptimizationsEnabled; }
    public static boolean isEnabled() { return sixFaceBlockCheckEnabled; }
    public static boolean isSectionRenderCacheEnabled() { return sectionRenderCacheEnabled; }
    public static boolean isSixFaceBlockCheckEnabled() { return sixFaceBlockCheckEnabled; }
    public static boolean isBlockEntityCullingEnabled() { return blockEntityCullingEnabled; }
    public static boolean isMobOcclusionEnabled() { return mobOcclusionEnabled; }

    public static boolean shouldFilterCoveredBlocks() {
        return sixFaceBlockCheckEnabled;
    }

    public static boolean shouldFilterCoveredMobs() {
        return mobOcclusionEnabled && playerPresent && !spectator;
    }

    public static void updateRenderContext(boolean hasPlayer, boolean isSpectator) {
        playerPresent = hasPlayer;
        spectator = isSpectator;
        updateRenderFlag();
    }

    public static void setEnabled(boolean value) {
        if (sixFaceBlockCheckEnabled == value) return;
        sixFaceBlockCheckEnabled = value;
        updateCompileOptimizationFlag();
        updateRenderFlag();
        Minecraft client = Minecraft.getInstance();
        if (client.levelRenderer != null) {
            client.levelRenderer.allChanged();
        }
        save();
    }

    public static void setSectionRenderCacheEnabled(boolean value) { if (sectionRenderCacheEnabled != value) { sectionRenderCacheEnabled = value; updateCompileOptimizationFlag(); save(); } }
    public static void setSixFaceBlockCheckEnabled(boolean value) { setEnabled(value); }
    public static void setBlockEntityCullingEnabled(boolean value) { if (blockEntityCullingEnabled != value) { blockEntityCullingEnabled = value; save(); } }
    public static void setMobOcclusionEnabled(boolean value) { if (mobOcclusionEnabled != value) { mobOcclusionEnabled = value; save(); } }

    private static void updateRenderFlag() { }

    public static void beginCompile(RenderSectionRegion region, SectionPos sectionPos,
                                    boolean sectionCacheEnabled, boolean sixFaceEnabled) {
        CompileCache cache = COMPILE_CACHE.get();
        if (!sectionCacheEnabled && !sixFaceEnabled) {
            if (cache != null) {
                cache.end();
            }
            return;
        }
        if (cache == null) {
            cache = new CompileCache();
            COMPILE_CACHE.set(cache);
        }
        cache.begin(region, sectionPos, sectionCacheEnabled, sixFaceEnabled);
    }

    public static void endCompile() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache != null) {
            cache.end();
        }
    }

    public static BlockState getCompileBlockState(RenderSectionRegion region, BlockPos pos) {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null) {
            return region.getBlockState(pos);
        }
        if (cache.active && cache.sixFaceEnabled) {
            cache.currentPos.set(pos.getX(), pos.getY(), pos.getZ());
            cache.hasCurrentPos = true;
            cache.visibilityCheckDone = false;
        }
        if (cache.active && cache.stateCacheEnabled && cache.region == region) {
            int index = cache.indexOrMinusOne(pos);
            if (index >= 0) {
                if (cache.generations[index] == cache.generation) {
                    return cache.states[index];
                }
                BlockState state = region.getBlockState(pos);
                cache.states[index] = state;
                cache.generations[index] = cache.generation;
                return state;
            }
        }

        return region.getBlockState(pos);
    }

    public static boolean isCurrentBlockCovered() {
        CompileCache cache = COMPILE_CACHE.get();
        return cache != null && cache.active && cache.sixFaceEnabled && cache.hasCurrentPos
            && cache.region != null && isFullyOccluded(cache.region, cache.currentPos);
    }

    public static boolean isFullyOccluded(BlockAndTintGetter level, BlockPos pos) {
        CompileCache cache = COMPILE_CACHE.get();
        boolean isCurrentCompileBlock = cache != null && cache.active
            && cache.region == level
            && cache.hasCurrentPos
            && cache.currentPos.equals(pos);
        if (isCurrentCompileBlock && cache.visibilityCheckDone) {
            return cache.currentBlockFullyOccluded;
        }

        boolean fullyOccluded = checkFullyOccluded(level, pos, cache);
        if (isCurrentCompileBlock) {
            cache.currentBlockFullyOccluded = fullyOccluded;
            cache.visibilityCheckDone = true;
        }
        return fullyOccluded;
    }

    private static boolean checkFullyOccluded(BlockAndTintGetter level, BlockPos pos, CompileCache cache) {
        BlockPos.MutableBlockPos neighbor = NEIGHBOR_POS.get();

        neighbor.setWithOffset(pos, 0, 1, 0);
        if (!isNeighborSolidRender(level, neighbor, cache)) {
            return false;
        }

        neighbor.setWithOffset(pos, 1, 0, 0);
        if (!isNeighborSolidRender(level, neighbor, cache)) {
            return false;
        }
        neighbor.setWithOffset(pos, -1, 0, 0);
        if (!isNeighborSolidRender(level, neighbor, cache)) {
            return false;
        }
        neighbor.setWithOffset(pos, 0, 0, 1);
        if (!isNeighborSolidRender(level, neighbor, cache)) {
            return false;
        }
        neighbor.setWithOffset(pos, 0, 0, -1);
        if (!isNeighborSolidRender(level, neighbor, cache)) {
            return false;
        }
        neighbor.setWithOffset(pos, 0, -1, 0);
        return isNeighborSolidRender(level, neighbor, cache);
    }

    private static boolean isNeighborSolidRender(BlockAndTintGetter level, BlockPos pos, CompileCache cache) {
        if (cache != null && cache.active && cache.stateCacheEnabled && cache.region == level) {
            int index = cache.indexOrMinusOne(pos);
            if (index >= 0) {
                if (cache.solidGenerations[index] == cache.generation) {
                    return cache.solidRender[index] != 0;
                }
                boolean solid = getNeighborState(level, pos, cache).isSolidRender();
                cache.solidRender[index] = (byte) (solid ? 1 : 0);
                cache.solidGenerations[index] = cache.generation;
                return solid;
            }
        }
        return level.getBlockState(pos).isSolidRender();
    }

    private static BlockState getNeighborState(BlockAndTintGetter level, BlockPos pos, CompileCache cache) {
        if (cache != null && cache.active && cache.stateCacheEnabled && cache.region == level) {
            int index = cache.indexOrMinusOne(pos);
            if (index >= 0) {
                if (cache.generations[index] == cache.generation) {
                    return cache.states[index];
                }
                BlockState state = level.getBlockState(pos);
                cache.states[index] = state;
                cache.generations[index] = cache.generation;
                return state;
            }
        }
        return level.getBlockState(pos);
    }

    private static Path backupPath() {
        return configPath.resolveSibling(configPath.getFileName() + ".bak");
    }

    private static void save() {
        if (configPath == null) {
            return;
        }

        Path temporaryPath = configPath.resolveSibling(configPath.getFileName() + ".tmp");
        Properties properties = new Properties();
        properties.setProperty(SECTION_CACHE_KEY, Boolean.toString(sectionRenderCacheEnabled));
        properties.setProperty(SIX_FACE_KEY, Boolean.toString(sixFaceBlockCheckEnabled));
        properties.setProperty(BLOCK_ENTITY_KEY, Boolean.toString(blockEntityCullingEnabled));
        properties.setProperty(MOB_KEY, Boolean.toString(mobOcclusionEnabled));

        try {
            Files.createDirectories(configPath.getParent());
            if (Files.exists(configPath)) {
                Files.copy(configPath, backupPath(), StandardCopyOption.REPLACE_EXISTING);
            }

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
            try {
                Files.deleteIfExists(temporaryPath);
            } catch (IOException ignored) {
                // A leftover temporary file is safe and will be replaced on the next save.
            }
        }
    }

    private static final class CompileCache {
        private final BlockState[] states = new BlockState[4096];
        private final int[] generations = new int[4096];
        private final byte[] solidRender = new byte[4096];
        private final int[] solidGenerations = new int[4096];
        private RenderSectionRegion region;
        private int minX;
        private int minY;
        private int minZ;
        private int generation;
        private boolean active;
        private boolean stateCacheEnabled;
        private boolean sixFaceEnabled;
        private final BlockPos.MutableBlockPos currentPos = new BlockPos.MutableBlockPos();
        private boolean hasCurrentPos;
        private boolean visibilityCheckDone;
        private boolean currentBlockFullyOccluded;

        private void begin(RenderSectionRegion region, SectionPos sectionPos,
                           boolean stateCacheEnabled, boolean sixFaceEnabled) {
            this.region = region;
            this.active = stateCacheEnabled || sixFaceEnabled;
            this.stateCacheEnabled = stateCacheEnabled;
            this.sixFaceEnabled = sixFaceEnabled;
            this.hasCurrentPos = false;
            this.visibilityCheckDone = false;
            if (!stateCacheEnabled) {
                return;
            }

            BlockPos origin = sectionPos.origin();
            minX = origin.getX();
            minY = origin.getY();
            minZ = origin.getZ();
            if (++generation == 0) {
                Arrays.fill(generations, 0);
                Arrays.fill(solidGenerations, 0);
                generation = 1;
            }
        }

        private void end() {
            active = false;
            stateCacheEnabled = false;
            sixFaceEnabled = false;
            region = null;
            hasCurrentPos = false;
            visibilityCheckDone = false;
        }

        private int indexOrMinusOne(BlockPos pos) {
            int x = pos.getX() - minX;
            int y = pos.getY() - minY;
            int z = pos.getZ() - minZ;
            if ((x | y | z) < 0 || x >= 16 || y >= 16 || z >= 16) {
                return -1;
            }
            return (y << 8) | (z << 4) | x;
        }
    }
}
