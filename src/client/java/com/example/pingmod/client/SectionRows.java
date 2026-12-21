package com.example.pingmod.client;

import java.util.Arrays;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Scratch space for exactly one section build. Each row stores one solid-render
 * bit per X coordinate. No level or chunk is retained between builds.
 */
public final class SectionRows {
    private static final int UNKNOWN = -1;
    private final int[] solid = new int[256];
    private final int[] covered = new int[256];
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private BlockState[] states;
    private int x, y, z;

    public void begin(int x, int y, int z, boolean cacheStates) {
        this.x = x;
        this.y = y;
        this.z = z;
        Arrays.fill(solid, UNKNOWN);
        Arrays.fill(covered, UNKNOWN);
        if (!cacheStates) states = null;
        else if (states == null) states = new BlockState[4096];
        else Arrays.fill(states, null);
    }

    public int index(BlockPos pos) {
        int dx = pos.getX() - x, dy = pos.getY() - y, dz = pos.getZ() - z;
        return ((dx | dy | dz) & ~15) == 0 ? (dy << 8) | (dz << 4) | dx : -1;
    }

    BlockState state(BlockAndTintGetter view, BlockPos pos, int index) {
        BlockState state = states[index];
        if (state == null) {
            state = view.getBlockState(pos);
            states[index] = state;
        }
        return state;
    }

    private int row(BlockAndTintGetter view, int row) {
        int bits = solid[row];
        return bits == UNKNOWN ? load(view, row) : bits;
    }

    private int load(BlockAndTintGetter view, int row) {
        int bits = 0;
        int by = y + (row >>> 4), bz = z + (row & 15);
        for (int i = 0; i < 16; i++) {
            int index = (row << 4) + i;
            BlockState state = states == null ? null : states[index];
            if (state == null) {
                state = view.getBlockState(cursor.set(x + i, by, bz));
                if (states != null) states[index] = state;
            }
            if (state.isSolidRender()) bits |= 1 << i;
        }
        solid[row] = bits;
        return bits;
    }

    private int candidates(BlockAndTintGetter view, int row) {
        int bits = row(view, row);
        // Leave exterior neighbors undecided until the corresponding boundary
        // block is tested. Shifts must never wrap to another row.
        int result = ((bits << 1) | 1) & ((bits >>> 1) | 0x8000);
        if (result != 0 && row < 240) result &= row(view, row + 16);
        if (result != 0 && row >= 16) result &= row(view, row - 16);
        if (result != 0 && (row & 15) != 0) result &= row(view, row - 1);
        if (result != 0 && (row & 15) != 15) result &= row(view, row + 1);
        covered[row] = result;
        return result;
    }

    public boolean enclosed(BlockAndTintGetter view, int index) {
        if (index < 0 || index >= 4096) return false;
        int row = index >>> 4, dx = index & 15;
        int bits = covered[row];
        int dy = row >>> 4, dz = row & 15;
        if (bits == UNKNOWN) {
            // Without a state cache, one exposed top face can avoid loading
            // entire rows for a lone model in an otherwise empty section.
            if (states == null && solid[row] == UNKNOWN
                    && !view.getBlockState(cursor.set(x + dx, y + dy + 1, z + dz)).isSolidRender()) {
                return false;
            }
            bits = candidates(view, row);
        }
        if ((bits & (1 << dx)) == 0) return false;
        if ((dx == 0 || dx == 15)
                && !view.getBlockState(cursor.set(x + (dx == 0 ? -1 : 16), y + dy, z + dz)).isSolidRender()) return false;
        if ((dy == 0 || dy == 15)
                && !view.getBlockState(cursor.set(x + dx, y + (dy == 0 ? -1 : 16), z + dz)).isSolidRender()) return false;
        if ((dz == 0 || dz == 15)
                && !view.getBlockState(cursor.set(x + dx, y + dy, z + (dz == 0 ? -1 : 16))).isSolidRender()) return false;
        return true;
    }
}
