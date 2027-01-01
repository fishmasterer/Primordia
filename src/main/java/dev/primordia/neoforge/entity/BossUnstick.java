package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.companion.BossReach;
import dev.primordia.core.companion.BossStuck;
import dev.primordia.core.companion.RecoveryRules;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Keeps wild alphas, giants and apexes out of holes and traps ({@link BossStuck} has the rules):
 * <ul>
 *   <li>a drop deeper than {@link BossStuck#MAX_DROP} is a wall to them, whether they walk, charge or are knocked at it;</li>
 *   <li>with no way to their target they leap out of the hole, or break through a thin wall if they are shut in;</li>
 *   <li>when nothing works they go back to their lair at full health, so shooting one that can't answer wins nothing.</li>
 * </ul>
 * An apex's lair is where it was woken (saved on the entity). Any other's is its herd's nest, or the last open ground it
 * stood on in peace.
 */
public final class BossUnstick {
    /** Where the lair is saved, in the entity's own persistent data. */
    private static final String TAG_LAIR = "PrimordiaLair";
    /** With nobody to fight it looks at where it stands this often. */
    private static final int PEACE_TICKS = 200;
    /** An apex with no ring to keep to, and nobody to fight, walks home from further off than this. */
    private static final double STRAY = 24;
    /** Looks it gets to walk home (a minute) before it is put there. */
    private static final int STRAY_CHECKS = 6;
    /** Ground it can walk this far across isn't a trap. */
    private static final int FREE = 12;
    /** The most standing spots one search visits. */
    private static final int MAX_SPOTS = 400;
    /** How many places to land a leap are checked for a way on. */
    private static final int EXIT_CHECKS = 5;
    /** Leap speeds in blocks a tick, and the longest one may last. */
    private static final double RISE = 0.55, ACROSS = 0.5;
    private static final int LEAP_TICKS = 60;

    private final CreatureEntity boss;
    private final BossStuck stuck = new BossStuck();
    private final LairRing ring;
    @Nullable private LivingEntity target;
    @Nullable private Vec3 last;
    /** The last open ground it stood on with nobody to fight (not saved). */
    @Nullable private BlockPos calmGround;
    /** Where the leap it is making lands. */
    @Nullable private Vec3 leapTo;
    private int leapLeft;
    /** Looks in a row that found an apex far from its lair with nobody to fight. */
    private int strayed;

    BossUnstick(CreatureEntity boss) {
        this.boss = boss;
        this.ring = new LairRing(boss);
    }

    // ---- who and where ---------------------------------------------------------------------------------------

    /** A champion, or a free wild boss on land. Raiders, settlement members, swimmers and gliders have ways of their own. */
    boolean applies() {
        if (boss.champion().on()) return boss.isAlive();
        if (boss.roams() && boss.getTarget() == null) return false; // it walks its line over whatever lies there
        if (!RecoveryRules.recovers(boss.rank()) || boss.isTame() || !boss.isAlive() || boss.groupOwner().isPresent()
                || boss.isDoorWidth() || boss.getTags().contains(Raids.RAIDER_TAG)) return false;
        var mark = boss.wildMark();
        return mark == null || !mark.amphibious && !mark.aquatic() && mark.context != dev.primordia.core.wild.spawn.Niche.Context.AIR;
    }

    /** The lair it goes back to. */
    public void setLair(BlockPos at) {
        boss.getPersistentData().putLong(TAG_LAIR, at.asLong());
    }

    @Nullable
    public BlockPos lair() {
        return boss.getPersistentData().contains(TAG_LAIR) ? BlockPos.of(boss.getPersistentData().getLong(TAG_LAIR)) : null;
    }

    /** The ring of its lair, which its fight stays in. */
    public LairRing ring() { return ring; }

    public boolean leaping() { return leapTo != null; }

    /** It has got no nearer its target for a while and is trying ways out. */
    boolean stuck() { return stuck.stalled() >= BossStuck.FIRST_TRY; }

    /** It has got no nearer its target for so long that there is no way to it, whatever a search says. */
    boolean noWay() { return stuck.stalled() >= BossReach.NO_WAY_CHECKS; }

    /** It is walking a way that leads all the way to its target. */
    boolean onItsWay() {
        Path path = boss.getNavigation().getPath();
        return path != null && !path.isDone() && path.canReach() && !noWay();
    }

    /** An answer to {@link #canReach} holds this long; a new one is worked out no more often than this. */
    private static final int REACH_HOLDS = 60, REACH_EVERY = 20;
    /** Past this it is too far to tell, so it goes and sees. */
    private static final double REACH_RANGE = 24;

    private record Reach(boolean ok, long at) {}

    private final java.util.Map<LivingEntity, Reach> reach = new java.util.WeakHashMap<>();
    private long lastReach;

    /** Game time it last looked for a way to {@code t}. */
    long lookedAt(LivingEntity t) {
        Reach r = reach.get(t);
        return r == null ? 0 : r.at;
    }

    /** Flying, or riding something that is: in the air with no ground just below. */
    private static boolean flies(ServerLevel level, net.minecraft.world.entity.Entity e) {
        if (e.onGround() || e.isInWater()) return false;
        AABB below = e.getBoundingBox().expandTowards(0, -BossReach.JUMP, 0);
        return level.noBlockCollision(e, below) && !level.containsAnyLiquid(below);
    }

    /** Whether it can get at {@code t}: on foot, or with one leap. When it can't tell yet it says yes. */
    boolean canReach(LivingEntity t) {
        if (!(boss.level() instanceof ServerLevel level) || !applies() || boss.inStrikeReach(t, 0) || boss.rush().swimsTo(t)) return true;
        if (flies(level, t.getRootVehicle())) return BossReach.reachesFlier(Math.sqrt(boss.getBoundingBox().distanceToSqr(t.position())));
        if (boss.distanceTo(t) > REACH_RANGE) return true;
        long now = level.getGameTime();
        Reach known = reach.get(t);
        boolean guess = known == null || known.ok;
        if (known != null && now - known.at < (known.ok ? REACH_HOLDS : REACH_EVERY) || leaping() || !grounded() || now - lastReach < REACH_EVERY) return guess;
        if (!t.onGround() && !t.isInWater() && !t.isPassenger()) return guess; // mid-jump
        lastReach = now;
        Area area = walk(level, boss.blockPosition(), t);
        boolean ok = area.reached || exit(level, area, t.blockPosition(), t) != null;
        reach.put(t, new Reach(ok, now));
        return ok;
    }

    // ---- drops -----------------------------------------------------------------------------------------------

    /** Whether it minds ledges now. */
    boolean mindsDrops() {
        return !leaping() && applies() && !boss.isPassenger() && !boss.isNoGravity() && !boss.isInWater() && !boss.isInLava();
    }

    /** {@code move} without the part that would carry it over a deep drop or out past its lair's ring. In the air it only counts just above ground. */
    Vec3 backOff(Vec3 step) {
        Vec3 move = ring.hold(step);
        if (move.x == 0 && move.z == 0 || !mindsDrops() || !footing(0, 0) || footing(move.x, move.z)) return move;
        if (move.x != 0 && footing(move.x, 0)) return new Vec3(move.x, move.y, 0);
        if (move.z != 0 && footing(0, move.z)) return new Vec3(0, move.y, move.z);
        return new Vec3(0, move.y, 0);
    }

    /** Whether going on at this heading and speed runs it off a ledge, or out past its lair's ring. */
    boolean ledgeAhead(double dx, double dz) {
        return ring.outside(boss.getX() + dx, boss.getZ() + dz) || mindsDrops() && footing(0, 0) && !footing(dx, dz);
    }

    /** Ground (or water it can swim in) within a drop it can climb back from, below its body moved by this much. */
    private boolean footing(double dx, double dz) {
        AABB box = boss.getBoundingBox().move(dx, 0, dz);
        AABB below = new AABB(box.minX, box.minY - BossStuck.MAX_DROP - 0.1, box.minZ, box.maxX, box.minY + 0.1, box.maxZ);
        if (!boss.level().noCollision(boss, below)) return true;
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(below.minX, below.minY, below.minZ), BlockPos.containing(below.maxX, below.maxY, below.maxZ))) {
            var fluid = boss.level().getFluidState(p);
            if (fluid.is(FluidTags.WATER) || boss.fireImmune() && fluid.is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    // ---- every tick ------------------------------------------------------------------------------------------

    /** Ticks everyone a Drifting Giant fights has been out of the water and out of its reach. */
    private int dry;

    void tick() {
        ring.tick();
        if (leapTo != null) {
            leapTick();
            return;
        }
        if (boss.ground().stand() != null && boss.getTarget() == null) { // it holds its ground in its arena: it is neither stuck nor going home
            stuck.reset();
            return;
        }
        if (boss.isGiant() && boss.isAquatic()) { // nothing walls it in, and it doesn't follow anyone ashore
            stuck.reset();
            LivingEntity t = boss.getTarget() != null ? boss.getTarget() : boss.recovery().opponent();
            if (t == null || boss.inStrikeReach(t, 0) || t.isInWater() || boss.threat().anySwims()) dry = 0;
            else if (++dry > dev.primordia.core.progress.GiantRules.LETS_BE_TICKS) {
                dry = 0;
                boss.setTarget(null);
                boss.setLastHurtByMob(null);
                boss.getNavigation().stop();
                boss.recovery().wentHome(); // the fight is over, and it is whole again
            }
            return;
        }
        // Shot from too far off to go after anyone, it is still in a fight it can't answer.
        LivingEntity foe = boss.getTarget() != null && boss.getTarget().isAlive() ? boss.getTarget() : boss.isCalm() ? null : boss.recovery().opponent();
        boolean peace = foe == null;
        if (!Ticks.every(boss, peace ? PEACE_TICKS : BossStuck.CHECK_TICKS) || !(boss.level() instanceof ServerLevel level)) return;
        if (!applies() || boss.isNoAi() || boss.isLeashed() || peace && boss.isPassenger()) {
            stuck.reset();
            return;
        }
        if (boss.isPassenger()) boss.stopRiding(); // a boat is a trap too
        if (peace) {
            stuck.reset();
            target = null;
            if (grounded() && !boss.isAsleep() && !boss.combat().busy()) atPeace(level);
        } else fight(level, foe);
    }

    private boolean grounded() { return boss.onGround() || boss.isInWater(); }

    private void atPeace(ServerLevel level) {
        Area area = walk(level, boss.blockPosition(), null);
        if (area.free) {
            calmGround = boss.blockPosition();
            BlockPos lair = lair();
            double stray = ring.ring() > 0 ? ring.ring() + ArenaRules.PAST_RING : STRAY;
            if (!boss.isApex() || lair == null || lair.distSqr(boss.blockPosition()) <= stray * stray) {
                strayed = 0;
                return;
            }
            // Down in a ravine there is plenty of room to walk and still no way home.
            if (++strayed > STRAY_CHECKS) goHome(level, area);
            else boss.getNavigation().moveTo(lair.getX() + 0.5, lair.getY(), lair.getZ() + 0.5, 0.8);
            return;
        }
        BlockPos home = home();
        BlockPos exit = exit(level, area, home == null ? boss.blockPosition() : home, null);
        if (exit != null) leap(level, exit);
        else if (home != null && !area.spots.contains(home) && home.distSqr(boss.blockPosition()) > 8 * 8) goHome(level, area);
    }

    private void fight(ServerLevel level, LivingEntity t) {
        if (t != target) {
            target = t;
            last = null;
            stuck.reset();
            lookFurther(false);
        }
        if (boss.combat().busy()) return; // mid-move or stunned: neither getting there nor failing to
        Path path = boss.getNavigation().getPath();
        boolean moved = last == null || boss.position().distanceToSqr(last) > 0.25 * 0.25;
        last = boss.position();
        boolean progress = boss.recovery().landedLately() || boss.inStrikeReach(t, 0) && boss.getSensing().hasLineOfSight(t)
                || moved && path != null && path.canReach();
        switch (stuck.check(progress, boss.distanceTo(t))) {
            case NONE -> {}
            case FREE_ITSELF -> {
                if (grounded()) freeItself(level, t, moved);
            }
            case GO_HOME -> {
                // A meal it can't get at isn't worth the trip.
                if (BossRecovery.playersSide(t)) goHome(level, walk(level, boss.blockPosition(), null));
                else boss.setTarget(null);
            }
        }
    }

    private void lookFurther(boolean on) {
        if (boss.ownNavigation() instanceof WideGroundNavigation nav) nav.lookFurther(on);
    }

    private void freeItself(ServerLevel level, LivingEntity t, boolean moved) {
        // The way round may be longer than it looks for one: a slim boss stops in a nook near its target instead.
        lookFurther(true);
        Area area = walk(level, boss.blockPosition(), t);
        // Right under the edge of a ledge two or more up, a search counts it as there while its blows still fall a hand's breadth short: it stood below them for good.
        boolean under = !moved && !boss.inStrikeReach(t, 0) && t.getY() - boss.getY() > 1.5 && boss.distanceTo(t) < 6;
        if (area.reached && !under) { // there is a way: it is on it, or waiting its turn beside the target
            if (moved || boss.distanceTo(t) < 6) stuck.reset();
            else boss.getNavigation().recomputePath();
            return;
        }
        BlockPos exit = exit(level, area, t.blockPosition(), t);
        if (exit != null) leap(level, exit);
        else if (!area.free && BossRecovery.playersSide(t)) breakOut(level, area, t.blockPosition());
    }

    // ---- finding a way ---------------------------------------------------------------------------------------

    /**
     * Where it can walk to.
     *
     * @param free    whether that goes {@link #FREE} blocks away or on past the search
     * @param reached whether it gets to the target that was asked for
     */
    private record Area(Set<BlockPos> spots, boolean free, boolean reached) {}

    /**
     * The ground it can walk from {@code start}. With a target it heads for that first and searches on until it gets
     * there; without one it heads outward and stops as soon as it is clearly free.
     */
    private Area walk(ServerLevel level, BlockPos start, @Nullable LivingEntity to) {
        Set<BlockPos> seen = new HashSet<>();
        var queue = new PriorityQueue<BlockPos>(Comparator.comparingDouble(
                (BlockPos p) -> to != null ? p.distToCenterSqr(to.position()) : -flat(p, start)));
        seen.add(start);
        queue.add(start);
        boolean free = false;
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            free |= flat(at, start) >= FREE * FREE;
            if (to == null && free) return new Area(seen, true, false);
            if (to != null && atTarget(at, to)) return new Area(seen, true, true);
            if (seen.size() > MAX_SPOTS) return new Area(seen, true, false);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos next = Unstick.step(level, boss, at, at.relative(d));
                if (next != null && seen.add(next)) queue.add(next);
            }
        }
        return new Area(seen, free, false);
    }

    private static double flat(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    /** Whether it could strike the target standing here. */
    private boolean atTarget(BlockPos at, LivingEntity t) {
        AABB body = t.getBoundingBox();
        // A rider counts down to the ground it rides on: a charge from there catches them, however small the boss is under their seat.
        if (t.isPassenger()) body = body.setMinY(Math.min(body.minY, t.getRootVehicle().getY()));
        return Unstick.boxAt(boss, at).inflate(1, 0, 1).intersects(body);
    }

    /**
     * Ground outside {@code area} it can leap to, nearest {@code toward} first: one that leads to the target if there is
     * one, else (if it is shut in) one it can walk away from.
     */
    @Nullable
    private BlockPos exit(ServerLevel level, Area area, BlockPos toward, @Nullable LivingEntity to) {
        BlockPos from = boss.blockPosition();
        int r = BossStuck.LEAP_ACROSS;
        List<BlockPos> spots = new ArrayList<>();
        for (int up = -BossStuck.LEAP_UP; up <= BossStuck.LEAP_UP; up++) {
            // Straight up first: once its head meets a roof there is nothing higher to reach.
            if (up > 0 && !level.noCollision(boss, boss.getBoundingBox().move(0, up, 0))) break;
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                BlockPos p = from.offset(x, up, z);
                if (!area.spots.contains(p) && !ring.outside(p.getX() + 0.5, p.getZ() + 0.5) && Unstick.fits(level, boss, p) && Unstick.supported(level, boss, p) && Unstick.safe(boss, p)) spots.add(p);
            }
        }
        spots.sort(Comparator.comparingDouble(p -> p.distSqr(toward)));
        BlockPos out = null;
        int checked = 0;
        Set<BlockPos> tried = new HashSet<>();
        for (BlockPos p : spots) {
            if (tried.contains(p) || !clearLeap(level, p)) continue;
            if (++checked > EXIT_CHECKS) break;
            Area there = walk(level, p, to);
            if (there.reached) return p;
            if (out != null || !there.free) tried.addAll(there.spots); // the same ground leads nowhere from its other spots
            if (out == null && !area.free && there.free) out = p;
        }
        return out;
    }

    /** Nothing in the way straight up to the height of {@code p}, across to it, and down onto it if it is lower. */
    private boolean clearLeap(ServerLevel level, BlockPos p) {
        AABB box = boss.getBoundingBox();
        double top = Math.max(0, p.getY() - boss.getY()) + 0.2;
        if (!level.noCollision(boss, box.expandTowards(0, top, 0))) return false;
        double dx = p.getX() + 0.5 - boss.getX(), dz = p.getZ() + 0.5 - boss.getZ();
        int steps = (int) Math.ceil(Math.hypot(dx, dz) * 2);
        for (int i = 1; i <= steps; i++)
            if (!level.noCollision(boss, box.move(dx * i / steps, top, dz * i / steps))) return false;
        return level.noCollision(boss, Unstick.boxAt(boss, p).expandTowards(0, Math.max(0, boss.getY() - p.getY()), 0));
    }

    /** Leaps off a height it can't walk down from, towards whoever it is fighting. */
    void hopDown() {
        if (!(boss.level() instanceof ServerLevel level) || leaping()) return;
        LivingEntity t = boss.getTarget();
        BlockPos exit = exit(level, walk(level, boss.blockPosition(), null), t != null ? t.blockPosition() : boss.blockPosition(), null);
        if (exit != null) leap(level, exit);
    }

    // ---- leaping ---------------------------------------------------------------------------------------------

    private void leap(ServerLevel level, BlockPos to) {
        leapTo = Vec3.atBottomCenterOf(to);
        leapLeft = LEAP_TICKS;
        boss.getNavigation().stop();
        boss.playSound(PrimordiaSounds.LEAP.get(), 1.4f, 0.6f);
        dust(level, 16);
        leapTick();
    }

    /** Up to the height of the ledge, scrabbling at the wall, then across onto it (or down, for one stuck on a height). */
    private void leapTick() {
        Vec3 to = leapTo;
        double dx = to.x - boss.getX(), dz = to.z - boss.getZ(), off = Math.hypot(dx, dz), up = to.y + 0.1 - boss.getY();
        if (--leapLeft <= 0 || !boss.isAlive() || boss.isPassenger() || off < 0.3 && Math.abs(up) <= 0.2 || off < 0.3 && boss.onGround()) {
            leapTo = null;
            boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
            return;
        }
        boss.getNavigation().stop();
        boss.resetFallDistance();
        if (up > 0) {
            boss.setDeltaMovement(0, Math.min(RISE, up), 0);
            if (leapLeft % 4 == 0 && boss.level() instanceof ServerLevel level) dust(level, 6);
        } else if (off < 0.3) {
            boss.setDeltaMovement(0, Math.max(-RISE, up), 0); // over the edge and down
        } else {
            double v = Math.min(ACROSS, off);
            boss.setDeltaMovement(dx / off * v, 0, dz / off * v);
            boss.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        }
        boss.hasImpulse = true;
        boss.hurtMarked = true;
    }

    private void dust(ServerLevel level, int n) {
        BlockState ground = boss.getBlockStateOn();
        if (ground.isAir()) ground = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), boss.getX(), boss.getY() + 0.2, boss.getZ(), n,
                boss.getBbWidth() * 0.5, 0.2, boss.getBbWidth() * 0.5, 0.1);
    }

    // ---- breaking out ----------------------------------------------------------------------------------------

    /**
     * Shut in, it smashes one layer of the thinnest wall near it with open ground behind, the side toward its target
     * first. The blocks drop, so whoever built the trap gets them back. Never in claimed land, never containers, and
     * not with mob griefing off.
     */
    private boolean breakOut(ServerLevel level, Area area, BlockPos toward) {
        if (!net.neoforged.neoforge.event.EventHooks.canEntityGrief(level, boss)) return false;
        List<BlockPos> layer = null;
        double best = Double.MAX_VALUE;
        double reach = boss.getBbWidth() / 2 + 2;
        for (BlockPos from : area.spots) {
            double off = Math.sqrt(flat(from, boss.blockPosition()));
            if (off > reach) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                List<BlockPos> first = null;
                for (int k = 1; k <= BossStuck.WALL + (int) Math.ceil(boss.getBbWidth()); k++) {
                    BlockPos p = from.relative(d, k);
                    if (area.spots.contains(p)) break;
                    List<BlockPos> blocks = inTheWay(level, p);
                    if (blocks == null) break; // something here won't give
                    if (!blocks.isEmpty()) {
                        if (first == null) first = blocks;
                        continue;
                    }
                    BlockPos ground = ground(level, p);
                    if (first == null || ground == null || area.spots.contains(ground)) break;
                    double cost = k * 4 + off + Math.sqrt(p.distSqr(toward));
                    if (cost < best && walk(level, ground, null).free) {
                        best = cost;
                        layer = first;
                    }
                    break;
                }
            }
        }
        if (layer == null) return false;
        for (BlockPos p : layer) level.destroyBlock(p, true, boss);
        boss.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        boss.playSound(PrimordiaSounds.CHARGE_CRASH.get(), 1.4f, 0.6f);
        boss.getNavigation().stop(); // the way has changed
        return true;
    }

    /** The first ground within a safe drop under this spot, which its body already fits in. */
    @Nullable
    private BlockPos ground(ServerLevel level, BlockPos p) {
        for (int drop = 0; drop <= BossStuck.MAX_DROP; drop++) {
            BlockPos at = p.below(drop);
            if (!Unstick.fits(level, boss, at)) return null;
            if (Unstick.supported(level, boss, at)) return at;
        }
        return null;
    }

    /** The blocks its body would run into standing here, or null if one of them can't be broken. */
    @Nullable
    private List<BlockPos> inTheWay(ServerLevel level, BlockPos at) {
        AABB box = Unstick.boxAt(boss, at).deflate(1e-4);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            BlockState s = level.getBlockState(p);
            var shape = s.getCollisionShape(level, p);
            if (shape.isEmpty() || shape.toAabbs().stream().noneMatch(b -> b.move(p).intersects(box))) continue;
            if (!BossStuck.breaks(s.getDestroySpeed(level, p)) || s.hasBlockEntity()
                    || Claims.ownerAt(level.getServer(), level.dimension(), p).isPresent()) return null;
            out.add(p.immutable());
        }
        return out;
    }

    // ---- going home ------------------------------------------------------------------------------------------

    @Nullable
    BlockPos home() {
        return lair() != null ? lair() : boss.homeNest() != null ? boss.homeNest() : calmGround;
    }

    /** Ends the fight: back to its lair at full health. One already there, or with nowhere to go, heals where it is. */
    private void goHome(ServerLevel level, Area area) {
        BlockPos home = home(), at = null;
        boolean there = home != null && home.closerThan(boss.blockPosition(), Unstick.LAND_REACH + 1);
        if (home != null && !(there && area.free)) at = landing(level, home);
        if (!area.free && (at == null || area.spots.contains(at)) && !boss.isAlpha()) at = surface(level); // its lair is the trap
        if (at != null) Unstick.move(level, boss, at);
        boss.setTarget(null);
        boss.setLastHurtByMob(null);
        boss.getNavigation().stop();
        boss.recovery().wentHome();
        calmGround = null;
        target = null;
        stuck.reset();
    }

    /** Puts it back at its lair at full health: walking there didn't work. */
    void putHome() {
        if (boss.level() instanceof ServerLevel level) goHome(level, walk(level, boss.blockPosition(), null));
    }

    @Nullable
    private BlockPos landing(ServerLevel level, BlockPos home) {
        BlockPos at = Unstick.landing(level, boss, home, 0);
        return at != null ? at : Unstick.landing(level, boss, home, 0, false, Integer.MAX_VALUE);
    }

    /** Open ground under the sky near it, for one whose lair is unknown or the trap itself. */
    @Nullable
    private BlockPos surface(ServerLevel level) {
        if (level.dimensionType().hasCeiling()) return null;
        BlockPos from = boss.blockPosition();
        for (int r = 0; r <= 32; r += 8)
            for (int x = -r; x <= r; x += 8) for (int z = -r; z <= r; z += 8) {
                if (Math.max(Math.abs(x), Math.abs(z)) != r || !level.hasChunkAt(from.offset(x, 0, z))) continue;
                BlockPos at = Unstick.landing(level, boss, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, from.offset(x, 0, z)), 0);
                if (at != null && walk(level, at, null).free) return at;
            }
        return null;
    }

    // ---- tests -----------------------------------------------------------------------------------------------

    /** Whether it can walk clear of {@code at}. */
    public boolean canWalkAwayFrom(BlockPos at) {
        return boss.level() instanceof ServerLevel level && walk(level, at, null).free;
    }
}
