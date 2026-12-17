package dev.primordia.neoforge.civ.influence;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Rival towns at the Games (rival multiplayer design, step 7). A host town's leader or a steward names another town
 * as guests, with an optional stake of up to {@link InfluenceRules#MAX_STAKE} wealth; the guest town's leader
 * accepts. When the host then holds the Games, up to {@link InfluenceRules#GUEST_PLAYERS} of the guests' players at
 * the stage meet the host's players, side against side, in three events: a spar, a race round the posts about the
 * stage (on foot or by vehicle), and a display round answering the crowd's calls. Nobody is hurt and the server's
 * player-fighting setting doesn't matter: in the spar a blow between entrants only wears the other down, and a
 * worn-out fighter yields. A bout with no guests at the stage falls back to the visiting city's champions, who only
 * spar. Best of three takes the pot.
 */
public final class RivalGames {
    private RivalGames() {}

    /** An invitation from a host town: the guest town, the stake asked, and whether the guests accepted. */
    public record Invite(UUID guest, int stake, boolean accepted) {}

    /** Open invitations by host town. Kept until the Games are held; a restart forgets them (nothing is paid until then). */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Invite>> invites = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: nothing is paid until the Games are held

    public static Optional<Invite> invite(UUID host) {
        return Optional.ofNullable(invites.get().get(host));
    }

    // ---- inviting ----------------------------------------------------------------------------------------------

    /** The host names a guest town for its next Games. */
    public static boolean invite(ServerPlayer p, UUID guest, int stake) {
        MinecraftServer server = p.server;
        Optional<Town> host = RivalCities.townOf(server, p.getUUID());
        if (host.isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.rival_games.no_town"); return false; }
        if (!Roles.check(p, host.get(), TownRoles.Act.FESTIVAL)) return false;
        Optional<Town> g = TownSavedData.get(server).get(guest);
        if (g.isEmpty() || guest.equals(host.get().id())) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return false; }
        if (!Diplomacy.met(server, host.get().id(), guest)) { Notify.chat(p, Notify.Tone.NOTE, "civ.rival_games.not_met", g.get().name()); return false; }
        int s = InfluenceRules.stake(stake);
        invites.get().put(host.get().id(), new Invite(guest, s, false));
        Notify.chatAll(server, RivalCities.members(server, host.get()), Notify.Tone.NEWS, "civ.rival_games.invited", g.get().name(), s);
        Notify.chatAll(server, RivalCities.members(server, g.get()), Notify.Tone.NEWS, "civ.rival_games.invitation", host.get().name(), s, host.get().name());
        return true;
    }

    /** The guest town's leader accepts a host's invitation. */
    public static boolean accept(ServerPlayer p, UUID host) {
        MinecraftServer server = p.server;
        Optional<Town> mine = RivalCities.townOf(server, p.getUUID());
        Optional<Town> h = TownSavedData.get(server).get(host);
        Invite inv = invites.get().get(host);
        if (mine.isEmpty() || h.isEmpty() || inv == null || !inv.guest().equals(mine.get().id())) {
            Notify.chat(p, Notify.Tone.NOTE, "civ.rival_games.no_invitation");
            return false;
        }
        if (Roles.rank(server, mine.get(), p.getUUID()) != TownRoles.Rank.LEADER) {
            Notify.chat(p, Notify.Tone.NOTE, "civ.rival_games.leader_accepts");
            return false;
        }
        invites.get().put(host, new Invite(inv.guest(), inv.stake(), true));
        Notify.chatAll(server, RivalCities.members(server, h.get()), Notify.Tone.NEWS, "civ.rival_games.accepted", mine.get().name());
        Notify.chatAll(server, RivalCities.members(server, mine.get()), Notify.Tone.NEWS, "civ.rival_games.you_accepted", h.get().name());
        return true;
    }

    // ---- the night ------------------------------------------------------------------------------------------------

    /** The Games begin: an accepted invitation makes them rival Games, and both towns put in the stake if both can. */
    static void begin(MinecraftServer server, Town t, Festivals.Session s) {
        Invite inv = invites.get().get(t.id());
        if (inv == null || !inv.accepted()) return;
        Optional<Town> g = TownSavedData.get(server).get(inv.guest());
        if (g.isEmpty()) return;
        invites.get().remove(t.id());
        s.guestTown = inv.guest();
        TownSavedData towns = TownSavedData.get(server);
        int paid = InfluenceRules.stakePaid(inv.stake(), towns.ledger(t.id()).amount(Resource.WEALTH), towns.ledger(inv.guest()).amount(Resource.WEALTH));
        if (paid > 0) {
            towns.putLedger(t.id(), towns.ledger(t.id()).spend(Map.of(Resource.WEALTH, (long) paid)));
            towns.putLedger(inv.guest(), towns.ledger(inv.guest()).spend(Map.of(Resource.WEALTH, (long) paid)));
        }
        s.stake = paid;
        List<UUID> both = new ArrayList<>(RivalCities.members(server, t));
        both.addAll(RivalCities.members(server, g.get()));
        Notify.chatAll(server, both, Notify.Tone.NEWS, "civ.rival_games.begin", t.name(), g.get().name(), paid * 2);
        if (inv.stake() > 0 && paid == 0) Notify.chatAll(server, both, Notify.Tone.NOTE, "civ.rival_games.no_stake", inv.stake());
    }

    /** The guest town's players at the stage, at most {@link InfluenceRules#GUEST_PLAYERS}, in a fixed order. */
    static List<ServerPlayer> guests(MinecraftServer server, Festivals.Session s) {
        List<ServerPlayer> out = new ArrayList<>();
        if (s.guestTown == null) return out;
        Optional<Town> g = TownSavedData.get(server).get(s.guestTown);
        if (g.isEmpty()) return out;
        List<UUID> members = new ArrayList<>(RivalCities.members(server, g.get()));
        members.sort(null);
        for (UUID m : members) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p == null || !p.level().dimension().location().toString().equals(s.dim)
                    || p.blockPosition().distSqr(s.stage) > (double) Festivals.STAGE_RANGE * Festivals.STAGE_RANGE) continue;
            out.add(p);
            if (out.size() >= InfluenceRules.GUEST_PLAYERS) break;
        }
        return out;
    }

    /** Starts a bout between the towns if guests stand at the stage; returns false to fall back to the city's champions. */
    static boolean spawn(MinecraftServer server, ServerLevel level, ServerPlayer host, Festivals.Session s) {
        List<ServerPlayer> theirs = guests(server, s);
        List<ServerPlayer> ours = Games.entrants(server, host, s);
        if (theirs.isEmpty() || ours.isEmpty()) return false;
        int side = Math.min(InfluenceRules.sideSize(ours.size()), InfluenceRules.sideSize(theirs.size()));
        s.out.clear();
        s.fighters.clear();
        s.rivals.clear();
        s.worn.clear();
        List<Integer> a = InfluenceRules.boutFighters(ours.size(), s.bout), b = InfluenceRules.boutFighters(theirs.size(), s.bout);
        for (int i = 0; i < side && i < a.size() && i < b.size(); i++) {
            s.fighters.add(ours.get(a.get(i)).getUUID());
            s.rivals.add(theirs.get(b.get(i)).getUUID());
        }
        s.blows = 0;
        s.boutT = 0;
        s.score.clear();
        s.answered.clear();
        InfluenceRules.Event event = InfluenceRules.event(s.bout);
        if (event == InfluenceRules.Event.DISPLAY) s.displayAsks = InfluenceRules.displayAsks(level.getRandom().nextLong());
        List<String> names = new ArrayList<>();
        for (UUID id : s.fighters) names.add(name(server, id));
        List<String> them = new ArrayList<>();
        for (UUID id : s.rivals) them.add(name(server, id));
        String guestName = TownSavedData.get(server).get(s.guestTown).map(Town::name).orElse("?");
        String key = switch (event) {
            case SPAR -> "civ.rival_games.bout";
            case RACE -> "civ.rival_games.bout_race";
            case DISPLAY -> "civ.rival_games.bout_display";
        };
        for (ServerPlayer p : everyone(server, s))
            Notify.chat(p, Notify.Tone.HINT, key, s.bout + 1, InfluenceRules.BOUTS, String.join(" and ", names), String.join(" and ", them), guestName);
        return true;
    }

    /** A rival bout runs on: on time, the side less worn wins. Returns true when the last bout is over. */
    static boolean tick(MinecraftServer server, ServerLevel level, Festivals.Session s, int ticks) {
        // A fighter who left the stage or the game yields.
        for (UUID id : concat(s.fighters, s.rivals)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (!s.out.contains(id) && (p == null || p.blockPosition().distSqr(s.stage) > (double) (Festivals.STAGE_RANGE * 2) * (Festivals.STAGE_RANGE * 2))) {
                s.out.add(id);
                if (checkSides(level, s)) return s.bout >= InfluenceRules.BOUTS;
            }
        }
        int before = s.boutT;
        s.boutT += ticks;
        switch (InfluenceRules.event(s.bout)) {
            case RACE -> race(server, level, s, before);
            case DISPLAY -> displayTick(server, level, s, before);
            default -> {
                if (s.boutT >= InfluenceRules.BOUT_TICKS)
                    resolve(level, s, InfluenceRules.sideWinsOnPoints(points(s, s.fighters), points(s, s.rivals)), true);
            }
        }
        return s.bout >= InfluenceRules.BOUTS;
    }

    // ---- the race ------------------------------------------------------------------------------------------------

    /**
     * The race round: each racer makes for the posts north, east, south and west of the stage in turn and back to
     * the first, on foot or by vehicle. The first home wins it for their side; on time, the side whose best racer got
     * furthest.
     */
    static void race(MinecraftServer server, ServerLevel level, Festivals.Session s, int before) {
        if (s.boutT / 20 != before / 20)
            for (int i = 0; i < InfluenceRules.RACE_POSTS; i++) {
                int[] o = InfluenceRules.racePost(i);
                level.sendParticles(ParticleTypes.END_ROD, s.stage.getX() + 0.5 + o[0], s.stage.getY() + 1.5, s.stage.getZ() + 0.5 + o[1], 6, 0.1, 1.0, 0.1, 0.01);
            }
        for (UUID id : concat(s.fighters, s.rivals)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || s.out.contains(id)) continue;
            int touched = s.score.getOrDefault(id, 0);
            if (!InfluenceRules.touches(touched, p.getX() - s.stage.getX() - 0.5, p.getZ() - s.stage.getZ() - 0.5)) continue;
            touched++;
            s.score.put(id, touched);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 1, p.getZ(), 8, 0.4, 0.4, 0.4, 0);
            if (touched >= InfluenceRules.raceFinish()) {
                resolve(level, s, s.fighters.contains(id), false);
                return;
            }
            Notify.bar(p, Notify.Tone.HINT, "civ.rival_games.race_next", touched, InfluenceRules.raceFinish(), postName(touched));
        }
        if (s.boutT >= InfluenceRules.BOUT_TICKS) resolve(level, s, InfluenceRules.hostWinsEvent(scores(s, s.fighters), scores(s, s.rivals)), true);
    }

    static String postName(int touched) {
        return switch (Math.floorMod(touched, InfluenceRules.RACE_POSTS)) {
            case 0 -> "north";
            case 1 -> "east";
            case 2 -> "south";
            default -> "west";
        };
    }

    static int[] scores(Festivals.Session s, List<UUID> side) {
        int[] out = new int[side.size()];
        for (int i = 0; i < side.size(); i++) out[i] = s.out.contains(side.get(i)) ? 0 : s.score.getOrDefault(side.get(i), 0);
        return out;
    }

    // ---- the display round ------------------------------------------------------------------------------------------

    /** The display round: the crowd calls a display every 5 seconds; each fighter's right answer in time scores for their side. */
    static void displayTick(MinecraftServer server, ServerLevel level, Festivals.Session s, int before) {
        int now = InfluenceRules.displayAsk(s.boutT);
        if (now < 0) {
            resolve(level, s, InfluenceRules.hostWinsEvent(scores(s, s.fighters), scores(s, s.rivals)), true);
            return;
        }
        if (now != InfluenceRules.displayAsk(before) || before == 0) {
            level.playSound(null, s.stage, dev.primordia.neoforge.sound.PrimordiaSounds.FESTIVAL_BELL.get(), net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.2f);
            for (UUID id : concat(s.fighters, s.rivals)) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null) Notify.bar(p, Notify.Tone.NEWS, "civ.rival_games.display_ask", s.displayAsks.get(now).displayName, now + 1, InfluenceRules.DISPLAY_ASKS);
            }
        }
    }

    /**
     * A fighter in a rival display round performs a display: a right answer inside their window scores once per ask.
     * Returns whether the display was the round's (so it doesn't also answer a Song). Public for tests.
     */
    public static boolean display(ServerPlayer p, dev.primordia.core.social.Display d, int power) {
        Festivals.Session s = sessionOf(p.getUUID());
        if (s == null || InfluenceRules.event(s.bout) != InfluenceRules.Event.DISPLAY || s.out.contains(p.getUUID())) return false;
        int i = InfluenceRules.displayAsk(s.boutT);
        if (i < 0 || i >= s.displayAsks.size() || !s.answered.add(p.getUUID() + ":" + i)) return true;
        if (s.displayAsks.get(i) == d && InfluenceRules.inWindow(s.boutT, power)) {
            s.score.merge(p.getUUID(), 1, Integer::sum);
            p.serverLevel().sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 2, p.getZ(), 4, 0.3, 0.3, 0.3, 0);
        }
        return true;
    }

    static double[] points(Festivals.Session s, List<UUID> side) {
        double[] out = new double[side.size()];
        for (int i = 0; i < side.size(); i++) out[i] = s.out.contains(side.get(i)) ? 0 : Math.max(0, 1 - s.worn.getOrDefault(side.get(i), 0.0));
        return out;
    }

    /** Ends the bout if one side is all out; returns whether it did. */
    static boolean checkSides(ServerLevel level, Festivals.Session s) {
        boolean ourOut = s.fighters.stream().allMatch(s.out::contains), theirOut = s.rivals.stream().allMatch(s.out::contains);
        if (!ourOut && !theirOut) return false;
        resolve(level, s, theirOut && !ourOut, false);
        return true;
    }

    /** No player is hurt between entrants: an attack in a rival bout is cancelled and counted as a blow instead. */
    static void attack(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer by) || !(e.getTarget() instanceof ServerPlayer target)) return;
        Festivals.Session s = sessionOf(by.getUUID());
        if (s == null || sessionOf(target.getUUID()) != s) return;
        e.setCanceled(true);
        blow(by, target, (float) by.getAttributeValue(Attributes.ATTACK_DAMAGE));
    }

    /**
     * One player's blow on another in a rival bout. Only a fighter still in can land one, and only on the other
     * side; past the wear line the target yields, and the last one out loses the bout for their side. Returns whether
     * the blow counted. Public for tests.
     */
    public static boolean blow(ServerPlayer by, ServerPlayer target, float amount) {
        Festivals.Session s = sessionOf(by.getUUID());
        if (s == null || s.out.contains(by.getUUID()) || s.out.contains(target.getUUID())) return false;
        if (InfluenceRules.event(s.bout) != InfluenceRules.Event.SPAR) return false; // the race and display round are no place for blows
        boolean ours = s.fighters.contains(by.getUUID());
        if (!(ours ? s.rivals : s.fighters).contains(target.getUUID())) return false;
        if (ours) s.blows++;
        double worn = InfluenceRules.wear(s.worn.getOrDefault(target.getUUID(), 0.0), amount, target.getMaxHealth());
        s.worn.put(target.getUUID(), worn);
        ServerLevel level = target.serverLevel();
        level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 1, target.getZ(), 4, 0.2, 0.2, 0.2, 0.1);
        if (InfluenceRules.wornOut(worn)) {
            s.out.add(target.getUUID());
            Notify.bar(target, Notify.Tone.NOTE, "civ.games.you_yield");
            checkSides(level, s);
        }
        return true;
    }

    /** A rival bout's end: the winning side's town scores it, both sides are told. */
    static void resolve(ServerLevel level, Festivals.Session s, boolean hostWon, boolean onPoints) {
        MinecraftServer server = level.getServer();
        List<ServerPlayer> all = everyone(server, s);
        boolean good = !hostWon && InfluenceRules.goodLoss(s.blows);
        if (hostWon) s.wins++;
        else { s.guestWins++; if (good) s.goodLosses++; }
        s.bout++;
        s.pause = InfluenceRules.BOUT_PAUSE;
        s.fighters.clear();
        s.rivals.clear();
        s.out.clear();
        s.worn.clear();
        TownSavedData towns = TownSavedData.get(server);
        String winner = towns.get(hostWon ? s.town : s.guestTown).map(Town::name).orElse("?");
        for (ServerPlayer p : all)
            Notify.chat(p, Notify.Tone.NEWS, onPoints ? "civ.rival_games.bout_on_points" : "civ.rival_games.bout_won", winner, s.wins, s.guestWins);
    }

    /** The night's end: the pot to the town with more bouts won, back to both on a draw. */
    static void settle(MinecraftServer server, Town t, Festivals.Session s) {
        if (s.guestTown == null) return;
        TownSavedData towns = TownSavedData.get(server);
        Optional<Town> g = towns.get(s.guestTown);
        int result = InfluenceRules.rivalWinner(s.wins, s.guestWins);
        if (s.stake > 0) {
            if (result == 0) refund(server, s);
            else {
                UUID to = result > 0 ? t.id() : s.guestTown;
                towns.putLedger(to, towns.ledger(to).receive(Resource.WEALTH, 2L * s.stake));
            }
        }
        int pot = s.stake * 2;
        s.stake = 0;
        List<UUID> both = new ArrayList<>(RivalCities.members(server, t));
        g.ifPresent(o -> both.addAll(RivalCities.members(server, o)));
        String guestName = g.map(Town::name).orElse("?");
        if (result == 0) Notify.chatAll(server, both, Notify.Tone.NEWS, "civ.rival_games.draw", t.name(), guestName, s.wins, s.guestWins);
        else Notify.chatAll(server, both, Notify.Tone.NEWS, "civ.rival_games.result", result > 0 ? t.name() : guestName,
                Math.max(s.wins, s.guestWins), Math.min(s.wins, s.guestWins), pot);
    }

    /** The Games ended early: each town gets its stake back. */
    static void refund(MinecraftServer server, Festivals.Session s) {
        if (s.stake <= 0 || s.guestTown == null) return;
        TownSavedData towns = TownSavedData.get(server);
        towns.putLedger(s.town, towns.ledger(s.town).receive(Resource.WEALTH, s.stake));
        towns.putLedger(s.guestTown, towns.ledger(s.guestTown).receive(Resource.WEALTH, s.stake));
        s.stake = 0;
    }

    static Festivals.Session sessionOf(UUID player) {
        for (Festivals.Session s : Festivals.all()) if (s.fighters.contains(player) && !s.rivals.isEmpty() || s.rivals.contains(player)) return s;
        return null;
    }

    static List<ServerPlayer> everyone(MinecraftServer server, Festivals.Session s) {
        List<ServerPlayer> out = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        TownSavedData towns = TownSavedData.get(server);
        towns.get(s.town).ifPresent(t -> ids.addAll(RivalCities.members(server, t)));
        if (s.guestTown != null) towns.get(s.guestTown).ifPresent(t -> ids.addAll(RivalCities.members(server, t)));
        for (UUID id : ids) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && !out.contains(p)) out.add(p);
        }
        return out;
    }

    static String name(MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        return p == null ? "?" : p.getGameProfile().getName();
    }

    static List<UUID> concat(List<UUID> a, List<UUID> b) {
        List<UUID> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    /** For tests: forgets all invitations. */
    public static void forTestsClear() {
        invites.get().clear();
    }

    // ---- commands ---------------------------------------------------------------------------------------------------

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("town").then(Commands.literal("games")
                .then(Commands.literal("invite").then(Commands.argument("stake", IntegerArgumentType.integer(0, InfluenceRules.MAX_STAKE))
                        .then(Commands.argument("town", StringArgumentType.greedyString()).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            Optional<UUID> town = Diplomacy.resolve(p.server, StringArgumentType.getString(c, "town"));
                            if (town.isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return 0; }
                            return invite(p, town.get(), IntegerArgumentType.getInteger(c, "stake")) ? 1 : 0;
                        }))))
                .then(Commands.literal("accept").then(Commands.argument("town", StringArgumentType.greedyString()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<UUID> town = Diplomacy.resolve(p.server, StringArgumentType.getString(c, "town"));
                    if (town.isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return 0; }
                    return accept(p, town.get()) ? 1 : 0;
                })))));
    }
}
