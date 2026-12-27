package dev.primordia.neoforge.home;

import dev.primordia.core.galaxy.SiteShapes.Role;
import dev.primordia.core.home.HomeFindBook;
import dev.primordia.core.home.HomeFindShapes;
import dev.primordia.core.home.HomeFindShapes.Look;
import dev.primordia.core.home.HomeFindShapes.Work;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.home.HomeFinds.Kind;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the finds on the home world are, how they are drawn, and what each player sees of their working blocks.
 * A grid find is worked out from the world seed ({@link HomeFinds#spot}) and kept only if the land takes it: dry, flat
 * ground in a land biome, clear of villages, on a noise-made overworld. Old camps are read from the save, and finds put
 * down by the test command are kept in memory.
 */
public final class HomeFindsWorld {
    private HomeFindsWorld() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((ChunkWatchEvent.Sent e) -> show(e.getPlayer(), e.getLevel(), e.getChunk()));
    }

    /** A find in the world: its kind, its middle with y the first block above the ground there, its turn and its seed. */
    public record Placed(String key, Kind kind, int x, int y, int z, int turn, long seed) {
        public BlockPos centre() {
            return new BlockPos(x, y, z);
        }

        public boolean reaches(int px, int pz, int more) {
            int r = kind.reach() + more;
            return Math.abs(px - x) <= r && Math.abs(pz - z) <= r;
        }

        public double distance(double px, double pz) {
            return Math.hypot(px - x - 0.5, pz - z - 0.5);
        }
    }

    /** A working block of a find, where it is. {@code pos} is null for one lying in its column, until the column is read. */
    public record At(Placed find, Work work, int x, int z, @Nullable BlockPos pos) {}

    private static final ServerScoped<Map<String, Optional<Placed>>> grid = ServerScoped.of(ConcurrentHashMap::new); // memory-only: worked out from the seed
    private static final ServerScoped<Map<String, Placed>> placedForTests = ServerScoped.of(ConcurrentHashMap::new); // memory-only: the test command's finds, gone with a restart

    /** Whether a level has grid finds: the overworld, made by noise (not a flat or a test world). */
    static boolean gridded(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD && level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator;
    }

    /** Where the deal takes spawn to be: a world's start valley, found before any chunk is made, or else the world's middle. */
    private static int spawnX(ServerLevel level) {
        return dev.primordia.neoforge.start.StartWorld.valley(level).map(f -> f.start().x()).orElse(0);
    }

    private static int spawnZ(ServerLevel level) {
        return dev.primordia.neoforge.start.StartWorld.valley(level).map(f -> f.start().z()).orElse(0);
    }

    /** The cave find of a cell of the caves' own grid, if the rock is thick enough there. Safe on the threads that make ground. */
    static Optional<Placed> resolveCave(ServerLevel level, HomeFinds.Spot s) {
        String key = HomeFinds.CAVE_KEY + s.key();
        return grid.get().computeIfAbsent(level.getSeed() + "|" + key, k -> {
            int x = s.x(), z = s.z();
            if (dev.primordia.neoforge.start.StartWorld.keepsOff(level, x, z, s.kind().reach())) return Optional.empty();
            var gen = level.getChunkSource().getGenerator();
            var random = level.getChunkSource().randomState();
            int ground = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
            Optional<Integer> y = HomeFinds.caveY(level.getSeed(), s, ground);
            if (y.isEmpty()) return Optional.empty();
            if (gen.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y.get()), QuartPos.fromBlock(z), random.sampler())
                    .is(net.minecraft.world.level.biome.Biomes.DEEP_DARK)) return Optional.empty(); // the Warden's own
            return Optional.of(new Placed(key, s.kind(), x, y.get(), z, s.turn(), level.getSeed() ^ key.hashCode() * 0x9E3779B97F4A7C15L));
        });
    }

    /** The grid find of a cell, if the land took it. Safe on the threads that make ground. */
    static Optional<Placed> resolve(ServerLevel level, HomeFinds.Spot s) {
        return grid.get().computeIfAbsent(level.getSeed() + "|" + s.key(), k -> check(level, s));
    }

    private static Optional<Placed> check(ServerLevel level, HomeFinds.Spot s) {
        var source = level.getChunkSource();
        var gen = source.getGenerator();
        var random = source.randomState();
        int x = s.x(), z = s.z();
        if (dev.primordia.neoforge.start.StartWorld.keepsOff(level, x, z, s.kind().reach())) return Optional.empty();
        List<int[]> at = HomeFinds.samples();
        int[] heights = new int[at.size()];
        int wet = 0;
        for (int i = 0; i < at.size(); i++) {
            int floor = gen.getBaseHeight(x + at.get(i)[0], z + at.get(i)[1], Heightmap.Types.OCEAN_FLOOR_WG, level, random);
            int surface = gen.getBaseHeight(x + at.get(i)[0], z + at.get(i)[1], Heightmap.Types.WORLD_SURFACE_WG, level, random);
            if (surface > floor) {
                if (surface - floor < HomeFinds.SEA_DEEP) return Optional.empty(); // neither land nor sea enough
                wet++;
            }
            heights[i] = floor;
        }
        if (wet != 0 && wet != heights.length) return Optional.empty(); // a shore
        if (!HomeFinds.flat(heights)) return Optional.empty();
        int y = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
        Holder<Biome> biome = gen.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), random.sampler());
        if (wet > 0) {
            if (!biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_DEEP_OCEAN)) return Optional.empty();
            Kind kind = HomeFinds.sea(level.getSeed(), s).kind();
            return Optional.of(new Placed(s.key(), kind, x, y, z, s.turn(), level.getSeed() ^ s.key().hashCode() * 0x9E3779B97F4A7C15L));
        }
        if (!land(biome)) return Optional.empty();
        var villages = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).getHolder(BuiltinStructureSets.VILLAGES);
        if (villages.isPresent() && source.getGeneratorState().hasStructureChunkInRange(villages.get(), s.chunkX(), s.chunkZ(), HomeFinds.VILLAGE_CLEAR))
            return Optional.empty();
        return Optional.of(new Placed(s.key(), s.kind(), x, y, z, s.turn(), level.getSeed() ^ s.key().hashCode() * 0x9E3779B97F4A7C15L));
    }

    /** The overworld land biomes herd nests use: not sea, river or shore. */
    static boolean land(Holder<Biome> b) {
        return b.is(BiomeTags.IS_OVERWORLD) && !b.is(BiomeTags.IS_OCEAN) && !b.is(BiomeTags.IS_DEEP_OCEAN) && !b.is(BiomeTags.IS_RIVER) && !b.is(BiomeTags.IS_BEACH);
    }

    /** As {@link #near}, without those in the caves: what lies on the ground or the sea floor. */
    public static List<Placed> nearAbove(ServerLevel level, int x, int z, int reach) {
        List<Placed> out = near(level, x, z, reach);
        out.removeIf(p -> p.kind().layer == HomeFinds.Layer.CAVE);
        return out;
    }

    /** Every find whose blocks come within {@code reach} of a place in this level, at any height. */
    public static List<Placed> near(ServerLevel level, int x, int z, int reach) {
        List<Placed> out = new ArrayList<>();
        if (gridded(level)) {
            for (HomeFinds.Spot s : HomeFinds.near(level.getSeed(), x, z, reach, spawnX(level), spawnZ(level)))
                resolve(level, s).filter(p -> p.reaches(x, z, reach)).ifPresent(out::add);
            for (HomeFinds.Spot s : HomeFinds.nearCaves(level.getSeed(), x, z, reach)) resolveCave(level, s).ifPresent(out::add);
        }
        String dim = level.dimension().location().toString();
        for (Placed p : placedForTests.get().values()) if (p.reaches(x, z, reach) && testDim(p).equals(dim)) out.add(p);
        if (level.getServer() != null && level.getServer().isSameThread())
            for (HomeFindBook.OldCamp c : HomeFindsData.get(level.getServer()).get().camps()) {
                Placed p = camp(c);
                if (c.placed() && c.dim().equals(dim) && p.reaches(x, z, reach)) out.add(p);
            }
        return out;
    }

    /** The find at a place, if one's blocks reach it. */
    public static Optional<Placed> at(ServerLevel level, BlockPos pos) {
        return near(level, pos.getX(), pos.getZ(), 0).stream().min(java.util.Comparator.comparingDouble(p -> p.distance(pos.getX(), pos.getZ())));
    }

    /** The find with this key in a level, if it is there. */
    public static Optional<Placed> byKey(ServerLevel level, String key) {
        Placed t = placedForTests.get().get(key);
        if (t != null) return Optional.of(t);
        if (key.startsWith(HomeFindBook.OldCamp.PREFIX))
            return HomeFindsData.get(level.getServer()).get().camp(key).map(HomeFindsWorld::camp);
        boolean cave = key.startsWith(HomeFinds.CAVE_KEY);
        String[] cell = (cave ? key.substring(HomeFinds.CAVE_KEY.length()) : key).split(",");
        if (cell.length != 2 || !gridded(level)) return Optional.empty();
        try {
            if (cave) return resolveCave(level, HomeFinds.caveSpot(level.getSeed(), Integer.parseInt(cell[0]), Integer.parseInt(cell[1])));
            return resolve(level, HomeFinds.spot(level.getSeed(), Integer.parseInt(cell[0]), Integer.parseInt(cell[1]), spawnX(level), spawnZ(level)));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** The finds in a level that a player, or their tribe, has done something at. */
    public static List<Placed> visited(ServerPlayer p, ServerLevel level) {
        String dim = level.dimension().location().toString();
        HomeFindBook book = HomeFindsData.get(level.getServer()).get();
        Optional<java.util.UUID> tribe = HomeFindWork.tribeOf(p);
        List<Placed> out = new ArrayList<>();
        book.finds().forEach((key, f) -> {
            if (f.player(p.getUUID()) == 0 && tribe.map(f::tribe).orElse(0) == 0) return;
            if (key.startsWith(HomeFindBook.OldCamp.PREFIX) && book.camp(key).filter(c -> c.placed() && c.dim().equals(dim)).isEmpty()) return;
            byKey(level, key).ifPresent(out::add);
        });
        return out;
    }

    static Placed camp(HomeFindBook.OldCamp c) {
        return new Placed(c.key(), Kind.OLD_CAMP, c.x(), c.y(), c.z(), c.turn(), c.key().hashCode() * 0x9E3779B97F4A7C15L ^ c.x() * 31L ^ c.z());
    }

    /** Whether a place on the ground is within {@code more} blocks of a find's blocks: nothing is founded, nested or dug there. */
    public static boolean inFootprint(ServerLevel level, int x, int z, int more) {
        return !nearAbove(level, x, z, more).isEmpty();
    }

    /** Whether a place is too near a find to found a home: 48 blocks from one on the ground or the sea floor, 8 from a hollow. */
    public static boolean refusesFounding(ServerLevel level, BlockPos pos) {
        if (inFootprint(level, pos.getX(), pos.getZ(), HomeFinds.NO_FOUNDING)) return true;
        for (Placed p : near(level, pos.getX(), pos.getZ(), HomeFinds.CAVE_NO_FOUNDING))
            if (p.kind().layer == HomeFinds.Layer.CAVE && Math.abs(pos.getY() - p.y()) <= HomeFinds.LEVEL_WITH) return true;
        return false;
    }

    /** Whether a find's working blocks are really there: land made before its kind of find was, has none. */
    static boolean stands(ServerLevel level, Placed f) {
        for (At a : works(f)) {
            if (!level.hasChunk(a.x() >> 4, a.z() >> 4)) continue;
            BlockPos pos = column(level, a);
            if (pos != null && level.getBlockState(pos).is(HomeFindsSetup.HOME_FIND.get())) return true;
        }
        return false;
    }

    /** Blocks to the nearest find's middle within {@code reach}, or {@link Integer#MAX_VALUE}. */
    public static int distance(ServerLevel level, BlockPos pos, int reach) {
        double best = Double.MAX_VALUE;
        for (Placed p : nearAbove(level, pos.getX(), pos.getZ(), reach)) best = Math.min(best, p.distance(pos.getX(), pos.getZ()));
        return best == Double.MAX_VALUE ? Integer.MAX_VALUE : (int) best;
    }

    // ---- working blocks -------------------------------------------------------------------------------------------

    public static List<At> works(Placed f) {
        List<At> out = new ArrayList<>();
        for (Work w : HomeFindShapes.works(f.kind(), f.seed(), f.key(), f.turn()))
            out.add(new At(f, w, f.x() + w.x(), f.z() + w.z(), w.onGround() ? null : new BlockPos(f.x() + w.x(), f.y() + w.y(), f.z() + w.z())));
        return out;
    }

    /** Where a working block lying in its own column is, if it is there. */
    @Nullable
    static BlockPos column(Level level, At a) {
        if (a.pos() != null) return a.pos();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(a.x(), 0, a.z());
        boolean sea = a.find().kind().layer == HomeFinds.Layer.SEA;
        int top = sea ? a.find().y() + SEA_ROLL : level.getHeight(Heightmap.Types.WORLD_SURFACE, a.x(), a.z());
        for (int y = top + 1; y > top - (sea ? 2 * SEA_ROLL + 2 : 12); y--) {
            BlockState s = level.getBlockState(m.setY(y));
            if (s.is(HomeFindsSetup.HOME_FIND.get()) && s.getValue(HomeFindBlock.KIND).look == a.work().look()) return m.immutable();
        }
        return null;
    }

    /** How far over and under its middle a sea find's ground may lie. */
    private static final int SEA_ROLL = HomeFinds.FLAT + 2;

    /** The first water over the sea floor in a column near a sea find: under its own bones and shells, if they are there already. */
    private static int seaFloor(WorldGenLevel level, Placed f, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, 0, z);
        for (int y = f.y() + SEA_ROLL; y > f.y() - SEA_ROLL; y--) {
            BlockState s = level.getBlockState(m.setY(y));
            if (s.blocksMotion() && !s.is(Blocks.BONE_BLOCK) && !s.is(HomeFindsSetup.HOME_FIND.get())) return y + 1;
        }
        return f.y();
    }

    /** The working block of a find at a place, if that is one. */
    public static Optional<At> workAt(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!s.is(HomeFindsSetup.HOME_FIND.get())) return Optional.empty();
        Look look = s.getValue(HomeFindBlock.KIND).look;
        for (Placed f : near(level, pos.getX(), pos.getZ(), 2))
            for (At a : works(f)) {
                if (a.work().look() != look || a.x() != pos.getX() || a.z() != pos.getZ()) continue;
                if (a.pos() == null || a.pos().equals(pos)) return Optional.of(new At(f, a.work(), a.x(), a.z(), pos.immutable()));
            }
        return Optional.empty();
    }

    // ---- what each player sees ------------------------------------------------------------------------------------

    /** Whether a working block has something for a player still. */
    public static boolean open(ServerPlayer p, At a) {
        HomeFindBook.Find f = HomeFindsData.get(p.server).get().find(a.find().key());
        int bits = f.player(p.getUUID());
        return switch (a.work().look()) {
            case RIB, PLATE, BONE, SHELL, CRUST, CRYSTAL -> !HomeFinds.has(bits, HomeFinds.spotBit(a.work().spot()));
            case SKULL, HATCH, PAINTING -> !HomeFinds.has(bits, HomeFinds.SHARE_BIT);
            case CONSOLE -> !HomeFinds.has(bits, HomeFinds.CONSOLE_BIT);
            case NEST -> !HomeFinds.has(bits, HomeFinds.SETTLED_BIT);
            case CACHE -> HomeFindWork.tribeOf(p).map(t -> !HomeFinds.has(f.tribe(t), HomeFinds.SHARE_BIT)).orElse(true);
        };
    }

    /** Tells a player's client how the working blocks in a chunk look to them, where that isn't how they lie. */
    static void show(ServerPlayer p, ServerLevel level, LevelChunk chunk) {
        ChunkPos c = chunk.getPos();
        for (Placed f : near(level, c.getMiddleBlockX(), c.getMiddleBlockZ(), 8))
            for (At a : works(f)) {
                if (a.x() >> 4 != c.x || a.z() >> 4 != c.z) continue;
                BlockPos pos = column(level, a);
                if (pos == null || !level.getBlockState(pos).is(HomeFindsSetup.HOME_FIND.get())) continue;
                if (!open(p, new At(f, a.work(), a.x(), a.z(), pos))) show(p, pos, a.work().look(), false);
            }
    }

    static void show(ServerPlayer p, BlockPos pos, Look look, boolean open) {
        if (p.connection != null) p.connection.send(new ClientboundBlockUpdatePacket(pos, HomeFindBlock.of(look).setValue(HomeFindBlock.OPEN, open)));
    }

    /** Shows one again a tick on, after the game has told the client how the block really is. */
    static void showSoon(ServerPlayer p, At a) {
        ServerLevel level = p.serverLevel();
        WorldClock.later(p.server, 1, () -> {
            if (p.serverLevel() == level && a.pos() != null && level.isLoaded(a.pos()) && level.getBlockState(a.pos()).is(HomeFindsSetup.HOME_FIND.get()))
                show(p, a.pos(), a.work().look(), open(p, a));
        });
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    /** Draws the part of a find inside one chunk, or all of it when {@code clip} is null. Working blocks go last. */
    static void draw(WorldGenLevel level, Placed f, @Nullable ChunkPos clip) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int flags = Block.UPDATE_CLIENTS;
        Map<Long, Integer> floors = new java.util.HashMap<>(); // read before anything is put down in a column
        boolean sea = f.kind().layer == HomeFinds.Layer.SEA, cave = f.kind().layer == HomeFinds.Layer.CAVE, follows = HomeFindShapes.followsGround(f.kind());
        if (sea) for (At a : works(f))
            if (clip == null || a.x() >> 4 == clip.x && a.z() >> 4 == clip.z) floors.put(ChunkPos.asLong(a.x(), a.z()), seaFloor(level, f, a.x(), a.z()));
        HomeFindShapes.build(f.kind(), f.seed(), f.turn(), (dx, dy, dz, role) -> {
            int x = f.x() + dx, z = f.z() + dz;
            if (clip != null && (x >> 4 != clip.x || z >> 4 != clip.z)) return;
            int y = dy + (follows ? floors.computeIfAbsent(ChunkPos.asLong(x, z), k -> seaFloor(level, f, x, z)) : f.y());
            if (y <= level.getMinBuildHeight() || y >= level.getMaxBuildHeight() - 1) return;
            m.set(x, y, z);
            BlockState now = level.getBlockState(m);
            if (now.is(Blocks.BEDROCK) || now.hasBlockEntity() || now.is(HomeFindsSetup.HOME_FIND.get())) return;
            if (cave) {
                dig(level, f.kind(), role, m, now, flags);
                return;
            }
            BlockState block = sea ? seaBlock(role) : block(f.kind(), role);
            if (block == null) return;
            if (sea && role == Role.LIGHT) level.scheduleTick(m.immutable(), block.getBlock(), 20); // soul sand, which sends up its bubbles
            if (role == Role.AIR && !(now.canBeReplaced() || now.is(BlockTags.LEAVES) || now.isAir() || f.kind() == Kind.CRASHED_SHIP)) return;
            if (role == Role.SOIL && !(now.is(BlockTags.DIRT) || now.is(BlockTags.SAND) || now.is(Blocks.GRASS_BLOCK) || now.is(Blocks.GRAVEL) || now.is(Blocks.CLAY))) return;
            if (!now.getFluidState().isEmpty() && role == Role.AIR) return;
            level.setBlock(m, block, flags);
        });
        for (At a : works(f)) {
            if (clip != null && (a.x() >> 4 != clip.x || a.z() >> 4 != clip.z)) continue;
            int y;
            if (a.pos() != null) y = a.pos().getY();
            else if (sea) y = floors.get(ChunkPos.asLong(a.x(), a.z()));
            else {
                y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, a.x(), a.z());
                if (level.getBlockState(m.set(a.x(), y - 1, a.z())).canBeReplaced()) y--;
                if (!level.getFluidState(m.set(a.x(), y, a.z())).isEmpty()) continue;
            }
            level.setBlock(m.set(a.x(), y, a.z()), HomeFindBlock.of(a.work().look()), flags);
        }
    }

    /** What a sea find is made of. */
    @Nullable
    private static BlockState seaBlock(Role role) {
        return switch (role) {
            case BONE -> Blocks.BONE_BLOCK.defaultBlockState();
            case TRIM -> Blocks.CALCITE.defaultBlockState();
            case BAND -> Blocks.PINK_TERRACOTTA.defaultBlockState();
            case HULL -> Blocks.SMOOTH_QUARTZ.defaultBlockState();
            case SOIL -> Blocks.TUFF.defaultBlockState();
            case WALL -> Blocks.BLACKSTONE.defaultBlockState();
            case POST -> Blocks.BASALT.defaultBlockState();
            case LIGHT -> Blocks.SOUL_SAND.defaultBlockState();
            default -> null;
        };
    }

    /**
     * One block of a cave find. Only what a cave could have been worn through is hollowed out, so a mineshaft's planks or
     * a stronghold's bricks stay; its skin is made good only where water, lava or loose ground would come in.
     */
    private static void dig(WorldGenLevel level, Kind kind, Role role, BlockPos.MutableBlockPos at, BlockState now, int flags) {
        boolean wet = !now.getFluidState().isEmpty(), worn = now.isAir() || wet || now.canBeReplaced() || now.is(BlockTags.OVERWORLD_CARVER_REPLACEABLES)
                || now.is(net.neoforged.neoforge.common.Tags.Blocks.ORES);
        if (!worn) return;
        BlockState rock = (at.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
        BlockState put = switch (role) {
            case FOOTING -> wet || now.getBlock() instanceof net.minecraft.world.level.block.FallingBlock ? rock : null;
            case AIR -> Blocks.CAVE_AIR.defaultBlockState();
            case WALL -> rock;
            case SOIL -> Blocks.TUFF.defaultBlockState();
            case BONE -> Blocks.BONE_BLOCK.defaultBlockState();
            case TRIM -> Blocks.CALCITE.defaultBlockState();
            case GLASS -> Blocks.AMETHYST_BLOCK.defaultBlockState();
            case BAND -> Blocks.RED_TERRACOTTA.defaultBlockState();
            case METAL -> Blocks.BLACK_TERRACOTTA.defaultBlockState();
            case ORE -> Blocks.YELLOW_TERRACOTTA.defaultBlockState();
            case LIGHT -> kind == Kind.PAINTED_WALL ? Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false) : Blocks.AMETHYST_CLUSTER.defaultBlockState();
            default -> null;
        };
        if (put != null) level.setBlock(at, put, flags);
    }

    @Nullable
    private static BlockState block(Kind kind, Role role) {
        return switch (role) {
            case BONE -> Blocks.BONE_BLOCK.defaultBlockState();
            case TRIM -> Blocks.CALCITE.defaultBlockState();
            case SOIL -> Blocks.COARSE_DIRT.defaultBlockState();
            case AIR -> Blocks.AIR.defaultBlockState();
            case HULL -> Blocks.WHITE_CONCRETE.defaultBlockState();
            case BAND -> Blocks.CYAN_CONCRETE.defaultBlockState();
            case GLASS -> Blocks.TINTED_GLASS.defaultBlockState();
            case LIGHT -> kind == Kind.OLD_CAMP ? Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false) : Blocks.REDSTONE_LAMP.defaultBlockState();
            case WALL -> Blocks.COBBLESTONE.defaultBlockState();
            case POST -> Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
            case WOOD -> Blocks.SPRUCE_SLAB.defaultBlockState();
            default -> null;
        };
    }

    // ---- the test command's finds ---------------------------------------------------------------------------------

    private static String testDim(Placed p) {
        return p.key().substring(p.key().indexOf('@') + 1, p.key().lastIndexOf('#'));
    }

    /** Puts a find down whole with its middle here (y the first block above the ground), for the test command and game tests. */
    public static Placed placeForTest(ServerLevel level, Kind kind, BlockPos at, int turn) {
        String key = "test:" + kind.id() + "@" + level.dimension().location() + "#" + at.getX() + "," + at.getY() + "," + at.getZ();
        Placed p = new Placed(key, kind, at.getX(), at.getY(), at.getZ(), Math.floorMod(turn, 4), key.hashCode() * 0x9E3779B97F4A7C15L);
        placedForTests.get().put(key, p);
        draw(level, p, null);
        return p;
    }

    public static void forgetTestFinds() {
        placedForTests.get().clear();
    }

    /** For game tests: whether a player sees a working block open. */
    public static boolean forTestsOpen(ServerPlayer p, BlockPos pos) {
        return workAt(p.serverLevel(), pos).map(a -> open(p, a)).orElse(false);
    }
}
