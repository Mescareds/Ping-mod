package com.example.pingmod.client;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCopy;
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
        if (cache == null || cache.active) {
            CompileCache parent = cache;
            cache = new CompileCache();
            cache.parent = parent;
            COMPILE_CACHE.set(cache);
        }
        cache.begin(region, sectionPos, sectionCacheEnabled, sixFaceEnabled);
    }

    public static void endCompile() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache != null) {
            cache.end();
            if (cache.parent != null) COMPILE_CACHE.set(cache.parent);
        }
    }

    public static BlockState getCompileBlockState(RenderSectionRegion region, BlockPos pos) {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null) {
            return region.getBlockState(pos);
        }
        if (cache.active && cache.region == region && cache.sixFaceEnabled) {
            cache.currentPos.set(pos.getX(), pos.getY(), pos.getZ());
            cache.hasCurrentPos = true;
            cache.visibilityCheckDone = false;
        }


        return region.getBlockState(pos);
    }

    /** Shared by the compiler, model neighbors and fluid reads for this snapshot only. */
    public static BlockState readSection(RenderSectionRegion region, SectionCopy copy, BlockPos pos) {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null || cache.region != region || !cache.stateCacheEnabled) {
            return copy.getBlockState(pos);
        }
        int index = cache.indexOrMinusOne(pos);
        if (index < 0) return copy.getBlockState(pos);
        BlockState state = cache.states[index];
        if (state == null) cache.states[index] = state = copy.getBlockState(pos);
        return state;
    }

    public static boolean isCurrentBlockCovered() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null || !cache.active || !cache.sixFaceEnabled
                || !cache.hasCurrentPos || cache.region == null) {
            return false;
        }
        if (!cache.visibilityCheckDone) {
            cache.currentBlockFullyOccluded = checkFullyOccluded(cache.region, cache.currentPos, cache);
            cache.visibilityCheckDone = true;
        }
        return cache.currentBlockFullyOccluded;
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
        if (cache != null && cache.active && cache.sixFaceEnabled && cache.region == level) {
            int index = cache.indexOrMinusOne(pos);
            if (index >= 0) {
                byte cached = cache.solidRender[index];
                if (cached != 0) {
                    return cached == 2;
                }
                BlockState state = level.getBlockState(pos);
                boolean solid = state.isSolidRender();
                cache.solidRender[index] = (byte) (solid ? 2 : 1);
                return solid;
            }
        }
        return level.getBlockState(pos).isSolidRender();
    }

    private static final class CompileCache {
        private BlockState[] states;
        private CompileCache parent;
        private byte[] solidRender;
        private RenderSectionRegion region;
        private int minX;
        private int minY;
        private int minZ;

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
            if (stateCacheEnabled && this.states == null) this.states = new BlockState[4096];

            if (sixFaceEnabled) {
                if (this.solidRender == null) {
                    this.solidRender = new byte[4096];
                } else {
                    java.util.Arrays.fill(this.solidRender, (byte) 0);
                }
            } else {
                this.solidRender = null;
            }

            this.minX = sectionPos.minBlockX();
            this.minY = sectionPos.minBlockY();
            this.minZ = sectionPos.minBlockZ();
        }

        private void end() {
            // Release snapshot references on success, cancellation and failure.
            if (this.stateCacheEnabled) java.util.Arrays.fill(this.states, null);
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
