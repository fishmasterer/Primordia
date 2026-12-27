package dev.primordia.core;

import dev.primordia.core.civ.Scene;
import dev.primordia.core.civ.Scene.Place;
import dev.primordia.core.civ.Scene.Step;
import dev.primordia.core.civ.Scene.When;
import dev.primordia.core.civ.Scenes;
import dev.primordia.core.civ.Scenes.Moment;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.primordia.core.CivTests.check;

/** What a town's people act out, and when ({@link Scene}, {@link Scenes}). Run by {@link CivTests}. */
final class SceneTests {
    private SceneTests() {}

    private static final List<Place> TWO = List.of(new Place(-1, 0, "", false), new Place(1, 0, "", false));
    private static final List<Step> STEPS = List.of(new Step(0, "talk", 60), new Step(-1, "cheer", 40));

    private static Scene when(When w) {
        return new Scene("square", TWO, STEPS, "", true, false, w, 1);
    }

    private static Moment now(double mood, String time, Set<String> after, Set<String> has, boolean civ, int free) {
        return new Moment(mood, time, "war", "friendly", "hostile", after, has, civ, free);
    }

    private static final Moment DAY = now(60, "day", Set.of(), Set.of("market"), true, 4);

    static void run() {
        conditions();
        picking();
        checking();
        check("a scene runs its steps in turn", when(When.ALWAYS).lasts() == 100 && when(When.ALWAYS).at(0).move().equals("talk")
                && when(When.ALWAYS).at(59).move().equals("talk") && when(When.ALWAYS).at(60).move().equals("cheer") && when(When.ALWAYS).at(999).move().equals("cheer"));
        check("the parts of the day", Scenes.time(23_500).equals("dawn") && Scenes.time(6_000).equals("day") && Scenes.time(12_500).equals("dusk") && Scenes.time(18_000).equals("night"));
        check("how a city feels", Scenes.attitude(40).equals("friendly") && Scenes.attitude(0).equals("neutral") && Scenes.attitude(-25).equals("hostile"));
        check("beside a prop, not in it: a small body as written, a big one further out", Scenes.beside(1.4, 0.6) == 1
                && Math.abs(1.4 * Scenes.beside(1.4, 1.8) - (Scenes.PROP / 2 + Scenes.ELBOW_ROOM + 0.9)) < 1e-9 && Scenes.beside(0, 1) == 1);
        check("one in each area", Scenes.crowded(0, 0, 15, 3) && !Scenes.crowded(0, 0, 16, 3));
    }

    private static void conditions() {
        check("always", Scenes.fits(when(When.ALWAYS), DAY));
        check("mood", Scenes.fits(when(new When(60, 70, "any", "any", "any", false, "none", List.of(), "both")), DAY)
                && !Scenes.fits(when(new When(61, 100, "any", "any", "any", false, "none", List.of(), "both")), DAY)
                && !Scenes.fits(when(new When(0, 59, "any", "any", "any", false, "none", List.of(), "both")), DAY));
        check("time", !Scenes.fits(when(new When(0, 100, "night", "any", "any", false, "none", List.of(), "both")), DAY));
        check("speciality", Scenes.fits(when(new When(0, 100, "any", "war", "any", false, "none", List.of(), "both")), DAY)
                && !Scenes.fits(when(new When(0, 100, "any", "trade", "any", false, "none", List.of(), "both")), DAY));
        check("attitude, of the owner's side or the nearest player's", Scenes.fits(when(new When(0, 100, "any", "any", "friendly", false, "none", List.of(), "both")), DAY)
                && !Scenes.fits(when(new When(0, 100, "any", "any", "friendly", true, "none", List.of(), "both")), DAY)
                && Scenes.fits(when(new When(0, 100, "any", "any", "hostile", true, "none", List.of(), "both")), DAY));
        Scene feast = when(new When(0, 100, "any", "any", "any", false, "festival", List.of(), "both"));
        check("what just happened", !Scenes.fits(feast, DAY) && Scenes.fits(feast, now(60, "day", Set.of("festival", "raid"), Set.of(), true, 4)));
        check("buildings", Scenes.fits(when(new When(0, 100, "any", "any", "any", false, "none", List.of("market"), "both")), DAY)
                && !Scenes.fits(when(new When(0, 100, "any", "any", "any", false, "none", List.of("market", "temple"), "both")), DAY));
        check("a place at a building", !Scenes.fits(new Scene("building:temple", TWO, STEPS, "", true, false, When.ALWAYS, 1), DAY)
                && Scenes.fits(new Scene("building:market", TWO, STEPS, "", true, false, When.ALWAYS, 1), DAY));
        check("stage", !Scenes.fits(when(new When(0, 100, "any", "any", "any", false, "none", List.of(), "tribe")), DAY));
        check("enough free citizens", !Scenes.fits(when(When.ALWAYS), now(60, "day", Set.of(), Set.of(), true, 1)));
    }

    private static void picking() {
        Map<String, Scene> all = Map.of("a", when(When.ALWAYS), "b", when(new When(0, 100, "any", "any", "any", false, "raid", List.of(), "both")), "c", when(new When(0, 100, "night", "any", "any", false, "none", List.of(), "both")));
        check("only what fits", Scenes.pick(all, DAY, List.of(), 0.99).orElseThrow().equals("a"));
        check("not the one just shown", Scenes.pick(all, DAY, List.of("a"), 0.5).isEmpty());
        Moment raided = now(60, "day", Set.of("raid"), Set.of(), true, 4);
        int raid = 0;
        for (int i = 0; i < 700; i++) if (Scenes.pick(all, raided, List.of(), i / 700.0).orElseThrow().equals("b")) raid++;
        check("what just happened is shown six times in seven: " + raid, raid == 600);
        check("a roll of one is safe", Scenes.pick(all, raided, List.of(), 1).isPresent());
    }

    private static int wrong(Scene s) {
        List<String> out = new ArrayList<>();
        s.check(out::add);
        return out.size();
    }

    private static void checking() {
        check("a good scene has no problems", wrong(when(When.ALWAYS)) == 0);
        Scene fire = new Scene("fire", TWO, STEPS, "", false, false, new When(0, 100, "any", "any", "any", false, "fire", List.of(), "both"), 1);
        check("a scene at a fire comes only when called", wrong(fire) == 0 && fire.urgent() && !fire.staged() && !Scenes.fits(fire, DAY));
        Scene rubble = new Scene("rubble", TWO, STEPS, "", false, false, new When(0, 100, "any", "any", "any", false, "ruins", List.of(), "both"), 1);
        check("one at rubble by chance, where there is some, and at no stand", wrong(rubble) == 0 && !rubble.urgent() && !rubble.staged() && !Scenes.fits(rubble, DAY)
                && Scenes.fits(rubble, now(60, "day", Set.of("ruins"), Set.of(), true, 4)));
        check("neither place without its reason", wrong(new Scene("fire", TWO, STEPS, "", false, false, When.ALWAYS, 1)) == 1 && wrong(new Scene("rubble", TWO, STEPS, "", false, false, When.ALWAYS, 1)) == 1);
        check("too few actors", wrong(new Scene("square", TWO.subList(0, 1), STEPS, "", true, false, When.ALWAYS, 1)) == 1);
        check("two in one spot, too far out, an unknown tool", wrong(new Scene("square", List.of(TWO.get(0), TWO.get(0), new Place(9, 0, "", false), new Place(3, 0, "sword", false)), STEPS, "", true, false, When.ALWAYS, 1)) == 3);
        check("a step for nobody, a move nobody knows", wrong(new Scene("square", TWO, List.of(new Step(2, "talk", 60), new Step(0, "fly", 60)), "", true, false, When.ALWAYS, 1)) == 2);
        check("too long", wrong(new Scene("square", TWO, List.of(new Step(-1, "sit", 5000)), "", true, false, When.ALWAYS, 1)) == 1);
        check("words nobody knows", wrong(new Scene("moon", TWO, STEPS, "", true, false, new When(50, 40, "noon", "fish", "cross", false, "rain", List.of(), "space"), 0)) == 8);
    }
}
