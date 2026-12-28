package dev.primordia.neoforge.crowd;

import dev.primordia.core.crowd.CrowdRules;
import dev.primordia.core.crowd.FlowField;
import dev.primordia.core.crowd.WalkGrid;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The ground a crowd shares: a square of streets read from the world once a minute ({@link WalkGrid}) and the ways to
 * the places on it ({@link FlowField}). A member's walk is read off those instead of searched for, and followed with
 * its own navigation as any other path. Knows nothing about whose streets they are, so any town can use it.
 */
public final class CrowdGround {
    private record Key(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> level, BlockPos middle, int half) {}

    private static final ServerScoped<Map<Key, CrowdGround>> known = ServerScoped.of(HashMap::new); // memory-only: read again from the world

    private final ServerLevel level;
    private final BlockPos middle;
    private WalkGrid grid;
    private List<int[]> doors = List.of();
    /** Streets under water, whose people swim them. */
    private boolean wet;
    private long readAt;
    private final Map<Long, FlowField> fields = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, FlowField> eldest) { return size() > CrowdRules.FIELDS; }
    };

    private CrowdGround(ServerLevel level, BlockPos middle, int half) {
        this.level = level;
        this.middle = middle;
        read(half);
    }

    /** The ground {@code half} blocks round a spot, whose middle column is stood on at that height. */
    public static CrowdGround of(ServerLevel level, BlockPos middle, int half) {
        long now = level.getGameTime();
        Key key = new Key(level.dimension(), middle.immutable(), half);
        CrowdGround g = known.get().get(key);
        if (g == null || g.level != level) { // a runtime planet's level may be a new one under the old name
            known.get().values().removeIf(o -> o.level == level && now - o.readAt > 4 * CrowdRules.GRID_TICKS); // nobody walks there now
            known.get().put(key, g = new CrowdGround(level, key.middle(), half));
        } else if (now - g.readAt >= CrowdRules.GRID_TICKS) g.read(half);
        return g;
    }

    public WalkGrid grid() { return grid; }

    /** The spots before the doors that open onto these streets, as offsets from the middle. */
    public List<int[]> doors() { return doors; }

    // ---- reading the ground ------------------------------------------------------------------------------------------

    private void read(int half) {
        readAt = level.getGameTime();
        fields.clear();
        List<BlockPos> found = new ArrayList<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean[] whole = {true};
        wet = true; // all round over whatever stands in the middle, where a fountain has none
        for (int i = 0; i < 4 && wet; i++) {
            at.set(middle.getX() + (i & 1) * 6 - 3, middle.getY() + 5, middle.getZ() + (i & 2) * 3 - 3);
            wet = level.hasChunk(at.getX() >> 4, at.getZ() >> 4) && level.getFluidState(at).is(FluidTags.WATER);
        }
        grid = new WalkGrid(half, (dx, dz) -> {
            int x = middle.getX() + dx, z = middle.getZ() + dz;
            if (!level.hasChunk(x >> 4, z >> 4)) { whole[0] = false; return WalkGrid.BLOCKED; }
            for (int dy : NEAR) {
                BlockState feet = level.getBlockState(at.set(x, middle.getY() + dy, z));
                if (feet.getBlock() instanceof DoorBlock && feet.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) found.add(at.immutable());
                if (!clear(feet, at) || !clear(level.getBlockState(at.move(Direction.UP)), at)) continue;
                BlockState under = level.getBlockState(at.move(Direction.DOWN, 2));
                if (under.isFaceSturdy(level, at, Direction.UP) && safe(under)) return dy;
            }
            // Hilly ground: wherever the land itself is.
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(top - middle.getY()) > 24 || Math.abs(top - middle.getY()) <= 2) return WalkGrid.BLOCKED;
            BlockState under = level.getBlockState(at.set(x, top - 1, z));
            return under.isFaceSturdy(level, at, Direction.UP) && safe(under) && under.getFluidState().isEmpty()
                    && !(under.is(net.minecraft.tags.BlockTags.LOGS)) ? top - middle.getY() : WalkGrid.BLOCKED;
        });
        if (!whole[0]) readAt -= CrowdRules.GRID_TICKS - 100; // the rest of it soon
        List<int[]> out = new ArrayList<>();
        for (BlockPos d : found) {
            int x = d.getX() - middle.getX(), z = d.getZ() - middle.getZ();
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                int sx = x + dir.getStepX(), sz = z + dir.getStepZ();
                if (!grid.walkable(sx, sz) || out.stream().anyMatch(o -> Math.abs(o[0] - sx) + Math.abs(o[1] - sz) < 2)) continue;
                out.add(new int[] {sx, sz});
                break;
            }
        }
        doors = List.copyOf(out);
    }

    private static final int[] NEAR = {0, 1, -1, 2, -2};

    /** Whether a body passes through: air, a flower, a carpet. */
    private boolean clear(BlockState s, BlockPos at) {
        if (s.isAir()) return true;
        if (!s.getFluidState().isEmpty() && !(wet && s.getFluidState().is(FluidTags.WATER))) return false;
        if (s.getBlock() instanceof CropBlock || s.getBlock() instanceof BaseFireBlock || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE)) return false;
        var shape = s.getCollisionShape(level, at);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.2;
    }

    private static boolean safe(BlockState under) {
        return !(under.getBlock() instanceof FarmBlock || under.getBlock() instanceof CampfireBlock || under.is(Blocks.MAGMA_BLOCK) || under.is(Blocks.CACTUS)
                || under.getFluidState().is(FluidTags.LAVA));
    }

    // ---- walking it --------------------------------------------------------------------------------------------------

    /** The nearest ground to an offset that can be reached, within {@code reach}; null if there is none. */
    @Nullable
    public int[] nearest(int dx, int dz, int reach) {
        return grid.walkable(dx, dz) ? new int[] {dx, dz} : grid.nearest(dx, dz, reach);
    }

    /** The standing spot at a walkable offset. */
    public BlockPos spot(int[] at) {
        return middle.offset(at[0], grid.height(at[0], at[1]), at[1]);
    }

    private FlowField to(int[] cell) {
        return fields.computeIfAbsent((long) cell[0] << 32 | cell[1] & 0xffffffffL, k -> FlowField.to(grid, cell[0], cell[1]));
    }

    /** The cells from one walkable offset to another, for whoever is to be found somewhere along the way. */
    public List<int[]> way(int[] from, int[] to) {
        return to(to).path(from[0], from[1]);
    }

    /**
     * Sends somebody to a place and, for its last steps, to its own spot beside it, so that all who go to one place share
     * one way there.
     *
     * @param place a walkable offset
     * @param own   where it will stand; null for the place itself
     * @param lane  how far to the right of the way it keeps, 0 to 2
     * @return false if no way leads there from where it is
     */
    public boolean walk(Mob mob, int[] place, @Nullable int[] own, int lane, double speed) {
        int[] from = nearest(mob.blockPosition().getX() - middle.getX(), mob.blockPosition().getZ() - middle.getZ(), 3);
        if (from == null) return false;
        FlowField f = to(place);
        if (!f.reaches(from[0], from[1])) return false;
        List<int[]> way = new ArrayList<>(f.path(from[0], from[1], lane));
        if (own != null && (own[0] != place[0] || own[1] != place[1])) way.add(own);
        if (way.isEmpty()) way.add(place);
        // As vanilla counts it, a node is the corner of the body's square of blocks.
        int back = (int) (mob.getBbWidth() + 1) / 2;
        if ((int) (mob.getBbWidth() + 1) % 2 == 0) back = Math.max(0, back - 1);
        List<Node> nodes = new ArrayList<>(way.size());
        for (int[] c : way) {
            Node n = new Node(middle.getX() + c[0] - back, middle.getY() + grid.height(c[0], c[1]), middle.getZ() + c[1] - back);
            n.type = PathType.WALKABLE;
            nodes.add(n);
        }
        return mob.getNavigation().moveTo(new Path(nodes, spot(way.get(way.size() - 1)), true), speed);
    }

    public Vec3 stand(int[] at) {
        return Vec3.atBottomCenterOf(spot(at));
    }
}
