package com.example.pingmod.client;

/** Standalone deterministic workload. No Minecraft client or wall-clock sleeps. */
public final class BudgetChecks {
    public static void main(String[] args) {
        var budget = new MobCheckBudget();
        for (int round = 0; round < 200; round++) {
            for (long cost : new long[]{0, 5_000, 50_000, 125_000, 499_999, 500_000, 900_000}) {
                budget.reset();
                int checks = 0;
                while (budget.available() && checks < 64) {
                    budget.record(cost);
                    checks++;
                }
                long expected = cost == 0 ? 32 : Math.min(32, (500_000 + cost - 1) / cost);
                if (checks != expected || budget.available()) throw new AssertionError("cost " + cost);
                if (round == 0) System.out.println(cost + " ns/check: " + checks + " checks vs 32");
            }
        }
        budget.reset();
        budget.record(100_000);
        budget.record(399_999);
        if (!budget.available()) throw new AssertionError("early cutoff");
        budget.record(1);
        if (budget.available()) throw new AssertionError("missed cutoff");
        System.out.println("PASS 1400 tick budgets, mixed costs and exact boundary");
    }
}
