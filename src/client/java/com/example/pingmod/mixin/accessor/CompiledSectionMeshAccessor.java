package com.example.pingmod.mixin.accessor;

import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CompiledSectionMesh.class)
public interface CompiledSectionMeshAccessor {
    @Accessor("visibilitySet")
    VisibilitySet pingmod$visibility();
}
