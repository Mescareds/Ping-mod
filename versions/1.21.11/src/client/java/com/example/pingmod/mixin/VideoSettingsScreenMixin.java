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
    private void pingmod$addCoveredBlocksOption(CallbackInfo ci) {
        OptionsList list = ((OptionsSubScreenAccessor) (Object) this).pingmod$getList();
        if (list == null) {
            return;
        }

        OptionInstance<Boolean> sectionCacheOption = OptionInstance.createBoolean(
            "options.pingmod.sectionRenderCache",
            VisibilityConfig.isSectionRenderCacheEnabled(),
            VisibilityConfig::setSectionRenderCacheEnabled
        );
        OptionInstance<Boolean> sixFaceOption = OptionInstance.createBoolean(
            "options.pingmod.sixFaceBlockCheck",
            VisibilityConfig.isSixFaceBlockCheckEnabled(),
            VisibilityConfig::setSixFaceBlockCheckEnabled
        );
        OptionInstance<Boolean> blockEntityOption = OptionInstance.createBoolean(
            "options.pingmod.blockEntityCulling",
            VisibilityConfig.isBlockEntityCullingEnabled(),
            VisibilityConfig::setBlockEntityCullingEnabled
        );
        OptionInstance<Boolean> mobOption = OptionInstance.createBoolean(
            "options.pingmod.mobOcclusion",
            VisibilityConfig.isMobOcclusionEnabled(),
            VisibilityConfig::setMobOcclusionEnabled
        );
        OptionInstance<Boolean> particleOption = OptionInstance.createBoolean(
            "options.pingmod.particleCulling",
            ParticleCullingConfig.isEnabled(),
            ParticleCullingConfig::setEnabled
        );
        list.addSmall(List.of(new StringWidget(310, 20, Component.literal("Ping Mod"), Minecraft.getInstance().font)));
        list.addSmall(sectionCacheOption, sixFaceOption);
        list.addSmall(blockEntityOption, mobOption);
        list.addSmall(particleOption);
    }
}
