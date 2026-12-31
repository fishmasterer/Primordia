package dev.primordia.core.voyage.errand;

import java.util.Locale;
import java.util.Optional;

/**
 * One trip of an empire's ship: a real load, or a turn of its own that only counts once it lands ({@link Kind}). Where it is
 * follows from the errands' clock ({@link ErrandRules#leg}), so it is an entity only while someone is near.
 *
 * @param from    the star it sets out from, by address
 * @param spice   what a freighter carries, by the spice's id
 * @param lots    lots still aboard
 * @param leaves  when it leaves, on the errands' clock
 * @param trouble whether raiders find it while a pilot is at the same star
 * @param waited  ticks it has waited so far for somebody it was promised to
 * @param kind    what it is out for
 * @param other   the empire it goes to, for a war fleet and an envoy
 */
public record Errand(long id, String empire, int from, int to, String spice, int lots, long leaves, boolean trouble, long waited, Kind kind, String other) {
    /** What a ship is out for. All but freighters, patrols and ships going home carry out what their empire chose on its turn. */
    public enum Kind {
        /** A load of spice for a star that buys it. */
        FREIGHT(false, 1),
        /** People for a free star, which is their empire's once they land. */
        SETTLERS(true, 1),
        /** What raises one of their raw worlds. */
        BUILDERS(true, 1),
        /** Three ships on their way to raid a star of an enemy's. */
        FLEET(true, 3),
        /** Someone on their way to another empire, for friendship or a treaty. */
        ENVOY(true, 1),
        /** Two ships between two stars of their own. Corsairs find nobody where they are. */
        PATROL(false, 2),
        /** A ship that did what it was sent for, on its way back to its empire's headquarters. */
        HOME(false, 1);

        /** Whether it is an act of its empire's turn. */
        public final boolean act;
        /** How many ships fly. */
        public final int ships;
        public final String id = name().toLowerCase(Locale.ROOT);

        Kind(boolean act, int ships) {
            this.act = act;
            this.ships = ships;
        }

        /** Whether it is an act whose ship can't fight, so others are sent with it once some were lost. */
        public boolean guarded() {
            return act && !armed();
        }

        /** Whether its ships are armed. Raiders leave those alone, and nobody shakes them down. */
        public boolean armed() {
            return this == FLEET || this == PATROL;
        }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return Optional.of(k);
            return Optional.empty();
        }
    }

    /** A freighter's trip. */
    public Errand(long id, String empire, int from, int to, String spice, int lots, long leaves, boolean trouble) {
        this(id, empire, from, to, spice, lots, leaves, trouble, 0, Kind.FREIGHT, "");
    }

    /** Any other trip, which carries nothing to sell. */
    public static Errand of(Kind kind, String empire, int from, int to, String other, long leaves, boolean trouble) {
        return new Errand(0, empire, from, to, "", 0, leaves, trouble, 0, kind, other);
    }

    Errand numbered(long id) {
        return new Errand(id, empire, from, to, spice, lots, leaves, trouble, waited, kind, other);
    }

    /** The same trip, this much later. */
    public Errand later(long ticks) {
        return new Errand(id, empire, from, to, spice, lots, leaves + ticks, trouble, waited, kind, other);
    }

    public Errand with(int lots) {
        return new Errand(id, empire, from, to, spice, Math.max(0, lots), leaves, trouble, waited, kind, other);
    }

    /** The same trip with nobody after it any more. */
    public Errand calm() {
        return new Errand(id, empire, from, to, spice, lots, leaves, false, waited, kind, other);
    }

    /** It drops what it was sent for, and flies to this star with nothing aboard. */
    Errand homeward(int to) {
        return new Errand(id, empire, from, to, "", 0, leaves, false, waited, Kind.HOME, "");
    }

    /** It has waited this much longer. */
    public Errand waiting(long ticks) {
        return new Errand(id, empire, from, to, spice, lots, leaves, trouble, waited + ticks, kind, other);
    }

    public boolean freight() {
        return kind == Kind.FREIGHT;
    }

    /** When it lands, on the errands' clock. */
    public long lands() {
        return leaves + ErrandRules.TRIP;
    }
}
