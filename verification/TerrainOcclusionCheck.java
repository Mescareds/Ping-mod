import com.example.pingmod.client.SectionVisibility;
import com.example.pingmod.client.TerrainOcclusion;
import java.util.BitSet;
import java.util.Random;

/** Standalone geometric checks, with no world or graphics device required. */
public final class TerrainOcclusionCheck {
    private static final TerrainOcclusion TEST = new TerrainOcclusion();

    private static int index(int axis, int d, int u, int v) {
        return switch (axis) {
            case 0 -> d | (v << 4) | (u << 8);
            case 1 -> v | (u << 4) | (d << 8);
            default -> u | (d << 4) | (v << 8);
        };
    }

    private static boolean hidden(int axis, int base, int d, int u, int v) {
        return switch (axis) {
            case 0 -> TEST.hidden(base + d, base + u, base + v);
            case 1 -> TEST.hidden(base + v, base + d, base + u);
            default -> TEST.hidden(base + u, base + v, base + d);
        };
    }

    private static void load(int base, double pos, BitSet solid) {
        TEST.begin(base + pos, base + pos, base + pos);
        TEST.add(base, base, base, (SectionVisibility.WithOpacity) SectionVisibility.resolve(solid, true));
        TEST.prepare();
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        int rejected = 0;
        Random random = new Random(263);
        for (int axis = 0; axis < 3; axis++) for (int sign : new int[]{-1, 1}) {
            int depth = sign > 0 ? 12 : 3;
            int base = sign > 0 ? -128 : 64;
            BitSet wall = new BitSet();
            for (int u = 0; u < 16; u++) for (int v = 0; v < 16; v++) {
                wall.set(index(axis, depth, u, v));
            }
            load(base, 8.5, wall);
            check(hidden(axis, base, sign * 48, 0, 0), "covered section");
            check(hidden(axis, base, sign * 16, 0, 0), "fully covered adjacent section");
            check(!hidden(axis, base, 0, 0, 0), "camera and wall section");
            check(!hidden(axis, base, sign * 16, 16, 0), "partly exposed adjacent section");
            check(!hidden(axis, base, -sign * 48, 0, 0), "opposite side");
            check(!hidden(axis, base, sign * 48, 128, 0), "side view");
            load(base, sign > 0 ? 13.5 : 2.5, wall);
            check(!hidden(axis, base, sign * 48, 0, 0), "camera passed wall");
            load(base, depth + 0.5, wall);
            check(!hidden(axis, base, sign * 48, 0, 0), "inside wall");
            BitSet window = (BitSet) wall.clone();
            window.clear(index(axis, depth, 8, 8));
            load(base, 8.5, window);
            check(!hidden(axis, base, sign * 48, 0, 0), "one-block opening");
            TEST.begin(base + 8.5, base + 8.5, base + 8.5);
            check(!TEST.prepare() && !hidden(axis, base, sign * 48, 0, 0), "missing mesh");

            for (int i = 0; i < 1000; i++) {
                BitSet cells = (BitSet) wall.clone();
                for (int k = 0; k < i % 12; k++) {
                    cells.clear(index(axis, depth, random.nextInt(16), random.nextInt(16)));
                }
                double camera = 5 + random.nextDouble() * 6;
                load(base, camera, cells);
                int d = sign * (32 + 16 * random.nextInt(9));
                int u = (random.nextInt(9) - 4) * 16;
                int v = (random.nextInt(9) - 4) * 16;
                if (!hidden(axis, base, d, u, v)) continue;
                rejected++;
                // Independently project the eight padded corners, then check every
                // block in their bounding rectangle, including holes in the middle.
                double loU = 16, loV = 16, hiU = 0, hiV = 0;
                for (int dz : new int[]{-1,17}) {
                    double t = (depth + (sign < 0 ? 1 : 0) - camera) / (d + dz - camera);
                    check(t > 0 && t < 1, "wall behind target");
                    loU = Math.min(loU, camera + (u - 1 - camera) * t);
                    hiU = Math.max(hiU, camera + (u + 17 - camera) * t);
                    loV = Math.min(loV, camera + (v - 1 - camera) * t);
                    hiV = Math.max(hiV, camera + (v + 17 - camera) * t);
                }
                check(loU > 0 && loV > 0 && hiU < 16 && hiV < 16, "exposed edge");
                for (int a = (int)loU; a <= (int)hiU; a++)
                    for (int b = (int)loV; b <= (int)hiV; b++)
                        check(cells.get(index(axis, depth, a, b)), "visible through hole");
            }
        }
        check(rejected > 100, "test must actually cull hidden sections");
        // A wall straddling x = 0 must never bridge a missing neighboring mesh.
        BitSet half = new BitSet();
        for (int yy = 0; yy < 16; yy++) for (int xx = 0; xx < 16; xx++) {
            half.set(index(2, 12, xx, yy));
        }
        var snapshot = (SectionVisibility.WithOpacity) SectionVisibility.resolve(half, true);
        TEST.begin(-0.1, 8.5, 8.5);
        TEST.add(-16, 0, 0, snapshot);
        TEST.prepare();
        check(!TEST.hidden(0, 0, 64), "unavailable neighbor");
        TEST.begin(-0.1, 8.5, 8.5);
        TEST.add(-16, 0, 0, snapshot);
        TEST.add(0, 0, 0, snapshot);
        TEST.prepare();
        check(TEST.hidden(0, 0, 64), "continuous wall across section boundary");
        half.clear(index(2, 12, 0, 8));
        TEST.begin(-0.1, 8.5, 8.5);
        TEST.add(-16, 0, 0, snapshot);
        TEST.add(0, 0, 0, SectionVisibility.WithOpacity.uniformVisibility(half, true));
        TEST.prepare();
        check(!TEST.hidden(0, 0, 64), "window opened across section boundary");
        System.out.println("PASS: all six directions, 6000 projections, " + rejected + " occluded");
    }
}
