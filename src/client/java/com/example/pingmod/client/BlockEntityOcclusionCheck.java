package com.example.pingmod.client;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.Level;

public final class BlockEntityOcclusionCheck {
    // This cache resets every tick; cap unusually dense single-tick scenes.
    private static final int MAX_CACHE_ENTRIES_PER_TICK = 512;
    private static final ThreadLocal<OcclusionCache> OCCLUSION_CACHE =
        ThreadLocal.withInitial(OcclusionCache::new);
    private static Level currentLevel;
    private static volatile long clientTick;

    private BlockEntityOcclusionCheck() {
    }

    /** Releases per-thread cache storage when a client world is unloaded. */
    public static void clearCache() {
        OCCLUSION_CACHE.remove();
        currentLevel = null;
        clientTick++;
    }

    /** Releases the calling thread's cache when the client world changes. */
    public static void updateContext(Level level) {
        // Release this thread's cached world and block entities on world changes,
        // including disconnects while the feature remains enabled.
        if (currentLevel != level) {
            OCCLUSION_CACHE.remove();
            currentLevel = level;
        }
        clientTick++;
    }

    public static boolean isFullyOccluded(BlockEntity blockEntity) {
        Level level = blockEntity.getLevel();
        BlockPos pos = blockEntity.getBlockPos();
        if (level == null || pos == null) {
            return false;
        }

        OcclusionCache cache = OCCLUSION_CACHE.get();
        cache.beginTick(level, clientTick);
        Boolean cached = cache.results.get(blockEntity);
        if (cached != null) {
            return cached;
        }

        boolean fullyOccluded = checkFullyOccluded(level, pos, cache.neighbor);
        // Keep existing hot entries when the cap is reached; clearing the whole map
        // would make a dense scene recompute every block entity on every frame.
        if (cache.results.size() < MAX_CACHE_ENTRIES_PER_TICK) {
            cache.results.put(blockEntity, fullyOccluded);
        }
        return fullyOccluded;
    }

    private static boolean checkFullyOccluded(Level level, BlockPos pos, BlockPos.MutableBlockPos neighbor) {
        neighbor.setWithOffset(pos, 0, 1, 0);
        if (!level.getBlockState(neighbor).isSolidRender()) {
            return false;
        }
        neighbor.setWithOffset(pos, 1, 0, 0);
        if (!level.getBlockState(neighbor).isSolidRender()) {
            return false;
        }
        neighbor.setWithOffset(pos, -1, 0, 0);
        if (!level.getBlockState(neighbor).isSolidRender()) {
            return false;
        }
        neighbor.setWithOffset(pos, 0, 0, 1);
        if (!level.getBlockState(neighbor).isSolidRender()) {
            return false;
        }
        neighbor.setWithOffset(pos, 0, 0, -1);
        if (!level.getBlockState(neighbor).isSolidRender()) {
            return false;
        }
        neighbor.setWithOffset(pos, 0, -1, 0);
        return level.getBlockState(neighbor).isSolidRender();
    }

    private static final class OcclusionCache {
        private final BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        private final Map<BlockEntity, Boolean> results = new IdentityHashMap<>();
        private Level level;
        private long tick = Long.MIN_VALUE;

        private void beginTick(Level level, long tick) {
            if (this.level != level || this.tick != tick) {
                if (!this.results.isEmpty()) this.results.clear();
                this.level = level;
                this.tick = tick;
            }
        }
    }
}
