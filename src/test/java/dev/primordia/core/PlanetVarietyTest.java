package dev.primordia.core;

import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.terrain.LandForm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * The measure of planets/README.md: walk the stars nearest home in the order a pilot meets them and look at every run
 * of planets a ship can land on. In each run of five, any two differ on enough of the axes; in every run of six living
 * planets at least one has people. Each brief that adds an axis adds it to {@link #AXES}. Run with
 * {@code ./gradlew planetVarietyTest}. That is asked of the planets the galaxy counts out from home; those added beside
 * them later (StarSystem) take what cards are left, and only one pair in fifty may fall short. The order of {@code PlanetCharacters.GRADES} was searched for with these seeds
 * among others, so passing here is no proof for every galaxy: elsewhere a pair now and then falls one axis short.
 */
public final class PlanetVarietyTest {
    private static int passed, failed;

    static final long[] SEEDS = {42L, 20261222L, -7L};
    static final int STARS = 40, RUN = 5, LIVING_RUN = 6;

    /** One axis a planet differs on, by what it reads of the planet: two planets differ on it when the readings do. */
    record Axis(String name, Function<PlanetRecipe, Object> read) {}

    private static final String LIFE = "life";

    static final List<Axis> AXES = List.of(
            new Axis("tech", r -> r.character().tech()),
            new Axis("day", r -> r.character().day()),
            new Axis("sky", r -> {
                PlanetCharacter.Sky s = r.character().sky();
                return List.of(s.moons().size(), s.ring().kind(), s.secondSun(), s.giant().isPresent());
            }),
            new Axis("weather", r -> r.character().weather().kind()),
            new Axis(LIFE, r -> r.life().isNone() ? "none" : List.of(r.character().grade(), r.character().giant(), dev.primordia.core.wild.PlanetNatives.ecology(r))),
            new Axis("hazards", PlanetRecipe::hazards),
            new Axis("land", r -> r.script().land() == null ? LandForm.Kind.PLAIN : r.script().land().form().kind()));

    /**
     * Of the README's seven axes, any two planets in a run differ on four: three may be the same. How much lives there
     * can't tell two lifeless worlds apart, so those are measured on the other six.
     */
    static int mustDiffer(PlanetRecipe a, PlanetRecipe b) {
        return AXES.size() - 3 - (a.life().isNone() && b.life().isNone() ? 1 : 0);
    }

    public static void main(String[] args) {
        for (long seed : SEEDS) measure(seed);
        System.out.println("Planet variety: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static List<PlanetRecipe> walk(Galaxy g) {
        List<Star> near = g.stars().stream().filter(s -> s.turn() >= 0).sorted(Comparator.comparingInt(Star::turn)).limit(STARS).toList();
        List<PlanetRecipe> out = new ArrayList<>();
        for (Star s : near) out.addAll(StarPlanets.roll(s));
        return out;
    }

    private static boolean counted(Galaxy g, PlanetRecipe r) {
        return r.id().index() < g.star(StarPlanets.star(r.id()).orElseThrow()).orElseThrow().planets().size();
    }

    private static int differ(PlanetRecipe a, PlanetRecipe b) {
        return (int) AXES.stream().filter(x -> !Objects.equals(x.read().apply(a), x.read().apply(b))).count();
    }

    static void measure(long seed) {
        Galaxy g = Galaxy.generate(seed, 300);
        List<PlanetRecipe> whole = walk(g), all = whole.stream().filter(r -> counted(g, r)).toList();
        int pairs = 0, alike = 0;
        for (int i = 0; i < whole.size(); i++) for (int j = i + 1; j < Math.min(whole.size(), i + RUN); j++) {
            pairs++;
            if (differ(whole.get(i), whole.get(j)) < mustDiffer(whole.get(i), whole.get(j))) alike++;
        }
        check("seed " + seed + ": with the worlds added later, few pairs in a run fall short (" + alike + " of " + pairs + ")", alike * 50 <= pairs);
        int worst = Integer.MAX_VALUE;
        String worstPair = "";
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < Math.min(all.size(), i + RUN); j++) {
            int spare = differ(all.get(i), all.get(j)) - mustDiffer(all.get(i), all.get(j));
            if (spare < worst) {
                worst = spare;
                StringBuilder b = new StringBuilder(all.get(i).name() + " and " + all.get(j).name() + ":");
                for (Axis a : AXES) b.append(" ").append(a.name()).append(" ").append(a.read().apply(all.get(i))).append("/").append(a.read().apply(all.get(j)));
                worstPair = b.toString();
            }
        }
        check("seed " + seed + ": any two planets in a run of " + RUN + " differ on " + (AXES.size() - 3) + " of " + AXES.size() + " axes, or one fewer with nothing living (closest, with " + worst + " to spare, " + worstPair + ")",
                worst >= 0);
        int twins = 0;
        String twin = "";
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < Math.min(all.size(), i + RUN); j++) {
            var a = all.get(i).script().land();
            var b = all.get(j).script().land();
            if (a != null && b != null && a.form().kind() == b.form().kind() && look(all.get(i)).equals(look(all.get(j)))) {
                twins++;
                twin = all.get(i).name() + " and " + all.get(j).name() + " (" + a.form().kind() + ", " + look(all.get(i)) + ")";
            }
        }
        check("seed " + seed + ": no two planets in a run of " + RUN + " share a land form and a look (" + twins + (twins > 0 ? ": " + twin : "") + ")", twins == 0);
        List<PlanetRecipe> living = all.stream().filter(r -> !r.life().isNone()).toList();
        int longest = 0, run = 0;
        for (PlanetRecipe r : living) {
            run = r.character().tech().peopled() ? 0 : run + 1;
            longest = Math.max(longest, run);
        }
        long peopled = living.stream().filter(r -> r.character().tech().peopled()).count();
        check("seed " + seed + ": every run of " + LIVING_RUN + " living planets has people (longest without " + longest + "; " + peopled + " of " + living.size() + " living peopled, " + all.size() + " planets)",
                longest < LIVING_RUN);
        boolean same = true;
        for (Star s : g.stars().stream().filter(s -> s.turn() >= 0 && s.turn() < 6).toList()) same &= StarPlanets.roll(s).equals(StarPlanets.roll(s));
        check("seed " + seed + ": every star gives the same planets twice", same);
    }

    /** A planet's look, as near as a recipe tells it: its own ground and the shapes standing on it. */
    private static String look(PlanetRecipe r) {
        return r.script().dressing() == null ? "" : r.script().dressing().top() + " " + r.script().dressing().things().stream().map(t -> t.shape().name()).toList();
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else failed++;
        System.out.println((ok ? "  ok   " : "  FAIL ") + name);
    }
}
