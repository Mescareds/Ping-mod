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
                    .addOption(builder.createBooleanOption(Identifier.parse("pingmod:particle_culling"))
                        .setName(Component.translatable("options.pingmod.particleCulling"))
                        .setTooltip(Component.translatable("options.pingmod.particleCulling.tooltip"))
                        .setDefaultValue(false)
                        .setBinding(ParticleCullingConfig::setEnabled, ParticleCullingConfig::isEnabled)
                        .setStorageHandler(() -> {})
                    )
                    .addOption(builder.createBooleanOption(Identifier.parse("pingmod:six_face_block_check"))
                        .setName(Component.translatable("options.pingmod.sixFaceBlockCheck"))
                        .setTooltip(Component.translatable("options.pingmod.sixFaceBlockCheck.tooltip"))
                        .setDefaultValue(false)
                        .setBinding(VisibilityConfig::setSixFaceBlockCheckEnabled, VisibilityConfig::isSixFaceBlockCheckEnabled)
                        .setStorageHandler(() -> {})
                    )
                    .addOption(builder.createBooleanOption(Identifier.parse("pingmod:block_entity_culling"))
                        .setName(Component.translatable("options.pingmod.blockEntityCulling"))
                        .setTooltip(Component.translatable("options.pingmod.blockEntityCulling.tooltip"))
                        .setDefaultValue(false)
                        .setBinding(VisibilityConfig::setBlockEntityCullingEnabled, VisibilityConfig::isBlockEntityCullingEnabled)
                        .setStorageHandler(() -> {})
                    )
                    .addOption(builder.createBooleanOption(Identifier.parse("pingmod:mob_occlusion"))
                        .setName(Component.translatable("options.pingmod.mobOcclusion"))
                        .setTooltip(Component.translatable("options.pingmod.mobOcclusion.tooltip"))
                        .setDefaultValue(false)
                        .setBinding(VisibilityConfig::setMobOcclusionEnabled, VisibilityConfig::isMobOcclusionEnabled)
                        .setStorageHandler(() -> {})
                    )
                )
                .addOptionGroup(builder.createOptionGroup()
                    .addOption(builder.createBooleanOption(Identifier.parse("pingmod:leaf_culling"))
                        .setName(Component.literal("Leaf Culling"))
                        .setTooltip(Component.literal("Experimental leaf face culling. May change leaf appearance."))
                        .setDefaultValue(false)
                        .setBinding(VisibilityConfig::setLeafCullingEnabled, VisibilityConfig::isLeafCullingEnabled)
                        .setStorageHandler(() -> {})
                    )
                )
                .addOptionGroup(builder.createOptionGroup()
                    .addOption(builder.createBooleanOption(Identifier.parse("pingmod:adaptive_render_distance"))
                        .setName(Component.literal("Automatic Render Distance"))
                        .setTooltip(Component.literal("Reduces render distance under heap pressure. Optional; changes viewing distance."))
                        .setDefaultValue(false)
                        .setBinding(MemoryConfig::setAdaptiveRenderDistanceEnabled, MemoryConfig::isAdaptiveRenderDistanceEnabled)
                        .setStorageHandler(() -> {})
                    )
                )
            );
    }
}
