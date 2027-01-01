package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.road.Footing;
import dev.primordia.core.civ.road.Headway;
import dev.primordia.core.civ.road.WayPlan;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.neoforge.civ.road.Grounds;
import dev.primordia.neoforge.civ.vehicle.RoadDriver;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * How the banner bearer of an army walks, a player's ({@link Armies}), a rival's ({@link RivalArmies}) or a party's on the roads
 * ({@link Roamers}): asked every 10 ticks. One that gets nowhere is helped along, out of a ravine too, and while it can only if nobody sees it.
 * A party keeps together: its bearer waits for whoever has fallen far behind, takes everybody along when it is moved, and is moved only while nobody
 * sees any of them. One who can't follow is put beside it.
 */
final class ArmyWalk {
    /** Looks a stuck one waits for a moment when nobody sees it go or come: as long as a cart. After that there is no other way left. */
    private static final int SEEN = RoadDriver.SEEN_AFTER * 2;
    /** How far it walks at a time, and how much farther on it looks for ground that is in no hole. */
    private static final double STRETCH = 24, PAST_HOLE = 16;
    /** How far ahead one that is stuck is put at least and at most, and how far to any side out of a hole. */
    private static final double HELP = 12, HELP_MOST = 64;
    private static final int OUT = 48;
    /** How far round a spot room is looked for to put somebody down. */
    private static final int ROOM = 8;
    /** Farther from its bearer than this, up and down too, one has been left behind; one nearer than the second is no trouble wherever it stands. */
    private static final double LEFT = 16, BESIDE = 6;
    /** Blocks a second all of them swim at, not much slower than they walk, and how much faster one swims who has fallen behind. */
    private static final double SWIM = 3, CATCH_UP = 1.5, SPREAD = 4;
    /** Looks one that has been left behind has to catch up on its own feet. */
    private static final int LATE = 40;

    /** Looks until it looks for a way over ledges again, after that led no nearer either. */
    private static final int UP_AGAIN = 6;
    private int upWait;
    /** Looks one may hang on a ledge: three blocks take it two or three. After that it is caught under something, and lets go. */
    private static final int HANGS = 6;
    private int hangs;

    private final CreatureEntity creature;
    /** A player's own, which has to keep up with them and doesn't wait to be out of sight. */
    private final boolean led;
    private final Headway headway = new Headway();
    @Nullable
    private WayPlan plan;
    /** Looks before it plans again, after it found no way. */
    private int unplanned;
    /** Whether even a short way is planned round what stands in it: Minecraft's own path finding gives up at a wide wall. */
    boolean round;
    /** Looks in a row that found a bearer standing with nowhere to walk to, and how many of them it takes until a short way of its own is planned as well. */
    private int halts;
    private static final int HALTS = 6;
    private static final int AGAIN = 20;

    /** How far from its leader a player's own looks for a street, how much nearer to them it has to be, and how often it looks whether it is on a roof. */
    private static final int STREET = 32, ROOF = 4;
    private static final double GAIN = 3;
    private int looks;

    /** Those who walk behind it, for a bearer. */
    private final Supplier<List<CreatureEntity>> behind;
    /** Whom it walks behind, for all others. */
    @Nullable
    private final CreatureEntity bearer;
    /** Looks since it was left behind. */
    private int late;

    /** A bearer and those behind it. */
    ArmyWalk(CreatureEntity creature, boolean led, Supplier<List<CreatureEntity>> behind) {
        this(creature, led, behind, null);
    }

    /** One who walks behind a bearer. */
    ArmyWalk(CreatureEntity creature, boolean led, CreatureEntity bearer) {
        this(creature, led, List::of, bearer);
    }

    private ArmyWalk(CreatureEntity creature, boolean led, Supplier<List<CreatureEntity>> behind, @Nullable CreatureEntity bearer) {
        this.creature = creature;
        this.led = led;
        this.behind = behind;
        this.bearer = bearer;
    }

    /** Whether one is so far from its bearer that it has been left behind. */
    private static boolean left(CreatureEntity c, CreatureEntity bearer) {
        return !c.isRemoved() && c.distanceToSqr(bearer) > LEFT * LEFT;
    }

    /** Puts one who can't follow beside its bearer. Returns whether it did. */
    private boolean join(ServerLevel l, int waited) {
        if (creature.distanceToSqr(bearer) <= BESIDE * BESIDE || !led && waited < SEEN && (RoadDriver.inSight(l, creature.position()) || RoadDriver.inSight(l, bearer.position()))) return false;
        // Not down into a hole its bearer is about to be helped out of.
        if (waited < SEEN && Grounds.hole(l, bearer.getX(), bearer.getZ()) && !Grounds.hole(l, creature.getX(), creature.getZ())) return false;
        headway.reset();
        late = 0;
        Armies.set(l, creature, bearer.blockPosition().below());
        return true;
    }

    boolean led() {
        return led;
    }

    /**
     * On towards a place, or it stays.
     *
     * @param level whether the place's height is known; if not it goes to the ground there
     */
    boolean to(@Nullable Vec3 to, boolean level, double speed) {
        return to(to, level, speed, PartyRules.CLOSE);
    }

    /** The same, to within {@code close} blocks of it. Returns whether it was stuck and has been put further on, those behind it with it. */
    boolean to(@Nullable Vec3 to, boolean level, double speed, double close) {
        creature.setTarget(null);
        creature.onTheMarch();
        if (bearer != null) {
            late = left(creature, bearer) ? late + 1 : 0;
            if (late >= LATE && creature.level() instanceof ServerLevel l && join(l, late)) return true;
            // Its bearer is down in the street again, and it isn't.
            if (creature.getY() - bearer.getY() > PartyRules.CLOSE - 1 && ++looks % ROOF == 0 && creature.level() instanceof ServerLevel l && Grounds.roof(l, creature.position())) {
                Armies.set(l, creature, bearer.blockPosition().below());
                headway.reset();
                return true;
            }
        } else if (++looks % ROOF == 0 && creature.level() instanceof ServerLevel l && Grounds.roof(l, creature.position())) {
            Vec3 by = to == null || !led ? creature.position() : to;
            BlockPos down = Grounds.street(l, by.x, by.z, STREET, creature.blockPosition().getY()).or(() -> Grounds.street(l, creature.getX(), creature.getZ(), STREET, creature.blockPosition().getY())).orElse(null);
            if (down != null) {
                move(l, down);
                return true;
            }
        } else if (!led && !creature.isInWater() && behind.get().stream().anyMatch(c -> left(c, creature)) && !(creature.level() instanceof ServerLevel l && (Grounds.hole(l, creature.getX(), creature.getZ()) || under(l, creature.blockPosition())))) to = null; // it waits for them, unless it is the one who can't get to them, or in the water, where it goes on to the bank first
        double far = to == null ? 0 : Math.hypot(to.x - creature.getX(), to.z - creature.getZ());
        creature.setSwimPace(bearer != null && far > SPREAD ? SWIM * CATCH_UP : SWIM);
        creature.restrictTo(to == null || far <= close ? creature.blockPosition() : BlockPos.containing(to.x, creature.getY(), to.z), 2);
        if (far <= close || !(creature.level() instanceof ServerLevel l)) {
            creature.getNavigation().stop();
            creature.setScrambles(false);
            headway.reset();
            plan = null;
            halts = 0;
            return false;
        }
        if (halts < HALTS) halts = bearer == null && !creature.isInWater() && creature.getNavigation().isDone() ? halts + 1 : 0; // it stays with it until it is there
        // A long way is walked a stretch at a time, the next one planned before this one ends, and never down into a hole on the way.
        double stretch = Math.min(1, STRETCH / far);
        double x = creature.getX() + (to.x - creature.getX()) * stretch, z = creature.getZ() + (to.z - creature.getZ()) * stretch;
        plan(l, to, stretch < 1 || round || halts >= HALTS);
        if (plan != null) {
            if (!creature.getNavigation().isInProgress()) plan.stopped(creature.getX(), creature.getZ());
            Footing.Spot next = plan.next(Grounds.of(l), creature.getX(), creature.getZ());
            x = next.x() + 0.5;
            z = next.z() + 0.5;
        } else if (stretch < 1 && Grounds.hole(l, x, z)) {
            Footing.Spot past = Footing.along(Grounds.of(l), creature.getX(), creature.getZ(), to.x, to.z, STRETCH, STRETCH + PAST_HOLE).orElse(null);
            if (past != null) {
                x = past.x() + 0.5;
                z = past.z() + 0.5;
            }
        }
        double y = stretch == 1 && level ? to.y : !Grounds.there(l, (int) Math.floor(x), (int) Math.floor(z)) ? creature.getY() : l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        go(l, x, y, z, speed, to, level);
        int stuck = headway.look(creature.getX(), creature.getZ(), to.x, to.z);
        if (stuck == 0) return false;
        if (bearer != null) return join(l, stuck);
        // Water, a wall or a ravine: it finds its own way round.
        BlockPos on = led ? street(l, to, far) : further(l, to, far);
        List<CreatureEntity> along = behind.get().stream().filter(c -> !c.isRemoved()).toList();
        if (on == null || !Grounds.allThere(l, on, ROOM) || !led && stuck < SEEN && (RoadDriver.inSight(l, creature.position()) || RoadDriver.inSight(l, Vec3.atBottomCenterOf(on)) || along.stream().anyMatch(c -> RoadDriver.inSight(l, c.position())))) return false;
        move(l, on);
        return true;
    }

    // ---- above ground -------------------------------------------------------------------------------------------------

    /** Blocks under the open ground at which one is under it, how high up rock is looked for, how far a way out, and how many ways are tried at a look. */
    private static final int UNDER = 3, OVERHEAD = 48, OUT_WITHIN = 16, TRIED = 10;
    /** Whether it is walking up out of the ground, and looks until it tries for a way out again after it found none. */
    private boolean climbing;
    private int outWait;
    private static final int OUT_AGAIN = 10;
    /** How far to a side a way round a cave's mouth is looked for. */
    private static final double ASIDE = 14;

    /**
     * Whether a spot is under ground: lower than the open ground there, with rock or earth overhead. A tree's branch, a gate's arch or a
     * roof somebody built are not that.
     */
    public static boolean under(ServerLevel l, BlockPos feet) {
        if (!Grounds.there(l, feet.getX(), feet.getZ())) return false;
        int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
        if (feet.getY() + UNDER > top) return false;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = feet.getY() + 2; y < top && y < feet.getY() + OVERHEAD; y++)
            if (l.getBlockState(at.set(feet.getX(), y, feet.getZ())).is(net.minecraft.tags.BlockTags.OVERWORLD_CARVER_REPLACEABLES)) return true;
        return false;
    }

    private static boolean under(ServerLevel l, @Nullable net.minecraft.world.level.pathfinder.Path path) {
        if (path == null) return false;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) if (under(l, path.getNodePos(i))) return true;
        return false;
    }

    /**
     * Walks towards a spot, and never down under the ground on the way. The stretch was planned over the open ground, but the steps are
     * Minecraft's own path finding, which takes a cave when that is the shorter way or the only one it sees: a lord on his way to raid a tribe
     * went down a cleft like that and stood there. So a way that leads under ground is not taken; one a little to a side that keeps up is, if
     * there is one, and otherwise it stands, which is being stuck, and is helped on as anybody stuck is. One who is down there already goes
     * up the nearest way out. A player's own follow them wherever they go, a place that is itself under ground is gone down to, and so is a bearer who is.
     */
    private void go(ServerLevel l, double x, double y, double z, double speed, Vec3 to, boolean level) {
        // Halfway up a ledge no way can be looked for, and it would let go.
        if (creature.scrambles() && !creature.onGround() && !creature.isInLiquid() && creature.getNavigation().isInProgress()) {
            if (++hangs <= HANGS) return; // three blocks take it two or three looks
            creature.setScrambles(false);
            creature.getNavigation().stop();
            upWait = UP_AGAIN;
        }
        hangs = 0;
        if (!creature.onGround() && !creature.isInLiquid()) creature.setScrambles(false); // it has come to the end of its way in the air
        var nav = creature.getNavigation();
        // One who follows goes down only after a bearer who is down there: its own place behind them may lie in the rock beside the way.
        if (led || level && (bearer != null ? under(l, bearer.blockPosition()) : under(l, BlockPos.containing(to)))) {
            nav.moveTo(x, y, z, speed);
            return;
        }
        if (under(l, creature.blockPosition())) {
            if (climbing && nav.isInProgress()) return; // on its way up
            if (!creature.onGround() && !creature.isInLiquid()) return; // in the air no way can be looked for
            if (outWait-- > 0) return;
            net.minecraft.world.level.pathfinder.Path up = out(l);
            climbing = up != null;
            outWait = climbing ? 0 : OUT_AGAIN;
            nav.moveTo(up, speed); // no way out: it stands, and is put on from there
            return;
        }
        climbing = false;
        outWait = 0;
        net.minecraft.world.level.pathfinder.Path straight = way(l, x, y, z);
        if (!under(l, straight)) {
            nav.moveTo(straight, speed);
            return;
        }
        double dx = x - creature.getX(), dz = z - creature.getZ(), far = Math.max(1, Math.hypot(dx, dz)), reach = Math.min(far, ASIDE);
        for (double turn : new double[] {45, -45, 90, -90}) {
            double a = Math.toRadians(turn), sx = creature.getX() + (dx * Math.cos(a) - dz * Math.sin(a)) / far * reach, sz = creature.getZ() + (dx * Math.sin(a) + dz * Math.cos(a)) / far * reach;
            int bx = (int) Math.floor(sx), bz = (int) Math.floor(sz);
            if (!Grounds.there(l, bx, bz)) continue;
            net.minecraft.world.level.pathfinder.Path round = nav.createPath(sx, l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz), sz, 1);
            if (round != null && round.getNodeCount() > 1 && !under(l, round)) {
                nav.moveTo(round, speed);
                return;
            }
        }
        nav.stop();
    }

    /**
     * The way to a spot. The stretch is planned over ledges of two and three blocks, and a body takes one: where it can't get there on its
     * feet it climbs them, whoever looks on. A ruler stood below the banks of a river in the badlands (0.49.0 playtest).
     */
    @Nullable
    private net.minecraft.world.level.pathfinder.Path way(ServerLevel l, double x, double y, double z) {
        var nav = creature.getNavigation();
        net.minecraft.world.level.pathfinder.Path on = nav.getPath(), walks = nav.createPath(x, y, z, 1);
        if (walks == null) return null; // it is in the air
        if (walks == on && creature.scrambles()) return walks; // still on its way up
        creature.setScrambles(false);
        if (walks.canReach() || upWait > 0 && upWait-- > 0) return walks;
        nav.stop(); // it would give the way it is on again
        net.minecraft.world.level.pathfinder.Path climbs = creature.wayUp(() -> nav.createPath(x, y, z, 1));
        if (climbs == null || !climbs.canReach() && climbs.getDistToTarget() > walks.getDistToTarget() - 1 || under(l, climbs) || !headroom(l, climbs)) {
            upWait = UP_AGAIN;
            return walks;
        }
        creature.setScrambles(true);
        return climbs;
    }

    /** Whether there is room over every ledge on a way to climb it. Minecraft's path finding looks one block up, which is as high as anybody else goes, and would lead up under the roof of a cave's mouth. */
    private boolean headroom(ServerLevel l, net.minecraft.world.level.pathfinder.Path path) {
        double half = creature.getBbWidth() / 2 - 0.01;
        for (int i = Math.max(1, path.getNextNodeIndex()); i < path.getNodeCount(); i++) {
            BlockPos from = path.getNodePos(i - 1), to = path.getNodePos(i);
            if (to.getY() - from.getY() < 2) continue;
            double x = from.getX() + 0.5, z = from.getZ() + 0.5;
            if (!l.noBlockCollision(creature, new net.minecraft.world.phys.AABB(x - half, from.getY() + 1, z - half, x + half, to.getY() + creature.getBbHeight(), z + half))) return false;
        }
        return true;
    }

    /** The nearest way up into the open for one who is under ground, or null. */
    @Nullable
    private net.minecraft.world.level.pathfinder.Path out(ServerLevel l) {
        BlockPos here = creature.blockPosition();
        List<BlockPos> open = new java.util.ArrayList<>();
        for (int dx = -OUT_WITHIN; dx <= OUT_WITHIN; dx += 4) for (int dz = -OUT_WITHIN; dz <= OUT_WITHIN; dz += 4) {
            int x = here.getX() + dx, z = here.getZ() + dz;
            if (dx == 0 && dz == 0 || !Grounds.there(l, x, z) || Grounds.hole(l, x, z)) continue;
            BlockPos top = new BlockPos(x, l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (l.getFluidState(top.below()).isEmpty()) open.add(top);
        }
        open.sort(java.util.Comparator.comparingDouble(b -> b.distSqr(here)));
        for (BlockPos b : open.subList(0, Math.min(TRIED, open.size()))) {
            net.minecraft.world.level.pathfinder.Path up = creature.getNavigation().createPath(b, 1);
            if (up != null && up.canReach()) return up;
        }
        return null;
    }

    /** Puts it there, and everybody behind it. */
    private void move(ServerLevel l, BlockPos on) {
        headway.reset();
        plan = null;
        unplanned = 0;
        halts = 0;
        Armies.set(l, creature, on.below());
        for (CreatureEntity c : behind.get()) if (!c.isRemoved()) Armies.set(l, c, creature.blockPosition().below());
    }

    /** Where a player's own that is stuck goes on from: a street on the way to them or near them. Null if it is best off where it is, unless they are far ahead. */
    @Nullable
    private BlockPos street(ServerLevel l, Vec3 to, double far) {
        Footing.Ground g = Grounds.of(l);
        int height = creature.blockPosition().getY();
        for (double go = Math.min(HELP, far - 1); go <= Math.min(far - 1, HELP_MOST); go += 2) {
            Footing.Spot s = new Footing.Spot((int) Math.floor(creature.getX() + (to.x - creature.getX()) * go / far), (int) Math.floor(creature.getZ() + (to.z - creature.getZ()) * go / far));
            if (go >= GAIN && Footing.street(g, s.x(), s.z(), height)) return Grounds.top(l, s);
        }
        BlockPos by = Grounds.street(l, to.x, to.z, STREET, height).filter(b -> Math.hypot(b.getX() + 0.5 - to.x, b.getZ() + 0.5 - to.z) <= far - GAIN).orElse(null);
        return by != null || far <= STREET ? by : further(l, to, far);
    }

    /** Keeps the stretch it is on up to date; none for a short way. While others plan it stays with the old one. */
    private void plan(ServerLevel l, Vec3 to, boolean far) {
        if (!far) {
            plan = null;
            return;
        }
        if (plan != null && !plan.ends(creature.getX(), creature.getZ(), to.x, to.z) || plan == null && unplanned-- > 0 || !Grounds.mayPlan(l)) return;
        plan = Grounds.plan(l, creature.getX(), creature.getZ(), to.x, to.z);
        unplanned = plan == null ? AGAIN : 0;
    }

    /** Where one that is stuck goes on from: firm ground further on, or out of the hole it is in. Null if it is best off where it is. */
    @Nullable
    private BlockPos further(ServerLevel l, Vec3 to, double far) {
        double x = creature.getX(), z = creature.getZ();
        Footing.Ground g = Grounds.of(l);
        if (far - 1 > HELP) {
            Footing.Spot s = Footing.along(g, x, z, to.x, to.z, HELP, Math.min(far - 1, HELP_MOST)).or(() -> Grounds.hole(l, x, z) ? Footing.near(g, x, z, OUT) : java.util.Optional.empty()).orElse(null);
            if (s != null) return Grounds.ground(l, s.x(), s.z());
        }
        // Nothing firm: where it is going may be such a place itself, and a wide water is swum.
        double go = Math.min(far - 1, PartyRules.WALK * PartyRules.HURRY * 2 * PartyRules.STEP / 20);
        Footing.Spot s = new Footing.Spot((int) Math.floor(x + (to.x - x) * go / far), (int) Math.floor(z + (to.z - z) * go / far));
        if (!Grounds.there(l, s.x(), s.z()) || go < far - 1 && Footing.hole(g, s.x(), s.z())) return null;
        return Grounds.ground(l, s.x(), s.z());
    }
}
