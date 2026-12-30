package dev.primordia.core.tribe;

import java.util.Locale;

/**
 * What kind of neighbour one of a tribe's five rivals is (Tribe plan, "Five rivals, five meetings"): its place in the
 * five fixes what it wants of the player and how its camp looks. Apart from {@link RivalPersonality}, which nudges
 * numbers and may be hidden; a kind is always shown. Rivals past the fifth repeat the five in order.
 */
public enum RivalKind {
    /** The first and nearest: wants food through a lean spell. Camp on stilts by water. */
    HUNGRY,
    /** Wants to see the player's best kin beat its champion. Camp round a fighting ring. */
    PROUD,
    /** Wants one great performance by a full band. Camp of great drums. */
    MUSICAL,
    /** A beast harries its camp; wants it driven off. Camp behind thorn walls. */
    FRIGHTENED,
    /** The largest: wants to be stood up to in a raid. Skull gate and watchfires. */
    WARLIKE;

    /** The kind of rival number {@code index} (0-based) of a tribe. */
    public static RivalKind ofIndex(int index) {
        RivalKind[] all = values();
        return all[Math.floorMod(index, all.length)];
    }

    /** What meeting its want counts as. Each is opened again by another kind of deed, so none can be repeated alone. */
    public RivalWants.Deed deed() {
        return switch (this) {
            case HUNGRY -> RivalWants.Deed.FOOD;
            case MUSICAL -> RivalWants.Deed.MUSIC;
            case PROUD, FRIGHTENED, WARLIKE -> RivalWants.Deed.FIGHT;
        };
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
