package com.example.pingmod.mixin;

import com.example.pingmod.PingMod;
import com.example.pingmod.client.MobOcclusionCheck;
import com.example.pingmod.client.VisibilityConfig;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;

@Mixin(EntityRenderDispatcher.class)
abstract class MobRenderMixin {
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
        if (!visible || !VisibilityConfig.isMobOcclusionEnabled()) {
            return visible;
        }

        try {
            return !MobOcclusionCheck.isFullyOccluded(entity, cameraX, cameraY, cameraZ);
        } catch (RuntimeException exception) {
            if (MobOcclusionCheck.disableAfterFailure()) {
                PingMod.LOGGER.warn("Mob occlusion check failed; disabling mob occlusion for this session and rendering mobs normally.", exception);
            }
            return visible;
        }
    }
}
