package dev.primordia.core;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.TestPen;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.diorama.Backdrop;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.Diorama;
import dev.primordia.core.diorama.GroundShadow;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.diorama.Stage;
import dev.primordia.core.diorama.StageLight;
import dev.primordia.core.editor.BodyReading;
import dev.primordia.core.part.PartCategories;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.Stats;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static dev.primordia.core.CoreTests.check;

/** The creature editor's country, light and shadow, its shelf's groups, and the sentences about how a body plays. */
final class EditorStageTests {
    private EditorStageTests() {}

    static void run(Collection<PartDefinition> parts) {
        countryStandsRound();
        lightHasThreeLamps();
        shadowFallsAwayFromTheSun();
        nothingHidesTheCreature();
        penHasARealFloor();
        groupsHoldEveryPart(parts);
        sentencesFollowTheRules();
        boxesTurnWithTheBody();
    }

    private static void countryStandsRound() {
        Set<String> skies = new HashSet<>();
        for (Setting s : Setting.values()) {
            Diorama d = Diorama.of(s, "", 8, 5);
            check(s + ": the ground is laid and its middle is firm", !d.ground().isEmpty() && d.firm(0, 0) && d.firm(-1, -1) && d.firm(1, 1));
            for (Diorama.Prop p : d.props()) check(s + ": nothing grows through the creature", p.tall() < 2 || Math.hypot(p.x(), p.z()) > 2);
            for (int[] w : d.pool()) check(s + ": a pool isn't ground to throw a shadow on", !d.firm(w[0], w[1]));
            Diorama again = Diorama.of(s, "", 8, 5);
            check(s + ": the same place looks the same each time", again.props().size() == d.props().size() && again.ground().size() == d.ground().size());
            for (Daylight h : Daylight.values()) {
                var sky = Backdrop.sky(s, h);
                var land = Backdrop.land(s, h);
                check(s + ": a painted sky and skyline", sky.w() == Backdrop.SKY_W && sky.h() == Backdrop.SKY_H && land.w() == Backdrop.LAND_W && land.h() == Backdrop.LAND_H);
                if (h == Daylight.DAY) skies.add(sky.get(10, 60) + " " + land.get(200, 80));
            }
        }
        check("the settings don't all look alike", skies.size() > 8);
        check("a planet's ground is the block underfoot", Diorama.of(Setting.PLAINS, "primordia:moss", 8, 5).ground().stream().anyMatch(f -> f.block().id().equals("primordia:moss")));
        check("a bigger creature gets more room, within limits", Stage.radius(1) >= 5 && Stage.radius(4) > Stage.radius(1) && Stage.radius(50) <= 14);
    }

    private static int bright(int argb) { return (argb >> 16 & 255) + (argb >> 8 & 255) + (argb & 255); }

    private static void lightHasThreeLamps() {
        Vec3 at = new Vec3(0, 1, 0), dark = new Vec3(0.3, -0.9, -0.3).normalize();
        for (Setting s : Setting.values()) for (Daylight h : Daylight.values()) {
            StageLight l = StageLight.of(s, h);
            check(s + " " + h + ": the lamp side is brighter than the far side", bright(l.body(StageLight.KEY, at, List.of())) > bright(l.body(dark, at, List.of())));
            check(s + " " + h + ": the far side can still be seen", bright(l.body(dark, at, List.of())) > 60);
            int lit = l.body(dark, at, List.of(new StageLight.Glow(new Vec3(0.2, 0.6, -0.2), 1, 1, 0.4)));
            check(s + " " + h + ": a glowing part never darkens what is by it", bright(lit) >= bright(l.body(dark, at, List.of())));
        }
        StageLight day = StageLight.of(Setting.PLAINS, Daylight.DAY), night = StageLight.of(Setting.PLAINS, Daylight.NIGHT);
        check("night is darker than day, and glows count for more", bright(night.body(StageLight.KEY, at, List.of())) < bright(day.body(StageLight.KEY, at, List.of())) && night.glow() > day.glow());
    }

    private static OrientedBox box(double x, double y, double z, double h) {
        return new OrientedBox(new Vec3(x, y, z), new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), h, h, h, OrientedBox.Paint.WHITE);
    }

    private static void shadowFallsAwayFromTheSun() {
        GroundShadow s = new GroundShadow(6);
        s.cast(List.of(box(0, 1, 0, 0.5)), new Vec3(-1, 1, 0).normalize());
        check("a box throws its shadow away from the sun", s.at(1.0, 0.0) > 0.5 && s.at(-1.5, 0.0) == 0 && s.at(5.0, 5.0) == 0);
        s.cast(List.of(), new Vec3(-1, 1, 0).normalize());
        check("each cast starts clean", s.at(1.0, 0.0) == 0);
        s.cast(List.of(box(500, 1, 500, 0.5)), new Vec3(-1, 1, 0).normalize());
        check("a box far off the ground's edge is no trouble", s.at(0.0, 0.0) == 0);
    }

    private static void nothingHidesTheCreature() {
        check("a tree between you and the creature sinks away", Diorama.shown(6, 0, 6, 18, 1) < 0.2);
        check("a tree behind it stands", Diorama.shown(-6, 0, 6, 18, 1) == 1);
        check("a tree well to the side stands", Diorama.shown(3, 12, 6, 18, 1) == 1);
    }

    private static void penHasARealFloor() {
        TestPen pen = new TestPen();
        java.util.function.DoubleBinaryOperator rock = (x, z) -> z > 2 && z < 3 ? 1 : 0;
        for (int i = 0; i < 40; i++) pen.update(0.05, 1, 0, false, 0.1, 1.2, 2, rock);
        check("a block in the way stops a walk", pen.z < 2 && pen.y == 0);
        for (int i = 0; i < 30; i++) pen.update(0.05, 1, 0, i == 0, 0.1, 1.2, 2, rock);
        check("a jump goes over it", pen.z > 3);
        pen = new TestPen();
        for (int i = 0; i < 40; i++) pen.update(0.05, 1, 0, false, 0.1, 1.2, 2, (x, z) -> z > 1 ? -1 : 0);
        check("walking into a pool goes down to its bed", pen.z > 2 && pen.y == -1 && !pen.airborne());
        for (Setting s : Setting.values()) {
            Diorama d = Diorama.of(s, "", 11, 5);
            check(s + ": it stands on the ground in the middle", d.floor(0, 0) == 0);
            for (int[] w : d.pool()) check(s + ": the pool has a bed", d.floor(w[0] + 0.5, w[1] + 0.5) == -1);
            for (Diorama.Prop p : d.props()) for (Diorama.Block b : p.blocks()) if (b.y() == 0 && Diorama.full(b.id())) check(s + ": a rock or a trunk is solid", d.floor(b.x() + 0.5, b.z() + 0.5) >= 1);
        }
    }

    private static void groupsHoldEveryPart(Collection<PartDefinition> parts) {
        int in = 0;
        for (PartCategories.Group g : PartCategories.Group.values()) {
            check(g + " has something on the shelf", !PartCategories.in(parts, g).isEmpty());
            in += PartCategories.in(parts, g).size();
        }
        check("every part is in one group", in == parts.size());
        for (PartCategories.Category c : PartCategories.Category.values())
            check(c + " belongs to a group", c == PartCategories.Category.ALL || PartCategories.Group.of(c) != null);
        PartDefinition able = parts.stream().filter(d -> !d.abilities().isEmpty()).findFirst().orElseThrow();
        String ability = able.abilities().iterator().next();
        check("the search finds parts by what they let you do", PartCategories.search(parts, ability, s -> s).contains(able));
        check("and finds each only once", new HashSet<>(PartCategories.search(parts, "a", s -> s)).size() == PartCategories.search(parts, "a", s -> s).size());
    }

    private static void sentencesFollowTheRules() {
        BodyFit fit = new BodyFit(1.8, 0.6, 1.6, 1, 0.5, 1, 0);
        BodyReading r = BodyReading.player(new Stats(20, 0.22, 1, 0, 16, 0.42), fit, 0);
        check("ten hearts live through six zombie hits, as in the game", r.survives() == 6);
        check("bare hands take 22 hits: a zombie's armour blunts each", r.kills() == CombatRules.hitsToKill(1, 20, 2) && r.kills() >= 20);
        check("the plain body walks as a player does", Math.abs(r.runs() - 4.317) < 0.01);
        check("a plain jump clears a block and a quarter", Math.abs(r.jumps() - 1.25) < 0.02);
        BodyReading grown = BodyReading.player(new Stats(20, 0.22, 1, 0, 16, 0.42), fit, 4);
        check("health from levels counts", grown.survives() > r.survives());
        BodyReading strong = BodyReading.player(new Stats(20, 0.22, 9, 8, 16, 0.42), fit, 0);
        check("attack and armour show as hits", strong.kills() < r.kills() && strong.survives() > r.survives());
        check("a body too fast is held to the limit the game holds it to", BodyReading.player(new Stats(20, 9, 1, 0, 16, 0.42), fit, 0).runs() < 7);
        check("a harmless companion never kills", BodyReading.companion(new Stats(10, 0.2, 0, 0, 16, 0.42)).kills() == Integer.MAX_VALUE);
    }

    private static void boxesTurnWithTheBody() {
        OrientedBox b = box(0, 1, 1, 0.25).turned(Math.PI / 2, 0.5);
        check("a box ahead is at the side after a quarter turn, and raised", b.center().distanceTo(new Vec3(1, 1.5, 0)) < 1e-9 && Math.abs(b.az().x() - 1) < 1e-9);
    }
}
