package com.example.pingmod.mixin;

import com.example.pingmod.worldgen.CarveYCache;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.CarverOutput;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Avoids recalculating the same normalized Y coordinate for every X/Z
 * column in an ellipsoid. The original traversal order and exact division
 * expression are preserved so carving callbacks receive identical values
 * in the same order.
 */
@Mixin(WorldCarver.class)
public interface WorldCarverMixin {
    /**
     * @author Ping Mod
     * @reason Reuse the exact Y-normalization results across X/Z columns.
     */
    @Overwrite
    static void carveEllipsoid(
            final ChunkPos chunkPos,
            final double x,
            final double y,
            final double z,
            final double horizontalRadius,
            final double verticalRadius,
            final CarverOutput output,
            final WorldCarver.CarveSkipChecker skipChecker
    ) {
        double centerX = chunkPos.getMiddleBlockX();
        double centerZ = chunkPos.getMiddleBlockZ();
        double maxDelta = 16.0 + horizontalRadius * 2.0;
        if (!(Math.abs(x - centerX) > maxDelta) && !(Math.abs(z - centerZ) > maxDelta)) {
            int chunkMinX = chunkPos.getMinBlockX();
            int chunkMinZ = chunkPos.getMinBlockZ();
            int minXIndex = Math.max(Mth.floor(x - horizontalRadius) - chunkMinX - 1, 0);
            int maxXIndex = Math.min(Mth.floor(x + horizontalRadius) - chunkMinX, 15);
            int minY = Math.max(Mth.floor(y - verticalRadius) - 1, output.minY());
            int maxY = Math.min(Mth.floor(y + verticalRadius) + 1, output.maxY());
            int minZIndex = Math.max(Mth.floor(z - horizontalRadius) - chunkMinZ - 1, 0);
            int maxZIndex = Math.min(Mth.floor(z + horizontalRadius) - chunkMinZ, 15);

            long horizontalColumnBounds =
                    ((long) maxXIndex - minXIndex + 1L) * ((long) maxZIndex - minZIndex + 1L);
            boolean cacheY = horizontalColumnBounds > 1L;
            double[] yDistances = null;
            boolean yDistancesReady = false;

            for (int xIndex = minXIndex; xIndex <= maxXIndex; xIndex++) {
                int worldX = chunkPos.getBlockX(xIndex);
                double xd = (worldX + 0.5 - x) / horizontalRadius;

                for (int zIndex = minZIndex; zIndex <= maxZIndex; zIndex++) {
                    int worldZ = chunkPos.getBlockZ(zIndex);
                    double zd = (worldZ + 0.5 - z) / horizontalRadius;
                    if (!(xd * xd + zd * zd >= 1.0)) {
                        if (cacheY && !yDistancesReady) {
                            int yCount = Math.max(0, maxY - minY);
                            yDistances = CarveYCache.acquire(yCount);
                            for (int worldY = maxY; worldY > minY; worldY--) {
                                yDistances[worldY - minY - 1] = (worldY - 0.5 - y) / verticalRadius;
                            }
                            yDistancesReady = true;
                        }

                        for (int worldY = maxY; worldY > minY; worldY--) {
                            double yd = cacheY
                                    ? yDistances[worldY - minY - 1]
                                    : (worldY - 0.5 - y) / verticalRadius;
                            if (!skipChecker.shouldSkip(xd, yd, zd, worldY)) {
                                output.carve(xIndex, worldY, zIndex);
                            }
                        }
                    }
                }
            }
        }
    }
}
