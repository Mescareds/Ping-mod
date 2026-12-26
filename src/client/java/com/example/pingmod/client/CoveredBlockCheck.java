package com.example.pingmod.client;

import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;

public final class CoveredBlockCheck {
    private static final ThreadLocal<CompileCache> COMPILE_CACHE = new ThreadLocal<>();

    private CoveredBlockCheck() {
    }

    public static void beginCompile(RenderSectionRegion region, SectionPos sectionPos) {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null) {
            cache = new CompileCache();
            COMPILE_CACHE.set(cache);
        }
        cache.begin(region, sectionPos);
    }

    public static void releaseCompileCache() {
        COMPILE_CACHE.remove();
    }

    public static void endCompile() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache != null) {
            cache.end();
        }
    }

    public static BlockState getCompileBlockState(RenderSectionRegion region, BlockPos pos) {
        BlockState state = region.getBlockState(pos);
        CompileCache cache = COMPILE_CACHE.get();
        if (cache != null) {
            // Vanilla SectionCompiler skips air before reaching the render-shape hook.
            cache.hasCurrentPos = cache.region == region;
            if (cache.hasCurrentPos) {
                cache.currentPos.set(pos.getX(), pos.getY(), pos.getZ());
            }
        }
        return state;
    }

    public static boolean isCurrentBlockCovered() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null || !cache.hasCurrentPos) {
            return false;
        }
        return cache.isCovered();
    }

    private static final class CompileCache {
        private final byte[] solidRender = new byte[4096];
        private RenderSectionRegion region;
        private int minX;
        private int minY;
        private int minZ;
        private final BlockPos.MutableBlockPos neighborPos = new BlockPos.MutableBlockPos();
        private final BlockPos.MutableBlockPos currentPos = new BlockPos.MutableBlockPos();
        private boolean hasCurrentPos;

        private boolean isCovered() {
            int x = currentPos.getX() - minX;
            int y = currentPos.getY() - minY;
            int z = currentPos.getZ() - minZ;
            if (((x | y | z) & ~15) != 0) {
                return false;
            }

            // X varies fastest, then Z, then Y. Read across section edges without caching.
            int index = (y << 8) | (z << 4) | x;
            return solid(y == 15 ? -1 : index + 256, 0, 1, 0)
                && solid(x == 15 ? -1 : index + 1, 1, 0, 0)
                && solid(x == 0 ? -1 : index - 1, -1, 0, 0)
                && solid(z == 15 ? -1 : index + 16, 0, 0, 1)
                && solid(z == 0 ? -1 : index - 16, 0, 0, -1)
                && solid(y == 0 ? -1 : index - 256, 0, -1, 0);
        }

        private boolean solid(int index, int dx, int dy, int dz) {
            if (index >= 0) {
                byte cached = solidRender[index];
                if (cached != 0) return cached == 2;
            }
            neighborPos.setWithOffset(currentPos, dx, dy, dz);
            boolean solid = region.getBlockState(neighborPos).isSolidRender();
            if (index >= 0) {
                solidRender[index] = (byte) (solid ? 2 : 1);
            }
            return solid;
        }

        private void begin(RenderSectionRegion region, SectionPos sectionPos) {
            this.region = region;
            this.hasCurrentPos = false;

            java.util.Arrays.fill(this.solidRender, (byte) 0);
            this.minX = sectionPos.minBlockX();
            this.minY = sectionPos.minBlockY();
            this.minZ = sectionPos.minBlockZ();
        }

        private void end() {
            this.hasCurrentPos = false;
            this.region = null;
        }
    }
}
