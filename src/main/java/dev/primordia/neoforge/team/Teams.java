package dev.primordia.neoforge.team;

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
        return server.overworld().getDataStorage().computeIfAbsent(TeamSavedData.FACTORY, TeamSavedData.NAME);
    }

    public static TeamRoster roster(MinecraftServer server) {
        return data(server).roster;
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
            String na = sa != null ? sa.getScoreboardName() : d.names.get(a);
            String nb = sb != null ? sb.getScoreboardName() : d.names.get(b);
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
            from.displayClientMessage(Component.literal("Teams on this server follow the scoreboard. Ask an admin.").withStyle(ChatFormatting.GRAY), true);
            return TeamRoster.Result.BOTH_IN_TEAMS;
        }
        remember(from);
        remember(to);
        var d = data(from.server);
        boolean fromHadTeam = d.roster.teamOf(from.getUUID()).isPresent();
        var result = d.roster.invite(from.getUUID(), to.getUUID(), dev.primordia.neoforge.clock.WorldClock.now(from.server), maxSize());
        String fromName = from.getName().getString(), toName = to.getName().getString();
        switch (result) {
            case INVITED -> {
                from.displayClientMessage(Component.literal("You offered " + toName + " a place in your team.").withStyle(ChatFormatting.AQUA), true);
                to.sendSystemMessage(Component.literal(fromName + " wants you in their team. Use a Kinship Charm on them within "
                        + TeamRoster.INVITE_TICKS / 20 + " seconds to accept.").withStyle(ChatFormatting.AQUA));
            }
            case JOINED -> {
                d.setDirty();
                d.roster.teamOf(from.getUUID()).ifPresent(team -> {
                    Relations.joinTeam(from.server, team, from.getUUID());
                    Relations.joinTeam(from.server, team, to.getUUID());
                });
                String newcomer = fromHadTeam ? toName : fromName;
                for (ServerPlayer o : onlineTeammates(from)) {
                    if (o != to) o.sendSystemMessage(Component.literal(newcomer + " joined your team.").withStyle(ChatFormatting.GREEN));
                }
                from.sendSystemMessage(Component.literal("You and " + toName + " are now a team.").withStyle(ChatFormatting.GREEN));
                to.sendSystemMessage(Component.literal("You and " + fromName + " are now a team.").withStyle(ChatFormatting.GREEN));
                broadcast(from.server, from.getUUID());
            }
            case ALREADY_TEAMMATES -> from.displayClientMessage(Component.literal(toName + " is already on your team."), true);
            case BOTH_IN_TEAMS -> from.displayClientMessage(Component.literal("You're both on other teams. One of you has to leave first (team screen)."), true);
            case TEAM_FULL -> from.displayClientMessage(Component.literal("That team is full (" + maxSize() + " players)."), true);
            case SELF -> { }
        }
        return result;
    }

    /** Leaves the player's team and tells everyone affected. */
    public static void leave(ServerPlayer p) {
        if (scoreboardMode()) return;
        var d = data(p.server);
        var team = d.roster.teamOf(p.getUUID());
        var rest = d.roster.leave(p.getUUID());
        team.ifPresent(t -> {
            Relations.leaveTeam(p.server, t, p.getUUID());
            // A team that's gone takes its relations and loyalty bars with it.
            if (!d.roster.teams().containsKey(t)) Relations.forget(p.server, dev.primordia.core.faction.Side.team(t));
        });
        if (rest.isEmpty()) { sendInfo(p); return; }
        d.setDirty();
        p.sendSystemMessage(Component.literal("You left your team.").withStyle(ChatFormatting.GRAY));
        for (UUID id : rest) {
            ServerPlayer o = p.server.getPlayerList().getPlayer(id);
            if (o == null) continue;
            o.sendSystemMessage(Component.literal(p.getName().getString() + " left your team.").withStyle(ChatFormatting.GRAY));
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
        if (!name.equals(d.names.get(p.getUUID())) || !Integer.valueOf(level).equals(d.levels.get(p.getUUID()))) {
            d.names.put(p.getUUID(), name);
            d.levels.put(p.getUUID(), level);
            if (d.roster.teamOf(p.getUUID()).isPresent()) d.setDirty();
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
            ids = d.roster.membersWith(p.getUUID());
        }
        for (UUID id : ids) {
            ServerPlayer o = p.server.getPlayerList().getPlayer(id);
            if (o != null) remember(o);
            String state = o == null ? "Away" : Forms.isDowned(o) ? "Down!" : o.level() != p.level() ? "Elsewhere"
                    : o == p ? "You" : (int) o.distanceTo(p) + " blocks away";
            members.add(new TeamInfoPayload.Member(d.names.getOrDefault(id, "?"), d.levels.getOrDefault(id, 1), state, o != null && Forms.isDowned(o), id.equals(p.getUUID())));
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
