package com.example.pingmod.client;

import com.example.pingmod.mixin.SectionGraphStorageAccessor;
import com.example.pingmod.mixin.SectionToNodeMapAccessor;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.Arrays;

/**
 * Reuses progress from visibility rays during one SectionOcclusionGraph update.
 * The graph only grows during a runUpdates pass, so a blocked ray can safely
 * resume at its last tested section instead of walking the same path again.
 */
public final class SectionVisibilityRayCache {
    private static final double STEP_LENGTH = Math.ceil(Math.sqrt(3.0) * 16.0);
    private static final double NEAR_DISTANCE_SQUARED = 3600.0;
    private static final int THROUGH = -1;

    private static final ThreadLocal<RayState> STATE = ThreadLocal.withInitial(RayState::new);

    private SectionVisibilityRayCache() {
    }

    public static void begin(ViewArea viewArea, Object sectionToNodeMap, Vec3 camera, boolean smartCull) {
        STATE.get().begin(viewArea, sectionToNodeMap, camera, smartCull);
    }

    public static void end() {
        STATE.get().end();
    }

    public static double distanceSquared(Vector3d point, double cameraX, double cameraY, double cameraZ) {
        RayState state = STATE.get();
        if (!state.active) {
            return point.distanceSquared(cameraX, cameraY, cameraZ);
        }
        return state.distanceSquared(point, cameraX, cameraY, cameraZ);
    }

    private static final class RayState {
        private final Vector3d rayPosition = new Vector3d();
        private final Vector3d rayStep = new Vector3d();
        private final BlockPos.MutableBlockPos samplePosition = new BlockPos.MutableBlockPos();

        private int[] progress = new int[0];
        private int[] stamps = new int[0];
        private int stamp;

        private ViewArea viewArea;
        private Object sectionToNodeMap;
        private double cameraX;
        private double cameraY;
        private double cameraZ;
        private int minSectionX;
        private int minSectionY;
        private int minSectionZ;
        private int sizeX;
        private int sizeY;
        private int sizeZ;
        private boolean active;

        private void begin(ViewArea area, Object nodeMap, Vec3 camera, boolean smartCull) {
            this.active = false;
            this.viewArea = null;
            this.sectionToNodeMap = null;

            if (!smartCull || area == null || nodeMap == null) {
                return;
            }

            this.viewArea = area;
            this.sectionToNodeMap = nodeMap;
            this.cameraX = camera.x;
            this.cameraY = camera.y;
            this.cameraZ = camera.z;

            int radius = area.getViewDistance();
            this.minSectionX = (int) Math.floor(camera.x / 16.0) - radius - 2;
            this.minSectionY = area.minSectionY();
            this.minSectionZ = (int) Math.floor(camera.z / 16.0) - radius - 2;
            this.sizeX = this.sizeZ = 2 * radius + 6;
            this.sizeY = area.maxSectionY() - area.minSectionY() + 2;

            int required = this.sizeX * this.sizeY * this.sizeZ;
            if (this.stamps.length < required) {
                this.stamps = new int[required];
                this.progress = new int[required];
                this.stamp = 0;
            }

            if (++this.stamp == 0) {
                Arrays.fill(this.stamps, 0);
                this.stamp = 1;
            }
            this.active = true;
        }

        private void end() {
            this.active = false;
            this.viewArea = null;
            this.sectionToNodeMap = null;
        }

        private double distanceSquared(Vector3d point, double targetX, double targetY, double targetZ) {
            double startX = point.x;
            double startY = point.y;
            double startZ = point.z;
            int index = cacheIndex(startX, startY, startZ);
            int known = index >= 0 && this.stamps[index] == this.stamp
                ? this.progress[index] : 0;

            if (known == THROUGH) {
                return 0.0;
            }

            this.rayPosition.set(startX, startY, startZ);
            this.rayStep.set(targetX - startX, targetY - startY, targetZ - startZ)
                .normalize().mul(STEP_LENGTH);

            for (int i = 0; i < known; i++) {
                this.rayPosition.add(this.rayStep);
            }

            int steps = known;
            while (distanceSquared(this.rayPosition.x, this.rayPosition.y, this.rayPosition.z,
                targetX, targetY, targetZ) > NEAR_DISTANCE_SQUARED) {
                double previousX = this.rayPosition.x;
                double previousY = this.rayPosition.y;
                double previousZ = this.rayPosition.z;

                this.rayPosition.add(this.rayStep);
                if (this.rayPosition.y > this.viewArea.maxY() || this.rayPosition.y < this.viewArea.minY()) {
                    remember(index, THROUGH);
                    return 0.0;
                }

                int blockX = Mth.floor(this.rayPosition.x);
                int blockY = Mth.floor(this.rayPosition.y);
                int blockZ = Mth.floor(this.rayPosition.z);
                if (!isSectionReached(blockX, blockY, blockZ)) {
                    this.rayPosition.set(previousX, previousY, previousZ);
                    remember(index, steps);
                    point.set(this.rayPosition);
                    return point.distanceSquared(targetX, targetY, targetZ);
                }
                steps++;
            }

            remember(index, THROUGH);
            return 0.0;
        }

        private boolean isSectionReached(int blockX, int blockY, int blockZ) {
            SectionRenderDispatcher.RenderSection section =
                this.viewArea.getRenderSectionAt(this.samplePosition.set(blockX, blockY, blockZ));
            return section != null
                && ((SectionToNodeMapAccessor) this.sectionToNodeMap).pingmod$getNode(section) != null;
        }

        private int cacheIndex(double x, double y, double z) {
            int blockX = (int) x;
            int blockY = (int) y;
            int blockZ = (int) z;
            if (blockX != x || blockY != y || blockZ != z
                || ((blockX | blockY | blockZ) & 15) != 0) {
                return -1;
            }

            int sectionX = (blockX >> 4) - this.minSectionX;
            int sectionY = (blockY >> 4) - this.minSectionY;
            int sectionZ = (blockZ >> 4) - this.minSectionZ;
            if (sectionX < 0 || sectionX >= this.sizeX
                || sectionY < 0 || sectionY >= this.sizeY
                || sectionZ < 0 || sectionZ >= this.sizeZ) {
                return -1;
            }
            return (sectionY * this.sizeZ + sectionZ) * this.sizeX + sectionX;
        }

        private void remember(int index, int steps) {
            if (index >= 0) {
                this.progress[index] = steps;
                this.stamps[index] = this.stamp;
            }
        }

        private static double distanceSquared(double x, double y, double z,
                                              double targetX, double targetY, double targetZ) {
            double dx = x - targetX;
            double dy = y - targetY;
            double dz = z - targetZ;
            return dx * dx + dy * dy + dz * dz;
        }
    }
}
