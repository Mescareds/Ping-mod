package com.example.pingmod.mixin;

import com.example.pingmod.client.VisibilityConfig;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.FrustumIntersection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Frustum.class)
abstract class RearFrustumMixin {
    @Shadow @Final private FrustumIntersection intersection;
    @Shadow private double camX;
    @Shadow private double camY;
    @Shadow private double camZ;
    @Shadow private int cubeInFrustum(double x0, double y0, double z0, double x1, double y1, double z1) {
        throw new AssertionError();
    }

    // Only the boolean caller can combine INSIDE and INTERSECT. Octree branches
    // need the full classification, so their original tests stay untouched.
    @Redirect(method = "isVisible", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/culling/Frustum;cubeInFrustum(DDDDDD)I"))
    private int pingmod$box(Frustum self, double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ) {
        if (!VisibilityConfig.isRearCullingEnabled()) {
            return cubeInFrustum(minX, minY, minZ, maxX, maxY, maxZ);
        }
        float x0 = (float)(minX - camX), x1 = (float)(maxX - camX);
        float y0 = (float)(minY - camY), y1 = (float)(maxY - camY);
        float z0 = (float)(minZ - camZ), z1 = (float)(maxZ - camZ);
        // The six planes already exclude the rear cone. Avoid a second test
        // for every mob and leaf section, including bounds in front of us.
        return intersection.testAab(x0, y0, z0, x1, y1, z1)
                ? FrustumIntersection.INTERSECT : FrustumIntersection.OUTSIDE;
    }
}
