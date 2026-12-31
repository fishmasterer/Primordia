package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.Relation;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Whose a vehicle is (docs/vehicles.md, "Vehicles of your own"): a town's, a player's own, or nobody's. A keeper is the id of either of the
 * first two, which is what {@link VehicleSavedData} keeps everything under; {@link VehicleSavedData#own} tells them apart.
 */
public final class Owners {
    private Owners() {}

    @Nullable
    private static UUID townOf(MinecraftServer server, UUID player) {
        return RivalCities.townOf(server, player).map(dev.primordia.core.civ.Town::id).orElse(null);
    }

    /** The town a keeper fights for: itself, or the one the player lives in, if they do. */
    @Nullable
    static UUID side(MinecraftServer server, UUID keeper) {
        return VehicleSavedData.get(server).own(keeper) ? townOf(server, keeper) : keeper;
    }

    /** Whether a keeper's things are this player's to take: any member's of the town, or only the player's own. */
    static boolean owns(MinecraftServer server, UUID player, UUID keeper) {
        return VehicleSavedData.get(server).own(keeper) ? keeper.equals(player) : keeper.equals(townOf(server, player));
    }

    /** Whether a player may board a keeper's vehicle and open its hold: a player's own is open to their town and their team too. */
    static boolean uses(MinecraftServer server, UUID player, UUID keeper) {
        if (owns(server, player, keeper)) return true;
        if (!VehicleSavedData.get(server).own(keeper)) return false;
        UUID town = townOf(server, player);
        return town != null && town.equals(townOf(server, keeper)) || Teams.allied(server, keeper, player);
    }

    /** Whether land is a keeper's: the town's, or for a player's own vehicle whatever they hold and their town's. */
    public static boolean land(MinecraftServer server, UUID keeper, Claimant land) {
        if (Claimant.SETTLEMENT.equals(land.kind()) && land.id().equals(side(server, keeper))) return true;
        return VehicleSavedData.get(server).own(keeper) && Claims.relation(server, keeper, land) == Relation.MEMBER;
    }

    /** Whether a place is nobody's land or the keeper's own: it may be used as a home for their vehicles. */
    static boolean free(MinecraftServer server, UUID keeper, @Nullable GlobalPos at) {
        return at != null && Claims.ownerAt(server, at.dimension(), at.pos()).map(land -> land(server, keeper, land)).orElse(true);
    }

    /** Whether there is still such a keeper: a town may be no more. */
    static boolean stands(MinecraftServer server, UUID keeper) {
        return VehicleSavedData.get(server).own(keeper) || TownSavedData.get(server).get(keeper).isPresent();
    }

    /** Who hears about a keeper's vehicles. */
    static Collection<UUID> people(MinecraftServer server, UUID keeper) {
        if (VehicleSavedData.get(server).own(keeper)) return List.of(keeper);
        return TownSavedData.get(server).get(keeper).<Collection<UUID>>map(t -> RivalCities.members(server, t)).orElse(List.of());
    }

    static void tell(MinecraftServer server, UUID keeper, String key, Object... args) {
        Notify.newsAll(server, people(server, keeper), Notify.Tone.NEWS, key, args);
    }

    /** The keepers whose things a player may take: their town, if they have one, and themselves. */
    static List<UUID> of(ServerPlayer p) {
        UUID town = townOf(p.server, p.getUUID());
        return town == null ? List.of(p.getUUID()) : List.of(town, p.getUUID());
    }
}
