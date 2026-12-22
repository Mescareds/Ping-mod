package com.example.pingmod.mixin;

import com.mojang.blaze3d.platform.TextureUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(TextureUtil.class)
abstract class TextureReadBufferMixin {
    // Unknown-length streams start small. Vanilla doubles capacity until EOF,
    // and continues to size seekable resources from their exact byte length.
    @ModifyConstant(method = "readResource(Ljava/io/InputStream;)Ljava/nio/ByteBuffer;",
        constant = @Constant(intValue = 8192), allow = 1)
    private static int pingmod$initialStreamCapacity(int original) {
        return 2048;
    }
}
