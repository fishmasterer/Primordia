package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.UUID;

/**
 * Whose people wait to be hired in a city, and what lets them live wherever their player goes (docs/heroes.md, "For hire"): on land
 * they walk on legs, and whoever comes from the sea has lungs as well.
 */
public final class ForHire {
    private ForHire() {}

    private static final String LUNGS = "primordia:lung_sac";

    /** The peoples somebody in this city's Playhouse can be of: those of all cities where its own people could live. */
    public static List<Genome> peoples(MinecraftServer server, RivalCity city) {
        List<Genome> all = RivalCityData.get(server).all().stream().filter(o -> o.dwelling() == city.dwelling()).map(RivalCity::species).distinct().sorted()
                .flatMap(s -> SpeciesRegistry.get(server).find(s).stream()).map(s -> s.body()).toList();
        if (city.dwelling() == Dwelling.WATER) return all.stream().map(ForHire::ashore).toList();
        List<Genome> walk = all.stream().filter(ForHire::walks).toList();
        return walk.isEmpty() ? all : walk;
    }

    static boolean walks(Genome g) {
        return g.parts().stream().anyMatch(p -> PartDataLoader.INSTANCE.get(p.partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent());
    }

    /** The same body with lungs, if it has none. */
    static Genome ashore(Genome g) {
        if (StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities().contains(Abilities.LUNGS)) return g;
        return PartDataLoader.INSTANCE.get(LUNGS).map(d -> GenomeEdits.addPart(g, d)).orElse(g);
    }

    /** Where a species has its cities: on land if it has any there. */
    private static Dwelling home(MinecraftServer server, UUID species) {
        List<Dwelling> all = RivalCityData.get(server).all().stream().filter(c -> c.species().equals(species)).map(RivalCity::dwelling).toList();
        return all.isEmpty() || all.contains(Dwelling.LAND) ? Dwelling.LAND : all.getFirst();
    }

    /** Those of the sea or the caves who were hired before 0.45.0 were taken for land folk, and drowned at home. */
    public static void settle(MinecraftServer server, CreatureEntity c) {
        if (c.dwelling() != Dwelling.LAND || c.genome().isEmpty()) return;
        Genome g = c.genome().get();
        Dwelling home = home(server, g.id());
        if (home == Dwelling.LAND) return;
        c.setDwelling(home);
        if (home == Dwelling.WATER && ashore(g) != g) c.setGenome(ashore(g));
    }
}
