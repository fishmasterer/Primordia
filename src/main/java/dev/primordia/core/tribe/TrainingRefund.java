package dev.primordia.core.tribe;

import java.util.Map;

/** What a tribe's kin training and job mastery had cost, given back when both were dropped for {@link JobBodies}. Old prices: never change them. */
public final class TrainingRefund {
    private TrainingRefund() {}

    private static final int[] TRAINING = {150, 250, 400, 650, 1000}, MASTERY = {60, 120, 300};

    public static int dna(int kinTier, Map<String, Integer> mastery) {
        int sum = first(TRAINING, kinTier);
        for (int rank : mastery.values()) sum += first(MASTERY, rank);
        return sum;
    }

    private static int first(int[] prices, int n) {
        int sum = 0;
        for (int i = 0; i < Math.min(n, prices.length); i++) sum += prices[i];
        return sum;
    }
}
