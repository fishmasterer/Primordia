package dev.primordia.core.progress;

import java.util.OptionalInt;

/**
 * DNA arithmetic in one place. Balances never go below zero and never wrap past {@link Integer#MAX_VALUE} (an op
 * running {@code /primordia dna add 2000000000} twice used to wrap to a negative sum, which clamped to 0 DNA).
 */
public final class DnaBalance {
    private DnaBalance() {}

    /** {@code a + b}, held between 0 and {@link Integer#MAX_VALUE}. */
    public static int add(int a, int b) {
        long sum = (long) a + b;
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, sum));
    }

    /** Lifetime DNA after earning {@code amount}; spending (a negative amount) doesn't lower it. */
    public static int lifetimeAfter(int lifetime, int amount) {
        return add(lifetime, Math.max(0, amount));
    }

    /** The balance after paying {@code cost}, or empty if it can't be afforded. A cost of 0 or less always succeeds. */
    public static OptionalInt spend(int balance, int cost) {
        if (cost <= 0) return OptionalInt.of(add(balance, -cost));
        return balance >= cost ? OptionalInt.of(balance - cost) : OptionalInt.empty();
    }
}
