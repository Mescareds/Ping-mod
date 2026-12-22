package com.example.pingmod.mixin;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuiGraphicsExtractor.class)
abstract class GuiSnapshotMixin {
    @Unique private Matrix3x2f pingmod$lastPose;
    @Unique private TextureSetup pingmod$lastTexture;

    // Queued fills and sprites retain their read-only pose. Never mutate an earlier snapshot.
    @Redirect(method = "innerFill",
            at = @At(value = "NEW", target = "(Lorg/joml/Matrix3x2fc;)Lorg/joml/Matrix3x2f;"))
    private Matrix3x2f pingmod$fillPose(Matrix3x2fc pose) {
        return pingmod$snapshot(pose);
    }

    @Redirect(method = "innerBlit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIFFFFI)V",
            at = @At(value = "NEW", target = "(Lorg/joml/Matrix3x2fc;)Lorg/joml/Matrix3x2f;"))
    private Matrix3x2f pingmod$blitPose(Matrix3x2fc pose) {
        return pingmod$snapshot(pose);
    }

    @Unique
    private Matrix3x2f pingmod$snapshot(Matrix3x2fc pose) {
        Matrix3x2f last = pingmod$lastPose;
        if (last != null && last.m00 == pose.m00() && last.m01 == pose.m01()
                && last.m10 == pose.m10() && last.m11 == pose.m11()
                && last.m20 == pose.m20() && last.m21 == pose.m21()) {
            return last;
        }
        return pingmod$lastPose = new Matrix3x2f(pose);
    }

    @Redirect(method = "innerBlit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIFFFFI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/TextureSetup;singleTexture(Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;)Lnet/minecraft/client/gui/render/TextureSetup;"))
    private TextureSetup pingmod$texture(GpuTextureView view, GpuSampler sampler) {
        TextureSetup last = pingmod$lastTexture;
        if (last != null && last.texure0() == view && last.sampler0() == sampler) {
            return last;
        }
        return pingmod$lastTexture = TextureSetup.singleTexture(view, sampler);
    }
}
