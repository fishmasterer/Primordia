package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.List;

/**
 * A star's planets as recipes, worked out from its stubs. Nothing is saved until someone lands: the same star always
 * gives the same planets, so a planet can be read from orbit, forgotten and rolled again.
 */
public final class StarPlanets {
    private StarPlanets() {}

    /** How warm a planet is, from its star and how far out it circles. */
    public enum Warmth { MOLTEN, HOT, MILD, COLD }

    /** The nearest orbit to be hot, and the first to be cold, by the star's kind. */
    public static Warmth warmth(Star.Kind kind, Star.Stub stub) {
        int hot = kind == Star.Kind.BLUE || kind == Star.Kind.BINARY ? 2 : kind == Star.Kind.RED ? 0 : 1;
        int cold = kind == Star.Kind.BLUE ? 5 : kind == Star.Kind.RED ? 3 : 4;
        if (stub.orbit() < hot) return Warmth.MOLTEN;
        if (stub.orbit() == hot) return kind == Star.Kind.YELLOW && (stub.seed() & 3) == 0 ? Warmth.MOLTEN : Warmth.HOT;
        return stub.orbit() >= cold ? Warmth.COLD : Warmth.MILD;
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

    /** Every planet of a star, nearest first. Slow (tens of milliseconds each): keep it off the server thread. */
    public static List<PlanetRecipe> roll(Star star) {
        List<PlanetRecipe> out = new ArrayList<>();
        for (Star.Stub stub : star.planets()) {
            Warmth warmth = warmth(star.kind(), stub);
            // TODO(galaxy): the quality thread's PlanetRoller goes here once its branch is on this one.
            PlanetRecipe ground = TestPlanets.moon(id(star.address(), stub.index()), stub.seed()).named(name(star, stub.index()));
            out.add(ground.withLife(PlanetLives.roll(stub.seed(), warmth, ground.hazards(), ground.sea())));
        }
        return out;
    }
}
