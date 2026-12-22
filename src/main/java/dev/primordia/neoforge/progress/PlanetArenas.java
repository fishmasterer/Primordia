package dev.primordia.neoforge.progress;

import com.mojang.logging.LogUtils;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.companion.ArenaRules.Arch;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What Selke's and Loft's Waymark floors are made into for the apexes that swim and fly ({@link ArenaRules}): a tide pool
 * with sandbars, and a shelf in the sky with arches and a ledge to catch whoever is thrown off. Laid over the floor
 * every new Waymark gets, and leaving claimed columns and people's work as that does.
 */
public final class PlanetArenas {
    private PlanetArenas() {}

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int R = ArenaRules.RADIUS;
    /** Past the ring by this much, land further below the floor than this counts as gone: the island has ended there. */
    private static final int GONE = LairSites.SKIRT + 3;

    public enum Kind {
        PLAIN, POOL, SHELF;

        /** The kind an apex's design (the file its planet names) is fought on. */
        public static Kind of(String apex) {
            return apex.equals(ApexDesigns.SELKE.toString()) ? POOL : apex.equals(ApexDesigns.LOFT.toString()) ? SHELF : PLAIN;
        }
    }

    /** Whether the Waymark at {@code at} already has this kind of floor. One found before these were built has a plain one, and keeps it. */
    public static boolean stands(ServerLevel level, BlockPos at, Kind kind) {
        if (kind == Kind.PLAIN) return true;
        int found = 0, all = 0;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            if (kind == Kind.POOL ? ArenaRules.depth(x, z) != ArenaRules.DEEPEST : ArenaRules.arch(x, z) != Arch.OPENING) continue;
            all++;
            if (kind == Kind.POOL ? !level.getFluidState(at.offset(x, -1, z)).isEmpty() : !level.getBlockState(at.offset(x, ArenaRules.ARCH_LEGS, z)).isAir()) found++;
        }
        return found * 2 > all;
    }

    /** Makes the plain floor round the Waymark at {@code at} into this kind. */
    public static void build(ServerLevel level, BlockPos at, Kind kind) {
        BlockPos floor = at.below();
        switch (kind) {
            case PLAIN -> {}
            case POOL -> {
                if (!pool(level, floor)) LogUtils.getLogger().info("The ground at {} can't hold a pool: its Waymark keeps a dry floor", at);
            }
            case SHELF -> {
                arches(level, floor);
                ledge(level, floor);
            }
        }
    }

    // ---- Selke ----------------------------------------------------------------------------------------------

    /** The pool, its sandbars and its shore, or false if somebody's work in or beside the water would let it out. */
    private static boolean pool(ServerLevel level, BlockPos floor) {
        boolean[][] taken = new boolean[2 * R + 1][2 * R + 1];
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > R + 0.5 || d <= 2.5 || !LairSites.taken(level, floor.offset(x, 0, z)) && !buried(level, floor.offset(x, 0, z))) continue;
            taken[x + R][z + R] = true;
            if (d > ArenaRules.SHORE + 1) continue;
            if (ArenaRules.depth(x, z) > 0 && buried(level, floor.offset(x, 0, z))) return false;
            for (int down = 0; down < ArenaRules.DEEPEST; down++) {
                BlockPos p = floor.offset(x, -down, z);
                if (!level.getBlockState(p).isCollisionShapeFullBlock(level, p)) return false;
            }
        }
        String biome = level.getBiome(floor).unwrapKey().map(k -> k.location().getPath()).orElse("");
        BlockState rock = (biome.contains("isles") ? Blocks.ANDESITE : biome.contains("deeps") ? Blocks.COBBLED_DEEPSLATE : Blocks.SANDSTONE).defaultBlockState();
        BlockState shore = rock.is(Blocks.SANDSTONE) ? Blocks.SAND.defaultBlockState() : rock;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            if (Math.sqrt(x * x + z * z) > R + 0.5 || taken[x + R][z + R]) continue;
            int depth = ArenaRules.depth(x, z);
            boolean plinth = x == 0 && z == 0;
            for (int down = ArenaRules.DEEPEST; down >= 0; down--) {
                BlockPos p = floor.offset(x, -down, z);
                level.setBlock(p, down < depth ? Blocks.WATER.defaultBlockState() : plinth ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : down == 0 ? shore : rock, QUIET);
            }
        }
        return true;
    }

    /** Whether something people made or filled lies in the ground the pool would be dug from. */
    private static boolean buried(ServerLevel level, BlockPos floor) {
        for (int down = 1; down <= ArenaRules.DEEPEST; down++) {
            BlockState s = level.getBlockState(floor.below(down));
            if (s.hasBlockEntity() || RivalCityWorld.made(s)) return true;
        }
        return false;
    }

    // ---- Loft -----------------------------------------------------------------------------------------------

    private static BlockState stone() { return Blocks.STONE.defaultBlockState(); }

    /** Four arches: whole ones only, so none where a column is somebody's. */
    private static void arches(ServerLevel level, BlockPos floor) {
        for (int qx = -1; qx <= 1; qx += 2) for (int qz = -1; qz <= 1; qz += 2) {
            boolean clear = true;
            for (int pass = 0; pass < 2 && clear; pass++)
                for (int x = 1; x <= R; x++) for (int z = 1; z <= R; z++) {
                    Arch a = ArenaRules.arch(x * qx, z * qz);
                    if (a == Arch.NONE) continue;
                    BlockPos p = floor.offset(x * qx, 0, z * qz);
                    if (pass == 0) clear &= !LairSites.taken(level, p);
                    else for (int up = a == Arch.LEG ? 1 : ArenaRules.ARCH_LEGS + 1; up <= ArenaRules.ARCH_LEGS + 1; up++) level.setBlock(p.above(up), stone(), QUIET);
                }
        }
    }

    /** A ledge along every edge near the ring where the island ends, with a way up from it. */
    private static void ledge(ServerLevel level, BlockPos floor) {
        int far = R + ArenaRules.LEDGE_WITHIN + ArenaRules.LEDGE_WIDE;
        // Looked at before any of it is laid. Null: nothing there to stand on.
        Integer[][] ground = new Integer[2 * far + 1][2 * far + 1];
        for (int x = -far; x <= far; x++) for (int z = -far; z <= far; z++) {
            if (Math.sqrt(x * x + z * z) <= R + 0.5) ground[x + far][z + far] = floor.getY();
            else {
                int y = LairSites.ground(level, floor.getX() + x, floor.getZ() + z);
                if (y >= floor.getY() - GONE) ground[x + far][z + far] = Math.min(y, floor.getY());
            }
        }
        for (int x = -far; x <= far; x++) for (int z = -far; z <= far; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > far || ground[x + far][z + far] != null || LairSites.taken(level, floor.offset(x, 0, z))) continue;
            int out = outside(ground, far, x, z, d);
            if (out == 0) continue;
            int[] edge = back(x, z, d, out);
            // Up onto the floor there is a stair at each of its four gaps; up onto open land, everywhere.
            boolean stair = Math.sqrt(edge[0] * edge[0] + edge[1] * edge[1]) > R + 0.5 || LairSites.gap(x, z);
            BlockPos p = floor.offset(x, 0, z).atY(ground[edge[0] + far][edge[1] + far] - ArenaRules.ledgeBelow(out, stair));
            for (int up = 0; up <= (out == ArenaRules.LEDGE_WIDE ? ArenaRules.LEDGE_RIM : 0); up++)
                if (level.getBlockState(p.above(up)).canBeReplaced()) level.setBlock(p.above(up), stone(), QUIET);
        }
    }

    /** The column {@code out} blocks back towards the middle. */
    private static int[] back(int x, int z, double d, int out) {
        double in = d - out;
        return new int[] {(int) Math.round(x * in / d), (int) Math.round(z * in / d)};
    }

    /** How far outside the island's edge this is, looking back towards the middle, or 0 if there is no edge near enough. */
    private static int outside(Integer[][] ground, int far, int x, int z, double d) {
        for (int out = 1; out <= ArenaRules.LEDGE_WIDE; out++) {
            int[] edge = back(x, z, d, out);
            if (ground[edge[0] + far][edge[1] + far] != null)
                return Math.sqrt(edge[0] * edge[0] + edge[1] * edge[1]) > R + ArenaRules.LEDGE_WITHIN ? 0 : out;
        }
        return 0;
    }
}
