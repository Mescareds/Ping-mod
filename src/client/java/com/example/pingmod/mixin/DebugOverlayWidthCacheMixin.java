package com.example.pingmod.mixin;

import java.util.Arrays;
import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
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
    private static final int pingmod$CAPACITY = 128;
    @Unique
    private final String[] pingmod$lines = new String[pingmod$CAPACITY];
    @Unique
    private final int[] pingmod$widths = new int[pingmod$CAPACITY];
    @Unique
    private int pingmod$count;
    @Unique
    private int pingmod$readIndex;

    @Inject(method = "extractLines", at = @At("HEAD"))
    private void pingmod$beginLineWidthPass(
        GuiGraphicsExtractor graphics,
        List<String> lines,
        boolean alignLeft,
        int scaledScreenWidth,
        CallbackInfo ci
    ) {
        Arrays.fill(this.pingmod$lines, 0, this.pingmod$count, null);
        this.pingmod$count = 0;
        this.pingmod$readIndex = 0;
    }

    @Inject(method = "extractLines", at = @At("RETURN"))
    private void pingmod$endLineWidthPass(
        GuiGraphicsExtractor graphics,
        List<String> lines,
        boolean alignLeft,
        int scaledScreenWidth,
        CallbackInfo ci
    ) {
        Arrays.fill(this.pingmod$lines, 0, this.pingmod$count, null);
        this.pingmod$count = 0;
        this.pingmod$readIndex = 0;
    }

    @Redirect(
        method = "extractLines",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I", ordinal = 0)
    )
    private int pingmod$recordLineWidth(Font font, String line) {
        int width = font.width(line);
        if (this.pingmod$count < pingmod$CAPACITY) {
            int index = this.pingmod$count++;
            this.pingmod$lines[index] = line;
            this.pingmod$widths[index] = width;
        }
        return width;
    }

    @Redirect(
        method = "extractLines",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I", ordinal = 1)
    )
    private int pingmod$reuseLineWidth(Font font, String line) {
        int index = this.pingmod$readIndex;
        if (index < this.pingmod$count && this.pingmod$lines[index] == line) {
            this.pingmod$readIndex = index + 1;
            return this.pingmod$widths[index];
        }
        // Unexpected ordering or capacity overflow: use vanilla calculation.
        this.pingmod$readIndex = this.pingmod$count;
        return font.width(line);
    }
}
