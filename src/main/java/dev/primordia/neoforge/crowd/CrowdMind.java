package dev.primordia.neoforge.crowd;

import dev.primordia.core.crowd.CrowdRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * The simple mind of one in a crowd, in place of a creature's forty goals: it stays afloat, looks at what it came to look
 * at and at a player who comes near, and is sent about by whoever runs the crowd. Standing far from every player, it is
 * run only now and then ({@link CrowdRules#rests}). {@link CreatureEntity#joinCrowd} gives one and
 * {@link CreatureEntity#leaveCrowd} gives the whole mind back.
 */
public final class CrowdMind {
    private final CreatureEntity body;
    /** Whether no player is near enough to notice how smoothly it stands. */
    public boolean far;
    /** What it looks at while it stands. */
    @Nullable public Vec3 facing;
    /** The errand it is on, so it is sent out once for each. */
    public int errand = Integer.MIN_VALUE;
    /** When it was last sent, to try again if it is stuck. */
    public long sentAt;

    public CrowdMind(CreatureEntity body) {
        this.body = body;
        body.goalSelector.addGoal(1, new FloatGoal(body) {
            @Override
            public boolean canUse() { return !body.livesInWater() && super.canUse(); } // they swim at any depth
        });
        body.goalSelector.addGoal(7, new LookAtPlayerGoal(body, Player.class, 6.0f, 0.03f));
        body.goalSelector.addGoal(8, new Goal() {
            { setFlags(EnumSet.of(Flag.LOOK)); }

            @Override
            public boolean canUse() { return facing != null && body.getNavigation().isDone(); }

            @Override
            public void tick() { body.getLookControl().setLookAt(facing.x, facing.y, facing.z, 20, 20); }
        });
        body.goalSelector.addGoal(9, new RandomLookAroundGoal(body));
    }

    /** Whether it sits this tick out. */
    public boolean rests() {
        return CrowdRules.rests(far, body.getNavigation().isDone() && body.onGround() && body.hurtTime == 0
                && body.getDeltaMovement().horizontalDistanceSqr() < 1e-4, body.tickCount, body.getId());
    }
}
