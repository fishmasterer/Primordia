package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.vehicle.PeopleCraft;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.craft.Rider;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.people.People;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.vehicle.Riders;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.server.MinecraftServer;

/** What a city or a planet's people drive: built round their own bodies ({@link PeopleCraft}). Worked out each time and never saved. */
public final class CityCraft {
    private CityCraft() {}

    /** The cart of a party on the road. One of a species that isn't on record drives what any city does. */
    public static VehicleDesign cart(MinecraftServer server, RivalCity c, RoadParties.Kind kind) {
        int colour = Civilizations.colour(server, c);
        return body(server, c).map(b -> PeopleCraft.cart(kind, way(b, c.dwelling()), Riders.of(b), colour)).orElseGet(() -> RoadParties.design(kind, colour));
    }

    /** The boat of a harbour's patrol. */
    public static VehicleDesign boat(MinecraftServer server, RivalCity c) {
        int colour = Civilizations.colour(server, c);
        Rider r = body(server, c).map(Riders::of).orElse(Rider.PERSON);
        return PeopleCraft.boat(body(server, c).map(b -> way(b, c.dwelling())).orElse(WayOfLife.SCAVENGER), r, colour);
    }

    /** The cart of a planet's people. */
    public static VehicleDesign cart(Genome body, RoadParties.Kind kind, int colour) {
        return PeopleCraft.cart(kind, way(body, Dwelling.LAND), Riders.of(body), colour);
    }

    private static java.util.Optional<Genome> body(MinecraftServer server, RivalCity c) {
        return SpeciesRegistry.get(server).find(c.species()).map(s -> s.body());
    }

    private static WayOfLife way(Genome body, Dwelling home) {
        return People.of(body, PartDataLoader.INSTANCE, home).way();
    }
}
