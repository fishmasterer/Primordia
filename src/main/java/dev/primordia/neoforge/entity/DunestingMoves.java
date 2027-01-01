package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Server side: the Dunesting Tyrant's own moves ({@link ApexMoves}): its sting comes down over its head, its jaws snap
 * twice, its tail blade sends a wave of sand along the ground, and it swims under loose ground. Rock is safe from that, and from its sinkhole. A Burrowing Giant goes under in
 * the same way, through anything the ground made: what people have laid is safe from it. Not saved.
 */
final class DunestingMoves {
    private final CreatureEntity boss;
    /** Ticks the sting has hung over its spot, or negative for none. */
    private int sting = -1;
    private Vec3 spot = Vec3.ZERO;
    /** Ticks until its jaws shut the second time, or 0. */
    private int untilClamp;
    /** Which of the two ways under the ground it is making. */
    private Kind under = Kind.SAND_SWIM;
    /** Ticks since it went under, or negative; and since it stopped to come up, or negative. */
    private int swim = -1, stopped = -1;
    private boolean hidden;
    /** Whether something people laid stopped it on its way under the ground, and how often in a row one has. */
    private boolean denied;
    private int denials;
    /** Ticks its sinkhole has run, or negative. */
    private int sink = -1;
    /** How far its wave of sand has run, blocks, or negative; and whom it has reached. */
    private double wave = -1;
    private final java.util.Set<LivingEntity> passed = new java.util.HashSet<>();

    DunestingMoves(CreatureEntity boss) { this.boss = boss; }

    /** Whether it can dig where it stands. */
    boolean buried() { return hidden; }

    boolean digs() { return dug(boss.level(), boss.position()); }

    boolean strikes(Kind k) {
        switch (k) {
            case STING -> {
                sting = 0;
                LivingEntity t = boss.combat().aim();
                spot = StalkerMoves.ground(boss.level(), t == null ? boss.position().add(ahead(boss.getBbWidth() / 2 + 2)) : inReach(t.position()));
                boss.playSound(PrimordiaSounds.SWING.get(), 1.2f, 0.6f);
            }
            case CLAMP -> {
                boss.partMoves().area(Kind.CLAMP);
                jaws(0.7);
                boss.playSound(PrimordiaSounds.APEX_DUNE_CLAMP.get(), 1.5f, 1);
                if (boss.combat().parried()) boss.combat().strikeDone();
                else untilClamp = ApexMoves.CLAMP_GAP_TICKS + 1; // counted down from this tick on
            }
            case SAND_SWIM, UPHEAVAL -> {
                under = k;
                denied = false;
                swim = 0;
                stopped = -1;
                // A giant that heaves itself up from under the ground is no Dunesting.
                if (k == Kind.UPHEAVAL) boss.playSound(PrimordiaSounds.CHARGE_PAW.get(), 1.4f, 0.6f);
                else boss.playSound(PrimordiaSounds.APEX_DUNE_SAND.get(), 2, 1);
            }
            case SINKHOLE -> {
                sink = 0;
                boss.playSound(PrimordiaSounds.APEX_DUNE_SAND.get(), 2.5f, 1);
            }
            case SAND_SCYTHE -> {
                wave = 0;
                passed.clear();
                double body = boss.getBbWidth() / 2;
                ApexShow.slash(boss, ApexFx.SLASH, Dye.STEEL, 2.6, 150, -150, 0, 0.25, 1.2);
                ApexShow.once(boss, ApexFx.WAVE, ApexShow.ground(boss), boss.position(), body, body + ApexMoves.SCYTHE_REACH, ApexMoves.SCYTHE_REACH / ApexMoves.SCYTHE_SPEED, boss.combat().lockedYaw(), ApexMoves.SCYTHE_ANGLE, 1.1);
                boss.playSound(PrimordiaSounds.SWING.get(), 1.6f, 0.5f);
                boss.playSound(PrimordiaSounds.APEX_DUNE_SAND.get(), 2, 1.3f);
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (sting >= 0) {
            if (now == Kind.STING) hangs(level);
            else sting = -1;
        }
        if (untilClamp > 0) {
            if (now == Kind.CLAMP) clamps();
            else untilClamp = 0;
        }
        if (swim >= 0) {
            if (now == under) swims(level);
            else swim = -1; // dug out by a blow
        }
        if (hidden && swim < 0) hide(false);
        if (sink >= 0) {
            if (now == Kind.SINKHOLE) slides(level);
            else sink = -1;
        }
        if (wave >= 0) {
            if (now == Kind.SAND_SCYTHE) runs();
            else wave = -1;
        }
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        switch (combat.kind()) {
            case STING -> {
                if (combat.aim() != null) target(level, StalkerMoves.ground(level, inReach(combat.aim().position())));
            }
            case CLAMP -> jawsMark();
            case SAND_SWIM, UPHEAVAL -> { if (boss.tickCount % 6 == 0) ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position(), 1.5); }
            case SINKHOLE -> ApexShow.lasts(boss, 1, ApexFx.REACH, ApexShow.ground(boss), boss.position(), boss.getBbWidth() / 2 + ApexMoves.SINK_REACH, 0, 0, 0);
            case SAND_SCYTHE -> ApexShow.lasts(boss, 1, ApexFx.REACH, ApexShow.ground(boss), boss.position(), boss.getBbWidth() / 2 + ApexMoves.SCYTHE_REACH, combat.lockedYaw(), ApexMoves.SCYTHE_ANGLE, 0);
            default -> {}
        }
    }

    /** One step this long along its aim. */
    private Vec3 ahead(double blocks) {
        double yaw = Math.toRadians(boss.combat().lockedYaw());
        return new Vec3(-Math.sin(yaw) * blocks, 0, Math.cos(yaw) * blocks);
    }

    /** Whether the ground under these feet is sand, soil or the like, and not rock. */
    private static boolean loose(Level level, Vec3 at) {
        BlockState s = level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
        return !s.isAir() && s.getFluidState().isEmpty() && !s.is(BlockTags.MINEABLE_WITH_PICKAXE);
    }

    /** Whether it can go under here, or come up. */
    private boolean dug(Level level, Vec3 at) {
        if (boss.arena() != null && boss.arena().floored(at)) return false;
        if (!boss.burrows()) return loose(level, at);
        BlockState s = level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
        return !s.isAir() && s.getFluidState().isEmpty() && dev.primordia.neoforge.dwell.Burrowing.natural(s);
    }

    // ---- the sting ------------------------------------------------------------------------------------------

    /** This spot, or as far towards it as its tail goes. */
    private Vec3 inReach(Vec3 at) {
        Vec3 to = at.subtract(boss.position()).multiply(1, 0, 1);
        double far = to.length(), most = boss.getBbWidth() / 2 + ApexMoves.STING_REACH;
        return far <= most ? at : new Vec3(boss.getX() + to.x * most / far, at.y, boss.getZ() + to.z * most / far);
    }

    /** Its shadow on the spot, darker the nearer the blow is. */
    private void target(ServerLevel level, Vec3 at) {
        ApexShow.lasts(boss, 0, ApexFx.TARGET, ApexShow.ground(level, at), at, ApexMoves.STING_RADIUS, Kind.STING.weight.tell(MoveRules.Tempo.BOSS) + ApexMoves.STING_HANGS);
    }

    private void hangs(ServerLevel level) {
        if (++sting < ApexMoves.STING_HANGS) {
            int left = ApexMoves.STING_HANGS - sting;
            LivingEntity t = boss.combat().aim();
            if (left > ApexMoves.STING_LOCKS && t != null) { // its shadow comes after them
                Vec3 want = StalkerMoves.ground(level, inReach(t.position())), go = want.subtract(spot);
                spot = go.length() <= ApexMoves.STING_FOLLOW ? want : StalkerMoves.ground(level, spot.add(go.normalize().scale(ApexMoves.STING_FOLLOW)));
            }
            if (left == ApexMoves.STING_LOCKS) boss.combat().glint();
            if (left > ApexMoves.STING_LOCKS || sting % 3 == 1) target(level, spot);
            Vec3 to = spot.subtract(boss.position()).multiply(1, 0, 1);
            if (ApexMoves.STING_HANGS - sting <= ApexMoves.STING_LUNGES && to.length() > boss.getBbWidth() / 2 + ApexMoves.STING_NEAR) {
                to = to.normalize().scale(ApexMoves.STING_LUNGE);
                boss.setDeltaMovement(to.x, boss.getDeltaMovement().y, to.z);
                boss.hurtMarked = true;
            }
            return;
        }
        sting = -1;
        boolean hit = !ApexHits.spot(boss, Kind.STING, spot, ApexMoves.STING_RADIUS).isEmpty();
        ApexShow.once(boss, ApexFx.SPLASH, ApexShow.ground(level, spot), spot, ApexMoves.STING_RADIUS, ApexMoves.STING_RADIUS + 1.4);
        level.playSound(null, spot.x, spot.y, spot.z, PrimordiaSounds.APEX_DUNE_STING.get(), boss.getSoundSource(), 2, 1);
        if (hit) boss.combat().strikeDone();
        else boss.combat().stun(loose(level, spot) ? ApexMoves.STUCK_LOOSE_TICKS : ApexMoves.STUCK_TICKS); // stuck in the ground, and rock holds it longest
    }

    // ---- the jaws -------------------------------------------------------------------------------------------

    /** One from each side, and they meet in the middle. */
    private void jaws(double wide) {
        for (int s = -1; s <= 1; s += 2) ApexShow.slash(boss, ApexFx.SLASH, Dye.STEEL, MoveRules.shape(Kind.CLAMP).reach(), 85 * s, 4 * s, 8 * s, 0.4, wide);
    }

    /** Where its jaws will shut, on the ground: seen from beside its legs too. */
    private void jawsMark() {
        ApexShow.lasts(boss, 1, ApexFx.REACH, ApexShow.ground(boss), boss.position(), boss.getBbWidth() / 2 + ApexMoves.CLAMP_REACH, boss.combat().lockedYaw(), MoveRules.shape(Kind.CLAMP).angle(), 0);
    }

    private void clamps() {
        if (untilClamp % 3 == 0) jawsMark();
        LivingEntity t = boss.combat().aim();
        if (t != null && untilClamp > MoveRules.AIM_LOCK_HEAVY) boss.combat().aimAgain(t, ApexMoves.CLAMP_TURN / (ApexMoves.CLAMP_GAP_TICKS - MoveRules.AIM_LOCK_HEAVY));
        if (t != null && untilClamp > MoveRules.AIM_LOCK_HEAVY) { // and comes on after whoever backed away
            Vec3 to = t.position().subtract(boss.position()).multiply(1, 0, 1);
            if (to.length() > (boss.getBbWidth() + t.getBbWidth()) / 2 + ApexMoves.CLAMP_NEAR) {
                to = to.normalize().scale(ApexMoves.CLAMP_LUNGE);
                boss.setDeltaMovement(to.x, boss.getDeltaMovement().y, to.z);
                boss.hurtMarked = true;
            }
        }
        if (untilClamp == MoveRules.AIM_LOCK_HEAVY) boss.combat().glint();
        if (--untilClamp > 0) return;
        boss.partMoves().area(Kind.CLAMP, e -> false, ApexMoves.CLAMP_HARDER);
        jaws(1.2);
        boss.playSound(PrimordiaSounds.APEX_DUNE_CLAMP.get(), 2, 0.8f);
        if (boss.combat().parried()) boss.combat().stun(ApexMoves.JAMMED_TICKS); // its jaws are jammed open
        else boss.combat().strikeDone();
    }

    // ---- under the sand -------------------------------------------------------------------------------------

    private void hide(boolean on) {
        hidden = on;
        if (boss.arena() != null) boss.arena().dug(on);
        boss.setInvisible(on);
        ApexShow.once(boss, ApexFx.SPLASH, ApexShow.ground(boss), boss.position(), boss.getBbWidth() / 2, boss.getBbWidth() / 2 + 2);
    }

    private void swims(ServerLevel level) {
        swim++;
        boolean giant = under == Kind.UPHEAVAL;
        if (swim < ApexMoves.SWIM_SINKS) {
            still();
            return;
        }
        if (swim == ApexMoves.SWIM_SINKS) hide(true);
        if (stopped < 0) {
            LivingEntity t = boss.combat().aim();
            Vec3 to = t == null ? Vec3.ZERO : t.position().subtract(boss.position()).multiply(1, 0, 1);
            Vec3 step = to.length() < 0.5 ? Vec3.ZERO : to.normalize().scale(Math.min(giant ? ApexMoves.HEAVE_SPEED : ApexMoves.SWIM_SPEED, to.length()));
            Vec3 next = boss.position().add(step.scale(2));
            boolean far = swim >= ApexMoves.SWIM_SINKS + (giant ? ApexMoves.HEAVE_TICKS : ApexMoves.SWIM_TICKS);
            denied = giant && !far && step != Vec3.ZERO && !dug(level, StalkerMoves.ground(level, next));
            if (far || denied || step == Vec3.ZERO || !dug(level, StalkerMoves.ground(level, next)) || boss.horizontalCollision || boss.bossUnstick().ring().outside(next.x, next.z)) stopped = 0;
            else {
                boss.combat().aimAgain(t, 30);
                boss.setDeltaMovement(step.x, boss.getDeltaMovement().y, step.z);
                boss.hasImpulse = true;
                boss.hurtMarked = true;
                if (swim % 2 == 0) ApexShow.lasts(boss, 2, ApexFx.MOUND, ApexShow.ground(boss), boss.position(), boss.getBbWidth() * 0.45);
                if (swim % 4 == 0) ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position(), 0.8);
                if (swim % 5 == 0) {
                    if (giant) boss.playSound(PrimordiaSounds.CHARGE_PAW.get(), 0.7f, 0.5f);
                    else boss.playSound(PrimordiaSounds.APEX_DUNE_SWIM.get(), 1.5f, 1);
                }
                return;
            }
        }
        // Whoever stands over it sees the ground shake before it comes up.
        still();
        if (stopped % 3 == 0) ApexShow.lasts(boss, 1, ApexFx.REACH, ApexShow.ground(boss), boss.position(), boss.getBbWidth() / 2 + MoveRules.shape(under).reach(), 0, 0, 0);
        if (++stopped < (giant ? ApexMoves.HEAVE_WAITS : ApexMoves.SWIM_WAITS)) return;
        swim = -1;
        hide(false);
        boss.partMoves().area(under, e -> !giant && !loose(level, e.position())); // the sand it throws up leaves rock alone
        if (denied) boss.partMoves().shakesOff(e -> !dug(level, e.position()));
        denials = denied ? denials + 1 : 0;
        if (giant) boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.8f);
        else boss.playSound(PrimordiaSounds.APEX_DUNE_SAND.get(), 2.5f, 1);
        boss.combat().strikeDone();
    }

    /** Whether it no longer goes under: those it fights keep to what people laid. */
    boolean kept() { return denials >= ApexMoves.HEAVE_DENIED; }

    /** It has struck someone. */
    void struck() { denials = 0; }

    /**
     * The Tyrant's horns, and the sand it bursts out of, throw towards the nearest quicksand pit of its temple, if one is
     * near enough: the pits are its ground, and whoever lands in one is slow to get out from under its sting.
     */
    void threw(LivingEntity e, Kind k) {
        if (k != Kind.GORE_SWEEP && k != Kind.SAND_SWIM || boss.arena() == null || !"dune".equals(boss.apexBody()) || Evade.steady(e)) return;
        Vec3 pit = null;
        for (var t : boss.arena().plan().things()) {
            if (t.kind() != dev.primordia.core.arena.ArenaThing.Kind.QUICKSAND) continue;
            Vec3 at = boss.arena().at((double) t.x(), t.y(), t.z());
            if (pit == null || at.subtract(e.position()).horizontalDistance() < pit.subtract(e.position()).horizontalDistance()) pit = at;
        }
        if (pit == null) return;
        Vec3 to = pit.subtract(e.position()).multiply(1, 0, 1);
        if (to.length() > dev.primordia.core.companion.CloseFight.PIT_RANGE || to.length() < 1) return;
        to = to.normalize().scale(dev.primordia.core.companion.CloseFight.PIT_THROW);
        e.setDeltaMovement(to.x, Math.max(e.getDeltaMovement().y, dev.primordia.core.companion.CloseFight.PIT_LIFT), to.z);
        e.hurtMarked = true;
    }

    private void still() { boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0); }

    // ---- the wave of sand -----------------------------------------------------------------------------------

    /** Its crest runs out: whoever it reaches it reaches once, whether it caught them or they jumped it. */
    private void runs() {
        wave += ApexMoves.SCYTHE_SPEED;
        double front = boss.getBbWidth() / 2 + Math.min(wave, ApexMoves.SCYTHE_REACH);
        boss.partMoves().area(Kind.SAND_SCYTHE, e -> Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - e.getBbWidth() / 2 > front || !passed.add(e)
                || !e.onGround() && e.getY() - boss.getY() >= MoveRules.STOMP_JUMP_CLEARANCE);
        if (wave < ApexMoves.SCYTHE_REACH) return;
        wave = -1;
        boss.combat().strikeDone();
    }

    // ---- the sinkhole ---------------------------------------------------------------------------------------

    private void slides(ServerLevel level) {
        still();
        double r = boss.getBbWidth() / 2 + ApexMoves.SINK_REACH;
        if (sink % 3 == 0) ApexShow.lasts(boss, 3, ApexFx.VORTEX, ApexShow.ground(boss), boss.position(), r);
        if (sink++ % ApexMoves.SINK_EVERY_TICKS == 0) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(ApexMoves.SINK_REACH, 1, ApexMoves.SINK_REACH), boss.partMoves()::isFoe)) {
                Vec3 to = boss.position().subtract(e.position()).multiply(1, 0, 1);
                if (Evade.slips(e) || !e.onGround() || !loose(level, e.position()) || to.length() > r) continue;
                if (to.length() < (boss.getBbWidth() + e.getBbWidth()) / 2 + 0.6 || BodyBlock.gap(boss, e) < 0.6) continue; // up to its jaws, not through them
                to = to.normalize().scale(ApexMoves.SINK_PULL * (e instanceof ServerPlayer p && Evade.isBracing(p) ? 0.5 : 1));
                e.setDeltaMovement(to.x, e.getDeltaMovement().y, to.z);
                e.hurtMarked = true;
            }
            if (sink % (2 * ApexMoves.SINK_EVERY_TICKS) == 1) boss.playSound(PrimordiaSounds.APEX_DUNE_SWIM.get(), 2, 0.8f);
        }
        if (sink < ApexMoves.SINK_TICKS) return;
        sink = -1;
        boss.combat().strikeDone();
    }
}
