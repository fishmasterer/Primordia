package dev.primordia.core.voyage;

import dev.primordia.core.faction.RelationRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Envoy favours (voyage.md, "Empires and spice", layer 4): each empire asks three things of a town, one after the
 * other, in its own character. A favour is taken up and reported at the envoy in person, is done once and never
 * comes again, and has no clock: the anti-grind contract's missions rule. The Gloam ask nothing. Pure.
 */
public final class FavourRules {
    private FavourRules() {}

    /** One thing an empire asks, and how much of it. */
    public enum Favour {
        /** Sell lots of the spice they crave at one of their posts. */
        CRAVED(Empire.Trait.TRADER, 3),
        /** Sell spice at this many different Trade Posts, anyone's. */
        THREE_POSTS(Empire.Trait.TRADER, 3),
        /** Sell a lot of every spice there is at their posts. */
        EVERY_SPICE(Empire.Trait.TRADER, Spice.values().length),
        /** Beat their champion, who steps out when you ask for the duel. */
        CHAMPION(Empire.Trait.WARLIKE, 1),
        /** Bring down a Corsair in the Void. */
        CORSAIR(Empire.Trait.WARLIKE, 1),
        /** Break a party of the Gloam: a raid on the last ring, or the cordon at the Kiln. */
        GLOAM(Empire.Trait.WARLIKE, 1),
        /** Survey this many species, on any planets. */
        SURVEY(Empire.Trait.DEVOUT, 5),
        /** Survey every species of one planet. */
        WHOLE_WORLD(Empire.Trait.DEVOUT, 1),
        /** Make the land round one of your outposts Living. */
        LIVING(Empire.Trait.DEVOUT, 1),
        /** Found an outpost. */
        OUTPOST(Empire.Trait.BUILDER, 1),
        /** Finish this many buildings at one outpost. */
        WORKS(Empire.Trait.BUILDER, 4),
        /** Stand this many Emitters round one outpost. */
        EMITTERS(Empire.Trait.BUILDER, 3);

        public final Empire.Trait trait;
        public final int need;
        public final String id;

        Favour(Empire.Trait trait, int need) {
            this.trait = trait;
            this.need = need;
            this.id = name().toLowerCase(Locale.ROOT);
        }

        /** Whether this favour is counted as things happen (a sale, a fight won) and not read off how the town stands. */
        public boolean counted() {
            return switch (this) {
                case CRAVED, THREE_POSTS, EVERY_SPICE, CHAMPION, CORSAIR, GLOAM -> true;
                default -> false;
            };
        }
    }

    /** What the first, second and third favour are worth: standing with the empire, and DNA for whoever reports it. */
    private static final int[] METER = {8, 10, 12}, DNA = {30, 50, 80};
    /** A town that has done all three allies at this meter, not {@link RelationRules#ALLY_MIN}. */
    public static final int FRIEND_ALLY_MIN = 50;

    /** The favours an empire of this trait asks, in order. A Hoarder (the Gloam) asks none. */
    public static List<Favour> chain(Empire.Trait trait) {
        List<Favour> out = new ArrayList<>();
        for (Favour f : Favour.values()) if (f.trait == trait) out.add(f);
        return out;
    }

    /** The favour an empire asks next of a town that has done {@code done} of them, or empty when it has none left. */
    public static Optional<Favour> next(Empire.Trait trait, int done) {
        List<Favour> c = chain(trait);
        return done >= 0 && done < c.size() ? Optional.of(c.get(done)) : Optional.empty();
    }

    /** Whether a town has done everything this empire asks: it is the empire's friend for good. */
    public static boolean friend(Empire.Trait trait, int done) {
        List<Favour> c = chain(trait);
        return !c.isEmpty() && done >= c.size();
    }

    public static int meter(int index) {
        return METER[Math.max(0, Math.min(METER.length - 1, index))];
    }

    public static int dna(int index) {
        return DNA[Math.max(0, Math.min(DNA.length - 1, index))];
    }

    /** The meter a town needs to ally. */
    public static int allyMin(boolean friend) {
        return friend ? FRIEND_ALLY_MIN : RelationRules.ALLY_MIN;
    }

    /** The find a pilot gets with an empire's last favour: it opens that empire's own ship part in the Shipyard. */
    public static String find(Empire.Trait trait) {
        return "envoy_" + trait.id;
    }

    /** The ship part an empire of this trait gives with its last favour. */
    public static Optional<ShipPart> part(Empire.Trait trait) {
        for (ShipPart p : ShipPart.values()) if (p.unlock.equals(find(trait))) return Optional.of(p);
        return Optional.empty();
    }

    /** Whether a favour is done at this progress. */
    public static boolean done(Favour f, int progress) {
        return progress >= f.need;
    }
}
