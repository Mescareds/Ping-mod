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
    private static final long CACHE_PRUNE_INTERVAL_TICKS = 20;
    private static final long CACHE_ENTRY_MAX_IDLE_TICKS = 100;
    private static final Map<Entity, CachedResult> OCCLUSION_CACHE = new IdentityHashMap<>();
    private static Level cachedLevel;
    private static long cachedGameTime = Long.MIN_VALUE;
    private static long lastPruneGameTime = Long.MIN_VALUE;
    private static boolean playerAvailable;
    private static final MobCheckBudget BUDGET = new MobCheckBudget();
    private static Vec3 camera;

    private MobOcclusionCheck() {
    }

    public static void clearCache() {
        OCCLUSION_CACHE.clear();
        cachedLevel = null;
        cachedGameTime = Long.MIN_VALUE;
        lastPruneGameTime = Long.MIN_VALUE;
        playerAvailable = false;
        BUDGET.reset();
        camera = null;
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
        if (cachedLevel != level || gameTime < cachedGameTime) {
            clearCache();
            cachedLevel = level;
        }
        if (cachedGameTime != gameTime) {
            BUDGET.reset();
        }
        cachedGameTime = gameTime;
        playerAvailable = true;

        if (lastPruneGameTime == Long.MIN_VALUE || gameTime - lastPruneGameTime >= CACHE_PRUNE_INTERVAL_TICKS) {
            // Rays only test blocks. Despawning one mob cannot expose another.
            OCCLUSION_CACHE.keySet().removeIf(entity -> entity.isRemoved()
                || cachedGameTime - OCCLUSION_CACHE.get(entity).lastAccessGameTime > CACHE_ENTRY_MAX_IDLE_TICKS);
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

        CachedResult cached = OCCLUSION_CACHE.get(entity);
        AABB bounds = mob.getBoundingBox();
        if (cached != null && cached.bounds == bounds && cached.matchesCamera(cameraX, cameraY, cameraZ)
                && (!cached.fullyOccluded || cached.checkedTick == cachedGameTime)) {
            cached.lastAccessGameTime = cachedGameTime;
            return cached.fullyOccluded;
        }

        if (cached == null && OCCLUSION_CACHE.size() >= MAX_CACHE_ENTRIES) {
            return false;
        }

        // Fail open when the shared tick budget is exhausted.
        // Never hide a mob using a result from an old camera position.
        if (!BUDGET.available()) return false;
        long start = System.nanoTime();
        boolean fullyOccluded;
        try {
            if (camera == null || camera.x != cameraX || camera.y != cameraY || camera.z != cameraZ) {
                camera = new Vec3(cameraX, cameraY, cameraZ);
            }
            fullyOccluded = checkFullyOccluded(mob, level, camera, bounds);
        } finally {
            BUDGET.record(System.nanoTime() - start);
        }
        if (cached == null) {
            cached = new CachedResult();
            OCCLUSION_CACHE.put(entity, cached);
        }
        cached.update(cachedGameTime, fullyOccluded, cameraX, cameraY, cameraZ);
        cached.bounds = bounds;
        return fullyOccluded;
    }

    private static boolean checkFullyOccluded(Mob mob, Level level, Vec3 camera, AABB bounds) {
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
        private AABB bounds;
        private long checkedTick;
        private long lastAccessGameTime;
        private boolean fullyOccluded;

        private double cameraX, cameraY, cameraZ;

        private void update(long gameTime, boolean fullyOccluded, double cameraX, double cameraY, double cameraZ) {
            this.lastAccessGameTime = gameTime;
            this.checkedTick = gameTime;
            this.fullyOccluded = fullyOccluded;
            this.cameraX = cameraX;
            this.cameraY = cameraY;
            this.cameraZ = cameraZ;
        }

        private boolean matchesCamera(double x, double y, double z) {
            return cameraX == x && cameraY == y && cameraZ == z;
        }
    }
}
