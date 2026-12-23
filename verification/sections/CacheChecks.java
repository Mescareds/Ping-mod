package verify;

import com.example.pingmod.client.CoveredBlockCheck;
import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static verify.SectionChecks.*;

final class CacheChecks {
    static void run() throws Exception {
        options(true, false);
        checkPaddedVolume();
        options(true, true);
        checkParallelBuilds();
        checkPartialFaces();
        checkCancellation();
        checkNesting();
    }

    private static void checkPartialFaces() {
        var states = new ArrayList<BlockState>();
        for (var block : java.util.List.of(Blocks.STONE_SLAB, Blocks.OAK_STAIRS, Blocks.STONE_STAIRS,
                Blocks.BRICK_STAIRS, Blocks.COBBLESTONE_STAIRS, Blocks.OAK_SLAB, Blocks.OAK_TRAPDOOR)) {
            for (var state : block.getStateDefinition().getPossibleStates()) {
                if (state.getFluidState().isEmpty()) states.add(state);
            }
        }
        check(states.size() > 128, "insufficient state variety");
        var region = new Region(new Snapshot());
        var random = new Random(437);
        for (int section = 0; section < 64; section++) {
            for (int i = 0; i < region.snapshot.states.length; i++) {
                // Alternate narrow and broad palettes to exercise both hits and slot replacement.
                int limit = section % 2 == 0 ? 4 : states.size();
                region.snapshot.states[i] = random.nextInt(3) == 0 ? STONE : states.get(random.nextInt(limit));
            }
            verify(region, true, true);
        }
        System.out.println("PASS 64 partial-block sections with " + states.size() + " non-waterlogged states");
    }

    private static void checkPaddedVolume() {
        var copy = new Snapshot();
        var region = new Region(copy);
        var origin = BASE.origin();
        var cursor = new BlockPos.MutableBlockPos();
        var water = Blocks.WATER.defaultBlockState();
        for (int i = 0; i < copy.states.length; i++) {
            copy.states[i] = i % 3 == 0 ? water : i % 3 == 1 ? STONE : AIR;
        }
        CoveredBlockCheck.beginCompile(region, BASE, true, false);
        try {
            for (int pass = 0; pass < 2; pass++) {
                for (int y = -1; y <= 16; y++) for (int z = -1; z <= 16; z++) for (int x = -1; x <= 16; x++) {
                    cursor.setWithOffset(origin, x, y, z);
                    var state = copy.states[id(x, y, z)];
                    if ((x & 1) == 0) check(region.getFluidState(cursor) == state.getFluidState(), "fluid first");
                    check(region.getBlockState(cursor) == state, "padded state");
                    check(region.getFluidState(cursor) == state.getFluidState(), "padded fluid");
                }
                check(copy.reads == 5832, "expected one read per padded slot");
            }
            int before = copy.reads;
            for (var d : FACES) {
                cursor.setWithOffset(origin.offset(8, 8, 8), d.getStepX() * 10, d.getStepY() * 10, d.getStepZ() * 10);
                check(region.getBlockState(cursor) == AIR, "outside read");
                check(region.getBlockState(cursor) == AIR, "outside repeat");
            }
            check(copy.reads - before == 12, "out-of-cache position was reused");
        } finally {
            CoveredBlockCheck.endCompile();
        }
        System.out.println("PASS 5832 padded positions, block/fluid reuse and six outside boundaries");
    }

    private static void checkCancellation() {
        var copy = new Snapshot();
        var region = new Region(copy);
        copy.fill(STONE, STONE);
        for (int failAt : new int[]{1, 2}) {
            copy.reads = 0;
            copy.cancelAt = failAt;
            try {
                new SectionCompiler(false, false, MODELS, null, null).compile(BASE, region, null, null);
                throw new AssertionError("cancellation did not propagate at snapshot read " + failAt);
            } catch (CancellationException expected) {
                check(copy.reads == failAt, "unexpected cancellation");
            } finally {
                copy.cancelAt = -1;
            }
        }
        copy.fill(GLASS, AIR);
        check(region.getBlockState(BASE.origin()) == GLASS, "stale state after cancellation");
        verify(region, true, true);
        System.out.println("PASS cancellation, cleanup and rebuild on the same worker and region");
    }

    private static void checkParallelBuilds() throws Exception {
        try (var pool = Executors.newFixedThreadPool(4)) {
            var futures = new ArrayList<Future<?>>();
            for (int t = 0; t < 4; t++) {
                final int seed = 1001 + t;
                futures.add(pool.submit(() -> {
                    var copy = new Snapshot();
                    var region = new Region(copy);
                    var random = new Random(seed);
                    for (int i = 0; i < 32; i++) {
                        copy.randomize(random);
                        verify(region, true, true);
                    }
                }));
            }
            for (var future : futures) future.get();
        }
        System.out.println("PASS 128 mixed sections on four workers");
    }

    private static void checkNesting() {
        var outer = new Region(new Snapshot());
        var inner = new Region(new Snapshot());
        outer.snapshot.fill(STONE, AIR);
        inner.snapshot.fill(GLASS, AIR);
        var pos = BASE.origin();
        CoveredBlockCheck.beginCompile(outer, BASE, true, true);
        try {
            check(CoveredBlockCheck.isSectionCacheActive(), "missing section cache");
            check(outer.getBlockState(pos) == STONE, "outer state");
            check(inner.getBlockState(pos) == GLASS, "region isolation");
            for (int flags : new int[]{3, 2, 1, 0}) {
                CoveredBlockCheck.beginCompile(inner, BASE, (flags & 1) != 0, (flags & 2) != 0);
                try {
                    check(CoveredBlockCheck.isSectionCacheActive() == ((flags & 1) != 0), "inner graph option");
                    check(inner.getBlockState(pos) == GLASS, "inner state");
                } finally {
                    CoveredBlockCheck.endCompile();
                }
                check(outer.getBlockState(pos) == STONE, "outer state after nested compile");
                check(CoveredBlockCheck.isSectionCacheActive(), "outer graph option");
                check(outer.snapshot.reads == 1, "lost outer cache after nested settings " + flags);
            }
        } finally {
            CoveredBlockCheck.endCompile();
        }
        check(!CoveredBlockCheck.isSectionCacheActive(), "cache leaked outside build");
        System.out.println("PASS nested builds and independent regions for all settings");
    }
}
