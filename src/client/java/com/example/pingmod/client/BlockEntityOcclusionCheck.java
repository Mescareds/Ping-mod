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
    private static volatile Level currentLevel;
    private static volatile long currentGameTime;

    private BlockEntityOcclusionCheck() {
    }

    /** Releases per-thread cache storage when a client world is unloaded. */
    public static void clearCache() {
        OCCLUSION_CACHE.remove();
        currentGameTime = 0L;
        currentLevel = null;
    }

    /** Publishes the current world tick once instead of querying it for every block entity. */
    public static void updateContext(Level level) {
        // Release this thread's cached world and block entities on world changes,
        // including disconnects while the feature remains enabled.
        if (currentLevel != level) {
            OCCLUSION_CACHE.remove();
        }
        currentGameTime = level == null ? 0L : level.getGameTime();
        currentLevel = level;
    }

    public static boolean isFullyOccluded(BlockEntity blockEntity) {
        Level level = blockEntity.getLevel();
        BlockPos pos = blockEntity.getBlockPos();
        if (level == null || pos == null) {
            return false;
        }

        OcclusionCache cache = OCCLUSION_CACHE.get();
        long gameTime = currentLevel == level ? currentGameTime : level.getGameTime();
        cache.beginTick(level, gameTime);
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
        private long gameTime = Long.MIN_VALUE;

        private void beginTick(Level level, long gameTime) {
            if (this.level != level || this.gameTime != gameTime) {
                this.results.clear();
                this.level = level;
                this.gameTime = gameTime;
            }
        }
    }
}
