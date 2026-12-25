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
    private static Level cachedLevel;
    private static long cachedGameTime = Long.MIN_VALUE;
    private static long clientTick;
    private static long lastPruneGameTime = Long.MIN_VALUE;
    private static final int MAX_CHECKS_PER_TICK = 24;
    private static int checksThisTick;
    private static final long CHECK_BUDGET_NANOS = 500_000L;
    private static long checkNanosThisTick;
    private static int adaptiveCheckLimit = MAX_CHECKS_PER_TICK;
    private static int cooldownTicks;

    private MobOcclusionCheck() {
    }

    public static boolean hasFailed() {
        return FAILED.get();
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
        OCCLUSION_CACHE.clear();
        cachedLevel = null;
        cachedGameTime = Long.MIN_VALUE;
        lastPruneGameTime = Long.MIN_VALUE;
        checksThisTick = 0;
        checkNanosThisTick = 0;
        adaptiveCheckLimit = MAX_CHECKS_PER_TICK;
        cooldownTicks = 0;
    }

    /** Updates shared world/tick context once, outside the per-entity render hot path. */
    public static void updateContext(Minecraft client) {
        if (hasFailed()) return;
        Level level = client.level;
        if (client.player == null || client.player.isSpectator() || level == null) {
            if (cachedLevel != null) clearCache();
            return;
        }
        long gameTime = level.getGameTime();
        if (cachedLevel != level || (cachedGameTime != Long.MIN_VALUE && gameTime < cachedGameTime)) {
            clearCache();
            cachedLevel = level;
        }
        if (cachedGameTime != gameTime) {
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
        }
        cachedGameTime = gameTime;
        clientTick++;

        if (OCCLUSION_CACHE.isEmpty()) return;
        long pruneInterval = OCCLUSION_CACHE.size() >= MAX_CACHE_ENTRIES ? 5 : CACHE_PRUNE_INTERVAL_TICKS;
        if (lastPruneGameTime != Long.MIN_VALUE && gameTime - lastPruneGameTime < pruneInterval) return;
        OCCLUSION_CACHE.entrySet().removeIf(entry -> {
            CachedResult result = entry.getValue();
            if (entry.getKey().isRemoved()
                    || gameTime - result.lastAccessGameTime > CACHE_ENTRY_MAX_IDLE_TICKS) {
                return true;
            }
            return false;
        });
        lastPruneGameTime = gameTime;
    }

    public static boolean isFullyOccluded(Entity entity, double cameraX, double cameraY, double cameraZ) {
        Level level = cachedLevel;
        if (!(entity instanceof Mob mob) || level == null || mob.level() != level || mob.isRemoved()) return false;

        CachedResult cached = OCCLUSION_CACHE.get(entity);
        AABB bounds = mob.getBoundingBox();
        if (cached == null) {
            if (OCCLUSION_CACHE.size() >= MAX_CACHE_ENTRIES) return false;
            cached = new CachedResult();
            OCCLUSION_CACHE.put(entity, cached);
        }
        cached.lastAccessGameTime = cachedGameTime;
        if (cached.observedBounds == null || !bounds.equals(cached.observedBounds)) {
            cached.observedBounds = bounds;
            cached.lastMovementTick = clientTick;
            cached.needsFreshCheck = true;
            cached.fullyOccluded = false;
        }
        if (clientTick - cached.lastMovementTick < STATIONARY_CLIENT_TICKS) return false;

        if (!cached.needsFreshCheck) {
            long age = cachedGameTime - cached.checkedGameTime;
            // Stale visible results can only cause extra rendering.
            if (!cached.fullyOccluded && age < VISIBLE_CACHE_TICKS) {
                cached.lastAccessGameTime = cachedGameTime;
                return false;
            }
            // At most one full check per mob per tick; invalid hidden results render normally.
            if (age == 0) {
                cached.lastAccessGameTime = cachedGameTime;
                if (cached.checkedClientTick == clientTick
                        && cached.matchesCamera(cameraX, cameraY, cameraZ)) {
                    return true;
                }
                // Do not resurrect an invalidated hidden result later in this tick.
                cached.fullyOccluded = false;
                return false;
            }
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
            fullyOccluded = checkFullyOccluded(mob, level, new Vec3(cameraX, cameraY, cameraZ), bounds,
                    start + (CHECK_BUDGET_NANOS - checkNanosThisTick));
            checkNanosThisTick += System.nanoTime() - start;
        }
        cached.needsFreshCheck = false;
        cached.update(cachedGameTime, clientTick, fullyOccluded, cameraX, cameraY, cameraZ);
        return fullyOccluded;
    }

    private static boolean checkFullyOccluded(Mob mob, Level level, Vec3 camera, AABB bounds, long deadline) {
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
            if (System.nanoTime() - deadline >= 0 || !isRayBlocked(level, context, camera, new Vec3(x, centerY, centerZ))) return false;
            for (double ySample : EDGE_SAMPLE_POINTS) {
                double yTarget = lerp(bounds.minY, bounds.maxY, ySample);
                for (double zSample : EDGE_SAMPLE_POINTS) {
                    if (System.nanoTime() - deadline >= 0 || !isRayBlocked(level, context, camera, new Vec3(
                        x,
                        yTarget,
                        lerp(bounds.minZ, bounds.maxZ, zSample)))) return false;
                }
            }
        } else if (absY >= absZ) {
            double y = dy < 0 ? bounds.minY + 0.001 : bounds.maxY - 0.001;
            if (System.nanoTime() - deadline >= 0 || !isRayBlocked(level, context, camera, new Vec3(centerX, y, centerZ))) return false;
            for (double xSample : EDGE_SAMPLE_POINTS) {
                double xTarget = lerp(bounds.minX, bounds.maxX, xSample);
                for (double zSample : EDGE_SAMPLE_POINTS) {
                    if (System.nanoTime() - deadline >= 0 || !isRayBlocked(level, context, camera, new Vec3(
                        xTarget, y,
                        lerp(bounds.minZ, bounds.maxZ, zSample)))) return false;
                }
            }
        } else {
            double z = dz < 0 ? bounds.minZ + 0.001 : bounds.maxZ - 0.001;
            if (System.nanoTime() - deadline >= 0 || !isRayBlocked(level, context, camera, new Vec3(centerX, centerY, z))) return false;
            for (double xSample : EDGE_SAMPLE_POINTS) {
                double xTarget = lerp(bounds.minX, bounds.maxX, xSample);
                for (double ySample : EDGE_SAMPLE_POINTS) {
                    if (System.nanoTime() - deadline >= 0 || !isRayBlocked(level, context, camera, new Vec3(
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
        private long lastAccessGameTime;
        private long checkedGameTime;
        private long checkedClientTick;
        private boolean fullyOccluded;

        private double cameraX, cameraY, cameraZ;
        private AABB observedBounds;
        private long lastMovementTick;
        private boolean needsFreshCheck;

        private void update(long gameTime, long clientTick, boolean fullyOccluded, double cameraX, double cameraY, double cameraZ) {
            this.lastAccessGameTime = gameTime;
            this.checkedGameTime = gameTime;
            this.checkedClientTick = clientTick;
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
