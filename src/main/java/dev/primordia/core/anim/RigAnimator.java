package dev.primordia.core.anim;

/**
 * The per-body animation state that turns movement into leg phase, spine bend, walk/idle blend and stair
 * smoothing. One per animated body: a creature entity, or a player who plays as their creature. Advance it once
 * per game tick, then read an interpolated {@link CreatureRig.Motion} each frame.
 */
public final class RigAnimator {
    private double cyclePhase, prevCyclePhase;
    private final SpineSpring spring = new SpineSpring();
    private double bend, prevBend, moving, prevMoving;
    private int ticks;
    /** Visual-only offset that eases the body up after Minecraft's instant step-up onto stairs and slabs. */
    private double stepOffset, prevStepOffset;

    /**
     * @param plan          the body's gait plan (for step frequency)
     * @param dx            horizontal movement this tick, x
     * @param dz            horizontal movement this tick, z
     * @param dy            vertical movement this tick
     * @param onGround      whether the body is on the ground
     * @param yawDeltaDeg   body yaw change this tick, degrees, already wrapped to [-180, 180]
     */
    public void tick(GaitPlanner.GaitPlan plan, double dx, double dz, double dy, boolean onGround, double yawDeltaDeg) {
        ticks++;
        double blocksPerSecond = Math.sqrt(dx * dx + dz * dz) * 20.0;
        prevCyclePhase = cyclePhase;
        cyclePhase += plan.frequency(blocksPerSecond) / 20.0;

        // Ease between idle and walking motion over about a quarter second.
        prevMoving = moving;
        moving += ((blocksPerSecond > 0.15 ? 1 : 0) - moving) * 0.25;

        // Turn rate drives the spine bend (degrees per tick -> radians per second).
        double turn = Math.toRadians(yawDeltaDeg) * 20.0;
        prevBend = bend;
        bend = spring.update(SpineSpring.targetForTurnRate(turn), 0.05);

        // Step-up smoothing: a sudden rise is cancelled visually, then eased out.
        prevStepOffset = stepOffset;
        if (dy > 0.2 && dy < 1.1 && onGround) stepOffset -= dy;
        stepOffset *= 0.6;
        if (Math.abs(stepOffset) < 1e-3) stepOffset = 0;
    }

    public CreatureRig.Motion motion(float partialTick) {
        return new CreatureRig.Motion(cyclePhase(partialTick), (ticks + partialTick) / 20.0,
                prevBend + (bend - prevBend) * partialTick, prevMoving + (moving - prevMoving) * partialTick);
    }

    public double cyclePhase(float partialTick) {
        return prevCyclePhase + (cyclePhase - prevCyclePhase) * partialTick;
    }

    public double stepOffset(float partialTick) {
        return prevStepOffset + (stepOffset - prevStepOffset) * partialTick;
    }
}
