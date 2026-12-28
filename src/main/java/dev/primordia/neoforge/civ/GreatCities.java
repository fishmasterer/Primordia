package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownFounding;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * A town growing into a Great City, and that into a Capital (docs/great-city.md): once, when it has everything the size asks for, its leader is
 * online and the land round it is loaded. It takes the land its outer wards and wall need first, then is one for good.
 * The streets, fields, lamps and wall follow by themselves, because they all go by {@link Towns#size}.
 */
public final class GreatCities {
    private GreatCities() {}

    static void register() {
        WorldClock.every(100, server -> {
            for (Town t : List.copyOf(TownSavedData.get(server).all())) grow(server, t);
        });
    }

    /** Grows a town that is ready for it. Returns whether it grew. Public for tests. */
    public static boolean grow(MinecraftServer server, Town town) {
        if (town.capital()) return false;
        CitySize to = town.great() ? CitySize.CAPITAL : CitySize.GREAT_CITY;
        if (!to.blockers(Towns.sizeState(server, town)).isEmpty()) return false;
        ServerPlayer leader = server.getPlayerList().getPlayer(town.leader());
        ServerLevel level = Towns.levelOf(server, town);
        BlockPos hall = Towns.hallOf(town);
        if (leader == null || level == null || !TownWallLayer.loaded(level, hall, TownWall.farthest(to))) return false;
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        int chunks = 0;
        for (ChunkRef c : TownFounding.greatGrowth(Towns.site(leader, level), town.hall().dim(), hall.getX(), hall.getZ(), to))
            if (Claims.claim(server, c, land, 0, leader.getUUID()) == ClaimMap.Result.CLAIMED) chunks++;
        TownSavedData.get(server).put(town.grown(to));
        Notify.newsAll(server, RivalCities.members(server, town), Notify.Tone.NEWS, to == CitySize.CAPITAL ? "civ.capital.grown" : "civ.great_city.grown", town.name(), chunks);
        return true;
    }
}
