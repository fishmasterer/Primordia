package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.WaterAndAir;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * What the charge is for the two apexes that don't live on the ground (rules in {@link WaterAndAir}): Undertow's surge
 * through water, which beaches it if it ends on land, and Highwing's dive. Not saved.
 */
final class ApexRush {
    private static final UUID SWIMMER = ApexDesigns.idOf(ApexDesigns.SELKE), ELDER = ApexDesigns.idOf(ApexDesigns.REEF), FLIER = ApexDesigns.idOf(ApexDesigns.LOFT);
    /** It looks this far down for ground to dive to, blocks. */
    private static final int GROUND_BELOW = 8;

    private final CreatureEntity boss;
    /** Its charge has been through water. */
    private boolean surging;
    /** Its last charge left it lying on land. */
    private boolean landed;
    /** Where it took off, and where it comes down; null on the ground. */
    private Vec3 from, spot;
    private int diving;
    /** The middle of the circle it flies, inside its ring. */
    private Vec3 centre;
    /** Its spot is on top of something its prey stands under; and it came down there and hasn't hopped off yet. */
    private boolean roofed, perched;
    /** Its last dive came down on a roof, or the Elder's last surge on a sandbar, and it has struck nobody since: it won't fall for that again. */
    private boolean wary;

    ApexRush(CreatureEntity boss) { this.boss = boss; }

    private boolean is(UUID design) { return boss.isApex() && !boss.isTame() && boss.genome().filter(g -> g.id().equals(design)).isPresent(); }

    /** Undertow, the Tidecrown Elder and the Drifting Giant. */
    boolean swims() { return is(SWIMMER) || is(ELDER) || deepSwimmer(); }

    /** One at home at any depth: it goes for its target where that is, and not along the surface. */
    private boolean deepSwimmer() { return boss.isGiant() && boss.isAquatic() || elder(); }

    /** The Tidecrown Elder, while it is an apex. */
    boolean elder() { return is(ELDER); }

    boolean flies() { return is(FLIER); }

    /** The sea thrown at whoever is near: each of the two apexes in its own way, and a giant as any big animal does. */
    void waveSound() {
        if (is(ELDER)) boss.playSound(PrimordiaSounds.APEX_ELDER_SURGE.get(), 2.5f, 1);
        else if (boss.isApex()) boss.playSound(PrimordiaSounds.APEX_UNDERTOW_WAVE.get(), 2.5f, 1);
        else boss.playSound(PrimordiaSounds.TIDE_SPLASH.get(), 1.6f, 0.6f);
    }

    /** It took off for a dive and isn't down yet. */
    boolean airborne() { return from != null; }

    /** Whether it can get at someone by swimming, wherever its way on foot leads. */
    boolean swimsTo(LivingEntity t) { return t.isInWater() && t.distanceTo(boss) <= WaterAndAir.SWIM_REACH && swims(); }

    /** Whether its last charge ended with it on land: that is its opening, so nothing follows but the end of its signature. */
    boolean landed() { return landed; }

    /** It came down on an arch or a roof, and lies there spent. */
    boolean perched() { return perched; }

    /** Ticks it rests after a charge that began or ended out of the ordinary, or {@code usual}. */
    int rest(int usual) { return landed ? WaterAndAir.LANDED_REST_TICKS : surging ? MoveRules.Weight.HEAVY.recovery : usual; }

    // ---- the surge ------------------------------------------------------------------------------------------

    /** A charge begins to run. */
    void runs() {
        landed = false;
        surging = boss.isInWater() && swims();
    }

    double speed() { return surging ? WaterAndAir.SURGE_SPEED : MoveRules.CHARGE_RUN_SPEED; }

    /** Its climb as it runs: a surge keeps to the surface. */
    double climb(double usual) {
        surging |= boss.isInWater() && swims(); // off the shore into the water
        if (!surging || !boss.isInWater()) return usual;
        LivingEntity aim = boss.getTarget();
        if (deepSwimmer()) return aim == null ? 0 : Math.clamp(aim.getY(0.5) - boss.getY(0.5), -WaterAndAir.SURGE_CLIMB, WaterAndAir.SURGE_CLIMB);
        return boss.isUnderWater() || boss.getFluidHeight(FluidTags.WATER) > WaterAndAir.SURGE_DRAUGHT ? 0.15 : 0;
    }

    /** Its surge has carried it out onto dry ground: it goes no further. */
    boolean aground() { return surging && !boss.isInWater() && boss.onGround(); }

    /** A charge stopped running, against something solid or not. True if that was a surge, which a shore beaches instead of stunning. */
    boolean stops(boolean wall) {
        if (!surging) return false;
        landed = wall || !boss.isInWater();
        wary = landed && is(ELDER);
        if (landed) ApexShow.once(boss, ApexFx.SPLASH, Dye.WATER, boss.position(), boss.getBbWidth() * 0.6, boss.getBbWidth() * 1.8);
        return true;
    }

    // ---- the dive -------------------------------------------------------------------------------------------

    /** Takes off, circles for the wind-up and dives on where {@code at} stood when its aim locked. */
    void dive(LivingEntity at) {
        landed = surging = perched = false;
        from = boss.position();
        centre = boss.bossUnstick().ring().inside(from, WaterAndAir.CIRCLE + boss.getBbWidth() / 2);
        spot = from;
        diving = 0;
        boss.setGliding(true);
        boss.playSound(PrimordiaSounds.WING_BEAT.get(), 1.4f, 0.7f);
        boss.combat().tell(Kind.CHARGE, at, () -> {
            diving = WaterAndAir.DIVE_MAX_TICKS;
            boss.playSound(PrimordiaSounds.APEX_HIGHWING_DIVE.get(), 3, 1);
        });
    }

    /** Every server tick. True while it is off the ground, when nothing else moves it. */
    boolean tick() {
        if (!airborne()) {
            if (perched && !boss.combat().busy()) {
                perched = false;
                boss.bossUnstick().hopDown();
            }
            return false;
        }
        CombatState combat = boss.combat();
        if (combat.kind() != Kind.CHARGE || combat.phase() != Phase.TELL && combat.phase() != Phase.STRIKE) { // knocked down, calmed or tamed
            down();
            return true;
        }
        if (combat.phase() == Phase.TELL) circle(combat);
        else fall();
        boss.hurtMarked = true;
        return true;
    }

    private void circle(CombatState combat) {
        LivingEntity t = combat.aim();
        if (t != null && combat.ticksLeft() > MoveRules.AIM_LOCK_HEAVY) spot = under(t);
        double a = boss.tickCount * 0.15, up = centre.y + WaterAndAir.RISE - boss.getY();
        Vec3 to = new Vec3(centre.x + Math.cos(a) * WaterAndAir.CIRCLE - boss.getX(), 0, centre.z + Math.sin(a) * WaterAndAir.CIRCLE - boss.getZ());
        // Taking off outside its ring it hurries in over it first.
        double v = Math.min(to.length() > 2 * WaterAndAir.CIRCLE ? WaterAndAir.CLIMB_SPEED : WaterAndAir.CIRCLE_SPEED, to.length());
        if (to.lengthSqr() > 1e-4) to = to.normalize().scale(v);
        boss.setDeltaMovement(to.x, Math.max(-WaterAndAir.CLIMB_SPEED, Math.min(WaterAndAir.CLIMB_SPEED, up)), to.z);
        if (boss.tickCount % 12 == 0) boss.playSound(PrimordiaSounds.WING_BEAT.get(), 1.2f, 0.8f);
        // Its shadow, where it will land.
        if (boss.tickCount % 3 == 0) shadow();
    }

    private void shadow() {
        ApexShow.lasts(boss, 0, ApexFx.TARGET, ApexShow.ground(boss.level(), spot), spot, boss.getBbWidth() / 2 + WaterAndAir.DIVE_REACH, MoveRules.duration(Kind.CHARGE, Phase.TELL, MoveRules.Tempo.BOSS, false));
    }

    /**
     * The ground under {@code t}, or the top of an arch (or any roof) it stands under, or where it took off if there is
     * none to land on or it is past its ring.
     */
    private Vec3 under(LivingEntity t) {
        roofed = false;
        if (boss.bossUnstick().ring().outside(t.getX(), t.getZ())) return from;
        BlockPos p = t.blockPosition();
        int roof = roof(t);
        if (roof > 0) {
            roofed = true;
            return new Vec3(t.getX(), p.getY() + roof, t.getZ());
        }
        for (int i = 0; i <= GROUND_BELOW; i++) {
            BlockPos q = p.below(i + 1);
            if (solid(q) || !boss.level().getFluidState(q).isEmpty())
                return new Vec3(t.getX(), q.getY() + 1, t.getZ());
        }
        return from;
    }

    /** How far above the feet of {@code t} the top of the roof it stands under is, or 0 in the open. */
    private int roof(LivingEntity t) {
        BlockPos p = t.blockPosition();
        for (int up = (int) Math.ceil(t.getBbHeight()); up < WaterAndAir.RISE; up++) {
            if (!solid(p.above(up))) continue;
            do up++; while (up < 2 * WaterAndAir.RISE && solid(p.above(up)));
            return up;
        }
        return 0;
    }

    /**
     * Whether it would dive or surge at {@code t}: not at someone under a roof right after a roof stopped it, when it goes in
     * on foot instead, nor at someone on dry ground right after that beached it, when it blows bubbles.
     */
    boolean chargesAt(LivingEntity t) { return !wary || (flies() ? roof(t) == 0 : !is(ELDER) || t.isInWater()); }

    /** It has struck someone. */
    void struck() { wary = false; }

    private boolean solid(BlockPos p) { return !boss.level().getBlockState(p).getCollisionShape(boss.level(), p).isEmpty(); }

    private void fall() {
        Vec3 to = spot.subtract(boss.position());
        boolean there = to.length() < WaterAndAir.DIVE_SPEED;
        boolean stopped = diving < WaterAndAir.DIVE_MAX_TICKS && (boss.onGround() || boss.isInWater() || boss.horizontalCollision);
        if (--diving > 0 && !there && !stopped) {
            boss.setDeltaMovement(to.normalize().scale(WaterAndAir.DIVE_SPEED));
            if (diving % 3 == 0) shadow();
            return;
        }
        down();
        land();
    }

    private void down() {
        from = null;
        boss.setGliding(false);
        boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
    }

    private void land() {
        landed = true;
        perched = wary = roofed;
        double r = boss.getBbWidth() / 2 + WaterAndAir.DIVE_REACH;
        float damage = (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * StageGoals.CHARGE_DAMAGE);
        boss.playSound(PrimordiaSounds.CHARGE_HIT.get(), 1.4f, 0.6f);
        Dye ground = ApexShow.ground(boss);
        ApexShow.once(boss, ApexFx.SPLASH, ground, boss.position(), r * 0.6, r + 0.8);
        ApexShow.once(boss, ApexFx.WAVE, ground, boss.position(), boss.getBbWidth() / 2, r, 6, 0, 0, 0.9);
        ApexShow.once(boss, ApexFx.LEAF_BURST, Dye.FEATHER, boss.position().add(0, 0.4, 0), 1.6);
        // Whoever it was after is under the roof it hit.
        if (!perched) for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(WaterAndAir.DIVE_REACH, 1, WaterAndAir.DIVE_REACH),
                e -> boss.partMoves().isFoe(e) && Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) <= r + e.getBbWidth() / 2)) {
            if (!e.hurt(boss.damageSources().mobAttack(boss), damage)) continue;
            e.knockback(StageGoals.CHARGE_KNOCKBACK, boss.getX() - e.getX(), boss.getZ() - e.getZ());
            e.hurtMarked = true;
            if (e instanceof ServerPlayer p) {
                BondFights.cover(p, boss);
                Net.send(p, CombatFeedbackPayload.shake(0.6));
            }
        }
        boss.combat().strikeDone();
    }

    // ---- the pull -------------------------------------------------------------------------------------------

    /** Undertow's signature, and the Elder's: everyone near is drawn in towards it, and harmed by nothing yet. */
    void pull() {
        boss.combat().tell(Kind.PULL, () -> {
            double reach = boss.getBbWidth() / 2 + MoveRules.shape(Kind.PULL).reach();
            waveSound();
            for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(reach),
                    e -> boss.partMoves().isFoe(e) && e.distanceTo(boss) <= reach)) {
                if (Evade.slips(e) || e instanceof CreatureEntity c && c.isDodging()) continue;
                // Bracing holds nobody on a sandbar against the Elder: its signature is no time to stand on one.
                boolean steady = e instanceof ServerPlayer p && Evade.isBracing(p) && (e.isInWater() || !is(ELDER));
                // Up to its jaws, not through them.
                double gap = e.distanceTo(boss) - (boss.getBbWidth() + e.getBbWidth()) / 2;
                BossPhase.shove(e, boss.position(), -Math.max(0, Math.min(gap, steady ? WaterAndAir.PULL_STEADY : WaterAndAir.PULL)));
            }
            boss.combat().strikeDone();
        });
    }

    /** While it winds up the pull: a whirl of bubbles, or dust ashore, over all of its reach. */
    void whirl() {
        if (boss.combat().kind() != Kind.PULL || boss.combat().phase() != Phase.TELL) return;
        double reach = boss.getBbWidth() / 2 + MoveRules.shape(Kind.PULL).reach();
        if (boss.tickCount % 3 != 0) return;
        boolean wet = boss.isInWater();
        ApexShow.lasts(boss, 1, ApexFx.VORTEX, wet ? Dye.WATER : ApexShow.ground(boss) == Dye.SAND ? Dye.SAND : Dye.DUST, wet ? boss.position().add(0, boss.getFluidHeight(FluidTags.WATER), 0) : boss.position(), reach);
    }
}
