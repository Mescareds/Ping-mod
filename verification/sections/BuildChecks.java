package verify;

import com.example.pingmod.client.VisibilityConfig;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import java.util.IdentityHashMap;
import java.util.Random;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import static verify.SectionChecks.*;

final class BuildChecks {
    private static final BlockState OAK = Blocks.OAK_LEAVES.defaultBlockState();
    private static final BlockState BIRCH = Blocks.BIRCH_LEAVES.defaultBlockState();

    private enum Scene { AIR, STONE, GLASS, LEAVES, CANOPY, MIXED, EXPOSED, FOREST }

    private static final class CountModels extends IdentityHashMap<BlockState, BlockStateModel> {
        int lookups;
        @Override public BlockStateModel getOrDefault(Object state, BlockStateModel missing) {
            lookups++;
            return super.getOrDefault(state, missing);
        }
    }

    private static void leaves(boolean enabled) throws Exception {
        var field = VisibilityConfig.class.getDeclaredField("leafCullingEnabled");
        field.setAccessible(true);
        field.setBoolean(null, enabled);
    }

    static void run(int batches) throws Exception {
        var copy = new Snapshot();
        var region = new Region(copy);
        copy.fill(OAK, AIR);
        for (int flags = 0; flags < 16; flags++) {
            boolean cache = (flags & 1) != 0, faces = (flags & 2) != 0;
            boolean cull = (flags & 4) != 0, cutout = (flags & 8) != 0;
            options(cache, faces);
            leaves(cull);
            LeavesBlock.setCutoutLeaves(cutout);
            region.seen.clear();
            new SectionCompiler(false, cutout, MODELS, null, null).compile(BASE, region, null, null).release();
            int count = cull && !cutout ? 1352 : 4096;
            check(region.seen.cardinality() == count, "leaf option combination " + flags);
        }
        System.out.println("PASS all 16 cache, six-face, leaf and cutout setting combinations");
        options(true, true);
        leaves(true);
        LeavesBlock.setCutoutLeaves(false);
        for (var scene : Scene.values()) {
            var random = new Random(436);
            switch (scene) {
                case AIR -> copy.fill(AIR, AIR);
                case STONE -> copy.fill(STONE, STONE);
                case GLASS -> copy.fill(GLASS, AIR);
                case LEAVES -> copy.fill(OAK, AIR);
                case FOREST -> {
                    // Dense interlocking crowns with different distances from the trunk.
                    for (int i = 0; i < copy.states.length; i++) {
                        var leaf = random.nextBoolean() ? OAK : BIRCH;
                        copy.states[i] = random.nextInt(20) == 0 ? AIR
                            : leaf.setValue(LeavesBlock.DISTANCE, 1 + random.nextInt(7));
                    }
                }
                case MIXED -> copy.randomize(random);
                case EXPOSED -> {
                    for (int i = 0; i < copy.states.length; i++) {
                        copy.states[i] = random.nextBoolean() ? AIR : STONE;
                    }
                }
                case CANOPY -> {
                    for (int i = 0; i < copy.states.length; i++) {
                        copy.states[i] = switch (random.nextInt(10)) {
                            case 0, 1 -> AIR;
                            case 2, 3 -> BIRCH;
                            case 4 -> STONE;
                            default -> OAK;
                        };
                    }
                }
            }
            region.lookups = 0;
            verify(region, true, true);
            check(region.lookups == copy.reads, "repeated region lookup for " + scene);
            if (batches > 0) measure(scene, region, batches);
        }
        leaves(false);
        System.out.println("PASS exact submitted positions for air, stone, glass, leaves, mixed canopy, mixed and exposed terrain, dense forest");
    }

    private static void measure(Scene scene, Region region, int batches) {
        var counter = new CountModels();
        var compiler = new SectionCompiler(false, false, new BlockStateModelSet(counter, MODEL), null, null);
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        check(bean.isThreadAllocatedMemoryEnabled(), "thread allocation counters unavailable");
        long[] elapsed = new long[batches], bytes = new long[batches];
        final int count = 128;
        var expected = expected(region.snapshot, true);
        for (int batch = -6; batch < batches; batch++) {
            counter.lookups = region.lookups = region.snapshot.reads = 0;
            long used = bean.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            for (int j = 0; j < count; j++) {
                region.seen.clear();
                compiler.compile(BASE, region, null, null).release();
                check(expected.equals(region.seen), "terrain changed");
            }
            if (batch >= 0) {
                elapsed[batch] = System.nanoTime() - start;
                bytes[batch] = bean.getCurrentThreadAllocatedBytes() - used;
            }
        }
        Arrays.sort(elapsed);
        Arrays.sort(bytes);
        System.out.printf(Locale.ROOT,
                "MEASURE BUILD %s us=%.2f bytes=%.1f region=%d snapshot=%d models=%d submitted=%d%n",
                scene, elapsed[batches / 2] / (1000.0 * count), bytes[batches / 2] / (double) count,
                region.lookups / count, region.snapshot.reads / count, counter.lookups / count, expected.cardinality());
    }
}
