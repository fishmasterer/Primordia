package dev.primordia.neoforge.contest;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.contest.TrialTuning;
import dev.primordia.core.contest.TrialTuning.Key;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Adventures;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;

/**
 * What a champion has of the people whose contest they won (docs/championships.md), and who has beaten which lord at theirs. Kept among the
 * progress of the champion's town with the city, as the days of its greetings are.
 */
public final class Champions {
    private Champions() {}

    private static final String ROUTE = "champion";

    /** A player has won a city's championship: a step to a part its people wear, now and then, and the other cities of its side think better of their town. */
    static void won(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        CityPeople.of(server, c).ifPresent(x -> RivalCities.putProgress(server, c.id(), t.id(), ROUTE, x.way().id() + ":" + p.getUUID(), 1));
        int online = (int) TownSavedData.get(server).onlineDays(t.id()), last = RivalCities.progress(server, c.id(), t.id(), ROUTE, "step:" + p.getUUID());
        if (last <= 0 || online >= last - 1 + TrialTuning.now().of(Key.PART_DAYS)) SpeciesRegistry.get(server).find(c.species()).ifPresent(s -> {
            RivalCities.putProgress(server, c.id(), t.id(), ROUTE, "step:" + p.getUUID(), online + 1);
            Adventures.step(p, s.body(), "contest.city.part");
        });
        // The cities of one side think as one, so that it counts once with all of them.
        int by = (int) TrialTuning.now().of(Key.KIN_STANDING);
        Optional<Civilization> side = Civilizations.of(server, c.id());
        side.flatMap(s -> s.cities().stream().filter(o -> !o.equals(c.id())).findFirst()).ifPresent(o -> {
            RivalCities.addRelation(server, o, t.id(), by, "you won the championship of " + c.name());
            Notify.news(p, Notify.Tone.NEWS, "contest.city.kin", side.get().name(), by);
        });
    }

    /** Whether a player has won a championship of a people that lives like this. */
    public static boolean is(MinecraftServer server, UUID player, WayOfLife way) { return RivalCityData.get(server).progressed(ROUTE, way.id() + ":" + player); }

    /** A player has beaten a lord at their own contest. True if nobody of the town had before. */
    public static boolean beat(ServerPlayer p, RivalCity c, Town t, UUID lord) {
        boolean first = RivalCities.progress(p.server, c.id(), t.id(), ROUTE, "lord:" + lord) == 0;
        RivalCities.putProgress(p.server, c.id(), t.id(), ROUTE, "lord:" + lord, 1);
        RivalCities.putProgress(p.server, c.id(), t.id(), ROUTE, "lord:" + lord + ":" + p.getUUID(), 1);
        return first;
    }

    public static boolean hasBeaten(MinecraftServer server, UUID player, UUID lord) { return RivalCityData.get(server).progressed(ROUTE, "lord:" + lord + ":" + player); }

    public static void forTestsWon(ServerPlayer p, RivalCity c, Town t) { won(p, c, t); }
}
