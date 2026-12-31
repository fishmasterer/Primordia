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
import dev.primordia.neoforge.network.TeammatesPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The one place that decides who is on whose side: co-op revive, shared DNA, Nest access, pack defence and
 * group Impress all ask here. By default it reads Primordia's own teams (formed with a handshake: sneak and
 * right-click another player with an empty hand); a server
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
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.tickCount % 10 == 7) sendMates(p);
        });
        dev.primordia.neoforge.clock.WorldClock.everyPlayer(GUEST_STEP, Teams::guestTime);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> lastMates.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> lastMates.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> lastMates.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!isHandshake(e.getEntity(), e.getTarget(), e.getHand())) return;
            if (e.getEntity() instanceof ServerPlayer from && e.getTarget() instanceof ServerPlayer to) handshake(from, to);
            e.setCanceled(true);
            e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        });
    }

    // ---- where teammates are -----------------------------------------------------------------------------

    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<UUID, TeammatesPayload>> lastMates =
            dev.primordia.neoforge.util.ServerScoped.perPlayer(java.util.concurrent.ConcurrentHashMap::new); // memory-only: the last teammate list sent, so only changes are sent

    private static void sendMates(ServerPlayer p) {
        TeammatesPayload now = mates(p);
        TeammatesPayload before = lastMates.get().get(p.getUUID());
        if (now.equals(before)) return;
        if (Net.send(p, now)) lastMates.get().put(p.getUUID(), now);
    }

    /**
     * This player's living, standing teammates in their dimension, nearest first, to the whole block, and after them
     * the players of towns allied with theirs (multiplayer audit, decision 2: allies get map markers; revive and Nests
     * stay with the team).
     */
    public static TeammatesPayload mates(ServerPlayer p) {
        List<ServerPlayer> near = new ArrayList<>(), allies = new ArrayList<>();
        var mine = p.serverLevel().players().size() < 2 ? java.util.Optional.<dev.primordia.core.civ.Town>empty()
                : dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID());
        for (ServerPlayer o : p.serverLevel().players()) {
            if (o == p || !o.isAlive() || o.isSpectator() || Forms.isDowned(o)) continue;
            if (allied(p.server, p.getUUID(), o.getUUID())) near.add(o);
            else if (mine.isPresent() && dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, o.getUUID())
                    .filter(t -> Relations.allied(p.server, dev.primordia.core.faction.Side.town(mine.get().id()), dev.primordia.core.faction.Side.town(t.id()))).isPresent())
                allies.add(o);
        }
        if (near.isEmpty() && allies.isEmpty()) return TeammatesPayload.EMPTY;
        allies.sort(java.util.Comparator.comparingDouble(o -> o.distanceToSqr(p)));
        near.sort(java.util.Comparator.comparingDouble(o -> o.distanceToSqr(p)));
        UUID leader = scoreboardMode() ? null : roster(p.server).leaderOf(p.getUUID()).orElse(null);
        List<TeammatesPayload.Mate> out = new ArrayList<>();
        for (ServerPlayer o : near) {
            if (out.size() >= TeammatesPayload.MAX) break;
            out.add(new TeammatesPayload.Mate(o.getId(), o.getName().getString(), o.getBlockX(), o.getBlockY(), o.getBlockZ(),
                    o.getUUID().equals(leader)));
        }
        for (ServerPlayer o : allies) {
            if (out.size() >= TeammatesPayload.MAX) break;
            out.add(new TeammatesPayload.Mate(o.getId(), o.getName().getString(), o.getBlockX(), o.getBlockY(), o.getBlockZ(), false, true));
        }
        return new TeammatesPayload(out);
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
        return allied(server, x, y) || dev.primordia.neoforge.arena.TestFights.together(a, b);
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

    /**
     * The player and their teammates, in both modes: the roster's list in join order, or on a server that follows the
     * scoreboard every player seen here who is on their scoreboard team (the same check as {@link #allied}).
     */
    public static List<UUID> membersWith(MinecraftServer server, UUID player) {
        if (!scoreboardMode()) return roster(server).membersWith(player);
        java.util.LinkedHashSet<UUID> out = new java.util.LinkedHashSet<>();
        out.add(player);
        for (ServerPlayer o : server.getPlayerList().getPlayers()) if (allied(server, player, o.getUUID())) out.add(o.getUUID());
        for (UUID id : data(server).names.keySet()) if (allied(server, player, id)) out.add(id);
        return List.copyOf(out);
    }

    /** Online teammates of this player, not counting them. */
    public static List<ServerPlayer> onlineTeammates(ServerPlayer p) {
        return p.server.getPlayerList().getPlayers().stream().filter(o -> o != p && allied(p.server, p.getUUID(), o.getUUID())).toList();
    }

    // ---- guests ------------------------------------------------------------------------------------------

    /** How long a newcomer is a guest: one day of their own time online. */
    public static final int GUEST_TICKS = 24000;
    /** How often a guest's time is counted down, in ticks. */
    static final int GUEST_STEP = 1200;

    /**
     * Whether the player joined their team less than a day of their own online time ago. A guest is a teammate in
     * everything (revive, Nests, pack defence, the town's stages) but on a teammate's tribe and town land they only use
     * doors and the like: no breaking, placing or opening chests, and no rank in the town
     * ({@code Claims.may}, {@code Roles.may}). One handshake no longer hands a stranger the town.
     */
    public static boolean isGuest(MinecraftServer server, UUID player) {
        return !scoreboardMode() && data(server).guests.getOrDefault(player, 0) > 0;
    }

    /** The leader's word ends a newcomer's guest time early. Returns whether anything changed. */
    public static boolean trust(ServerPlayer leader, UUID target) {
        var d = data(leader.server);
        if (scoreboardMode() || target == null || !d.roster.isLeader(leader.getUUID()) || !d.roster.allied(leader.getUUID(), target)
                || d.guests.remove(target) == null) return false;
        d.setDirty();
        fullMember(leader.server, target);
        return true;
    }

    /** Counts {@link #GUEST_STEP} ticks off a guest's online time, and tells the team when it is over. Public for tests. */
    public static void guestTime(ServerPlayer p) {
        var d = data(p.server);
        Integer left = d.guests.get(p.getUUID());
        if (left == null) return;
        d.setDirty();
        if (left > GUEST_STEP && d.roster.teamOf(p.getUUID()).isPresent()) { d.guests.put(p.getUUID(), left - GUEST_STEP); return; }
        d.guests.remove(p.getUUID());
        if (d.roster.teamOf(p.getUUID()).isPresent()) fullMember(p.server, p.getUUID());
    }

    private static void fullMember(MinecraftServer server, UUID who) {
        var d = data(server);
        String name = d.names.getOrDefault(who, "?");
        for (UUID id : d.roster.membersWith(who)) {
            ServerPlayer o = server.getPlayerList().getPlayer(id);
            if (o == null) continue;
            if (id.equals(who)) Notify.chat(o, Notify.Tone.NEWS, "team.teams.guest_over_you");
            else Notify.chat(o, Notify.Tone.NOTE, "team.teams.guest_over", name);
            sendInfo(o);
        }
    }

    /** For tests: sets how much guest time a teammate has left (0 ends it). */
    public static void forTestsGuestTime(MinecraftServer server, UUID player, int ticks) {
        var d = data(server);
        if (ticks > 0) d.guests.put(player, ticks); else d.guests.remove(player);
        d.setDirty();
    }

    // ---- forming and leaving -----------------------------------------------------------------------------

    /** Last handshake tick per player, so holding the button doesn't repeat the offer every few ticks. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<UUID, Long>> lastHandshake =
            dev.primordia.neoforge.util.ServerScoped.perPlayer(java.util.HashMap::new); // memory-only: a short click throttle

    /** A handshake is sneaking and right-clicking another player with an empty main hand. */
    public static boolean isHandshake(Player player, Entity target, net.minecraft.world.InteractionHand hand) {
        return target instanceof Player && target != player && hand == net.minecraft.world.InteractionHand.MAIN_HAND
                && player.isShiftKeyDown() && player.getMainHandItem().isEmpty();
    }

    /** {@code from} offers {@code to} a handshake: the first one invites, one back within the time accepts. */
    public static void handshake(ServerPlayer from, ServerPlayer to) {
        long now = from.serverLevel().getGameTime();
        Long last = lastHandshake.get().get(from.getUUID());
        if (last != null && now - last >= 0 && now - last < 10) return;
        lastHandshake.get().put(from.getUUID(), now);
        offer(from, to);
    }

    /** {@code from} offers {@code to} a place in their team, or accepts their offer. Returns the outcome after telling both players. */
    public static TeamRoster.Result offer(ServerPlayer from, ServerPlayer to) {
        if (scoreboardMode()) {
            Notify.bar(from, Notify.Tone.NOTE, "team.teams.teams_on_this_server");
            return TeamRoster.Result.BOTH_IN_TEAMS;
        }
        remember(from);
        remember(to);
        var d = data(from.server);
        boolean fromHadTeam = d.roster.teamOf(from.getUUID()).isPresent();
        // Teammates' towns are allied, so towns at war can't end up on one team: peace comes first.
        var war = d.roster.allied(from.getUUID(), to.getUUID()) ? java.util.Optional.<String>empty()
                : dev.primordia.neoforge.civ.TeamTowns.warBetween(from.server, d.roster.membersWith(from.getUUID()), d.roster.membersWith(to.getUUID()));
        if (war.isPresent()) {
            Notify.bar(from, Notify.Tone.NOTE, "team.teams.towns_at_war", war.get());
            return TeamRoster.Result.AT_WAR;
        }
        var result = d.roster.invite(from.getUUID(), to.getUUID(), dev.primordia.neoforge.clock.WorldClock.now(from.server), maxSize());
        String fromName = from.getName().getString(), toName = to.getName().getString();
        switch (result) {
            case INVITED -> {
                Notify.bar(from, Notify.Tone.NEWS, "team.teams.offered_place_in_team", toName);
                Notify.chat(to, Notify.Tone.NEWS, "team.teams.wants_in_their_team", fromName, TeamRoster.INVITE_TICKS / 20);
            }
            case JOINED -> {
                d.setDirty();
                d.roster.teamOf(from.getUUID()).ifPresent(team -> {
                    Relations.joinTeam(from.server, team, from.getUUID());
                    Relations.joinTeam(from.server, team, to.getUUID());
                });
                String newcomer = fromHadTeam ? toName : fromName;
                // Whoever didn't lead the handshake starts as a guest on the team's tribe and town land.
                ServerPlayer guest = fromHadTeam ? to : from;
                d.guests.put(guest.getUUID(), GUEST_TICKS);
                Notify.chat(guest, Notify.Tone.NOTE, "team.teams.guest_you", GUEST_TICKS / 1200);
                Notify.chat(guest == from ? to : from, Notify.Tone.NOTE, "team.teams.guest", guest.getName().getString(), GUEST_TICKS / 1200);
                for (ServerPlayer o : onlineTeammates(from)) {
                    if (o != to) Notify.chat(o, Notify.Tone.NEWS, "team.teams.joined_team", newcomer);
                }
                dev.primordia.neoforge.stage.Transitions.award(from, "discover/kinship");
                dev.primordia.neoforge.stage.Transitions.award(to, "discover/kinship");
                Notify.chat(from, Notify.Tone.NEWS, "team.teams.are_now_team", toName);
                Notify.chat(to, Notify.Tone.NEWS, "team.teams.are_now_team", fromName);
                dev.primordia.neoforge.civ.TeamTowns.joined(from.server, (fromHadTeam ? to : from).getUUID());
                broadcast(from.server, from.getUUID());
            }
            case ALREADY_TEAMMATES -> from.displayClientMessage(Notify.text("team.teams.already_on_team", toName), true);
            case BOTH_IN_TEAMS -> from.displayClientMessage(Notify.text("team.teams.re_both_on_other"), true);
            case TEAM_FULL -> from.displayClientMessage(Notify.text("team.teams.that_team_full_players", maxSize()), true);
            case NOT_LEADER -> Notify.bar(from, Notify.Tone.NOTE, "team.teams.only_leader_invites",
                    d.roster.leaderOf(from.getUUID()).map(l -> d.names.getOrDefault(l, "?")).orElse("?"));
            case ASK_LEADER -> Notify.bar(from, Notify.Tone.NOTE, "team.teams.ask_their_leader", toName,
                    d.roster.leaderOf(to.getUUID()).map(l -> d.names.getOrDefault(l, "?")).orElse("?"));
            case SELF, AT_WAR -> { }
        }
        return result;
    }

    /** Leaves the player's team and tells everyone affected. */
    public static void leave(ServerPlayer p) {
        if (scoreboardMode()) return;
        var d = data(p.server);
        var team = d.roster.teamOf(p.getUUID());
        boolean wasLeader = d.roster.isLeader(p.getUUID());
        // Leaving a team is not leaving a town: whoever lives in a town keeps that home (civ.Residents).
        var homes = dev.primordia.neoforge.civ.Residents.homes(p.server, d.roster.membersWith(p.getUUID()));
        var rest = d.roster.leave(p.getUUID());
        departed(p.server, team.orElse(null), p.getUUID(), rest, "team.teams.left_team_2");
        dev.primordia.neoforge.civ.Residents.keep(p.server, homes, null, rest);
        if (!rest.isEmpty()) {
            Notify.chat(p, Notify.Tone.NOTE, "team.teams.left_team");
            // If they led, say who leads now.
            d.roster.leaderOf(rest.iterator().next()).filter(l -> wasLeader).ifPresent(l -> {
                for (UUID id : rest) {
                    ServerPlayer o = p.server.getPlayerList().getPlayer(id);
                    if (o != null) Notify.chat(o, Notify.Tone.NEWS, "team.teams.now_leads", d.names.getOrDefault(l, "?"));
                }
            });
        }
        sendInfo(p);
    }

    /** The leader removes a teammate. */
    public static void kick(ServerPlayer leader, UUID target) {
        if (scoreboardMode() || target == null) return;
        var d = data(leader.server);
        var team = d.roster.teamOf(leader.getUUID());
        var homes = dev.primordia.neoforge.civ.Residents.homes(leader.server, d.roster.membersWith(leader.getUUID()));
        var rest = d.roster.kick(leader.getUUID(), target);
        if (rest.isEmpty()) { sendInfo(leader); return; }
        String name = d.names.getOrDefault(target, "?");
        departed(leader.server, team.orElse(null), target, rest.get(), "team.teams.was_removed");
        // The one removed loses a home on the team's land; nobody else loses theirs.
        dev.primordia.neoforge.civ.Residents.keep(leader.server, homes, target, rest.get());
        ServerPlayer gone = leader.server.getPlayerList().getPlayer(target);
        if (gone != null) {
            Notify.chat(gone, Notify.Tone.NOTE, "team.teams.you_were_removed", leader.getName().getString());
            sendInfo(gone);
        }
        if (rest.get().isEmpty()) Notify.chat(leader, Notify.Tone.NOTE, "team.teams.was_removed", name);
        sendInfo(leader);
    }

    /** The leader hands the lead to a teammate. */
    public static void promote(ServerPlayer leader, UUID target) {
        if (scoreboardMode() || target == null) return;
        var d = data(leader.server);
        if (d.guests.getOrDefault(target, 0) > 0 || !d.roster.promote(leader.getUUID(), target)) { sendInfo(leader); return; } // a guest doesn't lead
        d.setDirty();
        String name = d.names.getOrDefault(target, "?");
        for (UUID id : d.roster.membersWith(leader.getUUID())) {
            ServerPlayer o = leader.server.getPlayerList().getPlayer(id);
            if (o != null) Notify.chat(o, Notify.Tone.NEWS, "team.teams.now_leads", name);
        }
        broadcast(leader.server, leader.getUUID());
    }

    /** The leader names the team. */
    public static void rename(ServerPlayer leader, String name) {
        if (scoreboardMode()) return;
        var d = data(leader.server);
        if (!d.roster.rename(leader.getUUID(), name)) { sendInfo(leader); return; }
        d.setDirty();
        String now = d.roster.nameOf(leader.getUUID()).orElse("");
        for (UUID id : d.roster.membersWith(leader.getUUID())) {
            ServerPlayer o = leader.server.getPlayerList().getPlayer(id);
            if (o == null) continue;
            if (now.isEmpty()) Notify.chat(o, Notify.Tone.NOTE, "team.teams.name_cleared", leader.getName().getString());
            else Notify.chat(o, Notify.Tone.NEWS, "team.teams.renamed", leader.getName().getString(), now);
        }
        broadcast(leader.server, leader.getUUID());
    }

    /** After someone leaves or is removed: drops them from relations and tells those left behind. */
    private static void departed(MinecraftServer server, @Nullable UUID team, UUID who, java.util.Set<UUID> rest, String key) {
        var d = data(server);
        d.guests.remove(who);
        if (team != null && !d.roster.teams().containsKey(team)) rest.forEach(d.guests::remove);
        if (team != null) {
            Relations.leaveTeam(server, team, who);
            // A team that's gone takes its relations and loyalty bars with it.
            if (!d.roster.teams().containsKey(team)) Relations.forget(server, dev.primordia.core.faction.Side.team(team));
        }
        dev.primordia.neoforge.civ.TeamTowns.parted(server, who, rest);
        if (rest.isEmpty()) return;
        d.setDirty();
        String name = d.names.getOrDefault(who, "?");
        for (UUID id : rest) {
            ServerPlayer o = server.getPlayerList().getPlayer(id);
            if (o == null) continue;
            Notify.chat(o, Notify.Tone.NOTE, key, name);
            sendInfo(o);
        }
    }

    // ---- the team screen ---------------------------------------------------------------------------------

    /** Keeps the name and level shown for this player while they're offline. */
    public static void remember(ServerPlayer p) {
        var d = data(p.server);
        String name = p.getName().getString();
        int level = Evolution.get(p).shownLevel();
        if (!name.equals(d.names.get(p.getUUID())) || !Integer.valueOf(level).equals(d.levels.get(p.getUUID()))) {
            d.names.put(p.getUUID(), name);
            d.levels.put(p.getUUID(), level);
            if (d.roster.teamOf(p.getUUID()).isPresent()) d.setDirty();
        }
    }

    /** What the team menu shows this player. */
    public static TeamInfoPayload info(ServerPlayer p) {
        remember(p);
        var d = data(p.server);
        List<TeamInfoPayload.Member> members = new ArrayList<>();
        List<UUID> ids;
        String name = "";
        UUID leader = null;
        if (scoreboardMode()) {
            ids = new ArrayList<>(List.of(p.getUUID()));
            onlineTeammates(p).forEach(o -> ids.add(o.getUUID()));
            var team = p.getTeam();
            if (team != null) name = team.getName();
        } else {
            ids = d.roster.membersWith(p.getUUID());
            name = d.roster.nameOf(p.getUUID()).orElse("");
            leader = d.roster.leaderOf(p.getUUID()).orElse(null);
        }
        for (UUID id : ids) {
            ServerPlayer o = p.server.getPlayerList().getPlayer(id);
            if (o != null) remember(o);
            String state = o == null ? "Away" : Forms.isDowned(o) ? "Down!" : o.level() != p.level() ? "In " + dimensionName(o)
                    : o == p ? "You" : (int) o.distanceTo(p) + " blocks " + compass(p, o);
            // "My team" and "my town" are no longer the same people: say where each member lives.
            String home = home(p.server, id);
            if (!home.isEmpty()) state += " · " + home;
            int guest = scoreboardMode() ? 0 : d.guests.getOrDefault(id, 0);
            if (guest > 0) state += " · Guest for " + Math.max(1, guest / 1200) + " min";
            var sheet = dev.primordia.neoforge.skill.Skills.of(p.server, id);
            members.add(new TeamInfoPayload.Member(id, d.names.getOrDefault(id, "?"), d.levels.getOrDefault(id, 1), state,
                    o != null && Forms.isDowned(o), id.equals(p.getUUID()), id.equals(leader), guest > 0,
                    scoreboardMode() || ids.size() < 2 ? "" : String.join("\n", loses(p.server, id, id.equals(p.getUUID()))),
                    // A town this player could make their home: the row of a teammate who leads one they don't live in.
                    id.equals(p.getUUID()) || dev.primordia.neoforge.civ.Residents.moveRefusal(p.server, p.getUUID(), id).isPresent() ? ""
                            : dev.primordia.neoforge.civ.TownSavedData.get(p.server).ledBy(id).map(dev.primordia.core.civ.Town::name).orElse(""),
                    sheet.growth().level(), sheet.best(TeamInfoPayload.MOST).stream().map(s -> new TeamInfoPayload.Member.Learnt(s, sheet.level(s))).toList()));
        }
        return new TeamInfoPayload(name, members, maxSize(), scoreboardMode(), p.getUUID().equals(leader));
    }

    /** Where a player lives, for the team menu: "leads Oakmere", "lives in Oakmere", the same for a tribe, or nothing yet. */
    public static String home(MinecraftServer server, UUID who) {
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        var led = towns.ledBy(who);
        if (led.isPresent()) return "leads " + led.get().name();
        var own = tribes.ledBy(who);
        var town = dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, who);
        if (own.isPresent()) return "leads " + own.get().name() + town.map(t -> ", lives in " + t.name()).orElse("");
        if (town.isPresent()) return "lives in " + town.get().name();
        return tribes.all().stream().filter(t -> allied(server, t.chief(), who)).min(java.util.Comparator.comparing(dev.primordia.core.tribe.Tribe::foundedDay))
                .map(t -> "lives in " + t.name()).orElse("");
    }

    /**
     * What leaving the team, or being removed from it, costs this player, a line each (multiplayer audit, problem 4:
     * nothing warned a teammate who lived in another's town that they would be left with no tribe or town).
     */
    public static List<String> loses(MinecraftServer server, UUID who) {
        return loses(server, who, false);
    }

    /**
     * The same, for leaving by their own choice ({@code byChoice}) or for being removed by the leader. Leaving a team
     * is not leaving a town: only the one removed loses their home in a teammate's town (civ.Residents).
     */
    public static List<String> loses(MinecraftServer server, UUID who, boolean byChoice) {
        List<String> out = new ArrayList<>();
        out.add("Revive, shared Nests, pack defence and ship crew with the team.");
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        var own = towns.ledBy(who);
        var home = own.isPresent() ? java.util.Optional.<dev.primordia.core.civ.Town>empty() : dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, who);
        if (home.isPresent() && (byChoice || !allied(server, home.get().leader(), who)) && !isGuest(server, who)) {
            out.add("Not the home in " + home.get().name() + ": that is kept, with its Hall, Launch Pad and standing, until its leader says otherwise.");
        } else if (home.isPresent()) {
            out.add("A home in " + home.get().name() + ". The stage reached is kept, but a Hall, a Launch Pad and standing with empires need a town: a new tribe, then Tribe and Civilization again.");
        } else if (own.isEmpty() && tribes.ledBy(who).isEmpty()) {
            tribes.all().stream().filter(t -> allied(server, t.chief(), who)).min(java.util.Comparator.comparing(dev.primordia.core.tribe.Tribe::foundedDay))
                    .ifPresent(t -> out.add("A home in " + t.name() + ". The stage reached is kept, but going on needs a tribe of their own."));
        }
        own.ifPresent(t -> {
            List<String> bonded = dev.primordia.neoforge.civ.TeamTowns.others(server, t).stream()
                    .filter(o -> Relations.saved(server, dev.primordia.core.faction.Side.town(t.id()), dev.primordia.core.faction.Side.town(o.id())).stance()
                            != dev.primordia.core.faction.Stance.ALLIED)
                    .map(dev.primordia.core.civ.Town::name).toList();
            if (!bonded.isEmpty()) out.add(t.name() + "'s alliance with " + String.join(", ", bonded) + ", which holds only while the leaders share a team.");
        });
        if (roster(server).membersWith(who).size() == 2) out.add("The team itself: a team of two ends when one leaves.");
        return out;
    }

    /** "the Nether", "the End", or the dimension's path made readable ("selke" → "Selke"). */
    private static String dimensionName(ServerPlayer o) {
        var key = o.level().dimension().location();
        if (key.getNamespace().equals("minecraft")) {
            return switch (key.getPath()) {
                case "the_nether" -> "the Nether";
                case "the_end" -> "the End";
                default -> "the Overworld";
            };
        }
        String path = key.getPath().replace('_', ' ');
        return path.isEmpty() ? "another world" : Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    /** Which way {@code to} lies from {@code from}, as one of the eight compass points (north is -Z). */
    static String compass(Entity from, Entity to) {
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        double deg = Math.toDegrees(Math.atan2(dx, -dz)); // 0 = north, 90 = east
        String[] points = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return points[(int) Math.floorMod(Math.round(deg / 45.0), 8L)];
    }

    public static void sendInfo(ServerPlayer p) {
        Net.send(p, info(p));
    }

    /** Refreshes the team screen of every online member of this player's team. */
    public static void broadcast(MinecraftServer server, UUID player) {
        for (UUID id : membersWith(server, player)) {
            ServerPlayer o = server.getPlayerList().getPlayer(id);
            if (o != null) sendInfo(o);
        }
    }
}
