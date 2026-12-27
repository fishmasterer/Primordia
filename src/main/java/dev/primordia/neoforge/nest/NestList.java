package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenNestsPayload;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** The Nests tab on the server: every Nest a player owns, read from the {@link NestLedger}, and choosing the home among them. */
public final class NestList {
    private NestList() {}

    /** Sends the Nests tab, opened at {@code nest}. False if the client can't show it. */
    public static boolean open(ServerPlayer p, NestBlockEntity nest) {
        int evo = Evolution.get(p).level();
        return Net.send(p, new OpenNestsPayload(nest.getBlockPos(), CreatureMoves.shell(p, nest), NestLevels.maxNests(evo), evo, cards(p, nest.getBlockPos())));
    }

    /**
     * {@code p}'s Nests as cards, home first and then nearest first; after them the teammates' Nests they have stood
     * at. {@code pos} is the Nest the tab is open at, where a trip would start.
     */
    public static List<OpenNestsPayload.Card> cards(ServerPlayer p, BlockPos pos) {
        GlobalPos from = GlobalPos.of(p.level().dimension(), pos);
        var who = NestTravels.traveller(p, from);
        boolean team = !Teams.onlineTeammates(p).isEmpty() || Teams.roster(p.server).teamOf(p.getUUID()).isPresent();
        List<GlobalPos> home = p.getData(Primordia.HOME);
        List<OpenNestsPayload.Card> out = new ArrayList<>();
        NestLedger.owned(p).forEach((at, e) -> out.add(card(p, at, e, home, new OpenNestsPayload.Travel("", refusal(p, who, from, at),
                !team ? OpenNestsPayload.Travel.ALONE : NestTravels.isOpen(p, at) ? OpenNestsPayload.Travel.OPEN : OpenNestsPayload.Travel.CLOSED))));
        NestTravels.teamNests(p).forEach((at, e) -> out.add(card(p, at, e, List.of(), new OpenNestsPayload.Travel(ownerName(p, e.owner()), refusal(p, who, from, at), OpenNestsPayload.Travel.ALONE))));
        // The empty nests the player has held: places to arrive, nothing more (docs/home-finds.md).
        for (GlobalPos at : dev.primordia.neoforge.home.HomeNests.travelSpots(p))
            out.add(new OpenNestsPayload.Card(at, false, "", 1, 0, 0, 0, 0, false, List.of(),
                    new OpenNestsPayload.Travel("~", refusal(p, who, from, at), OpenNestsPayload.Travel.FIND)));
        return out;
    }

    private static String refusal(ServerPlayer p, dev.primordia.core.nest.NestTravel.Traveller who, GlobalPos from, GlobalPos to) {
        var no = NestTravels.refusal(p, who, from, to);
        return no == null ? "" : no.key();
    }

    private static String ownerName(ServerPlayer p, java.util.UUID owner) {
        ServerPlayer here = p.server.getPlayerList().getPlayer(owner);
        if (here != null) return here.getGameProfile().getName();
        var cache = p.server.getProfileCache();
        return cache == null ? "?" : cache.get(owner).map(com.mojang.authlib.GameProfile::getName).orElse("?");
    }

    private static OpenNestsPayload.Card card(ServerPlayer p, GlobalPos at, NestLedger.Entry e, List<GlobalPos> home, OpenNestsPayload.Travel travel) {
        return new OpenNestsPayload.Card(at, !home.isEmpty() && home.get(0).equals(at), e.biome(),
                Math.max(1, e.level()), e.residentCapacity(), e.food(), NestCare.days(e.food(), e.living()), NestLedger.yard(p.server, at).store().items(), NestDawnPay.goesHome(p.server, at, e), e.living().stream().map(Resident::body).toList(), travel);
    }

    /** The team mark on the Nests tab open at {@code pos}: whether teammates may travel to the player's Nest at {@code target}. */
    public static boolean setOpen(ServerPlayer p, BlockPos pos, GlobalPos target, boolean open) {
        if (p.distanceToSqr(pos.getCenter()) > CreatureMoves.USE_RANGE * CreatureMoves.USE_RANGE && !dev.primordia.neoforge.civ.HallDoors.covers(p, pos)) return false;
        if (!(p.level().getBlockEntity(pos) instanceof NestBlockEntity nest) || !nest.mayUse(p)) return false;
        boolean ok = NestTravels.setOpen(p, target, open);
        open(p, nest);
        return ok;
    }

    /**
     * "Make Home" on the Nests tab open at the Nest at {@code pos}: the Nest at {@code target}, however far, becomes
     * {@code p}'s home. The ledger knows it stands and whose it is, so its chunk isn't loaded.
     */
    public static boolean chooseHome(ServerPlayer p, BlockPos pos, GlobalPos target) {
        if (p.distanceToSqr(pos.getCenter()) > CreatureMoves.USE_RANGE * CreatureMoves.USE_RANGE && !dev.primordia.neoforge.civ.HallDoors.covers(p, pos)) return false;
        if (!(p.level().getBlockEntity(pos) instanceof NestBlockEntity nest) || !nest.mayUse(p)) return false;
        List<GlobalPos> home = p.getData(Primordia.HOME);
        boolean ok = NestLedger.owned(p).containsKey(target) && (home.isEmpty() || !home.get(0).equals(target));
        if (ok) {
            p.setData(Primordia.HOME, List.of(target));
            Notify.event(p, "creature", "nest.upgrades.new_home");
        }
        open(p, nest);
        return ok;
    }
}
