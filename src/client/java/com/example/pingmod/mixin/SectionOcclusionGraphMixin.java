package com.example.pingmod.mixin;

import com.example.pingmod.client.SectionVisibilityRayCache;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.phys.Vec3;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Queue;
import java.util.function.Consumer;

@Mixin(SectionOcclusionGraph.class)
abstract class SectionOcclusionGraphMixin {
    @Shadow
    private ViewArea viewArea;

    @Inject(method = "runUpdates", at = @At("HEAD"), require = 0)
    private void pingmod$beginRayCache(
        @Coerce Object storage,
        Vec3 cameraPos,
        Queue<?> queue,
        boolean smartCull,
        Consumer<?> onSectionAdded,
        LongOpenHashSet emptySections,
        LongOpenHashSet loadedChunks,
        CallbackInfo ci
    ) {
        Object nodeMap = ((SectionGraphStorageAccessor) storage).pingmod$getSectionToNodeMap();
        SectionVisibilityRayCache.begin(this.viewArea, nodeMap, cameraPos, smartCull);
    }

    @Inject(method = "runUpdates", at = @At("RETURN"), require = 0)
    private void pingmod$endRayCache(
        @Coerce Object storage,
        Vec3 cameraPos,
        Queue<?> queue,
        boolean smartCull,
        Consumer<?> onSectionAdded,
        LongOpenHashSet emptySections,
        LongOpenHashSet loadedChunks,
        CallbackInfo ci
    ) {
        SectionVisibilityRayCache.end();
    }

    @Redirect(
        method = "runUpdates",
        at = @At(
            value = "INVOKE",
            target = "Lorg/joml/Vector3d;distanceSquared(DDD)D"
        ),
        require = 0
    )
    private double pingmod$reuseVisibilityRay(Vector3d point, double cameraX, double cameraY, double cameraZ) {
        return SectionVisibilityRayCache.distanceSquared(point, cameraX, cameraY, cameraZ);
    }
}
