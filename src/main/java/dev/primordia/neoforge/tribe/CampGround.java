package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The ground a camp really has (docs/tribe-camps.md): the floors a member can walk to from a spot, whatever stands over
 * them. A tribe may live inside a mountain, on a cliff or in a packed hall, where the highest block of a column is not
 * the floor. Only blocks are read, so the client and the server get the same answer.
 */
public final class CampGround {
    private CampGround() {}

    /** Most floor spots one look takes in, nearest first, so a camp open to a whole valley stays cheap. */
    static final int MAX_SPOTS = 4000;
    /** The longest drop walked down, as a creature's own pathfinding does. */
    static final int MAX_DROP = 3;
    /** How long a look is kept, in ticks. */
    static final int KEPT = 200;
    /** A Totem with more than this many blocks of anything over it stands under a roof. */
    private static final int TOTEM_HEIGHT = 2;

    /** The floors within reach of a spot, nearest walk first. */
    public record Reach(Set<BlockPos> spots) {
        public boolean has(BlockPos p) { return spots.contains(p); }

        /** The spot itself, or the one a step up or down from it. */
        public Optional<BlockPos> level(BlockPos p, int within) {
            for (int d = 0; d <= within; d++) {
                if (has(p.above(d))) return Optional.of(p.above(d));
                if (d > 0 && has(p.below(d))) return Optional.of(p.below(d));
            }
            return Optional.empty();
        }

        /** The reachable spot nearest to {@code p}, not one of {@code taken} while another is free. */
        public Optional<BlockPos> nearest(BlockPos p, Collection<BlockPos> taken) {
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            for (BlockPos s : spots) {
                double d = s.distSqr(p) + (taken.contains(s) ? 1e6 : 0);
                if (d < bestD) { bestD = d; best = s; }
            }
            return Optional.ofNullable(best);
        }
    }

    /** Whether something solid stands over the Totem (or any two-block post): a roof, or a mountain. */
    public static boolean covered(Level level, BlockPos totem) {
        int top = totem.getY() + TOTEM_HEIGHT;
        while (level.getBlockState(new BlockPos(totem.getX(), top, totem.getZ())).getBlock() instanceof CampBlocks.TotemHead) top++; // its own carved heads are no roof
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, totem.getX(), totem.getZ()) > top;
    }

    /**
     * Whether a camp's post, fire or hut stands in the sea: water over it, or round it at the height of a head. There water
     * is as good as air to its people. A Totem on a shore with its foot in a pond is on land.
     */
    public static boolean wet(Level level, BlockPos p) {
        if (level.getFluidState(p.above(TOTEM_HEIGHT)).is(FluidTags.WATER)) return true;
        int n = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getFluidState(p.relative(d).above()).is(FluidTags.WATER)) n++;
        return n > 1;
    }

    /** How far a view at {@code p} in the sea has to rise to be {@code over} blocks above the bottom; it never leaves the water. */
    public static int rise(Level level, BlockPos p, int over) {
        int up = 0;
        for (int dy = -over; level.isLoaded(p) && dy <= up && up < MAX_RISE; dy++)
            if (!level.getBlockState(p.above(dy)).getCollisionShape(level, p.above(dy)).isEmpty()) up = Math.max(up, dy + over + 1);
        while (up > 0 && !level.getFluidState(p.above(up)).is(FluidTags.WATER)) up--;
        return up;
    }

    private static final int MAX_RISE = 32;

    /** Room for a member to stand: feet and head clear and dry, on something solid. A wooden door counts as open. */
    static boolean standable(Level level, BlockPos p) { return standable(level, p, false); }

    /** The same for one who breathes water when {@code wet}: it may be all water. Not on a vent, which burns. */
    static boolean standable(Level level, BlockPos p, boolean wet) {
        BlockState under = level.getBlockState(p.below());
        return clear(level, p, wet) && clear(level, p.above(), wet) && !under.getCollisionShape(level, p.below()).isEmpty() && !(wet && under.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK));
    }

    static boolean clear(Level level, BlockPos p) { return clear(level, p, false); }

    static boolean clear(Level level, BlockPos p, boolean wet) {
        BlockState s = level.getBlockState(p);
        if (!s.getFluidState().isEmpty() && !(wet && s.getFluidState().is(FluidTags.WATER)) || s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES)) return false;
        return s.is(BlockTags.MOB_INTERACTABLE_DOORS) || s.getCollisionShape(level, p).isEmpty();
    }

    /** Every floor spot that can be walked to from beside {@code from} without going more than {@code radius} blocks off it. */
    public static Reach look(Level level, BlockPos from, int radius) {
        return look(level, from, radius, true);
    }

    /** The floor spots of the one room {@code from} stands in: as {@link #look}, but a door ends it. */
    static Reach room(Level level, BlockPos from, int radius) {
        return look(level, from, radius, false);
    }

    private static Reach look(Level level, BlockPos from, int radius, boolean doors) {
        Set<BlockPos> seen = new LinkedHashSet<>();
        Map<BlockPos, List<BlockPos>> into = new HashMap<>(); // from where each spot is stepped onto
        boolean drops = false;
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        boolean wet = wet(level, from);
        // From the post or fire itself: the ground right beside it, a step up or down.
        for (int r = 0; r <= 2 && open.isEmpty(); r++)
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                for (int dy : new int[]{0, -1, 1, -2, -3}) {
                    BlockPos p = from.offset(dx, dy, dz);
                    if (!level.isLoaded(p) || !standable(level, p, wet)) continue;
                    if (seen.add(p)) open.add(p);
                    break;
                }
            }
        while (!open.isEmpty() && seen.size() < MAX_SPOTS) {
            BlockPos at = open.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos side = at.relative(d);
                if (Math.abs(side.getX() - from.getX()) > radius || Math.abs(side.getZ() - from.getZ()) > radius || !level.isLoaded(side)) continue;
                BlockPos next = step(level, at, side, wet);
                if (next == null || !doors && level.getBlockState(next).is(BlockTags.MOB_INTERACTABLE_DOORS)) continue;
                into.computeIfAbsent(next, k -> new ArrayList<>(4)).add(at);
                drops |= next.getY() < at.getY() - 1;
                if (seen.add(next)) open.add(next);
            }
        }
        return new Reach(drops ? wayBack(from, seen, into) : seen);
    }

    /** Those of {@code seen} with a way back: a hole somebody can drop into and not climb out of is no part of a camp. */
    private static Set<BlockPos> wayBack(BlockPos from, Set<BlockPos> seen, Map<BlockPos, List<BlockPos>> into) {
        // Back to the ground beside the post or fire: the top of a fire that is out can be stood on, and is a step too high to climb.
        Set<BlockPos> back = new HashSet<>();
        for (int down : new int[]{1, MAX_DROP}) for (int r = 1; r <= 2 && back.isEmpty(); r++)
            for (BlockPos p : seen) if (p.getY() >= from.getY() - down && Math.max(Math.abs(p.getX() - from.getX()), Math.abs(p.getZ() - from.getZ())) == r) back.add(p);
        ArrayDeque<BlockPos> open = new ArrayDeque<>(back);
        while (!open.isEmpty()) for (BlockPos p : into.getOrDefault(open.poll(), List.of())) if (back.add(p)) open.add(p);
        Set<BlockPos> out = new LinkedHashSet<>(seen); // nearest first, as they were
        out.retainAll(back);
        return out;
    }

    private static BlockPos step(Level level, BlockPos at, BlockPos side, boolean wet) {
        if (!clear(level, side, wet)) return clear(level, at.above(2), wet) && standable(level, side.above(), wet) ? side.above() : null;
        if (!clear(level, side.above(), wet)) return null;
        for (int drop = 0; drop <= MAX_DROP; drop++) {
            BlockPos p = side.below(drop);
            if (drop > 0 && !clear(level, p, wet)) return null;
            if (standable(level, p, wet)) return p;
        }
        return null;
    }

    // ---- kept looks (server) --------------------------------------------------------------------------------------

    private record Key(String dim, BlockPos from, int radius) {}
    private record Kept(Reach reach, long at) {}
    private static final ServerScoped<Map<Key, Kept>> LOOKS = ServerScoped.of(HashMap::new); // memory-only: read from the world again every 10 seconds
    private record Ring(Key key, int count, double radius) {}
    private record Places(Reach from, List<Vec3> at) {}
    private static final ServerScoped<Map<Ring, Places>> RINGS = ServerScoped.of(HashMap::new); // memory-only: worked out from the looks

    /** {@link #look}, read from the world at most every {@link #KEPT} ticks. */
    public static Reach reach(ServerLevel level, BlockPos from, int radius) {
        long now = level.getGameTime();
        Key k = new Key(level.dimension().location().toString(), from.immutable(), radius);
        Kept have = LOOKS.get().get(k);
        if (have != null && now - have.at() < KEPT && now >= have.at()) return have.reach();
        LOOKS.get().values().removeIf(o -> now - o.at() >= KEPT || now < o.at());
        RINGS.get().keySet().removeIf(r -> !LOOKS.get().containsKey(r.key()));
        Reach r = look(level, from, radius);
        LOOKS.get().put(k, new Kept(r, now));
        return r;
    }

    /** Reads the world again next time (a hut went up; tests). */
    public static void forget() {
        LOOKS.get().clear();
        CampWay.forget();
        RINGS.get().clear();
    }

    /**
     * Member {@code index}'s place on the ring round {@code centre}. On open ground it is the plain ring. Where a place
     * falls in a wall or off a ledge, it is the free floor nearest to it that can be walked to, so a small hall fills up
     * instead of leaving members walking at its walls.
     */
    public static Vec3 place(ServerLevel level, BlockPos centre, int index, int count, double radius) {
        int n = Math.max(1, count), i = Math.floorMod(index, n);
        int r = (int) Math.ceil(radius) + 3;
        Reach reach = reach(level, centre, r);
        Ring key = new Ring(new Key(level.dimension().location().toString(), centre.immutable(), r), n, radius);
        Places have = RINGS.get().get(key);
        if (have == null || have.from() != reach) {
            have = new Places(reach, ring(reach, centre, n, radius));
            RINGS.get().put(key, have);
        }
        return have.at().get(i);
    }

    static List<Vec3> ring(Reach reach, BlockPos centre, int count, double radius) {
        List<Vec3> out = new ArrayList<>();
        Set<BlockPos> taken = new HashSet<>();
        for (int i = 0; i < count; i++) {
            Vec3 plain = TribeLife.around(centre, i, count, radius);
            BlockPos cell = BlockPos.containing(plain);
            Optional<BlockPos> same = reach.level(cell, 2);
            Optional<BlockPos> at = same.isPresent() ? same : reach.nearest(cell, taken);
            at.ifPresent(taken::add);
            if (same.isPresent()) out.add(new Vec3(plain.x, same.get().getY(), plain.z));
            else out.add(at.map(Vec3::atBottomCenterOf).orElse(plain));
        }
        return out;
    }

    /** The spot, what hangs over it and what is beside it, water at its feet too: what a gatherer standing there could use. */
    static List<BlockPos> beside(Level level, BlockPos p) {
        List<BlockPos> out = new ArrayList<>(List.of(p, p.above(2)));
        for (Direction d : Direction.Plane.HORIZONTAL) {
            out.add(p.relative(d));
            out.add(p.relative(d).above());
            if (level.getFluidState(p.relative(d).below()).is(FluidTags.WATER)) out.add(p.relative(d).below());
        }
        return out;
    }
}
