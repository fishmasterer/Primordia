package dev.primordia.neoforge.voyage;

import dev.primordia.core.galaxy.PlanetPlants;
import dev.primordia.core.voyage.ship.Land;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.thread.ProcessorMailbox;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * What lies outside a ship's windows, for those in its rooms: a coarse model of the land it flies over ({@link Land}) and
 * the ships near it. Only players whose client asked are sent any, each no more than {@link Land#BYTES} a second, and the
 * server spends no more than {@link Land#NANOS} a tick on it. It is for looks: no chunk is ever loaded for it. Where one
 * is loaded its own surface is read; elsewhere the world's terrain function says what the land there would be, on another
 * thread, one tile after the other. Nothing is saved.
 */
public final class Outlook {
    private Outlook() {}

    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** Ticks a tile nobody looks at is kept. */
    private static final int KEPT = 1200;
    /** How many tiles the terrain function may have to do at once. */
    private static final int QUEUE = 8;
    private static final int UNKNOWN = Integer.MIN_VALUE;

    /** One player at the windows, and what their client has. */
    private static final class Viewer {
        final Land.Purse purse = new Land.Purse(Land.BYTES);
        @Nullable ResourceKey<Level> dim;
        List<Land.Spot> spots = List.of();
        /** The version sent of each tile, and what each ship they were shown looks like. */
        final Map<Land.Spot, Integer> tiles = new HashMap<>();
        final Map<Integer, Integer> hulls = new HashMap<>();
        boolean ships;

        void forget() {
            tiles.clear();
            hulls.clear();
            spots = List.of();
            ships = false;
        }
    }

    /** A tile as far as it is known. */
    private static final class Plot {
        final int[] high = new int[Land.ALL], rgb = new int[Land.ALL];
        @Nullable byte[] sent;
        int version, read = -KEPT, used, askedAt;
        /** Some of it no chunk can tell; the terrain function was asked for that, and hasn't answered yet. */
        boolean lacks, asked, waits;

        Plot() {
            Arrays.fill(high, UNKNOWN);
        }
    }

    /** All of a running server's: who looks, the tiles of each world, and the colour each biome's ground has mostly had. */
    private static final class State {
        final Map<UUID, Viewer> viewers = new HashMap<>();
        final Map<ResourceKey<Level>, Map<Land.Spot, Plot>> worlds = new HashMap<>();
        final Map<Biome, Map<MapColor, Integer>> ground = new HashMap<>();
        final Land.Turn turn = new Land.Turn(Land.NANOS, System::nanoTime);
        /** Works out what the terrain function says, one tile after the other, and how many wait for it. */
        final ProcessorMailbox<Runnable> guesses = ProcessorMailbox.create(Util.backgroundExecutor(), "land seen from ships");
        int waiting;
    }

    private static final ServerScoped<State> state = ServerScoped.of(State::new); // memory-only: seen again

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> state.get().viewers.remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> state.get().viewers.remove(e.getEntity().getUUID()));
        WorldClock.every(1, server -> {
            State s = state.get();
            if (s.viewers.isEmpty() && s.worlds.isEmpty()) return;
            // Never on the tick that tells of the ride itself.
            if (server.getTickCount() % RideRules.EVERY != 0) tick(server, s);
        });
    }

    /** A client wants to see out, or no longer does. What it had is sent again. */
    static void ask(ServerPlayer p, boolean on) {
        if (on && Interiors.is(p.level())) state.get().viewers.put(p.getUUID(), new Viewer());
        else state.get().viewers.remove(p.getUUID());
    }

    private static void tick(MinecraftServer server, State s) {
        s.turn.begin();
        int now = server.getTickCount();
        for (Map.Entry<UUID, Viewer> e : List.copyOf(s.viewers.entrySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Viewer v = e.getValue();
            v.purse.tick();
            ShipEntity ship = p == null || !Interiors.is(p.level()) ? null : Interiors.body(server, Interiors.plotOf(p)).orElse(null);
            if (ship == null) continue;
            ServerLevel in = (ServerLevel) ship.level();
            if (in.dimension() != v.dim) {
                v.forget();
                v.dim = in.dimension();
            }
            if (now % RideRules.EVERY == 2) ships(p, v, ship);
            if (!Deep.is(in) && !in.dimensionType().hasCeiling()) land(p, v, ship, in, s, now);
        }
        if (now % 200 == 1) s.worlds.values().removeIf(tiles -> {
            tiles.values().removeIf(t -> now - t.used > KEPT);
            return tiles.isEmpty();
        });
    }

    // ---- the land ---------------------------------------------------------------------------------------------

    private static void land(ServerPlayer p, Viewer v, ShipEntity ship, ServerLevel in, State s, int now) {
        List<Land.Spot> spots = Land.round(ship.getX(), ship.getZ());
        if (!spots.equals(v.spots)) {
            v.spots = spots;
            v.tiles.keySet().retainAll(new HashSet<>(spots));
        }
        Map<Land.Spot, Plot> world = s.worlds.computeIfAbsent(in.dimension(), k -> new HashMap<>());
        for (Land.Spot at : spots) {
            Plot t = world.computeIfAbsent(at, k -> new Plot());
            t.used = now;
            if (now - t.read >= (at.ring() == 0 ? Land.FRESH : Land.FRESH_FAR)) {
                if (t.waits || t.lacks && !t.asked && s.waiting >= QUEUE) continue;
                if (!s.turn.more()) return;
                read(in, at, t, s, now);
            }
            if (t.sent == null || v.tiles.getOrDefault(at, 0) == t.version) continue;
            if (!v.purse.spend(t.sent.length + 48)) return;
            v.tiles.put(at, t.version);
            Net.send(p, new VoyagePayloads.LandSeen(in.dimension().location(), at.ring(), at.x(), at.z(), t.sent));
        }
    }

    /** Looks at a tile's land where chunks are loaded, and asks for the rest once. */
    private static void read(ServerLevel in, Land.Spot at, Plot t, State s, int now) {
        int step = Land.step(at.ring());
        LevelChunk chunk = null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        List<Integer> missing = new ArrayList<>();
        Map<Biome, PlanetPlants> plants = plants(in);
        for (int n = 0; n < Land.ALL; n++) {
            int x = at.x0() + n % Land.POINTS * step, z = at.z0() + n / Land.POINTS * step;
            if (chunk == null || chunk.getPos().x != x >> 4 || chunk.getPos().z != z >> 4) chunk = in.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) {
                if (t.high[n] == UNKNOWN) missing.add(n);
                continue;
            }
            int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            BlockState b = chunk.getBlockState(pos.set(x, y, z));
            t.high[n] = y >= in.getMinBuildHeight() ? y + 1 : Land.NOTHING;
            MapColor c = b.getMapColor(in, pos);
            for (int down = 0; c == MapColor.NONE && down < 8 && y > in.getMinBuildHeight(); down++) c = chunk.getBlockState(pos.set(x, --y, z)).getMapColor(in, pos);
            Biome biome = chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)).value();
            t.rgb[n] = colour(c, biome, plants.get(biome), x, z);
            if (n % 5 == 0 && b.getFluidState().isEmpty() && c != MapColor.NONE) s.ground.computeIfAbsent(biome, k -> new HashMap<>()).merge(c, 1, Integer::sum);
        }
        t.lacks = !missing.isEmpty();
        // One that failed is asked again, but not soon.
        if (t.lacks && (!t.asked || now - t.askedAt > KEPT) && PrimordiaConfig.get(PrimordiaConfig.SHIP_FAR_LAND)) {
            if (s.waiting >= QUEUE) return; // looked at again when there is room
            t.asked = t.waits = true;
            t.askedAt = now;
            s.waiting++;
            guess(in, at, t, missing, s, s.guesses::tell, in.getServer());
            return;
        }
        t.read = now;
        if (t.lacks) return;
        byte[] bytes = new Land.Tile(t.high, t.rgb).encode();
        if (Arrays.equals(bytes, t.sent)) return;
        t.sent = bytes;
        t.version++;
    }

    /** What the terrain function says of the land at one place. */
    private record Guess(int high, @Nullable MapColor fluid, Biome biome) {}

    /** Has the terrain function say how the land lies at some of a tile's samples, on another thread. It needs no chunk. */
    private static void guess(ServerLevel in, Land.Spot at, Plot t, List<Integer> missing, State s, Executor work, Executor after) {
        ChunkGenerator generator = in.getChunkSource().getGenerator();
        RandomState random = in.getChunkSource().randomState();
        LevelHeightAccessor heights = LevelHeightAccessor.create(in.getMinBuildHeight(), in.getHeight());
        int step = Land.step(at.ring());
        work.execute(() -> {
            List<Guess> out = new ArrayList<>();
            try {
                for (int n : missing) out.add(guess(generator, random, heights, at.x0() + n % Land.POINTS * step, at.z0() + n / Land.POINTS * step, out.isEmpty() ? UNKNOWN : out.get(out.size() - 1).high));
            } catch (RuntimeException e) {
                LOG.warn("The land at {} can't be seen from inside a ship", at, e); // the tile stays haze
                out.clear();
            }
            after.execute(() -> {
                s.waiting--;
                t.waits = false;
                Map<Biome, PlanetPlants> plants = plants(in);
                for (int i = 0; i < out.size(); i++) {
                    int n = missing.get(i), x = at.x0() + n % Land.POINTS * step, z = at.z0() + n / Land.POINTS * step;
                    if (t.high[n] != UNKNOWN) continue; // a chunk has told since
                    Guess g = out.get(i);
                    t.high[n] = g.high;
                    t.rgb[n] = colour(g.fluid != null ? g.fluid : ground(s, g.biome), g.biome, plants.get(g.biome), x, z);
                }
            });
        });
    }

    /** The sea at a spot, which on some planets is not the same everywhere. */
    private static int sea(ChunkGenerator generator, int x, int z) {
        return dev.primordia.neoforge.worldgen.Seas.level(generator, x, z);
    }

    private static Guess guess(ChunkGenerator generator, RandomState random, LevelHeightAccessor heights, int x, int z, int near) {
        int y;
        MapColor fluid = null;
        if (generator instanceof NoiseBasedChunkGenerator noise) {
            y = surface(random.router().finalDensity(), heights, x, z, near);
            BlockState sea = noise.generatorSettings().value().defaultFluid();
            if (y < sea(generator, x, z) && !sea.getFluidState().isEmpty()) {
                y = sea(generator, x, z);
                fluid = sea.getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            }
        } else if ((y = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random)) <= generator.getSeaLevel() && y > heights.getMinBuildHeight()) {
            BlockState top = generator.getBaseColumn(x, z, heights, random).getBlock(y - 1);
            if (!top.getFluidState().isEmpty()) fluid = top.getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        }
        BiomeSource biomes = generator.getBiomeSource();
        Holder<Biome> biome = biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), random.sampler());
        return new Guess(y > heights.getMinBuildHeight() ? y : Land.NOTHING, fluid, biome.value());
    }

    /**
     * The height of the first solid ground from above, as the terrain function has it. The game's own way of asking lays out
     * a whole column of the world for each place, which takes a hundred times as long.
     *
     * @param near the height of a place beside it, to start from, or anything below the world for none
     */
    public static int surface(DensityFunction solid, LevelHeightAccessor heights, int x, int z, int near) {
        int low = heights.getMinBuildHeight(), top = heights.getMaxBuildHeight() - 1;
        int y = near <= low ? top : Math.min(top, near + 40);
        while (y < top && solid(solid, x, y, z)) y = Math.min(top, y + 24);
        int in = y;
        while (in > low && !solid(solid, x, in, z)) in = Math.max(low, in - 8);
        int out = Math.min(in + 8, y);
        if (!solid(solid, x, in, z)) return low;
        while (out - in > 1) {
            int mid = (in + out) / 2;
            if (solid(solid, x, mid, z)) in = mid;
            else out = mid;
        }
        return in + 1;
    }

    private static boolean solid(DensityFunction f, int x, int y, int z) {
        return f.compute(new DensityFunction.SinglePointContext(x, y, z)) > 0;
    }

    /** What a biome's ground looks like: as it mostly did where it was seen, else a guess from its climate. */
    private static MapColor ground(State s, Biome biome) {
        Map<MapColor, Integer> seen = s.ground.get(biome);
        if (seen != null) return seen.entrySet().stream().max(Comparator.comparingInt((Map.Entry<MapColor, Integer> e) -> e.getValue()).thenComparingInt(e -> e.getKey().id)).orElseThrow().getKey();
        return biome.getBaseTemperature() < 0.15f ? MapColor.SNOW : biome.hasPrecipitation() ? MapColor.GRASS : MapColor.SAND;
    }

    /** The colours of a generated planet's grass and leaves, by biome: its biomes are shared, so only its clients' copies have them. */
    private static Map<Biome, PlanetPlants> plants(ServerLevel in) {
        if (!(in instanceof dev.primordia.neoforge.worldgen.PlanetLevel planet)) return Map.of();
        var biomes = in.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        Map<Biome, PlanetPlants> out = new HashMap<>();
        for (var region : dev.primordia.neoforge.worldgen.PlanetAir.of(in.registryAccess(), planet.recipe()).regions())
            region.plants().ifPresent(p -> out.put(biomes.get(region.biome()), p));
        return out;
    }

    /** A map colour as it looks from the air. Grass, leaves and water have the colours of their biome, or of the planet's plants. */
    private static int colour(MapColor c, Biome biome, @Nullable PlanetPlants plants, int x, int z) {
        int rgb = c == MapColor.GRASS ? shaded(plants == null ? biome.getGrassColor(x, z) : plants.grass(), 0.72)
                : c == MapColor.PLANT ? shaded(plants == null ? biome.getFoliageColor() : plants.leaves(), 0.6)
                : c == MapColor.WATER ? shaded(biome.getWaterColor(), 0.75) : shaded(c.col, 0.86);
        return rgb & 0xF8F8F8; // fewer to send
    }

    private static int shaded(int rgb, double k) {
        return (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
    }

    // ---- other ships ------------------------------------------------------------------------------------------

    /** The ships near one, nearest first, the one it is docked to always among them. */
    public static List<ShipEntity> near(ShipEntity ship) {
        List<ShipEntity> out = new ArrayList<>(ship.level().getEntitiesOfClass(ShipEntity.class, ship.getBoundingBox().inflate(Land.SHIPS),
                o -> o != ship && o.isAlive() && o.distanceToSqr(ship) <= Land.SHIPS * Land.SHIPS));
        out.sort(Comparator.comparingDouble((ShipEntity o) -> o.getId() == ship.docked() ? -1 : o.distanceToSqr(ship)));
        return out.subList(0, Math.min(out.size(), Land.MOST_SHIPS));
    }

    private static void ships(ServerPlayer p, Viewer v, ShipEntity own) {
        List<ShipEntity> near = near(own);
        Set<Integer> there = new HashSet<>(Set.of(own.getId()));
        List<VoyagePayloads.ShipSeen> seen = new ArrayList<>();
        List<ShipEntity> all = new ArrayList<>(near);
        all.add(0, own);
        for (ShipEntity s : all) {
            there.add(s.getId());
            VoyagePayloads.HullSeen hull = new VoyagePayloads.HullSeen(s.getId(), s.design().encode(), paint(s));
            int looks = hull.hashCode();
            if (v.hulls.getOrDefault(s.getId(), ~looks) != looks) {
                if (!v.purse.spend(hull.design().length() + 16)) continue;
                v.hulls.put(s.getId(), looks);
                Net.send(p, hull);
            }
            if (s != own) seen.add(new VoyagePayloads.ShipSeen(s.getId(), s.getX(), s.getY(), s.getZ(), s.getYRot(), s.onGround()));
        }
        v.hulls.keySet().retainAll(there);
        if (seen.isEmpty() && !v.ships || !v.purse.spend(24 + seen.size() * 40)) return;
        v.ships = !seen.isEmpty();
        Net.send(p, new VoyagePayloads.ShipsSeen(own.getId(), own.docked(), seen));
    }

    /** The colour of a ship's trim where its design names none: raider red, or its owner's creature's. */
    private static int paint(ShipEntity s) {
        return s.getType() == Voids.CORSAIR.get() ? CORSAIR_PAINT : speciesPaint(s.owner() == null ? null : s.getServer().getPlayerList().getPlayer(s.owner()));
    }

    public static final int CORSAIR_PAINT = 0xB02A22;

    public static int speciesPaint(@Nullable Player owner) {
        return owner == null ? 0x368CA0 : Forms.get(owner).genome().map(g -> g.paint().base() & 0xFFFFFF).orElse(0x368CA0);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Whether a player is being shown what is outside. */
    public static boolean forTestsLooks(ServerPlayer p) {
        return state.get().viewers.containsKey(p.getUUID());
    }

    /** All the land round a place at once, for pictures. */
    public static List<VoyagePayloads.LandSeen> forTestsLand(ServerLevel in, double x, double z) {
        State s = new State();
        List<VoyagePayloads.LandSeen> out = new ArrayList<>();
        for (Land.Spot at : Land.round(x, z)) {
            Plot t = new Plot();
            t.asked = true;
            read(in, at, t, s, 0);
            if (t.lacks) {
                List<Integer> missing = new ArrayList<>();
                for (int n = 0; n < Land.ALL; n++) if (t.high[n] == UNKNOWN) missing.add(n);
                guess(in, at, t, missing, s, Runnable::run, Runnable::run);
                read(in, at, t, s, 0);
            }
            if (t.sent != null) out.add(new VoyagePayloads.LandSeen(in.dimension().location(), at.ring(), at.x(), at.z(), t.sent));
        }
        return out;
    }

    public static void forTestsAsk(ServerPlayer p, boolean on) {
        ask(p, on);
    }

    /** What a tile says of the land at a place, or empty while it isn't known. */
    public static java.util.Optional<Land.Tile> forTestsTile(ServerLevel level, Land.Spot at) {
        Plot t = state.get().worlds.getOrDefault(level.dimension(), Map.of()).get(at);
        return t == null || t.sent == null ? java.util.Optional.empty() : java.util.Optional.of(Land.Tile.decode(t.sent));
    }
}
