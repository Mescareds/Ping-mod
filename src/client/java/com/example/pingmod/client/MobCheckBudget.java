package com.example.pingmod.client;

/** Render-thread only. Charge actual checks, excluding time between frames. */
final class MobCheckBudget {
    private static final int MAX_CHECKS = 32;
    private static final long MAX_NANOS = 500_000L;
    private int checks;
    private long spent;

    boolean available() {
        return checks < MAX_CHECKS && spent < MAX_NANOS;
    }

    // Finish the current mob's visibility test before refusing more work.
    void record(long elapsedNanos) {
        checks++;
        spent += elapsedNanos;
    }

    void reset() {
        checks = 0;
        spent = 0;
    }
}
