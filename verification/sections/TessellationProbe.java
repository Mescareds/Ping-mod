package verify;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.render.AltModelBlockRenderer;
import net.minecraft.client.color.block.BlockColors;

/** Count the real calls from Fabric. Stop at the renderer boundary so no live GPU or client is needed. */
public final class TessellationProbe implements Renderer {
    @Override
    public AltModelBlockRenderer altModelBlockRenderer(boolean ao, boolean cull, BlockColors colors) {
        return (output, x, y, z, level, pos, state, model, seed) -> SectionChecks.record(level, pos, state);
    }

    @Override
    public QuadEmitter quadEmitter(Consumer<? super MutableQuadView> consumer) { return null; }

    @Override
    public MutableMesh mutableMesh() { throw new UnsupportedOperationException(); }
}
