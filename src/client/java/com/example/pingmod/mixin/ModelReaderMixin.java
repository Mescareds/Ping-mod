package com.example.pingmod.mixin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ModelManager.class)
abstract class ModelReaderMixin {
    // Most model JSON files fit in one small read. The vanilla caller still parses
    // the entire UTF-8 stream and closes it, including on invalid resource packs.
    @Redirect(method = "lambda$loadBlockModels$2", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/packs/resources/Resource;openAsReader()Ljava/io/BufferedReader;"))
    private static BufferedReader pingmod$openModel(Resource resource) throws IOException {
        return new BufferedReader(new InputStreamReader(resource.open(), StandardCharsets.UTF_8), 1024);
    }
}
