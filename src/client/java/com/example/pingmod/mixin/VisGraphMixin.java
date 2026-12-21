package com.example.pingmod.mixin;

import com.example.pingmod.client.SectionVisibility;
import com.example.pingmod.client.VisibilityConfig;
import java.util.BitSet;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(VisGraph.class)
abstract class VisGraphMixin {
    @Shadow @Final private BitSet bitSet;
    @Shadow private int empty;

    @Inject(method = "resolve", at = @At("HEAD"), cancellable = true, require = 0)
    private void pingmod$resolveOpenRuns(CallbackInfoReturnable<VisibilitySet> cir) {
        if (empty < 0 || empty > 4096 || bitSet.length() > 4096) return;
        boolean keep = VisibilityConfig.isSixFaceBlockCheckEnabled();
        // Match both vanilla shortcuts, including a small wall in an otherwise open section.
        if (empty == 0 || 4096 - empty < 256) {
            if (keep && empty != 4096) {
                cir.setReturnValue(SectionVisibility.WithOpacity.uniformVisibility(bitSet, empty != 0));
            }
        } else {
            cir.setReturnValue(SectionVisibility.resolve(bitSet, keep));
        }
    }
}
