package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.neoforge.civ.hero.Heroes;
import net.minecraft.server.MinecraftServer;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/** Colonies as places a hero can govern (docs/heroes.md, "Governors"), and what one gains by its governor. */
public final class ColonyGovernors {
    private ColonyGovernors() {}

    /** What a colony is called as a place: by where it stands, since a new one may take the number of one that is gone. */
    public static UUID place(Outpost o) {
        return UUID.nameUUIDFromBytes((o.town() + "|" + o.dim() + "|" + o.x() + "|" + o.y() + "|" + o.z()).getBytes(StandardCharsets.UTF_8));
    }

    /** The colony of a town's that a place is. */
    public static Optional<Outpost> of(MinecraftServer server, UUID town, UUID place) {
        return Voyage.Data.get(server).outposts(town).values().stream().filter(o -> place(o).equals(place)).findFirst();
    }

    public static String name(Outpost o) {
        return Climates.name(o.planet()) + (o.number() > 1 ? " " + o.number() : "");
    }

    /** Whether a place is a colony that sleeps, where there is nothing to govern. */
    public static boolean asleep(MinecraftServer server, UUID town, UUID place) {
        return of(server, town, place).filter(o -> !Climates.awake(server, o)).isPresent();
    }

    /** Before who governs it changes, the spice of the days gone by is written down at the rate they had. */
    public static void settle(MinecraftServer server, UUID town, UUID place) {
        of(server, town, place).ifPresent(o -> Empires.setStored(server, o, Empires.stored(server, town, o.key())));
    }

    /** What its governor adds to its mood. */
    static int mood(MinecraftServer server, Outpost o) {
        return town(server, o).map(t -> Heroes.loyalty(server, t, place(o))).orElse(0);
    }

    /** The spice of a dawn, with what its governor adds. */
    static int spice(MinecraftServer server, Outpost o, int made) {
        return made <= 0 ? made : ColonyRules.governed(made, town(server, o).map(t -> Heroes.income(server, t, place(o))).orElse(0.0));
    }

    private static Optional<Town> town(MinecraftServer server, Outpost o) { return Outposts.town(server, o); }
}
