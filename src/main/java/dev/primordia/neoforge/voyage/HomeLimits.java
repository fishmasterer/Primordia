package dev.primordia.neoforge.voyage;

import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * What a ship may not do on the home world, where others still play the stages before space (docs/crowns.md): its weapons hurt
 * only monsters and raiders from space, its bombs break nothing, and it brings nobody to a siege.
 */
public final class HomeLimits {
    private HomeLimits() {}

    /** Set by tests that stand on the home world and want its limits: the other tests share that world as if it were anywhere. */
    @Nullable public static Boolean forTests;

    /** Whether this is the home world: the Overworld, the Nether or the End. */
    static boolean here(ServerLevel level) {
        if (forTests != null) return forTests;
        return (level.dimension() == Level.OVERWORLD || level.dimension() == Level.NETHER || level.dimension() == Level.END) && !SharedTestWorld.is(level.getServer());
    }

    /** Whether a ship's weapon may be turned on this at home. What belongs to somebody is never a monster. */
    static boolean target(LivingEntity e) {
        return e instanceof Voids.CorsairEntity || e instanceof Enemy && ShipTools.playerBehind(e.getServer(), e).isEmpty()
                && !(e instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.groupOwner().isPresent());
    }

    /** Whether nobody may be brought here by ship: a siege is on over this ground. */
    static boolean siege(ServerLevel level, Vec3 at) { return here(level) && Sieges.over(level, at); }
}
