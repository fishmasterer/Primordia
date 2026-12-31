package dev.primordia.core.civ.hero;

import java.util.Optional;
import java.util.UUID;

/**
 * What a hero does away from their player: lead a party of their own, govern a place, or lead a caravan (docs/heroes.md). Immutable.
 *
 * @param of where it is to be done: the city or town at a road's far end, the member or the city's trader who is seen along, the place
 *           that is governed, or the caravan. {@link #NOBODY} where a spot says it all
 * @param x  the spot that is guarded, and {@code z}; for {@link Kind#HELP} which trouble it is, by its place in the list of their kinds, and the day they are done; for a {@link HeroErrand} the dawns that are left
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
        CARAVAN,
        /** Is away to put right what a city's people asked for ({@link dev.primordia.core.civ.rival.CityTroubles}). */
        HELP,
        /** Trades at the city {@code of} names for {@code x} more dawns, or is on the way home at 0 ({@link HeroErrand}). */
        TRADE,
        /** Performs at one. */
        PERFORM,
        /** Guards one the town holds. */
        KEEP;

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

    /** An errand at a city with so many dawns of it left; 0 is the way home. */
    public static Duty errand(HeroErrand e, UUID city, int left) {
        return new Duty(e.duty, city, Math.max(0, left), 0);
    }

    /** What a hero was sent to a city for, the way home from it counted. */
    public Optional<HeroErrand> errand() {
        return HeroErrand.of(kind);
    }

    public static Duty of(Kind kind, UUID of) {
        return new Duty(kind, of, 0, 0);
    }

    /** Help for a city with a trouble of this kind, done on day {@code until}; 0 where that isn't settled yet. */
    public static Duty help(UUID city, dev.primordia.core.civ.rival.CityTroubles.Kind trouble, int until) {
        return new Duty(Kind.HELP, city, trouble.ordinal(), until);
    }

    /** What trouble a hero is away for. */
    public Optional<dev.primordia.core.civ.rival.CityTroubles.Kind> trouble() {
        var all = dev.primordia.core.civ.rival.CityTroubles.Kind.values();
        return kind == Kind.HELP && x >= 0 && x < all.length ? Optional.of(all[x]) : Optional.empty();
    }

    /** How a screen asks for it: the kind, and what it is about. */
    public String asked() {
        return kind == Kind.HELP ? kind.id() + ":" + of + "," + x : kind == Kind.GUARD ? kind.id() + ":" + x + "," + z : of.equals(NOBODY) ? kind.id() : kind.id() + ":" + of;
    }

    /** What a screen asked for; empty if it makes no sense. */
    public static Optional<Duty> asked(String said) {
        String[] s = said.split(":", 2);
        for (Kind k : Kind.values()) if (k.id().equals(s[0])) try {
            if (k == Kind.GUARD) {
                String[] at = s[1].split(",", 2);
                return Optional.of(guard(Integer.parseInt(at[0]), Integer.parseInt(at[1])));
            }
            if (k == Kind.HELP) {
                String[] at = s[1].split(",", 2);
                return Optional.of(new Duty(k, UUID.fromString(at[0]), Integer.parseInt(at[1]), 0)).filter(d -> d.trouble().isPresent());
            }
            return Optional.of(of(k, s.length < 2 ? NOBODY : UUID.fromString(s[1])));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}
