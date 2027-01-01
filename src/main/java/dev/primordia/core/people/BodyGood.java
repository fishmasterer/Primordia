package dev.primordia.core.people;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartTiers;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The one good a town's workers grow on their own bodies (docs/city-prices.md, "What your workers grow"): a coat gives wool, shed plates give
 * leather. A town has one: that of its best part, so its species has a signature.
 *
 * @param each items a worker with this body gives a day
 */
public record BodyGood(String item, int each) {
    public static final String WOOL = "minecraft:white_wool", LEATHER = "minecraft:leather", STRING = "minecraft:string", INK = "minecraft:ink_sac", HONEY = "minecraft:honeycomb";

    /** What each part grows. The first of two alike wins, in the order of {@link #GOODS}. */
    public static final Map<String, String> PARTS = Map.ofEntries(Map.entry("primordia:body_fur", WOOL), Map.entry("primordia:woolly_fleece", WOOL), Map.entry("primordia:mammoth_pelt", WOOL),
            Map.entry("primordia:kit_home_woolly", WOOL), Map.entry("primordia:body_plates", LEATHER), Map.entry("primordia:body_shell", LEATHER), Map.entry("primordia:torso_shell", LEATHER),
            Map.entry("primordia:cinder_hide", LEATHER), Map.entry("primordia:hoglin_mane", STRING), Map.entry("primordia:strider_bristles", STRING), Map.entry("primordia:fox_brush", STRING),
            Map.entry("primordia:ink_sac", INK), Map.entry("primordia:bee_stinger", HONEY));
    public static final List<String> GOODS = List.of(WOOL, LEATHER, STRING, INK, HONEY);

    /** The most a town's workers bring in a day, and the most that waits for room in its chests. */
    public static final int MOST = 64, WAITS = 128;

    /** What a body grows; empty if no part of it gives anything. Two of a part give no more than one. */
    public static Optional<BodyGood> of(Genome g) {
        return g.parts().stream().filter(p -> PARTS.containsKey(PartTiers.baseOf(p.partId())))
                .map(p -> new BodyGood(PARTS.get(PartTiers.baseOf(p.partId())), PartTiers.tierOf(p.partId())))
                .max(Comparator.comparingInt(BodyGood::each).thenComparing(b -> -GOODS.indexOf(b.item())));
    }

    /** What so many workers bring in a day. */
    public int day(int workers) {
        return Math.max(0, Math.min(MOST, each * workers));
    }
}
