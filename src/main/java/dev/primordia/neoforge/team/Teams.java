package dev.primordia.neoforge.team;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.team.TeamRoster;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.TeamInfoPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The one place that decides who is on whose side: co-op revive, shared DNA, Nest access, pack defence and
 * group Impress all ask here. By default it reads Primordia's own teams (formed with a Kinship Charm); a server
 * config can switch it to mirror vanilla scoreboard teams instead.
 */
public final class Teams {
    private Teams() {}

    /** Test hook: forces scoreboard mode on or off (null = follow the config). */
    @Nullable private static Boolean scoreboardOverride;

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) { remember(p); broadcast(p.server, p.getUUID()); }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                remember(p);
                // Tell the others after this player has gone from the list.
                p.server.execute(() -> broadcast(p.server, p.getUUID()));
            }
        });
    }

    public static void setScoreboardModeForTest(@Nullable Boolean on) { scoreboardOverride = on; }

    public static boolean scoreboardMode() {
        return scoreboardOverride != null ? scoreboardOverride : PrimordiaConfig.get(PrimordiaConfig.SCOREBOARD_TEAMS);
    }

    public static int maxSize() {
        return PrimordiaConfig.get(PrimordiaConfig.MAX_TEAM_SIZE);
    }

    public static TeamSavedData data(MinecraftServer server) {
        return TeamSavedData.KIND.get(server);
    }

    public static TeamRoster roster(MinecraftServer server) {
        return data(server).get().roster();
    }

    // ---- who is allied ----------------------------------------------------------------------------------

    /** The player an entity answers to: itself for a player, its owner for a befriended creature. */
    @Nullable
    public static UUID side(Entity e) {
        if (e instanceof Player p) return p.getUUID();
        if (e instanceof CreatureEntity c && c.isTame()) return c.getOwnerUUID();
        return null;
    }

    /** True if both entities are on the same side: the same player, teammates, or their befriended creatures. */
    public static boolean allied(Entity a, Entity b) {
        if (a == null || b == null) return false;
        UUID x = side(a), y = side(b);
        if (x == null || y == null) return false;
        if (x.equals(y)) return true;
        MinecraftServer server = a.level().getServer();
        if (server == null) return false;
        return allied(server, x, y);
    }

    /** Players by id, so offline owners still count (a Nest whose owner is away still opens for the team). */
    public static boolean allied(MinecraftServer server, UUID a, UUID b) {
        if (a == null || b == null) return false;
        if (a.equals(b)) return true;
        if (scoreboardMode()) {
            var sa = server.getPlayerList().getPlayer(a);
            var sb = server.getPlayerList().getPlayer(b);
            if (sa != null && sb != null) return sa.isAlliedTo(sb);
            // Offline: compare their scoreboard teams by the names we last saw.
            var d = data(server);
            String na = sa != null ? sa.getScoreboardName() : d.get().names.get(a);
            String nb = sb != null ? sb.getScoreboardName() : d.get().names.get(b);
            if (na == null || nb == null) return false;
            var ta = server.getScoreboard().getPlayersTeam(na);
            return ta != null && ta == server.getScoreboard().getPlayersTeam(nb);
        }
        return roster(server).allied(a, b);
    }

    /** Online teammates of this player, not counting them. */
    public static List<ServerPlayer> onlineTeammates(ServerPlayer p) {
        return p.server.getPlayerList().getPlayers().stream().filter(o -> o != p && allied(p.server, p.getUUID(), o.getUUID())).toList();
    }

    // ---- forming and leaving -----------------------------------------------------------------------------

    /** A Kinship Charm used by {@code from} on {@code to}. Returns the outcome after telling both players. */
    public static TeamRoster.Result useCharm(ServerPlayer from, ServerPlayer to) {
        if (scoreboardMode()) {
            Notify.bar(from, Notify.Tone.NOTE, "team.teams.teams_on_this_server");
            return TeamRoster.Result.BOTH_IN_TEAMS;
        }
        remember(from);
        remember(to);
        var d = data(from.server);
        boolean fromHadTeam = d.get().roster().teamOf(from.getUUID()).isPresent();
        long now = dev.primordia.neoforge.clock.WorldClock.now(from.server);
        var result = d.edit(b -> b.roster().invite(from.getUUID(), to.getUUID(), now, maxSize()));
        String fromName = from.getName().getString(), toName = to.getName().getString();
        switch (result) {
            case INVITED -> {
                Notify.bar(from, Notify.Tone.NEWS, "team.teams.offered_place_in_team", toName);
                Notify.chat(to, Notify.Tone.NEWS, "team.teams.wants_in_their_team", fromName, TeamRoster.INVITE_TICKS / 20);
            }
            case JOINED -> {
                d.get().roster().teamOf(from.getUUID()).ifPresent(team -> {
                    Relations.joinTeam(from.server, team, from.getUUID());
                    Relations.joinTeam(from.server, team, to.getUUID());
                });
                String newcomer = fromHadTeam ? toName : fromName;
                for (ServerPlayer o : onlineTeammates(from)) {
                    if (o != to) Notify.chat(o, Notify.Tone.NEWS, "team.teams.joined_team", newcomer);
                }
                Notify.chat(from, Notify.Tone.NEWS, "team.teams.are_now_team", toName);
                Notify.chat(to, Notify.Tone.NEWS, "team.teams.are_now_team", fromName);
                broadcast(from.server, from.getUUID());
            }
            case ALREADY_TEAMMATES -> from.displayClientMessage(Notify.text("team.teams.already_on_team", toName), true);
            case BOTH_IN_TEAMS -> from.displayClientMessage(Notify.text("team.teams.re_both_on_other"), true);
            case TEAM_FULL -> from.displayClientMessage(Notify.text("team.teams.that_team_full_players", maxSize()), true);
            case SELF -> { }
        }
        return result;
    }

    /** Leaves the player's team and tells everyone affected. */
    public static void leave(ServerPlayer p) {
        if (scoreboardMode()) return;
        var d = data(p.server);
        var team = d.get().roster().teamOf(p.getUUID());
        var rest = d.edit(b -> b.roster().leave(p.getUUID()));
        team.ifPresent(t -> {
            Relations.leaveTeam(p.server, t, p.getUUID());
            // A team that's gone takes its relations and loyalty bars with it.
            if (!d.get().roster().teams().containsKey(t)) Relations.forget(p.server, dev.primordia.core.faction.Side.team(t));
        });
        if (rest.isEmpty()) { sendInfo(p); return; }
        Notify.chat(p, Notify.Tone.NOTE, "team.teams.left_team");
        for (UUID id : rest) {
            ServerPlayer o = p.server.getPlayerList().getPlayer(id);
            if (o == null) continue;
            Notify.chat(o, Notify.Tone.NOTE, "team.teams.left_team_2", p.getName().getString());
            sendInfo(o);
        }
        sendInfo(p);
    }

    // ---- the team screen ---------------------------------------------------------------------------------

    /** Keeps the name and level shown for this player while they're offline. */
    public static void remember(ServerPlayer p) {
        var d = data(p.server);
        String name = p.getName().getString();
        int level = Evolution.get(p).level();
        if (!name.equals(d.get().names.get(p.getUUID())) || !Integer.valueOf(level).equals(d.get().levels.get(p.getUUID()))) {
            d.edit(b -> {
                b.names.put(p.getUUID(), name);
                b.levels.put(p.getUUID(), level);
                return null;
            });
        }
    }

    /** What the team screen shows this player. */
    public static TeamInfoPayload info(ServerPlayer p) {
        remember(p);
        var d = data(p.server);
        List<TeamInfoPayload.Member> members = new ArrayList<>();
        List<UUID> ids;
        if (scoreboardMode()) {
            ids = new ArrayList<>(List.of(p.getUUID()));
            onlineTeammates(p).forEach(o -> ids.add(o.getUUID()));
        } else {
            ids = d.get().roster().membersWith(p.getUUID());
        }
        for (UUID id : ids) {
            ServerPlayer o = p.server.getPlayerList().getPlayer(id);
            if (o != null) remember(o);
            String state = o == null ? "Away" : Forms.isDowned(o) ? "Down!" : o.level() != p.level() ? "Elsewhere"
                    : o == p ? "You" : (int) o.distanceTo(p) + " blocks away";
            members.add(new TeamInfoPayload.Member(d.get().names.getOrDefault(id, "?"), d.get().levels.getOrDefault(id, 1), state, o != null && Forms.isDowned(o), id.equals(p.getUUID())));
        }
        return new TeamInfoPayload(members, maxSize(), scoreboardMode());
    }

    public static void sendInfo(ServerPlayer p) {
        Net.send(p, info(p));
    }

    /** Refreshes the team screen of every online member of this player's team. */
    public static void broadcast(MinecraftServer server, UUID player) {
        for (UUID id : roster(server).membersWith(player)) {
            ServerPlayer o = server.getPlayerList().getPlayer(id);
            if (o != null) sendInfo(o);
        }
    }
}
