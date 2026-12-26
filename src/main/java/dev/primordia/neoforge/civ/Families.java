package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.FamilyRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Families moving into a town's finished Houses ({@link FamilyRules}, docs/town-families.md). */
public final class Families {
    private Families() {}

    static final int TICK = 100;
    private static final ServerScoped<Map<UUID, FamilyRules.Places>> PLACES = ServerScoped.of(HashMap::new); // memory-only: a restart starts the wait again

    static void register() {
        WorldClock.every(TICK, server -> {
            for (Town t : TownSavedData.get(server).all()) tick(server, t, server.overworld().getGameTime());
        });
    }

    /** Looks at a town's free places, and lets a family in when one has waited long enough. Returns how many came. Public for tests. */
    public static int tick(MinecraftServer server, Town t, long now) {
        Optional<Tribe> tribe = TribeSavedData.get(server).get(t.id());
        if (tribe.isEmpty() || !PrimordiaConfig.get(PrimordiaConfig.TOWN_FAMILIES)) return 0;
        List<TownBuilding.Placed> placed = TownSavedData.get(server).buildings(t.id());
        int room = FamilyRules.room(tribe.get().population(), tribe.get().cap(Tribes.maxMembers(server, t.id())),
                RivalRules.ROOM_PER_WIN * Rivals.wonCount(server, t.id()), TownEffects.extraCitizens(placed), PrimordiaConfig.get(PrimordiaConfig.TOWN_FAMILIES_MOST));
        FamilyRules.Places was = PLACES.get().get(t.id());
        FamilyRules.Places is = (was == null ? FamilyRules.Places.NONE : was).seen(room, now);
        PLACES.get().put(t.id(), is);
        if (was != null && room - was.ready().size() >= TownEffects.CITIZENS_PER_HOUSE)
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NOTE, "civ.families.room", t.name(), room, FamilyRules.WAIT / 1200);
        int due = is.due(now);
        TownMood.Band mood = Moods.of(server, t.id()).band();
        if (due == 0 || FamilyRules.held(tribe.get().food(), Moods.enabled() && !mood.atLeast(TownMood.Band.RESTLESS))) return 0;
        int came = moveIn(server, t, due);
        if (came == 0) return 0;
        PLACES.get().put(t.id(), is.arrived(came, now));
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, came == 1 ? "civ.families.one" : "civ.families.moved_in", t.name(), came);
        return came;
    }

    /** Up to {@code n} citizens at the door of one House: the one with the most free places. None while no House is loaded. */
    private static int moveIn(MinecraftServer server, Town t, int n) {
        ServerLevel level = Towns.levelOf(server, t);
        if (level == null) return 0;
        List<Homes.House> houses = new ArrayList<>(Homes.of(server, t.id()));
        houses.sort(Comparator.comparingInt(h -> -h.free())); // new Houses fill first
        for (Homes.House h : houses) {
            BlockPos door = door(server, t, h.building());
            if (h.free() <= 0 || !level.isLoaded(door)) continue;
            int came = 0;
            while (came < Math.min(n, h.free()) && Tribes.moveIn(server, t.id(), h.plot(), door)) came++;
            if (came > 0) return came;
        }
        return 0;
    }

    /** The ground before a House's front. */
    private static BlockPos door(MinecraftServer server, Town t, TownBuilding.Placed b) {
        int half = dev.primordia.core.civ.CityPlan.PLOT / 2, out = half + 2;
        int[] front = b.plot().front();
        int y = WorkData.get(server).board().get(b.order()).map(o -> o.y()).orElse(t.hall().y());
        return new BlockPos(t.hall().x() + b.plot().minX() + half + front[0] * out, y, t.hall().z() + b.plot().minZ() + half + front[1] * out);
    }
}
