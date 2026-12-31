package dev.primordia.core.wild;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which marking a wild species' coat has. The kind of animal says what it can be (a mammal may have rosettes and never scales), and the
 * land what is likely: stripes and nets in tall grass, dapples and masks in a forest, plain and dark-backed coats on snow, warning rings
 * where it is wet and green. It is drawn from the species' own number, so a species keeps it.
 */
public final class WildPatterns {
    private WildPatterns() {}

    /** Some of each kind stay plain, so that a marked one stands out. */
    private static final Map<String, List<String>> KINDS = Map.of(
            "mammal", List.of("solid", "gradient", "belly", "stripes", "spots", "rosettes", "patches", "dapple", "saddle", "banded_tail", "mask", "lines", "belt", "net"),
            "reptile", List.of("solid", "bands", "scales", "net", "lines", "ridge", "mottled", "stripes", "warning", "eyespots", "gradient"),
            "bird", List.of("solid", "belly", "mask", "bands", "dapple", "saddle", "gradient", "scales"),
            "amphibian", List.of("solid", "spots", "warning", "mottled", "lines", "eyespots", "patches", "belly"),
            "insect", List.of("solid", "bands", "warning", "spots", "eyespots", "ridge"));

    private static final Map<Land, List<String>> LANDS = Map.of(
            Land.GRASS, List.of("stripes", "net", "spots", "patches", "belly", "dapple", "lines", "scales"),
            Land.FOREST, List.of("dapple", "mask", "banded_tail", "lines", "mottled", "gradient", "stripes"),
            Land.DARK, List.of("eyespots", "ridge", "mottled", "bands", "belt", "mask", "gradient"),
            Land.DESERT, List.of("belly", "saddle", "lines", "bands", "net", "scales"),
            Land.JUNGLE, List.of("stripes", "rosettes", "warning", "eyespots", "spots", "bands"),
            Land.SNOW, List.of("solid", "gradient", "mask", "rosettes", "banded_tail", "belly"),
            Land.SWAMP, List.of("mottled", "warning", "spots", "bands", "scales", "ridge"),
            Land.SHORE, List.of("belly", "mottled", "eyespots", "belt", "bands", "saddle"),
            Land.HILLS, List.of("rosettes", "patches", "saddle", "belt", "gradient", "belly"));

    /** How much likelier a marking is in a land it suits. */
    private static final int AT_HOME = 5;

    /** The markings a kind of animal may have in a land, each with how likely it is. */
    public static Map<String, Integer> likely(String kind, Land land) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String p : KINDS.getOrDefault(kind, KINDS.get("reptile"))) out.put(p, land != null && LANDS.get(land).contains(p) ? AT_HOME : 1);
        return out;
    }

    /** @param roll the species' own number, 0 to 1 */
    public static String of(String kind, Land land, double roll) {
        Map<String, Integer> all = likely(kind, land);
        double left = Math.max(0, Math.min(0.999999, roll)) * all.values().stream().mapToInt(n -> n).sum();
        for (var e : all.entrySet()) if ((left -= e.getValue()) < 0) return e.getKey();
        return "solid";
    }
}
