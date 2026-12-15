package com.example.pingmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.client.renderer.SectionOcclusionGraph$GraphStorage")
public interface SectionGraphStorageAccessor {
    @Accessor("sectionToNodeMap")
    Object pingmod$getSectionToNodeMap();
}
