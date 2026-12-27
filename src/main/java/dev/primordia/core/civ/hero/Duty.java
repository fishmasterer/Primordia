package dev.primordia.core.civ.hero;

import java.util.Optional;
import java.util.UUID;

/**
 * What a hero does away from their player: lead a party of their own, govern a place, or lead a caravan (docs/heroes.md). Immutable.
 *
 * @param of where it is to be done: the city or town at a road's far end, the member or the city's trader who is seen along, the place
 *           that is governed, or the caravan. {@link #NOBODY} where a spot says it all
 * @param x  the spot that is guarded, and {@code z}
 */
public record Duty(Kind kind, UUID of, int x, int z) {
    public enum Kind {
        /** Goes with their player, as any hero does. */
        NONE,
        /** Leads a party after their player. */
        FOLLOW,
        /** Keeps a spot and goes for foes near it. */
        GUARD,
        /** Walks a road to and fro. */
        PATROL,
        /** Goes along with a member of the town, or with a city's trader. */
        ESCORT,
        /** Governs the town or a city it holds. */
        GOVERN,
        /** Leads a caravan of their player's, which {@code of} names. */
        CARAVAN;

        /** Whether whoever does it leads a party. */
        public boolean leads() {
            return this == FOLLOW || this == GUARD || this == PATROL || this == ESCORT;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final UUID NOBODY = new UUID(0, 0);
    public static final Duty NONE = new Duty(Kind.NONE, NOBODY, 0, 0), FOLLOW = new Duty(Kind.FOLLOW, NOBODY, 0, 0);

    public static Duty guard(int x, int z) {
        return new Duty(Kind.GUARD, NOBODY, x, z);
    }

    public static Duty of(Kind kind, UUID of) {
        return new Duty(kind, of, 0, 0);
    }

    /** How a screen asks for it: the kind, and what it is about. */
    public String asked() {
        return kind == Kind.GUARD ? kind.id() + ":" + x + "," + z : of.equals(NOBODY) ? kind.id() : kind.id() + ":" + of;
    }

    /** What a screen asked for; empty if it makes no sense. */
    public static Optional<Duty> asked(String said) {
        String[] s = said.split(":", 2);
        for (Kind k : Kind.values()) if (k.id().equals(s[0])) try {
            if (k == Kind.GUARD) {
                String[] at = s[1].split(",", 2);
                return Optional.of(guard(Integer.parseInt(at[0]), Integer.parseInt(at[1])));
            }
            return Optional.of(of(k, s.length < 2 ? NOBODY : UUID.fromString(s[1])));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}
