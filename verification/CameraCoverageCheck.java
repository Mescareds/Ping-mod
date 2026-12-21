import com.example.pingmod.client.SectionVisibility.WithOpacity;
import com.example.pingmod.client.TerrainOcclusion;
import java.util.BitSet;
import java.util.Random;

/** Cross-section and all-range coverage. Run with Minecraft 26.3 and the client JAR. */
public final class CameraCoverageCheck {
    private static final TerrainOcclusion VIEW = new TerrainOcclusion();

    private static int bit(int axis, int d, int u, int v) {
        return switch (axis) {
            case 0 -> d | v << 4 | u << 8;
            case 1 -> v | u << 4 | d << 8;
            default -> u | d << 4 | v << 8;
        };
    }

    private static void eye(int axis, double d, double u, double v) {
        switch (axis) {
            case 0 -> VIEW.begin(d, u, v);
            case 1 -> VIEW.begin(v, d, u);
            default -> VIEW.begin(u, v, d);
        }
    }

    private static void add(int axis, int d, int u, int v, BitSet bits) {
        WithOpacity mask = WithOpacity.uniformVisibility(bits, true);
        switch (axis) {
            case 0 -> VIEW.add(d, u, v, mask);
            case 1 -> VIEW.add(v, d, u, mask);
            default -> VIEW.add(u, v, d, mask);
        }
    }

    private static boolean hidden(int axis, int d, int u, int v) {
        return switch (axis) {
            case 0 -> VIEW.hidden(d, u, v);
            case 1 -> VIEW.hidden(v, d, u);
            default -> VIEW.hidden(u, v, d);
        };
    }

    private static BitSet rectangle(int axis, int cell) {
        BitSet bits = new BitSet();
        for (int u = 0; u < 16; u++) for (int v = 0; v < 16; v++) bits.set(bit(axis, cell, u, v));
        return bits;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void scenarios(int axis, int sign) {
        BitSet room = new BitSet();
        for (int normal = 0; normal < 3; normal++) {
            room.or(rectangle(normal, 0));
            room.or(rectangle(normal, 15));
        }
        eye(axis, 8.5, 8.5, 8.5);
        add(axis, 0, 0, 0, room);
        VIEW.prepare();
        require(hidden(axis, sign * 80, 0, 0), "sealed room surrounding camera");
        room.clear(bit(axis, sign > 0 ? 15 : 0, 8, 8));
        eye(axis, 8.5, 8.5, 8.5);
        add(axis, 0, 0, 0, room);
        VIEW.prepare();
        require(!hidden(axis, sign * 80, 0, 0), "window in sealed room");
        BitSet post = new BitSet();
        post.set(bit(axis, sign > 0 ? 11 : 5, 8, 8));
        eye(axis, 8.5, 8.5, 8.5);
        add(axis, 0, 0, 0, post);
        VIEW.prepare();
        require(hidden(axis, sign * 128, 0, 0), "close solid block covers distant section");
        int origin = sign > 0 ? 64 : -80;
        int cell = sign > 0 ? 0 : 15;
        int target = sign > 0 ? 256 : -272;
        BitSet wall = rectangle(axis, cell);
        eye(axis, 0, 8, 8);
        add(axis, origin, 32, 0, wall);
        require(VIEW.prepare(), "no distant blockers");
        require(hidden(axis, target, 128, 0), "distant off-axis building");
        require(!hidden(axis, target, -128, 0), "uncovered side");
        require(!hidden(axis, origin, 32, 0), "self-occlusion");
        require(!hidden(axis, sign * 32, 16, 0), "in front of blocker");
        eye(axis, sign * 96, 8, 8);
        add(axis, origin, 32, 0, wall);
        VIEW.prepare();
        require(!hidden(axis, target, 128, 0), "Freecam crossed barrier");

        // 4 meshes meet at (0,0). One missing mesh or a single cutout breaks the proof.
        for (int missing = -1; missing < 8; missing++) {
            eye(axis, 0, -0.1, -0.1);
            for (int i = 0; i < 4; i++) {
                if (i == missing) continue;
                BitSet patch = (BitSet) wall.clone();
                int u = (i & 1) == 0 ? -16 : 0, v = (i & 2) == 0 ? -16 : 0;
                if (missing == i + 4) patch.clear(bit(axis, cell, u == 0 ? 0 : 15, v == 0 ? 0 : 15));
                add(axis, origin, u, v, patch);
            }
            VIEW.prepare();
            require(hidden(axis, target, 0, 0) == (missing == -1), "four-way seam " + missing);
        }

        BitSet hole = (BitSet) wall.clone();
        hole.clear(bit(axis, cell, 8, 8));
        for (int reverse = 0; reverse < 2; reverse++) {
            eye(axis, 0, 8.5, 8.5);
            if (reverse == 1) add(axis, origin + sign * 32, 0, 0, wall);
            add(axis, origin, 0, 0, hole);
            if (reverse == 0) add(axis, origin + sign * 32, 0, 0, wall);
            VIEW.prepare();
            require(hidden(axis, target, 0, 0), "second wall behind window");
        }
        eye(axis, 0, 8.5, 8.5);
        add(axis, origin, 0, 0, hole);
        VIEW.prepare();
        require(!hidden(axis, target, 0, 0), "opening immediately after second wall removed");
        VIEW.end();
        require(!hidden(axis, target, 0, 0), "stale view after frame");

        BitSet slope = new BitSet();
        for (int u = 0; u < 16; u++) for (int v = 0; v < 16; v++) {
            for (int n = Math.abs(u - 8) + Math.abs(v - 8) / 2; n < 16; n++) {
                slope.set(bit(axis, sign > 0 ? n : 15 - n, u, v));
            }
        }
        eye(axis, 0, 8, 8);
        add(axis, origin, 0, 0, slope);
        VIEW.prepare();
        require(hidden(axis, target, 0, 0), "sloped hill");
        require(!hidden(axis, target, 48, 0), "hill edge");
    }

    private static int randomViews(int axis, int sign, Random rng) {
        int culled = 0;
        for (int i = 0; i < 2500; i++) {
            int delta = 16 * (2 + rng.nextInt(10)), cell = rng.nextInt(16);
            int d = sign > 0 ? delta : -delta - 16;
            int face = d + cell + (sign < 0 ? 1 : 0);
            int target = sign > 0 ? 384 : -400;
            double camera = rng.nextDouble() * 8 - 4;
            double a = rng.nextDouble() * 32 - 16, b = rng.nextDouble() * 32 - 16;
            int u = (rng.nextInt(7) - 3) * 16, v = (rng.nextInt(7) - 3) * 16;
            eye(axis, camera, a, b);
            BitSet[] parts = new BitSet[4];
            for (int k = 0; k < 4; k++) {
                BitSet part = rectangle(axis, cell);
                for (int j = 0; j < i % 16; j++) part.clear(bit(axis, cell, rng.nextInt(16), rng.nextInt(16)));
                if (rng.nextInt(7) == 0) part.clear();
                add(axis, d, (k & 1) * 16 - 16, (k >> 1) * 16 - 16, part);
                parts[k] = part;
            }
            VIEW.prepare();
            if (!hidden(axis, target, u, v)) continue;
            culled++;
            // Independent projection of all eight padded corners onto this single wall.
            double left = 16, right = -16, bottom = 16, top = -16;
            for (int corner = 0; corner < 8; corner++) {
                double t = (face - camera) / (target + ((corner & 1) == 0 ? -1 : 17) - camera);
                double x = a + (u + ((corner & 2) == 0 ? -1 : 17) - a) * t;
                double y = b + (v + ((corner & 4) == 0 ? -1 : 17) - b) * t;
                left = Math.min(left, x); right = Math.max(right, x);
                bottom = Math.min(bottom, y); top = Math.max(top, y);
            }
            require(left > -16 && right < 16 && bottom > -16 && top < 16, "ray around edge");
            for (int x = (int) Math.floor(left); x <= Math.floor(right); x++) {
                for (int y = (int) Math.floor(bottom); y <= Math.floor(top); y++) {
                    int k = (x >= 0 ? 1 : 0) + (y >= 0 ? 2 : 0);
                    require(parts[k].get(bit(axis, cell, x & 15, y & 15)), "ray through missing block");
                }
            }
        }
        return culled;
    }

    public static void main(String[] args) {
        Random rng = new Random(263);
        int count = 0;
        for (int a = 0; a < 3; a++) for (int sign : new int[]{-1, 1}) {
            scenarios(a, sign);
            count += randomViews(a, sign, rng);
        }
        require(count > 1000, "no meaningful culling");
        System.out.println("PASS: 15000 distant views, " + count + " culled, seams, openings, slopes, camera moves");
    }
}
