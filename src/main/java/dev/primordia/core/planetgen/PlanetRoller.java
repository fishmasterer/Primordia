package dev.primordia.core.planetgen;

import dev.primordia.core.planetgen.PlanetLooks.Look;
import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.terrain.StampField;

import java.util.ArrayList;
import java.util.List;

/**
 * Makes a planet from a number (docs/generated-planets.md): picks a look its climate allows, lets the look write
 * itself, judges the result, and rolls again when it is dull or a near planet's twin. The same number, climate and
 * neighbours always make the same planet.
 */
public final class PlanetRoller {
    private PlanetRoller() {}

    /** How many times a planet is rolled before the best so far is kept. */
    static final int TRIES = 12;

    /**
     * @param seed  the planet's number, from the world's seed and its star's address
     * @param near  the planets a pilot would compare it with (its star's others, the next stars'), already rolled
     */
    public static RolledPlanet roll(long seed, Climate climate, List<RolledPlanet> near) {
        RolledPlanet best = null;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < TRIES; i++) {
            RolledPlanet p = once(StampField.mix(seed + i * 0x9E3779B97F4A7C15L), climate);
            double alike = near.stream().mapToDouble(p::likeness).max().orElse(0);
            // The cheap question first: a twin is not worth judging unless nothing better turns up.
            double wrong = alike >= RolledPlanet.TWIN ? 10 * alike : PlanetScore.of(p).faults().size();
            if (wrong < least) {
                least = wrong;
                best = p;
            }
            if (wrong == 0) break;
        }
        return best;
    }

    /** How many looks there are. */
    public static int looks() {
        return PlanetLooks.ALL.size();
    }

    /** A planet of one look, for tests and for looking at: the best of a few rolls, in a climate it allows. */
    public static RolledPlanet ofLook(int look, long seed) {
        Look of = PlanetLooks.ALL.get(look);
        Climate climate = of.climates().stream().sorted().findFirst().orElseThrow();
        RolledPlanet p = null;
        for (int i = 0; i < TRIES; i++) {
            p = write(new Draft(StampField.mix(seed + i * 0x9E3779B97F4A7C15L)), of, climate);
            if (PlanetScore.of(p).faults().isEmpty()) break;
        }
        return p;
    }

    /** One roll, unjudged. */
    static RolledPlanet once(long seed, Climate climate) {
        Draft d = new Draft(seed);
        List<Look> can = new ArrayList<>();
        for (Look look : PlanetLooks.ALL) {
            if (!look.climates().contains(climate)) continue;
            can.add(look);
            // Moons suit every star, so at an even chance they would crowd out worlds with air.
            if (look.air()) can.add(look);
        }
        return write(d, d.pick(can), climate);
    }

    static RolledPlanet write(Draft d, Look look, Climate climate) {
        d.palette = d.pick(look.palettes());
        int[] air = d.pick(look.skies());
        d.sky = air[0];
        d.fog = air[1];
        look.write().accept(d);
        return d.done(look.kind(), look.name(), climate, look.air());
    }
}
