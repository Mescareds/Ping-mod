package com.example.pingmod.mixin;

import java.util.concurrent.atomic.AtomicBoolean;

import com.example.pingmod.PingMod;
import com.example.pingmod.client.CoveredBlockCheck;
import com.example.pingmod.client.VisibilityConfig;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.RenderShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SectionCompiler.class)
abstract class SectionCompilerMixin {
    private static final AtomicBoolean WARNED_ABOUT_VISIBILITY_FAILURE = new AtomicBoolean();

    // Snapshot the setting once. The shared reference belongs to this compile call,
    // even if another section is compiled recursively on the same worker.
    @Inject(method = "compile", at = @At("HEAD"))
    private void pingmod$beginCompile(
        SectionPos sectionPos, RenderSectionRegion region, VertexSorting vertexSorting,
        SectionBufferBuilderPack builders, CallbackInfoReturnable<SectionCompiler.Results> ci,
        @Share("covered") LocalRef<CoveredBlockCheck> check
    ) {
        if (!VisibilityConfig.areCompileOptimizationsEnabled()) return;
        try {
            check.set(CoveredBlockCheck.acquire(sectionPos));
        } catch (RuntimeException exception) {
            if (WARNED_ABOUT_VISIBILITY_FAILURE.compareAndSet(false, true)) {
                PingMod.LOGGER.warn("Could not initialize covered-block checks. Using normal rendering.", exception);
            }
        }
    }

    // In 26.3 the BlockPos locals are minPos, maxPos, then the loop position.
    @ModifyExpressionValue(
        method = "compile",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getRenderShape()Lnet/minecraft/world/level/block/RenderShape;"),
        require = 0
    )
    private RenderShape pingmod$avoidCoveredModelCollection(
        RenderShape shape, @Local(ordinal = 2) BlockPos pos,
        @Local(argsOnly = true) RenderSectionRegion region,
        @Share("covered") LocalRef<CoveredBlockCheck> check
    ) {
        if (shape != RenderShape.MODEL) return shape;
        CoveredBlockCheck active = check.get();
        if (active == null) return shape;

        try {
            return active.isCovered(region, pos) ? RenderShape.INVISIBLE : shape;
        } catch (RuntimeException exception) {
            check.set(null);
            if (WARNED_ABOUT_VISIBILITY_FAILURE.compareAndSet(false, true)) {
                PingMod.LOGGER.warn("Covered-block check failed. Rendering this section normally.", exception);
            }
            return shape;
        }
    }

    @ModifyReturnValue(method = "compile", at = @At("RETURN"))
    private SectionCompiler.Results pingmod$recycleCache(
        SectionCompiler.Results result, @Share("covered") LocalRef<CoveredBlockCheck> check
    ) {
        CoveredBlockCheck active = check.get();
        if (active != null) active.release();
        return result;
    }
}
