package dev.primordia.core.voyage.adventure;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.voyage.Hazard;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * A kind of way into an adventure's site (docs/adventures.md, "Three ways in"). Each is easy for a different body, and none is shut
 * to any: what a body lacks costs it time, breath or health. Pure.
 */
public enum Way {
    /** Under water: for fins and gills. */
    FLOODED,
    /** Over a drop or up a sheer wall: for wings and a strong jump. */
    GAP,
    /** Through a hole a block high, or loose earth: for small bodies and diggers. */
    CRAWL,
    /** Without a light: for night eyes, a light of one's own, or echo. */
    DARK,
    /** Through heat, cold or bad air: for a skin or lungs built for it. */
    FOUL,
    /** Past something heavy: for strength and size. */
    DOOR,
    /** Past somebody who watches it: always there, for a fighter, a sneak or a charmer. */
    GUARDED;

    public final String id = name().toLowerCase(Locale.ROOT);

    /** How many pieces there are of each. */
    public static final int PIECES = 3;
    /** As tall as this or less, a body walks through a hole a block high. */
    public static final double SMALL = 1.0;
    /** A jump from here on is a strong one. A plain body's is 0.42. */
    public static final double LEAPS = 0.6;
    /** Strength from here on moves a heavy door with ease. A body without parts has about {@link #PLAIN}. */
    public static final double STRONG = 9, PLAIN = 4;
    /** How much pushing a heavy door takes: a plain body alone is at it for a good while, a strong one for a few seconds. */
    public static final double DOOR_WEIGHT = 48;

    /** What of a body the ways go by. {@code height} in blocks, {@code jump} its jump strength, {@code arms} how many it has. */
    public record Body(Set<String> abilities, double height, double jump, double attack, double health, int arms) {
        public Body {
            abilities = Set.copyOf(abilities);
        }

        public boolean has(String... any) {
            for (String a : any) if (abilities.contains(a)) return true;
            return false;
        }

        /** How strong it is: what it hits with, how much of it there is and how tall it stands. */
        public double strength() {
            return Math.max(1, attack + health / 4 + 2 * (height - 1));
        }

        public boolean strong() {
            return strength() >= STRONG;
        }
    }

    public static Optional<Way> byId(String id) {
        for (Way w : values()) if (w.id.equals(id)) return Optional.of(w);
        return Optional.empty();
    }

    /** What is in the air of a foul way: one piece each of heat, cold and no air. */
    public static Hazard air(int piece) {
        return List.of(Hazard.HEAT, Hazard.COLD, Hazard.NO_AIR).get(Math.floorMod(piece, PIECES));
    }

    /** Whether this way is easy for a body. Nothing is asked of who goes past a guard: everyone has one way to do that. */
    public boolean easy(Body b, int piece) {
        return switch (this) {
            case FLOODED -> b.has(Abilities.SWIM, Abilities.GILLS);
            case GAP -> b.has(Abilities.GLIDE) || b.jump() >= LEAPS;
            case CRAWL -> b.has(Abilities.DIG) || b.height() <= SMALL;
            case DARK -> b.has(Abilities.NIGHT_EYES, Abilities.ECHO, Abilities.GLOW);
            case FOUL -> air(piece).resist(b.abilities(), Set.of()) >= 1;
            case DOOR -> b.strong();
            case GUARDED -> true;
        };
    }
}
