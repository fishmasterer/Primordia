package dev.primordia.neoforge.progress;

import dev.primordia.core.companion.ArenaRules;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Arrays;

/**
 * Lays out an Overworld apex's lair as an arena ({@link ArenaRules}): a level floor, a ring of bone and the biome's own
 * stone with four gaps, and one thing inside to fight round. Built once, when a player first comes near. Only the land's
 * own blocks are changed: a column with anyone's work, a container or a claim on it is left as it stands.
 */
public final class Arenas {
    private Arenas() {}

    /** Thousands of blocks at once: clients are told, but the blocks round them aren't asked to react. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    /** Blocks of ground laid under the floor over a hole. */
    private static final int FILL = 8;
    /** Blocks left alone round anything a player built, so a house doesn't lose its log walls. */
    private static final int KEEP_ROUND = 2;
    /** One floor block in this many is a bare patch. */
    private static final int PATCH_EVERY = 9;

    /** The kind of lair here: a badlands one where the biome has none, like the apex that comes there. */
    private static ApexDesigns.Lair kind(ServerLevel level, BlockPos at) {
        ApexDesigns.Lair kind = ApexDesigns.Lair.of(level.getBiome(at));
        return kind == null ? ApexDesigns.Lair.BADLANDS : kind;
    }

    static BlockState ringStone(ServerLevel level, BlockPos at) {
        return ringStone(kind(level, at));
    }

    /** Whether the ring of any lair is made of this, beside its bones. */
    static boolean ringStone(BlockState s) {
        for (ApexDesigns.Lair kind : ApexDesigns.Lair.values()) if (s.is(ringStone(kind).getBlock())) return true;
        return false;
    }

    private static BlockState ringStone(ApexDesigns.Lair kind) {
        return switch (kind) {
            case JUNGLE, FOREST -> Blocks.MOSSY_COBBLESTONE.defaultBlockState();
            case SNOWY -> Blocks.PACKED_ICE.defaultBlockState();
            case PLAINS -> Blocks.HAY_BLOCK.defaultBlockState();
            case SWAMP -> Blocks.PACKED_MUD.defaultBlockState();
            case DESERT -> Blocks.CUT_SANDSTONE.defaultBlockState();
            case SAVANNA -> Blocks.SMOOTH_SANDSTONE.defaultBlockState();
            case BADLANDS -> Blocks.RED_TERRACOTTA.defaultBlockState();
            case COAST -> Blocks.PRISMARINE.defaultBlockState();
            case HILLS -> Blocks.COBBLESTONE.defaultBlockState();
            case REEF -> Blocks.BRAIN_CORAL_BLOCK.defaultBlockState();
            case CAVES -> Blocks.DRIPSTONE_BLOCK.defaultBlockState();
        };
    }

    private static BlockState earth(ApexDesigns.Lair kind) {
        return switch (kind) {
            case JUNGLE -> Blocks.ROOTED_DIRT.defaultBlockState();
            case FOREST -> Blocks.PODZOL.defaultBlockState();
            case PLAINS -> Blocks.GRASS_BLOCK.defaultBlockState();
            case SWAMP -> Blocks.MUD.defaultBlockState();
            case SNOWY -> Blocks.SNOW_BLOCK.defaultBlockState();
            case DESERT, COAST, REEF -> Blocks.SAND.defaultBlockState();
            case HILLS, CAVES -> Blocks.STONE.defaultBlockState();
            case SAVANNA, BADLANDS -> Blocks.COARSE_DIRT.defaultBlockState();
        };
    }

    /** What holes under the floor and beside it are filled with: something that stays up. */
    private static BlockState fill(ApexDesigns.Lair kind) { return kind == ApexDesigns.Lair.DESERT || kind == ApexDesigns.Lair.COAST ? Blocks.SANDSTONE.defaultBlockState() : earth(kind); }

    /** Builds the arena on the ground round {@code site} and returns its middle: the first free block above the floor. */
    public static BlockPos build(ServerLevel level, BlockPos site) {
        return build(level, site, kind(level, site));
    }

    /** The open sea's reef, in a sea a test made, with its highest water at {@code top}. */
    public static BlockPos forTestsReef(ServerLevel level, BlockPos site, int top) { return ReefArena.build(level, site, top); }

    /** The caves' hall, in rock a test made, with {@code floor} the middle block of its floor. */
    public static BlockPos forTestsHall(ServerLevel level, BlockPos floor) { return HallArena.build(level, floor); }

    /** The middle of a hall standing near here, or null. */
    @javax.annotation.Nullable
    public static BlockPos forTestsHallNear(ServerLevel level, int x, int z) { return HallArena.near(level, x, z); }

    public static BlockPos build(ServerLevel level, BlockPos site, ApexDesigns.Lair kind) {
        if (kind == ApexDesigns.Lair.CAVES) return HallArena.build(level, site);
        if (kind == ApexDesigns.Lair.REEF) return ReefArena.build(level, site);
        int r = ArenaRules.RADIUS;
        Kept kept = Kept.round(level, site, r + LairSites.SKIRT);
        BlockPos floor = site.atY(middleHeight(level, site, r, kept));
        if (kind == ApexDesigns.Lair.COAST) floor = floor.atY(Math.max(floor.getY(), level.getSeaLevel() - 1)); // half of a beach is sea
        BlockState stone = ringStone(kind), earth = earth(kind), fill = fill(kind);
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (Math.sqrt(x * x + z * z) > r + 0.5 || kept.at(x, z)) continue;
            levelColumn(level, floor.offset(x, 0, z), earth, fill);
            if (LairSites.ring(x, z, r)) {
                if (LairSites.gap(x, z)) continue;
                raise(level, floor.offset(x, 0, z), ArenaRules.RING_HEIGHT, LairSites.bone(x, z) ? Blocks.BONE_BLOCK.defaultBlockState() : stone);
            } else if (level.getRandom().nextInt(PATCH_EVERY) == 0) level.setBlock(floor.offset(x, 0, z), earth, QUIET);
        }
        switch (kind) {
            case BADLANDS -> pillars(level, floor, kept, ArenaRules.PILLAR_HEIGHT, stone);
            case JUNGLE -> {
                pillars(level, floor, kept, ArenaRules.TRUNK_HEIGHT, Blocks.JUNGLE_LOG.defaultBlockState());
                ferns(level, floor, kept, earth);
            }
            case FOREST -> pillars(level, floor, kept, ArenaRules.TRUNK_HEIGHT, Blocks.OAK_LOG.defaultBlockState());
            case SAVANNA -> pillars(level, floor, kept, ArenaRules.TRUNK_HEIGHT, Blocks.ACACIA_LOG.defaultBlockState());
            case HILLS -> pillars(level, floor, kept, ArenaRules.PILLAR_HEIGHT, Blocks.ANDESITE.defaultBlockState());
            case COAST -> {
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++)
                    if (ArenaRules.fallen(x, z) && !kept.at(x, z)) raise(level, floor.offset(x, 0, z), ArenaRules.FALLEN_HEIGHT, Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState());
            }
            case SNOWY -> {
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++)
                    if (ArenaRules.ridge(x, z) && !kept.at(x, z)) raise(level, floor.offset(x, 0, z), ArenaRules.RIDGE_HEIGHT, stone);
            }
            case DESERT, SWAMP, PLAINS -> {
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++)
                    if (ArenaRules.fallen(x, z) && !kept.at(x, z)) raise(level, floor.offset(x, 0, z), ArenaRules.FALLEN_HEIGHT, stone);
            }
            case REEF, CAVES -> {} // built above
        }
        LairSites.skirt(level, floor, r, fill, kept::at);
        return floor.above();
    }

    /** The height half the ground is above and half below, so as little as can be is dug or filled. */
    private static int middleHeight(ServerLevel level, BlockPos site, int r, Kept kept) {
        int[] all = new int[(2 * r + 1) * (2 * r + 1)];
        int n = 0;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++)
            if (x * x + z * z <= r * r && !kept.at(x, z)) all[n++] = LairSites.ground(level, site.getX() + x, site.getZ() + z);
        if (n == 0) return site.getY() - 1;
        Arrays.sort(all, 0, n);
        return all[n / 2];
    }

    /** Brings one column to the floor's height, keeping what the ground there is covered with. */
    private static void levelColumn(ServerLevel level, BlockPos floor, BlockState earth, BlockState fill) {
        int ground = LairSites.ground(level, floor.getX(), floor.getZ());
        BlockState cover = level.getBlockState(floor.atY(ground));
        if (cover.is(BlockTags.LOGS) || cover.is(BlockTags.ICE) || !cover.getFluidState().isEmpty() || !cover.isCollisionShapeFullBlock(level, floor.atY(ground))
                || earth.is(BlockTags.SAND) && !cover.is(BlockTags.SAND)) cover = earth; // the desert's apex digs, so its whole floor is sand
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, floor.getX(), floor.getZ()) - 1;
        for (int y = top; y > floor.getY(); y--)
            if (!level.getBlockState(floor.atY(y)).isAir()) level.setBlock(floor.atY(y), Blocks.AIR.defaultBlockState(), QUIET);
        for (int down = FILL; down > 0; down--) {
            BlockPos p = floor.below(down);
            if (level.getBlockState(p).canBeReplaced()) level.setBlock(p, fill, QUIET);
        }
        if (level.getBlockState(floor) != cover) level.setBlock(floor, cover, QUIET);
    }

    private static void raise(ServerLevel level, BlockPos floor, int height, BlockState block) {
        for (int up = 1; up <= height; up++) level.setBlock(floor.above(up), block, QUIET);
    }

    private static void pillars(ServerLevel level, BlockPos floor, Kept kept, int height, BlockState block) {
        for (int[] p : ArenaRules.PILLARS) {
            if (kept.at(p[0], p[1]) || kept.at(p[0] + 1, p[1]) || kept.at(p[0], p[1] + 1) || kept.at(p[0] + 1, p[1] + 1)) continue;
            for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) raise(level, floor.offset(p[0] + x, 0, p[1] + z), height, block);
        }
    }

    private static void ferns(ServerLevel level, BlockPos floor, Kept kept, BlockState earth) {
        int r = ArenaRules.RADIUS;
        BlockState fern = Blocks.LARGE_FERN.defaultBlockState();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (x * x + z * z > (r - 1) * (r - 1) || !ArenaRules.fern(x, z) || kept.at(x, z)) continue;
            BlockPos p = floor.offset(x, 0, z);
            if (!level.getBlockState(p).is(BlockTags.DIRT)) level.setBlock(p, earth, QUIET);
            level.setBlock(p.above(), fern.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), QUIET);
            level.setBlock(p.above(2), fern.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), QUIET);
        }
    }

    /** The columns round a site that are left as they are. */
    private record Kept(boolean[] columns, int r) {
        static Kept round(ServerLevel level, BlockPos site, int r) {
            Kept k = new Kept(new boolean[(2 * r + 1) * (2 * r + 1)], r);
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                BlockPos column = site.offset(x, 0, z);
                if (Claims.ownerAt(level.getServer(), level.dimension(), column).isPresent()) k.keep(x, z, 0);
                else if (!LairSites.wild(level, column.getX(), column.getZ())) k.keep(x, z, KEEP_ROUND);
            }
            return k;
        }

        private void keep(int x, int z, int round) {
            for (int dx = -round; dx <= round; dx++) for (int dz = -round; dz <= round; dz++)
                if (Math.abs(x + dx) <= r && Math.abs(z + dz) <= r) columns[(x + dx + r) * (2 * r + 1) + z + dz + r] = true;
        }

        boolean at(int x, int z) { return columns[(x + r) * (2 * r + 1) + z + r]; }
    }
}
