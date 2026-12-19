package com.example.pingmod.mixin;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Skips shared faces between neighboring leaf blocks.
 *
 * This only removes internal leaf-to-leaf faces; it does not hide whole
 * leaf blocks or blocks behind leaves. Vanilla's existing behavior is
 * preserved for every non-leaf neighbor.
 */
@Mixin(LeavesBlock.class)
abstract class LeavesCullMixin extends Block {
    protected LeavesCullMixin(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState neighborState, Direction direction) {
        if (neighborState.getBlock() instanceof LeavesBlock) {
            return true;
        }
        return super.skipRendering(state, neighborState, direction);
    }
}
