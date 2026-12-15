package com.example.pingmod.client;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class MobOcclusionCheck {
    private static final double[] EDGE_SAMPLE_POINTS = {0.15, 0.85};
    // Bound retained entity references in worlds with heavy entity churn.
    private static final int MAX_CACHE_ENTRIES = 2048;
    private static final long MAX_RESULT_AGE_TICKS = 8;
    private static final int REFRESH_SLOT_MASK = (int) MAX_RESULT_AGE_TICKS - 1;
    private static final long CACHE_PRUNE_INTERVAL_TICKS = 20;
    private static final long CACHE_ENTRY_MAX_IDLE_TICKS = 100;
    private static final Map<Entity, CachedResult> OCCLUSION_CACHE = new IdentityHashMap<>();
    private static Level cachedLevel;
    private static long cachedGameTime = Long.MIN_VALUE;
    private static long lastPruneGameTime = Long.MIN_VALUE;
    private static boolean playerAvailable;

    private MobOcclusionCheck() {
    }

    public static void clearCache() {
        OCCLUSION_CACHE.clear();
        cachedLevel = null;
        cachedGameTime = Long.MIN_VALUE;
        lastPruneGameTime = Long.MIN_VALUE;
        playerAvailable = false;
    }

    /** Updates shared world/tick context once, outside the per-entity render hot path. */
    public static void updateContext(Minecraft client) {
        Level level = client.level;
        if (client.player == null || level == null) {
            if (playerAvailable || cachedLevel != null) {
                clearCache();
            }
            return;
        }
        long gameTime = level.getGameTime();
        if (cachedLevel != level || (cachedGameTime != Long.MIN_VALUE && gameTime < cachedGameTime)) {
            OCCLUSION_CACHE.clear();
            cachedLevel = level;
            lastPruneGameTime = Long.MIN_VALUE;
        }
        cachedGameTime = gameTime;
        playerAvailable = true;

        if (lastPruneGameTime == Long.MIN_VALUE || gameTime - lastPruneGameTime >= CACHE_PRUNE_INTERVAL_TICKS) {
            OCCLUSION_CACHE.entrySet().removeIf(entry ->
                gameTime - entry.getValue().lastAccessGameTime > CACHE_ENTRY_MAX_IDLE_TICKS);
            lastPruneGameTime = gameTime;
        }
    }

    public static boolean isFullyOccluded(Entity entity, double cameraX, double cameraY, double cameraZ) {
        if (!(entity instanceof Mob mob)) {
            return false;
        }

        Level level = cachedLevel;
        if (!playerAvailable || level == null || mob.level() != level) {
            return false;
        }

        long gameTime = cachedGameTime;
        CachedResult cached = OCCLUSION_CACHE.get(entity);
        if (cached != null) {
            cached.lastAccessGameTime = gameTime;
        }
        if (cached != null && cached.fullyOccluded
            && cached.needsMovementRefresh(mob.getBoundingBox(), cameraX, cameraY, cameraZ)) {
            // A previously hidden mob becomes visible immediately when either it or
            // the camera moves; wait for its staggered slot before raycasting again.
            int movementRefreshSlot = (int) gameTime & REFRESH_SLOT_MASK;
            if ((entity.getId() & REFRESH_SLOT_MASK) != movementRefreshSlot) {
                return false;
            }
        }
        if (cached != null && !cached.needsRefresh(gameTime)
            && !cached.needsMovementRefresh(mob.getBoundingBox(), cameraX, cameraY, cameraZ)) {
            return cached.fullyOccluded;
        }

        // Spread expensive visibility refreshes across ticks instead of raycasting
        // every mob on the same frame when their eight-tick caches expire together.
        int refreshSlot = (int) gameTime & REFRESH_SLOT_MASK;
        if ((entity.getId() & REFRESH_SLOT_MASK) != refreshSlot) {
            return cached != null && cached.fullyOccluded
                && !cached.needsMovementRefresh(mob.getBoundingBox(), cameraX, cameraY, cameraZ);
        }

        // When full, preserve existing hot entries and fail open for new entities.
        // Clearing the map here caused a burst of fresh raycasts across the next frames.
        if (cached == null && OCCLUSION_CACHE.size() >= MAX_CACHE_ENTRIES) {
            return false;
        }

        boolean fullyOccluded = checkFullyOccluded(mob, level, new Vec3(cameraX, cameraY, cameraZ));
        if (cached == null) {
            cached = new CachedResult();
            OCCLUSION_CACHE.put(entity, cached);
        }
        cached.update(mob.getBoundingBox(), cameraX, cameraY, cameraZ, gameTime, fullyOccluded);
        return fullyOccluded;
    }

    private static boolean checkFullyOccluded(Mob mob, Level level, Vec3 camera) {
        AABB bounds = mob.getBoundingBox();
        if (bounds.contains(camera)) {
            return false;
        }

        double centerX = (bounds.minX + bounds.maxX) * 0.5;
        double centerY = (bounds.minY + bounds.maxY) * 0.5;
        double centerZ = (bounds.minZ + bounds.maxZ) * 0.5;
        double dx = camera.x - centerX;
        double dy = camera.y - centerY;
        double dz = camera.z - centerZ;
        double absX = Math.abs(dx);
        double absY = Math.abs(dy);
        double absZ = Math.abs(dz);

        if (absX >= absY && absX >= absZ) {
            double x = dx < 0 ? bounds.minX + 0.001 : bounds.maxX - 0.001;
            if (!isRayBlocked(level, mob, camera,
                new Vec3(x, (bounds.minY + bounds.maxY) * 0.5, (bounds.minZ + bounds.maxZ) * 0.5))) {
                return false;
            }
            for (double ySample : EDGE_SAMPLE_POINTS) {
                for (double zSample : EDGE_SAMPLE_POINTS) {
                    Vec3 target = new Vec3(x, lerp(bounds.minY, bounds.maxY, ySample), lerp(bounds.minZ, bounds.maxZ, zSample));
                    if (!isRayBlocked(level, mob, camera, target)) {
                        return false;
                    }
                }
            }
        } else if (absY >= absZ) {
            double y = dy < 0 ? bounds.minY + 0.001 : bounds.maxY - 0.001;
            if (!isRayBlocked(level, mob, camera,
                new Vec3((bounds.minX + bounds.maxX) * 0.5, y, (bounds.minZ + bounds.maxZ) * 0.5))) {
                return false;
            }
            for (double xSample : EDGE_SAMPLE_POINTS) {
                for (double zSample : EDGE_SAMPLE_POINTS) {
                    Vec3 target = new Vec3(lerp(bounds.minX, bounds.maxX, xSample), y, lerp(bounds.minZ, bounds.maxZ, zSample));
                    if (!isRayBlocked(level, mob, camera, target)) {
                        return false;
                    }
                }
            }
        } else {
            double z = dz < 0 ? bounds.minZ + 0.001 : bounds.maxZ - 0.001;
            if (!isRayBlocked(level, mob, camera,
                new Vec3((bounds.minX + bounds.maxX) * 0.5, (bounds.minY + bounds.maxY) * 0.5, z))) {
                return false;
            }
            for (double xSample : EDGE_SAMPLE_POINTS) {
                for (double ySample : EDGE_SAMPLE_POINTS) {
                    Vec3 target = new Vec3(lerp(bounds.minX, bounds.maxX, xSample), lerp(bounds.minY, bounds.maxY, ySample), z);
                    if (!isRayBlocked(level, mob, camera, target)) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    private static boolean isRayBlocked(Level level, Entity context, Vec3 start, Vec3 end) {
        BlockHitResult hit = level.clip(new ClipContext(
            start,
            end,
            ClipContext.Block.VISUAL,
            ClipContext.Fluid.NONE,
            context
        ));
        return hit.getType() != HitResult.Type.MISS && level.getBlockState(hit.getBlockPos()).isSolidRender();
    }

    private static double lerp(double min, double max, double amount) {
        return min + (max - min) * amount;
    }

    private static final class CachedResult {
        private double centerX, centerY, centerZ, width, height, depth;
        private double cameraX, cameraY, cameraZ;
        private long checkedGameTime;
        private long lastAccessGameTime;
        private boolean fullyOccluded;

        private boolean needsRefresh(long gameTime) {
            return gameTime - checkedGameTime >= MAX_RESULT_AGE_TICKS;
        }

        private boolean needsMovementRefresh(AABB bounds, double cameraX, double cameraY, double cameraZ) {
            double dx = (bounds.minX + bounds.maxX) * 0.5 - centerX;
            double dy = (bounds.minY + bounds.maxY) * 0.5 - centerY;
            double dz = (bounds.minZ + bounds.maxZ) * 0.5 - centerZ;
            if (dx * dx + dy * dy + dz * dz >= 0.0625) return true;
            if (Math.abs((bounds.maxX - bounds.minX) - width) > 0.001
                || Math.abs((bounds.maxY - bounds.minY) - height) > 0.001
                || Math.abs((bounds.maxZ - bounds.minZ) - depth) > 0.001) return true;
            double cx = cameraX - this.cameraX, cy = cameraY - this.cameraY, cz = cameraZ - this.cameraZ;
            return cx * cx + cy * cy + cz * cz >= 0.0625;
        }

        private void update(AABB bounds, double cameraX, double cameraY, double cameraZ,
                            long gameTime, boolean fullyOccluded) {
            centerX = (bounds.minX + bounds.maxX) * 0.5;
            centerY = (bounds.minY + bounds.maxY) * 0.5;
            centerZ = (bounds.minZ + bounds.maxZ) * 0.5;
            width = bounds.maxX - bounds.minX;
            height = bounds.maxY - bounds.minY;
            depth = bounds.maxZ - bounds.minZ;
            this.cameraX = cameraX;
            this.cameraY = cameraY;
            this.cameraZ = cameraZ;
            checkedGameTime = gameTime;
            lastAccessGameTime = gameTime;
            this.fullyOccluded = fullyOccluded;
        }
    }
}
