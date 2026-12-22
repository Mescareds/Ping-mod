package com.example.pingmod.client;

/** Camera-relative bounds. The rear cone has a 50 degree half-angle. */
public final class RearCone {
    private static final double COS = Math.cos(Math.toRadians(50.0));
    private static final double COS_SQUARED = COS * COS;

    private RearCone() {}

    // Bound the projection from below and the distance from above for every
    // point in the box. Uncertain edge cases go to vanilla's ordinary tests.
    public static boolean contains(double fx, double fy, double fz,
            double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double rear = -(fx * (fx > 0 ? maxX : minX)
                     + fy * (fy > 0 ? maxY : minY)
                     + fz * (fz > 0 ? maxZ : minZ));
        if (!(rear > 0) || minX > maxX || minY > maxY || minZ > maxZ) return false;
        double x = Math.max(Math.abs(minX), Math.abs(maxX));
        double y = Math.max(Math.abs(minY), Math.abs(maxY));
        double z = Math.max(Math.abs(minZ), Math.abs(maxZ));
        double threshold = COS_SQUARED * (fx * fx + fy * fy + fz * fz) * (x * x + y * y + z * z);
        return rear * rear > threshold;
    }
}
