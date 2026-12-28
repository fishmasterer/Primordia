package dev.primordia.core.civ;

import java.util.List;

/**
 * What stands by or in a city for its colosseum (docs/championships.md). The fights are elsewhere, so it is the keeper's place and the way there: a
 * {@link Colosseum} in a city on a plan, and by those that had one before the fights moved; a {@link ColosseumGate} by the others.
 * Places are in blocks from the ground's own corner, y 0 is the ground layer.
 */
public interface ColosseumDoor {
    /** Where the colosseum keeper stands, by the front gate and looking out: x, z and the side. */
    int[] host();

    /** The middle of the front gate's threshold. */
    int[] gate();

    /** The middle of what is behind it. */
    double[] middle();

    /** Where the city's people stand or sit about while a championship is open: the block under each. */
    List<Colosseum.Seat> seats();

    /** The highest block. */
    int top();

    void build(CityKit kit, CityBuilder.Plan.Visitor to);
}
