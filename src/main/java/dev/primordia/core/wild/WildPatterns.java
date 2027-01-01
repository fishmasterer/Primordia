package dev.primordia.core.wild;

import dev.primordia.core.genome.CoatPatterns;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.Quirks;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.wild.spawn.BucketOdds;
import dev.primordia.core.wild.spawn.Niche;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which marking a wild species' coat has. The kind of animal says what it can be (a mammal may have rosettes and never scales), and the
 * land what is likely: stripes and nets in tall grass, dapples and masks in a forest, plain and dark-backed coats on snow, warning rings
 * where it is wet and green. How rare it is ({@link CoatPatterns}) is drawn first, with the odds rare species have, so a very rare one
 * is on very few species anywhere. All of it is drawn from the species' own number, so a species keeps it.
 *
 * <p>Once 0.49.0 is out these lists are fixed: a pattern added to one moves the pick of species that players know. A later one needs a
 * way for worlds begun before it to keep theirs.
 */
public final class WildPatterns {
    private WildPatterns() {}

    /** Some of each kind stay plain, so that a marked one stands out. */
    private static final Map<String, List<String>> KINDS = Map.of(
            "mammal", List.of("solid", "gradient", "belly", "stripes", "spots", "saddle", "banded_tail", "speckles", "brindle", "blots", "cape", "dipped", "socks", "points", "blaze", "collar", "dorsal", "flank", "okapi", "frosted", "rosettes", "patches", "dapple", "mask", "lines", "belt", "net", "marbled", "cheetah"),
            "reptile", List.of("solid", "gradient", "belly", "stripes", "ridge", "mottled", "banded_tail", "speckles", "streaks", "chevrons", "blots", "dorsal", "flank", "dipped", "bands", "scales", "net", "lines", "diamonds", "marbled", "warning", "eyespots"),
            "bird", List.of("solid", "belly", "gradient", "saddle", "speckles", "streaks", "chevrons", "cape", "dipped", "collar", "flank", "points", "frosted", "mask", "bands", "dapple", "scales", "belt", "eyespots"),
            "amphibian", List.of("solid", "spots", "mottled", "belly", "blots", "speckles", "dorsal", "streaks", "flank", "dipped", "lines", "patches", "marbled", "bands", "warning", "eyespots", "net"),
            "insect", List.of("solid", "spots", "ridge", "speckles", "chevrons", "streaks", "dipped", "cape", "collar", "blots", "dorsal", "bands", "diamonds", "marbled", "warning", "eyespots", "net"));

    private static final Map<Land, List<String>> LANDS = Map.of(
            Land.GRASS, List.of("stripes", "net", "spots", "patches", "belly", "dapple", "lines", "scales", "flank", "okapi", "blaze", "cheetah", "streaks"),
            Land.FOREST, List.of("dapple", "mask", "banded_tail", "lines", "mottled", "gradient", "stripes", "brindle", "chevrons", "okapi", "dorsal", "diamonds"),
            Land.DARK, List.of("eyespots", "ridge", "mottled", "bands", "belt", "mask", "gradient", "cape", "points", "dipped", "marbled"),
            Land.DESERT, List.of("belly", "saddle", "lines", "bands", "net", "scales", "speckles", "dorsal", "flank", "diamonds", "streaks", "cheetah"),
            Land.JUNGLE, List.of("stripes", "rosettes", "warning", "eyespots", "spots", "bands", "brindle", "chevrons", "collar", "marbled"),
            Land.SNOW, List.of("gradient", "mask", "rosettes", "banded_tail", "belly", "frosted", "points", "socks", "speckles"),
            Land.SWAMP, List.of("mottled", "warning", "spots", "bands", "scales", "ridge", "blots", "streaks", "dorsal", "marbled"),
            Land.SHORE, List.of("belly", "mottled", "eyespots", "belt", "bands", "saddle", "speckles", "dipped", "collar", "flank"),
            Land.HILLS, List.of("rosettes", "patches", "saddle", "belt", "gradient", "belly", "cape", "blots", "blaze", "socks", "frosted"));

    /** How much likelier a marking is in a land it suits. */
    private static final int AT_HOME = 4;

    /** The markings of one tier a kind of animal may have in a land, each with how likely it is. */
    public static Map<String, Integer> likely(String kind, Land land, Niche.Bucket tier) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String p : KINDS.getOrDefault(kind, KINDS.get("reptile")))
            if (CoatPatterns.tier(p) == tier) out.put(p, land != null && LANDS.get(land).contains(p) ? AT_HOME : 1);
        return out;
    }

    /**
     * @param rare the species' own number for how rare its marking is, 0 to 1
     * @param roll its number for which one of those it is, 0 to 1
     */
    public static String of(String kind, Land land, double rare, double roll) {
        // A kind with none that rare has one of the next rarest: there is always a common one.
        for (int t = BucketOdds.DEFAULT.roll(rare).ordinal(); t >= 0; t--) {
            Map<String, Integer> all = likely(kind, land, Niche.Bucket.values()[t]);
            double left = Math.max(0, Math.min(0.999999, roll)) * all.values().stream().mapToInt(n -> n).sum();
            for (var e : all.entrySet()) if ((left -= e.getValue()) < 0) return e.getKey();
        }
        return "solid";
    }

    /**
     * A wild species' design with its marking on. Only a plain coat on a sculpted body gets one: a native of another planet has its own,
     * and a small swimmer its painted one.
     */
    public static Genome wear(Genome g, Land land) {
        if (g.paint() == null || !CoatPatterns.kind(g.paint().pattern()).equals("solid")) return g;
        for (PartPlacement p : g.parts()) {
            if (!HomeBodies.isHome(p.partId())) continue;
            long id = g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits();
            String pattern = of(WildDesigns.kindOf(p.partId()), land, Quirks.hash(id, 77, 0, 0), Quirks.hash(id, 77, 1, 0));
            Paint was = g.paint();
            return pattern.equals("solid") ? g : GenomeEdits.withPaint(g, new Paint(was.base(), was.accent(), was.detail(), was.pattern() != null && was.pattern().startsWith("calm") ? "calm_" + pattern : pattern));
        }
        return g;
    }
}
