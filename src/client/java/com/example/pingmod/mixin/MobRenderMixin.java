package com.example.pingmod.mixin;

import java.util.concurrent.atomic.AtomicBoolean;

import com.example.pingmod.PingMod;
import com.example.pingmod.client.MobOcclusionCheck;
import com.example.pingmod.client.VisibilityConfig;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderDispatcher.class)
abstract class MobRenderMixin {
    private static final AtomicBoolean WARNED_ABOUT_MOB_VISIBILITY_FAILURE = new AtomicBoolean();

    @ModifyReturnValue(
        method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDDF)Z",
        at = @At("RETURN")
    )
    private boolean pingmod$hideOccludedMobs(
        boolean visible,
        Entity entity,
        Frustum frustum,
        double cameraX,
        double cameraY,
        double cameraZ,
        float partialTicks
    ) {
        if (!visible || !VisibilityConfig.shouldFilterCoveredMobs()) {
            return visible;
        }

        try {
            return !MobOcclusionCheck.isFullyOccluded(entity, cameraX, cameraY, cameraZ);
        } catch (RuntimeException exception) {
            if (WARNED_ABOUT_MOB_VISIBILITY_FAILURE.compareAndSet(false, true)) {
                PingMod.LOGGER.warn("Mob occlusion check failed; rendering mobs normally as a fallback.", exception);
            }
            return visible;
        }
    }
}
