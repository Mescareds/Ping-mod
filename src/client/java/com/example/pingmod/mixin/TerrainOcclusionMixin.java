package com.example.pingmod.mixin;

import com.example.pingmod.PingMod;
import com.example.pingmod.client.SectionVisibility;
import com.example.pingmod.client.TerrainOcclusion;
import com.example.pingmod.client.VisibilityConfig;
import com.example.pingmod.mixin.accessor.CompiledSectionMeshAccessor;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelRenderer.class)
abstract class TerrainOcclusionMixin {
    @Shadow @Final private LevelRenderState levelRenderState;
    @Shadow @Final private OptionsRenderState optionsRenderState;
    @Unique private final TerrainOcclusion pingmod$occlusion = new TerrainOcclusion();
    @Unique private final ObjectArrayList<RenderSection> pingmod$drawList = new ObjectArrayList<>();
    @Unique private boolean pingmod$disabled;

    // This read is inside the dispatcher's lock, shared by both terrain draw paths.
    // Leave the original list intact for updates, mesh builds and transparency sorting.
    @ModifyExpressionValue(method = "extractSectionDrawGroups", require = 0,
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/LevelRenderer;visibleSections:Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<RenderSection> pingmod$visibleTerrain(ObjectArrayList<RenderSection> visible) {
        if (pingmod$disabled || !VisibilityConfig.isSixFaceBlockCheckEnabled()
                || visible.size() < 2) return visible;
        CameraRenderState camera = levelRenderState.cameraRenderState;
        if (camera == null || !camera.initialized || !camera.smartCull
                || camera.isFrustumCaptured || camera.isPanoramicMode || camera.pos == null) return visible;
        try {
            Vec3 eye = camera.pos;
            pingmod$occlusion.begin(eye.x, eye.y, eye.z);
            long now = Util.getMillis();
            long fade = Util.toMillis(optionsRenderState.chunkSectionFadeInTime);
            pingmod$drawList.clear();
            pingmod$drawList.ensureCapacity(visible.size());
            for (int i = 0; i < visible.size(); i++) {
                RenderSection section = visible.get(i);
                SectionMesh current = section.getSectionMesh();
                // Only filter vanilla terrain. A replacement renderer may use
                // different layer and visibility semantics.
                if (current == CompiledSectionMesh.EMPTY || current == CompiledSectionMesh.UNCOMPILED) continue;
                if (!(current instanceof CompiledSectionMesh mesh)) return visible;
                if (!mesh.hasRenderableLayers()) continue;
                pingmod$drawList.add(section);
                // The dispatcher publishes a mesh only after its buffers finish uploading.
                if (!(((CompiledSectionMeshAccessor) (Object) mesh).pingmod$visibility()
                            instanceof SectionVisibility.WithOpacity mask)
                        || mesh.isEmpty(ChunkSectionLayer.SOLID)
                        || !(section.getVisibility(now, fade) >= 1.0f)
                        || !mesh.isVertexBufferUploaded(ChunkSectionLayer.SOLID)
                        || !mesh.isIndexBufferUploaded(ChunkSectionLayer.SOLID)) continue;
                BlockPos origin = section.getRenderOrigin();
                pingmod$occlusion.add(origin.getX(), origin.getY(), origin.getZ(), mask);
            }
            if (!pingmod$occlusion.prepare()) return pingmod$drawList;
            int keep = 0;
            int size = pingmod$drawList.size();
            for (int i = 0; i < size; i++) {
                RenderSection section = pingmod$drawList.get(i);
                BlockPos origin = section.getRenderOrigin();
                if (pingmod$occlusion.hidden(origin.getX(), origin.getY(), origin.getZ())) continue;
                if (keep != i) pingmod$drawList.set(keep, section);
                keep++;
            }
            if (keep != size) pingmod$drawList.removeElements(keep, size);
            return pingmod$drawList;
        } catch (RuntimeException ex) {
            pingmod$disabled = true;
            PingMod.LOGGER.warn("Could not check terrain coverage. Using Minecraft's draw list.", ex);
            return visible;
        } finally {
            pingmod$occlusion.end();
        }
    }

    @Inject(method = "extractSectionDrawGroups", at = @At("RETURN"), require = 0)
    private void pingmod$releaseDrawList(CallbackInfoReturnable<Integer> cir) {
        pingmod$drawList.clear();
    }
}
