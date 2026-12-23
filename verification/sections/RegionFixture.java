package verify.fixture;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Only the test process has this mixin. Empty geometry needs no lighting or live client world.
@Mixin(RenderSectionRegion.class)
abstract class RegionFixture {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;cardinalLighting()Lnet/minecraft/world/level/CardinalLighting;"))
    private CardinalLighting lighting(ClientLevel level) { return null; }

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getLightEngine()Lnet/minecraft/world/level/lighting/LevelLightEngine;"))
    private LevelLightEngine engine(ClientLevel level) { return null; }
}
