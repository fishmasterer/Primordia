package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.Kindling;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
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
 * charges. A team is a town, or a player with none.
 */
public final class Kiln {
    private Kiln() {}

    /** The Kiln's saved record, kept in {@code primordia_voyage}. */
    static final class Record {
        /** The name of the town (or player) that first lit it, and the day; empty until then. */
        String litBy = "";
        long litDay = -1;
        /** Charges each team has used. */
        final Map<UUID, Integer> used = new LinkedHashMap<>();
        /** Teams the forge has given its Kindling to. */
        final java.util.Set<UUID> given = new java.util.LinkedHashSet<>();

        CompoundTag write() {
            CompoundTag t = new CompoundTag();
            t.putString("LitBy", litBy);
            t.putLong("LitDay", litDay);
            CompoundTag u = new CompoundTag();
            used.forEach((k, v) -> u.putInt(k.toString(), v));
            t.put("Used", u);
            ListTag g = new ListTag();
            for (UUID x : given) g.add(StringTag.valueOf(x.toString()));
            t.put("Given", g);
            return t;
        }

        void read(CompoundTag t) {
            litBy = t.getString("LitBy");
            litDay = t.contains("LitDay") ? t.getLong("LitDay") : -1;
            CompoundTag u = t.getCompound("Used");
            for (String k : u.getAllKeys()) used.put(UUID.fromString(k), u.getInt(k));
            for (Tag x : t.getList("Given", Tag.TAG_STRING)) given.add(UUID.fromString(x.getAsString()));
        }
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e) -> {
            if (!(e.getLevel() instanceof ServerLevel level) || waves.get().isEmpty()) return;
            waves.get().removeIf(w -> w.level == level && w.play());
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> waves.get().removeIf(w -> w.level == e.getLevel()));
    }

    /** A player's team: their town, or themselves. */
    static UUID team(MinecraftServer server, UUID player) {
        return RivalCities.townOf(server, player).map(Town::id).orElse(player);
    }

    private static String teamName(ServerPlayer p) {
        return Voyage.town(p).map(Town::name).orElse(p.getName().getString());
    }

    /** Charges a player's team has left. */
    public static int left(ServerPlayer p) {
        return Kindling.left(Voyage.Data.get(p.server).kiln.used.getOrDefault(team(p.server, p.getUUID()), 0));
    }

    /** Who first lit the Kiln and on what day, for the galaxy map; empty until someone has. */
    static Optional<String> litBy(MinecraftServer server) {
        Record r = Voyage.Data.get(server).kiln;
        return r.litBy.isEmpty() ? Optional.empty() : Optional.of(r.litBy + "|" + r.litDay);
    }

    // ---- the forge speaks --------------------------------------------------------------------------------------

    /**
     * The hearth has just been rekindled by this player. The first lighting on the server is written down for the map;
     * the first of their team is given the Kindling (every member may fit it); and the forge speaks.
     */
    static void rekindled(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Record r = d.kiln;
        if (r.litBy.isEmpty()) {
            r.litBy = teamName(p);
            r.litDay = WorldClock.day(p.server);
        }
        UUID team = team(p.server, p.getUUID());
        if (r.given.add(team)) {
            List<UUID> members = new ArrayList<>(Voyage.town(p).map(t -> RivalCities.members(p.server, t)).orElse(List.of()));
            if (!members.contains(p.getUUID())) members.add(p.getUUID());
            for (UUID m : members) d.addDrive(m, Kindling.FIND);
            Notify.chat(p, Notify.Tone.NEWS, "voyage.kindling.given", Kindling.CHARGES);
        }
        d.setDirty();
        speak(p);
    }

    /** What the forge says to this player now. */
    static List<Kindling.Line> speech(ServerPlayer p) {
        Philosophy philosophy = Deeds.philosophy(p).orElse(Philosophy.WANDERER);
        int worlds = Deeds.count(p, dev.primordia.api.event.DeedEvent.WORLD_LIVING);
        Kindling.Gloam gloam = Kindling.Gloam.NEITHER;
        var core = Empires.core();
        Optional<Town> town = Voyage.town(p);
        if (core.isPresent() && town.isPresent() && Empires.relation(p.server, town.get().id(), core.get().getKey()).stance() != Stance.WAR)
            gloam = Kindling.Gloam.PEACE;
        else if (Deeds.count(p, dev.primordia.api.event.DeedEvent.GLOAM_BEATEN) > 0) gloam = Kindling.Gloam.BROKE;
        return Kindling.speech(teamName(p), philosophy, worlds, gloam, List.of());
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
        UUID team = team(server, p.getUUID());
        Record r = Voyage.Data.get(server).kiln;
        int used = r.used.getOrDefault(team, 0);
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
        r.used.put(team, used + 1);
        Voyage.Data.get(server).setDirty();
        Optional<UUID> town = RivalCities.townOf(server, p.getUUID()).map(Town::id);
        town.ifPresent(t -> EmpireHails.deed(server, t, EmpireDeeds.WORLD_RAISED));
        for (Entity e : ship.getPassengers())
            if (e instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.NEWS, "voyage.kindling.raised", Climates.name(id), Kindling.left(used + 1));
        waves.get().add(new Wave(level, ship.position()));
        level.playSound(null, ship.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 3, 0.6f);
        return true;
    }

    /** The green wave: a ring of growth running out from under the ship, seen from orbit. Particles only. */
    private static final class Wave {
        static final int LENGTH = 160, REACH = 96;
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
                        level.sendParticles(p, ParticleTypes.HAPPY_VILLAGER, true, x, y + 0.5, z, 2, 0.6, 0.3, 0.6, 0);
                        if (i % 4 == 0) level.sendParticles(p, ParticleTypes.COMPOSTER, true, x, y + 1.5, z, 1, 0.4, 0.6, 0.4, 0);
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
        Voyage.Data.get(p.server).kiln.used.merge(team(p.server, p.getUUID()), n, Integer::sum);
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
        d.kiln.used.clear();
        d.kiln.given.clear();
        d.setDirty();
    }
}
