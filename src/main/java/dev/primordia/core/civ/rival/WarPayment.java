package dev.primordia.core.civ.rival;

import java.util.UUID;

/**
 * Money a peace carries ({@link WarPayRules}): one side pays the other a fixed sum at each dawn that counts.
 *
 * @param from   who pays: a rival side, or the town whose leader agreed to it
 * @param to     who is paid: a rival side, or the town whose leader took the peace
 * @param daily  the sum, fixed when the peace was made
 * @param left   dawns it is still owed for
 * @param missed dawns a town could not pay
 */
public record WarPayment(UUID from, UUID to, int daily, int left, int missed) {
    public WarPayment {
        daily = Math.max(0, daily);
        left = Math.max(0, left);
        missed = Math.max(0, missed);
    }

    /** All that is still owed. */
    public int rest() {
        return (int) Math.min(Integer.MAX_VALUE, (long) daily * left);
    }

    public boolean between(UUID x, UUID y) {
        return from.equals(x) && to.equals(y) || from.equals(y) && to.equals(x);
    }

    public WarPayment paid() {
        return new WarPayment(from, to, daily, left - 1, missed);
    }

    public WarPayment miss() {
        return new WarPayment(from, to, daily, left, missed + 1);
    }
}
