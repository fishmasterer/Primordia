package dev.primordia.neoforge.social;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * While someone is befriending another creature, wild ones close by go behind it and lie down. So the one on its feet before you, with
 * its eyes on you, is the one you are befriending.
 */
public final class HangBackGoal extends Goal {
    private final CreatureEntity c;
    private ServerPlayer p;
    private CreatureEntity chosen;
    private int wait;

    public HangBackGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean free() {
        return !c.isTame() && !c.impress().active() && c.getTarget() == null && !c.isDowned() && !c.isBattling() && !c.isPassenger() && !c.isApex() && !c.isGiant()
                && c.groupOwner().isEmpty() && !ImpressEncounter.spokenTo(c) && !dev.primordia.neoforge.tribe.RivalCamps.unwonMember(c)
                && !dev.primordia.neoforge.civ.CityFolk.is(c);
    }

    @Override
    public boolean canUse() {
        if (--wait > 0) return false;
        wait = 5; // canUse runs every other tick
        if (!free()) return false;
        for (ServerPlayer o : c.level().getEntitiesOfClass(ServerPlayer.class, c.getBoundingBox().inflate(SocialRules.HANGS_BACK), Social::inStance)) {
            chosen = Social.wooed(o).orElse(null);
            if (chosen == null) continue;
            p = o;
            return true;
        }
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        return free() && p.isAlive() && chosen.isAlive() && chosen.impress().active() && chosen.impress().includes(p) && c.distanceTo(p) < SocialRules.HANGS_BACK + 4;
    }

    @Override
    public void start() { wait = 0; }

    @Override
    public void tick() {
        if (--wait > 0) return;
        wait = 5;
        double far = SocialRules.hangsBack(chosen.distanceTo(p));
        if (c.distanceTo(p) >= far) {
            c.getNavigation().stop();
            settle(c.onGround() && !c.isInWater());
            return;
        }
        settle(false);
        Vec3 out = c.position().subtract(p.position()).multiply(1, 0, 1);
        out = (out.lengthSqr() < 0.01 ? chosen.position().subtract(p.position()).multiply(1, 0, 1) : out).normalize().scale(far + 1.5);
        if (!c.getNavigation().isDone()) return;
        var path = c.getNavigation().createPath(p.getX() + out.x, c.getY(), p.getZ() + out.z, 1);
        if (path == null || !path.canReach()) { // a wall or a drop behind it: round it, if there is a way
            Vec3 away = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(c, 8, 4, p.position());
            if (away != null && away.distanceTo(p.position()) > c.distanceTo(p)) path = c.getNavigation().createPath(away.x, away.y, away.z, 0);
        }
        if (path != null) c.getNavigation().moveTo(path, 1.1);
    }

    /** Lies down out of the way, or gets up. */
    private void settle(boolean down) {
        if (down != (c.talk() == BodyTalk.ASIDE)) c.talk(down ? BodyTalk.ASIDE : BodyTalk.NONE, 0);
    }

    @Override
    public void stop() {
        settle(false);
        c.getNavigation().stop();
        wait = 0;
    }
}
