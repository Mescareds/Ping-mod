package com.example.pingmod.mixin;

import com.example.pingmod.client.MobOcclusionCheck;
import com.example.pingmod.client.VisibilityConfig;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientLevel$EntityCallbacks")
abstract class ClientEntityTrackingMixin {
    @Inject(method = "onTrackingEnd(Lnet/minecraft/world/entity/Entity;)V", at = @At("RETURN"), require = 0)
    private void pingmod$releaseUntrackedMob(Entity entity, CallbackInfo ci) {
        if (VisibilityConfig.isMobOcclusionEnabled()) {
            MobOcclusionCheck.onEntityUntracked(entity);
        }
    }
}
