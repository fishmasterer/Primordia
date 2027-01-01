package dev.primordia.core.battle;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.people.People;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

import java.util.Set;

/**
 * What a soldier's people and body make of the hour, the ground and a fall beside it (docs/battle-ai.md, "Bodies, ground and hour").
 * The way of life and the waking hours are its people's; what it can do is its own body's, with the parts its line has grown.
 *
 * @param way       how its people lives, which says how it loses courage; null for one of no people, to whom none of this applies
 * @param nightEyes whether the dark is nothing to it
 * @param swims     whether water doesn't slow it
 * @param frightens whether its roar frightens, as in the wild
 */
public record Breed(WayOfLife way, Rhythm waking, boolean nightEyes, boolean swims, boolean frightens) {
    /** Nobody in particular: fights the same at any hour and on any ground, and loses courage by the plain sums. */
    public static final Breed NONE = new Breed(null, Rhythm.RESTLESS, false, false, false);

    /**
     * @param people the body of its species
     * @param home   where its city is, if that is known
     * @param worn   its own body, with whatever it has grown since
     */
    public static Breed of(Genome people, Dwelling home, Genome worn, PartLookup parts) {
        People p = People.of(people, parts, home);
        Set<String> can = StatCalculator.profile(worn, parts).abilities();
        return new Breed(p.way(), p.waking(), can.contains(Abilities.NIGHT_EYES), can.contains(Abilities.SWIM) || can.contains(Abilities.GILLS),
                can.contains(Abilities.INTIMIDATE));
    }

    /** The same for one of a line of swimmers. */
    Breed swimming() {
        return swims ? this : new Breed(way, waking, nightEyes, true, frightens);
    }

    public boolean known() {
        return way != null;
    }

    boolean is(WayOfLife w) {
        return way == w;
    }
}
