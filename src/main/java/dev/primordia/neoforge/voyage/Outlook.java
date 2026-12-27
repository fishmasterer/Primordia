package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.Land;
import dev.primordia.core.voyage.ship.LandShape;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.worldgen.PlanetAir;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.thread.ProcessorMailbox;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
        final int[] high = new int[Land.ALL], water = new int[Land.ALL], tall = new int[Land.ALL];
        final Land.Look[] look = new Land.Look[Land.ALL], leaf = new Land.Look[Land.ALL];
        @Nullable byte[] sent;
        int version, read = -KEPT, used, askedAt;
        /** Some of it no chunk can tell; the terrain function was asked for that, and hasn't answered yet. */
        boolean lacks, asked, waits;

        Plot() {
            Arrays.fill(high, UNKNOWN);
            Arrays.fill(water, Land.NOTHING);
        }
    }

    /** What the ground at a place is made of: the block on top, the one under it and the one far below. */
    private record Soil(BlockState top, BlockState under, BlockState deep) {}

    /** What a biome looked like where it was seen: its dry ground, and its trees with how tall they stood in all. */
    private static final class Known {
        final Map<Soil, Integer> soils = new HashMap<>();
        final Map<Soil, Integer> leaves = new HashMap<>();
        int seen, trees, tall;
    }

    /** All of a running server's: who looks, the tiles of each world, and what each biome has mostly looked like. */
    private static final class State {
        final Map<UUID, Viewer> viewers = new HashMap<>();
        final Map<ResourceKey<Level>, Map<Land.Spot, Plot>> worlds = new HashMap<>();
        final Map<Biome, Known> known = new HashMap<>();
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
        List<Integer> missing = new ArrayList<>();
        Paints paints = new Paints(in, s);
        for (int n = 0; n < Land.ALL; n++) {
            int x = at.x0() + n % Land.POINTS * step, z = at.z0() + n / Land.POINTS * step;
            if (chunk == null || chunk.getPos().x != x >> 4 || chunk.getPos().z != z >> 4) chunk = in.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) {
                if (t.high[n] == UNKNOWN) missing.add(n);
                continue;
            }
            sample(in, chunk, t, n, x, z, paints, s);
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
        byte[] bytes = Land.Tile.of(t.high, t.water, t.look, t.tall, t.leaf).encode();
        if (Arrays.equals(bytes, t.sent)) return;
        t.sent = bytes;
        t.version++;
    }

    /** Takes down what stands in a loaded chunk at a sample: its ground, the water over it and the tree on it. */
    private static void sample(ServerLevel in, LevelChunk chunk, Plot t, int n, int x, int z, Paints paints, State s) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int low = in.getMinBuildHeight(), y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), crown = y;
        BlockState b = chunk.getBlockState(pos.set(x, y, z));
        Soil leaves = null;
        if (b.is(BlockTags.LEAVES)) {
            BlockState trunk = b;
            for (; y > low && crown - y < Land.MOST_TALL; b = chunk.getBlockState(pos.set(x, --y, z))) {
                if (b.is(BlockTags.LOGS)) trunk = b;
                else if (!b.is(BlockTags.LEAVES) && (b.blocksMotion() || !b.getFluidState().isEmpty())) break;
            }
            BlockState leaf = chunk.getBlockState(pos.set(x, crown, z)).getBlock().defaultBlockState();
            leaves = new Soil(leaf, trunk.is(BlockTags.LOGS) ? trunk.getBlock().defaultBlockState() : trunk(leaf), leaf);
        }
        Biome biome = chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)).value();
        t.water[n] = Land.NOTHING;
        t.tall[n] = 0;
        t.leaf[n] = null;
        if (y <= low && b.isAir()) {
            t.high[n] = Land.NOTHING;
            t.look[n] = paints.look(soil(Blocks.STONE.defaultBlockState()), biome);
            return;
        }
        Known known = s.known.computeIfAbsent(biome, k -> new Known());
        if (!b.getFluidState().isEmpty() && !b.blocksMotion()) {
            t.water[n] = y + 1;
            t.high[n] = Math.min(y, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) + 1);
            t.look[n] = paints.look(soil(b.getFluidState().createLegacyBlock().getBlock().defaultBlockState()), biome);
            return;
        }
        Soil soil = new Soil(plain(b), plain(below(chunk, pos.set(x, y - 1, z), b)), plain(below(chunk, pos.set(x, y - 5, z), b)));
        if (chunk.getBlockState(pos.set(x, y + 1, z)).is(Blocks.SNOW)) soil = snowed(soil);
        t.high[n] = y + 1;
        t.look[n] = paints.look(soil, biome);
        known.seen++;
        if (n % 3 == 0) known.soils.merge(soil, 1, Integer::sum);
        if (leaves == null) return;
        t.tall[n] = crown - y;
        t.leaf[n] = paints.look(leaves, biome);
        known.trees++;
        known.tall += crown - y;
        known.leaves.merge(leaves, 1, Integer::sum);
    }

    /** The block at a place, or another where that is air or water. */
    private static BlockState below(LevelChunk chunk, BlockPos at, BlockState or) {
        BlockState b = chunk.getBlockState(at);
        return b.blocksMotion() ? b : or;
    }

    /** A block without what doesn't show from afar; whether snow lies on it does. */
    private static BlockState plain(BlockState b) {
        BlockState plain = b.getBlock().defaultBlockState();
        return b.hasProperty(BlockStateProperties.SNOWY) ? plain.setValue(BlockStateProperties.SNOWY, b.getValue(BlockStateProperties.SNOWY)) : plain;
    }

    private static Soil soil(BlockState all) {
        return new Soil(all, all, all);
    }

    /** The same ground under a sheet of snow. */
    private static Soil snowed(Soil s) {
        return s.top.hasProperty(BlockStateProperties.SNOWY) ? new Soil(s.top.setValue(BlockStateProperties.SNOWY, true), s.under, s.deep)
                : new Soil(Blocks.SNOW_BLOCK.defaultBlockState(), s.top, s.deep);
    }

    private static BlockState trunk(BlockState leaf) {
        return (leaf.is(Blocks.SPRUCE_LEAVES) ? Blocks.SPRUCE_LOG : leaf.is(Blocks.BIRCH_LEAVES) ? Blocks.BIRCH_LOG : leaf.is(Blocks.JUNGLE_LEAVES) ? Blocks.JUNGLE_LOG
                : leaf.is(Blocks.ACACIA_LEAVES) ? Blocks.ACACIA_LOG : leaf.is(Blocks.DARK_OAK_LEAVES) ? Blocks.DARK_OAK_LOG : leaf.is(Blocks.CHERRY_LEAVES) ? Blocks.CHERRY_LOG
                : leaf.is(Blocks.MANGROVE_LEAVES) ? Blocks.MANGROVE_LOG : Blocks.OAK_LOG).defaultBlockState();
    }

    /** Looks for the samples of one tile. Most of them are alike, so what was worked out for one is kept for the rest. */
    private static final class Paints {
        private final ServerLevel in;
        private final State state;
        private final Map<Biome, PlanetAir.Region> planet;
        private final Map<Biome, Map<Soil, Land.Look>> looks = new IdentityHashMap<>();
        private final Map<Biome, Soil> soils = new IdentityHashMap<>();
        private final Map<Biome, Optional<Wood>> woods = new IdentityHashMap<>();

        Paints(ServerLevel in, State state) {
            this.in = in;
            this.state = state;
            planet = colours(in);
        }

        Land.Look look(Soil s, Biome biome) {
            return looks.computeIfAbsent(biome, k -> new HashMap<>()).computeIfAbsent(s, k -> make(s, biome));
        }

        /** A generated planet's own colours go with it: grass and leaves, or for a fluid the water's. Elsewhere the client asks the biome. */
        private Land.Look make(Soil s, Biome biome) {
            PlanetAir.Region own = planet.get(biome);
            int grass = -1, leaves = -1;
            if (own != null && !s.top.getFluidState().isEmpty()) grass = leaves = own.sky().water() & 0xFFFFFF;
            else if (own != null && own.plants().isPresent()) {
                grass = own.plants().get().grass() & 0xFFFFFF;
                leaves = own.plants().get().leaves() & 0xFFFFFF;
            }
            return new Land.Look(Block.getId(s.top), Block.getId(s.under), Block.getId(s.deep), Math.max(0, in.registryAccess().registryOrThrow(Registries.BIOME).getId(biome)), grass, leaves);
        }

        /** What a biome's ground mostly was where it was seen, or likely is. */
        Soil soil(Holder<Biome> biome) {
            return soils.computeIfAbsent(biome.value(), k -> {
                Known known = state.known.get(k);
                Soil most = known == null ? null : most(known.soils);
                return most == null ? ground(in, biome) : most;
            });
        }

        /** The trees a biome mostly had where enough of it was seen, or likely has. */
        Optional<Wood> wood(Holder<Biome> biome) {
            return woods.computeIfAbsent(biome.value(), k -> {
                Known known = state.known.get(k);
                if (known == null || known.seen < 60) return Optional.ofNullable(Outlook.wood(biome));
                return known.trees == 0 ? Optional.empty() : Optional.of(new Wood((double) known.trees / known.seen, known.tall / known.trees, most(known.leaves)));
            });
        }
    }

    /** What the terrain function says of the land at one place: its ground, and the fluid that stands {@code water} high over it. */
    private record Guess(int high, int water, BlockState fluid, Holder<Biome> biome) {}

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
                Paints paints = new Paints(in, s);
                for (int i = 0; i < out.size(); i++) {
                    int n = missing.get(i), x = at.x0() + n % Land.POINTS * step, z = at.z0() + n / Land.POINTS * step;
                    if (t.high[n] != UNKNOWN) continue; // a chunk has told since
                    dress(out.get(i), t, n, x, z, paints);
                }
            });
        });
    }

    /** The sea at a spot, which on some planets is not the same everywhere. */
    private static int sea(ChunkGenerator generator, int x, int z) {
        return dev.primordia.neoforge.worldgen.Seas.level(generator, x, z);
    }

    private static Guess guess(ChunkGenerator generator, RandomState random, LevelHeightAccessor heights, int x, int z, int near) {
        int y, water = Land.NOTHING;
        BlockState fluid = Blocks.AIR.defaultBlockState();
        if (generator instanceof NoiseBasedChunkGenerator noise) {
            y = surface(random.router().finalDensity(), heights, x, z, near);
            BlockState sea = noise.generatorSettings().value().defaultFluid();
            int level = sea(generator, x, z);
            if (y < level && !sea.getFluidState().isEmpty()) {
                water = level;
                fluid = sea;
            }
        } else if ((y = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random)) <= generator.getSeaLevel() && y > heights.getMinBuildHeight()) {
            BlockState top = generator.getBaseColumn(x, z, heights, random).getBlock(y - 1);
            if (!top.getFluidState().isEmpty()) {
                water = y;
                fluid = top;
                y = Math.min(y - 1, generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random));
            }
        }
        int seen = Math.max(y, water);
        Holder<Biome> biome = generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(seen), QuartPos.fromBlock(z), random.sampler());
        return new Guess(seen > heights.getMinBuildHeight() ? y : Land.NOTHING, water, fluid, biome);
    }

    /** Puts blocks and trees on land that no chunk has told of, as its biome mostly had them where it was seen. */
    private static void dress(Guess g, Plot t, int n, int x, int z, Paints paints) {
        Biome biome = g.biome.value();
        t.high[n] = g.high;
        t.water[n] = Land.NOTHING;
        if (g.water != Land.NOTHING) {
            boolean ice = g.fluid.is(Blocks.WATER) && biome.coldEnoughToSnow(new BlockPos(x, g.water, z));
            if (ice) t.high[n] = g.water;
            else t.water[n] = g.water;
            t.look[n] = paints.look(soil(ice ? Blocks.ICE.defaultBlockState() : g.fluid.getBlock().defaultBlockState()), biome);
            return;
        }
        Soil soil = paints.soil(g.biome);
        if (g.high != Land.NOTHING && biome.hasPrecipitation() && biome.coldEnoughToSnow(new BlockPos(x, g.high, z))) soil = snowed(soil);
        t.look[n] = paints.look(soil, biome);
        Wood wood = paints.wood(g.biome).orElse(null);
        if (wood == null || g.high == Land.NOTHING || LandShape.chance(x, z, 9) >= wood.share) return;
        t.tall[n] = wood.tall;
        t.leaf[n] = paints.look(wood.leaves, biome);
    }

    @Nullable
    private static Soil most(Map<Soil, Integer> seen) {
        return seen.entrySet().stream().max(Comparator.comparingInt((Map.Entry<Soil, Integer> e) -> e.getValue()).thenComparingInt(e -> Block.getId(e.getKey().top))).map(Map.Entry::getKey).orElse(null);
    }

    /** How much of the land leaves cover, how high they reach over it, and which they are. */
    private record Wood(double share, int tall, Soil leaves) {}

    /** The trees of one of the game's own biomes that wasn't seen yet. */
    @Nullable
    private static Wood wood(Holder<Biome> biome) {
        String name = name(biome);
        if (name.isEmpty()) return null;
        if (biome.is(BiomeTags.IS_JUNGLE)) return wood(name.startsWith("sparse") ? 0.15 : 0.75, 12, Blocks.JUNGLE_LEAVES);
        if (name.equals("dark_forest")) return wood(0.85, 8, Blocks.DARK_OAK_LEAVES);
        if (name.contains("birch")) return wood(0.5, 8, Blocks.BIRCH_LEAVES);
        if (name.equals("cherry_grove")) return wood(0.3, 9, Blocks.CHERRY_LEAVES);
        if (name.equals("mangrove_swamp")) return wood(0.7, 9, Blocks.MANGROVE_LEAVES);
        if (biome.is(BiomeTags.IS_TAIGA) || name.equals("grove")) return wood(0.35, 9, Blocks.SPRUCE_LEAVES);
        if (biome.is(BiomeTags.IS_FOREST)) return wood(0.5, 7, Blocks.OAK_LEAVES);
        if (biome.is(BiomeTags.IS_SAVANNA)) return wood(0.08, 7, Blocks.ACACIA_LEAVES);
        return name.equals("swamp") ? wood(0.25, 7, Blocks.OAK_LEAVES) : null;
    }

    private static Wood wood(double share, int tall, Block leaves) {
        BlockState leaf = leaves.defaultBlockState();
        return new Wood(share, tall, new Soil(leaf, trunk(leaf), leaf));
    }

    /** The name of one of the game's own biomes, or nothing for another's. */
    private static String name(Holder<Biome> biome) {
        return biome.unwrapKey().map(ResourceKey::location).filter(k -> k.getNamespace().equals("minecraft")).map(k -> k.getPath()).orElse("");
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

    /** What the ground of a biome that wasn't seen yet is likely made of: by its name if it is the game's own, else by its climate. */
    private static Soil ground(ServerLevel in, Holder<Biome> of) {
        Biome biome = of.value();
        String name = name(of);
        BlockState deep = in.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise ? noise.generatorSettings().value().defaultBlock() : Blocks.STONE.defaultBlockState();
        Block top = name.contains("badlands") ? Blocks.RED_SAND : name.contains("beach") || name.equals("desert") ? Blocks.SAND : name.startsWith("stony") ? Blocks.STONE
                : name.equals("windswept_gravelly_hills") ? Blocks.GRAVEL : name.equals("mushroom_fields") ? Blocks.MYCELIUM : name.equals("mangrove_swamp") ? Blocks.MUD
                : name.endsWith("peaks") || name.equals("snowy_slopes") || name.equals("ice_spikes") ? Blocks.SNOW_BLOCK
                : !name.isEmpty() || biome.hasPrecipitation() || biome.getBaseTemperature() < 0.15f ? Blocks.GRASS_BLOCK : Blocks.SAND;
        Block under = top == Blocks.GRASS_BLOCK || top == Blocks.MYCELIUM || top == Blocks.MUD ? Blocks.DIRT : top == Blocks.RED_SAND ? Blocks.TERRACOTTA : top == Blocks.SAND ? Blocks.SANDSTONE : top;
        return new Soil(top.defaultBlockState(), under.defaultBlockState(), top == Blocks.RED_SAND ? Blocks.TERRACOTTA.defaultBlockState() : deep);
    }

    /** The colours of a generated planet, by biome: its biomes are shared, so only its clients' copies have them. */
    private static Map<Biome, PlanetAir.Region> colours(ServerLevel in) {
        if (!(in instanceof dev.primordia.neoforge.worldgen.PlanetLevel planet)) return Map.of();
        var biomes = in.registryAccess().registryOrThrow(Registries.BIOME);
        Map<Biome, PlanetAir.Region> out = new HashMap<>();
        for (var region : PlanetAir.of(in.registryAccess(), planet.recipe()).regions()) out.put(biomes.get(region.biome()), region);
        return out;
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
    public static Optional<Land.Tile> forTestsTile(ServerLevel level, Land.Spot at) {
        Plot t = state.get().worlds.getOrDefault(level.dimension(), Map.of()).get(at);
        return t == null || t.sent == null ? Optional.empty() : Optional.of(Land.Tile.decode(t.sent));
    }
}
