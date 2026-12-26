package dev.primordia.core.civ.war;

import dev.primordia.core.civ.war.GuardRules.Kit;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.Might;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;

/**
 * Which kind of soldier a body makes (docs/squads.md). Its parts decide, as they decide the one word for how it fights
 * ({@link Might#word}): one that can shoot is a Watcher, a quick or gliding one a Runner, a tough one a Warden and one that
 * bites hard a Brawler. Gear and the player have no say in it. Pure.
 */
public final class TroopTypes {
    private TroopTypes() {}

    /** A body this quick is a Runner, and each step past it makes a better one. */
    public static final double QUICK = 0.28;
    /** Health it has for each point of damage it deals, from which a body is a Warden rather than a Brawler. */
    public static final double TOUGH = 3.5;
    /** Blocks a Watcher shoots with a part made for it, and throws a spear with hands. */
    public static final int SHOOTS = 16, THROWS = 10;

    /**
     * @param kind    what it is best at
     * @param quality how good its body is at that, 1 to 3
     * @param hands   whether it can hold a spear, so that it can stand with the Watchers and throw
     * @param shoots  whether a part of it shoots
     */
    public record Fit(Kit kind, int quality, boolean hands, boolean shoots) {
        /** Whether a squad of this kind takes it. */
        public boolean serves(Kit k) {
            return k == kind || k == Kit.WATCHER && (hands || shoots);
        }

        /** How good it is as this kind, 1 to 3; 0 where it can't serve as one. */
        public int quality(Kit k) {
            return k == kind ? quality : serves(k) ? 1 : 0;
        }

        /** Blocks it reaches as a Watcher. */
        public int reach() {
            return shoots ? SHOOTS : THROWS;
        }
    }

    public static Fit of(Genome body, PartLookup parts) {
        CreatureProfile p = StatCalculator.profile(body, parts);
        boolean shoots = Shot.isRanged(p.abilities()), hands = hands(body, parts);
        Stats s = p.stats();
        double ratio = Might.staying(s.health(), s.defence(), 0, p.abilities()) / Math.max(1e-6, Might.striking(s.attack(), 1, s.speed(), p.abilities()));
        if (shoots) return new Fit(Kit.WATCHER, steps(s.perception(), 15, 18), hands, true);
        if (s.speed() >= QUICK || p.abilities().contains(Abilities.GLIDE)) return new Fit(Kit.RUNNER, steps(s.speed(), 0.3, 0.33), hands, false);
        if (ratio >= TOUGH) return new Fit(Kit.WARDEN, steps(ratio, 5, 7), hands, false);
        return new Fit(Kit.BRAWLER, steps(-ratio, -2.4, -1.5), hands, false);
    }

    /** Whether a part is of the sort a kind fights with: a better tier of one is what its next tier wears. */
    public static boolean counts(Kit kind, PartDefinition d) {
        Stats s = d.stats();
        return switch (kind) {
            case WARDEN -> s.defence() >= 1 || s.health() >= 3;
            case BRAWLER -> s.attack() >= 1.5;
            case WATCHER -> Shot.isRanged(d.abilities()) || s.perception() >= 1;
            case RUNNER -> s.speed() >= 0.01 || d.abilities().contains(Abilities.GLIDE);
        };
    }

    /** Whether any of these parts is of a kind's sort and of a tier at least this high. */
    public static boolean found(Kit kind, int tier, Iterable<String> ids, PartLookup parts) {
        for (String id : ids) if (PartTiers.tierOf(id) >= tier && parts.get(id).filter(d -> counts(kind, d)).isPresent()) return true;
        return false;
    }

    private static int steps(double v, double two, double three) {
        return v >= three ? 3 : v >= two ? 2 : 1;
    }

    /** Arms that can hold something: any without a claw, blade or pincer, which are the arms with a move of their own. */
    private static boolean hands(Genome body, PartLookup parts) {
        for (PartPlacement p : body.parts()) if (parts.get(p.partId()).filter(TroopTypes::hand).isPresent()) return true;
        return false;
    }

    private static boolean hand(PartDefinition d) {
        return d.slot().is(PartSlot.ARM) && d.moves().isEmpty();
    }
}
