package com.example.pingmod.client;

import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.BooleanOptionBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.IntegerOptionBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class PingModSodiumConfig implements ConfigEntryPoint {
    @Override
    public void registerConfigLate(ConfigBuilder builder) {
        var startup = builder.createOptionGroup()
            .addOption(toggle(builder, PingOptions.LITHIUM))
            .addOption(toggle(builder, PingOptions.RAM));
        var target = PingOptions.ramTarget();
        if (target.max() > target.min()) startup.addOption(slider(builder, target));

        builder.registerOwnModOptions()
            .addPage(builder.createOptionPage()
                .setName(Component.translatable("options.pingmod.sodiumPage"))
                .addOptionGroup(builder.createOptionGroup()
                    .addOption(toggle(builder, PingOptions.SECTION))
                    .addOption(toggle(builder, PingOptions.LEAVES))
                    .addOption(toggle(builder, PingOptions.BLOCKS))
                    .addOption(toggle(builder, PingOptions.BLOCK_ENTITIES))
                    .addOption(toggle(builder, PingOptions.MOBS))
                    .addOption(toggle(builder, PingOptions.REAR))
                    .addOption(toggle(builder, PingOptions.PARTICLES))
                    .addOption(toggle(builder, PingOptions.INVENTORY)))
                .addOptionGroup(builder.createOptionGroup()
                    .addOption(toggle(builder, PingOptions.SMOOTH))
                    .addOption(slider(builder, PingOptions.SMOOTH_STRENGTH))
                    .addOption(toggle(builder, PingOptions.BLUR))
                    .addOption(slider(builder, PingOptions.BLUR_STRENGTH)))
                .addOptionGroup(startup));
    }

    private static BooleanOptionBuilder toggle(ConfigBuilder builder, PingOptions.Toggle setting) {
        return builder.createBooleanOption(Identifier.parse("pingmod:" + setting.id()))
            .setName(Component.translatable(setting.key()))
            .setTooltip(Component.translatable(setting.key() + ".tooltip"))
            .setDefaultValue(setting.defaultValue())
            .setBinding(setting.setter(), setting.getter())
            .setStorageHandler(() -> {});
    }

    private static IntegerOptionBuilder slider(ConfigBuilder builder, PingOptions.Slider setting) {
        return builder.createIntegerOption(Identifier.parse("pingmod:" + setting.id()))
            .setName(Component.translatable(setting.key()))
            .setTooltip(Component.translatable(setting.key() + ".tooltip"))
            .setDefaultValue(setting.defaultValue())
            .setRange(setting.min(), setting.max(), 1)
            .setValueFormatter(value -> Component.literal(value + setting.unit()))
            .setBinding(setting.setter(), setting.getter())
            .setStorageHandler(() -> {});
    }
}
