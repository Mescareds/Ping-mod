package com.example.pingmod.mixin;

import com.example.pingmod.client.VisibilityConfig;
import com.example.pingmod.client.ParticleCullingConfig;
import com.example.pingmod.mixin.accessor.OptionsSubScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.network.chat.Component;
import java.util.List;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VideoSettingsScreen.class)
abstract class VideoSettingsScreenMixin {
    @Inject(method = "addOptions", at = @At("TAIL"))
    private void pingmod$addPerformanceOptions(CallbackInfo ci) {
        OptionsList list = ((OptionsSubScreenAccessor) (Object) this).pingmod$getList();
        if (list == null) {
            return;
        }

        OptionInstance<Boolean> sectionCacheOption = OptionInstance.createBoolean(
            "options.pingmod.sectionRenderCache",
            VisibilityConfig.isSectionRenderCacheEnabled(),
            VisibilityConfig::setSectionRenderCacheEnabled
        );
        OptionInstance<Boolean> particleOption = OptionInstance.createBoolean(
            "options.pingmod.particleCulling",
            ParticleCullingConfig.isEnabled(),
            ParticleCullingConfig::setEnabled
        );
        OptionInstance<Boolean> sixFaceOption = OptionInstance.createBoolean(
            "options.pingmod.sixFaceBlockCheck",
            VisibilityConfig.isSixFaceBlockCheckEnabled(),
            enabled -> {
                VisibilityConfig.setSixFaceBlockCheckEnabled(enabled);
                Minecraft.getInstance().options.save();
            }
        );
        OptionInstance<Boolean> blockEntityOption = OptionInstance.createBoolean(
            "options.pingmod.blockEntityCulling",
            VisibilityConfig.isBlockEntityCullingEnabled(),
            enabled -> {
                VisibilityConfig.setBlockEntityCullingEnabled(enabled);
                Minecraft.getInstance().options.save();
            }
        );
        OptionInstance<Boolean> mobOption = OptionInstance.createBoolean(
            "options.pingmod.mobOcclusion",
            VisibilityConfig.isMobOcclusionEnabled(),
            enabled -> {
                VisibilityConfig.setMobOcclusionEnabled(enabled);
                Minecraft.getInstance().options.save();
            }
        );

        list.addSmall(List.of(new StringWidget(310, 20, Component.literal("Ping Mod"), Minecraft.getInstance().font)));
        list.addSmall(sectionCacheOption, sixFaceOption);
        list.addSmall(blockEntityOption, mobOption);
        list.addSmall(particleOption);
        OptionInstance<Boolean> smoothCamera = OptionInstance.createBoolean(
            "Smooth Camera", VisibilityConfig.isSmoothCameraEnabled(), VisibilityConfig::setSmoothCameraEnabled);
        OptionInstance<Boolean> motionBlur = OptionInstance.createBoolean(
            "Motion Blur", VisibilityConfig.isMotionBlurEnabled(), VisibilityConfig::setMotionBlurEnabled);
        OptionInstance<Integer> smoothingStrength = new OptionInstance<>(
            "Smoothing Strength", OptionInstance.noTooltip(),
            (caption, value) -> Component.literal("Smoothing Strength: " + value + "%"),
            new OptionInstance.IntRange(0, 100), VisibilityConfig.getSmoothCameraStrength(),
            VisibilityConfig::setSmoothCameraStrength);
        OptionInstance<Integer> blurStrength = new OptionInstance<>(
            "Blur Strength", OptionInstance.noTooltip(),
            (caption, value) -> Component.literal("Blur Strength: " + value + "%"),
            new OptionInstance.IntRange(0, 100), VisibilityConfig.getMotionBlurStrength(),
            VisibilityConfig::setMotionBlurStrength);
        list.addSmall(smoothCamera, smoothingStrength);
        list.addSmall(motionBlur, blurStrength);
    }
}
