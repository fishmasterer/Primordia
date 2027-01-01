package dev.primordia.core.part;

import dev.primordia.core.progress.UnlockRule;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Part tiers: better versions of a part with the same model, as in Spore, where most parts come in four tiers at
 * rising DNA prices (research/spore-density-check.md, gap 1). A part file with {@code "tiers": 3} also makes
 * {@code <id>_2} and {@code <id>_3} (with the model {@code <model>_2} and {@code <model>_3} when the art exists).
 * A higher tier has stronger good stats, a stronger display, one more complexity point per tier (tiers spec) and the
 * same drawbacks, so it is an upgrade that costs more DNA. The tier also sets the level of the
 * abilities the part grants (see {@link #abilityLevels}).
 *
 * <p>Tiers are found, not bought: finding a part you already own (a fossil, a sample, an alpha's part) refines it
 * to the next tier instead. So a biome's fossils stay worth digging after you own its parts.
 */
public final class PartTiers {
    private PartTiers() {}

    /** The highest tier: tier IV comes only from winning a rival city ({@code BodyGrowth#tierFour}). */
    public static final int MAX = 4;
    /** The highest tier a part file may ask for, and the highest that finding a part again refines it to. */
    public static final int FOUND_MAX = 3;
    /** Good stats grow by this share of the base per tier above I. */
    public static final double STAT_STEP = 0.4;
    /** DNA price of each tier as a multiple of tier I, roughly Spore's 25, 75, 150 ladder scaled down. */
    private static final double[] COST = {1, 1, 2, 3.5, 5};
    /** An active ability's cooldown shrinks by this share per level above 1. */
    public static final double COOLDOWN_STEP = 0.15;
    /** An active ability's strength grows by this share per level above 1. */
    public static final double POWER_STEP = 0.2;

    /** "primordia:arm_claw" with tier 2 → "primordia:arm_claw_2" (the tiers spec's ids). Tier 1 is the base id. */
    public static String id(String base, int tier) {
        return tier <= 1 ? base : base + "_" + tier;
    }

    /** The tier a part id names: 2 for "…_2", 1 for a base part. */
    public static int tierOf(String id) {
        int i = id.lastIndexOf('_');
        if (i < 0 || i + 2 != id.length()) return 1;
        int t = id.charAt(i + 1) - '0';
        return t >= 2 && t <= MAX ? t : 1;
    }

    /** The tier I id of a part: "primordia:arm_claw_3" → "primordia:arm_claw". */
    public static String baseOf(String id) {
        return tierOf(id) == 1 ? id : id.substring(0, id.lastIndexOf('_'));
    }

    /**
     * The part file's own definition plus one derived definition per tier above I, in tier order. A part with all
     * {@link #FOUND_MAX} found tiers also gets tier IV, which only a rival city's win gives.
     */
    public static Map<String, PartDefinition> expand(PartDefinition base, int tiers) {
        Map<String, PartDefinition> out = new LinkedHashMap<>();
        out.put(base.id(), base);
        int top = tiers >= FOUND_MAX ? MAX : Math.min(FOUND_MAX, tiers);
        for (int t = 2; t <= top; t++) {
            PartDefinition d = derive(base, t);
            out.put(d.id(), d);
        }
        return out;
    }

    /** Tier {@code t} of a base part. */
    public static PartDefinition derive(PartDefinition base, int t) {
        double f = 1 + STAT_STEP * (t - 1);
        Stats s = base.stats();
        Stats better = new Stats(up(s.health(), f), up(s.speed(), f), up(s.attack(), f), up(s.defence(), f),
                up(s.perception(), f), up(s.jump(), f));
        PartDisplay display = base.display().isNone() ? base.display()
                : new PartDisplay(base.display().type(), base.display().power() + (t - 1));
        UnlockRule unlock = new UnlockRule(UnlockRule.Type.REFINE, id(base.id(), t - 1), 0);
        // One complexity point a tier (tiers spec), so the level cap still bites.
        return new PartDefinition(id(base.id(), t), base.slot(), base.complexity() + (t - 1), cost(base.cost(), t), better,
                base.abilities(), base.reach(), base.diet(), unlock, display, base.moves(), base.guard(), base.family(), base.blunt(), base.work(), base.senses());
    }

    /** Only good stats grow: a shell's speed penalty stays as it was. */
    private static double up(double v, double f) {
        return v > 0 ? Math.round(v * f * 1000) / 1000.0 : v;
    }

    public static int cost(int base, int tier) {
        return (int) Math.round(base * COST[Math.max(1, Math.min(MAX, tier))]);
    }

    /**
     * What finding {@code id} gives a player who has {@code unlocked}: the lowest tier of its line they lack, so a
     * first find is tier I and each repeat find refines it one step, or nothing once the line is complete. Finding a
     * tier III sample with nothing of the line still gives tier I.
     */
    public static Optional<String> onFind(String id, Collection<String> unlocked, PartLookup parts) {
        String base = baseOf(id);
        if (!unlocked.contains(base)) return Optional.of(base);
        for (int t = 2; t <= FOUND_MAX; t++) {
            String next = id(base, t);
            if (parts.get(next).isEmpty()) return Optional.empty();
            if (!unlocked.contains(next)) return Optional.of(next);
        }
        return Optional.empty();
    }

    /** True while finding {@code id} again would still give something. */
    public static boolean worthFinding(String id, Collection<String> unlocked, PartLookup parts) {
        return onFind(id, unlocked, parts).isPresent();
    }

    /**
     * How much bigger a tier looks than tier 1: about a fifth per tier for horns, spikes, quills and tail clubs,
     * less for wings and fins so the span stays sane. Legs, arms, mouths and the body never grow; they get their
     * extra pieces from the tier art instead.
     */
    public static double lookScale(String id, boolean wingOrFin) {
        int t = tierOf(id);
        return 1 + (t - 1) * (wingOrFin ? 0.15 : 0.2);
    }

    /** Parts with the tiers of each line together, lowest first; the lines keep the order their first part came in. */
    public static java.util.List<java.util.List<PartDefinition>> lines(Collection<PartDefinition> parts) {
        Map<String, java.util.List<PartDefinition>> out = new LinkedHashMap<>();
        for (PartDefinition d : parts) out.computeIfAbsent(baseOf(d.id()), k -> new java.util.ArrayList<>()).add(d);
        for (var line : out.values()) line.sort(java.util.Comparator.comparingInt(d -> tierOf(d.id())));
        return new java.util.ArrayList<>(out.values());
    }

    /** Roman numeral for a tier: "", "II", "III", "IV". */
    public static String numeral(int tier) {
        return switch (tier) {
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            default -> "";
        };
    }

    /**
     * Each ability's level from 1 to {@link #MAX}: the highest tier among the body's parts that grant it, so swapping
     * a part for a better tier levels its ability up, as Spore's part levels do.
     */
    public static Map<String, Integer> abilityLevels(Iterable<PartDefinition> bodyParts) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (PartDefinition d : bodyParts) {
            int t = tierOf(d.id());
            for (String a : d.abilities()) out.merge(a, t, Math::max);
        }
        return out;
    }

    /** Share of the normal cooldown an active ability at {@code level} waits: 1, 0.85, 0.7, 0.55. */
    public static double cooldownShare(int level) {
        return 1 - COOLDOWN_STEP * (Math.max(1, Math.min(MAX, level)) - 1);
    }

    /** How strong an active ability at {@code level} hits: 1, 1.2, 1.4, 1.6. */
    public static double power(int level) {
        return 1 + POWER_STEP * (Math.max(1, Math.min(MAX, level)) - 1);
    }
}
