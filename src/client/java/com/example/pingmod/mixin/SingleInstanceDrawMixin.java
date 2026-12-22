package com.example.pingmod.mixin;

import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only the zero-base-instance branches of the OpenGL backend reach these calls. */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder", remap = false)
abstract class SingleInstanceDrawMixin {
    @Redirect(method = "executeDraw", at = @At(value = "INVOKE",
        target = "Lorg/lwjgl/opengl/GL33C;glDrawElementsInstancedBaseVertex(IIIJII)V"), require = 0)
    private void pingmod$drawIndexed(int mode, int count, int type, long offset, int instances, int baseVertex) {
        if (instances != 1) {
            GL33C.glDrawElementsInstancedBaseVertex(mode, count, type, offset, instances, baseVertex);
        } else if (baseVertex == 0) {
            GL33C.glDrawElements(mode, count, type, offset);
        } else {
            GL33C.glDrawElementsBaseVertex(mode, count, type, offset, baseVertex);
        }
    }

    @Redirect(method = "executeDraw", at = @At(value = "INVOKE",
        target = "Lorg/lwjgl/opengl/GL33C;glDrawArraysInstanced(IIII)V"), require = 0)
    private void pingmod$drawArrays(int mode, int first, int count, int instances) {
        if (instances == 1) GL33C.glDrawArrays(mode, first, count);
        else GL33C.glDrawArraysInstanced(mode, first, count, instances);
    }
}
