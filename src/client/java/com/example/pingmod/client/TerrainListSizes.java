package com.example.pingmod.client;

import java.util.ArrayList;
import java.util.Arrays;

/** Small capacity hints for the next terrain traversal. Never reuse a live draw list. */
public final class TerrainListSizes {
    private static final int MAX_HINT = 1024;
    private final int[] sizes = new int[16];
    private final ArrayList<?>[] groups = new ArrayList<?>[sizes.length];
    private int used;
    private int sections;

    public <T> ArrayList<T> begin() {
        // An interrupted extraction may have skipped finish().
        if (used != 0) {
            Arrays.fill(groups, 0, used, null);
            used = 0;
        }
        return allocate(sections);
    }

    public <T> ArrayList<T> group() {
        if (used == groups.length) return new ArrayList<>();
        ArrayList<T> list = allocate(sizes[used]);
        groups[used++] = list;
        return list;
    }

    public void finish(int sectionCount) {
        sections = sectionCount;
        for (int i = 0; i < used; i++) {
            sizes[i] = groups[i].size();
            groups[i] = null;
        }
        Arrays.fill(sizes, used, sizes.length, 0);
        used = 0;
    }

    private static <T> ArrayList<T> allocate(int previous) {
        return previous <= 10 ? new ArrayList<>() : new ArrayList<>(Math.min(previous, MAX_HINT));
    }
}
