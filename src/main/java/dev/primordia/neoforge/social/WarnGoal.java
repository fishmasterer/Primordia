package dev.primordia.neoforge.social;

import dev.primordia.core.social.Approach;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * The warning before a wild creature turns on you (rules in {@link Approach}): it stops, faces you and growls for a
 * few seconds. Back out of its range and it stands down; stay, come closer or run at it and it attacks. Species
 * that are Hostile to you, giants and the apex skip the warning.
 */
public final class WarnGoal extends Goal {
    private final CreatureEntity c;
    @Nullable private ServerPlayer at;
    private int wait, warned, out;
    private double startDistance;

    public WarnGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** The player being warned, for tests. */
    @Nullable public ServerPlayer warning() { return at; }

    @Override
    public boolean canUse() {
        if (--wait > 0) return false; // a look about twice a second (idle goals are asked every other tick)
        wait = 5;
        if (c.isTame() || c.getTarget() != null || c.isDowned() || c.runs() || !(c.level() instanceof ServerLevel level)) return false;
        ServerPlayer best = null;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(c) > 24 * 24 || !c.warnsBeforeAttacking(p) || c.provokedBy(p)) continue;
            if (best == null || p.distanceToSqr(c) < best.distanceToSqr(c)) best = p;
        }
        at = best;
        return at != null;
    }

    @Override
    public boolean canContinueToUse() {
        return at != null && at.isAlive() && at.level() == c.level() && c.getTarget() == null && !c.isTame() && !c.runs();
    }

    @Override
    public void start() {
        warned = 0;
        out = 0;
        startDistance = at == null ? 0 : CuriousGoal.gap(c, at);
        c.getNavigation().stop();
        if (at != null) at.displayClientMessage(Notify.text("social.warn.back_away", c.getName().getString()), true);
    }

    @Override
    public void stop() {
        at = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ServerPlayer p = at;
        if (p == null) return;
        c.getLookControl().setLookAt(p, 30, 30);
        c.getNavigation().stop();
        if (warned % 20 == 0) { // a growl a second, with a mark over its head
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.GROWL);
            ((ServerLevel) c.level()).sendParticles(ParticleTypes.ANGRY_VILLAGER, c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 1, 0.1, 0.1, 0.1, 0);
        }
        warned++;
        out = c.attacksOnSight(p) ? 0 : out + 1;
        switch (Approach.warning(CuriousGoal.gap(c, p), startDistance, warned, out, p.isSprinting())) {
            case STAND_DOWN -> at = null;
            case ATTACK -> {
                c.provoke(p);
                c.setTarget(p);
                at = null;
            }
            case WARN -> { }
        }
    }
}
