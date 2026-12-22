package dev.primordia.core.money;

import java.util.Optional;

/**
 * An amount of money: a player's, or a town's. It is a whole number from 0 to {@link #MAX}, never an item, and nothing
 * can take it below 0 or past the most it holds.
 */
public record Purse(int balance) {
    /** The most a purse holds. */
    public static final int MAX = 1_000_000_000;
    public static final Purse EMPTY = new Purse(0);

    public Purse {
        if (balance < 0 || balance > MAX) throw new IllegalArgumentException("A purse can't hold " + balance);
    }

    /** A purse from a saved number, brought into range. */
    public static Purse of(int saved) {
        return new Purse(Math.max(0, Math.min(MAX, saved)));
    }

    public boolean canPay(int price) {
        return price >= 0 && price <= balance;
    }

    /** The purse after paying, or empty if it can't. */
    public Optional<Purse> pay(int price) {
        return canPay(price) ? Optional.of(new Purse(balance - price)) : Optional.empty();
    }

    /** How much more fits. */
    public int room() {
        return MAX - balance;
    }

    /** The purse after earning {@code n}. What doesn't fit is lost. */
    public Purse earn(int n) {
        if (n < 0) throw new IllegalArgumentException("Can't earn " + n);
        return new Purse(balance + Math.min(n, room()));
    }
}
