package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Each town's saved member list (teams and alliances, option C, the later step). A player who leads no town may have a
 * home saved in one, kept in {@code primordia_town_roles} beside the stewards. A saved home comes before the old
 * rule, which stays as the fallback for everyone who never chose: a teammate with no saved home lives in the oldest
 * town a teammate leads ({@link RivalCities#townOf}).
 *
 * <p>A home is saved when a player picks a teammate's town to live in ({@link #moveTo}), and when a team changes
 * around them: leaving a team is not leaving a town, so whoever would lose their home because they or their town's
 * leader left keeps it ({@link #keep}). Only a player the team's leader removes loses a home on that team's land,
 * and a town's leader may turn out a resident who is no teammate ({@link #remove}). A resident who is no teammate of
 * the leader has a member's rights on the town's land and none of the team's (revive, Nests, pack defence).
 */
public final class Residents {
    private Residents() {}

    /** The town a player has a saved home in, while it stands and they lead none themselves. */
    public static Optional<Town> saved(MinecraftServer server, UUID player) {
        Optional<UUID> home = Roles.Data.get(server).home(player);
        if (home.isEmpty()) return Optional.empty();
        TownSavedData towns = TownSavedData.get(server);
        return towns.ledBy(player).isPresent() ? Optional.empty() : towns.get(home.get());
    }

    /** Whether the player's saved home is this town. */
    public static boolean livesIn(MinecraftServer server, UUID player, UUID town) {
        return Roles.Data.get(server).home(player).filter(town::equals).isPresent() && saved(server, player).isPresent();
    }

    /** The players with a saved home in the town, in the order they came. */
    public static List<UUID> of(MinecraftServer server, Town t) {
        TownSavedData towns = TownSavedData.get(server);
        return Roles.Data.get(server).residents(t.id()).stream().filter(r -> towns.ledBy(r).isEmpty()).toList();
    }

    /** Why the player can't make the town led by {@code leader} their home, as a message key, or empty. */
    public static Optional<String> moveRefusal(MinecraftServer server, UUID player, UUID leader) {
        TownSavedData towns = TownSavedData.get(server);
        Optional<Town> to = towns.ledBy(leader);
        if (to.isEmpty()) return Optional.of("civ.residents.no_town");
        if (towns.ledBy(player).isPresent()) return Optional.of("civ.residents.lead_own");
        if (player.equals(leader) || !Teams.allied(server, leader, player)) return Optional.of("civ.residents.teammates_only");
        // A newcomer saves no home in their guest time: a saved home outlives the team, and with it the guest's limits.
        if (Teams.isGuest(server, player)) return Optional.of("civ.residents.guest");
        if (RivalCities.townOf(server, player).filter(t -> t.id().equals(to.get().id())).isPresent()) return Optional.of("civ.residents.already");
        return Optional.empty();
    }

    /** A player who leads no town makes a teammate's town their home. They follow that town's stages from now on. */
    public static boolean moveTo(ServerPlayer p, UUID leader) {
        MinecraftServer server = p.server;
        Optional<String> no = moveRefusal(server, p.getUUID(), leader);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, no.get());
            return false;
        }
        Town to = TownSavedData.get(server).ledBy(leader).orElseThrow();
        Roles.Data data = Roles.Data.get(server);
        RivalCities.townOf(server, p.getUUID()).ifPresent(old -> data.dismiss(old.id(), p.getUUID())); // a steward's seat stays behind
        data.settle(p.getUUID(), to.id());
        Notify.newsAll(server, RivalCities.members(server, to).stream().filter(m -> !m.equals(p.getUUID())).toList(), Notify.Tone.NEWS,
                "civ.residents.moved_in", p.getGameProfile().getName(), to.name());
        Notify.news(p, Notify.Tone.NEWS, "civ.residents.moved", to.name());
        Teams.broadcast(server, p.getUUID());
        return true;
    }

    /** Where each of these players lives in a town they don't lead, before a team changes. Guests have no home to keep yet. */
    public static Map<UUID, UUID> homes(MinecraftServer server, Collection<UUID> players) {
        Map<UUID, UUID> out = new LinkedHashMap<>();
        for (UUID id : players) {
            if (Teams.isGuest(server, id)) continue;
            RivalCities.townOf(server, id).filter(t -> !t.leader().equals(id)).ifPresent(t -> out.put(id, t.id()));
        }
        return out;
    }

    /**
     * After a team changed: everyone in {@code before} ({@link #homes}) whose home would now be another town, or none,
     * has it saved, so nobody loses a home because they or its leader left a team. The exception is {@code removed},
     * the player a team's leader put out: they lose a home led by anyone still on that team ({@code rest}).
     */
    public static void keep(MinecraftServer server, Map<UUID, UUID> before, UUID removed, Set<UUID> rest) {
        Roles.Data data = Roles.Data.get(server);
        TownSavedData towns = TownSavedData.get(server);
        if (removed != null) {
            saved(server, removed).filter(t -> rest.contains(t.leader())).ifPresent(t -> {
                data.unsettle(removed);
                data.dismiss(t.id(), removed);
            });
        }
        before.forEach((id, town) -> {
            Optional<Town> home = towns.get(town);
            if (home.isEmpty() || towns.ledBy(id).isPresent()) return;
            if (id.equals(removed) && rest.contains(home.get().leader())) return;
            if (RivalCities.townOf(server, id).filter(t -> t.id().equals(town)).isPresent()) return;
            data.settle(id, town);
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) Notify.chat(p, Notify.Tone.NOTE, "civ.residents.kept_home", home.get().name());
        });
    }

    /** A resident gives up their saved home. A teammate of some town's leader then lives in the team's oldest town again. */
    public static boolean leave(ServerPlayer p) {
        Optional<Town> home = saved(p.server, p.getUUID());
        if (home.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.residents.no_home");
            return false;
        }
        Roles.Data data = Roles.Data.get(p.server);
        data.unsettle(p.getUUID());
        data.dismiss(home.get().id(), p.getUUID());
        Notify.news(p, Notify.Tone.NOTE, "civ.residents.left", home.get().name());
        Notify.newsAll(p.server, RivalCities.members(p.server, home.get()), Notify.Tone.NOTE, "civ.residents.left_them", p.getGameProfile().getName(), home.get().name());
        Teams.broadcast(p.server, p.getUUID());
        return true;
    }

    /** A town's leader turns out a resident who is no teammate of theirs (a teammate is removed through the team). */
    public static boolean remove(ServerPlayer leader, UUID who) {
        MinecraftServer server = leader.server;
        Optional<Town> t = TownSavedData.get(server).ledBy(leader.getUUID());
        if (t.isEmpty() || !livesIn(server, who, t.get().id())) {
            Notify.bar(leader, Notify.Tone.NOTE, "civ.residents.not_resident");
            return false;
        }
        if (Teams.allied(server, leader.getUUID(), who)) {
            Notify.bar(leader, Notify.Tone.NOTE, "civ.residents.via_team");
            return false;
        }
        Roles.Data data = Roles.Data.get(server);
        data.unsettle(who);
        data.dismiss(t.get().id(), who);
        ServerPlayer gone = server.getPlayerList().getPlayer(who);
        if (gone != null) Notify.chat(gone, Notify.Tone.DANGER, "civ.residents.removed_you", t.get().name());
        Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NOTE, "civ.residents.removed", Roles.name(server, who), t.get().name());
        return true;
    }

    /** A player who founds a town of their own has no other home. */
    static void founded(MinecraftServer server, UUID player) {
        Roles.Data.get(server).unsettle(player);
    }
}
