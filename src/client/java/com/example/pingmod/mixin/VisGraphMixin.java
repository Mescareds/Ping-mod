package com.example.pingmod.mixin;

import java.util.BitSet;
import com.example.pingmod.client.CoveredBlockCheck;
import com.example.pingmod.client.SectionConnectivity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(VisGraph.class)
abstract class VisGraphMixin {
    @Shadow @Final private BitSet bitSet;
    @Unique private static final int[] pingmod$noEdges = new int[0];

    // Vanilla has already handled sparse and fully solid sections. Consume only
    // this invocation's boundary list and leave the camera visibility walk alone.
    @ModifyExpressionValue(method = "resolve", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/chunk/VisGraph;INDEX_OF_EDGES:[I"), require = 0)
    private int[] pingmod$resolveBoundary(int[] edges, @Local VisibilitySet result) {
        if (edges.length != 1352 || bitSet.size() != 4096 || !CoveredBlockCheck.isSectionCacheActive()) {
            return edges;
        }
        SectionConnectivity.resolve(bitSet, edges, result);
        return pingmod$noEdges;
    }
}
