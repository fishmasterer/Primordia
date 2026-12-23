package dev.primordia.core.planetgen;

import dev.primordia.core.planetgen.PlanetLooks.Look;
import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.terrain.LandForm;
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
        return roll(seed, climate, near, turn, turn * 5);
    }

    /**
     * As {@link #roll(long, Climate, List, int)}, with land forms dealt by the galaxy's own order.
     *
     * @param before how many planets come before its star's in the order a pilot meets them (a star's {@code turn}).
     *               Land forms are dealt round that order, a card a planet, so planets side by side differ in shape
     */
    public static RolledPlanet roll(long seed, Climate climate, List<RolledPlanet> near, int turn, int before) {
        boolean rare = anomaly(seed, near);
        return roll(seed, climate, near, turn, before, rare, rare ? PlanetLooks.ALL.stream().filter(l -> l.kind().equals(PlanetLooks.ANOMALY)).toList() : deck(climate));
    }

    /**
     * A moon of a gas giant, dealt like a planet.
     *
     * @param air whether it is one of the few with air; the others are bare rock or ice under a black sky, and most are cratered
     */
    public static RolledPlanet moon(long seed, Climate climate, List<RolledPlanet> near, int turn, int before, boolean air) {
        List<Look> deck = deck(climate).stream().filter(l -> l.air() == air).distinct().toList();
        return roll(seed, climate, near, turn, before, false, deck);
    }

    private static RolledPlanet roll(long seed, Climate climate, List<RolledPlanet> near, int turn, int before, boolean rare, List<Look> deck) {
        int step = 5;
        while (gcd(step, deck.size()) > 1) step += 2;
        // The anomalies, dealt by the galaxy's order too, so one a few planets on is another.
        int card = Math.floorMod((rare ? (long) before + near.size() : turn * 7L + near.size()) * step, deck.size());
        // Land forms are dealt from one order for all looks, a card on for each planet, so planets side by side differ
        // in shape.
        int form = (int) Math.floorMod((long) before + near.size() + 2, 9240);
        RolledPlanet best = null;
        double least = Double.MAX_VALUE;
        int twins = 0;
        for (int i = 0; i < TRIES; i++) {
            Look look = deck.get(card);
            Draft draft = new Draft(StampField.mix(seed + i * 0x9E3779B97F4A7C15L));
            // Turned by the star too, so a look that comes round again a few stars on wears other colours.
            draft.palette = look.palettes().get(Math.floorMod(turn, look.palettes().size()));
            RolledPlanet p = write(draft, look, climate, true, form, twins > 0);
            double alike = near.stream().mapToDouble(p::likeness).max().orElse(0);
            boolean twin = alike >= RolledPlanet.TWIN;
            // The cheap question first: a twin is not worth judging unless nothing better turns up.
            double wrong = twin ? 10 * alike : PlanetScore.of(p).faults().size();
            if (wrong < least) {
                least = wrong;
                best = p;
            }
            if (wrong == 0) break;
            if (twin) {
                // A twin by its land form deals the next form; a twin by its look, the next look.
                if (p.form() != LandForm.Kind.PLAIN && near.stream().anyMatch(o -> o.form() == p.form())) form++;
                else card = (card + 1) % deck.size();
                twins++;
            }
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

    /**
     * A planet of one land form, for tests and for looking at: of a look that lists it, picked by the seed, the best
     * of a few rolls. Plain ground is any look's.
     */
    public static RolledPlanet ofForm(LandForm.Kind form, long seed) {
        List<Look> looks = PlanetLooks.ALL.stream().filter(l -> forms(l).contains(form)).toList();
        if (looks.isEmpty()) throw new IllegalArgumentException("No look goes with " + form);
        Look of = looks.get((int) Math.floorMod(StampField.mix(seed ^ 0x1B873593L), looks.size()));
        Climate climate = of.climates().stream().sorted().findFirst().orElseThrow();
        RolledPlanet p = null;
        for (int i = 0; i < TRIES; i++) {
            Draft d = new Draft(StampField.mix(seed + i * 0x9E3779B97F4A7C15L));
            compose(d, of);
            d.form = form;
            p = d.done(of.kind(), of.name(), climate, of.air());
            if (PlanetScore.of(p).faults().isEmpty()) break;
        }
        return p;
    }

    /**
     * The order land forms are dealt in, the same for every look, so planets a few places apart get different ones
     * whatever their looks. A look that doesn't take the card dealt takes the next one on that it does.
     */
    private static final LandForm.Kind[] FORM_ORDER = {LandForm.Kind.RIFT, LandForm.Kind.SINKS, LandForm.Kind.PLAIN, LandForm.Kind.SPINE,
            LandForm.Kind.NEEDLES, LandForm.Kind.CONTINENTS, LandForm.Kind.BASIN, LandForm.Kind.PLAIN, LandForm.Kind.MAZE, LandForm.Kind.SHELVES};

    /**
     * The form dealt as card {@code card} to a look that takes {@code takes}. A look takes its forms in the one order,
     * so the same look a few planets on is always dealt another. Plain is passed over when rolling again after a twin.
     */
    static LandForm.Kind dealForm(List<LandForm.Kind> takes, int card, boolean again) {
        List<LandForm.Kind> deck = new ArrayList<>();
        for (LandForm.Kind k : FORM_ORDER) if (takes.contains(k) && !deck.contains(k)) deck.add(k);
        if (deck.isEmpty()) return LandForm.Kind.PLAIN;
        LandForm.Kind k = deck.get(Math.floorMod(card, deck.size()));
        return again && k == LandForm.Kind.PLAIN && deck.size() > 1 ? deck.get(Math.floorMod(card + 1, deck.size())) : k;
    }

    /** The land forms a look's planets are dealt from, plain first. */
    static List<LandForm.Kind> forms(Look look) {
        Draft d = new Draft(1);
        compose(d, look);
        return d.forms();
    }

    /** Where a look is in the list, by its name. */
    public static int lookIndex(String name) {
        for (int i = 0; i < PlanetLooks.ALL.size(); i++) if (PlanetLooks.ALL.get(i).name().equals(name)) return i;
        throw new IllegalArgumentException("No look " + name);
    }

    /** The names of the looks that go with a land form. */
    public static List<String> looksWith(LandForm.Kind form) {
        return PlanetLooks.ALL.stream().filter(l -> forms(l).contains(form)).map(Look::name).toList();
    }

    /** One roll of a look, unjudged, with the regions it was written with, on plain ground. */
    static RolledPlanet write(Draft d, Look look, Climate climate) {
        compose(d, look);
        return d.done(look.kind(), look.name(), climate, look.air());
    }

    /**
     * @param mix  whether some of its regions may be another look's
     * @param form  which card of the look's land forms it is dealt; 0 is plain
     * @param again whether this is a roll again after a twin. Plain ground is never a twin by its form, so it would
     *              soak up every roll again and turn up more than its share: a roll again passes it over
     */
    private static RolledPlanet write(Draft d, Look look, Climate climate, boolean mix, int form, boolean again) {
        compose(d, look);
        if (mix && !look.kind().equals(PlanetLooks.ANOMALY)) mix(d, look, climate);
        d.form = dealForm(d.forms(), form, again);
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
