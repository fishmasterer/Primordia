package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.Relation;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.core.voyage.Sculpt.Mode;
import dev.primordia.core.voyage.Sculpt.Refusal;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.wild.HerdNestBlockEntity;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Shaper and the River line at work ({@link Sculpt}): they move a planet's own blocks under the ship, a column at a
 * time, and every column is checked again just before it changes. What anybody built, claimed or settled stays, and so does what the
 * planet was made with. A town's Earthworks crew shapes its own land through {@link Crew}, by the same checks.
 *
 * <p>These are changes a player made, so {@code PlanetChanges} keeps their chunks through a prune, and each column is
 * marked in {@link TerraChunks} so the planet's level doesn't turn it afterwards.
 */
public final class Sculpting {
    private Sculpting() {}

    /** Time all sculpting together may take in one server tick. */
    private static final long BUDGET = 3_000_000;
    /** Change the block and wake the water beside it. No plant or fence needs to react: what grew here is moved by hand. */
    private static final int FLAGS = Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE;
    /** Blocks kept clear round a nest, a Trade Post, and a Waymark past its standing stones. */
    private static final int NEST_CLEAR = 12, TOWN_NEST_CLEAR = 3, CAMP_NEST_CLEAR = 1, POST_CLEAR = 16, WAYMARK_CLEAR = 6;
    /** Solid ground there must be under a column's top block before it may go down. */
    private static final int FLOOR = 8;

    /** Tests turn the server's option off without touching its config. */
    @Nullable public static Boolean forTestsOn;
    /** Tests that count columns go by the count alone, not by how fast the machine is. */
    private static boolean forTestsNoClock;

    /** What everyone's sculpting has used of this server tick, and what each player may still change in it. */
    private static final class Tick {
        int at = -1;
        long nanos;
        final Map<UUID, Sculpt.Allowance> players = new HashMap<>();
    }

    private static final ServerScoped<Tick> TICK = ServerScoped.of(Tick::new); // memory-only: it is about this tick alone

    // ---- what a ship remembers --------------------------------------------------------------------------------

    /** A ship's river, and how many times each kind of stroke has been over the ground, so taps make a hill as holding does. */
    static final class Site {
        int pass;
        /** The river's first point. */
        @Nullable BlockPos from;
        @Nullable Dig dig;
    }

    /** A channel being dug. */
    static final class Dig {
        final UUID by;
        final Scene scene;
        final List<Sculpt.Cut> cuts;
        final boolean spring;
        int next, done;

        Dig(UUID by, Scene scene, List<Sculpt.Cut> cuts, boolean spring) {
            this.by = by;
            this.scene = scene;
            this.cuts = cuts;
            this.spring = spring;
        }
    }

    /** One hold of the Shaper. */
    static final class Stroke {
        final Mode mode;
        final int radius, level;
        /** Columns changed since use went down, which is what is paid for. */
        int done;
        /** This pass: its middle, what is left of it, and how it has gone. */
        final List<int[]> left = new ArrayList<>();
        Scene scene;
        int x, z, moved;
        @Nullable Refusal no;
        long saidAt = Long.MIN_VALUE / 2;

        Stroke(Mode mode, int radius, int level) {
            this.mode = mode;
            this.radius = radius;
            this.level = level;
        }
    }

    // ---- the ground, on either side ---------------------------------------------------------------------------

    /** The y of a column's top block of ground: under water, leaves and plants. {@link Sculpt#NONE} where nothing is loaded. */
    public static int ground(Level level, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) return Sculpt.NONE;
        var chunk = level.getChunk(x >> 4, z >> 4);
        var pos = new BlockPos.MutableBlockPos();
        for (int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15); y >= level.getMinBuildHeight(); y--) {
            BlockState s = chunk.getBlockState(pos.set(x, y, z));
            if (s.blocksMotion() && !(s.getBlock() instanceof LeavesBlock)) return y;
        }
        return Sculpt.NONE;
    }

    /** What the sea is made of here: a block of its fluid, or air where there is none. */
    private static BlockState seaOf(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise ? noise.generatorSettings().value().defaultFluid() : Blocks.AIR.defaultBlockState();
    }

    /** The y of the sea's top block at a column, or {@link Sculpt#NONE} on a world without a sea. */
    public static int seaTop(ServerLevel level, int x, int z) {
        return seaOf(level).isAir() ? Sculpt.NONE : dev.primordia.neoforge.worldgen.Seas.level(level.getChunkSource().getGenerator(), x, z) - 1; // Level.getSeaLevel is 63 on every world
    }

    public static int forTestsSeaTop(ServerLevel level, int x, int z) {
        return seaTop(level, x, z);
    }

    private static BlockState stoneOf(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise ? noise.generatorSettings().value().defaultBlock() : Blocks.STONE.defaultBlockState();
    }

    // ---- where it may be done ---------------------------------------------------------------------------------

    /** Whether the server lets ships shape the ground at all. */
    static boolean on() {
        return forTestsOn != null ? forTestsOn : PrimordiaConfig.get(PrimordiaConfig.SHIP_SCULPTING);
    }

    /** A circle nobody may shape, and why. */
    private record Off(int x, int z, int radius, Refusal why) {
        boolean has(int px, int pz) {
            long dx = px - x, dz = pz - z;
            return dx * dx + dz * dz <= (long) radius * radius;
        }
    }

    /** What must be left alone in one world for one player, gathered once for each pass over the ground. */
    static final class Scene {
        final ServerLevel level;
        /** Who shapes it; for a town's crew the player who ordered it, or null once they are at work. */
        @Nullable final ServerPlayer p;
        /** The town whose crew this is, or null for a player in a ship. */
        @Nullable private final UUID crew;
        final boolean planet;
        final Set<Block> own;
        final BlockState stone, sea;
        private final List<Off> off = new ArrayList<>();
        private final List<Outpost> ownColonies = new ArrayList<>();
        /** Whose land each chunk is, and what the world built there. */
        private final Map<Long, Optional<Refusal>> land = new HashMap<>();
        private final Map<Long, List<BoundingBox>> structures = new HashMap<>();
        /** The ground in each chunk that is, or may be, somebody else's, as {x, z, x, z} from corner to corner. */
        private final Map<Long, List<int[]>> others = new HashMap<>();
        /** Nothing here may let fluid run: somebody else's ground is too near. */
        boolean dry;

        /** @param reach blocks from (x, z) this will be asked about */
        Scene(ServerLevel level, ServerPlayer p, int x, int z, int reach) {
            this(level, p, null, x, z, reach, NEST_CLEAR);
        }

        private Scene(ServerLevel level, @Nullable ServerPlayer p, @Nullable UUID crew, int x, int z, int reach, int nestClear) {
            this.level = level;
            this.p = p;
            this.crew = crew;
            MinecraftServer server = level.getServer();
            var here = Planets.entryAt(level);
            planet = here.isPresent();
            own = level instanceof PlanetLevel made ? made.ownGround() : Set.of();
            stone = stoneOf(level);
            sea = seaOf(level);
            String dim = Planets.dim(level);
            if (planet) {
                String id = here.get().getKey();
                Optional<UUID> town = crew != null ? Optional.of(crew) : RivalCities.townOf(server, p.getUUID()).map(Town::id);
                for (Outpost o : Climates.colonies(server, id)) {
                    if (!o.dim().equals(dim)) continue;
                    if (town.filter(o.town()::equals).isPresent()) {
                        ownColonies.add(o);
                        off.add(new Off(o.x(), o.z(), 3, Refusal.BUILT));
                    } else off.add(new Off(o.x(), o.z(), Sculpt.COLONY_CLEAR, Refusal.COLONY));
                }
                Voyage.Data.get(server).waymark(id).filter(s -> s.dim().equals(dim))
                        .ifPresent(s -> off.add(new Off(s.pos().getX(), s.pos().getZ(), PlanetLife.waymarkRing(level, s.pos()) + WAYMARK_CLEAR, Refusal.STRUCTURE)));
            }
            for (Voyage.Site s : Empires.Data.get(server).sites.values())
                if (s.dim().equals(dim)) off.add(new Off(s.pos().getX(), s.pos().getZ(), POST_CLEAR, Refusal.STRUCTURE));
            int far = reach + nestClear;
            for (int cx = x - far >> 4; cx <= x + far >> 4; cx++) for (int cz = z - far >> 4; cz <= z + far >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity b : chunk.getBlockEntities().values())
                    if (b instanceof NestBlockEntity || b instanceof HerdNestBlockEntity)
                        off.add(new Off(b.getBlockPos().getX(), b.getBlockPos().getZ(), nestClear, Refusal.STRUCTURE));
            }
        }

        /** Why this column's place rules it out, whatever its blocks are. */
        @Nullable Refusal place(int x, int z, int y) {
            if (crew == null && !on()) return Refusal.OFF;
            long at = ChunkPos.asLong(x >> 4, z >> 4);
            // One answer for the chunk, which holds as long as claims are whole chunks.
            Optional<Refusal> theirs = land.computeIfAbsent(at, k -> Optional.ofNullable(claim(new BlockPos(x, y, z))));
            if (theirs.isPresent()) return theirs.get();
            for (Off o : off) if (o.has(x, z)) return o.why();
            for (BoundingBox b : structures.computeIfAbsent(at, k -> boxes(new BlockPos(x, y, z))))
                // What lies deep underneath, such as a mine, is in nobody's way.
                if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ() && b.maxY() >= y - FLOOR) return Refusal.STRUCTURE;
            for (Outpost o : ownColonies) if (TerraChunks.plot(o, x, z)) return Refusal.BUILT;
            BlockPos pos = new BlockPos(x, y, z);
            return (p == null ? level.getWorldBorder().isWithinBounds(pos) : level.mayInteract(p, pos)) ? null : Refusal.CLAIMED;
        }

        @Nullable private Refusal claim(BlockPos pos) {
            MinecraftServer server = level.getServer();
            Optional<Claimant> owner = Claims.ownerAt(server, level.dimension(), pos);
            // A crew works its town's own land and no other, a member's own nest land included.
            if (crew != null) return owner.filter(new Claimant(Claimant.SETTLEMENT, crew)::equals).isPresent() ? null : Refusal.CLAIMED;
            if (owner.isEmpty()) return planet ? null : Refusal.HOME;
            boolean ours = Claims.relation(server, p.getUUID(), owner.get()) == Relation.MEMBER
                    && Claims.may(p, level.dimension(), pos, ClaimAction.BREAK) && Claims.may(p, level.dimension(), pos, ClaimAction.PLACE);
            return ours ? null : planet ? Refusal.CLAIMED : Refusal.HOME;
        }

        /**
         * Whether fluid at (x, z), or anywhere within {@code reach} of it, could run onto somebody else's ground: land that
         * isn't this player's to shape, or a column anybody touched outside their own claims. Ground that isn't loaded counts, as nobody can tell.
         */
        boolean floods(int x, int z, int reach) {
            int far = reach + (fluid().is(Blocks.LAVA) ? Sculpt.LAVA_CLEAR : Sculpt.WATER_CLEAR);
            for (int cx = x - far >> 4; cx <= x + far >> 4; cx++) for (int cz = z - far >> 4; cz <= z + far >> 4; cz++) {
                int fx = cx, fz = cz;
                for (int[] b : others.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> others(fx, fz))) {
                    long dx = Math.max(0, Math.max(b[0] - x, x - b[2])), dz = Math.max(0, Math.max(b[1] - z, z - b[3]));
                    if (dx * dx + dz * dz <= (long) far * far) return true;
                }
            }
            return false;
        }

        private List<int[]> others(int cx, int cz) {
            ChunkPos at = new ChunkPos(cx, cz);
            List<int[]> all = List.of(new int[]{at.getMinBlockX(), at.getMinBlockZ(), at.getMaxBlockX(), at.getMaxBlockZ()});
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            BlockPos middle = at.getMiddleBlockPosition(0);
            if (chunk == null || claim(middle) != null) return all;
            if (Claims.ownerAt(level.getServer(), level.dimension(), middle).isPresent()) return List.of(); // the player's own
            List<int[]> out = new ArrayList<>();
            for (int x = at.getMinBlockX(); x <= at.getMaxBlockX(); x++) for (int z = at.getMinBlockZ(); z <= at.getMaxBlockZ(); z++)
                if (TerraChunks.touched(chunk, x, z)) out.add(new int[]{x, z, x, z});
            return out;
        }

        /** What a river here is filled with: the sea's fluid, or water on a world without one. */
        BlockState fluid() {
            return sea.isAir() ? Blocks.WATER.defaultBlockState() : sea;
        }

        private List<BoundingBox> boxes(BlockPos pos) {
            List<BoundingBox> out = new ArrayList<>();
            var all = level.structureManager();
            all.getAllStructuresAt(pos).forEach((structure, refs) -> all.fillStartsForStructure(structure, refs, start -> start.getPieces().forEach(piece -> out.add(piece.getBoundingBox()))));
            return out;
        }

        /** Ground this world is made of. */
        boolean natural(BlockState s) {
            return TerraChunks.natural(s) || own.contains(s.getBlock()) || s.is(stone.getBlock());
        }
    }

    /** Whether a block is ground wherever it lies. */
    public static boolean ground(BlockState s) {
        return TerraChunks.natural(s);
    }

    /** What grows or lies by itself on the ground, and gives way. */
    private static boolean wild(BlockState s) {
        if (s.isAir() || s.getBlock() instanceof LiquidBlock) return true;
        if (s.hasBlockEntity() || s.getBlock() instanceof CropBlock || s.getBlock() instanceof SaplingBlock || !BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("minecraft")) return false;
        return s.canBeReplaced() || s.getBlock() instanceof BushBlock || s.is(BlockTags.FLOWERS) || s.getFluidState().isSource() && !s.blocksMotion();
    }

    /**
     * Why one column can't become {@code to} high with {@code water} standing on it, or null if it can.
     *
     * @param y  its ground now
     * @param to its ground after
     */
    @Nullable private static Refusal refusal(Scene s, LevelChunk chunk, int x, int z, int y, int to, int water) {
        Refusal place = s.place(x, z, y);
        if (place != null) return place;
        if (s.planet && TerraChunks.touched(chunk, x, z)) return Refusal.BUILT;
        for (BlockPos at : chunk.getBlockEntitiesPos()) if (at.getX() == x && at.getZ() == z) return Refusal.BUILT;
        var pos = new BlockPos.MutableBlockPos();
        // Everything that goes must be the planet's own, and what the new top rests on must be solid.
        for (int d = Math.min(y, to); d <= y; d++) if (!s.natural(chunk.getBlockState(pos.set(x, d, z)))) return Refusal.BUILT;
        if (to < y) {
            if (to - FLOOR <= s.level.getMinBuildHeight()) return Refusal.HOLLOW;
            for (int d = 1; d <= 2; d++) if (!chunk.getBlockState(pos.set(x, to - d, z)).blocksMotion()) return Refusal.HOLLOW;
        }
        if (s.dry && (water > to || to < y && beside(s.level, x, z, to + 1, y + 1))) return Refusal.FLOOD;
        int top = Math.max(Math.max(y, to), water);
        if (top + 2 >= s.level.getMaxBuildHeight()) return Refusal.HOLLOW;
        // One above the new top as well: a torch, a rail or a carpet stands on the ground it was put on.
        for (int u = y + 1; u <= top + 1; u++) {
            BlockState up = chunk.getBlockState(pos.set(x, u, z));
            if (!wild(up) && !(u > y + 1 && up.getBlock() instanceof LeavesBlock)) return Refusal.BUILT;
            if (u <= to && !wild(up)) return Refusal.BUILT;
        }
        // Nobody is buried, and nobody is left standing in a new lake.
        int from = Math.min(y, to) + 1, until = Math.max(to, water);
        if (until >= from && !s.level.getEntities((Entity) null, new AABB(x, from, z, x + 1, until + 1, z + 1), Sculpting::inTheWay).isEmpty()) return Refusal.OCCUPIED;
        return null;
    }

    /**
     * Makes one column {@code to} high, or says why it can't be. Ground that goes under the sea's height lets the sea in,
     * and ground that rises pushes it out.
     *
     * @param y its ground now
     */
    @Nullable private static Refusal shape(Scene s, LevelChunk chunk, int x, int z, int y, int to, boolean change) {
        int seaTop = seaTop(s.level, x, z), water = seaTop != Sculpt.NONE && to < seaTop && to < y ? seaTop : Sculpt.NONE;
        Refusal no = refusal(s, chunk, x, z, y, to, water);
        if (no == null && change) set(s, chunk, x, z, y, to, water, s.sea);
        return no;
    }

    /** Whether fluid stands beside a column between two heights, or on it, so that digging there would let it run. */
    private static boolean beside(ServerLevel level, int x, int z, int from, int to) {
        for (int y = from; y <= to; y++) {
            if (!level.getFluidState(new BlockPos(x, y, z)).isEmpty()) return true;
            for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) if (!level.getFluidState(new BlockPos(x, y, z).relative(side)).isEmpty()) return true;
        }
        return false;
    }

    /** People, creatures, vehicles and what hangs or stands about; not what is only lying or flying there. */
    private static boolean inTheWay(Entity e) {
        return !(e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof Projectile);
    }

    /** Makes one column {@code to} high, with fluid standing on it up to {@code water}. It has been checked. */
    private static void set(Scene s, LevelChunk chunk, int x, int z, int y, int to, int water, BlockState fluid) {
        ServerLevel level = s.level;
        WorldBreaker.built(level);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState top = chunk.getBlockState(pos.set(x, y, z)), cover = chunk.getBlockState(pos.set(x, y + 1, z));
        for (int u = y + 1; u <= Math.max(y, to) + 2; u++) {
            BlockState up = chunk.getBlockState(pos.set(x, u, z));
            if (!up.isAir() && !(up.getBlock() instanceof LeavesBlock) && !(up.getBlock() instanceof LiquidBlock) && wild(up)) level.setBlock(pos.immutable(), up.getFluidState().createLegacyBlock(), FLAGS);
        }
        for (int d = y; d > to; d--) level.setBlock(new BlockPos(x, d, z), d <= water ? fluid : Blocks.AIR.defaultBlockState(), FLAGS);
        for (int d = y; d < to; d++) level.setBlock(new BlockPos(x, d, z), s.stone, FLAGS);
        // An ore just laid bare is left to be mined.
        if (s.natural(chunk.getBlockState(pos.set(x, to, z))) || to > y) level.setBlock(new BlockPos(x, to, z), top, FLAGS);
        for (int u = to + 1; u <= water; u++) if (u > y) level.setBlock(new BlockPos(x, u, z), fluid, FLAGS);
        BlockPos on = new BlockPos(x, to + 1, z);
        if (water <= to && !cover.isAir() && cover.getFluidState().isEmpty() && !(cover.getBlock() instanceof DoublePlantBlock) && level.getBlockState(on).isAir() && cover.canSurvive(level, on))
            level.setBlock(on, cover, FLAGS);
        if (s.planet) TerraChunks.shaped(chunk, x, z);
    }

    // ---- time and energy --------------------------------------------------------------------------------------

    private static Tick now(ServerLevel level) {
        Tick t = TICK.get();
        int tick = level.getServer().getTickCount();
        if (t.at != tick) {
            t.at = tick;
            t.nanos = 0;
        }
        return t;
    }

    /**
     * Works through the ground while this player and this tick have any left. Each {@code one} says how many columns it
     * changed: none, or {@code each}. A ship pays for it in energy; a town's crew has none.
     */
    static int run(ServerLevel level, UUID who, @Nullable ShipEntity ship, int done, int each, java.util.function.BooleanSupplier more, java.util.function.IntSupplier one) {
        Tick t = now(level);
        Sculpt.Allowance mine = t.players.computeIfAbsent(who, k -> new Sculpt.Allowance());
        int left = mine.left(t.at), changed = 0;
        long start = System.nanoTime();
        int energy = ship == null ? Integer.MAX_VALUE : ShipTools.energy(ship);
        while (more.getAsBoolean() && changed < left && Sculpt.energy(done, changed + each) <= energy && (forTestsNoClock || t.nanos + System.nanoTime() - start < BUDGET)) changed += one.getAsInt();
        t.nanos += System.nanoTime() - start;
        mine.spend(changed);
        if (changed > 0 && ship != null) ShipTools.setEnergy(ship, energy - Sculpt.energy(done, changed));
        return changed;
    }

    /** Whether this is land of the player's own team, which is where a ship may change things on the home world. */
    static boolean ownLand(ServerPlayer p, ServerLevel level, BlockPos pos) {
        return Claims.ownerAt(level.getServer(), level.dimension(), pos).filter(o -> Claims.relation(level.getServer(), p.getUUID(), o) == Relation.MEMBER).isPresent();
    }

    static void say(ServerPlayer p, Refusal why) {
        String key = switch (why) {
            case OFF -> "voyage.sculpt.off";
            case HOME -> "voyage.sculpt.home";
            case CLAIMED -> "voyage.sculpt.claimed";
            case COLONY -> "voyage.sculpt.colony";
            case STRUCTURE -> "voyage.sculpt.structure";
            case BUILT -> "voyage.sculpt.built";
            case FLOOD -> "voyage.sculpt.flood";
            case OCCUPIED -> "voyage.sculpt.occupied";
            case HOLLOW -> "voyage.sculpt.hollow";
        };
        Notify.bar(p, Notify.Tone.NOTE, key);
    }

    @Nullable static Refusal worse(@Nullable Refusal a, @Nullable Refusal b) {
        return a == null ? b : b == null || a.ordinal() <= b.ordinal() ? a : b;
    }

    // ---- the Shaper -------------------------------------------------------------------------------------------

    static Stroke stroke(ServerPlayer p, ShipEntity ship, Mode mode) {
        BlockPos under = ship.blockPosition();
        return new Stroke(mode, Sculpt.radius(Deeds.rank(p)), ground(ship.level(), under.getX(), under.getZ()));
    }

    /** One tick of holding the Shaper. False ends it. */
    static boolean work(ServerLevel level, ShipEntity ship, ServerPlayer p, Stroke s) {
        if (s.left.isEmpty()) {
            // Reading the ground is part of the work, so it waits for a tick with time left too.
            Tick t = now(level);
            if (!forTestsNoClock && t.nanos >= BUDGET) return true;
            long start = System.nanoTime();
            begin(level, ship, p, s);
            t.nanos += System.nanoTime() - start;
        }
        s.done += run(level, p.getUUID(), ship, s.done, 1, () -> !s.left.isEmpty(), () -> {
            int[] at = s.left.removeFirst();
            LevelChunk chunk = level.getChunkSource().getChunkNow(at[0] >> 4, at[1] >> 4);
            int y = chunk == null ? Sculpt.NONE : ground(level, at[0], at[1]);
            if (y == Sculpt.NONE) return 0;
            Refusal no = shape(s.scene, chunk, at[0], at[1], y, y + at[2], true);
            if (no != null) {
                s.no = worse(s.no, no);
                return 0;
            }
            s.moved++;
            return 1;
        });
        if (!s.left.isEmpty()) return true;
        if (s.moved > 0) level.playSound(null, new BlockPos(s.x, ground(level, s.x, s.z), s.z), s.scene.stone.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.2f, 0.6f);
        else if (level.getGameTime() - s.saidAt >= 40) {
            s.saidAt = level.getGameTime();
            if (s.no != null) say(p, s.no);
            else if (s.mode == Mode.LEVEL || s.mode == Mode.SMOOTH) Notify.bar(p, Notify.Tone.NOTE, "voyage.sculpt.done");
        }
        return s.no != Refusal.OFF;
    }

    /** Reads the ground under the ship and works out what this pass changes. */
    private static void begin(ServerLevel level, ShipEntity ship, ServerPlayer p, Stroke s) {
        BlockPos under = ship.blockPosition();
        s.x = under.getX();
        s.z = under.getZ();
        s.moved = 0;
        s.no = null;
        s.scene = new Scene(level, p, s.x, s.z, s.radius);
        s.scene.dry = s.scene.floods(s.x, s.z, s.radius);
        Map<Long, Integer> seen = new HashMap<>();
        Sculpt.Ground ground = (dx, dz) -> seen.computeIfAbsent(ChunkPos.asLong(dx, dz), k -> ground(level, s.x + dx, s.z + dz));
        // The first pass that changes anything: one with nothing but the rim to do can be empty.
        for (int[] c : Sculpt.disc(s.radius)) {
            int by = Sculpt.change(s.mode, c[0], c[1], s.radius, ship.belt.ground.pass, s.level, ground);
            if (by != 0) s.left.add(new int[]{s.x + c[0], s.z + c[1], by});
        }
        ship.belt.ground.pass++;
    }

    // ---- a town's crew ------------------------------------------------------------------------------------------

    /**
     * One look at the ground round a town's site, for its Earthworks crew ({@code neoforge.civ.road.Shaping}). Everything a
     * ship may not touch a crew may not either, and it works on its town's own claimed land alone.
     */
    public static final class Crew {
        private final Scene scene;
        private final UUID town;

        /**
         * @param by    the player ordering the work, whose own rights are asked too; null once the crew is at it
         * @param reach blocks from (x, z) this will be asked about
         */
        public Crew(ServerLevel level, UUID town, @Nullable ServerPlayer by, int x, int z, int reach) {
            this(town, new Scene(level, by, town, x, z, reach, NEST_CLEAR), x, z, reach);
        }

        private Crew(UUID town, Scene scene, int x, int z, int reach) {
            this.town = town;
            this.scene = scene;
            scene.dry = scene.floods(x, z, reach);
        }

        /** The citizens levelling their own town ({@code TownGroundLayer}): they dig close to a nest of its people too. */
        public static Crew ofTown(ServerLevel level, UUID town, int x, int z, int reach) {
            return new Crew(town, new Scene(level, null, town, x, z, reach, TOWN_NEST_CLEAR), x, z, reach);
        }

        /** The kin levelling their own camp ({@code CampLeveller}), which may stand on their Nest. */
        public static Crew ofCamp(ServerLevel level, UUID tribe, int x, int z, int reach) {
            return new Crew(tribe, new Scene(level, null, tribe, x, z, reach, CAMP_NEST_CLEAR), x, z, reach);
        }

        /**
         * Lays one block on the ground under something that hangs over it, or says why not.
         *
         * @param y the lowest open block of the gap, on its ground
         */
        public Optional<Refusal> fill(int x, int y, int z) {
            BlockPos at = new BlockPos(x, y, z);
            LevelChunk chunk = scene.level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) return Optional.of(Refusal.HOLLOW);
            Refusal no = scene.place(x, z, y - 1);
            if (no != null) return Optional.of(no);
            BlockState have = chunk.getBlockState(at), under = chunk.getBlockState(at.below());
            if (!wild(have) || !scene.natural(under)) return Optional.of(Refusal.BUILT);
            if (!have.getFluidState().isEmpty()) return Optional.of(Refusal.FLOOD);
            if (!scene.level.getEntities((Entity) null, new AABB(at), Sculpting::inTheWay).isEmpty()) return Optional.of(Refusal.OCCUPIED);
            scene.level.setBlock(at, scene.planet ? scene.stone : Blocks.DIRT.defaultBlockState(), FLAGS);
            if (scene.planet) TerraChunks.shaped(chunk, x, z);
            return Optional.empty();
        }

        /** Why a column can't become {@code to} high, or empty if it can. */
        public Optional<Refusal> refusal(int x, int z, int to) {
            return at(x, z, to, false);
        }

        /** Makes a column {@code to} high, or says why it stays as it is. */
        public Optional<Refusal> shape(int x, int z, int to) {
            return at(x, z, to, true);
        }

        private Optional<Refusal> at(int x, int z, int to, boolean change) {
            LevelChunk chunk = scene.level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            int y = chunk == null ? Sculpt.NONE : ground(scene.level, x, z);
            if (y == Sculpt.NONE) return Optional.of(Refusal.HOLLOW);
            return y == to ? Optional.empty() : Optional.ofNullable(Sculpting.shape(scene, chunk, x, z, y, to, change));
        }

        /** Works while the tick has time left, within the same limits as a player's tools. {@code one} says how many columns it changed. */
        public int run(java.util.function.BooleanSupplier more, java.util.function.IntSupplier one) {
            return Sculpting.run(scene.level, town, null, 0, 1, more, one);
        }
    }

    // ---- the River line ---------------------------------------------------------------------------------------

    /** Use with the River line in hand: the first point, then the second. */
    static boolean point(ServerPlayer p, ShipEntity ship) {
        ServerLevel level = (ServerLevel) ship.level();
        Site site = ship.belt.ground;
        BlockPos here = ship.blockPosition();
        if (site.dig != null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.river.digging");
            return false;
        }
        if (site.from == null) {
            int y = ground(level, here.getX(), here.getZ());
            Refusal no = y == Sculpt.NONE ? Refusal.HOLLOW : new Scene(level, p, here.getX(), here.getZ(), 0).place(here.getX(), here.getZ(), y);
            if (no != null) {
                say(p, no);
                return false;
            }
            from(ship, here);
            Notify.bar(p, Notify.Tone.NEWS, "voyage.river.from", Sculpt.RIVER_MAX);
            return true;
        }
        BlockPos a = site.from;
        from(ship, null);
        BlockState sea = seaOf(level);
        if (level.dimensionType().ultraWarm() && (sea.isAir() || sea.is(Blocks.WATER))) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.river.dry");
            return false;
        }
        Sculpt.River river = Sculpt.river(a.getX(), a.getZ(), here.getX(), here.getZ(), Sculpt.riverHalf(Deeds.rank(p)), seaTop(level, a.getX(), a.getZ()), (x, z) -> ground(level, x, z));
        if (river.no().isPresent()) {
            String key = switch (river.no().get()) {
                case SHORT -> "voyage.river.short";
                case LONG -> "voyage.river.long";
                case HILL -> "voyage.river.hill";
                case NO_GROUND -> "voyage.river.no_ground";
            };
            Notify.bar(p, Notify.Tone.NOTE, key, Sculpt.RIVER_MAX);
            // Too far only means coming nearer: the first point stays.
            if (river.no().get() == Sculpt.NoRiver.LONG) from(ship, a);
            return false;
        }
        // All of it or none: half a river would only be a ditch.
        Scene scene = new Scene(level, p, (a.getX() + here.getX()) / 2, (a.getZ() + here.getZ()) / 2, Sculpt.RIVER_MAX / 2 + 3);
        Refusal no = null;
        for (Sculpt.Cut c : river.cuts()) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(c.x() >> 4, c.z() >> 4);
            int y = chunk == null ? Sculpt.NONE : ground(level, c.x(), c.z());
            Refusal why = y == Sculpt.NONE ? Refusal.HOLLOW : refusal(scene, chunk, c.x(), c.z(), y, Math.min(y, c.bed()), c.water());
            if (why != Refusal.OCCUPIED) no = worse(no, why);
            if (scene.floods(c.x(), c.z(), 0)) no = worse(no, Refusal.FLOOD);
        }
        if (no != null) {
            say(p, no);
            return false;
        }
        site.dig = new Dig(p.getUUID(), scene, river.cuts(), river.spring());
        Notify.bar(p, Notify.Tone.NEWS, river.spring() ? "voyage.river.spring" : "voyage.river.sea");
        return true;
    }

    /** Sets or clears the first point, and shows it to the crew. */
    private static void from(ShipEntity ship, @Nullable BlockPos at) {
        int sea = at == null ? Sculpt.NONE : seaTop((ServerLevel) ship.level(), at.getX(), at.getZ());
        ship.belt.ground.from = at;
        for (var e : ship.getPassengers())
            if (e instanceof ServerPlayer sp) Net.send(sp, new VoyagePayloads.RiverFrom(at != null, at == null ? 0 : at.getX(), at == null ? 0 : at.getZ(), sea));
    }

    /** Every tick of a ship: the river it is digging goes on, whichever tool is in hand. */
    static void tick(ServerLevel level, ShipEntity ship) {
        Dig d = ship.belt.ground.dig;
        if (d == null) return;
        if (!(level.getPlayerByUUID(d.by) instanceof ServerPlayer p) || p.getVehicle() != ship || !p.isAlive()) {
            ship.belt.ground.dig = null;
            return;
        }
        BlockState fluid = d.scene.fluid();
        d.done += run(level, d.by, ship, d.done, 1, () -> d.next < d.cuts.size(), () -> {
            Sculpt.Cut c = d.cuts.get(d.next++);
            LevelChunk chunk = level.getChunkSource().getChunkNow(c.x() >> 4, c.z() >> 4);
            int y = chunk == null ? Sculpt.NONE : ground(level, c.x(), c.z());
            if (y == Sculpt.NONE) return 0;
            int bed = Math.min(y, c.bed());
            if (refusal(d.scene, chunk, c.x(), c.z(), y, bed, c.water()) != null) return 0;
            set(d.scene, chunk, c.x(), c.z(), y, bed, c.water(), fluid);
            return 1;
        });
        if (d.next >= d.cuts.size()) {
            ship.belt.ground.dig = null;
            Notify.bar(p, Notify.Tone.NEWS, "voyage.river.done");
            level.playSound(null, ship.blockPosition(), net.minecraft.sounds.SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.5f, 0.7f);
        } else if (ShipTools.energy(ship) <= 0) {
            ship.belt.ground.dig = null;
            Notify.bar(p, Notify.Tone.DANGER, "voyage.river.no_energy");
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Works a ship's tools for this many ticks at once, each with a budget of its own as in the game. */
    public static void forTestsTicks(ShipEntity ship, int ticks) {
        for (int i = 0; i < ticks; i++) {
            TICK.get().players.clear();
            TICK.get().nanos = 0;
            forTestsNoClock = true;
            try {
                ShipTools.tick((ServerLevel) ship.level(), ship);
            } finally {
                forTestsNoClock = false;
            }
        }
    }

    /** Gives everyone's sculpting a tick's worth again, with no clock running (a crew's work done at once). */
    public static void forTestsFreshTick() {
        TICK.get().players.clear();
        TICK.get().nanos = 0;
    }

    /** Stands a planet's Waymark or its Trade Post somewhere, by name only, or takes it away again with null. */
    public static void forTestsStands(MinecraftServer server, String planet, boolean post, @Nullable Voyage.Site at) {
        var where = post ? Empires.Data.get(server).sites : Voyage.Data.get(server).waymarks;
        if (at == null) where.remove(planet);
        else where.put(planet, at);
    }

    /** Whether a column is one a ship shaped last. */
    public static boolean forTestsShaped(ServerLevel level, int x, int z) {
        LevelChunk chunk = level.getChunk(x >> 4, z >> 4);
        return !TerraChunks.touched(chunk, x, z) && chunk.getExistingData(TerraChunks.TURNED.get()).map(t -> t.isShaped(TerraChunks.column(x, z))).orElse(false);
    }

    /** Whether a ship is still digging. */
    public static boolean forTestsDigging(ShipEntity ship) {
        return ship.belt.ground.dig != null;
    }

    /** Why one column under a test's ship can't be raised, or empty. */
    public static Optional<Refusal> forTestsRefusal(ServerLevel level, ServerPlayer p, int x, int z) {
        int y = ground(level, x, z);
        return Optional.ofNullable(refusal(new Scene(level, p, x, z, 1), level.getChunk(x >> 4, z >> 4), x, z, y, y + 1, Sculpt.NONE));
    }
}
