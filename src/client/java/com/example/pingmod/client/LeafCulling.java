package com.example.pingmod.client;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class LeafCulling {
    private static final Direction[] FACES = Direction.values();
    private static final ThreadLocal<BlockPos.MutableBlockPos> NEIGHBOR =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    private LeafCulling() {}

    /** Only called for opaque leaf models during terrain compilation, after fluid extraction. */
    public static boolean isEnclosed(BlockAndTintGetter region, BlockPos pos, BlockState leaf,
                                     BlockStateModelSet models) {
        BlockPos.MutableBlockPos neighbor = NEIGHBOR.get();
        for (Direction face : FACES) {
            neighbor.setWithOffset(pos, face);
            if (Block.shouldRenderFace(leaf, region.getBlockState(neighbor), face)) return false;
        }

        return DirectionalModel.canCull(models.get(leaf));
    }
}
