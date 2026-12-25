package com.example.pingmod.mixin;

import java.util.concurrent.atomic.AtomicBoolean;

import com.example.pingmod.PingMod;
import com.example.pingmod.client.CoveredBlockCheck;
import com.example.pingmod.client.VisibilityConfig;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SectionCompiler.class)
abstract class SectionCompilerMixin {
    private static final AtomicBoolean WARNED_ABOUT_VISIBILITY_FAILURE = new AtomicBoolean();

    @Inject(method = "compile", at = @At("HEAD"))
    private void pingmod$beginCompile(
        SectionPos sectionPos,
        RenderSectionRegion region,
        VertexSorting vertexSorting,
        SectionBufferBuilderPack builders,
        CallbackInfoReturnable<SectionCompiler.Results> cir
    ) {
        if (VisibilityConfig.areCompileOptimizationsEnabled()) {
            try {
                CoveredBlockCheck.beginCompile(region, sectionPos,
                    VisibilityConfig.isSectionRenderCacheEnabled(), VisibilityConfig.isSixFaceBlockCheckEnabled());
            } catch (RuntimeException exception) {
                CoveredBlockCheck.endCompile();
                if (WARNED_ABOUT_VISIBILITY_FAILURE.compareAndSet(false, true)) {
                    PingMod.LOGGER.warn("Covered-block cache initialization failed; using normal rendering.", exception);
                }
            }
        } else {
            CoveredBlockCheck.releaseCompileCache();
        }
    }

    @Inject(method = "compile", at = @At("RETURN"))
    private void pingmod$endCompile(
        SectionPos sectionPos,
        RenderSectionRegion region,
        VertexSorting vertexSorting,
        SectionBufferBuilderPack builders,
        CallbackInfoReturnable<SectionCompiler.Results> cir
    ) {
        CoveredBlockCheck.endCompile();
    }

    @Redirect(
        method = "compile",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getRenderShape()Lnet/minecraft/world/level/block/RenderShape;"
        ),
        require = 0
    )
    private RenderShape pingmod$avoidCoveredModelCollection(BlockState state) {
        RenderShape renderShape = state.getRenderShape();
        if (renderShape != RenderShape.MODEL || !VisibilityConfig.isSixFaceBlockCheckEnabled()) {
            return renderShape;
        }

        try {
            if (CoveredBlockCheck.isCurrentBlockCovered()) {
                return RenderShape.INVISIBLE;
            }
        } catch (RuntimeException exception) {
            CoveredBlockCheck.endCompile();
            if (WARNED_ABOUT_VISIBILITY_FAILURE.compareAndSet(false, true)) {
                PingMod.LOGGER.warn("Covered-block check failed; rendering blocks normally as a fallback.", exception);
            }
        }
        return renderShape;
    }

    @Redirect(
        method = "compile",
        at = @At(
            value = "INVOKE",
            target = "net/minecraft/client/renderer/chunk/RenderSectionRegion.getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"
        )
    )
    private BlockState pingmod$reusePrefetchedBlockState(RenderSectionRegion region, BlockPos pos) {
        // Keep the normal Minecraft path as cheap as possible when both optional
        // compile optimizations are OFF; do not touch a ThreadLocal per block.
        if (!VisibilityConfig.areCompileOptimizationsEnabled()) {
            return region.getBlockState(pos);
        }
        return CoveredBlockCheck.getCompileBlockState(region, pos);
    }

}
