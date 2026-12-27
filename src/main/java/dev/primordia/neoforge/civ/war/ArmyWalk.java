package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** How the banner bearer of an army walks, a player's ({@link Armies}) or a rival's ({@link RivalArmies}): asked every 10 ticks. */
final class ArmyWalk {
    /** Looks it may stand still on its way before it is helped along. */
    private static final int STUCK = 12;

    private final CreatureEntity creature;
    private Vec3 last;
    private int still;

    ArmyWalk(CreatureEntity creature) {
        this.creature = creature;
        this.last = creature.position();
    }

    /**
     * On towards a place, or it stays.
     *
     * @param level whether the place's height is known; if not it goes to the ground there
     */
    void to(@Nullable Vec3 to, boolean level, double speed) {
        to(to, level, speed, PartyRules.CLOSE);
    }

    /** The same, to within {@code close} blocks of it. */
    void to(@Nullable Vec3 to, boolean level, double speed, double close) {
        creature.setTarget(null);
        double far = to == null ? 0 : Math.hypot(to.x - creature.getX(), to.z - creature.getZ());
        creature.restrictTo(to == null || far <= close ? creature.blockPosition() : BlockPos.containing(to.x, creature.getY(), to.z), 2);
        if (far <= close) {
            creature.getNavigation().stop();
            still = 0;
            return;
        }
        // A long way is walked a stretch at a time.
        double stretch = Math.min(1, 24 / far);
        double x = creature.getX() + (to.x - creature.getX()) * stretch, z = creature.getZ() + (to.z - creature.getZ()) * stretch;
        double y = stretch == 1 && level ? to.y : creature.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        creature.getNavigation().moveTo(x, y, z, speed);
        still = creature.position().distanceToSqr(last) < 0.25 ? still + 1 : 0;
        last = creature.position();
        if (still < STUCK) return;
        still = 0; // water, a wall or a ravine: the army finds its own way round
        double go = Math.min(far - 1, PartyRules.WALK * PartyRules.HURRY * 2 * PartyRules.STEP / 20);
        BlockPos at = BlockPos.containing(creature.getX() + (to.x - creature.getX()) * go / far, creature.getY(), creature.getZ() + (to.z - creature.getZ()) * go / far);
        if (creature.level() instanceof ServerLevel l && l.isLoaded(at)) Armies.set(l, creature, l.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at).below());
    }
}
