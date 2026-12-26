package com.example.pingmod.client;

import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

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

    public static void endCompile() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache != null) {
            cache.end();
        }
    }

    public static boolean isCovered(BlockPos pos) {
        CompileCache cache = COMPILE_CACHE.get();
        return cache != null && cache.region != null && cache.isCovered(pos);
    }

    private static final class CompileCache {
        private final byte[] solidRender = new byte[4096];
        private RenderSectionRegion region;
        private int minX;
        private int minY;
        private int minZ;
        private final BlockPos.MutableBlockPos neighborPos = new BlockPos.MutableBlockPos();

        private boolean isCovered(BlockPos currentPos) {
            int x = currentPos.getX() - minX;
            int y = currentPos.getY() - minY;
            int z = currentPos.getZ() - minZ;
            if (((x | y | z) & ~15) != 0) {
                return false;
            }

            // X varies fastest, then Z, then Y. Read across section edges without caching.
            int index = (y << 8) | (z << 4) | x;
            return solid(currentPos, y == 15 ? -1 : index + 256, 0, 1, 0)
                && solid(currentPos, x == 15 ? -1 : index + 1, 1, 0, 0)
                && solid(currentPos, x == 0 ? -1 : index - 1, -1, 0, 0)
                && solid(currentPos, z == 15 ? -1 : index + 16, 0, 0, 1)
                && solid(currentPos, z == 0 ? -1 : index - 16, 0, 0, -1)
                && solid(currentPos, y == 0 ? -1 : index - 256, 0, -1, 0);
        }

        private boolean solid(BlockPos currentPos, int index, int dx, int dy, int dz) {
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

            java.util.Arrays.fill(this.solidRender, (byte) 0);
            this.minX = sectionPos.minBlockX();
            this.minY = sectionPos.minBlockY();
            this.minZ = sectionPos.minBlockZ();
        }

        private void end() {
            this.region = null;
        }
    }
}
