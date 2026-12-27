package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.civ.influence.FestivalGuests;
import dev.primordia.neoforge.civ.influence.Visitors;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.Robbery;
import dev.primordia.neoforge.civ.rival.TraderEscort;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.civ.road.Outposts;
import dev.primordia.neoforge.civ.road.RoadCaravans;
import dev.primordia.neoforge.civ.road.RoadLayer;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * A rival city's creatures: its citizens, envoys and keepers, its visitors, its buyers at a Fair and fighters in championships, its raiders
 * and robbers, and whoever walks or drives the roads for a city or a town. They belong to their city, so food or an Impress encounter never befriends one (0.24 playtest: "but
 * i can just befriend them"). A city is won whole, by trade, influence or force.
 */
public final class CityFolk {
    private CityFolk() {}

    public static boolean is(Entity e) {
        var d = e.getPersistentData();
        return d.hasUUID(Visitors.TAG) || d.hasUUID(RivalCityWorld.TAG_CITY) || d.getBoolean(TownRaids.TAG)
                || d.getBoolean(Robbery.TAG) || e.getTags().contains(FestivalGuests.TAG) || dev.primordia.neoforge.contest.Championships.isFighter(e) || onTheRoad(e);
    }

    /** Traders, haulers and their guards, road crews and outpost guards: somebody's people, out on the road (0.39.0 playtest). */
    private static boolean onTheRoad(Entity e) {
        return e.getPersistentData().getBoolean(WellspringWorld.TAG) || TraderEscort.isTrader(e) || RoadCaravans.isCaravan(e)
                || RoadLayer.isCrew(e) || Outposts.isGuard(e);
    }

    /** Tells a player why a city's creature won't be befriended, and how a city is won instead. */
    public static void refuseBefriend(ServerPlayer p, Entity e) {
        p.displayClientMessage(Notify.text("civ.city_folk.belongs_to_its_city"), true);
    }
}
