package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Server side: the Dunesting Tyrant's own moves ({@link ApexMoves}): its sting comes down over its head, its jaws snap
 * twice, and it swims under loose ground. Rock is safe from that, and from its sinkhole. Not saved.
 */
final class DunestingMoves {
    private final CreatureEntity boss;
    /** Ticks the sting has hung over its spot, or negative for none. */
    private int sting = -1;
    private Vec3 spot = Vec3.ZERO;
    /** Ticks until its jaws shut the second time, or 0. */
    private int untilClamp;
    /** Ticks since it went under, or negative; and since it stopped to come up, or negative. */
    private int swim = -1, stopped = -1;
    private boolean hidden;
    /** Ticks its sinkhole has run, or negative. */
    private int sink = -1;

    DunestingMoves(CreatureEntity boss) { this.boss = boss; }

    /** Whether it can dig where it stands. */
    boolean digs() { return loose(boss.level(), boss.position()); }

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
                boss.playSound(PrimordiaSounds.CRUNCH.get(), 0.7f, 1.5f);
                if (boss.combat().parried()) boss.combat().strikeDone();
                else untilClamp = ApexMoves.CLAMP_GAP_TICKS + 1; // counted down from this tick on
            }
            case SAND_SWIM -> {
                swim = 0;
                stopped = -1;
                boss.playSound(PrimordiaSounds.CHARGE_PAW.get(), 1.4f, 0.6f);
            }
            case SINKHOLE -> {
                sink = 0;
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.5f);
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
            if (now == Kind.SAND_SWIM) swims(level);
            else swim = -1; // dug out by a blow
        }
        if (hidden && swim < 0) hide(false);
        if (sink >= 0) {
            if (now == Kind.SINKHOLE) slides(level);
            else sink = -1;
        }
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        switch (combat.kind()) {
            case STING -> {
                if (combat.aim() != null) mark(level, StalkerMoves.ground(level, inReach(combat.aim().position())), ApexMoves.STING_RADIUS, 10);
            }
            case SAND_SWIM -> level.sendParticles(sand(boss.position()), boss.getX(), boss.getY() + 0.1, boss.getZ(), 14, 0.8, 0.1, 0.8, 0.1);
            case SINKHOLE -> mark(level, boss.position(), boss.getBbWidth() / 2 + ApexMoves.SINK_REACH, 40);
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

    /** Bits of the ground here. */
    private BlockParticleOption sand(Vec3 at) {
        BlockState s = boss.level().getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
        return new BlockParticleOption(ParticleTypes.BLOCK, s.isAir() ? Blocks.SAND.defaultBlockState() : s);
    }

    /** A ring of flying sand on the ground. */
    private void mark(ServerLevel level, Vec3 at, double r, int n) {
        BlockParticleOption sand = sand(at);
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            level.sendParticles(sand, at.x + Math.cos(a) * r, at.y + 0.1, at.z + Math.sin(a) * r, 2, 0.05, 0.02, 0.05, 0);
        }
    }

    // ---- the sting ------------------------------------------------------------------------------------------

    /** This spot, or as far towards it as its tail goes. */
    private Vec3 inReach(Vec3 at) {
        Vec3 to = at.subtract(boss.position()).multiply(1, 0, 1);
        double far = to.length(), most = boss.getBbWidth() / 2 + ApexMoves.STING_REACH;
        return far <= most ? at : new Vec3(boss.getX() + to.x * most / far, at.y, boss.getZ() + to.z * most / far);
    }

    private void hangs(ServerLevel level) {
        if (++sting < ApexMoves.STING_HANGS) {
            mark(level, spot, ApexMoves.STING_RADIUS, 12);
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
        level.sendParticles(sand(spot), spot.x, spot.y + 0.2, spot.z, 40, 0.4, 0.3, 0.4, 0.15);
        level.playSound(null, spot.x, spot.y, spot.z, PrimordiaSounds.TAIL_SLAM.get(), boss.getSoundSource(), 1.2f, 1.3f);
        if (hit) boss.combat().strikeDone();
        else boss.combat().stun(ApexMoves.STUCK_TICKS); // stuck in the ground
    }

    // ---- the jaws -------------------------------------------------------------------------------------------

    private void clamps() {
        LivingEntity t = boss.combat().aim();
        if (t != null && untilClamp > MoveRules.AIM_LOCK_HEAVY) boss.combat().aimAgain(t, ApexMoves.CLAMP_TURN / (ApexMoves.CLAMP_GAP_TICKS - MoveRules.AIM_LOCK_HEAVY));
        if (untilClamp == MoveRules.AIM_LOCK_HEAVY) boss.combat().glint();
        if (--untilClamp > 0) return;
        boss.partMoves().area(Kind.CLAMP, e -> false, ApexMoves.CLAMP_HARDER);
        boss.playSound(PrimordiaSounds.CRUNCH.get(), 1.3f, 0.7f);
        if (boss.combat().parried()) boss.combat().stun(ApexMoves.JAMMED_TICKS); // its jaws are jammed open
        else boss.combat().strikeDone();
    }

    // ---- under the sand -------------------------------------------------------------------------------------

    private void hide(boolean on) {
        hidden = on;
        boss.setInvisible(on);
        if (boss.level() instanceof ServerLevel level) level.sendParticles(sand(boss.position()), boss.getX(), boss.getY() + 0.3, boss.getZ(), 60, 1, 0.3, 1, 0.2);
    }

    private void swims(ServerLevel level) {
        swim++;
        if (swim < ApexMoves.SWIM_SINKS) {
            still();
            return;
        }
        if (swim == ApexMoves.SWIM_SINKS) hide(true);
        if (stopped < 0) {
            LivingEntity t = boss.combat().aim();
            Vec3 to = t == null ? Vec3.ZERO : t.position().subtract(boss.position()).multiply(1, 0, 1);
            Vec3 step = to.length() < 0.5 ? Vec3.ZERO : to.normalize().scale(Math.min(ApexMoves.SWIM_SPEED, to.length()));
            Vec3 next = boss.position().add(step.scale(2));
            boolean far = swim >= ApexMoves.SWIM_SINKS + ApexMoves.SWIM_TICKS;
            if (far || step == Vec3.ZERO || !loose(level, StalkerMoves.ground(level, next)) || boss.horizontalCollision || boss.bossUnstick().ring().outside(next.x, next.z)) stopped = 0;
            else {
                boss.combat().aimAgain(t, 30);
                boss.setDeltaMovement(step.x, boss.getDeltaMovement().y, step.z);
                boss.hasImpulse = true;
                boss.hurtMarked = true;
                level.sendParticles(sand(boss.position()), boss.getX(), boss.getY() + 0.1, boss.getZ(), 12, 0.5, 0.1, 0.5, 0.05);
                if (swim % 5 == 0) boss.playSound(PrimordiaSounds.CHARGE_PAW.get(), 0.7f, 0.5f);
                return;
            }
        }
        // Whoever stands over it sees the ground shake before it comes up.
        still();
        mark(level, boss.position(), boss.getBbWidth() / 2 + MoveRules.shape(Kind.SAND_SWIM).reach(), 18);
        if (++stopped < ApexMoves.SWIM_WAITS) return;
        swim = -1;
        hide(false);
        boss.partMoves().area(Kind.SAND_SWIM);
        boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.8f);
        boss.combat().strikeDone();
    }

    private void still() { boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0); }

    // ---- the sinkhole ---------------------------------------------------------------------------------------

    private void slides(ServerLevel level) {
        still();
        double r = boss.getBbWidth() / 2 + ApexMoves.SINK_REACH, turn = sink * 0.12;
        for (int i = 0; i < 14; i++) { // the sand runs inwards
            double a = turn + i * Math.PI / 7, far = r * (1 - ((sink + 5 * i) % 20) / 20.0);
            Vec3 p = new Vec3(boss.getX() + Math.cos(a) * far, boss.getY(), boss.getZ() + Math.sin(a) * far);
            level.sendParticles(sand(p), p.x, p.y + 0.1, p.z, 2, 0.15, 0.02, 0.15, 0);
        }
        if (sink++ % ApexMoves.SINK_EVERY_TICKS == 0) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(ApexMoves.SINK_REACH, 1, ApexMoves.SINK_REACH), boss.partMoves()::isFoe)) {
                Vec3 to = boss.position().subtract(e.position()).multiply(1, 0, 1);
                if (Evade.slips(e) || !e.onGround() || !loose(level, e.position()) || to.length() > r) continue;
                if (to.length() < (boss.getBbWidth() + e.getBbWidth()) / 2 + 0.6) continue; // up to its jaws, not through them
                to = to.normalize().scale(ApexMoves.SINK_PULL * (e instanceof ServerPlayer p && Evade.isBracing(p) ? 0.5 : 1));
                e.setDeltaMovement(to.x, e.getDeltaMovement().y, to.z);
                e.hurtMarked = true;
            }
            if (sink % (2 * ApexMoves.SINK_EVERY_TICKS) == 1) boss.playSound(PrimordiaSounds.CHARGE_PAW.get(), 1, 0.4f);
        }
        if (sink < ApexMoves.SINK_TICKS) return;
        sink = -1;
        boss.combat().strikeDone();
    }
}
