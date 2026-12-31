package dev.primordia.neoforge.entity;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.anim.Personality;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.Nature;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.companion.Stalk;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;

/**
 * Holds a companion low while its owner stalks ({@link PackStalk}), and creeps it to its own place round the prey if it
 * trusts them enough. One that finds no way there stays with its owner. It ends as the companion goes in.
 */
final class StalkGoal extends Goal {
    private static final int REPATH = 15, THINK_AGAIN = 100;
    /** It lets a spot go once the prey has moved this far from under it, blocks. */
    private static final double MOVED = 4;
    /** As near its spot as a wide body gets by walking, blocks. */
    private static final double NEAR = 1.8;
    /** One that holds by its owner comes this near first. */
    private static final double BY_OWNER = 7;

    private final CreatureEntity c;
    private int ticks, repath, spotFor, freeze, failed;
    private double leftBefore;
    private boolean noWayUp;
    @Nullable private Vec3 spot, preyAt;
    @Nullable private LivingEntity prey;

    StalkGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() { return c.isTame() && c.getTarget() == null && PackStalk.reads(c) && PackStalk.prey(c) != null; }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() {
        ticks = repath = spotFor = freeze = failed = 0;
        spot = null;
        noWayUp = false;
        prey = null;
        c.getNavigation().stop();
        c.setShiftKeyDown(true);
    }

    @Override
    public void stop() {
        c.getNavigation().stop();
        c.setShiftKeyDown(false);
        lies(BodyTalk.NONE);
    }

    /** How it lies once it is where it means to be, and none of that on the way there. */
    private void lies(BodyTalk how) {
        BodyTalk now = c.talk();
        if (now != how && (now == BodyTalk.NONE || now == BodyTalk.FLAT || now == BodyTalk.TWITCH)) c.talk(how, 0);
    }

    @Override
    public void tick() {
        prey = PackStalk.prey(c);
        LivingEntity owner = c.getOwner();
        if (prey == null || owner == null) return;
        c.setShiftKeyDown(true);
        ticks++;
        Personality nature = c.temper().temperament();
        look(nature, owner);
        lies(!c.getNavigation().isDone() || ticks < 10 ? BodyTalk.NONE : nature == Personality.LAZY || c.packFight().place() == Place.FAR ? BodyTalk.FLAT
                : nature == Personality.PLAYFUL ? BodyTalk.TWITCH : BodyTalk.NONE);
        if (PackStalk.phase(c) != Stalk.Phase.HOLD || ticks <= Nature.settles(nature)) return;
        // A skittish one stops dead whenever the prey stirs.
        if (nature == Personality.SKITTISH && prey.getDeltaMovement().horizontalDistanceSqr() > 0.004) freeze = 15;
        if (freeze > 0) {
            freeze--;
            c.getNavigation().stop();
            repath = 0;
            return;
        }
        spotFor++; // only the time it could go: standing frozen says nothing about the way there
        // Asked for a new path in mid jump it gets none, and would drop the one it is climbing by.
        if (--repath > 0 || !c.onGround() && !c.isInWater() && !c.onClimbable()) return;
        repath = REPATH;
        go(nature, owner);
    }

    /** At the prey; a curious one looks to its owner and back. */
    private void look(Personality nature, LivingEntity owner) {
        boolean toOwner = nature == Personality.CURIOUS ? ticks % 70 > 50 : ticks < 12 && nature != Personality.PLAYFUL;
        c.getLookControl().setLookAt(toOwner ? owner : prey, 20, 30);
    }

    private void go(Personality nature, LivingEntity owner) {
        if (!PackStalk.familiar(c) || failed >= 3) {
            if (c.distanceTo(owner) <= BY_OWNER) c.getNavigation().stop();
            else c.getNavigation().moveTo(owner, PackStalk.creep(c));
            return;
        }
        if (spot == null || preyAt.distanceToSqr(prey.position()) > MOVED * MOVED || spotFor >= THINK_AGAIN && c.position().distanceToSqr(spot) > 9) {
            // As far from it as it was the last time: there is no way up there.
            double left = spot == null ? Double.MAX_VALUE : c.position().distanceTo(spot);
            if (spotFor >= THINK_AGAIN && spot != null && left > leftBefore - 2) noWayUp = true;
            spot = choose(nature, owner);
            leftBefore = c.position().distanceTo(spot);
            preyAt = prey.position();
            spotFor = 0;
        }
        Vec3 to = spot.subtract(c.position());
        if (to.horizontalDistanceSqr() < NEAR * NEAR) {
            c.getNavigation().stop();
            return;
        }
        double[] leg = Stalk.leg(c.getX() - prey.getX(), c.getZ() - prey.getZ(), spot.x - prey.getX(), spot.z - prey.getZ());
        Vec3 next = prey.position().add(leg[0], 0, leg[1]);
        next = next.subtract(spot).horizontalDistanceSqr() < 0.1 ? spot : ground(next);
        double hurry = to.horizontalDistanceSqr() > 12 * 12 && nature != Personality.LAZY ? 1.2 : 1; // in time to be of use
        if (c.getNavigation().moveTo(next.x, next.y, next.z, PackStalk.creep(c) * hurry)) failed = 0;
        else if (to.horizontalDistanceSqr() > 9 && ++failed < 3) spot = null;
    }

    private Vec3 choose(Personality nature, LivingEntity owner) {
        Place place = c.packFight().place();
        boolean softly = c.has(Abilities.STEALTH);
        double[] at = Stalk.spot(place, nature, softly, c.temper().shyOf(prey), PackStalk.slot(c), owner.getX() - prey.getX(), owner.getZ() - prey.getZ());
        Vec3 flat = prey.position().add(at[0], 0, at[1]);
        if (place == Place.BEHIND && !noWayUp) {
            Vec3 high = ledge(flat);
            if (high != null) return high;
        }
        if (place == Place.FLANK && c.has(Abilities.SWIM)) {
            Vec3 pool = water(flat);
            if (pool != null) return pool;
        }
        return nature == Personality.CURIOUS && place != Place.FRONT && place != Place.FAR ? cover(flat) : ground(flat);
    }

    /** The highest ground near {@code flat} that looks down on the prey, for one with wings. */
    @Nullable
    private Vec3 ledge(Vec3 flat) {
        Vec3 best = null;
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 4, r = 3 + 3 * (i / 8);
            Vec3 g = ground(flat.add(Math.cos(a) * r, 6, Math.sin(a) * r));
            double up = g.y - prey.getY(), off = g.subtract(prey.position()).horizontalDistance();
            if (up >= 3 && off >= 5 && off <= up * 3 + 6 && (best == null || g.y > best.y)) best = g;
        }
        return best;
    }

    /** Water near {@code flat} to lie in, for a swimmer. */
    @Nullable
    private Vec3 water(Vec3 flat) {
        return BlockPos.findClosestMatch(BlockPos.containing(flat), 5, 2, b -> c.level().getFluidState(b).is(FluidTags.WATER) && c.level().getFluidState(b.above()).isEmpty())
                .map(Vec3::atBottomCenterOf).orElse(null);
    }

    /** The spot round here that the prey sees least of. */
    private Vec3 cover(Vec3 flat) {
        Vec3 out = flat.subtract(prey.position()).multiply(1, 0, 1).normalize(), first = ground(flat);
        for (int i = 0; i < 7; i++) {
            int side = (i & 1) == 0 ? -(i + 1) / 2 : (i + 1) / 2;
            Vec3 g = i == 0 ? first : ground(flat.add(-out.z * side * 1.6 + out.x, 0, out.x * side * 1.6 + out.z));
            boolean grass = !c.level().getBlockState(BlockPos.containing(g)).isAir();
            if (grass || c.level().clip(new ClipContext(prey.getEyePosition(), g.add(0, c.getBbHeight() * 0.4, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, prey)).getType() != HitResult.Type.MISS) return g;
        }
        return first;
    }

    /** The ground at or near this height. */
    private Vec3 ground(Vec3 at) {
        BlockPos.MutableBlockPos b = BlockPos.containing(at).above(4).mutable();
        for (int i = 0; i < 14; i++, b.move(0, -1, 0)) {
            var under = b.below();
            if (!c.level().getBlockState(under).getCollisionShape(c.level(), under).isEmpty() && c.level().getBlockState(b).getCollisionShape(c.level(), b).isEmpty())
                return new Vec3(at.x, b.getY(), at.z);
        }
        return at;
    }
}
