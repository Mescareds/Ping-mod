package com.example.pingmod.client;

import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.network.chat.Component;

/** Share bindings, not option instances: each menu reads the latest saved values when opened. */
public final class PingOptions {
    private PingOptions() {}

    public record Toggle(String id, String key, boolean defaultValue, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        public OptionInstance<Boolean> option() {
            return OptionInstance.createBoolean(key, OptionInstance.cachedConstantTooltip(Component.translatable(key + ".tooltip")),
                getter.get(), setter::accept);
        }
    }

    public record Slider(String id, String key, int min, int max, int defaultValue, String unit,
                         Supplier<Integer> getter, Consumer<Integer> setter) {
        public OptionInstance<Integer> option() {
            return new OptionInstance<>(key, OptionInstance.cachedConstantTooltip(Component.translatable(key + ".tooltip")),
                (caption, value) -> Component.translatable("options.pingmod.value", caption, value + unit),
                new OptionInstance.IntRange(min, max), getter.get(), setter::accept);
        }
    }

    public static final Toggle SECTION = new Toggle("section_render_cache", "options.pingmod.sectionRenderCache", false,
        VisibilityConfig::isSectionRenderCacheEnabled, VisibilityConfig::setSectionRenderCacheEnabled);
    public static final Toggle LEAVES = new Toggle("leaf_culling", "options.pingmod.leafCulling", false,
        VisibilityConfig::isLeafCullingEnabled, VisibilityConfig::setLeafCullingEnabled);
    public static final Toggle BLOCKS = new Toggle("six_face_block_check", "options.pingmod.sixFaceBlockCheck", false,
        VisibilityConfig::isSixFaceBlockCheckEnabled, VisibilityConfig::setSixFaceBlockCheckEnabled);
    public static final Toggle BLOCK_ENTITIES = new Toggle("block_entity_culling", "options.pingmod.blockEntityCulling", false,
        VisibilityConfig::isBlockEntityCullingEnabled, VisibilityConfig::setBlockEntityCullingEnabled);
    public static final Toggle REAR = new Toggle("rear_culling", "options.pingmod.rearCulling", true,
        VisibilityConfig::isRearCullingEnabled, VisibilityConfig::setRearCullingEnabled);
    public static final Toggle MOBS = new Toggle("mob_occlusion", "options.pingmod.mobOcclusion", false,
        VisibilityConfig::isMobOcclusionEnabled, VisibilityConfig::setMobOcclusionEnabled);
    public static final Toggle PARTICLES = new Toggle("particle_culling", "options.pingmod.particleCulling", false,
        ParticleCullingConfig::isEnabled, ParticleCullingConfig::setEnabled);
    public static final Toggle INVENTORY = new Toggle("inventory_cache", "options.pingmod.inventoryStaticLayerCache", false,
        VisibilityConfig::isInventoryStaticLayerCacheEnabled, VisibilityConfig::setInventoryStaticLayerCacheEnabled);
    public static final Toggle LITHIUM = new Toggle("entity_optimizations", "options.pingmod.lithium", true,
        LithiumToggle::isEnabled, value -> {
            if (LithiumToggle.isEnabled() != value) LithiumToggle.toggle();
        });
    public static final Toggle RAM = new Toggle("startup_ram", "options.pingmod.memoryBoost", false,
        MemoryConfig::isEnabled, MemoryConfig::setEnabled);
    public static final Toggle SMOOTH = new Toggle("smooth_camera", "options.pingmod.smoothCamera", false,
        VisibilityConfig::isSmoothCameraEnabled, VisibilityConfig::setSmoothCameraEnabled);
    public static final Toggle BLUR = new Toggle("motion_blur", "options.pingmod.motionBlur", false,
        VisibilityConfig::isMotionBlurEnabled, VisibilityConfig::setMotionBlurEnabled);
    public static final Slider SMOOTH_STRENGTH = new Slider("smooth_camera_strength", "options.pingmod.smoothStrength",
        0, 100, 20, "%", VisibilityConfig::getSmoothCameraStrength, VisibilityConfig::setSmoothCameraStrength);
    public static final Slider BLUR_STRENGTH = new Slider("motion_blur_strength", "options.pingmod.blurStrength",
        0, 100, 15, "%", VisibilityConfig::getMotionBlurStrength, VisibilityConfig::setMotionBlurStrength);

    public static Slider ramTarget() {
        int max = MemoryConfig.getRecommendedMaximumGb();
        return new Slider("startup_ram_target", "options.pingmod.memoryTarget", 2, max, Math.min(4, max), " GB",
            MemoryConfig::getTargetGb, MemoryConfig::setTargetGb);
    }

    public static void addCameraOptions(OptionsList list) {
        list.addSmall(SMOOTH.option(), SMOOTH_STRENGTH.option());
        list.addSmall(BLUR.option(), BLUR_STRENGTH.option());
    }
}
