package dev.primordia.neoforge.civ.field;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.battle.Battle;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;

import javax.annotation.Nullable;

/** What {@code core/battle} has to know of a real body, for a field battle and a bout alike. */
public final class FightBodies {
    private FightBodies() {}

    /** The most the others press one aside in a tick. */
    public static final double PRESSED = 0.08;
    /** What a tick's push has to be for a body on the ground to keep up a speed of 1: the ground takes the rest. */
    public static final double DRAG = 0.98 / (1 - 0.546);
    /** The speed, for each block, that a body on the ground needs to slide so far. */
    public static final double SLIDES = 1 - 0.546;
    /** Blocks a tick the slowest and fastest species walk at in a battle. */
    static final double SLOWEST = 0.09, FASTEST = 0.17;
    /** The most room a body is given in the ranks, across and along. */
    static final double WIDEST = 2, LONGEST = 3.5;

    /**
     * What a species' body is worth in a battle.
     *
     * @param has the troop whose numbers it already has, which a battle puts on by itself; null for none
     */
    public static Battle.Body body(CreatureEntity c, @Nullable Troop has) {
        double[] stands = BodyFit.stands(c.genome().orElseThrow(), c.rig()); // as drawn: its hitbox is slim, to fit through doors
        double wide = Mth.clamp(stands[0], c.getBbWidth(), WIDEST);
        double s = c.getAttributeValue(Attributes.MOVEMENT_SPEED) / (has == null ? 1 : has.role().speed());
        return new Battle.Body(c.getMaxHealth() / (has == null ? 1 : has.health()), c.getAttributeValue(Attributes.ATTACK_DAMAGE) / (has == null ? 1 : has.damage()), Mth.clamp(DRAG * s * s, SLOWEST, FASTEST),
                Math.max(1.4, wide / 2 + 0.9), wide, Mth.clamp(stands[1], wide, LONGEST));
    }

    /** How big a player is as drawn, width times length, as {@link #body} has it for a troop. */
    public static double bulk(Genome g) {
        CreatureRig rig = new CreatureRig(g, PartDataLoader.INSTANCE);
        double[] stands = BodyFit.stands(g, rig);
        double k = BodyFit.of(g, rig).scale(), wide = Math.min(WIDEST, stands[0] * k);
        return wide * Mth.clamp(stands[1] * k, wide, LONGEST);
    }
}
