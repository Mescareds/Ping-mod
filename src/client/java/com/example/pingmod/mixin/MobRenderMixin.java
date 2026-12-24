package com.example.pingmod.mixin;

import java.util.concurrent.atomic.AtomicBoolean;

import com.example.pingmod.PingMod;
import com.example.pingmod.client.MobOcclusionCheck;
import com.example.pingmod.client.VisibilityConfig;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
abstract class MobRenderMixin {
    private static final AtomicBoolean WARNED_ABOUT_MOB_VISIBILITY_FAILURE = new AtomicBoolean();

    @Inject(
        method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDDF)Z",
        at = @At("RETURN"),
        cancellable = true
    )
    private void pingmod$hideOccludedMobs(
        Entity entity,
        Frustum frustum,
        double cameraX,
        double cameraY,
        double cameraZ,
        float partialTicks,
        CallbackInfoReturnable<Boolean> cir
    ) {
        if (!cir.getReturnValue() || !VisibilityConfig.shouldFilterCoveredMobs()) {
            return;
        }

        try {
            if (MobOcclusionCheck.isFullyOccluded(entity, cameraX, cameraY, cameraZ)) {
                cir.setReturnValue(false);
            }
        } catch (RuntimeException exception) {
            MobOcclusionCheck.clearCache();
            if (WARNED_ABOUT_MOB_VISIBILITY_FAILURE.compareAndSet(false, true)) {
                PingMod.LOGGER.warn("Mob occlusion check failed; rendering mobs normally as a fallback.", exception);
            }
        }
    }
}
