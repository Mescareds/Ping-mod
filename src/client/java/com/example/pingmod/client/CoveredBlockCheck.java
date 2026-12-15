package com.example.pingmod.client;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;

public final class CoveredBlockCheck {
    private static final ThreadLocal<BlockPos.MutableBlockPos> NEIGHBOR_POS =
        ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final ThreadLocal<CompileCache> COMPILE_CACHE = new ThreadLocal<>();

    private CoveredBlockCheck() {
    }

    public static void beginCompile(RenderSectionRegion region, SectionPos sectionPos,
                                    boolean sectionCacheEnabled, boolean sixFaceEnabled) {
        CompileCache cache = COMPILE_CACHE.get();
        if (!sectionCacheEnabled && !sixFaceEnabled) {
            COMPILE_CACHE.remove();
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

    private static final class CompileCache {
        private BlockState[] states;
        private int[] generations;
        private byte[] solidRender;
        private int[] solidGenerations;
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
                // Six-face checks do not use the section state cache. Release its
                // large per-worker arrays instead of retaining unused memory.
                this.states = null;
                this.generations = null;
                this.solidRender = null;
                this.solidGenerations = null;
                this.generation = 0;
                return;
            }

            if (this.states == null) {
                this.states = new BlockState[4096];
                this.generations = new int[4096];
                this.solidRender = new byte[4096];
                this.solidGenerations = new int[4096];
            }

            BlockPos origin = sectionPos.origin();
            this.minX = origin.getX();
            this.minY = origin.getY();
            this.minZ = origin.getZ();
            if (++this.generation == 0) {
                java.util.Arrays.fill(this.generations, 0);
                java.util.Arrays.fill(this.solidGenerations, 0);
                this.generation = 1;
            }
        }

        private void end() {
            this.active = false;
            this.stateCacheEnabled = false;
            this.sixFaceEnabled = false;
            this.hasCurrentPos = false;
            this.region = null;
        }

        private int indexOrMinusOne(BlockPos pos) {
            int x = pos.getX() - this.minX;
            int y = pos.getY() - this.minY;
            int z = pos.getZ() - this.minZ;
            if ((x | y | z) < 0 || x >= 16 || y >= 16 || z >= 16) {
                return -1;
            }
            return (y << 8) | (z << 4) | x;
        }
    }
}
