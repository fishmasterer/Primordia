package dev.primordia.core.progress;

import java.util.List;

/**
 * Vanilla advancements that pay a small one-time DNA first in the Creature stage (second vanilla audit, finding 3).
 * Balance guard: 15 DNA each, twelve at most, so 180 DNA in all, under 4% of the 4,950 lifetime DNA to level 5.
 */
public final class VanillaMilestones {
    private VanillaMilestones() {}

    /** DNA each milestone pays, once. */
    public static final int DNA = 15;

    /** The advancements that count. */
    public static final List<String> ADVANCEMENTS = List.of(
            "minecraft:story/smelt_iron", "minecraft:story/mine_diamond", "minecraft:story/enter_the_nether",
            "minecraft:story/enter_the_end", "minecraft:nether/find_fortress", "minecraft:adventure/kill_a_mob",
            "minecraft:adventure/sleep_in_bed", "minecraft:adventure/trade", "minecraft:adventure/hero_of_the_village",
            "minecraft:husbandry/breed_an_animal", "minecraft:husbandry/tame_an_animal", "minecraft:husbandry/obtain_sniffer_egg");

    /** What a milestone pays: {@link #DNA} if it counts, is new to the player and they are a creature; else 0. */
    public static int pay(String advancement, boolean creatureStage, boolean alreadyPaid) {
        return creatureStage && !alreadyPaid && ADVANCEMENTS.contains(advancement) ? DNA : 0;
    }

    /** The journal tally that remembers a milestone was paid. */
    public static String tally(String advancement) {
        return "vanilla_milestone:" + advancement.substring(advancement.indexOf(':') + 1);
    }
}
