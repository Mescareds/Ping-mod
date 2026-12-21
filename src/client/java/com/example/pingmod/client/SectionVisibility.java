package com.example.pingmod.client;

import java.util.Arrays;
import java.util.BitSet;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.Direction;

/** Computes the same face connections as the 26.3 VisGraph flood fill, one X run at a time. */
public final class SectionVisibility {
    private static final Direction[] FACES = Direction.values();
    private static final int ALL_FACES = (1 << FACES.length) - 1;
    private static final int ROW_MASK = 0xffff;
    private static final ThreadLocal<SectionVisibility> WORKER =
        ThreadLocal.withInitial(SectionVisibility::new);

    // A row has at most eight disjoint open runs. Each is removed before it is pushed.
    private final int[] open = new int[256];
    private final int[] pending = new int[256 * 8];
    private final int[] populations = new int[3 * 16];
    private int count;

    private SectionVisibility() {}

    /** Called only for the mixed sections that vanilla would flood-fill. */
    public static VisibilitySet resolve(BitSet opaque) {
        return resolve(opaque, false);
    }

    public static VisibilitySet resolve(BitSet opaque, boolean retainOpacity) {
        long[] words = opaque.toLongArray();
        VisibilitySet result = retainOpacity ? new WithOpacity(words) : new VisibilitySet();
        return WORKER.get().scan(words, result);
    }

    /** Immutable opacity snapshot owned by the exact mesh that was built from it. */
    public static final class WithOpacity extends VisibilitySet {
        private final long[] words;
        private final long slices;

        private WithOpacity(long[] words) {
            this.words = words;
            slices = words.length == 0 ? 0 : WORKER.get().summarize(words);
        }

        public static WithOpacity uniformVisibility(BitSet opaque, boolean connected) {
            WithOpacity result = new WithOpacity(opaque.toLongArray());
            result.setAll(connected);
            return result;
        }

        boolean solid(int index) {
            int word = index >>> 6;
            return word < words.length && (words[word] & (1L << (index & 63))) != 0;
        }

        int min(int axis) { return (int) (slices >>> (16 * axis)) & 15; }
        int max(int axis) { return (int) (slices >>> (16 * axis + 4)) & 15; }
        int plane(int axis, boolean reverse) {
            return (int) (slices >>> (16 * axis + (reverse ? 12 : 8))) & 15;
        }

        int candidates() { return (int) (slices >>> 48) & 7; }

        // Local coordinates are cyclic: X uses (Y,Z), Y uses (Z,X), Z uses (X,Y).
        // The plane chosen by summarize() is just a hint. Prove every cell here.
        boolean covers(int axis, int d, int u0, int u1, int v0, int v1) {
            if ((slices & (1L << (51 + axis))) != 0 && (d == plane(axis, false) || d == plane(axis, true))) {
                // The winning slice fills its entire bounding rectangle.
                int u = axis == 2 ? 0 : axis + 1, v = axis == 0 ? 2 : axis - 1;
                return u0 >= min(u) && u1 <= max(u) && v0 >= min(v) && v1 <= max(v);
            }
            if (axis == 0) {
                long column = 0x0001000100010001L << d;
                for (int group = v0 >> 2; group <= v1 >> 2; group++) {
                    int start = Math.max(0, v0 - group * 4);
                    int end = Math.min(3, v1 - group * 4);
                    long need = column & (-1L << (start * 16)) & (-1L >>> ((3 - end) * 16));
                    for (int y = u0; y <= u1; y++) {
                        int index = y * 4 + group;
                        if (index >= words.length || (words[index] & need) != need) return false;
                    }
                }
                return true;
            }
            int x0 = axis == 1 ? v0 : u0, x1 = axis == 1 ? v1 : u1;
            int need = (2 << x1) - (1 << x0);
            int first = axis == 1 ? d * 16 + u0 : v0 * 16 + d;
            int last = axis == 1 ? d * 16 + u1 : v1 * 16 + d;
            for (int row = first; row <= last; row += axis == 1 ? 1 : 16) {
                int word = row >>> 2;
                if (word >= words.length || ((words[word] >>> ((row & 3) * 16)) & need) != need) return false;
            }
            return true;
        }
    }

    // Once per compiled mesh, find the densest solid slice facing each direction.
    // Pack the occupied range and the first/last tied winners into four nibbles per axis.
    private long summarize(long[] words) {
        Arrays.fill(populations, 0);
        int fullRows = 0;
        for (int row = 0; row < words.length * 4; row++) {
            int bits = (int) (words[row >>> 2] >>> ((row & 3) * 16)) & ROW_MASK;
            if (bits == 0) continue;
            int n = Integer.bitCount(bits);
            populations[16 + (row >>> 4)] += n;
            populations[32 + (row & 15)] += n;
            if (bits == ROW_MASK) {
                fullRows++;
            } else {
                for (; bits != 0; bits &= bits - 1) populations[Integer.numberOfTrailingZeros(bits)]++;
            }
        }
        long result = 0;
        for (int axis = 0; axis < 3; axis++) {
            int low = 15, high = 0, first = 0, last = 0, best = 0;
            for (int i = 0; i < 16; i++) {
                int n = populations[axis * 16 + i] + (axis == 0 ? fullRows : 0);
                if (n == 0) continue;
                low = Math.min(low, i);
                high = i;
                if (n > best) first = i;
                if (n >= best) {
                    last = i;
                    best = n;
                }
            }
            result |= (long) (low | high << 4 | first << 8 | last << 12) << (16 * axis);
        }
        int broad = 0, thin = 0;
        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3 * 16, v = (axis + 2) % 3 * 16;
            int width = (int) (result >>> (u + 4) & 15) - (int) (result >>> u & 15) + 1;
            int height = (int) (result >>> (v + 4) & 15) - (int) (result >>> v & 15) + 1;
            int first = (int) (result >>> (axis * 16 + 8) & 15);
            int area = populations[axis * 16 + first] + (axis == 0 ? fullRows : 0);
            // Only index useful blockers. Sparse or edge-on slices are poor candidates,
            // but can still contribute to the exact footprint of a neighboring wall.
            if (area * 4 >= width * height) {
                if (width >= 2 && height >= 2) broad |= 1 << axis;
                else thin |= 1 << axis;
            }
            if (area == width * height) result |= 1L << (51 + axis);
        }
        // A post or a single block can still cover a distant section.
        return result | (long) (broad != 0 ? broad : thin) << 48;
    }

    private VisibilitySet scan(long[] words, VisibilitySet result) {
        // VisGraph stores x | z << 4 | y << 8. Copy only the opacity bits,
        // never retaining the section or its visibility result on a worker.
        for (int row = 0; row < open.length; row++) {
            int word = row >>> 2;
            int bits = word < words.length ? (int) (words[word] >>> ((row & 3) * 16)) : 0;
            open[row] = ~bits & ROW_MASK;
        }

        count = 0;
        for (int row = 0; row < open.length; row++) {
            // At a Y or Z boundary every cell is a possible entrance.
            // Interior rows can be entered only through their two X ends.
            int z = row & 15;
            int entrances = row < 16 || row >= 240 || z == 0 || z == 15 ? ROW_MASK : 0x8001;
            while ((open[row] & entrances) != 0) {
                pushRun(row, Integer.lowestOneBit(open[row] & entrances));
                int faces = flood();
                if (faces == ALL_FACES) {
                    result.setAll(true);
                    return result;
                }
                // VisibilitySet.set writes both directions, including the diagonal.
                for (int a = faces; a != 0; a &= a - 1) {
                    Direction from = FACES[Integer.numberOfTrailingZeros(a)];
                    for (int b = a; b != 0; b &= b - 1) {
                        result.set(from, FACES[Integer.numberOfTrailingZeros(b)], true);
                    }
                }
            }
        }
        return result;
    }

    private int flood() {
        int faces = 0;
        while (count > 0) {
            int next = pending[--count];
            int row = next >>> 16;
            int run = next & ROW_MASK;
            if ((run & 1) != 0) faces |= 1 << Direction.WEST.ordinal();
            if ((run & 0x8000) != 0) faces |= 1 << Direction.EAST.ordinal();
            if (row < 16) faces |= 1 << Direction.DOWN.ordinal();
            else visit(row - 16, run);
            if (row >= 240) faces |= 1 << Direction.UP.ordinal();
            else visit(row + 16, run);
            if ((row & 15) == 0) faces |= 1 << Direction.NORTH.ordinal();
            else visit(row - 1, run);
            if ((row & 15) == 15) faces |= 1 << Direction.SOUTH.ordinal();
            else visit(row + 1, run);
            if (faces == ALL_FACES) break;
        }
        return faces;
    }

    private void visit(int row, int run) {
        int overlap;
        while ((overlap = open[row] & run) != 0) {
            pushRun(row, Integer.lowestOneBit(overlap));
        }
    }

    private void pushRun(int row, int seed) {
        // The nearest closed bits on either side delimit the whole connected
        // run. Bit 16 is always closed and serves as the right-hand sentinel.
        int closed = ~open[row];
        int leftWall = Integer.highestOneBit(closed & (seed - 1));
        int start = leftWall == 0 ? 1 : leftWall << 1;
        int end = Integer.lowestOneBit(closed & -seed);
        int run = end - start;
        open[row] &= ~run;
        pending[count++] = (row << 16) | run;
    }
}
