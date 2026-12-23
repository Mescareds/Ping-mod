package verify;

import com.example.pingmod.client.VisibilityConfig;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.renderer.chunk.SectionCopy;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Runs the transformed 26.3 compiler with an in-memory snapshot and no GPU output. */
public final class SectionChecks {
    static final SectionPos BASE = SectionPos.of(-2, -3, 1);
    static final Direction[] FACES = Direction.values();
    static final BlockState STONE = Blocks.STONE.defaultBlockState();
    static final BlockState GLASS = Blocks.GLASS.defaultBlockState();
    static final BlockState AIR = Blocks.AIR.defaultBlockState();
    static final BlockState[] PALETTE = {STONE, GLASS, AIR, Blocks.ICE.defaultBlockState(),
            Blocks.TINTED_GLASS.defaultBlockState(), Blocks.STONE_SLAB.defaultBlockState(),
            Blocks.OAK_STAIRS.defaultBlockState(), Blocks.DIRT.defaultBlockState()};
    static final SingleVariant MODEL = new SingleVariant(new SimpleModelWrapper(QuadCollection.EMPTY, true, null));
    static final BlockStateModelSet MODELS = new BlockStateModelSet(Map.of(), MODEL);

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static int id(int x, int y, int z) {
        return (x + 1) + 18 * ((z + 1) + 18 * (y + 1));
    }

    static int id(BlockPos p) {
        return id(p.getX() - BASE.minBlockX(), p.getY() - BASE.minBlockY(), p.getZ() - BASE.minBlockZ());
    }

    static final class Snapshot extends SectionCopy {
        final BlockState[] states = new BlockState[18 * 18 * 18];
        int reads;
        int cancelAt = -1;

        Snapshot() { super(null, -1); }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            reads++;
            if (reads == cancelAt) throw new java.util.concurrent.CancellationException("test cancellation");
            int x = pos.getX() - BASE.minBlockX();
            int y = pos.getY() - BASE.minBlockY();
            int z = pos.getZ() - BASE.minBlockZ();
            if (x < -1 || x > 16 || y < -1 || y > 16 || z < -1 || z > 16) return AIR;
            return states[id(pos)];
        }

        void fill(BlockState inside, BlockState outside) {
            Arrays.fill(states, outside);
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                Arrays.fill(states, id(0, y, z), id(0, y, z) + 16, inside);
            }
        }

        void randomize(Random random) {
            for (int i = 0; i < states.length; i++) {
                states[i] = random.nextBoolean() ? STONE : PALETTE[random.nextInt(PALETTE.length)];
            }
        }
    }

    static final class Region extends RenderSectionRegion {
        final Snapshot snapshot;
        final BitSet seen = new BitSet(5832);
        int lookups;

        Region(Snapshot snapshot) {
            super(null, BASE.x() - 1, BASE.y() - 1, BASE.z() - 1, copies(snapshot));
            this.snapshot = snapshot;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            lookups++;
            return super.getBlockState(pos);
        }

        static SectionCopy[] copies(Snapshot snapshot) {
            var copies = new SectionCopy[27];
            Arrays.fill(copies, snapshot);
            return copies;
        }
    }

    public static void record(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        if (!(level instanceof Region region)) return;
        int index = id(pos);
        check(region.snapshot.states[index] == state, "stale center state");
        check(!region.seen.get(index), "duplicate tessellation");
        region.seen.set(index);
    }

    static void options(boolean cache, boolean faces) throws Exception {
        // A live Minecraft instance would rebuild the world from the menu setter.
        var flag = VisibilityConfig.class.getDeclaredField("sixFaceBlockCheckEnabled");
        flag.setAccessible(true);
        flag.setBoolean(null, faces);
        VisibilityConfig.setSectionRenderCacheEnabled(!cache);
        VisibilityConfig.setSectionRenderCacheEnabled(cache);
        check(VisibilityConfig.areCompileOptimizationsEnabled() == (cache || faces), "settings mismatch");
    }

    static BitSet expected(Snapshot snapshot, boolean faces) {
        var drawn = new BitSet(5832);
        var states = snapshot.states;
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int i = id(x, y, z);
            if (states[i].isAir()) continue;
            if (!faces) {
                drawn.set(i);
                continue;
            }
            for (Direction d : FACES) {
                int k = id(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
                if (Block.shouldRenderFace(states[i], states[k], d)) {
                    drawn.set(i);
                    break;
                }
            }
        }
        return drawn;
    }

    static void verify(Region region, boolean cache, boolean faces) {
        var snapshot = region.snapshot;
        snapshot.reads = 0;
        region.seen.clear();
        var results = new SectionCompiler(false, false, MODELS, null, null).compile(BASE, region, null, null);
        try {
            check(results.renderedLayers.isEmpty(), "fixture should emit no geometry");
            check(region.seen.equals(expected(snapshot, faces)), "incorrect set of rendered blocks");
            if (cache) check(snapshot.reads <= 4096 + 6 * 256, "repeated snapshot read");
        } finally {
            results.release();
        }
    }

    static void run(int rounds) throws Exception {
        for (int flags = 0; flags < 4; flags++) {
            boolean cache = (flags & 1) != 0;
            boolean faces = (flags & 2) != 0;
            options(cache, faces);
            var snapshot = new Snapshot();
            var region = new Region(snapshot);
            snapshot.fill(GLASS, AIR);
            verify(region, cache, faces);
            check(region.seen.cardinality() == (faces ? 1352 : 4096), "glass boundary");
            snapshot.fill(STONE, STONE);
            verify(region, cache, faces);
            check(region.seen.cardinality() == (faces ? 0 : 4096), "solid cover");
            snapshot.fill(AIR, GLASS);
            verify(region, cache, faces);
            var random = new Random(433);
            for (int i = 0; i < rounds; i++) {
                snapshot.randomize(random);
                verify(region, cache, faces);
            }
        }
        System.out.println("PASS transformed compiler, all four settings, " + (4L * (rounds + 3)) + " section builds");
    }
}
