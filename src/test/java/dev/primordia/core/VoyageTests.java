package dev.primordia.core;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.VoyageRules;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for Voyage (space-stage-plan.md). Run with {@code ./gradlew voyageTests}. */
public final class VoyageTests {
    private static int passed, failed;

    public static void main(String[] args) {
        voyageIsAnActStage();
        pilotAndToolsNeedYourOwnCivilization();
        padRules();
        hulls();
        shipRecords();
        flight();
        meshes();
        jumps();
        hazards();
        drives();
        edges();
        life();
        System.out.println("Voyage tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void voyageIsAnActStage() {
        var v = Stage.byId(Stage.VOYAGE).orElseThrow();
        check("voyage has shipped", v.playable());
        check("voyage starts by an act (the Launch Pad)", v.entry() == Stage.Entry.ACT);
        check("voyage is last", v.next().isEmpty());
        check("voyage keeps the land systems", StageRules.allows(Stage.VOYAGE, StageRules.Feature.PACK)
                && StageRules.allows(Stage.VOYAGE, StageRules.Feature.LAND_EDITOR));
    }

    static void pilotAndToolsNeedYourOwnCivilization() {
        var pilot = new StageRules.Holdings(Stage.VOYAGE, false, false, true, true, true);
        var noPad = new StageRules.Holdings(Stage.VOYAGE, false, false, true, true, false);
        var friend = new StageRules.Holdings(Stage.TRIBE, false, false, true, false, true);
        var spawnling = new StageRules.Holdings(Stage.VOYAGE, true, false, true, true, true);
        check("a finished leader with a pad flies", StageRules.allows(pilot, StageRules.Feature.VOYAGE_PILOT));
        check("no pad, no helm", !StageRules.allows(noPad, StageRules.Feature.VOYAGE_PILOT));
        check("no pad still has the tools", StageRules.allows(noPad, StageRules.Feature.VOYAGE_TOOLS));
        check("a lower-stage teammate can't fly", !StageRules.allows(friend, StageRules.Feature.VOYAGE_PILOT));
        check("a lower-stage teammate has no tools", !StageRules.allows(friend, StageRules.Feature.VOYAGE_TOOLS));
        check("a Spawnling never flies", !StageRules.allows(spawnling, StageRules.Feature.VOYAGE_PILOT));
        check("the old four-field holdings have no voyage", !StageRules.allows(new StageRules.Holdings(Stage.CIVILIZATION, false, false, true),
                StageRules.Feature.VOYAGE_TOOLS));
        check("a voyage stage id implies civilization done", StageRules.Holdings.of(Stage.VOYAGE).civDone()
                && !StageRules.Holdings.of(Stage.CIVILIZATION).civDone());
    }

    static void padRules() {
        check("needs a town", VoyageRules.padRefusal(false, true, true, false).equals(Optional.of(VoyageRules.PadRefusal.NO_TOWN)));
        check("needs the star", VoyageRules.padRefusal(true, false, true, false).equals(Optional.of(VoyageRules.PadRefusal.NO_STAR)));
        check("needs town land", VoyageRules.padRefusal(true, true, false, false).equals(Optional.of(VoyageRules.PadRefusal.NOT_TOWN_LAND)));
        check("one pad a town", VoyageRules.padRefusal(true, true, true, true).equals(Optional.of(VoyageRules.PadRefusal.HAS_PAD)));
        check("all met", VoyageRules.padRefusal(true, true, true, false).isEmpty());
    }

    static void hulls() {
        check("the Dart is the first ship", Hull.DART.buildable && Hull.DART.seats == 2);
        check("the Ark seats a team", Hull.ARK.seats == 6);
        check("the Hauler carries most", Hull.HAULER.cargo > Hull.ARK.cargo && Hull.ARK.cargo > Hull.DART.cargo);
        check("the Dart is fastest", Hull.DART.speed > Hull.HAULER.speed && Hull.DART.speed > Hull.ARK.speed);
        boolean half = true;
        for (Hull h : Hull.values())
            for (var e : h.cost.entrySet()) if (h.rebuildCost().get(e.getKey()) != (e.getValue() + 1) / 2) half = false;
        check("a rebuild costs half, rounded up", half);
        boolean rows = true;
        for (Hull h : Hull.values()) if (h.cargo % 9 != 0 || h.cargo > 54) rows = false;
        check("cargo is whole chest rows", rows);
        check("ids round trip", Hull.byId("ark").orElseThrow() == Hull.ARK && Hull.byId("bogus").isEmpty());
    }

    static void shipRecords() {
        UUID me = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        var r = ShipRecord.fresh(me, Hull.DART);
        check("a fresh record has no body", r.body() == null && !r.wrecked() && r.generation() == 0);
        var one = r.withBody(a);
        check("a body is generation 1", one.generation() == 1 && one.current(1, a));
        var wreck = one.wreck();
        check("a wreck forgets the body", wreck.wrecked() && wreck.body() == null && !wreck.current(1, a));
        var two = wreck.withBody(b);
        check("remade: a new generation, no longer wrecked", two.generation() == 2 && !two.wrecked() && two.current(2, b));
        check("the old body is stale", !two.current(1, a));
        check("fuel never goes below zero", two.withFuel(-5).fuel() == 0);
    }

    static void flight() {
        double v = VoyageRules.perTick(Hull.DART);
        double[] fwd = VoyageRules.wanted(1, false, 0, 0, v);
        check("forward on the level goes south at yaw 0", near(fwd[2], v) && near(fwd[0], 0) && near(fwd[1], 0));
        double[] dive = VoyageRules.wanted(1, false, 0, 90, v);
        check("looking straight down dives", near(dive[1], -v) && Math.abs(dive[2]) < 1e-9);
        double[] up = VoyageRules.wanted(1, false, 90, -30, v);
        check("yaw 90 heads west and climbs when looking up", up[0] < 0 && up[1] > 0);
        double[] back = VoyageRules.wanted(-1, false, 0, 45, v);
        check("backing off stays level and is slow", near(back[1], 0) && near(back[2], -v * VoyageRules.REVERSE));
        double[] hover = VoyageRules.wanted(0, false, 0, 0, v);
        check("no input hovers", hover[0] == 0 && hover[1] == 0 && hover[2] == 0);
        double[] climb = VoyageRules.wanted(0, true, 0, 0, v);
        check("jump climbs from a hover", climb[1] > 0);
        double[] diveClimb = VoyageRules.wanted(1, true, 0, 60, v);
        check("jump wins over a dive", diveClimb[1] > 0);
        double[] eased = VoyageRules.ease(new double[]{0, 0, 0}, fwd);
        check("speed builds up, not at once", eased[2] > 0 && eased[2] < fwd[2]);
        double[] now = {0, 0, 0};
        for (int i = 0; i < 100; i++) now = VoyageRules.ease(now, fwd);
        check("full speed in about five seconds", now[2] > fwd[2] * 0.99);
        check("the ceiling sits under the top of the world", VoyageRules.ceiling(320) == 312);
        check("the Dart outruns a sprint", Hull.DART.speed > 5.6);
    }

    static void meshes() {
        for (Hull h : Hull.values()) {
            var boxes = ShipMesh.boxes(h);
            check(h.id + " has hull, trim, glass, a Star Core and engine ports",
                    java.util.Arrays.stream(ShipMesh.Mat.values()).allMatch(m -> boxes.stream().anyMatch(b -> b.mat() == m)));
            boolean sane = true;
            for (var b : boxes) if (b.x1() <= b.x0() || b.y1() <= b.y0() || b.z1() <= b.z0() || b.y0() < 0) sane = false;
            check(h.id + "'s boxes have size and stand on the ground", sane);
            boolean symmetric = true;
            for (var b : boxes) if (boxes.stream().noneMatch(o -> o.mat() == b.mat() && o.x0() == -b.x1() && o.x1() == -b.x0()
                    && o.y0() == b.y0() && o.z0() == b.z0())) symmetric = false;
            check(h.id + " is symmetric", symmetric);
            var faces = ShipMesh.faces(h);
            check(h.id + " has six faces a box", faces.size() == boxes.size() * 6);
            boolean inside = true, apart = true;
            int ah = ShipMesh.atlasHeight(h);
            for (var f : faces) if (f.u() < 0 || f.u() + f.w() > ShipMesh.ATLAS_W || f.v() + f.h() > ah) inside = false;
            for (int i = 0; i < faces.size() && apart; i++)
                for (int j = i + 1; j < faces.size(); j++) {
                    var a = faces.get(i);
                    var b = faces.get(j);
                    if (a.u() < b.u() + b.w() && b.u() < a.u() + a.w() && a.v() < b.v() + b.h() && b.v() < a.v() + a.h()) { apart = false; break; }
                }
            check(h.id + "'s faces fit the texture", inside && Integer.bitCount(ah) == 1);
            check(h.id + "'s faces don't overlap on the texture", apart);
            check(h.id + " fits a 256 by 256 texture at most", ah <= 256);
            for (int s = 0; s < h.seats; s++) {
                double[] seat = ShipMesh.seat(h, s);
                check(h.id + " seat " + s + " is on the ship", Math.abs(seat[2]) <= ShipMesh.frame(h).hl() && Math.abs(seat[0]) < ShipMesh.frame(h).hw());
            }
        }
    }

    static Planet planet(int ring, boolean open, String dim, String... hazards) {
        return new Planet("P", ring, 0, dim, open, 0.5, List.of(hazards), List.of(List.of(0, 0)), 1000, "");
    }

    static void jumps() {
        Planet hush = planet(1, true, "primordia:hush", "no_air");
        Planet far = planet(2, true, "primordia:far");
        String home = "minecraft:overworld";
        check("ring 1 costs one fuel", PlanetRules.fuel("hush", hush) == 1);
        check("ring 2 costs two", PlanetRules.fuel("far", far) == 2);
        check("going home is free", PlanetRules.fuel(PlanetRules.HOME, null) == 0);
        check("a ring 1 drive by default", PlanetRules.driveRing(Set.of()) == 1);
        check("a ring 3 drive wins", PlanetRules.driveRing(Set.of("ring2", "ring3")) == 3);
        check("a pilot high enough with fuel jumps",
                PlanetRules.jumpRefusal(true, 210, "hush", hush, home, home, 1, 3).isEmpty());
        check("only the pilot jumps", PlanetRules.jumpRefusal(false, 210, "hush", hush, home, home, 1, 3)
                .equals(Optional.of(PlanetRules.JumpRefusal.NOT_PILOT)));
        check("below the clouds you can't", PlanetRules.jumpRefusal(true, 120, "hush", hush, home, home, 1, 3)
                .equals(Optional.of(PlanetRules.JumpRefusal.TOO_LOW)));
        check("closed planets refuse", PlanetRules.jumpRefusal(true, 210, "x", planet(1, false, ""), home, home, 1, 3)
                .equals(Optional.of(PlanetRules.JumpRefusal.CLOSED)));
        check("a ring 1 drive can't reach ring 2", PlanetRules.jumpRefusal(true, 210, "far", far, home, home, 1, 3)
                .equals(Optional.of(PlanetRules.JumpRefusal.RING_LOCKED)));
        check("a ring 2 drive can", PlanetRules.jumpRefusal(true, 210, "far", far, home, home, 2, 3).isEmpty());
        check("no fuel, no jump", PlanetRules.jumpRefusal(true, 210, "hush", hush, home, home, 1, 0)
                .equals(Optional.of(PlanetRules.JumpRefusal.NO_FUEL)));
        check("home with an empty tank still works",
                PlanetRules.jumpRefusal(true, 210, PlanetRules.HOME, null, "primordia:hush", home, 1, 0).isEmpty());
        check("home from home is refused", PlanetRules.jumpRefusal(true, 210, PlanetRules.HOME, null, home, home, 1, 0)
                .equals(Optional.of(PlanetRules.JumpRefusal.ALREADY_THERE)));
        check("the Kiln can't be jumped to", PlanetRules.jumpRefusal(true, 210, "kiln", planet(0, true, "primordia:kiln"), home, home, 3, 3)
                .equals(Optional.of(PlanetRules.JumpRefusal.RING_LOCKED)));
    }

    static void drives() {
        var planets = java.util.Map.of("a", planet(1, true, "x:a"), "b", planet(1, true, "x:b"), "c", planet(2, true, "x:c"),
                "d", planet(2, true, "x:d"));
        check("one landing opens nothing", PlanetRules.earnedDrive(Set.of(PlanetRules.landedMark("a")), planets).isEmpty());
        check("two ring 1 landings tune a ring 2 drive", PlanetRules.earnedDrive(
                Set.of(PlanetRules.landedMark("a"), PlanetRules.landedMark("b")), planets).equals(Optional.of("ring2")));
        check("a drive already had isn't earned again", PlanetRules.earnedDrive(
                Set.of(PlanetRules.landedMark("a"), PlanetRules.landedMark("b"), "ring2"), planets).isEmpty());
        check("two ring 2 landings tune ring 3", PlanetRules.earnedDrive(
                Set.of("ring2", PlanetRules.landedMark("c"), PlanetRules.landedMark("d")), planets).equals(Optional.of("ring3")));
        check("landing marks aren't drives", PlanetRules.driveRing(Set.of(PlanetRules.landedMark("ring3"))) == 1);
        check("farther first landings pay more", PlanetRules.firstLandingDna(planet(2, true, "x")) > PlanetRules.firstLandingDna(planet(1, true, "x")));
    }

    static void hazards() {
        check("swimmers hold their breath", near(Hazard.NO_AIR.resist(Set.of("primordia:swim"), Set.of()), 0.4));
        check("a worn piece covers its hazard", near(Hazard.NO_AIR.resist(Set.of(), Set.of(Hazard.NO_AIR)), 1));
        check("heatproof covers heat", near(Hazard.HEAT.resist(Set.of("primordia:heatproof"), Set.of()), 1));
        check("night eyes cover the dark", near(Hazard.DARK.resist(Set.of("primordia:night_eyes"), Set.of()), 1));
        check("cover is the worst hazard", near(PlanetRules.cover(List.of(Hazard.HEAT, Hazard.DARK),
                Set.of("primordia:heatproof"), Set.of()), 0));
        check("no hazards, full cover", near(PlanetRules.cover(List.of(), Set.of(), Set.of()), 1));
        double m = 0;
        for (int i = 0; i < 60; i++) m = PlanetRules.expose(m, 0, false);
        check("with no cover the meter fills in a minute", near(m, 1));
        check("full cover keeps it empty", near(PlanetRules.expose(0, 1, false), 0));
        check("shelter drains it", PlanetRules.expose(0.5, 0, true) < 0.5);
        check("the meter never goes past full", near(PlanetRules.expose(1, 0, false), 1));
        check("a full meter hurts every other second", PlanetRules.hurts(1, 4) && !PlanetRules.hurts(1, 5) && !PlanetRules.hurts(0.9, 4));
        check("every hazard has an id", java.util.Arrays.stream(Hazard.values()).allMatch(h -> Hazard.byId(h.id).isPresent()));
    }

    static void edges() {
        Planet p = planet(1, true, "primordia:hush");
        check("inside the edge is fine", !PlanetRules.pastEdge(p, 999, -999));
        check("past the edge is noticed", PlanetRules.pastEdge(p, 1001, 0));
        double[] push = PlanetRules.turnBack(p, 1200, -1200);
        check("the edge turns you back toward the centre", push[0] < 0 && push[1] > 0);
        check("a planet with no edge never pushes", !PlanetRules.pastEdge(new Planet("E", 1, 0, "minecraft:the_end", true, 1, List.of(), List.of(), 0, ""), 1e6, 0));
    }

    /** Step 3: the Survey Lens, the planet's apex and its Waymark. */
    static void life() {
        List<String> species = List.of("a", "b", "c");
        Set<String> two = Set.of(SurveyRules.LANDED, SurveyRules.SPECIES + "a", SurveyRules.SPECIES + "c", SurveyRules.SPECIES + "elsewhere");
        check("only the planet's own species count", SurveyRules.surveyed(two, species) == 2);
        check("the apex charges until every species is surveyed", !SurveyRules.mayCalm(two, species));
        check("then it watches", SurveyRules.mayCalm(Set.of(SurveyRules.SPECIES + "a", SurveyRules.SPECIES + "b", SurveyRules.SPECIES + "c"), species));
        check("every first pays but the landing, which the jump pays", SurveyRules.dna(SurveyRules.LANDED) == 0 && SurveyRules.dna(SurveyRules.SPECIES + "a") == SurveyRules.SPECIES_DNA
                && SurveyRules.dna(SurveyRules.APEX) > SurveyRules.dna(SurveyRules.APEX_SEEN) && SurveyRules.dna(SurveyRules.WAYMARK) > 0);
        check("how the apex was dealt with is a note, not a second reward", SurveyRules.dna(SurveyRules.APEX_CALMED) == 0);
        check("a passenger can't take a mark", SurveyRules.waymarkRefusal(false, Set.of(SurveyRules.APEX)).equals(Optional.of(SurveyRules.WaymarkRefusal.NO_TOOLS)));
        check("the apex guards the Waymark", SurveyRules.waymarkRefusal(true, two).equals(Optional.of(SurveyRules.WaymarkRefusal.APEX_GUARDS)));
        check("dealt with, the mark is yours", SurveyRules.waymarkRefusal(true, Set.of(SurveyRules.APEX)).isEmpty());
        check("a mark is taken once", SurveyRules.waymarkRefusal(true, Set.of(SurveyRules.APEX, SurveyRules.WAYMARK)).equals(Optional.of(SurveyRules.WaymarkRefusal.TAKEN)));
        check("five Waymarks open the last jump", !SurveyRules.kilnOpen(4) && SurveyRules.kilnOpen(5));
        check("north is -z", SurveyRules.compass(0, -10).equals("north") && SurveyRules.compass(10, 0).equals("east")
                && SurveyRules.compass(10, 10).equals("south_east") && SurveyRules.compass(-10, -10).equals("north_west"));
        check("a sealed body keeps its own air", near(Hazard.NO_AIR.resist(Set.of("primordia:sealed"), Set.of()), 1));

        Planet hush = new Planet("Hush", 1, 0, "primordia:hush", true, 0.4, List.of("no_air"), List.of(), 0, "",
                new Planet.Life("Lithic", "primordia:hush_plains", "primordia:is_hush", "primordia:apex/hush.json", List.of(150, -110)));
        check("sound doesn't carry without air", hush.silent() && !planet(1, true, "x:y").silent() && planet(1, true, "x:y").life().isNone());
        var page = SurveyRules.page("primordia:hush", hush, List.of(new String[]{"a", "Moth"}, new String[]{"b", "Rook"}), two, 0.4);
        check("the page lists landing, each species, all of them, the apex twice and the Waymark", page.lines().size() == 7 && page.done() == 2);
        check("an unsurveyed species keeps its name", page.lines().get(1).arg().equals("Moth") && page.lines().get(2).arg().isEmpty()
                && page.lines().get(2).key().equals("species_unknown"));
        check("the page says how well your body covers the planet", page.cover() == 40 && page.family().equals("Lithic"));
        var done = SurveyRules.page("primordia:hush", hush, List.of(), Set.of(SurveyRules.APEX, SurveyRules.APEX_CALMED), 1);
        check("a calmed apex reads as calmed", done.lines().stream().anyMatch(l -> l.key().equals("apex_calmed") && l.done()));
        check("a planet with no life has only its landing", SurveyRules.page("p", planet(1, true, "x:y"), List.of(), Set.of(), 1).lines().size() == 1);

        var taste = new dev.primordia.core.social.Taste(List.of(dev.primordia.core.social.Display.CALL, dev.primordia.core.social.Display.DANCE),
                dev.primordia.core.social.Display.GLOW, 3, "minecraft:apple").lightOnly();
        boolean onlyGlow = true;
        var rng = new java.util.Random(7);
        for (int i = 0; i < 200; i++) {
            var w = taste.nextWish(rng, true);
            onlyGlow &= w.display().isPresent() && w.display().get() == dev.primordia.core.social.Display.GLOW;
        }
        check("where sound doesn't carry, a creature only asks for Glow", onlyGlow && taste.likes(dev.primordia.core.social.Display.GLOW));
        check("an Abyssal hide takes the deep, a Mammoth pelt the cold", near(Hazard.PRESSURE.resist(Set.of("primordia:deep_body"), Set.of()), 1)
                && near(Hazard.COLD.resist(Set.of("primordia:insulated"), Set.of()), 1) && Hazard.COLD.resist(Set.of("primordia:swim"), Set.of()) < 1);
        var dance = taste.only(dev.primordia.core.social.Display.DANCE);
        var call = taste.only(dev.primordia.core.social.Display.CALL);
        check("an apex answers its world's voice alone", dance.likes(dev.primordia.core.social.Display.DANCE) && !dance.likes(dev.primordia.core.social.Display.GLOW)
                && call.likes(dev.primordia.core.social.Display.CALL) && !call.likes(dev.primordia.core.social.Display.FLARE)
                && call.nextWish(rng, true).display().orElse(null) == dev.primordia.core.social.Display.CALL);
        for (var c : List.of(dev.primordia.core.wild.Climate.SELKE, dev.primordia.core.wild.Climate.SCALD, dev.primordia.core.wild.Climate.BRUMAL))
            check(c + " keeps its own coat and plans", c.isAlien() && !c.plans().isEmpty());
        check("the Hush climate keeps its own coat and plans", dev.primordia.core.wild.Climate.HUSH.isAlien() && !dev.primordia.core.wild.Climate.HUSH.plans().isEmpty()
                && !dev.primordia.core.wild.Climate.SOUL_SAND.isAlien());
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            return;
        }
        failed++;
        System.out.println("FAIL: " + name);
    }
}
