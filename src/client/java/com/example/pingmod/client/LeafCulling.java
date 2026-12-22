package com.example.pingmod.client;

import com.example.pingmod.mixin.accessor.SingleVariantAccessor;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.resources.model.SimpleModelWrapper;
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

        // Only skip a simple, fully directional model. A resource pack can add
        // free-standing quads that must still be drawn with all six faces hidden.
        var model = models.get(leaf);
        if (model == null || model.getClass() != SingleVariant.class
                || !(model instanceof SingleVariantAccessor variant)) return false;
        return variant.pingmod$modelPart() instanceof SimpleModelWrapper part
                && part.getQuads(null).isEmpty();
    }
}
