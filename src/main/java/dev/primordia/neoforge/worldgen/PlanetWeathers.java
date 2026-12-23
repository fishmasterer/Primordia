package dev.primordia.neoforge.worldgen;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetCharacter.Weather;
import dev.primordia.core.galaxy.PlanetCharacter.WeatherKind;
import dev.primordia.core.galaxy.PlanetWeather;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.level.BlockGrowFeatureEvent;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A planet's weather on the server (docs/planet-sky.md, "Weather"): what it has now ({@link PlanetWeather#now}), where
 * its storm cells are ({@link PlanetWeather#cells}), and the one rule each kind brings. Nothing is saved: the kind is
 * worked out from the recipe, the planet's gauges and the setting, and the cells from the seed and the world's time.
 * A biome of a generated planet never rains, so the game's own rain is not used: {@link PlanetLevel} answers whether it
 * rains at a place from the cells, and clients draw the fall themselves ({@code client/PlanetWeatherClient}).
 */
public final class PlanetWeathers {
    private PlanetWeathers() {}

    /** How often, in game ticks, a planet's kind is worked out again and its colonies looked up. */
    static final int CHECK = 200;
    /** How far from a player a storm's strike may land, and how far around that spot it seeks the highest thing. */
    static final int STRIKE_REACH = 32, STRIKE_SEEK = 4;
    /** The chance each second that a strike lands near a player standing in a thunder cell. */
    static final double STRIKE_CHANCE = 1 / 6.0;
    /** How much slower a body walks in a snowstorm off made ground, and how much faster an uncovered body takes a hazard in a storm. */
    public static final double SNOW_SLOW = 0.1, STORM_HAZARD = 2;
    /** How much nearer a hunter comes in fog before it is seen, and how much its own sight is cut. */
    public static final double FOG_SIGHT = 0.5;
    static final ResourceLocation SNOW_SLOW_ID = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_snow");

    static final Weather NONE = new Weather(WeatherKind.CLEAR, 0, false);

    /** What each open planet has now and its cells this tick. Memory-only: worked out again from the recipe. */
    static final class State {
        Weather weather;
        long checked = Long.MIN_VALUE;
        List<PlanetWeather.Cell> cells = List.of();
        long cellsAt = Long.MIN_VALUE;
        Weather sent;
        List<int[]> colonies = List.of();
        java.util.Set<net.minecraft.world.level.block.Block> natural;
    }

    /** The planet's own ground and rock, as its recipe lays them: where snow may lie and walking is "off made ground". */
    static boolean natural(PlanetLevel level, BlockState state) {
        State s = level.weatherState();
        if (s.natural == null) {
            java.util.Set<net.minecraft.world.level.block.Block> out = new java.util.HashSet<>(level.ownGround());
            var p = level.recipe().palette();
            for (String id : List.of(p.rock(), p.surface(), p.under())) {
                BlockState b = StampPaintFeature.block(id);
                if (!b.isAir()) out.add(b.getBlock());
            }
            s.natural = java.util.Set.copyOf(out);
        }
        return s.natural.contains(state.getBlock());
    }

    /** Game tests hold a planet's weather and one cell still. */
    private record Held(Weather weather, List<PlanetWeather.Cell> cells) {}

    private static final ServerScoped<Map<String, Held>> held = ServerScoped.of(HashMap::new); // memory-only: game tests only

    // ---- what it has now ----------------------------------------------------------------------------------------

    /** A planet's weather now. */
    public static Weather weather(PlanetLevel level) {
        Held h = held.get().get(dim(level));
        if (h != null) return h.weather;
        State s = level.weatherState();
        long t = level.getGameTime();
        if (s.weather == null || t - s.checked >= CHECK || t < s.checked) {
            s.weather = work(level);
            s.colonies = colonies(level);
            s.checked = t;
        }
        return s.weather;
    }

    private static Weather work(PlanetLevel level) {
        Optional<PlanetCharacter> c = level.recipe().dealt();
        if (c.isEmpty()) return NONE;
        MinecraftServer server = level.getServer();
        Optional<String> id = Planets.entryAt(level).map(Map.Entry::getKey);
        int[] gauges = id.flatMap(i -> Climates.worked(server, i)).map(PlanetWeathers::gauges).orElse(null);
        boolean living = id.map(i -> Climates.stage(server, i) == TerraRules.Stage.LIVING).orElse(false);
        boolean airless = level.dimensionType().hasFixedTime();
        return PlanetWeather.now(c.get().weather(), gauges, level.recipe().sea(), living, airless, PrimordiaConfig.get(PrimordiaConfig.PLANET_WEATHER));
    }

    private static int[] gauges(Climate c) {
        return new int[]{c.air(), c.heat(), c.water(), c.airStart(), c.heatStart(), c.waterStart()};
    }

    /** Half the width of a planet's charted area, where its cells start. */
    static int edge(PlanetLevel level) {
        int e = level.planet().edge();
        return e > 0 ? e : 512;
    }

    /** The planet's storm cells this tick. */
    public static List<PlanetWeather.Cell> cells(PlanetLevel level) {
        Held h = held.get().get(dim(level));
        if (h != null) return h.cells;
        Weather w = weather(level);
        if (w.kind() == WeatherKind.CLEAR) return List.of();
        State s = level.weatherState();
        long t = level.getGameTime();
        if (s.cellsAt != t) {
            s.cells = PlanetWeather.cells(level.recipe().seed(), w.share(), t, edge(level));
            s.cellsAt = t;
        }
        return s.cells;
    }

    /** How hard it storms at a place, 0 to 1; 0 anywhere but a generated planet. */
    public static double storm(Level level, double x, double z) {
        return level instanceof PlanetLevel p ? PlanetWeather.at(cells(p), x, z) : 0;
    }

    /** What falls at a place now: the planet's kind inside a cell, clear outside one and anywhere but a generated planet. */
    public static WeatherKind kindAt(Level level, BlockPos pos) {
        if (!(level instanceof PlanetLevel p)) return WeatherKind.CLEAR;
        Weather w = weather(p);
        return w.kind() != WeatherKind.CLEAR && PlanetWeather.at(cells(p), pos.getX() + 0.5, pos.getZ() + 0.5) > 0 ? w.kind() : WeatherKind.CLEAR;
    }

    static boolean wet(WeatherKind k) {
        return k == WeatherKind.RAIN || k == WeatherKind.THUNDER;
    }

    /** Whether a wet storm is anywhere on the planet: what the game's fire asks before it asks about a place. */
    static boolean raining(PlanetLevel level) {
        return wet(weather(level).kind()) && !cells(level).isEmpty();
    }

    /** Whether rain falls on a place: a wet cell over it and open sky above. */
    static boolean rainingAt(PlanetLevel level, BlockPos pos) {
        return wet(kindAt(level, pos)) && open(level, pos);
    }

    /** Whether a herd out in the open should look for cover: a wet storm over it on a planet, the game's rain anywhere else. */
    public static boolean shelterFromRain(ServerLevel level, BlockPos pos) {
        if (level instanceof PlanetLevel p) return wet(kindAt(p, pos)) && open(level, pos);
        return level.isRaining() && level.canSeeSky(pos);
    }

    /** How much of a hunter's reach is left in fog at a place: {@link #FOG_SIGHT} in a fog storm, else all of it. */
    public static double sight(Level level, double x, double z) {
        return kindAt(level, BlockPos.containing(x, 64, z)) == WeatherKind.FOG ? FOG_SIGHT : 1;
    }

    /** How fast a player's hazard bites now: twice as fast in a storm with open sky over them. */
    public static double hazardPace(ServerPlayer p) {
        return storm(p.level(), p.getX(), p.getZ()) > 0 && open(p.level(), BlockPos.containing(p.getEyePosition())) ? STORM_HAZARD : 1;
    }

    /** Whether nothing stands over a place: no roof of any kind. Read from the heightmap, which is up to date at once. */
    static boolean open(Level level, BlockPos pos) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).getY() <= pos.getY();
    }

    // ---- where weather may change the ground -------------------------------------------------------------------

    /**
     * Whether weather may lay or strike at a place: never in a claim (a town's, a player's, a people's camp), within a
     * colony's reach, or on a made block.
     */
    static boolean wild(PlanetLevel level, BlockPos pos) {
        if (Claims.ownerAt(level.getServer(), level.dimension(), pos).isPresent()) return false;
        for (var held : HELD_GROUND) if (held.test(level, pos)) return false;
        long reach = (long) TerraRules.REACH * TerraRules.REACH;
        for (int[] o : level.weatherState().colonies) {
            long dx = pos.getX() - o[0], dz = pos.getZ() - o[1];
            if (dx * dx + dz * dz <= reach) return false;
        }
        return true;
    }

    /**
     * Other ground that is somebody's though not claimed, such as a people's camp: weather lays nothing there and its
     * lightning burns nothing. Register at mod setup.
     */
    private static final List<java.util.function.BiPredicate<PlanetLevel, BlockPos>> HELD_GROUND = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void addHeldGround(java.util.function.BiPredicate<PlanetLevel, BlockPos> held) {
        HELD_GROUND.add(held);
    }

    private static List<int[]> colonies(PlanetLevel level) {
        String dim = dim(level);
        return dev.primordia.neoforge.voyage.Voyage.Data.get(level.getServer()).allOutposts().stream()
                .filter(o -> o.dim().equals(dim)).map(o -> new int[]{o.x(), o.z()}).toList();
    }

    /**
     * A planet's version of the game's precipitation tick for one column: water still freezes where the biome says;
     * a snowstorm lays one layer on the planet's own ground outside claims and colonies. Snow melts by day only once a
     * snow world's colonies have warmed it out of snow. Called from {@link PlanetLevel#tickPrecipitation}, inside the chunk's growth, so
     * {@link PlanetChanges} counts it as "by itself".
     */
    static void precipitation(PlanetLevel level, BlockPos column) {
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column), below = top.below();
        if (!level.isAreaLoaded(below, 1)) return;
        Biome biome = level.getBiome(top).value();
        if (biome.shouldFreeze(level, below)) level.setBlockAndUpdate(below, Blocks.ICE.defaultBlockState());
        Weather w = weather(level);
        boolean snowWorld = w.kind() == WeatherKind.SNOW;
        boolean warmed = !snowWorld && level.recipe().dealt().map(c -> c.weather().kind() == WeatherKind.SNOW).orElse(false);
        if (!snowWorld && !warmed) return;
        BlockState here = level.getBlockState(top), ground = level.getBlockState(below);
        if (!natural(level, ground)) return;
        if (snowWorld) {
            // While it is a snow world its snow stays, laid by a storm or by the land.
            if (here.isAir() && PlanetWeather.at(cells(level), top.getX() + 0.5, top.getZ() + 0.5) > 0
                    && Blocks.SNOW.defaultBlockState().canSurvive(level, top) && wild(level, top))
                level.setBlockAndUpdate(top, Blocks.SNOW.defaultBlockState());
        } else if (here.is(Blocks.SNOW) && here.getValue(SnowLayerBlock.LAYERS) == 1 && day(level) && wild(level, top)) {
            level.removeBlock(top, false); // a colony has warmed a snow world: its thin snow melts by day
        }
    }

    private static boolean day(PlanetLevel level) {
        long t = Math.floorMod(PlanetDays.shownTime(level), 24_000L);
        return t < 12_000;
    }

    // ---- the rules that need a tick ----------------------------------------------------------------------------

    private static void second(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (!(p.level() instanceof PlanetLevel)) slow(p, false);
        for (ServerLevel l : server.getAllLevels()) {
            if (!(l instanceof PlanetLevel level) || level.players().isEmpty()) continue;
            Weather w = weather(level);
            State s = level.weatherState();
            if (!w.equals(s.sent)) {
                boolean first = s.sent == null;
                s.sent = w;
                if (!first) {
                    for (ServerPlayer p : level.players()) show(p, level);
                    PlanetDays.forget(dim(level));
                }
            }
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator()) continue;
                WeatherKind k = kindAt(level, p.blockPosition());
                slow(p, k == WeatherKind.SNOW && offMadeGround(level, p));
                if (k == WeatherKind.THUNDER && level.random.nextDouble() < STRIKE_CHANCE) strikeNear(level, p);
            }
        }
    }

    private static boolean offMadeGround(PlanetLevel level, ServerPlayer p) {
        BlockState under = level.getBlockState(p.getOnPos());
        return under.isAir() || under.is(Blocks.SNOW) || under.is(Blocks.SNOW_BLOCK) || natural(level, under);
    }

    /** Walking speed down a tenth in a snowstorm off made ground; lifted as soon as either stops. */
    static void slow(ServerPlayer p, boolean on) {
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        boolean has = speed.hasModifier(SNOW_SLOW_ID);
        if (on && !has) speed.addTransientModifier(new AttributeModifier(SNOW_SLOW_ID, -SNOW_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else if (!on && has) speed.removeModifier(SNOW_SLOW_ID);
    }

    /** A strike near a player in a thunder cell, on the highest thing around the spot it picks. */
    static void strikeNear(PlanetLevel level, ServerPlayer p) {
        BlockPos spot = p.blockPosition().offset(level.random.nextInt(STRIKE_REACH * 2 + 1) - STRIKE_REACH, 0, level.random.nextInt(STRIKE_REACH * 2 + 1) - STRIKE_REACH);
        if (kindAt(level, spot) != WeatherKind.THUNDER || !level.isLoaded(spot)) return;
        strike(level, highest(level, spot));
    }

    /** The top of the tallest column within {@link #STRIKE_SEEK} of a spot: towers draw the strikes. */
    static BlockPos highest(ServerLevel level, BlockPos spot) {
        BlockPos best = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, spot);
        for (int dx = -STRIKE_SEEK; dx <= STRIKE_SEEK; dx++)
            for (int dz = -STRIKE_SEEK; dz <= STRIKE_SEEK; dz++) {
                BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, spot.offset(dx, 0, dz));
                if (top.getY() > best.getY()) best = top;
            }
        return best;
    }

    /** Lightning at a place: harmless light and sound in a claim, a colony or a people's ground, or on made blocks, where weather never burns or breaks anything. */
    static Strike strike(PlanetLevel level, BlockPos at) {
        // The block struck is the one under the strike: on anything players made, as in a claim, it is light and sound only.
        boolean harmful = wild(level, at) && wild(level, at.below()) && natural(level, level.getBlockState(at.below()))
                && (level.getBlockState(at.below(2)).isAir() || natural(level, level.getBlockState(at.below(2))));
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return new Strike(at, false);
        bolt.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        bolt.setVisualOnly(!harmful);
        level.addFreshEntity(bolt);
        return new Strike(at, harmful);
    }

    /** Where a strike landed, and whether it could burn or hurt there. */
    public record Strike(BlockPos at, boolean harmful) {}

    // ---- telling clients ---------------------------------------------------------------------------------------

    /** What a client is told of a planet's weather; nothing for a planet with no character. */
    public static Optional<PlanetWeatherMsg> message(PlanetLevel level) {
        if (level.recipe().dealt().isEmpty()) return Optional.empty();
        Weather w = weather(level);
        return Optional.of(new PlanetWeatherMsg(level.dimension().location(), level.recipe().seed(), w.kind().ordinal(), (float) w.share(), w.aurora(), edge(level)));
    }

    static void show(ServerPlayer p, PlanetLevel level) {
        message(level).ifPresent(m -> Net.send(p, m));
    }

    private static String dim(Level level) {
        return level.dimension().location().toString();
    }

    // ---- for game tests ----------------------------------------------------------------------------------------

    /** Holds a planet in one storm of a kind, centred on a place, until {@link #forTestsRelease}. */
    public static void forTestsHold(PlanetLevel level, WeatherKind kind, double x, double z, double radius) {
        held.get().put(dim(level), new Held(new Weather(kind, 0.5, false), kind == WeatherKind.CLEAR ? List.of() : List.of(new PlanetWeather.Cell(0, x, z, radius, 1))));
    }

    public static void forTestsRelease(PlanetLevel level) {
        held.get().remove(dim(level));
        level.weatherState().checked = Long.MIN_VALUE;
    }

    /** The weather worked out from the recipe, the gauges and the setting, past any hold. */
    public static Weather forTestsWorked(PlanetLevel level) {
        return work(level);
    }

    public static Strike forTestsStrike(PlanetLevel level, BlockPos at) {
        return strike(level, highest(level, at));
    }

    /** Runs the once-a-second rules now. */
    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    public static void forTestsPrecipitation(PlanetLevel level, BlockPos column) {
        precipitation(level, column);
    }

    /** Game-bus listeners. */
    @EventBusSubscriber(modid = Primordia.MODID)
    public static final class Events {
        private Events() {}

        @SubscribeEvent
        public static void tick(ServerTickEvent.Post e) {
            if (e.getServer().getTickCount() % 20 == 11) second(e.getServer());
        }

        /** The snow's slow stays on its planet. */
        @SubscribeEvent
        public static void changed(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) {
            if (e.getEntity() instanceof ServerPlayer p) slow(p, false);
        }

        @SubscribeEvent
        public static void respawned(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e) {
            if (e.getEntity() instanceof ServerPlayer p) slow(p, false);
        }

        /** Plants do not grow under falling ash. */
        @SubscribeEvent
        public static void crop(CropGrowEvent.Pre e) {
            if (e.getLevel() instanceof Level l && kindAt(l, e.getPos()) == WeatherKind.ASH) e.setResult(CropGrowEvent.Pre.Result.DO_NOT_GROW);
        }

        @SubscribeEvent
        public static void sapling(BlockGrowFeatureEvent e) {
            if (e.getLevel() instanceof Level l && kindAt(l, e.getPos()) == WeatherKind.ASH) e.setCanceled(true);
        }

        /** A ship left on open ground takes no harm from a planet's lightning. */
        @SubscribeEvent
        public static void struck(EntityStruckByLightningEvent e) {
            if (e.getEntity() instanceof ShipEntity && e.getEntity().level() instanceof PlanetLevel) e.setCanceled(true);
        }
    }
}
