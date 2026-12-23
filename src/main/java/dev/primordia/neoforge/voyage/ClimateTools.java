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

import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.SideEffect;
import dev.primordia.core.voyage.WaterRules;
import dev.primordia.neoforge.faction.Relations;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The ship's six climate tools at work ({@link Climate.Push}): one use moves a gauge of the planet below, once a day
 * for each team, and shows over the land under the ship. The show is particles and sound alone, so it can't hurt
 * anything or change a block. Fighting leaves its marks through here too ({@link #mark}).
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
                case RAIN_BRINGER -> 900;
                case DRY_WIND -> 300;
            };
        }
    }

    private static final ServerScoped<List<Show>> shows = ServerScoped.of(ArrayList::new); // memory-only: a restart ends the rain, and the gauge has moved already

    static void register() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e) -> {
            if (!(e.getLevel() instanceof ServerLevel level)) return;
            if (level.getGameTime() % 10 == 0) wet(level);
            if (shows.get().isEmpty()) return;
            shows.get().removeIf(s -> {
                if (s.level != level) return false;
                play(s);
                return ++s.age >= s.length();
            });
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> shows.get().removeIf(s -> s.level == e.getLevel()));
    }

    /** The lines a push says, by gauge: written out so that each is found by its key. */
    private static final List<String> MOVED = List.of("voyage.climate_tool.moved_air", "voyage.climate_tool.moved_heat", "voyage.climate_tool.moved_water"),
            AWAY = List.of("voyage.climate_tool.away_air", "voyage.climate_tool.away_heat", "voyage.climate_tool.away_water");
    private static final Map<Climate.PushRefusal, List<String>> REFUSED = Map.of(
            Climate.PushRefusal.TODAY, List.of("voyage.climate_tool.today_air", "voyage.climate_tool.today_heat", "voyage.climate_tool.today_water"),
            Climate.PushRefusal.END, List.of("voyage.climate_tool.end_air", "voyage.climate_tool.end_heat", "voyage.climate_tool.end_water"),
            Climate.PushRefusal.THEIRS, List.of("voyage.climate_tool.theirs_air", "voyage.climate_tool.theirs_heat", "voyage.climate_tool.theirs_water"));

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
        Optional<Climate.PushRefusal> no = w.climate.refusal(push, w.lastPush(team, push.gauge.id), today, others(server, id, team), shared(server, id, team));
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, REFUSED.get(no.get()).get(push.gauge.ordinal()), Climates.name(id));
            return false;
        }
        TerraRules.Stage was = w.stage;
        int from = w.climate.gauge(push.gauge);
        w.climate = w.climate.pushed(push);
        int to = w.climate.gauge(push.gauge);
        boolean away = Math.abs(to - Climate.BEST) > Math.abs(from - Climate.BEST);
        String key = (away ? AWAY : MOVED).get(push.gauge.ordinal());
        w.pushes.removeIf(x -> x.day() != today);
        w.pushes.add(new Climates.Pushed(team, push.gauge.id, today));
        Climates.settle(server, w);
        if (w.stage.ordinal() < was.ordinal()) town.ifPresent(t -> EmpireHails.deed(server, t, EmpireDeeds.WORLD_LOWERED, 1, p));
        // The tool's own mark, by what lies under the ship.
        mark(p, ship, level, push.tool.sideEffect(), under(level, ship.blockPosition()));
        if (to > WaterRules.FLOOD && from <= WaterRules.FLOOD && push.gauge == Climate.Gauge.WATER) town.ifPresent(t -> floods(server, t, id, p));
        // An empire whose post is near takes it as help, or as harm.
        Standing.toolUsed(p, push.tool, ship.blockPosition(), !away);
        dev.primordia.neoforge.voyage.people.CityVisits.climateTool(p, ship, !away);
        for (Entity e : ship.getPassengers())
            if (e instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.NEWS, key, Climates.name(id), to, Climate.BEST);
        BlockPos under = BlockPos.containing(ship.position());
        shows.get().add(new Show(level, new Vec3(ship.getX(), Math.min(ship.getY(), ground(level, under.getX(), under.getZ())), ship.getZ()), push));
        return true;
    }

    /** The empire holding this planet's star, if one does, has its city flooded. */
    private static void floods(MinecraftServer server, UUID town, String planet, ServerPlayer p) {
        EmpireRealms.starOf(server, planet).map(star -> EmpireRealms.land(server).get(star.address())).filter(holder -> !holder.startsWith(EmpireLand.TOWN))
                .filter(holder -> Relations.ledger(server).known(Side.town(town), Empire.side(holder)))
                .ifPresent(holder -> Standing.feel(server, town, holder, EmpireDeeds.CITY_FLOODED, 1, p));
    }

    // ---- the marks tools and fighting leave -------------------------------------------------------------------

    /**
     * A tool of a crew member's hit something over a planet, and leaves its mark on the climate ({@link SideEffect}).
     * Only players' doings count: a fight between empires with nobody there changes nothing.
     *
     * @param ship theirs, or null
     */
    static void mark(ServerPlayer p, @Nullable ShipEntity ship, ServerLevel level, SideEffect of, SideEffect.Hit hit) {
        SideEffect.Change by = of.on(hit);
        if (by.isNone()) return;
        var planet = Planets.entryAt(level);
        if (planet.isEmpty()) return;
        String id = planet.get().getKey();
        UUID team = team(p.server, p, ship).orElse(p.getUUID());
        Climates.World w = Climates.world(p.server, id);
        if (w.marks.add(team, by, w.climate, others(p.server, id, team), shared(p.server, id, team))) Voyage.Data.get(p.server).setDirty();
    }

    /** What a line through the air ends in: ground, a sea, or nothing. */
    static SideEffect.Hit struck(Level level, Vec3 from, Vec3 to, Entity by) {
        HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, by));
        return hit instanceof BlockHitResult b && b.getType() != HitResult.Type.MISS ? of(level, b.getBlockPos()) : SideEffect.Hit.SKY;
    }

    private static SideEffect.Hit of(Level level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return !s.getFluidState().isEmpty() || s.is(BlockTags.ICE) ? SideEffect.Hit.SEA : SideEffect.Hit.GROUND;
    }

    /** What lies straight down from a place. */
    static SideEffect.Hit under(ServerLevel level, BlockPos at) {
        int y = ground(level, at.getX(), at.getZ());
        return y == Integer.MAX_VALUE ? SideEffect.Hit.GROUND : of(level, new BlockPos(at.getX(), y - 1, at.getZ()));
    }

    /** A ship came down over a planet, by this player's doing: on what it fell, or in the air if it was high. */
    static void wrecked(ServerPlayer by, ServerLevel level, BlockPos at) {
        int y = ground(level, at.getX(), at.getZ());
        mark(by, null, level, SideEffect.WRECK, y != Integer.MAX_VALUE && at.getY() - y > 12 ? SideEffect.Hit.SKY : under(level, at));
    }

    /** Whose push it is: the town of whoever pressed, or of the ship's owner for a friend with no town. */
    private static Optional<UUID> team(MinecraftServer server, ServerPlayer p, @Nullable ShipEntity ship) {
        Optional<Town> own = RivalCities.townOf(server, p.getUUID());
        return own.or(() -> ship == null || ship.owner() == null ? Optional.empty() : RivalCities.townOf(server, ship.owner())).map(Town::id);
    }

    /** Whether another team lives here at all: one town's doings never flood another's, not even in a war. */
    private static boolean shared(MinecraftServer server, String planet, UUID team) {
        return Climates.colonies(server, planet).stream().anyMatch(o -> !o.town().equals(team));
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
            case RAIN_BRINGER -> {
                if (s.age % 2 == 0) puff(s, ParticleTypes.LARGE_SMOKE, spot(s, r).add(0, CLOUDS, 0), 2, 1.5, 0.01); // darker than the seeder's
                if (s.age == 40) sound(s, s.ground, SoundEvents.LIGHTNING_BOLT_THUNDER, 2, 0.8f);
                if (s.age < 40) return;
                for (int i = 0; i < 12; i++) puff(s, ParticleTypes.FALLING_WATER, spot(s, r).add(0, r.nextDouble() * CLOUDS, 0), 1, 0, 0);
                puff(s, ParticleTypes.SPLASH, spot(s, r).add(0, 0.1, 0), 8, 1, 0.1);
                if (s.age % 20 == 0) sound(s, s.ground, SoundEvents.WEATHER_RAIN, 1, 0.8f);
            }
            case DRY_WIND -> {
                if (s.age % 40 == 0) sound(s, s.ground, SoundEvents.ELYTRA_FLYING, 0.5f, 0.7f);
                // Sand and dust off the ground, all blown one way.
                for (int i = 0; i < 6; i++) {
                    Vec3 at = spot(s, r).add(0, r.nextDouble() * 4, 0);
                    for (ServerPlayer p : s.level.players())
                        if (p.distanceToSqr(at) < SEEN * SEEN) s.level.sendParticles(p, i == 0 ? ParticleTypes.CLOUD : DUST, true, at.x, at.y, at.z, 0, 1, 0.08, 0.35, 0.5);
                }
            }
        }
    }

    private static final ParticleOptions DUST = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.SAND.defaultBlockState());

    /** A flooded colony looks it: water in its streets and running off its roofs, for whoever is there. */
    private static void wet(ServerLevel level) {
        if (level.players().isEmpty()) return;
        Planets.entryAt(level).ifPresent(planet -> {
            for (Outpost o : Climates.colonies(level.getServer(), planet.getKey())) {
                if (!level.isLoaded(Outposts.pos(o)) || !Climates.flooded(level.getServer(), o)) continue;
                RandomSource r = level.getRandom();
                for (int i = 0; i < 12; i++) {
                    int x = o.x() + r.nextInt(49) - 24, z = o.z() + r.nextInt(49) - 24, y = ground(level, x, z);
                    if (y == Integer.MAX_VALUE) continue;
                    level.sendParticles(ParticleTypes.SPLASH, x + 0.5, y + 0.1, z + 0.5, 6, 0.6, 0, 0.6, 0.1);
                    if (y > o.y() + 2) level.sendParticles(ParticleTypes.FALLING_WATER, x + 0.5, y - 0.2, z + 0.5, 2, 0.5, 0, 0.5, 0);
                }
            }
        });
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

    /** Lands this many hits of a tool on something of this kind, for a crew member over a planet. */
    public static void forTestsHits(ServerPlayer p, ShipEntity ship, dev.primordia.core.voyage.ShipPart tool, SideEffect.Hit hit, int n) {
        for (int i = 0; i < n; i++) mark(p, ship, (ServerLevel) ship.level(), tool.sideEffect(), hit);
    }

    /** What waits to be laid on a planet's gauges, by {@link Climate.Gauge}. */
    public static double[] forTestsOwed(MinecraftServer server, String planetId) {
        return Climates.world(server, planetId).marks.owed();
    }

    /** Forgets today's pushes of a planet, as the next dawn would. */
    public static void forTestsNextDay(MinecraftServer server, String planetId) {
        Climates.world(server, planetId).pushes.clear();
    }

    /** The shows still to be seen on a planet. */
    public static int forTestsShows(ServerLevel level) {
        return (int) shows.get().stream().filter(s -> s.level == level).count();
    }
}
