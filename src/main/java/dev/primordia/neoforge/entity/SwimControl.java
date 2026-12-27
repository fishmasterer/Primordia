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

    SwimControl(Mob mob) { super(mob, 85, 10, 0.1f, 0.5f, false); }

    @Override
    public void tick() {
        boolean going = operation == Operation.MOVE_TO && !mob.getNavigation().isDone() && mob.isInWater();
        super.tick();
        if (!going) return;
        double dx = wantedX - mob.getX(), dy = wantedY - mob.getY(), dz = wantedZ - mob.getZ();
        double pitch = Math.max(-STEEP, Math.min(STEEP, Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)))), speed = speedModifier * mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
        mob.setZza((float) (Math.cos(pitch) * speed));
        mob.setYya((float) (Math.sin(pitch) * speed));
    }
}
