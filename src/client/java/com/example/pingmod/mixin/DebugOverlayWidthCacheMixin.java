package com.example.pingmod.mixin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
 * The cache is cleared before and after each normal column extraction,
 * releasing line strings as soon as both passes finish.
 */
@Mixin(DebugScreenOverlay.class)
abstract class DebugOverlayWidthCacheMixin {
    @Unique
    private static final Map<String, Integer> pingmod$lineWidths = new HashMap<>();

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

    @Inject(method = "extractLines", at = @At("RETURN"))
    private void pingmod$endLineWidthPass(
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
        Integer cached = pingmod$lineWidths.get(line);
        if (cached != null) {
            return cached;
        }

        int width = font.width(line);
        pingmod$lineWidths.put(line, width);
        return width;
    }
}
