package com.example.pingmod.client;

import java.util.ArrayList;
import java.util.Arrays;

/** Small capacity hints for the next terrain traversal. Never reuse a live draw list. */
public final class TerrainListSizes {
    private static final int MAX_HINT = 1024;
    private final int[] sizes = new int[16];
    private final int[] capacities = new int[sizes.length];
    private final ArrayList<?>[] groups = new ArrayList<?>[sizes.length];
    private int used;
    private int sections;
    private int sectionCapacity;

    public <T> ArrayList<T> begin() {
        // An interrupted extraction may have skipped finish().
        if (used != 0) {
            Arrays.fill(groups, 0, used, null);
            used = 0;
        }
        return allocate(sectionCapacity);
    }

    public <T> ArrayList<T> group() {
        if (used == groups.length) return new ArrayList<>();
        ArrayList<T> list = allocate(capacities[used]);
        groups[used++] = list;
        return list;
    }

    public void finish(int sectionCount) {
        sectionCapacity = nextCapacity(sections, sectionCount);
        sections = sectionCount;
        for (int i = 0; i < used; i++) {
            int count = groups[i].size();
            capacities[i] = nextCapacity(sizes[i], count);
            sizes[i] = count;
            groups[i] = null;
        }
        Arrays.fill(sizes, used, sizes.length, 0);
        Arrays.fill(capacities, used, capacities.length, 0);
        used = 0;
    }

    // A one-section increase otherwise triggers a copy and 50% ArrayList growth.
    // Leave room for small reversals too. Stop reserving slack once stable or
    // after a large scene change where the previous count predicts little.
    private static int nextCapacity(int previous, int count) {
        if (count >= MAX_HINT) return MAX_HINT;
        int change = Math.abs(count - previous);
        if (count <= 10 || change == 0 || change > count / 8) return count;
        return Math.min(MAX_HINT, count + Math.max(change, count / 32));
    }

    private static <T> ArrayList<T> allocate(int capacity) {
        return capacity <= 10 ? new ArrayList<>() : new ArrayList<>(capacity);
    }
}
