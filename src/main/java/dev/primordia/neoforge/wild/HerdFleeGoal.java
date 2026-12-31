package dev.primordia.neoforge.wild;

import dev.primordia.core.wild.FoodChain;
import dev.primordia.core.wild.SeaLife;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import javax.annotation.Nullable;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * A wild herd member running from a hunter after the alarm (see {@link FoodChains#alarm}): first to the point the
 * whole herd was given, so they leave together, then on away from the hunter for as long as it keeps coming.
 */
public final class HerdFleeGoal extends Goal {
    private final CreatureEntity c;
    private int repath, turnIn;
    private static final int TRIES = 4, TURNS_EVERY = 8;

    public HerdFleeGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        FoodChains.State s = c.foodChain();
        return s.threat() != null && s.threat().isAlive() && !c.isTame() && !c.isDowned() && !c.impress().active()
                && c.level().getGameTime() < s.panicUntil;
    }

    @Override
    public void start() {
        repath = 0;
        hole = null;
        if (c.isAquatic() && sea() || crack()) return;
        Vec3 to = c.foodChain().fleeTo;
        if (to == null || !c.elements().canStayAt(net.minecraft.core.BlockPos.containing(to)) || !c.getNavigation().moveTo(to.x, to.y, to.z, FoodChain.FLEE_SPEED)) away();
    }

    @Override
    public void stop() {
        c.getNavigation().stop();
    }

    @Override
    public void tick() {
        FoodChains.State s = c.foodChain();
        LivingEntity threat = s.threat();
        if (threat == null) return;
        // Still being chased: the panic lasts as long as the hunter is on someone close by.
        boolean hunting = threat instanceof CreatureEntity h && h.foodChain().prey() != null;
        if (hunting && c.distanceToSqr(threat) < FoodChain.ALARM_RANGE * FoodChain.ALARM_RANGE)
            s.panicUntil = c.level().getGameTime() + FoodChain.PANIC_TICKS;
        if (c.isAquatic() && sea() || crack()) return;
        if (threat instanceof net.minecraft.world.entity.player.Player) {
            if (c.getTarget() == threat) c.setTarget(null); // it is running, not turning at bay
            if (--turnIn <= 0) {
                turnIn = TURNS_EVERY;
                FoodChains.turn(c, threat);
            }
            if (s.swerves && on(s)) return;
            if (s.heading != null && c.getNavigation().isDone()) { // on with the herd, rather than each its own way
                s.fleeTo = c.position().add(s.heading.scale(FoodChain.FLEE_DISTANCE));
                if (on(s)) return;
            }
        }
        if (--repath <= 0 && c.getNavigation().isDone()) {
            repath = 5;
            away();
        }
    }

    /** On the way its herd runs; false if there is no going on there. */
    private boolean on(FoodChains.State s) {
        s.swerves = false;
        Vec3 to = s.fleeTo;
        return to != null && c.elements().canStayAt(BlockPos.containing(to)) && c.getNavigation().moveTo(to.x, to.y, to.z, FoodChain.FLEE_SPEED);
    }

    /** What one of the sea does in place of running: circles in its school's ball, closes up, or makes for cover. False to run. */
    private boolean sea() {
        FoodChains.State s = c.foodChain();
        SeaLife.Way way = FoodChains.way(c);
        if (way == SeaLife.Way.CREEP) {
            c.getNavigation().stop();
            return true;
        }
        if (s.balled() && s.fleeTo != null) {
            if (--repath > 0) return true;
            repath = 4;
            long since = c.level().getGameTime() - s.ballSince;
            double[] d = SeaLife.ball(s.ballPlace, s.ballSize, since);
            Vec3 off = s.fleeTo.subtract(s.threat.position()).multiply(1, 0, 1).normalize().scale(Math.min(since, 20) * SeaLife.DRIFTS);
            c.getNavigation().moveTo(s.fleeTo.x + d[0] + off.x, s.fleeTo.y + d[1], s.fleeTo.z + d[2] + off.z, FoodChain.FLEE_SPEED);
            return true;
        }
        if (way != SeaLife.Way.HIDE) return false;
        if (--repath > 0) return true;
        repath = 20;
        BlockPos to = cover(c);
        return to != null && c.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, FoodChain.FLEE_SPEED * 1.2);
    }

    @Nullable private BlockPos hole;

    /** A grub digger makes for a crack in the rock, and what was after it gives up once it is in there. False to run. */
    private boolean crack() {
        if (DeepLives.way(c) != dev.primordia.core.wild.DeepLife.Way.DIG || !(c.level() instanceof net.minecraft.server.level.ServerLevel level)) return false;
        LivingEntity threat = c.foodChain().threat();
        if (threat == null) return false;
        if (DeepLives.crack(level, c.blockPosition())) {
            c.getNavigation().stop();
            if (threat instanceof CreatureEntity h && h.foodChain().prey() == c) {
                h.foodChain().giveUp(h);
                h.setTarget(null);
            }
            return true;
        }
        if (hole != null && c.getNavigation().isDone() && c.position().distanceToSqr(Vec3.atBottomCenterOf(hole)) < 2.5 * 2.5) { // right in, not up to its mouth
            c.getMoveControl().setWantedPosition(hole.getX() + 0.5, hole.getY(), hole.getZ() + 0.5, FoodChain.FLEE_SPEED);
            return true;
        }
        if (--repath > 0) return true;
        repath = 20;
        BlockPos to = hole = DeepLives.hide(c, threat.position());
        if (to != null && c.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, FoodChain.FLEE_SPEED * 1.1)) return true;
        repath = 0;
        return false;
    }

    /** Water beside coral or among weed close by, or null. */
    @Nullable
    static BlockPos cover(CreatureEntity c) {
        int r = SeaLife.HIDES_WITHIN;
        return BlockPos.findClosestMatch(c.blockPosition(), r, 4, p -> {
            var s = c.level().getBlockState(p);
            return s.is(BlockTags.CORALS) || s.is(BlockTags.CORAL_PLANTS) || s.is(Blocks.KELP_PLANT) || s.is(Blocks.TALL_SEAGRASS);
        }).map(BlockPos::immutable).orElse(null);
    }

    private void away() {
        LivingEntity threat = c.foodChain().threat();
        if (threat == null) return;
        Vec3 to = null;
        for (int i = 0; i < TRIES && to == null; i++) { // not up the beach, nor out to sea
            to = DefaultRandomPos.getPosAway(c, 16, 7, threat.position());
            if (to != null && !c.elements().canStayAt(net.minecraft.core.BlockPos.containing(to))) to = null;
        }
        if (to != null) c.getNavigation().moveTo(to.x, to.y, to.z, FoodChain.FLEE_SPEED);
    }
}
