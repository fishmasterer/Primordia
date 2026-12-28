package dev.primordia.neoforge.progress;

import dev.primordia.core.arena.LairAura;
import dev.primordia.core.arena.LairDen;
import dev.primordia.core.arena.LairDen.Part;
import dev.primordia.core.arena.LairDen.Spot;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lays an apex's home ({@link LairDen}) over the ring of its lair, new or from an older save, once for each apex. It fills what is
 * empty and marks the land's own floor. A column that is claimed, or that holds anything a player made, is left alone, and so are
 * the ones beside it.
 */
public final class Dens {
    private Dens() {}

    /** On the apex, beside its lair: the {@link #LAID} its home was laid as. */
    private static final String TAG = "PrimordiaDen";
    /** Raise it to have every lair laid again after its plan changed. */
    private static final int LAID = 1;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    /** Columns left alone round anything a player made. */
    private static final int KEEP_ROUND = 2;
    /** How far down what stands on a slope is given a foot. */
    private static final int FOOT = 8;
    /** How far under a column's top it is looked at for what people built. */
    private static final int UNDER = 3;

    /** What rings and what stands in them were built of. Within a ring these are taken for the lair's own. */
    private static final Set<Block> RING = Set.of(Blocks.BONE_BLOCK, Blocks.HAY_BLOCK, Blocks.PACKED_ICE, Blocks.PACKED_MUD, Blocks.CUT_SANDSTONE, Blocks.SMOOTH_SANDSTONE,
            Blocks.PRISMARINE, Blocks.COBBLESTONE, Blocks.STRIPPED_SPRUCE_WOOD, Blocks.ANDESITE, Blocks.DRIPSTONE_BLOCK, Blocks.BRAIN_CORAL_BLOCK);

    /** The blocks of one land's home, in the order of {@link Part}. */
    private static BlockState block(ApexDesigns.Lair land, Part part) {
        if (part == Part.BONE) return Blocks.BONE_BLOCK.defaultBlockState();
        List<Block> b = switch (land) { //      MAIN, OTHER, TUFT, LIGHT, TORN, BED
            case PLAINS -> List.of(Blocks.HAY_BLOCK, Blocks.COARSE_DIRT, Blocks.HAY_BLOCK, Blocks.SHROOMLIGHT, Blocks.COARSE_DIRT, Blocks.HAY_BLOCK);
            case SNOWY -> List.of(Blocks.PACKED_ICE, Blocks.BLUE_ICE, Blocks.SNOW_BLOCK, Blocks.SEA_LANTERN, Blocks.PACKED_ICE, Blocks.STONE);
            case SWAMP -> List.of(Blocks.DARK_OAK_WOOD, Blocks.MUDDY_MANGROVE_ROOTS, Blocks.MOSS_BLOCK, Blocks.VERDANT_FROGLIGHT, Blocks.MUD, Blocks.PACKED_MUD);
            case JUNGLE -> List.of(Blocks.JUNGLE_WOOD, Blocks.MOSSY_COBBLESTONE, Blocks.JUNGLE_LEAVES, Blocks.SHROOMLIGHT, Blocks.ROOTED_DIRT, Blocks.MOSS_BLOCK);
            case FOREST -> List.of(Blocks.DARK_OAK_WOOD, Blocks.MOSSY_COBBLESTONE, Blocks.OAK_LEAVES, Blocks.VERDANT_FROGLIGHT, Blocks.PODZOL, Blocks.MOSS_BLOCK);
            case DESERT -> List.of(Blocks.CUT_SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.BONE_BLOCK, Blocks.SEA_LANTERN, Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE);
            case SAVANNA -> List.of(Blocks.ACACIA_WOOD, Blocks.COARSE_DIRT, Blocks.BONE_BLOCK, Blocks.SHROOMLIGHT, Blocks.PACKED_MUD, Blocks.HAY_BLOCK);
            case BADLANDS -> List.of(Blocks.RED_TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.BONE_BLOCK, Blocks.SHROOMLIGHT, Blocks.BROWN_TERRACOTTA, Blocks.BLACK_TERRACOTTA);
            case COAST -> List.of(Blocks.PRISMARINE, Blocks.DARK_PRISMARINE, Blocks.BONE_BLOCK, Blocks.SEA_LANTERN, Blocks.GRAVEL, Blocks.DARK_PRISMARINE);
            case HILLS -> List.of(Blocks.STONE, Blocks.ANDESITE, Blocks.COBBLED_DEEPSLATE, Blocks.SHROOMLIGHT, Blocks.GRAVEL, Blocks.COARSE_DIRT);
            case REEF -> List.of(Blocks.PRISMARINE, Blocks.PRISMARINE, Blocks.PRISMARINE, Blocks.SEA_LANTERN, Blocks.GRAVEL, Blocks.DARK_PRISMARINE);
            case CAVES -> List.of(Blocks.DRIPSTONE_BLOCK, Blocks.TUFF, Blocks.MOSS_BLOCK, Blocks.SHROOMLIGHT, Blocks.TUFF, Blocks.MOSS_BLOCK);
        };
        BlockState s = b.get(part.ordinal() - Part.MAIN.ordinal()).defaultBlockState();
        return s.hasProperty(LeavesBlock.PERSISTENT) ? s.setValue(LeavesBlock.PERSISTENT, true) : s;
    }

    /** Lays the home of an apex that has a ring and not yet a home, once all of the land about it is there. */
    public static void tend(CreatureEntity apex) {
        if (!(apex.level() instanceof ServerLevel level) || apex.getPersistentData().getInt(TAG) >= LAID || apex.land() == null) return;
        if (apex.bossUnstick().ring().ring() != ArenaRules.RADIUS) return;
        BlockPos lair = apex.bossUnstick().lair();
        int far = LairDen.REACH + KEEP_ROUND;
        if (lair == null || !level.hasChunksAt(lair.offset(-far, 0, -far), lair.offset(far, 0, far))) return;
        lay(level, lair.below(), apex.land());
        apex.getPersistentData().putInt(TAG, LAID);
    }

    /** Lays the home round {@code floor}, the middle block of the lair's floor. The same place always has the same one. */
    public static void lay(ServerLevel level, BlockPos floor, ApexDesigns.Lair land) {
        Map<Spot, Part> plan = LairDen.plan(LairAura.of(land.name()), floor.asLong());
        boolean[][] kept = kept(level, floor);
        int mid = kept.length / 2;
        plan.entrySet().stream().sorted(Comparator.comparingInt(e -> e.getKey().y())).forEach(e -> {
            Spot s = e.getKey();
            if (kept[s.x() + mid][s.z() + mid]) return;
            BlockPos p = floor.offset(s.x(), s.y(), s.z());
            BlockState was = level.getBlockState(p), is = block(land, e.getValue());
            if (e.getValue().floor()) {
                boolean solid = was.isCollisionShapeFullBlock(level, p) && !was.hasBlockEntity();
                if (solid && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) {
                    level.setBlock(p, is, QUIET);
                    if (!is.is(BlockTags.DIRT) && level.getBlockState(p.above()).getBlock() instanceof net.minecraft.world.level.block.BushBlock)
                        level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), QUIET);
                }
                return;
            }
            if (!was.canBeReplaced() && !was.is(BlockTags.LEAVES)) return;
            level.setBlock(p, is, QUIET);
            if (s.y() == 1 && Math.hypot(s.x(), s.z()) > ArenaRules.RADIUS + 0.5) foot(level, p, is);
        });
    }

    /** What stands beside the floor goes down to the ground. */
    private static void foot(ServerLevel level, BlockPos p, BlockState is) {
        for (int down = 1; down <= FOOT; down++) {
            BlockPos q = p.below(down);
            if (!level.getBlockState(q).canBeReplaced()) return;
            level.setBlock(q, is, QUIET);
        }
    }

    /** The columns that are left alone, by how far they are from the middle. */
    private static boolean[][] kept(ServerLevel level, BlockPos floor) {
        int r = LairDen.REACH + KEEP_ROUND, n = 2 * r + 1;
        boolean[][] out = new boolean[n][n];
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            BlockPos column = floor.offset(x, 0, z);
            boolean claimed = Claims.ownerAt(level.getServer(), level.dimension(), column).isPresent();
            if (!claimed && !made(level, column, Math.hypot(x, z) <= ArenaRules.RADIUS + 0.5)) continue;
            int round = claimed ? 0 : KEEP_ROUND;
            for (int dx = Math.max(-r, x - round); dx <= Math.min(r, x + round); dx++)
                for (int dz = Math.max(-r, z - round); dz <= Math.min(r, z + round); dz++) out[dx + r][dz + r] = true;
        }
        return out;
    }

    /** Whether a player made anything in this column from just under the floor up. Underground and in the sea only what is near the floor counts. */
    private static boolean made(ServerLevel level, BlockPos floor, boolean ring) {
        int high = Math.min(level.getHeight(Heightmap.Types.WORLD_SURFACE, floor.getX(), floor.getZ()) - 1, floor.getY() + LairDen.HIGH + UNDER);
        BlockPos.MutableBlockPos p = floor.mutable();
        for (int y = floor.getY() - UNDER; y <= high; y++) {
            BlockState s = level.getBlockState(p.setY(y));
            if (ring && RING.contains(s.getBlock())) continue;
            if (s.hasBlockEntity() || !LairSites.wild(s)) return true;
        }
        return false;
    }

    // ---- lairs from before rings were this wide ------------------------------------------------------------------------

    /**
     * Gives an apex from an older save a lair of today's: the ring it stands in, or one built where its small ring or it is. Asked for
     * those a player comes near who still has to deal with it.
     */
    public static void house(ServerLevel level, CreatureEntity apex) {
        BlockPos lair = apex.bossUnstick().lair();
        if (apex.land() == null || lair != null && apex.bossUnstick().ring().ring() == ArenaRules.RADIUS) return;
        BlockPos at = lair != null ? lair : apex.blockPosition();
        if (LairSites.ringNear(level, at.getX(), at.getZ(), Goals.LAIR_SEARCH, ArenaRules.RADIUS) == null) {
            BlockPos old = LairSites.ringNear(level, at.getX(), at.getZ(), Goals.LAIR_SEARCH, StageGoals.OLD_LAIR_RADIUS);
            if (old != null) LairSites.takeDown(level, old, StageGoals.OLD_LAIR_RADIUS, Arenas.ringStone(level, old));
        }
        Goals.Lair home = Goals.lair(level, at.getX(), at.getZ(), apex.land());
        BlockPos wakes = Goals.wakes(level, home.centre());
        LairSites.settle(level, apex, wakes, wakes, home.centre(), home.ring());
    }
}
