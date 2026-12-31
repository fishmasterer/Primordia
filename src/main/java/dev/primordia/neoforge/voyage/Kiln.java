package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.Kindling;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What waits at the Kiln ({@link Kindling}): the forge's voice, heard the first time a team rekindles it and again at
 * the hearth whenever they like, and the Kindling, a belt tool that raises a planet to Living with one of a team's 42
 * charges. Five of the Gloam's worlds woken end the stage. A team is a town, or a player with none.
 */
public final class Kiln {
    private Kiln() {}

    /** The Kiln's saved record, kept in {@code primordia_voyage}. */
    static final class Record {
        /** The name of the town (or player) that first lit it, and the day; empty and -1 until then. */
        String litBy = "";
        long litDay = -1;
        /** The towns that lit it: the Gloam let each of them pass ({@link PlanetLife#kilnLit}). */
        final java.util.Set<UUID> lit = new java.util.LinkedHashSet<>();
        /** Read from a save where one lighting was everyone's: every town there is keeps its free passage ({@link #settle}). */
        boolean everyTown;
        /** Who draws on which of the Kindling's charges. */
        final Kindling.Pools pools = new Kindling.Pools();
        /** The worlds of the Gloam's space each town, or player with none, has woken. One that slips afterwards stays. */
        final Map<UUID, java.util.Set<String>> woken = new LinkedHashMap<>();

        CompoundTag write() {
            CompoundTag t = new CompoundTag();
            t.putString("LitBy", litBy);
            t.putLong("LitDay", litDay);
            ListTag towns = new ListTag();
            for (UUID town : lit) towns.add(StringTag.valueOf(town.toString()));
            t.put("Lit", towns);
            t.putBoolean("EveryTown", everyTown);
            t.put("Players", ids(pools.ofPlayer));
            t.put("Towns", ids(pools.ofTown));
            CompoundTag u = new CompoundTag();
            pools.used.forEach((k, v) -> u.putInt(k.toString(), v));
            t.put("Used", u);
            CompoundTag w = new CompoundTag();
            woken.forEach((team, worlds) -> {
                ListTag l = new ListTag();
                for (String id : worlds) l.add(StringTag.valueOf(id));
                w.put(team.toString(), l);
            });
            t.put("Woken", w);
            return t;
        }

        private static CompoundTag ids(Map<UUID, UUID> m) {
            CompoundTag t = new CompoundTag();
            m.forEach((k, v) -> t.putString(k.toString(), v.toString()));
            return t;
        }

        private static void ids(CompoundTag t, Map<UUID, UUID> into) {
            for (String k : t.getAllKeys()) into.put(UUID.fromString(k), UUID.fromString(t.getString(k)));
        }

        void read(CompoundTag t) {
            litBy = t.getString("LitBy");
            litDay = t.contains("LitDay") ? t.getLong("LitDay") : -1;
            for (Tag x : t.getList("Lit", Tag.TAG_STRING)) lit.add(UUID.fromString(x.getAsString()));
            everyTown = t.getBoolean("EveryTown");
            ids(t.getCompound("Players"), pools.ofPlayer);
            ids(t.getCompound("Towns"), pools.ofTown);
            CompoundTag u = t.getCompound("Used");
            for (String k : u.getAllKeys()) pools.used.put(UUID.fromString(k), u.getInt(k));
            CompoundTag w = t.getCompound("Woken");
            for (String k : w.getAllKeys())
                for (Tag x : w.getList(k, Tag.TAG_STRING)) woken.computeIfAbsent(UUID.fromString(k), y -> new java.util.LinkedHashSet<>()).add(x.getAsString());
        }
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e) -> {
            if (!(e.getLevel() instanceof ServerLevel level) || waves.get().isEmpty()) return;
            waves.get().removeIf(w -> w.level == level && w.play());
        });
        WorldClock.everyPlayer(100, Kiln::look);
        // Before anyone can join and found a town that wasn't there.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> settle(e.getServer()));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> waves.get().removeIf(w -> w.level == e.getLevel()));
    }

    // ---- whose it is -------------------------------------------------------------------------------------------

    /**
     * In a world where the Kiln was lit while that was the whole server's, every town there is now keeps its free passage;
     * those founded later light it for themselves. Done once: the towns are in another file, so the save step only marks it.
     */
    static void settle(MinecraftServer server) {
        Voyage.Data d = Voyage.Data.get(server);
        if (!d.kiln.everyTown) return;
        for (Town t : dev.primordia.neoforge.civ.TownSavedData.get(server).all()) d.kiln.lit.add(t.id());
        d.kiln.everyTown = false;
        d.setDirty();
    }

    /** Whether the Gloam let this town pass: it lit the Kiln. */
    static boolean passes(MinecraftServer server, UUID town) {
        settle(server);
        return Voyage.Data.get(server).kiln.lit.contains(town);
    }

    /** The Kiln is lit for this player's town, which draws on their Kindling if it has none. True if a new Kindling was made. */
    static boolean lit(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<UUID> town = townId(p.server, p.getUUID());
        settle(p.server);
        town.ifPresent(d.kiln.lit::add);
        d.setDirty();
        return d.kiln.pools.light(p.getUUID(), town, UUID.randomUUID());
    }

    private static Optional<UUID> townId(MinecraftServer server, UUID player) {
        return RivalCities.townOf(server, player).map(Town::id);
    }

    /** The pool of charges a player draws on, adopting their town's if they have none of their own. */
    static Optional<UUID> pool(MinecraftServer server, UUID player) {
        Kindling.Pools pools = Voyage.Data.get(server).kiln.pools;
        Optional<UUID> town = townId(server, player);
        town.ifPresent(t -> {
            if (!pools.ofPlayer.containsKey(player) && pools.ofTown.containsKey(t)) {
                pools.joined(player, t);
                Voyage.Data.get(server).setDirty();
            }
        });
        return pools.of(player, town);
    }

    /** Whether a player may fit the Kindling: they, or their town, draw on a pool. */
    static boolean holds(MinecraftServer server, UUID player) {
        return pool(server, player).isPresent();
    }

    private static String teamName(ServerPlayer p) {
        return Voyage.town(p).map(Town::name).orElse(p.getName().getString());
    }

    /** Charges a player has left to draw on: none if they hold no pool. */
    public static int left(ServerPlayer p) {
        return pool(p.server, p.getUUID()).map(x -> Kindling.left(Voyage.Data.get(p.server).kiln.pools.used(x))).orElse(0);
    }

    /** Who first lit the Kiln and on what day, for the galaxy map; empty until someone has. */
    static Optional<String> litBy(MinecraftServer server) {
        Record r = Voyage.Data.get(server).kiln;
        return r.litBy.isEmpty() ? Optional.empty() : Optional.of(r.litBy + "|" + r.litDay);
    }

    // ---- the last goal: five of the Gloam's worlds ---------------------------------------------------------------

    /** Whose worlds a player's count toward: their town's, or their own with none. */
    private static UUID team(ServerPlayer p) {
        return townId(p.server, p.getUUID()).orElse(p.getUUID());
    }

    /** Whether a town, or a player with none, holds the Kindling: it lit the hearth itself. Free passage alone, kept from an older world, isn't that. */
    static boolean kindled(MinecraftServer server, UUID team) {
        Kindling.Pools pools = Voyage.Data.get(server).kiln.pools;
        return pools.ofTown.containsKey(team) || pools.ofPlayer.containsKey(team);
    }

    static boolean kindled(ServerPlayer p) {
        return kindled(p.server, team(p));
    }

    /** How many of the Gloam's worlds a town, or a player with none, has woken. */
    static int woken(MinecraftServer server, UUID team) {
        return Voyage.Data.get(server).kiln.woken.getOrDefault(team, java.util.Set.of()).size();
    }

    /** For the board on the map, once a player's town holds the Kindling: the worlds it has {@code Woken} in the Gloam's space, in order, and the charges {@code Left}. */
    static void chart(ServerPlayer p, CompoundTag t) {
        UUID team = team(p);
        if (!kindled(p.server, team)) return;
        ListTag all = new ListTag();
        for (String id : Voyage.Data.get(p.server).kiln.woken.getOrDefault(team, java.util.Set.of())) {
            CompoundTag one = new CompoundTag();
            one.putString("Planet", id);
            one.putString("Name", Climates.name(id));
            Sicknesses.star(p.server, id).ifPresent(s -> one.putInt("Star", s.address()));
            all.add(one);
        }
        t.put("Woken", all);
        t.putInt("Left", left(p));
    }

    private static List<UUID> members(MinecraftServer server, UUID team) {
        return dev.primordia.neoforge.civ.TownSavedData.get(server).get(team).map(t -> RivalCities.members(server, t)).orElse(List.of(team));
    }

    /** Whether the charges its members who are here can still draw on are too few for the worlds left ({@link Kindling#livingCount}). */
    static boolean livingCount(MinecraftServer server, UUID team) {
        int woken = woken(server, team);
        if (woken >= Kindling.WAKE) return false;
        java.util.Set<UUID> pools = new java.util.HashSet<>();
        // Someone who is away may hold a pool of their own from another town: nobody waits for them.
        for (UUID m : members(server, team)) if (server.getPlayerList().getPlayer(m) != null) pool(server, m).ifPresent(pools::add);
        return Kindling.livingCount(woken, pools.stream().mapToInt(x -> Kindling.left(Voyage.Data.get(server).kiln.pools.used(x))).sum());
    }

    /** Whether a planet circles a star in the Gloam's space. The Kiln itself is no world to wake. */
    private static boolean gloams(MinecraftServer server, String planet) {
        return Planets.get(planet).map(x -> x.ring() != 0).orElse(true) && Sicknesses.star(server, planet).filter(Galaxies.galaxy(server)::gloam).isPresent();
    }

    /** Writes down a world a team has woken in the Gloam's space, and tells them how many that makes. True if it is one more. */
    private static boolean woke(MinecraftServer server, UUID team, String planet) {
        if (!gloams(server, planet) || !Voyage.Data.get(server).kiln.woken.computeIfAbsent(team, k -> new java.util.LinkedHashSet<>()).add(planet)) return false;
        Voyage.Data.get(server).setDirty();
        int n = woken(server, team);
        if (n <= Kindling.WAKE) Notify.newsAll(server, members(server, team), Notify.Tone.NEWS, "voyage.kindling.gloam", Climates.name(planet), n, Kindling.WAKE);
        return true;
    }

    /** Counts the Living worlds for a team too short of charges, and ends the stage for a player whose team has its five. */
    static void look(ServerPlayer p) { look(p, false); }

    /** @param sees whether they are about to see the last of the five wake, so that nothing else needs to tell them */
    private static void look(ServerPlayer p, boolean sees) {
        UUID team = team(p);
        if (!kindled(p.server, team)) return;
        if (livingCount(p.server, team))
            for (String id : List.copyOf(Voyage.Data.get(p.server).climates.keySet()))
                if (woken(p.server, team) < Kindling.WAKE && Climates.stage(p.server, id) == TerraRules.Stage.LIVING) woke(p.server, team, id);
        finish(p, team, sees);
    }

    /** The stage is finished, once for each player who has come to it, whenever they are next here. */
    private static void finish(ServerPlayer p, UUID team, boolean sees) {
        if (woken(p.server, team) < Kindling.WAKE || Stages.progress(p).completed().contains(Stage.VOYAGE) || !Stages.furthest(p).equals(Stage.VOYAGE)) return;
        Stages.markCompleted(p, Stage.VOYAGE);
        if (!sees) VoyageMoments.fiveWoken(p, team);
        Notify.event(p, "voyage", "voyage.kindling.five");
    }

    // ---- the forge speaks --------------------------------------------------------------------------------------

    /**
     * The hearth has just been rekindled by this player. The first lighting on the server is written down for the map; their
     * town is let past the Gloam;
     * and the first of their team is given the Kindling (every member may fit it). The forge speaks next ({@link #speak}).
     */
    static void rekindled(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Record r = d.kiln;
        if (r.litBy.isEmpty()) {
            r.litBy = teamName(p);
            r.litDay = WorldClock.day(p.server);
        }
        if (lit(p)) Notify.chat(p, Notify.Tone.NEWS, "voyage.kindling.given", Kindling.CHARGES);
        d.setDirty();
        hand(p);
    }

    /** Someone who lit it before lights it for the town they are in now. They have their Kindling already, but for one who lit it before there was any. */
    static void relit(ServerPlayer p) {
        if (!lit(p)) return;
        Notify.chat(p, Notify.Tone.NEWS, "voyage.kindling.given", Kindling.CHARGES);
        hand(p);
    }

    /** As Spore hands over its Staff of Life: the Kindling is on the pilot's own ship when they get back to it, if it stands on this planet with room on its belt. */
    private static void hand(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        var rec = d.ship(p.getUUID()).orElse(null);
        ShipEntity body = Jumps.body(p).filter(s -> s.level() == p.level()).orElse(null);
        if (rec == null || body == null || rec.design().belt().contains(dev.primordia.core.voyage.ShipPart.KINDLING)) return;
        var with = rec.design().with(dev.primordia.core.voyage.ShipPart.KINDLING);
        if (!with.belt().contains(dev.primordia.core.voyage.ShipPart.KINDLING) || with.belt().size() > rec.stats().belt()) {
            Notify.chat(p, Notify.Tone.HINT, "voyage.kindling.full");
            return;
        }
        // Nobody paid for it, so the ship owes what it is made of, and taking it off gives nothing back.
        java.util.Map<String, Integer> owed = new java.util.LinkedHashMap<>(rec.owed());
        dev.primordia.core.voyage.ShipPart.KINDLING.cost.forEach((k, n) -> owed.merge(k, n, Integer::sum));
        d.putShip(rec.withDesign(with).withOwed(owed));
        body.refit(with);
        Notify.chat(p, Notify.Tone.NEWS, "voyage.kindling.fitted");
    }

    /** Whether a player's town has its peace with the Gloam. They start at war with everyone they meet: met, and not at war, is a peace made or an alliance. */
    static boolean peace(ServerPlayer p) {
        var core = Empires.core();
        Optional<Town> town = Voyage.town(p);
        return core.isPresent() && town.isPresent() && dev.primordia.neoforge.faction.Relations.ledger(p.server).known(
                dev.primordia.core.faction.Side.town(town.get().id()), dev.primordia.core.voyage.Empire.side(core.get().getKey()))
                && Empires.relation(p.server, town.get().id(), core.get().getKey()).stance() != Stance.WAR;
    }

    /** What the forge says to this player now. */
    static List<Kindling.Line> speech(ServerPlayer p) {
        Philosophy philosophy = Deeds.philosophy(p).orElse(Philosophy.WANDERER);
        int worlds = Deeds.count(p, dev.primordia.api.event.DeedEvent.WORLD_LIVING);
        Kindling.Gloam gloam = Kindling.Gloam.NEITHER;
        if (peace(p)) gloam = Kindling.Gloam.PEACE;
        else if (Deeds.count(p, dev.primordia.api.event.DeedEvent.GLOAM_BEATEN) > 0) gloam = Kindling.Gloam.BROKE;
        return Kindling.speech(teamName(p), philosophy, worlds, gloam, RelicHunt.kilnLines(p));
    }

    /** Opens the forge's scene for this player. */
    static void speak(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        ListTag lines = new ListTag();
        for (Kindling.Line l : speech(p)) {
            CompoundTag x = new CompoundTag();
            x.putString("Key", l.key());
            ListTag args = new ListTag();
            for (String a : l.args()) args.add(StringTag.valueOf(a));
            x.put("Args", args);
            lines.add(x);
        }
        t.put("Lines", lines);
        t.putInt("Left", left(p));
        heard.get().merge(p.getUUID(), 1, Integer::sum);
        Net.send(p, new VoyagePayloads.KilnScene(t));
    }

    private static final ServerScoped<Map<UUID, Integer>> heard = ServerScoped.perPlayer(LinkedHashMap::new); // memory-only: for tests, the scenes sent

    // ---- the Kindling ------------------------------------------------------------------------------------------

    /** Uses one charge over the planet below the ship, if it may be, and says what came of it. */
    static boolean use(ServerPlayer p, ShipEntity ship) {
        ServerLevel level = (ServerLevel) ship.level();
        MinecraftServer server = p.server;
        Record r = Voyage.Data.get(server).kiln;
        Optional<UUID> pool = pool(server, p.getUUID());
        if (pool.isEmpty()) { // fitted by a teammate who holds one: it answers only someone with charges of their own
            Notify.bar(p, Notify.Tone.NOTE, "voyage.kindling.no.none");
            return false;
        }
        int used = r.pools.used(pool.get());
        var planet = Planets.entryAt(level);
        String id = planet.map(Map.Entry::getKey).orElse("");
        boolean story = planet.map(e -> e.getValue().ring() == 0).orElse(false);
        TerraRules.Stage stage = planet.isPresent() ? Climates.stage(server, id) : TerraRules.Stage.BARREN;
        Optional<Kindling.Refusal> no = Kindling.refusal(used, planet.isPresent(), story, stage);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.kindling.no." + no.get().name().toLowerCase(java.util.Locale.ROOT), Climates.name(id));
            return false;
        }
        Climates.World w = Climates.world(server, id);
        w.climate = Kindling.raised(w.climate);
        Climates.settle(server, w);
        r.pools.spend(pool.get());
        Voyage.Data.get(server).setDirty();
        Optional<UUID> town = RivalCities.townOf(server, p.getUUID()).map(Town::id);
        town.ifPresent(t -> EmpireHails.deed(server, t, EmpireDeeds.WORLD_RAISED));
        for (Entity e : ship.getPassengers())
            if (e instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.NEWS, "voyage.kindling.raised", Climates.name(id), Kindling.left(used + 1));
        UUID team = team(p);
        boolean more = woke(server, team, id);
        List<ServerPlayer> on = members(server, team).stream().map(server.getPlayerList()::getPlayer).filter(java.util.Objects::nonNull).toList();
        List<ServerPlayer> there = !more ? List.of() : on.stream().filter(m -> m == p || m.isAlive() && !m.isSpectator() && m.level() == level && m.distanceTo(p) < VoyageMoments.NEAR).toList();
        for (ServerPlayer m : on) look(m, there.contains(m));
        VoyageMoments.woken(p, team, List.copyOf(r.woken.getOrDefault(team, java.util.Set.of())), there);
        waves.get().removeIf(x -> x.level == level); // one wave a planet at a time
        waves.get().add(new Wave(level, ship.position()));
        level.playSound(null, ship.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 3, 0.6f);
        return true;
    }

    /** The wave: a white ring running out from under the ship, seen from orbit, white being life. The green is what grows behind it. Particles only. */
    private static final class Wave {
        static final int LENGTH = 160, REACH = 96;
        static final net.minecraft.core.particles.DustParticleOptions WHITE = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1, 0.98f, 0.9f), 2);
        final ServerLevel level;
        final Vec3 from;
        int age;

        Wave(ServerLevel level, Vec3 from) {
            this.level = level;
            this.from = from;
        }

        /** Plays a tick; true when it is over. */
        boolean play() {
            double radius = REACH * (age / (double) LENGTH);
            int n = 16 + (int) radius;
            for (int i = 0; i < n; i++) {
                double a = i * Math.PI * 2 / n + age * 0.01;
                double x = from.x + Math.cos(a) * radius, z = from.z + Math.sin(a) * radius;
                int y = level.hasChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)
                        ? level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z)) : (int) from.y - 20;
                for (ServerPlayer p : level.players())
                    if (p.distanceToSqr(x, y, z) < 256 * 256) {
                        level.sendParticles(p, WHITE, true, x, y + 0.5, z, 2, 0.6, 0.3, 0.6, 0);
                        if (i % 4 == 0) level.sendParticles(p, ParticleTypes.END_ROD, true, x, y + 1.5, z, 1, 0.4, 0.6, 0.4, 0);
                    }
            }
            return ++age >= LENGTH;
        }
    }

    private static final ServerScoped<List<Wave>> waves = ServerScoped.of(ArrayList::new); // memory-only: a restart ends the show, and the planet is raised already

    // ---- for tests --------------------------------------------------------------------------------------------

    public static int forTestsLeft(ServerPlayer p) {
        return left(p);
    }

    public static void forTestsUse(ServerPlayer p, int n) {
        for (int i = 0; i < n; i++) Voyage.Data.get(p.server).kiln.pools.spend(pool(p.server, p.getUUID()).orElseThrow());
    }

    /** Gives a player a pool as if they had lit the hearth. */
    public static void forTestsLight(ServerPlayer p) {
        Voyage.Data.get(p.server).kiln.pools.light(p.getUUID(), townId(p.server, p.getUUID()), UUID.randomUUID());
    }

    /** The record as it is saved, read back: its towns and whether every town is still to be written down. */
    public static CompoundTag forTestsSaved(MinecraftServer server) {
        return Voyage.Data.get(server).kiln.write();
    }

    /** The record once the whole save has been written and read again. */
    public static CompoundTag forTestsReloaded(MinecraftServer server) {
        return Voyage.forTestsReload(server).kiln.write();
    }

    /** As in a world opened from before lighting was each town's own. */
    public static void forTestsOldWorld(MinecraftServer server) {
        Voyage.Data.get(server).kiln.everyTown = true;
        settle(server);
    }

    public static void forTestsLook(ServerPlayer p) {
        look(p);
    }

    public static int forTestsWoken(ServerPlayer p) {
        return woken(p.server, team(p));
    }

    public static void forTestsHand(ServerPlayer p) {
        hand(p);
    }

    public static int forTestsHeard(ServerPlayer p) {
        return heard.get().getOrDefault(p.getUUID(), 0);
    }

    public static int forTestsWaves(ServerLevel level) {
        return (int) waves.get().stream().filter(w -> w.level == level).count();
    }

    public static List<Kindling.Line> forTestsSpeech(ServerPlayer p) {
        return speech(p);
    }

    public static Optional<String> forTestsLitBy(MinecraftServer server) {
        return litBy(server);
    }

    /** Forgets everything about the Kiln, as a fresh world. */
    public static void forTestsForget(MinecraftServer server) {
        Voyage.Data d = Voyage.Data.get(server);
        d.kiln.litBy = "";
        d.kiln.litDay = -1;
        d.kiln.lit.clear();
        d.kiln.everyTown = false;
        d.kiln.pools.ofPlayer.clear();
        d.kiln.pools.ofTown.clear();
        d.kiln.pools.used.clear();
        d.kiln.woken.clear();
        d.setDirty();
    }
}
