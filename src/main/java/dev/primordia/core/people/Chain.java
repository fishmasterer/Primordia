package dev.primordia.core.people;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.people.ChainTuning.Key;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.FoodChain;

/**
 * Where two peoples stand to each other in the food chain, worked out from their bodies and never saved: who could prey on whom, who
 * wants the same land, and who lives apart (docs/peoples.md). It moves what they think of each other for as long as the bodies are
 * what they are, and is never written into it. Pure.
 */
public final class Chain {
    private Chain() {}

    /** What the second people is to the first. */
    public enum Link {
        /** The first could prey on the second. */
        HUNTS,
        /** The second could prey on the first. */
        HUNTED,
        /** They want the same land and the same food, or each could prey on the other. */
        RIVALS,
        /** One lives on land, the other in the sea or the caves. */
        APART,
        NONE;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** The same from the other's side. */
        public Link turned() {
            return this == HUNTS ? HUNTED : this == HUNTED ? HUNTS : this;
        }
    }

    /** What of a people its place in the chain goes by. */
    public record Kin(Diet diet, double health, WayOfLife way, Dwelling home) {
        public static Kin of(People.Body b, Dwelling home) {
            return new Kin(b.diet(), b.stats().health(), People.way(b, home), home);
        }
    }

    /** A pack takes on prey this much larger than one hunter alone would. */
    public static final double PACK = 1.5;

    /** What {@code b} is to {@code a}. The first rule that fits is the one. */
    public static Link between(Kin a, Kin b) {
        boolean hunts = preysOn(a, b), hunted = preysOn(b, a);
        if (hunts && hunted) return Link.RIVALS;
        if (hunts) return Link.HUNTS;
        if (hunted) return Link.HUNTED;
        if (home(a) != home(b)) return Link.APART;
        return a.diet() == b.diet() ? Link.RIVALS : Link.NONE;
    }

    /** Whether one could live off the other: the wild hunter's own test ({@link FoodChain#takesOn}), on whole peoples. */
    public static boolean preysOn(Kin hunter, Kin prey) {
        return hunter.diet() == Diet.CARNIVORE && prey.way() != WayOfLife.TANK
                && FoodChain.takesOn(hunter.health() * (hunter.way() == WayOfLife.PACK ? PACK : 1), 1, prey.health());
    }

    /**
     * Whether side A sees side B as prey, by diet and health alone: what villagers and strangers go by ({@link Villagers}).
     *
     * @param pack how many of A hunt together, itself counted; the food chain counts {@link FoodChain#MAX_PACK} at most
     */
    public static boolean prey(Diet a, double aHealth, int pack, Diet b, double bHealth) {
        return a == Diet.CARNIVORE && b != Diet.CARNIVORE && FoodChain.takesOn(aHealth, pack, bHealth);
    }

    public static boolean prey(People.Body a, int pack, People.Body b) {
        return prey(a.diet(), a.stats().health(), pack, b.diet(), b.stats().health());
    }

    /** Land, sea or caves. Who lives in the air lives over the land. */
    private static Dwelling home(Kin k) {
        return k.home() == Dwelling.AIR ? Dwelling.LAND : k.home();
    }

    /** What the first thinks of the second for it, on the scale of -100 to 100, on top of everything else. */
    public static int feels(Link l) {
        return (int) Math.round(switch (l) {
            case HUNTS -> ChainTuning.now(Key.TO_PREY);
            case HUNTED -> ChainTuning.now(Key.TO_HUNTER);
            case RIVALS -> ChainTuning.now(Key.TO_RIVAL);
            case APART -> ChainTuning.now(Key.TO_APART);
            case NONE -> 0;
        });
    }

    /** How many times as strong the second looks to the first, when that looks for an ally against it. */
    public static double fear(Link l) {
        return l == Link.HUNTED ? ChainTuning.now(Key.FEAR) : 1;
    }
}
