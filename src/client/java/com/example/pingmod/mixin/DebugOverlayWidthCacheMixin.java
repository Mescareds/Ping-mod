package com.example.pingmod.mixin;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reuses line widths between the background and text passes of one F3 column.
 * The cache is cleared for each column extraction, so it never retains stale
 * font metrics or strings from previous frames.
 */
@Mixin(DebugScreenOverlay.class)
abstract class DebugOverlayWidthCacheMixin {
    @Unique
    private final Object2IntOpenHashMap<String> pingmod$lineWidths = new Object2IntOpenHashMap<>(64);

    @Inject(method = "extractLines", at = @At("HEAD"))
    private void pingmod$beginLineWidthPass(
        GuiGraphicsExtractor graphics,
        List<String> lines,
        boolean alignLeft,
        int scaledScreenWidth,
        CallbackInfo ci
    ) {
        pingmod$lineWidths.clear();
    }

    @Redirect(
        method = "extractLines",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"
        )
    )
    private int pingmod$reuseLineWidth(Font font, String line) {
        // The table reuses its arrays across columns, without boxed widths or entry nodes.
        int cached = pingmod$lineWidths.getOrDefault(line, -1);
        if (cached != -1) {
            return cached;
        }

        int width = font.width(line);
        pingmod$lineWidths.put(line, width);
        return width;
    }
}
