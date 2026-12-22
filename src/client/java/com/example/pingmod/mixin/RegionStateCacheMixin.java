package com.example.pingmod.mixin;

import com.example.pingmod.client.CoveredBlockCheck;
import com.example.pingmod.client.VisibilityConfig;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCopy;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RenderSectionRegion.class)
abstract class RegionStateCacheMixin {
    @Redirect(method = {"getBlockState", "getFluidState"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/chunk/SectionCopy;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState pingmod$readState(SectionCopy copy, BlockPos pos) {
        if (!VisibilityConfig.isSectionRenderCacheEnabled()) return copy.getBlockState(pos);
        return CoveredBlockCheck.readSection((RenderSectionRegion)(Object)this, copy, pos);
    }
}
