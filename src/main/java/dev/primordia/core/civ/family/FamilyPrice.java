package dev.primordia.core.civ.family;

import dev.primordia.core.civ.rival.HeldKind;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * What a neighbouring city asks for one of its families, and how many it can spare (docs/town-families.md). All numbers
 * are ours: a family of four brings its town about 200 credits a day, or 100 once the town is big.
 */
public final class FamilyPrice {
    private FamilyPrice() {}

    /** The usual price, before the money scale. */
    public static final int BASE = 400;
    /** Citizens a city has for each family it can spare. */
    public static final int CITIZENS = 12;
    /** From this relation up it asks less, and from {@link #HOSTILE} down it sells to nobody. */
    public static final int LIKED = 50, HOSTILE = -50;

    /** What it asks for its next family, or empty if it won't sell. {@code held} is how the buyer holds the city, {@code sold} how many it sold them today. */
    public static OptionalInt of(int relation, Optional<HeldKind> held, int sold) {
        if (held.isEmpty() && relation <= HOSTILE) return OptionalInt.empty();
        double share = held.filter(k -> k == HeldKind.KINDRED || k == HeldKind.PARTNER).isPresent() ? 0.5
                : relation >= LIKED ? 0.75 : relation < 0 && held.isEmpty() ? 1.5 : 1;
        return OptionalInt.of((int) Math.round(BASE * share * (1 + 0.25 * sold)));
    }

    /** The most families a city of this many citizens offers at once: one at least. */
    public static int most(int citizens) {
        return Math.max(1, citizens / CITIZENS);
    }

    /** How many it offers now: all it can spare at first, then one more for each of the buyer's days. */
    public static int offered(int now, long lastDay, long day, int citizens) {
        int most = most(citizens);
        return lastDay < 0 ? most : Math.max(now, (int) Math.min(most, now + Math.max(0, day - lastDay)));
    }
}
