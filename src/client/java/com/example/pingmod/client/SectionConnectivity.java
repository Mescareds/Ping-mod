package com.example.pingmod.client;

import java.util.BitSet;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.Direction;

/** Resolves the six boundary connections of a 16-cube using horizontal runs of open cells. */
public final class SectionConnectivity {
    private static final int NORTH = 1 << Direction.NORTH.ordinal();
    private static final int SOUTH = 1 << Direction.SOUTH.ordinal();
    private static final int DOWN = 1 << Direction.DOWN.ordinal();
    private static final int UP = 1 << Direction.UP.ordinal();
    private static final int WEST = 1 << Direction.WEST.ordinal();
    private static final int EAST = 1 << Direction.EAST.ordinal();
    private static final Direction[] FACES = Direction.values();
    private static final byte[] BOUNDARY = new byte[4096];
    private static final int[] PAIRS = new int[64];

    // Each of 256 rows has at most eight disjoint runs. Mark before pushing so
    // no run can be queued twice. No level, section or result survives the call.
    private static final ThreadLocal<int[]> STACK = ThreadLocal.withInitial(() -> new int[256 * 8]);

    static {
        // VisGraph packs X into the low four bits, then Z, then Y.
        for (int i = 0; i < 4096; i++) {
            int x = i & 15, z = (i >>> 4) & 15, y = i >>> 8;
            BOUNDARY[i] = (byte) ((x == 0 ? WEST : x == 15 ? EAST : 0)
                    | (z == 0 ? NORTH : z == 15 ? SOUTH : 0)
                    | (y == 0 ? DOWN : y == 15 ? UP : 0));
        }
        // Visibility is symmetric. Include the six same-face entries as vanilla does.
        for (int mask = 0; mask < PAIRS.length; mask++) {
            int pair = 0;
            for (int i = 0; i < FACES.length; i++) {
                for (int j = 0; j <= i; j++, pair++) {
                    if ((mask & (1 << i)) != 0 && (mask & (1 << j)) != 0) PAIRS[mask] |= 1 << pair;
                }
            }
        }
    }

    private SectionConnectivity() {}

    public static void resolve(BitSet visited, int[] edges, VisibilitySet result) {
        int[] stack = STACK.get();
        int pairs = 0;
        for (int seed : edges) {
            if (!visited.get(seed)) pairs |= PAIRS[fill(visited, stack, seed)];
        }
        if (pairs == PAIRS[63]) {
            result.setAll(true);
        } else if (pairs != 0) {
            int pair = 0;
            for (int i = 0; i < FACES.length; i++) {
                for (int j = 0; j <= i; j++, pair++) {
                    if ((pairs & (1 << pair)) != 0) result.set(FACES[i], FACES[j], true);
                }
            }
        }
    }

    private static int fill(BitSet visited, int[] stack, int seed) {
        int size = scan(visited, stack, 0, seed, seed + 1);
        int faces = 0;
        while (size > 0) {
            int span = stack[--size];
            int from = span & 4095, to = span >>> 12;
            int sides = BOUNDARY[from] | BOUNDARY[to - 1];
            faces |= sides;
            // The run already accounts for both X directions. Only overlapping
            // cells in the four adjacent rows can extend this component.
            if ((sides & NORTH) == 0) size = scan(visited, stack, size, from - 16, to - 16);
            if ((sides & SOUTH) == 0) size = scan(visited, stack, size, from + 16, to + 16);
            if ((sides & DOWN) == 0) size = scan(visited, stack, size, from - 256, to - 256);
            if ((sides & UP) == 0) size = scan(visited, stack, size, from + 256, to + 256);
        }
        return faces;
    }

    private static int scan(BitSet visited, int[] stack, int size, int from, int to) {
        int row = from & ~15;
        while (from < to) {
            int seed;
            if (to - from == 1) {
                // Avoid searching beyond a one-block tunnel for another open bit.
                if (visited.get(from)) break;
                seed = from;
            } else {
                seed = visited.nextClearBit(from);
                if (seed >= to) break;
            }
            int left = Math.max(row, visited.previousSetBit(seed) + 1);
            int next = visited.nextSetBit(seed);
            int right = next < 0 ? row + 16 : Math.min(row + 16, next);
            visited.set(left, right);
            // The exclusive end can equal 4096, so put it in the high bits.
            stack[size++] = left | (right << 12);
            from = right + 1;
        }
        return size;
    }
}
