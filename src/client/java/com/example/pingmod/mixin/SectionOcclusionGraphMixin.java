package com.example.pingmod.mixin;

import net.minecraft.client.renderer.SectionOcclusionGraph;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Keep Minecraft's section visibility graph untouched.
 *
 * Vanilla already performs camera-based section occlusion using each compiled
 * section's VisGraph/VisibilitySet data. The former Ping Mod ray-cache redirect
 * replaced a pure Vector3d distance query with stateful logic that could mutate
 * the caller's Vector3d and return cached traversal results. That is unsafe for
 * the graph's visibility walk, so retain the vanilla implementation.
 */
@Mixin(SectionOcclusionGraph.class)
abstract class SectionOcclusionGraphMixin {
}
