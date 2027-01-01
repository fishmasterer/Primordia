package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.body.BodyBar;
import dev.primordia.core.body.BodyBar.Ail;
import dev.primordia.core.body.BodyBar.Food;
import dev.primordia.core.body.BodyBar.State;
import dev.primordia.core.body.BodyEnds;
import dev.primordia.core.body.Meals;
import dev.primordia.core.death.Fate;
import dev.primordia.core.death.LastScene;
import dev.primordia.core.genome.CoatPatterns;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.progress.Diet;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/** The body over the hotbar and its last scene: what they show is what is true. Run with {@code ./gradlew bodyBarTests}. */
public final class BodyBarTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    private static final BodyBar.Coat COAT = new BodyBar.Coat(new Paint(0xB9854B, 0xEFE3C2, 0x2A1C14, "stripes"), 7);

    private static State state(double health, double raw, double food, double would, Ail ail, int plates) {
        return new State(health, raw, 10, 0, food, would, false, List.of(Food.MEAT, Food.PLANT), would > food ? Food.MEAT : null, BodyBarSheet.plates(dev.primordia.core.look.Barding.Style.PLATE, plates, false), false, ail, false, 0, 3);
    }

    private static State state(double health, double food) { return state(health, health, food, food, Ail.NONE, 0); }

    /** How many dots differ between two pictures of the same size. */
    private static int differs(Img a, Img b) {
        int n = 0;
        for (int y = 0; y < a.h(); y++) for (int x = 0; x < a.w(); x++) if (a.get(x, y) != b.get(x, y)) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        shows();
        ends();
        eats();
        dies();
        System.out.println("Body bar: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void shows() {
        int was = -1;
        boolean rises = true;
        for (int i = 0; i <= 40; i++) {
            int now = BodyBar.at(i / 40.0);
            rises &= now > was;
            was = now;
        }
        check("every half heart moves the edge of the hide", rises);
        check("a vertebra for each heart", BodyBar.bones(20) == 10 && BodyBar.bones(21) == 11 && BodyBar.bones(1) == 1 && BodyBar.bones(1000) == BodyBar.MOST_BONES);
        Img whole = BodyBar.paint(COAT, state(1, 20));
        check("it has the size it says", whole.w() == BodyBar.W && whole.h() == BodyBar.H);
        for (int hp = 1; hp < 20; hp++) check("health " + hp + " looks unlike " + (hp + 1), differs(BodyBar.paint(COAT, state(hp / 20.0, 20)), BodyBar.paint(COAT, state((hp + 1) / 20.0, 20))) > 20);
        for (int food = 0; food < 20; food++) check("hunger " + food + " looks unlike " + (food + 1), differs(BodyBar.paint(COAT, state(1, food)), BodyBar.paint(COAT, state(1, food + 1))) > 4);
        for (Ail a : Ail.values()) if (a != Ail.NONE) check(a + " shows in the hide", differs(whole, BodyBar.paint(COAT, state(1, 1, 20, 20, a, 0))) > 300);
        check("a blow leaves it raw", differs(BodyBar.paint(COAT, state(0.5, 20)), BodyBar.paint(COAT, state(0.5, 0.8, 20, 20, Ail.NONE, 0))) > 300);
        check("plates show on its back", differs(whole, BodyBar.paint(COAT, state(1, 1, 20, 20, Ail.NONE, 10))) > 1000);
        check("so does what the food in hand would do", differs(BodyBar.paint(COAT, state(1, 8)), BodyBar.paint(COAT, state(1, 1, 8, 14, Ail.NONE, 0))) > 40);
        Img plain = BodyBar.paint(new BodyBar.Coat(new Paint(0xB9854B, 0xEFE3C2, 0x2A1C14, "solid"), 7), state(1, 20));
        int marked = 0;
        for (String p : CoatPatterns.all()) if (differs(plain, BodyBar.paint(new BodyBar.Coat(new Paint(0xB9854B, 0xEFE3C2, 0x2A1C14, p), 7), state(1, 20))) > 60) marked++;
        check("almost every coat pattern is seen on it: " + marked + " of " + (CoatPatterns.all().size() - 1), marked >= (CoatPatterns.all().size() - 1) - 2);
    }

    private static void ends() throws Exception {
        for (int row = 0; row < 6; row++) for (int i = 0; i < 2; i++) {
            Genome g = RealParts.species(77, row, i);
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art());
            var m = new CreatureRig.Motion(0, 1, 0, 0);
            var mesh = look.mesh(RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, 0, FaceInput.NONE);
            BodyEnds head = BodyEnds.head(g, RealParts.PARTS, mesh);
            check(row + "/" + i + " has a head on its bar, and only its head", !head.boxes().isEmpty() && head.boxes().size() < mesh.boxes().size());
            check(row + "/" + i + " fits over the hotbar", BodyBar.headScale(head) > 0 && Double.isFinite(BodyBar.headScale(head)));
        }
    }

    private static void eats() {
        Meals m = new Meals();
        check("looking is not eating", !m.level(10, Food.MEAT) && m.held(10, Food.PLANT).equals(List.of(Food.PLANT, Food.PLANT, Food.PLANT, Food.PLANT, Food.PLANT)));
        check("what is eaten lies at the head", m.level(14, Food.MEAT) && m.held(14, Food.PLANT).subList(0, 3).equals(List.of(Food.MEAT, Food.MEAT, Food.PLANT)));
        check("hunger is not eating", !m.level(3, Food.ODD) && m.held(3, Food.PLANT).equals(List.of(Food.MEAT, Food.MEAT)));
        check("a right meal feeds in full", Meals.worth(Diet.CARNIVORE, true, 8) == 8);
        check("a wrong one feeds less", Meals.worth(Diet.CARNIVORE, false, 8) < 8 && Meals.worth(Diet.CARNIVORE, false, 8) >= 0);
    }

    private static void dies() throws Exception {
        check("whoever did it comes first", Fate.of("mob", true) == Fate.SLAIN && Fate.of("fall", true) == Fate.SLAIN && Fate.of("explosion", true) == Fate.BLAST);
        check("the land kills in its own ways", Fate.of("fall", false) == Fate.FALL && Fate.of("lava", false) == Fate.LAVA && Fate.of("starve", false) == Fate.STARVED && Fate.of("some_mod", false) == Fate.OTHER && Fate.of(null, false) == Fate.OTHER);
        String lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        for (Fate f : Fate.values()) check(f + " has words", lang.contains("\"primordia.ui.last." + f.id + "\""));
        for (String kind : new String[]{"task", "goal", "challenge"}) {
            check("a " + kind + " has words", lang.contains("\"primordia.ui.hud.entry." + kind + "\""));
            check("a " + kind + " has its scrap", Files.exists(Path.of("src/main/resources/assets/primordia/textures/gui/sprites/tidepool/fine/entry_" + kind + ".png")));
        }
        for (LastScene s : List.of(LastScene.FULL, LastScene.SHORT, LastScene.STILL)) {
            check("nobody waits for the buttons", s.buttons() <= 1);
            check("the hide is whole, then gone", s.left(0) == 0 && s.left(s.gone()) == 1 && s.goes() < s.gone());
            check("the words are all there in the end", s.line(6, 2) == 1 && s.rises(6) == 1);
        }
        check("who has just died sees it short", LastScene.of(Opening.Length.FULL, 20) == LastScene.SHORT && LastScene.of(Opening.Length.FULL, 1e6) == LastScene.FULL);
        check("who wants no staged moments keeps their view", LastScene.of(Opening.Length.OFF, 1e6).moves() == 0);
        for (double t : new double[]{0, 3, 20}) {
            Vec3 o = LastScene.orbit(t, 1, 5);
            check("the view stays as far off, and above", Math.abs(o.length() - 5) < 1e-9 && o.y() > 1);
            double[] look = LastScene.look(o, Vec3.ZERO);
            check("it looks down on the body", look[1] > 0 && look[1] < 60);
        }
        check("the long way round is never taken", Math.abs(LastScene.turn(170, -170, 1) - 190) < 1e-9);
        check("the shell breaks and is gone", LastScene.shell(0) == 0 && LastScene.shell(1.2) == 2 && LastScene.shown(LastScene.HATCHED) < 1e-9);
        check("every state has a name of its own", Arrays.stream(Fate.values()).map(f -> f.id).distinct().count() == Fate.values().length);
    }
}
