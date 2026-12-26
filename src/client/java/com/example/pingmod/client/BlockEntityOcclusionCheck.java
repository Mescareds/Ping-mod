package com.example.pingmod.client;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.Level;

public final class BlockEntityOcclusionCheck {
    // This cache resets every tick; cap unusually dense single-tick scenes.
    private static final int MAX_CACHE_ENTRIES_PER_TICK = 512;
    // Only the client thread owns these references. Other threads render normally.
    private static Level currentLevel;
    private static OcclusionCache cache;

    private BlockEntityOcclusionCheck() {
    }

    public static void clearCache() {
        currentLevel = null;
        cache = null;
    }

    public static void updateContext(Level level) {
        if (currentLevel != level) {
            cache = null;
            currentLevel = level;
        } else if (cache != null && !cache.results.isEmpty()) {
            // Expire entries even when no block entities render in the next tick.
            cache.results.clear();
        }
    }

    public static boolean isFullyOccluded(BlockEntity blockEntity) {
        if (!Minecraft.getInstance().isSameThread()) return false;
        Level level = currentLevel;
        if (level == null || blockEntity.getLevel() != level || blockEntity.isRemoved()) return false;

        OcclusionCache active = cache;
        if (active == null) {
            active = new OcclusionCache();
            cache = active;
        }
        Boolean cached = active.results.get(blockEntity);
        if (cached != null) return cached;

        BlockPos pos = blockEntity.getBlockPos();
        if (pos == null) return false;
        boolean fullyOccluded = checkFullyOccluded(level, pos, active.neighbor);
        if (active.results.size() < MAX_CACHE_ENTRIES_PER_TICK) {
            active.results.put(blockEntity, fullyOccluded);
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
    }
}
