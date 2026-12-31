package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.road.Grounds;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.tribe.FoodThieves;
import dev.primordia.neoforge.tribe.RivalRaids;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Set;

/**
 * Whoever lives in a camp or a city and has got onto a roof that nobody can walk up to is put down in the street beside it: a chief on a
 * hut can't be spoken to. Whose post is up there stays: guards and the militia. A party's own come down with it
 * ({@link dev.primordia.neoforge.civ.war.Armies}), and a player's own creatures are where they were sent.
 */
public final class OffRoofs {
    private OffRoofs() {}

    /** Ticks between two looks, and how far off the street may be. */
    static final int EVERY = 100;
    private static final int STREET = 32;
    /** Those whose work may be on a wall or a tower ({@link RivalCityWorld#TAG_ROLE}). */
    private static final Set<String> POSTED = Set.of("guard", "militia", "honour", "performer");
    /** This near the height it belongs at, and to that place, it is at home, wherever that is. */
    private static final int HOME = 3;

    public static void forTestsLook(CreatureEntity c) { look(c); }

    static void look(CreatureEntity c) {
        if (!(c.level() instanceof ServerLevel level) || !c.onGround() || c.isPassenger() || c.isDowned() || c.getTarget() != null || Armies.madeHere(c) || RivalRaids.isRaider(c) || FoodThieves.isThief(c) // on its way over whatever lies there
                || POSTED.contains(c.getPersistentData().getString(RivalCityWorld.TAG_ROLE))) return;
        if (c.bout() > 0) return; // it was put up there to get at its foe
        if (c.hasRestriction() && c.getRestrictCenter().closerThan(c.blockPosition(), HOME)) return;
        if (!Grounds.roof(level, c.position())) return;
        int height = c.hasRestriction() ? c.getRestrictCenter().getY() : c.blockPosition().getY();
        BlockPos street = Grounds.street(level, c.getX(), c.getZ(), STREET, height).orElse(null);
        if (street == null) return;
        BlockPos room = Unstick.landing(level, c, street, 0, true, street.getY() + 1);
        Unstick.move(level, c, room == null ? street : room);
    }
}
