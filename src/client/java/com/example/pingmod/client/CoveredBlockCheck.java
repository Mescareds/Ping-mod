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
        if (!sixFaceEnabled) {
            COMPILE_CACHE.remove();
            return;
        }
        if (cache == null) {
            cache = new CompileCache();
            COMPILE_CACHE.set(cache);
        }
        cache.begin(region, sectionPos);
    }

    public static void releaseCompileCache() {
        COMPILE_CACHE.remove();
        NEIGHBOR_POS.remove();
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
        if (cache.active) {
            cache.currentPos.set(pos.getX(), pos.getY(), pos.getZ());
            cache.hasCurrentPos = true;
            cache.visibilityCheckDone = false;
        }


        return region.getBlockState(pos);
    }

    public static boolean isCurrentBlockCovered() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null || !cache.active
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
        if (cache != null && cache.active && cache.region == level) {
            int index = cache.indexOrMinusOne(pos);
            if (index >= 0) {
                int x = index & 15;
                int z = (index >> 4) & 15;
                int y = index >> 8;
                if (x > 0 && x < 15 && y > 0 && y < 15 && z > 0 && z < 15) {
                    return isIndexedNeighborSolid(level, pos, cache, index + 256, 0, 1, 0)
                        && isIndexedNeighborSolid(level, pos, cache, index + 1, 1, 0, 0)
                        && isIndexedNeighborSolid(level, pos, cache, index - 1, -1, 0, 0)
                        && isIndexedNeighborSolid(level, pos, cache, index + 16, 0, 0, 1)
                        && isIndexedNeighborSolid(level, pos, cache, index - 16, 0, 0, -1)
                        && isIndexedNeighborSolid(level, pos, cache, index - 256, 0, -1, 0);
                }
            }
        }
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

    private static boolean isIndexedNeighborSolid(BlockAndTintGetter level, BlockPos pos,
                                                   CompileCache cache, int index, int dx, int dy, int dz) {
        byte cached = cache.solidRender[index];
        if (cached != 0) return cached == 2;
        BlockPos.MutableBlockPos neighbor = NEIGHBOR_POS.get();
        neighbor.setWithOffset(pos, dx, dy, dz);
        boolean solid = level.getBlockState(neighbor).isSolidRender();
        cache.solidRender[index] = (byte) (solid ? 2 : 1);
        return solid;
    }

    private static boolean isNeighborSolidRender(BlockAndTintGetter level, BlockPos pos, CompileCache cache) {
        if (cache != null && cache.active && cache.region == level) {
            int index = cache.indexOrMinusOne(pos);
            if (index >= 0) {
                byte cached = cache.solidRender[index];
                if (cached != 0) {
                    return cached == 2;
                }
                boolean solid = level.getBlockState(pos).isSolidRender();
                cache.solidRender[index] = (byte) (solid ? 2 : 1);
                return solid;
            }
        }
        return level.getBlockState(pos).isSolidRender();
    }

    private static final class CompileCache {
        private byte[] solidRender;
        private RenderSectionRegion region;
        private int minX;
        private int minY;
        private int minZ;
        private boolean active;
        private final BlockPos.MutableBlockPos currentPos = new BlockPos.MutableBlockPos();
        private boolean hasCurrentPos;
        private boolean visibilityCheckDone;
        private boolean currentBlockFullyOccluded;

        private void begin(RenderSectionRegion region, SectionPos sectionPos) {
            this.region = region;
            this.active = true;
            this.hasCurrentPos = false;
            this.visibilityCheckDone = false;
            if (this.solidRender == null) {
                this.solidRender = new byte[4096];
            } else {
                java.util.Arrays.fill(this.solidRender, (byte) 0);
            }

            BlockPos origin = sectionPos.origin();
            this.minX = origin.getX();
            this.minY = origin.getY();
            this.minZ = origin.getZ();

        }

        private void end() {
            this.active = false;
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
