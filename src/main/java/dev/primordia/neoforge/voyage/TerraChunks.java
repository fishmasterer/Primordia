package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.TerraLook;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.ServerScoped;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Turns a planet's ground and air to suit its level ({@link TerraLook}), chunk by chunk as they load. Only the level is
 * kept for the planet; what each spot becomes follows from the planet's seed, so a chunk that was away, or thrown away
 * and made again, turns the same. Each turned chunk remembers the ground it had, and turns back if the planet does.
 *
 * <p>Ground anybody has built on or dug is left alone, and turning a chunk spends no time in it and puts no block
 * entity there, so a prune doesn't take it for a chunk somebody used. A chunk's spice vent is set the same way.
 */
public final class TerraChunks {
    private TerraChunks() {}

    static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Primordia.MODID);
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Turned>> TURNED = ATTACHMENTS.register("turned_ground",
            () -> AttachmentType.builder(() -> new Turned()).serialize(TerraChunks.TURNED_CODEC).build());

    /** A spice vent. It is part of the planet: it can't be dug up or moved. */
    public static final DeferredBlock<Block> VENT = Voyage.BLOCKS.register("spice_vent",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_ORANGE).strength(-1f, 3600000f)
                    .sound(SoundType.TUFF).lightLevel(s -> 9).noLootTable()) {
                @Override
                public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource r) {
                    level.addAlwaysVisibleParticle(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true,
                            pos.getX() + 0.3 + r.nextDouble() * 0.4, pos.getY() + 1, pos.getZ() + 0.3 + r.nextDouble() * 0.4, 0, 0.06, 0);
                }
            });

    private static final int NONE = Integer.MIN_VALUE;
    /** Nothing grows by itself this close to an Outpost block, where its plots and streets are. */
    static final int CLEAR = CityPlan.edge(dev.primordia.core.voyage.ColonyRules.RINGS);
    /** Time spent turning chunks in one tick of one planet. */
    private static final long BUDGET = 3_000_000;
    /** Change the block and tell the clients; no neighbour needs to react to ground turning. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** How a chunk's memory is saved. */
    static final Codec<Turned> TURNED_CODEC = dev.primordia.neoforge.save.Versioned.codec(Turned.CURRENT_CODEC, dev.primordia.neoforge.save.SaveFormats.TURNED_GROUND);

    /** The same, for {@code SaveFiles}. */
    public static Codec<?> savedAs() {
        return TURNED_CODEC;
    }

    /** What a chunk remembers. */
    static final class Turned {
        private static final Codec<Turned> CURRENT_CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("air", 0).forGetter(t -> t.air),
                Codec.INT.optionalFieldOf("ground", 0).forGetter(t -> t.ground),
                Codec.BOOL.optionalFieldOf("vent", false).forGetter(t -> t.vent),
                Codec.LONG.listOf().optionalFieldOf("used", List.of()).forGetter(t -> Arrays.stream(t.used).boxed().toList()),
                Codec.LONG.listOf().optionalFieldOf("shaped", List.of()).forGetter(t -> Arrays.stream(t.shaped).boxed().toList()),
                Codec.INT.listOf().optionalFieldOf("y", List.of()).forGetter(t -> t.y == null ? List.of() : Arrays.stream(t.y).boxed().toList()),
                Codec.INT.listOf().optionalFieldOf("was", List.of()).forGetter(t -> t.y == null ? List.of() : Arrays.stream(t.was).boxed().toList()),
                BlockState.CODEC.listOf().optionalFieldOf("palette", List.of()).forGetter(t -> List.copyOf(t.palette))
        ).apply(i, Turned::new));

        /** The level its air and its ground have been turned to. */
        int air, ground;
        boolean vent;
        /** One bit a column: somebody placed or broke a block there. */
        final long[] used = new long[4];
        /** Of those, the columns a ship shaped and nobody has touched since: a ship may shape them again ({@link Sculpting}). */
        final long[] shaped = new long[4];
        /** Where each column was turned, and what was there (an index into the palette). Null until one is. */
        int[] y, was;
        final List<BlockState> palette = new ArrayList<>();

        Turned() {}

        private Turned(int air, int ground, boolean vent, List<Long> used, List<Long> shaped, List<Integer> y, List<Integer> was, List<BlockState> palette) {
            this.air = air;
            this.ground = ground;
            this.vent = vent;
            for (int i = 0; i < 4 && i < used.size(); i++) this.used[i] = used.get(i);
            for (int i = 0; i < 4 && i < shaped.size(); i++) this.shaped[i] = shaped.get(i);
            if (y.size() == 256 && was.size() == 256) {
                this.y = y.stream().mapToInt(Integer::intValue).toArray();
                this.was = was.stream().mapToInt(Integer::intValue).toArray();
            }
            this.palette.addAll(palette);
        }

        boolean isUsed(int i) {
            return (used[i >> 6] & 1L << (i & 63)) != 0;
        }

        void use(int i) {
            used[i >> 6] |= 1L << (i & 63);
            shaped[i >> 6] &= ~(1L << (i & 63));
        }

        void shape(int i) {
            use(i);
            shaped[i >> 6] |= 1L << (i & 63);
        }

        boolean isShaped(int i) {
            return (shaped[i >> 6] & 1L << (i & 63)) != 0;
        }

        void remember(int i, int at, BlockState s) {
            if (y == null) {
                y = new int[256];
                was = new int[256];
                Arrays.fill(y, NONE);
            }
            int p = palette.indexOf(s);
            if (p < 0) {
                p = palette.size();
                palette.add(s);
            }
            y[i] = at;
            was[i] = p;
        }
    }

    /** One planet's loaded chunks, and those waiting to be looked at. */
    private static final class Queue {
        final LongLinkedOpenHashSet loaded = new LongLinkedOpenHashSet(), waiting = new LongLinkedOpenHashSet();
    }

    private static final ServerScoped<Map<ResourceKey<Level>, Queue>> queues = ServerScoped.of(HashMap::new); // memory-only: filled again as chunks load

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e) -> {
            if (!(e.getLevel() instanceof ServerLevel level) || !(e.getChunk() instanceof LevelChunk) || Planets.entryAt(level).isEmpty()) return;
            Queue q = queues.get().computeIfAbsent(level.dimension(), k -> new Queue());
            long at = e.getChunk().getPos().toLong();
            q.loaded.add(at);
            q.waiting.add(at);
        });
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e) -> {
            if (!(e.getLevel() instanceof ServerLevel level)) return;
            Queue q = queues.get().get(level.dimension());
            if (q == null) return;
            q.loaded.remove(e.getChunk().getPos().toLong());
            q.waiting.remove(e.getChunk().getPos().toLong());
        });
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e) -> {
            if (e.getLevel() instanceof ServerLevel level) work(level);
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> used(e.getLevel(), e.getPos()));
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> used(e.getLevel(), e.getPos()));
        // New air must not fill a planet with the overworld's animals and monsters: its life is what you bring.
        NeoForge.EVENT_BUS.addListener((FinalizeSpawnEvent e) -> {
            if (e.getSpawnType() != MobSpawnType.NATURAL && e.getSpawnType() != MobSpawnType.CHUNK_GENERATION) return;
            var type = e.getEntity().getType();
            if (!(e.getLevel() instanceof ServerLevel level) || !BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace().equals("minecraft")) return;
            if (Climates.stageAt(level) == TerraRules.Stage.BARREN) return;
            // Nor may paint: it is the planet's own species that follow it.
            boolean native_ = firstBiome(level, e.getEntity().blockPosition()).value().getMobSettings().getMobs(type.getCategory()).unwrap()
                    .stream().anyMatch(s -> s.type == type);
            if (!native_) e.setSpawnCancelled(true);
        });
    }

    /**
     * The biome wild creatures go by: what a ship painted here ({@link Tinting}), or else the one the spot had before its
     * planet was changed. Anywhere else, its biome.
     */
    public static Holder<Biome> nativeBiome(ServerLevel level, BlockPos pos) {
        return Tinting.painted(level, pos.getX(), pos.getZ()).orElseGet(() -> firstBiome(level, pos));
    }

    /** The biome a spot had before its planet was changed or painted. */
    public static Holder<Biome> firstBiome(ServerLevel level, BlockPos pos) {
        if (Planets.entryAt(level).isEmpty()) return level.getBiome(pos);
        return level.getUncachedNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ()));
    }

    /** Marks a column of a planet as somebody's: a colony's turning ground and a ship's sculpting leave it as it is. */
    public static void used(net.minecraft.world.level.LevelAccessor in, BlockPos pos) {
        if (!(in instanceof ServerLevel level) || Planets.entryAt(level).isEmpty() || !level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return;
        LevelChunk chunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        chunk.getData(TURNED.get()).use(column(pos.getX(), pos.getZ()));
        chunk.setUnsaved(true);
    }

    /** Whether somebody placed or broke a block on this column. Ground a ship shaped last is nobody's. */
    static boolean touched(LevelChunk chunk, int x, int z) {
        Turned t = chunk.getExistingData(TURNED.get()).orElse(null);
        return t != null && t.isUsed(column(x, z)) && !t.isShaped(column(x, z));
    }

    /** A ship shaped this column of a planet: from now on it stays as it is when the planet's level turns the rest. */
    static void shaped(LevelChunk chunk, int x, int z) {
        chunk.getData(TURNED.get()).shape(column(x, z));
        chunk.setUnsaved(true);
    }

    static int column(int x, int z) {
        return (z & 15) << 4 | x & 15;
    }

    /** Looks at every loaded chunk of a planet again: its level changed. */
    static void refresh(MinecraftServer server, String planetId) {
        Planets.get(planetId).ifPresent(p -> {
            Queue q = queues.get().get(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(p.dimension())));
            if (q == null) return;
            // Round its colonies first, where somebody may be watching it turn (VoyageMoments).
            List<Outpost> near = Climates.colonies(server, planetId);
            it.unimi.dsi.fastutil.longs.LongArrayList all = new it.unimi.dsi.fastutil.longs.LongArrayList(q.loaded);
            Map<Long, Double> away = new HashMap<>();
            for (long c : all) away.put(c, near.stream().mapToDouble(o -> o.distanceSq(ChunkPos.getX(c) * 16 + 8, ChunkPos.getZ(c) * 16 + 8)).min().orElse(0));
            all.sort((a, b) -> Double.compare(away.get(a), away.get(b)));
            q.waiting.clear();
            q.waiting.addAll(all);
        });
    }

    private static void work(ServerLevel level) {
        Queue q = queues.get().get(level.dimension());
        if (q == null || q.waiting.isEmpty()) return;
        var planet = Planets.entryAt(level);
        if (planet.isEmpty()) {
            q.waiting.clear();
            return;
        }
        long stop = System.nanoTime() + BUDGET;
        Planned plan = Planned.of(level, planet.get().getKey());
        do {
            long at = q.waiting.removeFirstLong();
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(at), ChunkPos.getZ(at));
            if (chunk != null) turn(level, chunk, plan);
        } while (!q.waiting.isEmpty() && System.nanoTime() < stop);
    }

    /** What a planet's chunks are to become, worked out once for a batch of them. */
    private record Planned(String planet, long seed, TerraLook look, int level, int climate, List<int[]> vents, List<Outpost> colonies, java.util.Set<Block> own) {
        static Planned of(ServerLevel level, String id) {
            MinecraftServer server = level.getServer();
            Climates.World w = Voyage.Data.get(server).climates.get(id);
            return new Planned(id, Climates.seed(server, id), Climates.look(server, id), w == null ? 0 : w.stage.ordinal(),
                    w == null || w.climate == null ? 0 : w.climate.resting() > 0 ? 1 : w.climate.level(), Climates.vents(server, id), Climates.colonies(server, id),
                    level instanceof PlanetLevel planet ? planet.ownGround() : java.util.Set.of());
        }

        /** Ground this planet is made of: what any may be, and on a generated one whatever its own recipe lays. */
        boolean ground(BlockState s) {
            return natural(s) || own.contains(s.getBlock());
        }

        /** Soil forms in a colony's land as soon as the climate allows, and stays after a slip, so there is somewhere to plant the first row. */
        int groundAt(ChunkPos at) {
            if (level > 0 || climate == 0) return level;
            double r = TerraRules.REACH + 12;
            for (Outpost o : colonies) if (o.distanceSq(at.getMiddleBlockX(), at.getMiddleBlockZ()) <= r * r) return 1;
            return 0;
        }

        /** Whether a colony's building stands, or is going up, on this column. */
        boolean built(int x, int z) {
            for (Outpost o : colonies) if (plot(o, x, z)) return true;
            return false;
        }

        boolean clear(int x, int z) {
            for (Outpost o : colonies) if (Math.abs(x - o.x()) <= CLEAR && Math.abs(z - o.z()) <= CLEAR) return true;
            return false;
        }
    }

    /** Whether a building of this colony stands, or is going up, on this column. */
    static boolean plot(Outpost o, int x, int z) {
        if (Math.abs(x - o.x()) > CLEAR || Math.abs(z - o.z()) > CLEAR) return false;
        for (TownBuilding.Placed b : o.buildings())
            for (CityPlan.Plot p : b.plots()) {
                int px = o.x() + p.minX(), pz = o.z() + p.minZ();
                if (x >= px && x < px + CityPlan.PLOT && z >= pz && z < pz + CityPlan.PLOT) return true;
            }
        return false;
    }

    static void turn(ServerLevel level, LevelChunk chunk, Planned plan) {
        // The planet's own doing: a chunk thrown away and made again turns the same, so this is nothing to keep.
        dev.primordia.neoforge.worldgen.PlanetChanges.byItself(level, () -> turnNow(level, chunk, plan));
    }

    private static void turnNow(ServerLevel level, LevelChunk chunk, Planned plan) {
        ChunkPos at = chunk.getPos();
        int air = plan.level, ground = plan.groundAt(at);
        int[] vent = null;
        for (int[] v : plan.vents) if (v[0] >> 4 == at.x && v[1] >> 4 == at.z) vent = v;
        Turned t = chunk.getExistingData(TURNED.get()).orElse(null);
        if (t == null && air == 0 && ground == 0 && vent == null) return;
        if (t == null) t = chunk.getData(TURNED.get());
        if (vent != null && !t.vent) setVent(level, chunk, t, vent, plan);
        if (t.air != air) turnAir(level, chunk, plan, air);
        if (t.ground != ground) turnGround(level, chunk, plan, t, ground);
        if (t.air == air && t.ground == ground) return;
        t.air = air;
        t.ground = ground;
        chunk.setUnsaved(true);
    }

    /** Lays a chunk's air again as it is turned now, with what is painted on it. */
    static void air(ServerLevel level, LevelChunk chunk) {
        int now = chunk.getExistingData(TURNED.get()).map(t -> t.air).orElse(0);
        turnAir(level, chunk, Planned.of(level, Planets.entryAt(level).orElseThrow().getKey()), now);
    }

    private static void turnAir(ServerLevel level, LevelChunk chunk, Planned plan, int to) {
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        var sampler = level.getChunkSource().randomState().sampler();
        List<Holder<Biome>> paint = Tinting.over(level, chunk);
        if (to == 0) chunk.fillBiomesFromNoise(paint == null ? source : (x, y, z, s) -> {
            Holder<Biome> on = Tinting.at(paint, x, z);
            return on != null ? on : source.getNoiseBiome(x, y, z, s);
        }, sampler);
        else {
            var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
            List<Holder<Biome>> airs = new ArrayList<>();
            for (int region = 0; region <= dev.primordia.core.terrain.Region.MOST; region++) {
                var biome = biomes.getHolder(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(plan.look.at(to, region).biome())));
                if (biome.isEmpty()) return;
                airs.add(biome.get());
            }
            chunk.fillBiomesFromNoise((x, y, z, s) -> {
                Holder<Biome> on = Tinting.at(paint, x, z);
                return on != null ? on : airs.get(PlanetLevel.region(source, x, z));
            }, sampler);
        }
        level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
    }

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    }

    private static void turnGround(ServerLevel level, LevelChunk chunk, Planned plan, Turned t, int to) {
        // Land somebody claimed keeps its blocks. A colony's own land isn't claimed.
        if (to > 0 && Claims.ownerAt(level.getServer(), level.dimension(), chunk.getPos().getMiddleBlockPosition(0)).isPresent()) return;
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            if (t.isUsed(i)) continue;
            int x = chunk.getPos().getMinBlockX() + (i & 15), z = chunk.getPos().getMinBlockZ() + (i >> 4);
            int roll = TerraLook.roll(plan.seed, x, z, 0), grows = TerraLook.roll(plan.seed, x, z, 1);
            int region = PlanetLevel.region(source, QuartPos.fromBlock(x), QuartPos.fromBlock(z));
            boolean known = t.y != null && t.y[i] != NONE;
            int y = known ? t.y[i] : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
            BlockState now = chunk.getBlockState(pos.set(x, y, z));
            if (known) {
                // It should be as it was left. If a tree, a fire or a creeper has been here since, it stays as it is.
                if (!now.is(block(plan.look.at(t.ground, region).groundAt(roll)).getBlock())) continue;
            } else {
                if (to == 0 || !plan.ground(now) || roof(chunk, pos, y) || plan.built(x, z)) continue;
                t.remember(i, y, now);
            }
            BlockState above = chunk.getBlockState(pos.set(x, y + 1, z));
            String grew = known && t.ground > 0 ? plan.look.at(t.ground, region).coverAt(grows) : "";
            if (above.is(Blocks.SNOW) && to > 0 || !grew.isEmpty() && above.is(block(grew).getBlock())) {
                level.setBlock(pos.immutable(), Blocks.AIR.defaultBlockState(), QUIET);
                above = Blocks.AIR.defaultBlockState();
            }
            level.setBlock(new BlockPos(x, y, z), to == 0 ? t.palette.get(t.was[i]) : block(plan.look.at(to, region).groundAt(roll)), QUIET);
            String cover = to == 0 ? "" : plan.look.at(to, region).coverAt(grows);
            BlockPos on = new BlockPos(x, y + 1, z);
            if (!cover.isEmpty() && above.isAir() && !plan.clear(x, z) && block(cover).canSurvive(level, on)) level.setBlock(on, block(cover), QUIET);
        }
        if (to == 0) {
            t.y = null;
            t.was = null;
            t.palette.clear();
        }
    }

    /** Air close under the top block: a roof or a bridge, not the ground. */
    private static boolean roof(LevelChunk chunk, BlockPos.MutableBlockPos pos, int y) {
        for (int d = 1; d <= 3; d++) if (chunk.getBlockState(pos.set(pos.getX(), y - d, pos.getZ())).isAir()) return true;
        return false;
    }

    /** Ground a planet is made of, never anything a player built with. */
    static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.SAND)
                || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.END_STONE) || s.is(Blocks.GRAVEL) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SANDSTONE)
                || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CALCITE) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.PACKED_ICE)
                // The planets' stamps and regions lay these (docs/planet-terrain-plan.md).
                || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.PACKED_MUD) || s.is(Blocks.SMOOTH_SANDSTONE) || s.is(Blocks.BLUE_ICE)
                || s.is(Blocks.SOUL_SAND) || s.is(Blocks.SOUL_SOIL);
    }

    /** Sets a chunk's vent in the ground with a ring of dark rock round it, all inside this one chunk. */
    private static void setVent(ServerLevel level, LevelChunk chunk, Turned t, int[] v, Planned plan) {
        t.vent = true;
        chunk.setUnsaved(true);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int x = v[0] + dx, z = v[1] + dz, i = column(x, z);
            int y = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
            BlockState there = chunk.getBlockState(pos.set(x, y, z));
            // The ring keeps to the planet's own rock; the vent itself stands on whatever ground is there.
            boolean fits = plan.ground(there) || dx == 0 && dz == 0 && !there.hasBlockEntity();
            if (y <= level.getMinBuildHeight() + 1 || t.isUsed(i) || !fits) continue;
            t.use(i);
            level.setBlock(new BlockPos(x, y, z), Blocks.SMOOTH_BASALT.defaultBlockState(), QUIET);
            if (dx == 0 && dz == 0) level.setBlock(new BlockPos(x, y + 1, z), VENT.get().defaultBlockState(), QUIET);
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Turns one chunk now, as its place in the queue would. */
    public static void forTestsTurn(ServerLevel level, ChunkPos at) {
        turn(level, level.getChunk(at.x, at.z), Planned.of(level, Planets.entryAt(level).orElseThrow().getKey()));
    }

    /** Drops what a chunk remembers, so tests leave none behind. */
    public static void forTestsForget(ServerLevel level, ChunkPos at) {
        level.getChunk(at.x, at.z).removeData(TURNED.get());
    }
}
