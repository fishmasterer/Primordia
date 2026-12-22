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

    /** As {@link #roll(long, Climate, List, int)}, for a planet whose star has no place in an order. */
    public static RolledPlanet roll(long seed, Climate climate, List<RolledPlanet> near) {
        return roll(seed, climate, near, (int) (StampField.mix(seed) >>> 40));
    }

    /**
     * @param seed the planet's number, from the world's seed and its star's address
     * @param near its star's planets that are already rolled, in order; it will not be a twin of one
     * @param turn its star's place in some order that keeps neighbours together. Looks are dealt round like cards, so
     *             stars a few places apart don't get the same one, and none of them needs to know the others' planets
     */
    public static RolledPlanet roll(long seed, Climate climate, List<RolledPlanet> near, int turn) {
        List<Look> deck = anomaly(seed, near) ? PlanetLooks.ALL.stream().filter(l -> l.kind().equals(PlanetLooks.ANOMALY)).toList() : deck(climate);
        int step = 5;
        while (gcd(step, deck.size()) > 1) step += 2;
        int card = Math.floorMod((turn * 7L + near.size()) * step, deck.size());
        RolledPlanet best = null;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < TRIES; i++) {
            Look look = deck.get(card);
            Draft draft = new Draft(StampField.mix(seed + i * 0x9E3779B97F4A7C15L));
            // Turned by the star too, so a look that comes round again a few stars on wears other colours.
            draft.palette = look.palettes().get(Math.floorMod(turn, look.palettes().size()));
            RolledPlanet p = write(draft, look, climate, true);
            double alike = near.stream().mapToDouble(p::likeness).max().orElse(0);
            boolean twin = alike >= RolledPlanet.TWIN;
            // The cheap question first: a twin is not worth judging unless nothing better turns up.
            double wrong = twin ? 10 * alike : PlanetScore.of(p).faults().size();
            if (wrong < least) {
                least = wrong;
                best = p;
            }
            if (wrong == 0) break;
            if (twin) card = (card + 1) % deck.size();
        }
        return best;
    }

    /** One planet in this many is an anomaly. */
    public static final int RARE = 24;

    /** Whether a planet is one of the rare ones. A star has one at most. */
    private static boolean anomaly(long seed, List<RolledPlanet> near) {
        return Math.floorMod(StampField.mix(seed ^ 0x5BE0CD19137E2179L), RARE) == 0 && near.stream().noneMatch(p -> p.kind().equals(PlanetLooks.ANOMALY));
    }

    /** The looks a climate allows, in one shuffled order; no anomalies. */
    private static List<Look> deck(Climate climate) {
        List<Look> all = new ArrayList<>(), air = new ArrayList<>();
        for (Look look : PlanetLooks.ALL) {
            if (!look.climates().contains(climate) || look.kind().equals(PlanetLooks.ANOMALY)) continue;
            all.add(look);
            // Moons suit every star, so with a card each they would crowd out worlds with air.
            if (look.air()) air.add(look);
        }
        java.util.Collections.shuffle(all, new java.util.Random(climate.ordinal() + 1));
        java.util.Collections.shuffle(air, new java.util.Random(climate.ordinal() + 11));
        all.addAll(air);
        return all;
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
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

    /** One roll of a look, unjudged, with the regions it was written with. */
    static RolledPlanet write(Draft d, Look look, Climate climate) {
        return write(d, look, climate, false);
    }

    /** @param mix whether some of its regions may be another look's */
    private static RolledPlanet write(Draft d, Look look, Climate climate, boolean mix) {
        compose(d, look);
        if (mix && !look.kind().equals(PlanetLooks.ANOMALY)) mix(d, look, climate);
        return d.done(look.kind(), look.name(), climate, look.air());
    }

    /** How often a region that could be another look's is. */
    private static final double MIXED = 0.65;

    /**
     * Two planets of one look would have the same three kinds of ground. So a region that isn't tied to its look's own
     * shapes is often one from another look that suits the climate instead. Its rolls are its own: the rest of the
     * planet is the same either way.
     */
    private static void mix(Draft d, Look look, Climate climate) {
        Draft rolls = new Draft(StampField.mix(d.seed ^ 0x1F83D9ABFB41BD6BL));
        List<Look> others = PlanetLooks.ALL.stream().filter(l -> l != look && l.air() == look.air() && l.climates().contains(climate) && !l.kind().equals(PlanetLooks.ANOMALY)).toList();
        for (int slot : d.loose()) {
            if (rolls.roll() >= MIXED) continue;
            for (int i = 0; i < 8 && !others.isEmpty(); i++) {
                Look other = rolls.pick(others);
                Draft from = new Draft(StampField.mix(d.seed ^ slot * 31 + i + 1));
                compose(from, other);
                if (!from.loose().isEmpty() && d.borrow(slot, from, rolls.pick(from.loose()))) break;
            }
        }
    }

    private static void compose(Draft d, Look look) {
        if (d.palette == null) d.palette = d.pick(look.palettes());
        int[] air = d.pick(look.skies());
        d.sky = air[0];
        d.fog = air[1];
        look.write().accept(d);
    }
}
