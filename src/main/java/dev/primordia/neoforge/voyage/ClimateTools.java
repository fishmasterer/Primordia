package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The ship's four climate tools at work ({@link Climate.Push}): one use moves a gauge of the planet below, once a day
 * for each team, and shows over the land under the ship. The show is particles and sound alone, so it can't hurt
 * anything or change a block.
 */
public final class ClimateTools {
    private ClimateTools() {}

    /** How far round the ship's shadow a show reaches, and how high above the ground its clouds hang. */
    private static final int REACH = 14, CLOUDS = 18;
    /** Players this near see it. */
    private static final double SEEN = 160;

    /** One tool's work still to be seen. */
    private static final class Show {
        final ServerLevel level;
        final Vec3 ground;
        final Climate.Push push;
        int age;

        Show(ServerLevel level, Vec3 ground, Climate.Push push) {
            this.level = level;
            this.ground = ground;
            this.push = push;
        }

        /** How long it lasts, in ticks: a minute of rain, less of the others. */
        int length() {
            return switch (push) {
                case CLOUD_SEEDER -> 1200;
                case VAPORISER -> 200;
                case EMBER_STRIKE -> 240;
                case FROST_COMET -> 340;
            };
        }
    }

    private static final ServerScoped<List<Show>> shows = ServerScoped.of(ArrayList::new); // memory-only: a restart ends the rain, and the gauge has moved already

    static void register() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e) -> {
            if (!(e.getLevel() instanceof ServerLevel level) || shows.get().isEmpty()) return;
            shows.get().removeIf(s -> {
                if (s.level != level) return false;
                play(s);
                return ++s.age >= s.length();
            });
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> shows.get().removeIf(s -> s.level == e.getLevel()));
    }

    // ---- the push ---------------------------------------------------------------------------------------------

    /** Pushes the planet's gauge for a crew member, if it may be, and says what came of it. */
    static boolean use(ServerPlayer p, ShipEntity ship, Climate.Push push) {
        ServerLevel level = (ServerLevel) ship.level();
        MinecraftServer server = p.server;
        var planet = Planets.entryAt(level);
        if (planet.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.climate_tool.no_planet");
            return false;
        }
        String id = planet.get().getKey();
        Climates.World w = Climates.world(server, id);
        Optional<UUID> town = team(server, p, ship);
        UUID team = town.orElse(p.getUUID());
        long today = WorldClock.day(server);
        Optional<Climate.PushRefusal> no = w.climate.refusal(push, w.lastPush(team, push.gauge()), today, others(server, id, team));
        if (no.isPresent()) {
            String key = switch (no.get()) {
                case TODAY -> push.air ? "voyage.climate_tool.today_air" : "voyage.climate_tool.today_heat";
                case END -> push.air ? "voyage.climate_tool.end_air" : "voyage.climate_tool.end_heat";
                case THEIRS -> push.air ? "voyage.climate_tool.theirs_air" : "voyage.climate_tool.theirs_heat";
            };
            Notify.bar(p, Notify.Tone.NOTE, key, Climates.name(id));
            return false;
        }
        TerraRules.Stage was = w.stage;
        int from = push.air ? w.climate.air() : w.climate.heat();
        w.climate = w.climate.pushed(push);
        int to = push.air ? w.climate.air() : w.climate.heat();
        boolean away = Math.abs(to - Climate.BEST) > Math.abs(from - Climate.BEST);
        String key = away ? push.air ? "voyage.climate_tool.away_air" : "voyage.climate_tool.away_heat" : push.air ? "voyage.climate_tool.moved_air" : "voyage.climate_tool.moved_heat";
        w.pushes.removeIf(x -> x.day() != today);
        w.pushes.add(new Climates.Pushed(team, push.gauge(), today));
        Climates.settle(server, w);
        if (w.stage.ordinal() < was.ordinal()) town.ifPresent(t -> EmpireHails.deed(server, t, EmpireDeeds.WORLD_LOWERED, 1, p));
        // An empire whose post is near takes it as help, or as harm.
        Standing.toolUsed(p, push.tool, ship.blockPosition(), !away);
        for (Entity e : ship.getPassengers())
            if (e instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.NEWS, key, Climates.name(id), to, Climate.BEST);
        BlockPos under = BlockPos.containing(ship.position());
        shows.get().add(new Show(level, new Vec3(ship.getX(), Math.min(ship.getY(), ground(level, under.getX(), under.getZ())), ship.getZ()), push));
        return true;
    }

    /** Whose push it is: the town of whoever pressed, or of the ship's owner for a friend with no town. */
    private static Optional<UUID> team(MinecraftServer server, ServerPlayer p, ShipEntity ship) {
        Optional<Town> own = RivalCities.townOf(server, p.getUUID());
        return own.or(() -> ship.owner() == null ? Optional.empty() : RivalCities.townOf(server, ship.owner())).map(Town::id);
    }

    /** Whether another team lives here whose work this one may not undo. */
    private static boolean others(MinecraftServer server, String planet, UUID team) {
        for (Outpost o : Climates.colonies(server, planet)) {
            if (o.town().equals(team)) continue;
            boolean war = TownWars.switchOn() && TownWars.war(server, team, o.town()).isPresent();
            boolean online = Outposts.town(server, o).map(t -> Climates.anyOnline(server, RivalCities.members(server, t))).orElse(false);
            if (Climate.spares(war, online)) return true;
        }
        return false;
    }

    // ---- the show ---------------------------------------------------------------------------------------------

    private static int ground(ServerLevel level, int x, int z) {
        return level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) : Integer.MAX_VALUE;
    }

    /** A spot of ground within reach, or the middle where the land isn't loaded. */
    private static Vec3 spot(Show s, RandomSource r) {
        double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * REACH, x = s.ground.x + Math.cos(a) * d, z = s.ground.z + Math.sin(a) * d;
        int y = ground(s.level, (int) Math.floor(x), (int) Math.floor(z));
        return new Vec3(x, y == Integer.MAX_VALUE ? s.ground.y : y, z);
    }

    private static void puff(Show s, ParticleOptions what, Vec3 at, int n, double spread, double speed) {
        for (ServerPlayer p : s.level.players())
            if (p.distanceToSqr(at) < SEEN * SEEN) s.level.sendParticles(p, what, true, at.x, at.y, at.z, n, spread, spread / 2, spread, speed);
    }

    private static void sound(Show s, Vec3 at, SoundEvent what, float volume, float pitch) {
        s.level.playSound(null, at.x, at.y, at.z, what, SoundSource.WEATHER, volume, pitch);
    }

    private static void play(Show s) {
        RandomSource r = s.level.getRandom();
        switch (s.push) {
            case CLOUD_SEEDER -> {
                if (s.age % 2 == 0) puff(s, ParticleTypes.CLOUD, spot(s, r).add(0, CLOUDS, 0), 3, 1.5, 0.01);
                if (s.age < 60) return; // the clouds gather first
                for (int i = 0; i < 6; i++) puff(s, ParticleTypes.FALLING_WATER, spot(s, r).add(0, r.nextDouble() * CLOUDS, 0), 1, 0, 0);
                if (s.age % 2 == 0) puff(s, ParticleTypes.RAIN, spot(s, r).add(0, 0.1, 0), 4, 1, 0);
                if (s.age % 30 == 0) sound(s, s.ground, SoundEvents.WEATHER_RAIN, 0.6f, 1);
            }
            case VAPORISER -> {
                if (s.age == 0) sound(s, s.ground, SoundEvents.FIRE_EXTINGUISH, 2, 0.6f);
                puff(s, ParticleTypes.END_ROD, spot(s, r).add(0, r.nextDouble() * CLOUDS, 0), 1, 0.5, 0.03);
                // Fewer clouds as it goes on, and a flame where each one was.
                if (r.nextInt(s.length()) > s.age) puff(s, ParticleTypes.CLOUD, spot(s, r).add(0, CLOUDS, 0), 3, 1.5, 0.05);
                else puff(s, ParticleTypes.SMALL_FLAME, spot(s, r).add(0, CLOUDS, 0), 2, 1, 0.02);
            }
            case EMBER_STRIKE -> embers(s);
            case FROST_COMET -> comet(s, r);
        }
    }

    private static final int EMBERS = 14, EMBER_EVERY = 8, EMBER_FALL = 24, EMBER_HIGH = 40;

    /** A shower of small meteors, one after another. Where each falls follows from its number, so nothing about it is kept. */
    private static void embers(Show s) {
        for (int i = 0; i < EMBERS; i++) {
            int age = s.age - i * EMBER_EVERY;
            if (age < 0) return;
            RandomSource own = RandomSource.create(i * 31L + (long) s.ground.x * 7919 + (long) s.ground.z);
            Vec3 lands = spot(s, own);
            if (age < EMBER_FALL) {
                double left = 1 - age / (double) EMBER_FALL;
                Vec3 at = lands.add(left * 14, left * EMBER_HIGH, left * 6);
                puff(s, ParticleTypes.FLAME, at, 4, 0.15, 0.01);
                puff(s, ParticleTypes.LARGE_SMOKE, at.add(0.5, 1.2, 0.2), 1, 0.1, 0);
            } else if (age == EMBER_FALL) {
                puff(s, ParticleTypes.LAVA, lands, 8, 0.3, 0);
                sound(s, lands, SoundEvents.FIRECHARGE_USE, 1.2f, 0.7f + own.nextFloat() * 0.3f);
            } else if (age % 4 == 0) puff(s, ParticleTypes.SMALL_FLAME, lands.add(0, 0.1, 0), 2, 0.3, 0); // it glows for a while
        }
    }

    private static final int COMET_FALL = 40, COMET_HIGH = 60;

    private static void comet(Show s, RandomSource r) {
        Vec3 breaks = s.ground.add(0, CLOUDS, 0);
        if (s.age < COMET_FALL) {
            double left = 1 - s.age / (double) COMET_FALL;
            Vec3 at = breaks.add(-left * 30, left * COMET_HIGH, left * 10);
            puff(s, ParticleTypes.ITEM_SNOWBALL, at, 10, 0.5, 0.02);
            puff(s, ParticleTypes.SNOWFLAKE, at, 6, 0.4, 0.02);
            puff(s, ParticleTypes.END_ROD, at, 1, 0.2, 0);
        } else if (s.age == COMET_FALL) {
            puff(s, ParticleTypes.EXPLOSION, breaks, 3, 1, 0);
            puff(s, ParticleTypes.SNOWFLAKE, breaks, 120, 2, 0.35);
            sound(s, breaks, SoundEvents.GLASS_BREAK, 3, 0.5f);
        } else for (int i = 0; i < 5; i++) puff(s, ParticleTypes.SNOWFLAKE, spot(s, r).add(0, r.nextDouble() * CLOUDS, 0), 1, 0.3, 0.01);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Forgets today's pushes of a planet, as the next dawn would. */
    public static void forTestsNextDay(MinecraftServer server, String planetId) {
        Climates.world(server, planetId).pushes.clear();
    }

    /** The shows still to be seen on a planet. */
    public static int forTestsShows(ServerLevel level) {
        return (int) shows.get().stream().filter(s -> s.level == level).count();
    }
}
