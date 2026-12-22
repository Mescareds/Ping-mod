package com.example.pingmod.mixin;

import com.example.pingmod.client.VisibilityConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class CameraSmoothingMixin {
    @Unique private double pingmod$pendingX;
    @Unique private double pingmod$pendingY;

    @Inject(method = {"releaseMouse", "grabMouse"}, at = @At("HEAD"))
    private void pingmod$resetMotion(CallbackInfo ci) {
        pingmod$pendingX = pingmod$pendingY = 0;
    }

    // Filter after vanilla sensitivity, spyglass scaling and inversion. The handler
    // runs on idle frames too, so the remainder is delivered after input stops.
    @Redirect(method = "turnPlayer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void pingmod$turn(LocalPlayer player, double dx, double dy, double seconds) {
        int strength = VisibilityConfig.isSmoothCameraEnabled() ? VisibilityConfig.getSmoothCameraStrength() : 0;
        if (strength == 0 || !(seconds > 0 && seconds < 0.25) || Minecraft.getInstance().options.smoothCamera) {
            pingmod$pendingX = pingmod$pendingY = 0;
            player.turn(dx, dy);
            return;
        }
        // Time constant of 1.5 ms per percentage point, independent of frame rate.
        double decay = Math.exp(-seconds / (strength * 0.0015));
        double x = dx + pingmod$pendingX;
        double y = dy + pingmod$pendingY;
        pingmod$pendingX = Math.abs(x) < 1e-5 ? 0 : x * decay;
        pingmod$pendingY = Math.abs(y) < 1e-5 ? 0 : y * decay;
        player.turn(x - pingmod$pendingX, y - pingmod$pendingY);
    }
}
