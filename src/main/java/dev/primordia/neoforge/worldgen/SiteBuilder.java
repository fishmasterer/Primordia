package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.galaxy.PlanetSites;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SiteShapes;
import dev.primordia.core.voyage.adventure.SitePieces.At;
import dev.primordia.core.voyage.adventure.SitePieces.Cell;
import dev.primordia.core.voyage.adventure.SitePieces.Mat;
import dev.primordia.neoforge.save.WorldCodecs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Puts a ruin up on a planet for a while and takes it away again (adventures, docs/adventures.md). It is built from the
 * same {@link SiteShapes} as the planet's own, in the planet's own blocks, and none of it counts as somebody's change
 * ({@link PlanetChanges#byItself}).
 */
public final class SiteBuilder {
    private SiteBuilder() {}

    private static final int DEEPEST = 12, FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** What stood where a ruin was put up: {@code was} and {@code put} count into {@code blocks}, one for each place in {@code at}. */
    public record Undo(int x, int z, List<BlockState> blocks, List<Long> at, List<Integer> was, List<Integer> put) {
        public static final Codec<Undo> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("X").forGetter(Undo::x),
                Codec.INT.fieldOf("Z").forGetter(Undo::z),
                WorldCodecs.field(BlockState.CODEC.listOf(), "Blocks", List.of()).forGetter(Undo::blocks),
                WorldCodecs.field(Codec.LONG_STREAM.xmap(s -> s.boxed().toList(), (List<Long> l) -> l.stream().mapToLong(Long::longValue)), "At", List.of()).forGetter(Undo::at),
                WorldCodecs.field(Codec.INT_STREAM.xmap(s -> s.boxed().toList(), (List<Integer> l) -> l.stream().mapToInt(Integer::intValue)), "Was", List.of()).forGetter(Undo::was),
                WorldCodecs.field(Codec.INT_STREAM.xmap(s -> s.boxed().toList(), (List<Integer> l) -> l.stream().mapToInt(Integer::intValue)), "Put", List.of()).forGetter(Undo::put)
        ).apply(i, Undo::new));

        public Undo {
            blocks = List.copyOf(blocks);
            at = List.copyOf(at);
            was = List.copyOf(was);
            put = List.copyOf(put);
        }
    }

    /** The first free height over the ground here, as the planet makes it, whether or not the chunk is there; or nothing under water, or by a {@link dev.primordia.core.terrain.Rise}. */
    public static java.util.OptionalInt ground(PlanetLevel level, int x, int z) {
        for (var r : level.recipe().depth().rises()) if (r.covers(x, z)) return java.util.OptionalInt.empty();
        var gen = level.getChunkSource().getGenerator();
        var random = level.getChunkSource().randomState();
        int floor = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
        if (gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random) > floor) return java.util.OptionalInt.empty();
        return java.util.OptionalInt.of(floor);
    }

    /** Whether every chunk this far round a place is loaded. */
    public static boolean loaded(PlanetLevel level, int x, int z, int reach) {
        return each(x, z, reach, (cx, cz) -> level.getChunkSource().getChunkNow(cx, cz) != null);
    }

    /** Whether nobody has changed any of the loaded chunks this far round a place. */
    public static boolean untouched(PlanetLevel level, int x, int z, int reach) {
        return each(x, z, reach, (cx, cz) -> {
            LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
            return c == null || PlanetChanges.mark(c) == PlanetChanges.UNTOUCHED;
        });
    }

    private interface Chunks {
        boolean test(int cx, int cz);
    }

    private static boolean each(int x, int z, int reach, Chunks is) {
        for (int cx = x - reach >> 4; cx <= x + reach >> 4; cx++) for (int cz = z - reach >> 4; cz <= z + reach >> 4; cz++) if (!is.test(cx, cz)) return false;
        return true;
    }

    /** Puts a ruin up on this ground. Every chunk it reaches has to be loaded. */
    public static Undo raise(PlanetLevel level, Site site, int foot) {
        PlanetSites.Blocks with = PlanetSites.builders(level.recipe());
        Map<BlockPos, BlockState> want = new LinkedHashMap<>();
        SiteShapes.build(site, (dx, dy, dz, role) -> {
            BlockPos pos = new BlockPos(site.x() + dx, foot + dy, site.z() + dz);
            if (pos.getY() <= level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight()) return;
            BlockState now = level.getBlockState(pos);
            if (now.is(Blocks.BEDROCK) || now.hasBlockEntity()) return;
            BlockState block = block(with, role, site.turn());
            if (block == null || role == SiteShapes.Role.FILL && !now.canBeReplaced()) return;
            want.put(pos, block);
            if (role != SiteShapes.Role.FOOTING) return;
            for (int down = 1; down <= DEEPEST; down++) {
                BlockPos under = pos.below(down);
                if (!level.getBlockState(under).canBeReplaced()) return;
                want.put(under, block);
            }
        });
        return put(level, site.x(), site.z(), want);
    }

    /** Puts up an adventure's own site (docs/adventures.md, "Three ways in"). Every chunk it reaches has to be loaded. */
    public static Undo raise(PlanetLevel level, Map<At, Cell> site, int x, int foot, int z) {
        PlanetSites.Blocks with = PlanetSites.builders(level.recipe());
        Map<BlockPos, BlockState> want = new LinkedHashMap<>();
        site.forEach((at, cell) -> {
            BlockPos pos = new BlockPos(x + at.x(), foot + at.y(), z + at.z());
            if (!free(level, pos)) return;
            want.put(pos, block(with, cell));
            if (cell.mat() != Mat.FOOTING) return;
            for (int down = 1; down <= DEEPEST; down++) {
                BlockPos under = pos.below(down);
                if (site.containsKey(new At(at.x(), at.y() - down, at.z())) || !level.getBlockState(under).canBeReplaced() || !free(level, under)) return;
                want.put(under, block(with, cell));
            }
        });
        return put(level, x, z, want);
    }

    private static boolean free(PlanetLevel level, BlockPos pos) {
        BlockState now = level.getBlockState(pos);
        return pos.getY() > level.getMinBuildHeight() && pos.getY() < level.getMaxBuildHeight() && !now.is(Blocks.BEDROCK) && !now.hasBlockEntity();
    }

    /** Changes some of a site that stands, as when a way is opened. What a player has put there stays. Returns what to put back now. */
    public static Undo change(PlanetLevel level, Undo u, Map<At, Cell> to, int x, int foot, int z) {
        PlanetSites.Blocks with = PlanetSites.builders(level.recipe());
        List<BlockState> blocks = new ArrayList<>(u.blocks());
        Map<BlockState, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < blocks.size(); i++) index.putIfAbsent(blocks.get(i), i);
        List<Long> at = new ArrayList<>(u.at());
        List<Integer> was = new ArrayList<>(u.was()), put = new ArrayList<>(u.put());
        Map<Long, Integer> known = new java.util.HashMap<>();
        for (int i = 0; i < at.size(); i++) known.put(at.get(i), i);
        PlanetChanges.byItself(level, () -> to.forEach((spot, cell) -> {
            BlockPos pos = new BlockPos(x + spot.x(), foot + spot.y(), z + spot.z());
            BlockState now = level.getBlockState(pos), block = block(with, cell);
            if (now == block || !free(level, pos)) return;
            Integer i = known.get(pos.asLong());
            if (i != null && !now.isAir() && now.getFluidState().isEmpty() && !now.is(blocks.get(put.get(i)).getBlock())) return;
            if (i == null) {
                at.add(pos.asLong());
                was.add(index(index, blocks, now));
                put.add(index(index, blocks, block));
            } else put.set(i, index(index, blocks, block));
            level.setBlock(pos, block, FLAGS);
        }));
        return new Undo(u.x(), u.z(), blocks, at, was, put);
    }

    private static Undo put(PlanetLevel level, int x, int z, Map<BlockPos, BlockState> want) {
        List<BlockState> blocks = new ArrayList<>();
        Map<BlockState, Integer> index = new LinkedHashMap<>();
        List<Long> at = new ArrayList<>();
        List<Integer> was = new ArrayList<>(), put = new ArrayList<>();
        PlanetChanges.byItself(level, () -> want.forEach((pos, block) -> {
            BlockState now = level.getBlockState(pos);
            if (now == block) return;
            at.add(pos.asLong());
            was.add(index(index, blocks, now));
            put.add(index(index, blocks, block));
            level.setBlock(pos, block, FLAGS);
        }));
        return new Undo(x, z, blocks, at, was, put);
    }

    private static int index(Map<BlockState, Integer> index, List<BlockState> blocks, BlockState s) {
        return index.computeIfAbsent(s, k -> {
            blocks.add(k);
            return blocks.size() - 1;
        });
    }

    /** Whether every chunk a ruin was put up in is loaded, so it can be taken away whole. */
    public static boolean loaded(PlanetLevel level, Undo u) {
        for (long a : u.at()) if (level.getChunkSource().getChunkNow(BlockPos.getX(a) >> 4, BlockPos.getZ(a) >> 4) == null) return false;
        return true;
    }

    /** Whether what stands here is still what the ruin put here. */
    public static boolean isPut(Undo u, BlockPos pos, BlockState now) {
        if (Math.abs(pos.getX() - u.x()) > 32 || Math.abs(pos.getZ() - u.z()) > 32) return false;
        int i = u.at().indexOf(pos.asLong());
        return i >= 0 && now.is(u.blocks().get(u.put().get(i)).getBlock());
    }

    /** Takes a ruin away: the ground is as it was, but for what somebody has put there since. */
    public static void clear(PlanetLevel level, Undo u) {
        PlanetChanges.byItself(level, () -> {
            for (int i = u.at().size() - 1; i >= 0; i--) {
                BlockPos pos = BlockPos.of(u.at().get(i));
                BlockState now = level.getBlockState(pos), ours = u.blocks().get(u.put().get(i));
                if (!now.isAir() && !now.is(ours.getBlock()) && now.getFluidState().isEmpty()) continue;
                level.setBlock(pos, u.blocks().get(u.was().get(i)), FLAGS);
                // Water somebody let out of it by breaking a wall dries up.
                if (ours.is(Blocks.WATER)) for (Direction d : Direction.values()) {
                    var beside = level.getFluidState(pos.relative(d));
                    if (!beside.isEmpty() && !beside.isSource()) level.scheduleTick(pos.relative(d), beside.getType(), 5);
                }
            }
        });
    }

    /** The block for a part of a ruin, or null for what a ruin that is only visited has no use for. */
    private static BlockState block(PlanetSites.Blocks with, SiteShapes.Role role, int turn) {
        return switch (role) {
            case WALL, FOOTING, FILL -> StampPaintFeature.block(with.wall());
            case TRIM, USE -> StampPaintFeature.block(with.trim());
            case LIGHT -> StampPaintFeature.block(with.light());
            case BONE -> Blocks.BONE_BLOCK.defaultBlockState();
            case STEP -> StampPaintFeature.block(with.stairs()).setValue(StairBlock.FACING, switch (turn) {
                case 0 -> Direction.EAST;
                case 1 -> Direction.SOUTH;
                case 2 -> Direction.WEST;
                default -> Direction.NORTH;
            });
            case HULL -> Blocks.WHITE_CONCRETE.defaultBlockState();
            case BAND -> Blocks.CYAN_CONCRETE.defaultBlockState();
            case GLASS -> Blocks.TINTED_GLASS.defaultBlockState();
            case AIR -> Blocks.AIR.defaultBlockState();
            default -> null; // chests, water, ore and plants: none of the ruins adventures use has more than a chest
        };
    }

    private static BlockState block(PlanetSites.Blocks with, Cell cell) {
        return switch (cell.mat()) {
            case WALL, FOOTING -> StampPaintFeature.block(with.wall());
            case TRIM -> StampPaintFeature.block(with.trim());
            case LIGHT -> StampPaintFeature.block(with.light());
            case STEP -> StampPaintFeature.block(with.stairs()).setValue(StairBlock.FACING, side(cell.face()));
            case LADDER -> Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, side(cell.face()));
            case HULL -> Blocks.WHITE_CONCRETE.defaultBlockState();
            case BAND -> Blocks.CYAN_CONCRETE.defaultBlockState();
            case GLASS -> Blocks.TINTED_GLASS.defaultBlockState();
            case BONE -> Blocks.BONE_BLOCK.defaultBlockState();
            case METAL -> Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState();
            case EARTH -> Blocks.COARSE_DIRT.defaultBlockState();
            case ROOTS -> Blocks.ROOTED_DIRT.defaultBlockState();
            case WATER -> Blocks.WATER.defaultBlockState();
            case MAGMA -> Blocks.MAGMA_BLOCK.defaultBlockState();
            case ICE -> Blocks.PACKED_ICE.defaultBlockState();
            case SPORES -> Blocks.WARPED_WART_BLOCK.defaultBlockState();
            case GATE -> Blocks.WAXED_WEATHERED_COPPER.defaultBlockState();
            case BOULDER -> Blocks.SMOOTH_BASALT.defaultBlockState();
            case LAMP -> Blocks.WAXED_COPPER_BULB.defaultBlockState();
            case LAMP_LIT -> Blocks.WAXED_COPPER_BULB.defaultBlockState().setValue(net.minecraft.world.level.block.CopperBulbBlock.LIT, true);
            case AIR -> Blocks.AIR.defaultBlockState();
        };
    }

    private static Direction side(int quarter) {
        return switch (quarter) {
            case 0 -> Direction.EAST;
            case 1 -> Direction.SOUTH;
            case 2 -> Direction.WEST;
            default -> Direction.NORTH;
        };
    }
}
