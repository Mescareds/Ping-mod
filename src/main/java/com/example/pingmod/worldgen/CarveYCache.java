package com.example.pingmod.worldgen;

/**
 * Reuses per-thread scratch storage for the Y-normalization values used by
 * WorldCarver.carveEllipsoid. The buffer is owned by the current worldgen
 * worker thread and is never shared between concurrent carver calls.
 */
public final class CarveYCache {
    private static final ThreadLocal<double[]> SCRATCH =
            ThreadLocal.withInitial(() -> new double[512]);

    private CarveYCache() {
    }

    public static double[] acquire(int length) {
        double[] values = SCRATCH.get();
        if (values.length < length) {
            values = new double[length];
            SCRATCH.set(values);
        }
        return values;
    }
}
