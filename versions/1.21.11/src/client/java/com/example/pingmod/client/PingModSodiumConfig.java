package com.example.pingmod.client;

import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class PingModSodiumConfig implements ConfigEntryPoint {
    @Override
    public void registerConfigLate(ConfigBuilder builder) {
        builder.registerOwnModOptions()
            .addPage(builder.createOptionPage()
                .setName(Component.translatable("options.pingmod.sodiumPage"))
                .addOptionGroup(builder.createOptionGroup()
                    .addOption(builder.createBooleanOption(Identifier.fromNamespaceAndPath("pingmod", "particle_culling"))
                        .setName(Component.translatable("options.pingmod.particleCulling"))
                        .setTooltip(Component.translatable("options.pingmod.particleCulling.tooltip"))
                        .setDefaultValue(false)
                        .setBinding(ParticleCullingConfig::setEnabled, ParticleCullingConfig::isEnabled)
                        .setStorageHandler(() -> {})
                    )
                    .addOption(builder.createBooleanOption(Identifier.fromNamespaceAndPath("pingmod", "section_render_cache"))
                        .setName(Component.translatable("options.pingmod.sectionRenderCache"))
                        .setTooltip(Component.translatable("options.pingmod.sectionRenderCache.tooltip"))
                        .setDefaultValue(false)
                        .setBinding(VisibilityConfig::setSectionRenderCacheEnabled, VisibilityConfig::isSectionRenderCacheEnabled)
                        .setStorageHandler(() -> {})
                    )
                    .addOption(builder.createBooleanOption(Identifier.fromNamespaceAndPath("pingmod", "six_face_block_check"))
                        .setName(Component.translatable("options.pingmod.sixFaceBlockCheck"))
                        .setTooltip(Component.translatable("options.pingmod.sixFaceBlockCheck.tooltip"))
                        .setDefaultValue(false)
                        .setBinding(VisibilityConfig::setSixFaceBlockCheckEnabled, VisibilityConfig::isSixFaceBlockCheckEnabled)
                        .setStorageHandler(() -> {})
                    )
                    .addOption(builder.createBooleanOption(Identifier.fromNamespaceAndPath("pingmod", "block_entity_culling"))
                        .setName(Component.translatable("options.pingmod.blockEntityCulling"))
                        .setTooltip(Component.translatable("options.pingmod.blockEntityCulling.tooltip"))
                        .setDefaultValue(false)
                        .setBinding(VisibilityConfig::setBlockEntityCullingEnabled, VisibilityConfig::isBlockEntityCullingEnabled)
                        .setStorageHandler(() -> {})
                    )
                    .addOption(builder.createBooleanOption(Identifier.fromNamespaceAndPath("pingmod", "mob_occlusion"))
                        .setName(Component.translatable("options.pingmod.mobOcclusion"))
                        .setTooltip(Component.translatable("options.pingmod.mobOcclusion.tooltip"))
                        .setDefaultValue(false)
                        .setBinding(VisibilityConfig::setMobOcclusionEnabled, VisibilityConfig::isMobOcclusionEnabled)
                        .setStorageHandler(() -> {})
                    )
                )
            );
    }
}
