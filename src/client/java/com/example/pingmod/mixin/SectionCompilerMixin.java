package com.example.pingmod.mixin;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

import com.example.pingmod.PingMod;
import com.example.pingmod.client.CoveredBlockCheck;
import com.example.pingmod.client.LeafCulling;
import com.example.pingmod.client.VisibilityConfig;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.ReportedException;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import org.spongepowered.asm.mixin.injection.Redirect;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

@Mixin(SectionCompiler.class)
abstract class SectionCompilerMixin {
    @Shadow @Final private boolean cutoutLeaves;
    @Shadow @Final private BlockStateModelSet blockModelSet;

    private static final AtomicBoolean WARNED_ABOUT_VISIBILITY_FAILURE = new AtomicBoolean();

    @WrapMethod(method = "compile")
    private SectionCompiler.Results pingmod$compile(SectionPos sectionPos, RenderSectionRegion region,
            VertexSorting sorting, SectionBufferBuilderPack builders, Operation<SectionCompiler.Results> original) {
        boolean states = VisibilityConfig.isSectionRenderCacheEnabled();
        boolean faces = VisibilityConfig.isSixFaceBlockCheckEnabled();
        if (!states && !faces && !CoveredBlockCheck.hasActiveCompile()) {
            return original.call(sectionPos, region, sorting, builders);
        }
        CoveredBlockCheck.beginCompile(region, sectionPos, states, faces);
        try {
            return original.call(sectionPos, region, sorting, builders);
        } catch (ReportedException report) {
            // Vanilla wraps failures inside the per-block loop, including neighbor reads.
            if (report.getCause() instanceof CancellationException cancelled) throw cancelled;
            throw report;
        } finally {
            CoveredBlockCheck.endCompile();
        }
    }

    @Redirect(
        method = "compile",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getRenderShape()Lnet/minecraft/world/level/block/RenderShape;"
        ),
        require = 0
    )
    private RenderShape pingmod$avoidCoveredModelCollection(BlockState state, SectionPos section,
            RenderSectionRegion region, VertexSorting sorting, SectionBufferBuilderPack builders,
            @Share("pingmodPos") LocalRef<BlockPos> currentPos) {
        RenderShape renderShape = state.getRenderShape();
        if (renderShape != RenderShape.MODEL) return renderShape;

        try {
            if (!cutoutLeaves && state.getBlock() instanceof LeavesBlock && VisibilityConfig.isLeafCullingEnabled()) {
                return LeafCulling.isEnclosed(region, currentPos.get(), state, blockModelSet)
                        ? RenderShape.INVISIBLE : renderShape;
            }
            if (VisibilityConfig.isSixFaceBlockCheckEnabled()
                    && CoveredBlockCheck.canSkipModel(region, currentPos.get(), state, blockModelSet)) {
                return RenderShape.INVISIBLE;
            }
        } catch (CancellationException cancelled) {
            // A cancelled section must unwind the compile scope, not continue collecting models.
            throw cancelled;
        } catch (RuntimeException exception) {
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
    private BlockState pingmod$reusePrefetchedBlockState(RenderSectionRegion region, BlockPos pos,
            @Share("pingmodPos") LocalRef<BlockPos> currentPos) {
        // The compiler reuses a mutable position. Borrow it only for this iteration.
        currentPos.set(pos);
        // Keep the normal Minecraft path as cheap as possible when both optional
        // compile optimizations are OFF; do not touch a ThreadLocal per block.
        if (!VisibilityConfig.areCompileOptimizationsEnabled()) {
            return region.getBlockState(pos);
        }
        return CoveredBlockCheck.getCompileBlockState(region, pos);
    }

}
