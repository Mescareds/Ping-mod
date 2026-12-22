package com.example.pingmod.client;

import com.example.pingmod.mixin.accessor.SingleVariantAccessor;
import com.example.pingmod.mixin.accessor.WeightedVariantsAccessor;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.WeightedVariants;
import net.minecraft.client.resources.model.SimpleModelWrapper;

/** Whole-model rejection is safe only if vanilla would test every quad against a face. */
final class DirectionalModel {
    private DirectionalModel() {}

    static boolean canCull(BlockStateModel model) {
        if (model instanceof WeightedVariantsAccessor weighted && model.getClass() == WeightedVariants.class) {
            // Check every possibility without selecting a variant or advancing the renderer's random source.
            var entries = weighted.pingmod$variants().unwrap();
            if (entries.isEmpty()) return false;
            for (int i = 0; i < entries.size(); i++) {
                if (!simple(entries.get(i).value())) return false;
            }
            return true;
        }
        return simple(model);
    }

    private static boolean simple(BlockStateModel model) {
        return model instanceof SingleVariantAccessor single && model.getClass() == SingleVariant.class
                && single.pingmod$modelPart() instanceof SimpleModelWrapper part
                && part.getQuads(null).isEmpty();
    }
}
