package com.example.pingmod.mixin;

import com.example.pingmod.PingMod;
import com.example.pingmod.client.SectionRows;
import com.example.pingmod.client.VisibilityConfig;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Optional Sodium 0.9.4 path. The slice lives only in the current task's locals. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask", remap = false)
abstract class SodiumMeshingMixin {
    @Unique private static final ThreadLocal<SectionRows> pingmod$workers = ThreadLocal.withInitial(SectionRows::new);
    @Unique private static final AtomicBoolean pingmod$failed = new AtomicBoolean();

    // Capture the build's immutable slice. Never suppress Sodium's prepare call.
    @WrapWithCondition(method = "execute", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderer;prepare(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildBuffers;Lnet/caffeinemc/mods/sodium/client/world/LevelSlice;Lnet/caffeinemc/mods/sodium/client/render/chunk/translucent_sorting/TranslucentGeometryCollector;)V"))
    private boolean pingmod$captureSlice(@Coerce Object renderer, @Coerce Object buffers,
            @Coerce Object slice, @Coerce Object collector,
            @Share("pingmodView") LocalRef<BlockAndTintGetter> view) {
        if (VisibilityConfig.isSixFaceBlockCheckEnabled() && !pingmod$failed.get()
                && slice instanceof BlockAndTintGetter region) view.set(region);
        return true;
    }

    // Gate only the model. Fluid, block-entity and visibility graph work follows as normal.
    @WrapWithCondition(method = "execute", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderer;renderModel(Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)V"))
    private boolean pingmod$shouldBuildModel(@Coerce Object renderer, BlockStateModel model,
            BlockState state, BlockPos pos, BlockPos local,
            @Share("pingmodView") LocalRef<BlockAndTintGetter> view,
            @Share("pingmodRows") LocalRef<SectionRows> scratch) {
        BlockAndTintGetter region = view.get();
        if (region == null || !state.isSolidRender() || state.hasBlockEntity()) return true;
        try {
            SectionRows rows = scratch.get();
            if (rows == null) {
                rows = pingmod$workers.get();
                rows.begin(pos.getX() & ~15, pos.getY() & ~15, pos.getZ() & ~15, false);
                scratch.set(rows);
            }
            return !rows.enclosed(region, rows.index(pos));
        } catch (RuntimeException ex) {
            view.set(null);
            if (pingmod$failed.compareAndSet(false, true)) {
                PingMod.LOGGER.warn("Skipping Ping Mod's Sodium block checks after a failed section read.", ex);
            }
            return true;
        }
    }
}
