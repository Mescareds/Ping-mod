package com.example.pingmod.client;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class MobOcclusionCheck {
    private static final AtomicBoolean FAILED = new AtomicBoolean();
    private static final double[] EDGE_SAMPLE_POINTS = {0.05, 0.95};
    // Bound retained entity references in worlds with heavy entity churn.
    private static final int MAX_CACHE_ENTRIES = 1024;
    // Visible results fail open, so a longer lifetime safely reduces repeat raycasts.
    private static final long VISIBLE_CACHE_TICKS = 5;
    private static final long STATIONARY_CLIENT_TICKS = 3;
    private static final long CACHE_PRUNE_INTERVAL_TICKS = 20;
    private static final long CACHE_ENTRY_MAX_IDLE_TICKS = 100;
    private static final Map<Entity, CachedResult> OCCLUSION_CACHE = new IdentityHashMap<>();
    // Null while spectating, disconnected, disabled or after a check failure.
    private static Level cachedLevel;
    private static Vec3 cachedCamera;
    private static long clientTick;
    private static long lastPruneTick;
    private static final int MAX_CHECKS_PER_TICK = 24;
    private static int checksThisTick;
    private static final long CHECK_BUDGET_NANOS = 500_000L;
    private static long checkNanosThisTick;
    private static int adaptiveCheckLimit = MAX_CHECKS_PER_TICK;
    private static int cooldownTicks;

    private MobOcclusionCheck() {
    }

    public static boolean disableAfterFailure() {
        if (!FAILED.compareAndSet(false, true)) return false;
        clearCache();
        return true;
    }

    public static void onEntityUntracked(Entity entity) {
        // Only touch the render cache on its owning client thread.
        if (entity instanceof Mob && Minecraft.getInstance().isSameThread()) {
            OCCLUSION_CACHE.remove(entity);
        }
    }

    public static void clearCache() {
        cachedLevel = null;
        OCCLUSION_CACHE.clear();
        cachedCamera = null;
        clientTick = 0;
        lastPruneTick = 0;
        checksThisTick = 0;
        checkNanosThisTick = 0;
        adaptiveCheckLimit = MAX_CHECKS_PER_TICK;
        cooldownTicks = 0;
    }

    /** Updates shared world/tick context once, outside the per-entity render hot path. */
    public static void updateContext(Minecraft client) {
        if (FAILED.get()) return;
        Level level = client.level;
        if (client.player == null || client.player.isSpectator() || level == null) {
            if (cachedLevel != null) clearCache();
            return;
        }
        if (cachedLevel != level) {
            clearCache();
            cachedLevel = level;
        }

        // Server clock corrections must not stall cache expiry or the raycast budget.
        clientTick++;
        if (cooldownTicks > 0) {
            cooldownTicks--;
        } else if (checkNanosThisTick >= CHECK_BUDGET_NANOS) {
            adaptiveCheckLimit = Math.max(1, adaptiveCheckLimit / 2);
            if (adaptiveCheckLimit == 1) cooldownTicks = 4;
        } else if (checksThisTick > 0) {
            adaptiveCheckLimit = Math.min(MAX_CHECKS_PER_TICK, adaptiveCheckLimit + 1);
        }
        checksThisTick = 0;
        checkNanosThisTick = 0;

        if (OCCLUSION_CACHE.isEmpty()) return;
        long pruneInterval = OCCLUSION_CACHE.size() >= MAX_CACHE_ENTRIES ? 5 : CACHE_PRUNE_INTERVAL_TICKS;
        if (clientTick - lastPruneTick < pruneInterval) return;
        OCCLUSION_CACHE.entrySet().removeIf(entry -> entry.getKey().isRemoved()
            || clientTick - entry.getValue().lastAccessTick >= CACHE_ENTRY_MAX_IDLE_TICKS);
        lastPruneTick = clientTick;
    }

    public static boolean isFullyOccluded(Entity entity, double cameraX, double cameraY, double cameraZ) {
        // A renderer may ask from a worker. Never read the client map or raycast there.
        if (!(entity instanceof Mob mob)) return false;
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread()) return false;
        Level level = cachedLevel;
        if (level == null || client.level != level || mob.level() != level || mob.isRemoved()) return false;
        // An outline or leash can be visible even when the entire body is covered.
        if (client.shouldEntityAppearGlowing(mob) || mob.isLeashed()) return false;

        CachedResult cached = OCCLUSION_CACHE.get(entity);
        if (cached == null) {
            if (OCCLUSION_CACHE.size() >= MAX_CACHE_ENTRIES) return false;
            cached = new CachedResult();
            OCCLUSION_CACHE.put(entity, cached);
        }
        cached.lastAccessTick = clientTick;
        AABB bounds = mob.getBoundingBox();
        if (!bounds.equals(cached.observedBounds)) {
            cached.observedBounds = bounds;
            cached.nextCheckTick = clientTick + STATIONARY_CLIENT_TICKS;
            cached.hiddenFrom = null;
            return false;
        }

        if (clientTick < cached.nextCheckTick) {
            Vec3 camera = cached.hiddenFrom;
            if (camera == null) return false;
            if (camera.x == cameraX && camera.y == cameraY && camera.z == cameraZ) return true;
            // Once the camera moves, stay visible until next tick even if it moves back.
            cached.hiddenFrom = null;
            return false;
        }

        // Fail open when the shared tick budget is exhausted.
        // Never hide a mob using a result from an old camera position.
        if (cooldownTicks > 0 || checkNanosThisTick >= CHECK_BUDGET_NANOS
                || checksThisTick >= adaptiveCheckLimit) {
            return false;
        }
        boolean fullyOccluded = false;
        // Tiny bounds cannot safely use the fixed inward face offset.
        if (bounds.maxX - bounds.minX > 0.002
                && bounds.maxY - bounds.minY > 0.002
                && bounds.maxZ - bounds.minZ > 0.002
                && !bounds.contains(cameraX, cameraY, cameraZ)) {
            checksThisTick++;
            long start = System.nanoTime();
            Vec3 camera = cachedCamera;
            if (camera == null || camera.x != cameraX || camera.y != cameraY || camera.z != cameraZ) {
                camera = new Vec3(cameraX, cameraY, cameraZ);
                cachedCamera = camera;
            }
            fullyOccluded = checkFullyOccluded(mob, level, camera, bounds);
            checkNanosThisTick += System.nanoTime() - start;
        }
        cached.hiddenFrom = fullyOccluded ? cachedCamera : null;
        cached.nextCheckTick = clientTick + (fullyOccluded ? 1 : VISIBLE_CACHE_TICKS);
        return fullyOccluded;
    }

    private static boolean checkFullyOccluded(Mob mob, Level level, Vec3 camera, AABB bounds) {
        CollisionContext context = CollisionContext.of(mob);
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
            if (!isRayBlocked(level, context, camera, new Vec3(x, centerY, centerZ))) return false;
            for (double ySample : EDGE_SAMPLE_POINTS) {
                double yTarget = lerp(bounds.minY, bounds.maxY, ySample);
                for (double zSample : EDGE_SAMPLE_POINTS) {
                    if (!isRayBlocked(level, context, camera, new Vec3(
                        x,
                        yTarget,
                        lerp(bounds.minZ, bounds.maxZ, zSample)))) return false;
                }
            }
        } else if (absY >= absZ) {
            double y = dy < 0 ? bounds.minY + 0.001 : bounds.maxY - 0.001;
            if (!isRayBlocked(level, context, camera, new Vec3(centerX, y, centerZ))) return false;
            for (double xSample : EDGE_SAMPLE_POINTS) {
                double xTarget = lerp(bounds.minX, bounds.maxX, xSample);
                for (double zSample : EDGE_SAMPLE_POINTS) {
                    if (!isRayBlocked(level, context, camera, new Vec3(
                        xTarget, y,
                        lerp(bounds.minZ, bounds.maxZ, zSample)))) return false;
                }
            }
        } else {
            double z = dz < 0 ? bounds.minZ + 0.001 : bounds.maxZ - 0.001;
            if (!isRayBlocked(level, context, camera, new Vec3(centerX, centerY, z))) return false;
            for (double xSample : EDGE_SAMPLE_POINTS) {
                double xTarget = lerp(bounds.minX, bounds.maxX, xSample);
                for (double ySample : EDGE_SAMPLE_POINTS) {
                    if (!isRayBlocked(level, context, camera, new Vec3(
                        xTarget,
                        lerp(bounds.minY, bounds.maxY, ySample),
                        z))) return false;
                }
            }
        }

        return true;
    }

    private static boolean isRayBlocked(Level level, CollisionContext context, Vec3 start, Vec3 end) {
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
        private long lastAccessTick;
        private long nextCheckTick;
        private AABB observedBounds;
        private Vec3 hiddenFrom;
    }
}
