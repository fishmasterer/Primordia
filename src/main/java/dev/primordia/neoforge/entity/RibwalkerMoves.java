package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Server side: the Ashen Ribwalker's own moves ({@link ApexMoves}): the long reap marks the band it cuts, hands of soul fire
 * follow whoever it fights, and its rags turn shots away. The fire is only seen: nothing burns. Not saved.
 */
final class RibwalkerMoves {
    /** One hand on its way up. */
    private static final class Hand {
        final Vec3 at;
        /** Its number among them. */
        final int which;
        int left = ApexMoves.HAND_RISES_TICKS;

        Hand(Vec3 at, int which) {
            this.at = at;
            this.which = which;
        }
    }

    private final CreatureEntity boss;
    private final List<Hand> hands = new ArrayList<>();
    /** Hands still to be called up, and ticks until the next. */
    private int toCome, untilNext;
    private int shroud;

    RibwalkerMoves(CreatureEntity boss) { this.boss = boss; }

    boolean shrouded() { return shroud > 0; }

    boolean strikes(Kind k) {
        switch (k) {
            case GRASP -> {
                toCome = ApexMoves.HANDS;
                untilNext = 0;
                boss.playSound(PrimordiaSounds.APEX_RIBWALKER_GRASP.get(), 2, 1);
            }
            case SHROUD -> {
                shroud = ApexMoves.SHROUD_TICKS;
                boss.playSound(PrimordiaSounds.APEX_RIBWALKER_SHROUD.get(), 2, 1);
            }
            default -> { return false; }
        }
        boss.combat().strikeDone();
        return true;
    }

    void tick(ServerLevel level) {
        if (toCome > 0 && --untilNext <= 0) call();
        hands.removeIf(h -> rises(level, h));
        if (shroud > 0) wrap();
        CombatState combat = boss.combat();
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.REAP && boss.tickCount % 3 == 0) band();
    }

    /** The next hand, under whoever it is fighting now. */
    private void call() {
        LivingEntity t = boss.getTarget();
        toCome--;
        untilNext = ApexMoves.HAND_EVERY_TICKS;
        if (t == null || !t.isAlive() || t.distanceTo(boss) > ApexMoves.GRASP_RANGE + 4) toCome = 0;
        else hands.add(new Hand(StalkerMoves.ground(boss.level(), t.position()), 4 + toCome));
    }

    /** @return whether it is over */
    private boolean rises(ServerLevel level, Hand h) {
        double r = ApexMoves.GRASP_RADIUS;
        if (--h.left > 0) {
            if (h.left % 3 == 0) ApexShow.lasts(boss, h.which, ApexFx.FLAMES, Dye.SOUL, h.at, r, 0, 0, 0.45);
            return false;
        }
        ApexShow.once(boss, ApexFx.HAND, Dye.SOUL, h.at, r);
        level.playSound(null, h.at.x, h.at.y, h.at.z, PrimordiaSounds.APEX_RIBWALKER_GRASP.get(), boss.getSoundSource(), 1.5f, 1.1f);
        var shape = MoveRules.shape(Kind.GRASP);
        float damage = (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * shape.damage());
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(h.at, h.at).inflate(r + 1, 0.5, r + 1).expandTowards(0, 1, 0), boss.partMoves()::isFoe)) {
            if (Math.hypot(e.getX() - h.at.x, e.getZ() - h.at.z) > r + e.getBbWidth() / 2) continue;
            if (e instanceof Player p && p.isBlocking()) p.disableShield();
            if (!e.hurt(boss.damageSources().indirectMagic(boss, boss), damage)) continue;
            e.setDeltaMovement(e.getDeltaMovement().multiply(0.2, 1, 0.2).add(0, shape.lift(), 0));
            e.hurtMarked = true;
        }
        return true;
    }

    private void wrap() {
        if (--shroud % 3 == 0) ApexShow.lasts(boss, 0, ApexFx.SWIRL, Dye.SOUL, boss.position(), boss.getBbWidth() * 0.75, boss.getBbHeight());
    }

    /** Where the reap cuts: its outer edge, and the inner one it is safe within. */
    private void band() {
        var shape = MoveRules.shape(Kind.REAP);
        double body = boss.getBbWidth() / 2, yaw = boss.combat().lockedYaw();
        ApexShow.lasts(boss, 1, ApexFx.REACH, Dye.ASH, boss.position(), body + shape.reach(), yaw, shape.angle(), body + ApexMoves.REAP_INSIDE);
        ApexShow.lasts(boss, 2, ApexFx.FLAMES, Dye.SOUL, boss.position(), body + shape.reach(), yaw, shape.angle(), 0.5);
        ApexShow.lasts(boss, 3, ApexFx.FLAMES, Dye.SOUL, boss.position(), body + ApexMoves.REAP_INSIDE, yaw, shape.angle(), 0.3);
    }
}
