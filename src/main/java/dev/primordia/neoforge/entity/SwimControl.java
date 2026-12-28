package dev.primordia.neoforge.entity;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;

/**
 * Swimming that also dives and climbs. The game's own control goes down as steeply as the body looks down, and a creature's
 * look is levelled every tick, so it sank a hundredth of a block a second and never reached anything well below it.
 */
final class SwimControl extends SmoothSwimmingMoveControl {
    /** The steepest dive, in radians. */
    private static final double STEEP = Math.toRadians(85);

    /**
     * The game's swimming goes at the square of a body's speed with a tenth of the push and a tenth of the drag, under half
     * the pace the same body walks at. An owned creature swims as fast as it walks, so its work and its owner aren't out of its reach.
     */
    private static final float AS_FAST_AS_WALKING = 2.2f;

    SwimControl(Mob mob) { super(mob, 85, 10, 0.1f, 0.5f, false); }

    @Override
    public void tick() {
        boolean going = operation == Operation.MOVE_TO && !mob.getNavigation().isDone() && mob.isInWater();
        super.tick();
        if (!going) return;
        double dx = wantedX - mob.getX(), dy = wantedY - mob.getY(), dz = wantedZ - mob.getZ();
        double pitch = Math.max(-STEEP, Math.min(STEEP, Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)))), speed = speedModifier * mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
        if (mob instanceof CreatureEntity c && c.isTame()) mob.setSpeed(mob.getSpeed() * AS_FAST_AS_WALKING); // before the pushes: it sets them too
        mob.setZza((float) (Math.cos(pitch) * speed));
        mob.setYya((float) (Math.sin(pitch) * speed));
    }
}
