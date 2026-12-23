package com.example.pingmod.client;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public final class LeafCulling {
    private LeafCulling() {}

    /** Only called for opaque leaf models during terrain compilation, after fluid extraction. */
    public static boolean isEnclosed(BlockAndTintGetter region, BlockPos pos, BlockState leaf,
                                     BlockStateModelSet models) {
        return CoveredBlockCheck.canSkipModel(region, pos, leaf, models, true);
    }
}
