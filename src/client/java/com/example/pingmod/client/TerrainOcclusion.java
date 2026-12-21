package com.example.pingmod.client;

import com.example.pingmod.client.SectionVisibility.WithOpacity;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Arrays;
import net.minecraft.core.SectionPos;

/**
 * Frame-local camera occlusion. Angular buckets suggest planes, never visibility.
 * Only the precise opacity snapshots of uploaded, fully faded-in meshes can prove
 * coverage. Neither world reads nor GPU queries are needed on the draw thread.
 */
public final class TerrainOcclusion {
    private static final int SIDE = 32;
    private static final int NONE = Integer.MAX_VALUE;
    private static final double HALF = 9.0; // 16 blocks plus a block of clearance on either side
    private static final double MARGIN = 1.0 / 16.0;
    private final Long2ObjectOpenHashMap<WithOpacity> sections = new Long2ObjectOpenHashMap<>(256);
    private final int[] nearest = new int[6 * SIDE * SIDE];
    private final int[] next = new int[nearest.length];
    private final double[] eye = new double[3];
    private final int[] block = new int[3];
    private int bottomY, topY;
    private int active;
    private boolean inside;

    public void begin(double x, double y, double z) {
        end();
        eye[0] = x;
        eye[1] = y;
        eye[2] = z;
        bottomY = Integer.MAX_VALUE;
        topY = Integer.MIN_VALUE;
        for (int a = 0; a < 3; a++) block[a] = (int) Math.floor(eye[a]);
        inside = !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z);
        Arrays.fill(nearest, NONE);
        Arrays.fill(next, NONE);
    }

    public void end() {
        active = 0;
        sections.clear();
    }

    public void add(int x, int y, int z, WithOpacity mask) {
        if (inside) return;
        if ((block[0] & ~15) == x && (block[1] & ~15) == y && (block[2] & ~15) == z
                && mask.solid((block[0] - x) | (block[2] - z) << 4 | (block[1] - y) << 8)) {
            inside = true;
            return;
        }
        sections.put(SectionPos.asLong(x >> 4, y >> 4, z >> 4), mask);
        bottomY = Math.min(bottomY, y + mask.min(1));
        topY = Math.max(topY, y + mask.max(1) + 1);
        int axes = mask.candidates();
        if ((axes & 1) != 0) index(mask, 0, 1, 2, x, y, z);
        if ((axes & 2) != 0) index(mask, 1, 2, 0, y, z, x);
        if ((axes & 4) != 0) index(mask, 2, 0, 1, z, x, y);
    }

    public boolean prepare() {
        if (inside) active = 0;
        return active != 0;
    }

    private void index(WithOpacity mask, int axis, int u, int v, int base, int left, int bottom) {
        // In a room the densest surface may be the wall behind the camera.
        // Try the opposite occupied boundary on the side we are actually testing.
        if (base + 16 > eye[axis]) {
            int face = base + mask.plane(axis, false);
            if (face < eye[axis]) face = base + mask.max(axis);
            register(mask, axis * 2, face - block[axis], face - eye[axis], u, v, left, bottom);
        }
        if (base < eye[axis]) {
            int face = base + mask.plane(axis, true) + 1;
            if (face > eye[axis]) face = base + mask.min(axis) + 1;
            register(mask, axis * 2 + 1, block[axis] - face, eye[axis] - face, u, v, left, bottom);
        }
    }

    // Monotone for every slope, including oblique views outside a 90-degree cone.
    private static int bucket(double offset, double depth) {
        return (int) (SIDE / 2.0 + (SIDE / 2.0) * offset / (Math.abs(offset) + depth));
    }

    private void register(WithOpacity mask, int dir, int offset, double depth, int u, int v, int left, int bottom) {
        if (depth < 0.5) return;
        int u0 = bucket(left + mask.min(u) - eye[u], depth);
        int u1 = bucket(left + mask.max(u) + 1 - eye[u], depth);
        int v0 = bucket(bottom + mask.min(v) - eye[v], depth);
        int v1 = bucket(bottom + mask.max(v) + 1 - eye[v], depth);
        active |= 1 << dir;
        // Keep a second distinct plane so a window can reveal another wall.
        for (int j = v0; j <= v1; j++) {
            int row = (dir * SIDE + j) * SIDE;
            for (int i = row + u0; i <= row + u1; i++) {
                int first = nearest[i];
                if (offset < first) {
                    next[i] = first;
                    nearest[i] = offset;
                } else if (offset > first && offset < next[i]) {
                    next[i] = offset;
                }
            }
        }
    }

    public boolean hidden(int x, int y, int z) {
        if (active == 0 || inside) return false;
        // A ray to the upper (or lower) edge clears every blocker. Especially
        // common on flat ground, where projecting each section is wasted work.
        if ((eye[1] > topY && y + 17 > topY) || (eye[1] < bottomY && y - 1 < bottomY)) return false;
        double dx = x + 8.0 - eye[0], dy = y + 8.0 - eye[1], dz = z + 8.0 - eye[2];
        // Try the least oblique projection first. This is only an ordering hint.
        if (Math.abs(dz) >= Math.max(Math.abs(dx), Math.abs(dy))) {
            return behind(2, 0, 1, dz, dx, dy) || behind(0, 1, 2, dx, dy, dz)
                || behind(1, 2, 0, dy, dz, dx);
        }
        if (Math.abs(dy) > Math.abs(dx)) {
            return behind(1, 2, 0, dy, dz, dx) || behind(0, 1, 2, dx, dy, dz)
                || behind(2, 0, 1, dz, dx, dy);
        }
        return behind(0, 1, 2, dx, dy, dz) || behind(2, 0, 1, dz, dx, dy)
            || behind(1, 2, 0, dy, dz, dx);
    }

    private boolean behind(int axis, int u, int v, double d, double du, double dv) {
        boolean reverse = d < 0;
        int dir = axis * 2 + (reverse ? 1 : 0);
        double distance = Math.abs(d);
        if ((active & (1 << dir)) == 0 || distance <= HALF) return false;
        int tile = (dir * SIDE + bucket(dv, distance)) * SIDE + bucket(du, distance);
        int offset = nearest[tile];
        if (offset == NONE) return false;
        return covered(axis, u, v, reverse, offset, distance, du, dv)
            || (next[tile] != NONE && covered(axis, u, v, reverse, next[tile], distance, du, dv));
    }

    private boolean covered(int axis, int u, int v, boolean reverse, int offset,
                            double distance, double du, double dv) {
        int face = block[axis] + (reverse ? -offset : offset);
        double depth = Math.abs(face - eye[axis]);
        // The whole target must be farther away. This also rules out self-occlusion.
        if (depth >= distance - HALF) return false;
        double near = depth / (distance - HALF);
        double far = depth / (distance + HALF);
        // For an off-axis box a silhouette edge may be on the back face.
        int u0 = (int) Math.floor(eye[u] + (du - HALF) * (du < HALF ? near : far) - MARGIN);
        int u1 = (int) Math.floor(eye[u] + (du + HALF) * (du > -HALF ? near : far) + MARGIN);
        int v0 = (int) Math.floor(eye[v] + (dv - HALF) * (dv < HALF ? near : far) - MARGIN);
        int v1 = (int) Math.floor(eye[v] + (dv + HALF) * (dv > -HALF ? near : far) + MARGIN);
        int cell = face - (reverse ? 1 : 0);
        int firstU = u0 >> 4, lastU = u1 >> 4, firstV = v0 >> 4, lastV = v1 >> 4;
        // Bound work for grazing angles. A larger footprint stays drawn.
        if (lastU - firstU > 2 || lastV - firstV > 2) return false;
        for (int su = firstU; su <= lastU; su++) {
            for (int sv = firstV; sv <= lastV; sv++) {
                long key = switch (axis) {
                    case 0 -> SectionPos.asLong(cell >> 4, su, sv);
                    case 1 -> SectionPos.asLong(sv, cell >> 4, su);
                    default -> SectionPos.asLong(su, sv, cell >> 4);
                };
                WithOpacity mask = sections.get(key);
                if (mask == null || !mask.covers(axis, cell & 15,
                        su == firstU ? u0 & 15 : 0, su == lastU ? u1 & 15 : 15,
                        sv == firstV ? v0 & 15 : 0, sv == lastV ? v1 & 15 : 15)) return false;
            }
        }
        return true;
    }
}
