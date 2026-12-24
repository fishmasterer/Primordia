package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Teammates who each lead a settlement (teams and alliances, option C). A team is the co-op party; where each member
 * settles is their own choice, so one team may hold several tribes and towns. Towns whose leaders share a team are
 * allied from the start, with no meter to raise, and can't name each other rival or go to war; the same goes for their
 * tribes' friendship.
 *
 * <p>Nothing of this is saved. The bond is read off the team each time ({@link #bonded}), and {@link Relations#get}
 * shows it as an alliance over whatever the ledger holds, so it ends the moment the leaders part and the two towns
 * stand again as the ledger has them. A war the ledger already holds is left alone: it ends by its own peace.
 */
public final class TeamTowns {
    private TeamTowns() {}

    /** Whether two different towns are led by teammates. */
    public static boolean bonded(MinecraftServer server, UUID a, UUID b) {
        if (a.equals(b)) return false;
        TownSavedData d = TownSavedData.get(server);
        Optional<Town> x = d.get(a), y = d.get(b);
        return x.isPresent() && y.isPresent() && !x.get().leader().equals(y.get().leader())
                && Teams.allied(server, x.get().leader(), y.get().leader());
    }

    /** Whether two different player tribes are led by teammates. */
    public static boolean tribesBonded(MinecraftServer server, UUID a, UUID b) {
        if (a.equals(b)) return false;
        TribeSavedData d = TribeSavedData.get(server);
        Optional<Tribe> x = d.get(a), y = d.get(b);
        return x.isPresent() && y.isPresent() && !x.get().chief().equals(y.get().chief())
                && Teams.allied(server, x.get().chief(), y.get().chief());
    }

    /** Whether two sides of the ledger are two towns, or two tribes, that teammates lead. */
    public static boolean bonded(MinecraftServer server, Side a, Side b) {
        boolean towns = a.is(Side.TOWN) && b.is(Side.TOWN);
        if (!towns && !(a.is(Side.TRIBE) && b.is(Side.TRIBE))) return false;
        try {
            UUID x = UUID.fromString(a.id()), y = UUID.fromString(b.id());
            return towns ? bonded(server, x, y) : tribesBonded(server, x, y);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** The towns that players of these two groups lead and that are at war with each other, as "A and B". */
    public static Optional<String> warBetween(MinecraftServer server, Collection<UUID> ours, Collection<UUID> theirs) {
        TownSavedData d = TownSavedData.get(server);
        for (UUID a : ours)
            for (UUID b : theirs) {
                Optional<Town> x = d.ledBy(a), y = d.ledBy(b);
                if (x.isEmpty() || y.isEmpty() || x.get().id().equals(y.get().id())) continue;
                if (TownWars.war(server, x.get().id(), y.get().id()).isPresent()
                        || Relations.atWar(server, Side.town(x.get().id()), Side.town(y.get().id())))
                    return Optional.of(x.get().name() + " and " + y.get().name());
            }
        return Optional.empty();
    }

    /**
     * A player joined a team, or founded a tribe or a town while on one: what they lead meets what their teammates
     * lead, old rivalries and alliance offers between them are dropped, and both towns are told they are allied.
     */
    public static void joined(MinecraftServer server, UUID player) {
        TribeSavedData tribes = TribeSavedData.get(server);
        tribes.ledBy(player).ifPresent(mine -> {
            for (Tribe o : tribes.all())
                if (tribesBonded(server, mine.id(), o.id())) Relations.meet(server, Side.tribe(mine.id()), Side.tribe(o.id()));
        });
        TownSavedData.get(server).ledBy(player).ifPresent(mine -> {
            for (Town o : others(server, mine)) {
                Diplomacy.meet(server, mine.id(), o.id());
                Diplomacy.Data.get(server).settle(mine.id(), o.id());
                if (Relations.atWar(server, Side.town(mine.id()), Side.town(o.id()))) continue; // scoreboard teams only: see the class comment
                List<UUID> both = new ArrayList<>(RivalCities.members(server, mine));
                both.addAll(RivalCities.members(server, o));
                Notify.chatAll(server, both, Notify.Tone.NEWS, "civ.team_towns.allied", mine.name(), o.name());
            }
        });
    }

    /**
     * A player has left a team (or was removed): the town they lead and each town those left behind lead stand as the
     * ledger has them again. Call it after the roster changed.
     */
    public static void parted(MinecraftServer server, UUID who, Collection<UUID> rest) {
        TownSavedData d = TownSavedData.get(server);
        Optional<Town> mine = d.ledBy(who);
        if (mine.isEmpty()) return;
        for (UUID m : rest) {
            Optional<Town> o = d.ledBy(m);
            if (o.isEmpty() || o.get().id().equals(mine.get().id())) continue;
            boolean stays = Relations.allied(server, Side.town(mine.get().id()), Side.town(o.get().id()));
            List<UUID> both = new ArrayList<>(RivalCities.members(server, mine.get()));
            both.addAll(RivalCities.members(server, o.get()));
            Notify.chatAll(server, both, Notify.Tone.NOTE, stays ? "civ.team_towns.parted_allies" : "civ.team_towns.parted",
                    mine.get().name(), o.get().name());
        }
    }

    /** The other towns led by this town's leader's teammates. */
    public static List<Town> others(MinecraftServer server, Town t) {
        List<Town> out = new ArrayList<>();
        for (Town o : TownSavedData.get(server).all()) if (bonded(server, t.id(), o.id())) out.add(o);
        return out;
    }
}
