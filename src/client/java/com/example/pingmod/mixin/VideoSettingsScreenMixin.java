package com.example.pingmod.mixin;

import com.example.pingmod.client.PingOptions;
import com.example.pingmod.mixin.accessor.OptionsSubScreenAccessor;
import net.minecraft.client.Minecraft;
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

        list.addSmall(List.of(new StringWidget(310, 20, Component.literal("Ping Mod"), Minecraft.getInstance().font)));
        list.addSmall(PingOptions.LEAVES.option(), PingOptions.BLOCKS.option());
        list.addSmall(PingOptions.BLOCK_ENTITIES.option(), PingOptions.MOBS.option());
        list.addSmall(PingOptions.PARTICLES.option(), PingOptions.INVENTORY.option());
        list.addSmall(PingOptions.LITHIUM.option(), PingOptions.RAM.option());
        var target = PingOptions.ramTarget();
        if (target.max() > target.min()) list.addSmall(PingOptions.SECTION.option(), target.option());
        else list.addSmall(PingOptions.SECTION.option());
        list.addSmall(PingOptions.REAR.option());
        PingOptions.addCameraOptions(list);
    }
}
