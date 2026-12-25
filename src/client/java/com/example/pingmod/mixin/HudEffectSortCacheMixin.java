package com.example.pingmod.mixin;

import com.google.common.collect.Ordering;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

/**
 * The vanilla HUD sorts active status effects during every rendered frame.
 * Their sort keys only change on game ticks, so retain the sorted snapshot
 * until the HUD tick advances instead of allocating and sorting every frame.
 */
@Mixin(Hud.class)
abstract class HudEffectSortCacheMixin {
    @Shadow
    private int tickCount;

    @Unique
    private int pingmod$cachedEffectsTick = Integer.MIN_VALUE;

    @Unique
    private List<MobEffectInstance> pingmod$sortedEffects = List.of();

    @Inject(method = "extractEffects", at = @At("HEAD"))
    private void pingmod$releaseExpiredEffects(CallbackInfo ci) {
        if (this.pingmod$cachedEffectsTick != this.tickCount && !this.pingmod$sortedEffects.isEmpty()) {
            this.pingmod$sortedEffects = List.of();
        }
    }

    @Redirect(
        method = "extractEffects",
        at = @At(
            value = "INVOKE",
            target = "Lcom/google/common/collect/Ordering;sortedCopy(Ljava/lang/Iterable;)Ljava/util/List;"
        )
    )
    private List<MobEffectInstance> pingmod$reuseSortedEffects(
        Ordering<MobEffectInstance> ordering,
        Iterable<MobEffectInstance> activeEffects
    ) {
        if (this.pingmod$cachedEffectsTick != this.tickCount) {
            this.pingmod$sortedEffects = ordering.sortedCopy(activeEffects);
            this.pingmod$cachedEffectsTick = this.tickCount;
        }

        return this.pingmod$sortedEffects;
    }
}
