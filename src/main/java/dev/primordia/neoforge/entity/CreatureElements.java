package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.Order;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.dwell.Elements;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Ticks;
import dev.primordia.neoforge.wild.FoodChains;
import dev.primordia.neoforge.wild.spawn.WaterLifeGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.goal.Goal;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * Water and dry land for one creature ({@code docs/elements.md}). Wildlife hunts and flees only where it can stay. A
 * companion follows its owner out of there until its clock has run out, then goes back to the edge and waits; told to
 * follow once more, it comes regardless. One with no lungs is hurt by the dry. The dark and the glare stop nobody.
 */
public final class CreatureElements {
    /** Half seconds it goes on after someone who has got out of its reach. */
    private static final int GIVES_UP = 4;
    /** How far back it goes to the last place it could stay, and how near to it is there, blocks. */
    private static final double BACK = 48, THERE = 6;
    /** The dry and the water leave a companion this share of its health: it is spent, not lost for walking with its owner. */
    private static final float SPARED = 0.25f;

    private final CreatureEntity c;
    /** How much of its time out of its element is used up, 0 to 1. */
    private double clock;
    private boolean waits, sentIn;
    private int outOfReach;
    /** Where it last was in its element. */
    @Nullable private BlockPos edge;

    CreatureElements(CreatureEntity c) { this.c = c; }

    public Elements.Body body() { return new Elements.Body(c.dwelling(), c.abilities()); }

    /** How much of its time out of its element is used up, 0 to 1. */
    public double clock() { return clock; }

    public void clock(double now) { clock = Math.clamp(now, 0, 1); }

    /** Whether it waits at the edge of its element for its owner to come back. */
    public boolean waits() { return waits; }

    // ---- where it can stay ---------------------------------------------------------------------------------------

    /** Whether it can live in a layer. Wild waders go in and out of the water as they please. */
    public boolean canStay(Dwelling layer) {
        return !PlayerElements.on() || body().canStay(layer) || layer == Dwelling.WATER && c.isAmphibious();
    }

    /** Whether it can live on the seabed. With the elements off, whatever has a fin can. */
    public boolean breathesInWater() {
        if (!PlayerElements.on()) return c.has(Abilities.SWIM) || c.dwelling() == Dwelling.WATER;
        return body().canStay(Dwelling.WATER) || c.wades();
    }

    /** Whether it can live at a Nest in this layer. Anyone can on land and in a Den. */
    public boolean canLiveAt(Dwelling place) { return place != Dwelling.WATER || breathesInWater(); }

    /** The layer something is in, or null in the shallows, where everyone can go. */
    @Nullable
    private static Dwelling layer(Entity e) {
        if (e.isUnderWater() || afloat(e)) return Dwelling.WATER;
        return e.isInWaterOrBubble() ? null : Dwelling.LAND;
    }

    /**
     * Whether it swims, with nothing underfoot: deep in the water, or with more water under it. How deep it sits isn't
     * enough, as a swimmer at the top bobs about the very depth that Minecraft floats it at.
     */
    private static boolean afloat(Entity e) {
        return !e.onGround() && !e.isPassenger() && !(e instanceof Player p && p.getAbilities().flying)
                && (e.getFluidHeight(FluidTags.WATER) > e.getFluidJumpThreshold() || e.level().getFluidState(e.blockPosition().below()).is(FluidTags.WATER));
    }

    private boolean reaches(@Nullable Dwelling layer) { return layer == null || canStay(layer); }

    /** Whether it would go after {@code e} where that is now. Only free wildlife is particular about it. */
    public boolean hunts(LivingEntity e) { return !FoodChains.inChain(c) && !c.isAquatic() || reaches(layer(e)); }

    /** Whether it can stay at a spot it might run to. */
    public boolean canStayAt(BlockPos p) {
        return canStay(c.level().getFluidState(p).is(FluidTags.WATER) ? Dwelling.WATER : Dwelling.LAND);
    }

    /** Whether a blow is the water's or the dry's, and would take a companion below what they leave it. */
    boolean spared(DamageSource by, float amount) {
        return PlayerElements.on() && c.isTame() && (by.is(DamageTypes.DROWN) || by.is(DamageTypes.DRY_OUT)) && c.getHealth() - amount < c.getMaxHealth() * SPARED;
    }

    /** Whether water can drown it. */
    boolean drowns() {
        if (!PlayerElements.on()) return !c.has(Abilities.SWIM) && !c.livesInWater();
        return !canStay(Dwelling.WATER) && !((c.isApex() || c.isGiant()) && c.has(Abilities.SWIM));
    }

    // ---- each tick -----------------------------------------------------------------------------------------------

    void tick() {
        if (Ticks.every(c, 10)) giveUp();
        if (Ticks.every(c, 20)) second();
    }

    /** Whoever it is after has got out of its reach and out of its bite: it lets them go. */
    private void giveUp() {
        LivingEntity t = c.getTarget();
        if (t == null || hunts(t) || c.isWithinMeleeAttackRange(t)) {
            outOfReach = 0;
            return;
        }
        if (++outOfReach < GIVES_UP) return;
        outOfReach = 0;
        c.foodChain().giveUp(c);
        c.setTarget(null);
        c.getNavigation().stop();
    }

    /** Looked after where it lives: at a Nest, in a Pen, in a tribe or a town. */
    private boolean tended() { return c.order() == Order.NEST || c.groupOwner().isPresent(); }

    /** One second of it, as the tick gives. */
    public void secondForTest() { second(); }

    private void second() {
        if (!PlayerElements.on() || tended() || c.isApex() || c.isGiant()) {
            clock = 0;
            waits = sentIn = false;
            return;
        }
        if (c.isDowned() || !c.isAlive()) return;
        Elements.Body body = body();
        Dwelling in = layer(c);
        boolean dryBody = !body.breathesAir();
        // Any sea will do for one of its own, whatever a planet fills it with.
        Elements.Footing footing = dryBody
                ? c.isInWaterOrBubble() || c.isInFluidType() ? Elements.Footing.WATER : c.isInWaterOrRain() ? Elements.Footing.RAIN : Elements.Footing.DRY
                : in == Dwelling.WATER && !canStay(Dwelling.WATER) ? Elements.Footing.DRY : Elements.Footing.WATER;
        if (settled()) edge = spot();
        boolean relaxed = PlayerElements.relaxed();
        clock = Elements.dry(clock, dryBody ? body.wetSeconds(relaxed) : body.breathSeconds(relaxed), footing);
        if (clock == 0) sentIn = false;
        follow();
        if (dryBody && clock >= 1 && footing == Elements.Footing.DRY)
            c.hurt(c.damageSources().dryOut(), Elements.WET_HURT);
    }

    /** Whether it goes on following its owner. */
    private void follow() {
        LivingEntity owner = c.isTame() && c.followsOwner() ? c.getOwner() : null;
        if (owner == null || c.order() == Order.STAY) {
            waits = false;
            return;
        }
        if (waits) {
            if (reaches(layer(owner)) || crossing(owner)) waits = false;
        } else if (clock >= 1 && !sentIn && !reaches(layer(owner)) && !crossing(owner) && back() != null) {
            waits = true;
            if (owner instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, body().breathesAir() ? "elements.waits_ashore" : "elements.waits_in_water", c.getName().getString());
        }
    }

    /** Whether its owner swims off along the top of the water, away from its bank. It breathes up there too, so it goes with them. */
    private boolean crossing(LivingEntity owner) {
        if (!body().breathesAir() || !owner.isInWater() || edge == null) return false;
        double dx = owner.getX() - edge.getX() - 0.5, dz = owner.getZ() - edge.getZ() - 0.5;
        return Math.hypot(dx, dz) > dev.primordia.core.companion.CompanionRules.CROSSING_FROM
                && c.level().getFluidState(BlockPos.containing(owner.getEyePosition()).above()).isEmpty();
    }

    /** Its owner tells it to follow: one that waited at the edge comes after them, whatever it costs. */
    void toldToFollow() {
        if (!waits) return;
        waits = false;
        sentIn = true;
    }

    /** Whether it is well inside its element: on dry ground, or in the water. Bobbing at the bank is neither. */
    private boolean settled() { return body().breathesAir() ? c.onGround() && !c.isInWaterOrBubble() : c.isInWaterOrBubble(); }

    /** Where it is, or on land, if it leans out from the bank with its middle over the water, the bank it stands on. */
    private BlockPos spot() {
        BlockPos at = c.blockPosition();
        return c.onGround() && !c.isInWaterOrBubble() && c.level().getFluidState(at.below()).is(FluidTags.WATER) ? c.getOnPos().above() : at;
    }

    /** Where it goes back to: the last place it could stay, or water close by. */
    @Nullable
    private BlockPos back() {
        if (edge != null && edge.distSqr(c.blockPosition()) <= BACK * BACK && canStayAt(edge)) return edge;
        return body().breathesAir() ? null : WaterLifeGoal.nearestWater((ServerLevel) c.level(), c.blockPosition(), WaterLifeGoal.BEACH_RANGE);
    }

    /** Back to the edge, and not far from it until its owner is in reach again. */
    static final class WaitGoal extends Goal {
        private final CreatureEntity c;
        @Nullable private BlockPos to;
        private int repath;

        WaitGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (!c.elements().waits() || c.getTarget() != null || c.isOrderedToSit() || c.isPassenger() || c.isLeashed()) return false;
            if (to == null || !c.elements().canStayAt(to)) to = c.elements().back();
            return to != null && (!c.elements().settled() || to.distSqr(c.blockPosition()) > THERE * THERE);
        }

        @Override
        public void start() { repath = 0; }

        @Override
        public void tick() {
            if (--repath > 0) return;
            repath = adjustedTickDelay(20);
            c.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.1);
        }

        @Override
        public void stop() {
            c.getNavigation().stop();
            if (!c.elements().waits()) to = null;
        }
    }
}
