package com.example.pingmod.mixin;

import com.example.pingmod.client.TerrainListSizes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelRenderer.class)
abstract class TerrainListMixin {
    @Unique private final TerrainListSizes pingmod$sizes = new TerrainListSizes();
    @Unique private ChunkSectionLayer[] pingmod$order;

    @Redirect(method = "prepareChunkRenders", at = @At(value = "NEW", target = "()Ljava/util/ArrayList;"), allow = 1)
    private ArrayList<?> pingmod$sections() {
        return pingmod$sizes.begin();
    }

    // Only the first ArrayList goes to extractSectionDrawGroups. The two
    // later lists hold indirect draw data with unrelated lifetimes and sizes.
    @Redirect(method = "prepareChunkRendersIndirect", at = @At(value = "NEW",
            target = "()Ljava/util/ArrayList;", ordinal = 0), require = 1, allow = 1)
    private ArrayList<?> pingmod$indirectSections() {
        return pingmod$sizes.begin();
    }

    @Redirect(method = "extractSectionDrawGroups", at = @At(value = "NEW", target = "()Ljava/util/ArrayList;"), allow = 1)
    private ArrayList<?> pingmod$group() {
        return pingmod$sizes.group();
    }

    @Inject(method = "extractSectionDrawGroups", at = @At("RETURN"))
    private void pingmod$rememberSizes(boolean translucent, List<?> sections, Map<?, ?> groups,
            CallbackInfoReturnable<Integer> result) {
        pingmod$sizes.finish(sections.size());
    }

    // This loop only iterates the enum. Initialize on first use, after pipeline setup.
    @Redirect(method = "extractSectionDrawGroups", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;values()[Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;"))
    private ChunkSectionLayer[] pingmod$layers() {
        if (pingmod$order == null) pingmod$order = ChunkSectionLayer.values();
        return pingmod$order;
    }
}
