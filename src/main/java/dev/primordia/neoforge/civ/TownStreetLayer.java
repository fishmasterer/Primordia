package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Optional;

/**
 * The citizens lay the town's streets ({@link TownStreets}): every 5 seconds, a few avenue and street blocks on the
 * town's own land turn to the size's surface, nearest the Hall first. A street follows the ground a block at a time,
 * cutting a little into rises and building over dips, with a slab on each step; it bridges water with a deck and clears
 * the tree trunks in its way. Only natural ground and lower streets change, so a player's own paving and buildings
 * are left alone.
 */
public final class TownStreetLayer {
    private TownStreetLayer() {}

    static void lay(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) {
            int[] at = {FROM.get().getOrDefault(t.id(), 0)};
            layFor(server, t, TownStreets.BLOCKS_PER_PASS, at, LOOK);
            FROM.get().put(t.id(), at[0]);
        }
    }

    /** The most columns looked at in a pass, so that a great town's streets take several and no tick is long. */
    private static final int LOOK = 2500;
    /** The column each town's next pass starts at. */
    private static final ServerScoped<java.util.Map<java.util.UUID, Integer>> FROM = ServerScoped.of(java.util.HashMap::new); // memory-only: they start from the Hall again
    /** The place of each column in {@link TownStreets#cells}, by rings. */
    private static final ServerScoped<java.util.Map<Integer, java.util.Map<Long, Integer>>> ORDER = ServerScoped.of(java.util.HashMap::new); // memory-only: worked out from the plan

    /** How far above and below the Hall a street column is looked at. */
    static final int RANGE = 24;
    /** Headroom cleared of leaves and plants over a street. */
    static final int HEADROOM = 3;

    /** Lays up to {@code budget} blocks for one town; returns how many went down. */
    public static int layFor(MinecraftServer server, Town town, int budget) {
        return layFor(server, town, budget, new int[] {0}, Integer.MAX_VALUE);
    }

    /** As above, on {@code look} columns from {@code from[0]} on, where the next pass's first is put: 0 after the last. */
    private static int layFor(MinecraftServer server, Town town, int budget, int[] from, int look) {
        int first = from[0];
        from[0] = 0;
        int citizens = Towns.sizeState(server, town).citizens();
        if (citizens == 0) return 0;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(town.hall().dim())));
        if (level == null) return 0;
        CitySize size = Towns.size(server, town);
        int tier = TownStreets.tier(size, town.level());
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        int laid = 0;
        List<int[]> cells = TownStreets.cells(size.rings);
        java.util.Map<Long, Integer> order = ORDER.get().computeIfAbsent(size.rings, r -> {
            java.util.Map<Long, Integer> m = new java.util.HashMap<>();
            for (int i = 0; i < cells.size(); i++) m.put(key(cells.get(i)[0], cells.get(i)[1]), i);
            return m;
        });
        for (int i = first; i < cells.size(); i++) {
            if (laid >= budget || i - first >= look) {
                from[0] = i;
                break;
            }
            int[] c = cells.get(i);
            int x = hall.getX() + c[0], z = hall.getZ() + c[1];
            if (!level.hasChunkAt(new BlockPos(x, hall.getY(), z))) continue;
            if (Claims.ownerAt(server, level.dimension(), new BlockPos(x, hall.getY(), z)).filter(land::equals).isEmpty()) continue;
            if (!TownGroundLayer.ready(server, town, Math.max(Math.abs(c[0]), Math.abs(c[1])))) break; // the rest lies further out
            if (layOne(level, hall, tier, c, i, order)) {
                laid++;
                TownGroundLayer.show(level, town.id(), level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)), dev.primordia.core.anim.Activity.PAVE);
            }
        }
        return laid;
    }

    static long key(int dx, int dz) {
        return ((long) dx << 32) ^ (dz & 0xffffffffL);
    }

    /** One street column, read from the top: its surface, whether that is water, and whether a tree trunk stands on it. */
    record Column(int top, BlockState state, boolean water, boolean trunk) {
        String id() {
            return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        }
    }

    static boolean ours(BlockState s) {
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        for (int t = 0; t <= 2; t++) if (TownStreets.slab(t).equals(id)) return true;
        return false;
    }

    /** Reads a column down from the canopy: through air, plants, leaves, a tree's trunk and our own slabs. */
    static Optional<Column> survey(ServerLevel level, int x, int z, int hallY) {
        int y = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, hallY + RANGE);
        boolean canopy = false, trunk = false;
        for (; y >= hallY - RANGE; y--) {
            BlockPos at = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(at);
            if (s.isAir() || ours(s) || Overhangs.at(level, at)) continue;
            if (s.is(BlockTags.LEAVES)) { canopy = true; continue; }
            if (s.is(BlockTags.LOGS) && canopy) { trunk = true; continue; } // a tree's trunk, not a log wall
            if (s.canBeReplaced() && s.getFluidState().isEmpty()) continue; // grass, flowers, snow layers
            boolean water = s.is(Blocks.WATER);
            return Optional.of(new Column(y, s, water, trunk));
        }
        return Optional.empty();
    }

    /** The street height of a laid column, or empty: a street block or a bridge deck on its top. */
    static Optional<Integer> streetAt(ServerLevel level, int x, int z, int hallY) {
        return survey(level, x, z, hallY).filter(col -> {
            String id = col.id();
            if (TownStreets.tierOf(id) >= 0) return true;
            for (int t = 0; t <= 2; t++) if (TownStreets.deck(t).equals(id)) return true;
            return false;
        }).map(Column::top);
    }

    static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    }

    /** Lays one street column if it needs it. Returns whether anything changed. */
    static boolean layOne(ServerLevel level, BlockPos hall, int tier, int[] c, int index, java.util.Map<Long, Integer> order) {
        int x = hall.getX() + c[0], z = hall.getZ() + c[1];
        Optional<Column> col = survey(level, x, z, hall.getY());
        if (col.isEmpty()) return false;
        Column here = col.get();
        String id = here.id();
        if (TownStreets.tierOf(id) >= tier || id.equals(TownStreets.deck(tier))) return false; // done
        // The laid neighbour nearer the Hall that this block follows; the plaza's edge is the Hall's ground.
        Integer prev = null;
        int[] near = null;
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int nx = c[0] + d[0], nz = c[1] + d[1];
            Integer o = order.get(key(nx, nz));
            if (o != null && o < index) {
                Optional<Integer> h = streetAt(level, hall.getX() + nx, hall.getZ() + nz, hall.getY());
                if (h.isPresent()) { prev = h.get(); near = new int[]{nx, nz}; break; }
            } else if (o == null && Math.max(Math.abs(nx), Math.abs(nz)) <= dev.primordia.core.civ.CityPlan.PLAZA) {
                prev = hall.getY() - 1;
            }
        }
        Optional<TownStreets.Step> step = TownStreets.step(here.top(), here.water(), prev, hall.getY() - 1);
        if (step.isEmpty()) return false;
        int y = step.get().y();
        if (step.get().bridge()) {
            BlockPos deck = new BlockPos(x, y, z);
            BlockState at = level.getBlockState(deck);
            if (!at.isAir() && !at.is(Blocks.WATER)) return false;
            level.setBlockAndUpdate(deck, block(TownStreets.deck(tier)));
        } else {
            if (y == here.top()) {
                if (!TownStreets.replaces(id, tier)) return false; // a player's block, or this tier already
            } else if (y < here.top()) {
                for (int yy = y; yy <= here.top(); yy++)
                    if (!TownStreets.natural(BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(x, yy, z)).getBlock()).toString())) return false;
                for (int yy = y + 1; yy <= here.top(); yy++) level.setBlockAndUpdate(new BlockPos(x, yy, z), Blocks.AIR.defaultBlockState());
            } else {
                if (!TownStreets.natural(id)) return false; // never build over a player's work
                for (int yy = here.top() + 1; yy < y; yy++) level.setBlockAndUpdate(new BlockPos(x, yy, z), block(TownStreets.fill(tier)));
            }
            level.setBlockAndUpdate(new BlockPos(x, y, z), block(TownStreets.block(tier)));
        }
        clearAbove(level, x, y, z, here.trunk());
        // A one-block step gets a slab on its low side.
        if (prev != null && near != null) {
            int nx = hall.getX() + near[0], nz = hall.getZ() + near[1];
            if (TownStreets.needsSlab(y, prev)) slab(level, new BlockPos(x, y + 1, z), tier);
            if (TownStreets.needsSlab(prev, y)) slab(level, new BlockPos(nx, prev + 1, nz), tier);
        }
        return true;
    }

    static void slab(ServerLevel level, BlockPos at, int tier) {
        if (level.getBlockState(at).isAir()) level.setBlockAndUpdate(at, block(TownStreets.slab(tier)));
    }

    /** Headroom over a street: plants and low leaves go; a tree standing on it loses its trunk (its leaves then fall). */
    static void clearAbove(ServerLevel level, int x, int y, int z, boolean trunk) {
        int top = trunk ? y + RANGE : y + HEADROOM;
        for (int yy = y + 1; yy <= top; yy++) {
            BlockPos at = new BlockPos(x, yy, z);
            BlockState s = level.getBlockState(at);
            if (s.isAir() || ours(s)) continue;
            boolean tree = s.is(BlockTags.LEAVES) || (trunk && s.is(BlockTags.LOGS));
            boolean plant = s.canBeReplaced() && s.getFluidState().isEmpty();
            if (tree || plant) level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            else if (yy > y + HEADROOM) break;
        }
    }
}
