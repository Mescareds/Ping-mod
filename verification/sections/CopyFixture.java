package verify.fixture;

import java.util.Map;
import net.minecraft.client.renderer.chunk.SectionCopy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Allow the in-memory snapshot subclass to be constructed without creating a server.
@Mixin(SectionCopy.class)
abstract class CopyFixture {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;getLevel()Lnet/minecraft/world/level/Level;"))
    private Level level(LevelChunk chunk) { return null; }

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;isDebug()Z"))
    private boolean debug(Level level) { return false; }

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;getBlockEntities()Ljava/util/Map;"))
    private Map<?, ?> entities(LevelChunk chunk) { return Map.of(); }

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    private LevelChunkSection[] sections(LevelChunk chunk) { return new LevelChunkSection[0]; }
}
