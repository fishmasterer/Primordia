package dev.primordia.core.companion;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartCategories;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Which danger a companion notices before its owner does, by the senses its body has ({@code docs/companion-natures.md}).
 * Each kind misses something another catches, so a second one is worth its place on a body. Pure.
 */
public final class SenseRules {
    private SenseRules() {}

    /** Eyes need a clear view and light; night eyes only the view; ears and feelers neither, but don't reach as far. */
    public enum Sense {
        EYES, NIGHT_EYES, EARS;

        /** What it says of this sense on a part's card. */
        public String key() { return "editor.sense." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** Light at or below this is dark to eyes that aren't made for it; the open ground at night is. */
    public static final int DARK = 7;
    /** Eyes reach this much of the way in the dark. */
    public static final double IN_THE_DARK = 0.5;
    /** Ears and feelers reach no further than this, and so far up or down: what walks in a cave below is no danger yet. */
    public static final double EARSHOT = 16, EARS_UP_AND_DOWN = 4;
    /** Eyes see what is within this many degrees of the way the body faces. */
    public static final double FACES = 100;
    /** The owner has something in view within this many degrees of the middle of it, and in the dark only this near. */
    public static final double OWNER_SEES = 50, OWNER_SEES_IN_THE_DARK = 10;

    /** How long a companion stares, when it glances back at its owner, and how long before the pack gives another cue (ticks). */
    public static final int STARES = 70, GLANCES_AT = 35, GLANCES = 14, QUIET = 400;
    /** A danger shown once isn't shown again until it has been gone this long (ticks), nor what is this near it (blocks). */
    public static final int FORGETS = 1200;
    public static final double SAME_LOT = 8;

    /** The sense a part gives, if any. */
    public static Optional<Sense> of(PartDefinition d) {
        return switch (PartCategories.of(d)) {
            case EYES -> Optional.of(d.abilities().contains(Abilities.NIGHT_EYES) ? Sense.NIGHT_EYES : Sense.EYES);
            case EARS -> Optional.of(Sense.EARS);
            default -> Optional.empty();
        };
    }

    public static Set<Sense> of(Genome body, PartLookup parts) {
        Set<Sense> out = EnumSet.noneOf(Sense.class);
        for (PartPlacement p : body.parts()) parts.get(p.partId()).flatMap(SenseRules::of).ifPresent(out::add);
        return out;
    }

    /**
     * What a companion sees or hears of one danger.
     *
     * @param off    how far away it is, and how much of that is up or down
     * @param aside  degrees between where the companion's body faces and the danger
     * @param clear  nothing stands between them
     * @param light  at the danger, 0 to 15
     */
    public record Danger(double off, double up, double aside, boolean clear, int light) {}

    /**
     * The sense that notices it, if one does.
     *
     * @param hears the body's senses, blocks
     * @param sees  the same with what night eyes add by night
     */
    public static Optional<Sense> notices(Set<Sense> has, double hears, double sees, Danger d) {
        if (d.clear && d.aside <= FACES) {
            if (has.contains(Sense.NIGHT_EYES) && d.off <= sees) return Optional.of(Sense.NIGHT_EYES);
            if (has.contains(Sense.EYES) && d.off <= (d.light <= DARK ? sees * IN_THE_DARK : sees)) return Optional.of(Sense.EYES);
        }
        return has.contains(Sense.EARS) && d.off <= Math.min(hears, EARSHOT) && Math.abs(d.up) <= EARS_UP_AND_DOWN ? Optional.of(Sense.EARS) : Optional.empty();
    }

    /** Whether the owner has it in view themselves, so that nobody needs to show them. */
    public static boolean ownerSees(double off, double aside, boolean clear, int light) {
        return clear && aside <= OWNER_SEES && (light > DARK || off <= OWNER_SEES_IN_THE_DARK);
    }
}
