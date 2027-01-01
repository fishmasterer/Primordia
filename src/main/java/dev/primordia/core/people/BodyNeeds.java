package dev.primordia.core.people;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.Diet;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What a city's people use and make of the goods markets deal in, by their species' body (docs/city-prices.md, "Whose body"). Meat is for who eats
 * meat and plants for who eats plants; wool and leather are for the bare-skinned, most of all in the cold, and for nobody in the sea. What they
 * make beside what their land gives follows how they live. Worked out from the body, never saved.
 *
 * @param covered whether they have fur or plates of their own
 * @param cold    whether their city stands on cold land
 * @param way     how they live, or null where nothing is known of them
 */
public record BodyNeeds(Diet diet, boolean covered, boolean cold, Dwelling home, WayOfLife way) {
    /** Nobody in particular: uses the usual share of everything and makes only what its land gives. */
    public static final BodyNeeds ANYBODY = new BodyNeeds(Diet.OMNIVORE, false, false, Dwelling.LAND, null);

    /** What they use of a good that their body asks for, and of one it has no use for, as a share of the usual. */
    public static final double MUCH = 1.6, LITTLE = 0.4;

    public static final List<String> MEAT = List.of("minecraft:cod", "minecraft:beef", "minecraft:porkchop"),
            PLANTS = List.of("minecraft:wheat", "minecraft:sugar_cane", "minecraft:pumpkin", "minecraft:honeycomb"),
            CLOTHES = List.of("minecraft:white_wool", "minecraft:leather");

    /** The parts that cover a body, besides any that keep the cold out. */
    public static final Set<String> COVERS = Set.of("primordia:body_fur", "primordia:woolly_fleece", "primordia:mammoth_pelt", "primordia:kit_home_woolly", "primordia:body_plates",
            "primordia:body_shell", "primordia:torso_shell", "primordia:lithic_shell", "primordia:slag_plates", "primordia:cinder_hide", "primordia:scoria_crust", "primordia:abyssal_hide");

    public static BodyNeeds of(Genome g, PartLookup parts, Dwelling home, boolean cold) {
        People.Body b = People.Body.of(g, parts);
        return new BodyNeeds(b.diet(), covered(g) || b.has(Abilities.INSULATED), cold, home, People.way(b, home));
    }

    public static boolean covered(Genome g) {
        return g.parts().stream().anyMatch(p -> COVERS.contains(PartTiers.baseOf(p.partId())));
    }

    /** What they use of a good, as a share of what a city of their size usually does. */
    public double uses(String good) {
        if (way == null) return 1;
        if (MEAT.contains(good)) return eats(true);
        if (PLANTS.contains(good)) return eats(false);
        if (CLOTHES.contains(good)) return covered || home == Dwelling.WATER ? LITTLE : cold ? MUCH : 1;
        return 1;
    }

    /** Who eats both eats the usual share of each, and who eats one kind eats more of it and leaves the other. */
    private double eats(boolean meat) {
        return diet == Diet.OMNIVORE || diet == Diet.NONE ? 1 : diet.accepts(meat) ? MUCH : LITTLE;
    }

    /** Whether they have any use for a good. */
    public boolean wants(String good) { return uses(good) >= 1; }

    /** What their way of life makes, on dry land: below it, what a city makes goes by its home alone. */
    public List<String> craft() {
        if (way == null || !home.buildable()) return List.of();
        return switch (way) {
            case PACK, STALKER -> List.of("minecraft:beef", "minecraft:porkchop", "minecraft:leather");
            case HERD -> List.of("minecraft:wheat", "minecraft:pumpkin");
            case TANK -> List.of("minecraft:cobblestone", "minecraft:clay_ball");
            case WING -> List.of("minecraft:honeycomb", "minecraft:string");
            case BURROWER -> List.of("minecraft:clay_ball", "minecraft:coal");
            case SCAVENGER -> List.of("minecraft:leather", "minecraft:string");
            case SCHOOL -> List.of();
        };
    }

    /** All a city of theirs makes, of what its land gives and what they do: grazers keep no beasts for meat or hides. */
    public List<String> makes(List<String> land) {
        List<String> out = new ArrayList<>(land);
        for (String g : craft()) if (!out.contains(g)) out.add(g);
        if (way == WayOfLife.HERD) out.removeIf(g -> g.equals("minecraft:leather") || MEAT.contains(g));
        return List.copyOf(out);
    }

    /** Why a good is dear or cheap with them, for the words {@code market.why.*}; empty if their body has nothing to do with it. */
    public Optional<String> why(String good) {
        if (way == null) return Optional.empty();
        double uses = uses(good);
        boolean made = craft().contains(good);
        if (MEAT.contains(good) && uses != 1) return Optional.of(uses < 1 ? "no_meat" : made ? "hunters" : "meat");
        if (PLANTS.contains(good) && uses != 1) return Optional.of(uses < 1 ? "no_plants" : made ? "grazers" : "plants");
        if (CLOTHES.contains(good) && uses != 1) return Optional.of(uses > 1 ? "bare" : home == Dwelling.WATER ? "sea" : "covered");
        return made ? Optional.of("made." + way.id()) : Optional.empty();
    }
}
