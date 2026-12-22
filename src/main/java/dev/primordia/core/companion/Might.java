package dev.primordia.core.companion;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.StageGoals;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Might (Nest system design, "Companions worth bringing"): one number for how strong a creature is in a fight, worked
 * out the same way for your pack, wild creatures, bosses and you. It is what a body can take times what it deals, with
 * the starter body at {@link #STARTER}, so twice the Might beats two of the lesser. A body's own Might comes from its
 * parts through {@link StatCalculator}; bond and the owner's level go on top, as they do on its real health and attack.
 */
public final class Might {
    private Might() {}

    /** The starter body's Might, and what its toughness times its damage comes to before that scale. */
    public static final double STARTER = 10;

    // ---- how a companion grows with you --------------------------------------------------------------------------

    /** More health and attack for each of the owner's evolution levels above 1, and where bond's bonus joins it. */
    public static final double PER_LEVEL = 0.15;

    /** What the owner's level adds to a companion's health and attack: 0 at level 1, 0.6 at level 5. */
    public static double ownerBonus(int level) { return PER_LEVEL * Math.max(0, level - 1); }

    /** A pack creature that isn't the target takes this share of a boss's wide move ({@link MoveRules#wide}). */
    public static final double WIDE_SHARE = 0.5;

    // ---- the number ----------------------------------------------------------------------------------------------

    /** The hit its armour is weighed against: a middling bite. */
    private static final double SAMPLE_HIT = 6;
    /** How much a fast body gains: twice the usual speed is worth a fifth more. */
    private static final double SPEED_WEIGHT = 0.25;

    /** What fighting abilities add to the damage a body deals, beyond its attack. */
    private static final Map<String, Double> STRIKES = Map.of(Abilities.BITE, 0.10, Abilities.POUNCE, 0.10, Abilities.TAIL_SWIPE, 0.08,
            Abilities.SPRINT, 0.05, Abilities.THORNS, 0.05, Abilities.SOUL_HOWL, 0.08);
    /** A shot is fired instead of a bite or two, but it also lands on what a bite can't reach. */
    private static final double SHOOTS = 0.10;
    /** And to what it can take: a fight it can slow or leave costs it less. */
    private static final Map<String, Double> GUARDS = Map.of(Abilities.INTIMIDATE, 0.08, Abilities.GLIDE, 0.05, Abilities.BLINK, 0.10);

    /** Health a body has against {@link #SAMPLE_HIT}, once armour has taken its part. */
    public static double staying(double health, double armour, double toughness, Collection<String> abilities) {
        return health * SAMPLE_HIT / StageGoals.afterArmour(SAMPLE_HIT, armour, toughness) * (1 + sum(GUARDS, abilities));
    }

    /** Damage a second. */
    public static double striking(double attack, double hitsPerSecond, double speed, Collection<String> abilities) {
        return attack * hitsPerSecond * (1 + sum(STRIKES, abilities) + (Shot.isRanged(abilities) ? SHOOTS : 0)) * Math.pow(Math.max(0.05, speed) / Stats.BASE.speed(), SPEED_WEIGHT);
    }

    private static double sum(Map<String, Double> worth, Collection<String> abilities) {
        double s = 0;
        for (var e : worth.entrySet()) if (abilities.contains(e.getKey())) s += e.getValue();
        return s;
    }

    /** Might of anything that fights, from what it has in the world now: gear, bond and rank are already in these. */
    public static double of(double health, double attack, double armour, double toughness, double speed, double hitsPerSecond, Collection<String> abilities) {
        return STARTER * Math.sqrt(staying(health, armour, toughness, abilities) * striking(attack, hitsPerSecond, speed, abilities) / POWER);
    }

    /** A giant or apex stays up as if it had this many times the health: its hide is closed for more than half the fight, and it fights harder as it wears down. */
    private static final double HIDE_STAYS = 2;

    /** The Might of a wild giant or apex whose numbers alone come to {@code might}. */
    public static double hidden(double might) { return might * Math.sqrt(HIDE_STAYS); }

    /** A body's Might, as a wild creature or a companion; {@code bonus} is what bond and the owner's level add to health and attack. */
    public static double of(CreatureProfile body, double bonus) {
        Stats s = body.stats();
        return of(s.health() * CombatRules.WILD_HEALTH_MULTIPLIER * (1 + bonus), s.attack() * (1 + bonus), s.defence(), 0, s.speed(), 1, body.abilities());
    }

    public static double of(Genome body, PartLookup parts, double bonus) {
        return of(StatCalculator.profile(body, parts), bonus);
    }

    /** What the starter body's staying times its striking comes to: four stout legs, a plain mouth and eyes. */
    private static final double POWER = 86.4;

    // ---- how it fights -------------------------------------------------------------------------------------------

    /** One word for how a body fights, by {@code primordia.look.fights.<id>}. */
    public enum Word {
        BRUISER, STRIKER, RUNNER, FLIER, SWIMMER, SHOOTER;

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** A body this fast is a Runner. */
    private static final double RUNS = 0.255;

    public static Word word(CreatureProfile body) {
        Stats s = body.stats();
        Set<String> a = body.abilities();
        if (Shot.isRanged(a)) return Word.SHOOTER;
        if (a.contains(Abilities.GLIDE)) return Word.FLIER;
        if (a.contains(Abilities.SWIM)) return Word.SWIMMER;
        if (s.speed() >= RUNS) return Word.RUNNER;
        double stays = staying(s.health(), s.defence(), 0, a), strikes = striking(s.attack(), 1, s.speed(), a);
        return stays / strikes >= BRUISER_SHARE ? Word.BRUISER : Word.STRIKER;
    }

    /** Health it has for each point of damage it deals from which a body is a Bruiser rather than a Striker. */
    private static final double BRUISER_SHARE = 8;

    /** The parts that give a body the most Might, best first, at most {@code n}: what it would lose without each kind. */
    public static List<String> topParts(Genome body, PartLookup parts, int n) {
        double whole = of(body, parts, 0);
        Map<String, Double> worth = new LinkedHashMap<>();
        for (PartPlacement p : body.parts()) {
            if (worth.containsKey(p.partId()) || parts.get(p.partId()).isEmpty()) continue;
            List<PartPlacement> rest = new ArrayList<>(body.parts());
            rest.removeIf(q -> q.partId().equals(p.partId()));
            Genome without = new Genome(body.format(), body.id(), body.name(), body.author(), body.segments(), body.spineLength(), rest, body.paint(), body.generation(), body.dnaSpent());
            worth.put(p.partId(), whole - of(without, parts, 0));
        }
        return worth.entrySet().stream().filter(e -> e.getValue() > 0.05).sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(n).map(Map.Entry::getKey).toList();
    }

    // ---- before a fight ------------------------------------------------------------------------------------------

    public enum Odds {
        OUTMATCHED, EVEN, STRONG;

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /**
     * How your side's Might together compares with a boss's. A fair fight is about half: it hits one of you at a time,
     * and you step out of its big moves (the level-4 diamond player with three companions of the apex fight model has
     * 0.5 of the apex's; the level-3 iron one with two has 0.5 of a giant's).
     */
    public static final double EVEN_FROM = 0.4, STRONG_FROM = 0.8;

    public static Odds odds(double yours, double boss) {
        double r = yours / Math.max(1e-6, boss);
        return r >= STRONG_FROM ? Odds.STRONG : r >= EVEN_FROM ? Odds.EVEN : Odds.OUTMATCHED;
    }

    /** As shown: a whole number, at least 1. */
    public static int shown(double might) { return (int) Math.max(1, Math.round(might)); }
}
