package verify;

import com.example.pingmod.client.CoveredBlockCheck;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Locale;
import java.util.Random;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.core.BlockPos;

import static verify.SectionChecks.*;

final class GraphChecks {
    private static final int VOLUME = 4096;
    private static final Field VISITED;
    static {
        try {
            VISITED = VisGraph.class.getDeclaredField("bitSet");
            VISITED.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private enum Scene { HILLS, WALL, TUNNELS, CHECKER, CAVES, LAYERS, DENSE, RANDOM }

    private static BitSet layout(Scene scene, Random random) {
        var cells = new BitSet(VOLUME);
        int cut = 1 + random.nextInt(14);
        int density = random.nextInt(101);
        for (int i = 0; i < VOLUME; i++) {
            int x = i & 15, z = (i >> 4) & 15, y = i >> 8;
            boolean solid = switch (scene) {
                case HILLS -> y <= 6 + (x >> 2) + (z >> 2) + random.nextInt(2);
                case WALL -> x == cut;
                case TUNNELS -> x != cut && (y != cut || z == 7);
                case CHECKER -> ((x + y + z) & 1) == 0;
                case CAVES -> random.nextBoolean();
                case LAYERS -> x % 5 == 0 || z % 4 == 0 || y % 6 == 0;
                case DENSE -> random.nextInt(100) < 97;
                case RANDOM -> random.nextInt(100) < density;
            };
            if (solid) cells.set(i);
        }
        return cells;
    }

    private static VisGraph graph(BitSet input) {
        var graph = new VisGraph();
        var p = new BlockPos.MutableBlockPos();
        for (int i = input.nextSetBit(0); i >= 0; i = input.nextSetBit(i + 1)) {
            graph.setOpaque(p.set((i & 15) - 32, (i >> 8) - 48, ((i >> 4) & 15) + 16));
        }
        return graph;
    }

    private static void compare(Region region, BitSet cells) throws Exception {
        var original = graph(cells);
        var updated = graph(cells);
        check(!CoveredBlockCheck.hasActiveCompile(), "leaked compile scope");
        var reference = original.resolve();
        CoveredBlockCheck.beginCompile(region, BASE, true, false);
        try {
            var result = updated.resolve();
            for (var a : FACES) for (var b : FACES) {
                check(result.visibilityBetween(a, b) == reference.visibilityBetween(a, b), "visibility mismatch");
            }
            check(VISITED.get(original).equals(VISITED.get(updated)), "visited set mismatch");
        } finally {
            CoveredBlockCheck.endCompile();
        }
    }

    static void run(int count, int batches) throws Exception {
        var region = new Region(new Snapshot());
        var random = new Random(436);
        for (int n : new int[]{0, 1, 255, 256, 257, 4095, 4096}) {
            var bits = new BitSet(VOLUME);
            bits.set(0, n);
            compare(region, bits);
            bits.flip(0, VOLUME);
            compare(region, bits);
        }
        // One-block tunnels between opposite faces, including both ends of each packed row.
        for (int axis : new int[]{1, 16, 256}) {
            for (int offset = 0; offset < 256; offset++) {
                int start = axis == 1 ? offset << 4 : axis == 16 ? (offset & 15) | (offset & 240) << 4 : offset;
                var tunnel = new BitSet(VOLUME);
                tunnel.set(0, VOLUME);
                for (int i = 0; i < 16; i++) tunnel.clear(start + i * axis);
                compare(region, tunnel);
            }
        }
        var scenes = Scene.values();
        for (int i = 0; i < count; i++) {
            var bits = layout(scenes[i % scenes.length], random);
            int flips = random.nextInt(96);
            for (int k = 0; k < flips; k++) bits.flip(random.nextInt(VOLUME));
            compare(region, bits);
        }
        System.out.println("PASS " + (count + 782L) + " connectivity graphs, all 36 entries and visited bits");
        if (batches > 0) {
            for (var scene : scenes) benchmark(region, scene, batches);
        }
    }

    private static void benchmark(Region region, Scene scene, int batches) throws Exception {
        var random = new Random(433);
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        check(bean.isThreadAllocatedMemoryEnabled(), "JDK thread allocation counters unavailable");
        int size = 256;
        var inputs = new BitSet[size];
        var graphs = new VisGraph[size];
        var visited = new BitSet[size];
        for (int i = 0; i < size; i++) {
            inputs[i] = layout(scene, random);
            graphs[i] = graph(inputs[i]);
            visited[i] = (BitSet) VISITED.get(graphs[i]);
        }
        var time = new long[2][batches];
        var bytes = new long[2][batches];
        for (int round = -4; round < batches; round++) {
            int expected = -1;
            for (int k = 0; k < 2; k++) {
                int mode = (k + round) & 1;
                for (int i = 0; i < size; i++) {
                    visited[i].clear();
                    visited[i].or(inputs[i]);
                }
                if (mode == 1) CoveredBlockCheck.beginCompile(region, BASE, true, false);
                try {
                    long used = bean.getCurrentThreadAllocatedBytes();
                    long start = System.nanoTime();
                    int sum = 0;
                    for (var graph : graphs) {
                        var result = graph.resolve();
                        for (var a : FACES) for (var b : FACES) if (result.visibilityBetween(a, b)) sum++;
                    }
                    long elapsed = System.nanoTime() - start;
                    long allocated = bean.getCurrentThreadAllocatedBytes() - used;
                    if (round >= 0) {
                        time[mode][round] = elapsed;
                        bytes[mode][round] = allocated;
                    }
                    if (expected != -1) check(sum == expected, "benchmark checksum");
                    expected = sum;
                } finally {
                    if (mode == 1) CoveredBlockCheck.endCompile();
                }
            }
        }
        for (int mode = 0; mode < 2; mode++) {
            Arrays.sort(time[mode]);
            Arrays.sort(bytes[mode]);
        }
        int mid = batches / 2;
        System.out.printf(Locale.ROOT, "MEASURE %s vanilla_us=%.3f cache_us=%.3f vanilla_bytes=%.1f cache_bytes=%.1f%n",
                scene, time[0][mid] / (1000.0 * size), time[1][mid] / (1000.0 * size),
                bytes[0][mid] / (double) size, bytes[1][mid] / (double) size);
        if (scene == Scene.CHECKER) check(bytes[1][mid] < bytes[0][mid] / 10, "optimized path did not run");
    }
}
