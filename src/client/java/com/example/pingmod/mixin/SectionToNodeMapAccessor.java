package com.example.pingmod.mixin;

import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets = "net.minecraft.client.renderer.SectionOcclusionGraph$SectionToNodeMap")
public interface SectionToNodeMapAccessor {
    @Invoker("get")
    SectionOcclusionGraph.Node pingmod$getNode(SectionRenderDispatcher.RenderSection section);
}
