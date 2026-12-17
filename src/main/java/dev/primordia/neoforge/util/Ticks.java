package dev.primordia.neoforge.util;

import dev.primordia.core.sim.Cadence;
import net.minecraft.world.entity.Entity;

/**
 * The one way an entity's repeating server work decides whether it runs this tick (see {@link Cadence}). Use it for
 * any check that runs "every N ticks" on a creature, tribe member, worker, guard or vehicle, instead of
 * {@code tickCount % N == 0}, so a herd that spawned together spreads its work over the period.
 *
 * <p>Pure visual timing (a particle puff, a pawing sound in a wind-up) can stay on {@code tickCount}: it costs
 * nothing and its rhythm should not shift.
 */
public final class Ticks {
    private Ticks() {}

    /** True on one tick in every {@code every} for this entity, on a tick of its own. */
    public static boolean every(Entity e, int every) {
        return Cadence.due(e.tickCount, e.getId(), every);
    }
}
