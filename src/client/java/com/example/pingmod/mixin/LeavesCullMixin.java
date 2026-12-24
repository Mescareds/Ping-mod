package com.example.pingmod.mixin;

import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Removes only the shared internal face between adjacent leaf blocks.
 *
 * Vanilla LeavesBlock subclasses can cull against any other vanilla leaf.
 * For modded leaves, both states must be tagged as leaves and use the same
 * block type, avoiding accidental culling between unrelated custom models.
 */
@Mixin(BlockBehaviour.class)
abstract class LeavesCullMixin {
    @Inject(method = "skipRendering", at = @At("HEAD"), cancellable = true)
    private void pingmod$cullSharedLeafFace(
            BlockState state,
            BlockState neighborState,
            Direction direction,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!com.example.pingmod.client.VisibilityConfig.isLeafCullingEnabled()) return;
        var block = state.getBlock();
        // Identical states necessarily share the same block and tag membership.
        if (state == neighborState) {
            if (block instanceof LeavesBlock || state.is(BlockTags.LEAVES)) {
                cir.setReturnValue(true);
            }
            return;
        }
        var neighborBlock = neighborState.getBlock();

        if (block == neighborBlock) {
            if (block instanceof LeavesBlock
                    || state.is(BlockTags.LEAVES)) {
                cir.setReturnValue(true);
            }
            return;
        }

        // Different block types qualify only when both are LeavesBlock instances.
        if (block instanceof LeavesBlock && neighborBlock instanceof LeavesBlock) {
            cir.setReturnValue(true);
        }
    }
}
