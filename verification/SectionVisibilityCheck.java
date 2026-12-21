import com.example.pingmod.client.SectionVisibility;
import java.util.BitSet;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.function.IntPredicate;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Run on the unmodified 26.3 client classpath, without a Mixin launcher. */
public final class SectionVisibilityCheck {
    private static final Direction[] FACES = Direction.values();

    static BitSet section(IntPredicate isSolid) {
        BitSet solid = new BitSet(4096);
        for (int i = 0; i < 4096; i++) if (isSolid.test(i)) solid.set(i);
        return solid;
    }

    static VisGraph graph(BitSet solid) {
        VisGraph graph = new VisGraph();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = solid.nextSetBit(0); i >= 0; i = solid.nextSetBit(i + 1)) {
            graph.setOpaque(pos.set(i & 15, i >>> 8, (i >>> 4) & 15));
        }
        return graph;
    }

    static void check(String name, BitSet solid) {
        int count = solid.cardinality();
        if (count < 256 || count == 4096) throw new AssertionError("Expected flood-fill case: " + name);
        VisibilitySet expected = graph(solid).resolve();
        BitSet snapshot = (BitSet) solid.clone();
        VisibilitySet actual = SectionVisibility.resolve(solid);
        if (!solid.equals(snapshot)) throw new AssertionError("Modified input: " + name);
        for (Direction a : FACES) for (Direction b : FACES) {
            if (expected.visibilityBetween(a, b) != actual.visibilityBetween(a, b)) {
                throw new AssertionError(name + " " + a + " -> " + b);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        check("one open corner", section(i -> i != 4095));
        check("sealed pocket", section(i -> i != 0x888));
        check("checkerboard", section(i -> (Integer.bitCount(i & 0x111) & 1) == 0));
        check("opposite corners", section(i -> i != 0 && i != 4095));
        check("no row wrapping", section(i -> i != 0x88f && i != 0x890));
        check("no layer wrapping", section(i -> i != 0x8f8 && i != 0x908));
        for (int shift : new int[]{0, 4, 8}) {
            check("wall " + shift, section(i -> ((i >>> shift) & 15) == 8));
            check("door " + shift, section(i -> ((i >>> shift) & 15) == 8 && i != 0x888 || i == 0));
            check("tunnel " + shift, section(i -> ((i ^ 0x888) & ~(15 << shift)) != 0));
        }
        try (var pool = Executors.newFixedThreadPool(2)) {
            var jobs = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int seed = 0; seed < 4; seed++) {
                final int id = seed;
                jobs.add(pool.submit(() -> {
                    Random random = new Random(263 + id);
                    for (int n = 0; n < 1000; n++) {
                        double density = 0.09 + random.nextDouble() * 0.9;
                        BitSet solid = section(i -> random.nextDouble() < density);
                        if (solid.cardinality() < 256 || solid.cardinality() == 4096) {
                            n--;
                            continue;
                        }
                        check("seed=" + id + " case=" + n, solid);
                    }
                }));
            }
            for (var job : jobs) job.get();
        }
        System.out.println("PASS: 4015 mixed sections, 144540 face pairs, input unchanged");
    }
}
