package com.example.pingmod.client;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;

public final class CoveredBlockCheck {
    private static final ThreadLocal<BlockPos.MutableBlockPos> NEIGHBOR_POS =
        ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final ThreadLocal<CompileCache> COMPILE_CACHE = new ThreadLocal<>();

    private CoveredBlockCheck() {}

    public static void beginCompile(BlockAndTintGetter region, SectionPos sectionPos,
                                    boolean sectionCacheEnabled, boolean sixFaceEnabled) {
        if (!sectionCacheEnabled && !sixFaceEnabled) {
            endCompile();
            return;
        }
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null) {
            cache = new CompileCache();
            COMPILE_CACHE.set(cache);
        }
        cache.region = region;
        cache.reuseStates = sectionCacheEnabled;
        cache.cull = sixFaceEnabled;
        cache.index = -1;
        cache.rows.begin(sectionPos.minBlockX(), sectionPos.minBlockY(), sectionPos.minBlockZ(), sectionCacheEnabled);
    }

    public static void endCompile() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache != null) {
            cache.region = null;
            cache.index = -1;
        }
    }

    public static BlockState getCompileBlockState(BlockAndTintGetter region, BlockPos pos) {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null) return region.getBlockState(pos);
        cache.index = cache.region == region ? cache.rows.index(pos) : -1;
        if (cache.reuseStates && cache.index >= 0) {
            return cache.rows.state(region, pos, cache.index);
        }
        return region.getBlockState(pos);
    }

    public static boolean isCurrentBlockCovered() {
        CompileCache cache = COMPILE_CACHE.get();
        return cache != null && cache.cull && cache.index >= 0
            && cache.rows.enclosed(cache.region, cache.index);
    }

    // Direct check for callers outside a section build, also used as a test oracle.
    public static boolean isFullyOccluded(BlockAndTintGetter level, BlockPos pos) {
        BlockPos.MutableBlockPos neighbor = NEIGHBOR_POS.get();
        return level.getBlockState(neighbor.setWithOffset(pos, 0, 1, 0)).isSolidRender()
            && level.getBlockState(neighbor.setWithOffset(pos, 1, 0, 0)).isSolidRender()
            && level.getBlockState(neighbor.setWithOffset(pos, -1, 0, 0)).isSolidRender()
            && level.getBlockState(neighbor.setWithOffset(pos, 0, 0, 1)).isSolidRender()
            && level.getBlockState(neighbor.setWithOffset(pos, 0, 0, -1)).isSolidRender()
            && level.getBlockState(neighbor.setWithOffset(pos, 0, -1, 0)).isSolidRender();
    }

    private static final class CompileCache {
        private final SectionRows rows = new SectionRows();
        private BlockAndTintGetter region;
        private boolean reuseStates, cull;
        private int index = -1;
    }
}
