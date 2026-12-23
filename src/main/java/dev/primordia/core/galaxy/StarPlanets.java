package dev.primordia.core.galaxy;

import dev.primordia.core.planetgen.PlanetRoller;
import dev.primordia.core.planetgen.RolledPlanet;
import dev.primordia.core.planetgen.RolledPlanet.Climate;

import java.util.ArrayList;
import java.util.List;

/**
 * A star's planets as recipes, worked out from its stubs. Nothing is saved until someone lands: the same star always
 * gives the same planets, so a planet can be read from orbit, forgotten and rolled again.
 */
public final class StarPlanets {
    private StarPlanets() {}

    /** How warm a planet is, from its star's kind and how far out it circles. */
    public static Climate climate(Star.Kind kind, Star.Stub stub) {
        int hot = kind == Star.Kind.BLUE || kind == Star.Kind.BINARY ? 2 : kind == Star.Kind.RED ? 0 : 1;
        int cold = kind == Star.Kind.BLUE ? 5 : kind == Star.Kind.RED ? 3 : 4;
        if (stub.orbit() < hot) return Climate.MOLTEN;
        if (stub.orbit() == hot) return kind == Star.Kind.YELLOW && (stub.seed() & 3) == 0 ? Climate.MOLTEN : Climate.HOT;
        return stub.orbit() >= cold ? Climate.COLD : Climate.MILD;
    }

    public static PlanetId id(int star, int index) {
        return new PlanetId(Integer.toString(star), index);
    }

    /** The star a planet circles, by address; empty for one that circles none (the test planet). */
    public static java.util.OptionalInt star(PlanetId id) {
        try {
            int star = Integer.parseInt(id.star());
            return Integer.toString(star).equals(id.star()) && star >= 0 ? java.util.OptionalInt.of(star) : java.util.OptionalInt.empty();
        } catch (NumberFormatException e) {
            return java.util.OptionalInt.empty();
        }
    }

    private static final String[] NUMERALS = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII"};

    /** A planet's name: its star's and its number, counting out. */
    public static String name(Star star, int index) {
        return star.name() + " " + (index < NUMERALS.length ? NUMERALS[index] : Integer.toString(index + 1));
    }

    /** {@link #roll(Star)}, with the galaxy's {@link HiddenHome} in place of its star's first planet. */
    public static List<PlanetRecipe> roll(Galaxy galaxy, Star star) {
        return roll(galaxy, star, PlanetCharacters.Deal.USUAL);
    }

    /** {@link #roll(Star, PlanetCharacters.Deal)}, with the galaxy's {@link HiddenHome} in place of its star's first planet. */
    public static List<PlanetRecipe> roll(Galaxy galaxy, Star star, PlanetCharacters.Deal deal) {
        List<PlanetRecipe> out = roll(star, deal);
        if (out.isEmpty() || HiddenHome.star(galaxy) != star.address()) return out;
        List<PlanetRecipe> home = new ArrayList<>(out);
        home.set(0, HiddenHome.planet(out.get(0)));
        return home;
    }

    /** Every planet of a star, nearest first, dealt as usual. Slow (tens of milliseconds each): keep it off the server thread. */
    public static List<PlanetRecipe> roll(Star star) {
        return roll(star, PlanetCharacters.Deal.USUAL);
    }

    /** Every planet of a star, nearest first, dealt by the server's settings. */
    public static List<PlanetRecipe> roll(Star star, PlanetCharacters.Deal deal) {
        List<PlanetRecipe> out = new ArrayList<>();
        List<RolledPlanet> near = new ArrayList<>();
        for (Star.Stub stub : star.planets()) {
            Climate climate = climate(star.kind(), stub);
            RolledPlanet rolled = PlanetRoller.roll(stub.seed(), climate, near, star.address(), star.turn() >= 0 ? star.turn() : star.address() * 8);
            near.add(rolled);
            PlanetRecipe bare = rolled.recipe(id(star.address(), stub.index()), name(star, stub.index()), PlanetFamily.BARREN).ofKind(rolled.kind());
            // Hazards are dealt before life, so that what lives there keeps them off.
            int index = out.size();
            PlanetRecipe ground = bare.withHazards(PlanetCharacters.hazards(star, index, climate, bare.hazards(), bare.gravity(), PlanetCharacters.day(star, index), deal));
            PlanetRecipe.Life life = PlanetLives.roll(stub.seed(), climate, ground.hazards(), ground.sea());
            PlanetRecipe planet = ground.withLife(life.isNone() ? life : life.at(dev.primordia.core.wild.PlanetNatives.homes(ground)));
            out.add(planet.withSites(PlanetSites.roll(planet, star.turn() + index)));
        }
        List<PlanetRecipe> dealt = new ArrayList<>();
        for (PlanetRecipe r : PlanetCharacters.deal(star, out, deal)) dealt.add(r.withDepth(dev.primordia.core.terrain.PlanetDepth.roll(r.seed())));
        return dealt;
    }
}
