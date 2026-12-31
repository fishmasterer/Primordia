package dev.primordia.core;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.voyage.CrewRules;
import dev.primordia.core.voyage.HomeStar;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.FriendlyTools;
import dev.primordia.core.voyage.SpeciesMaking;
import dev.primordia.core.voyage.ToolBadges;
import dev.primordia.core.voyage.Sanctuary;
import dev.primordia.core.voyage.SpecimenRules;
import dev.primordia.core.voyage.Temperament;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.voyage.ColonyAdvice;
import dev.primordia.core.voyage.ColonyIncome;
import dev.primordia.core.voyage.ColonyMood;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.HazardSense;
import dev.primordia.core.voyage.Meal;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.TerraLook;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.voyage.Marks;
import dev.primordia.core.voyage.SideEffect;
import dev.primordia.core.voyage.WaterRules;
import dev.primordia.core.voyage.Threats;
import dev.primordia.core.voyage.Vents;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.PlanetTint;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.core.voyage.VoyageRules;
import dev.primordia.core.voyage.VoidRules;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for Voyage (space-stage-plan.md). Run with {@code ./gradlew voyageTests}. */
public final class VoyageTests {
    private static int passed, failed;

    /** Spore's opening story jobs: their order, what a step takes, and when a ship may warp. */
    static void firstFlights() {
        var first = dev.primordia.core.voyage.FirstFlights.State.FIRST;
        var steps = dev.primordia.core.voyage.FirstFlights.Step.values();
        check("flight school begins with its seven marks", first.on(steps[0]) && steps[0].need == 7 && dev.primordia.core.voyage.FirstFlights.goal(first, "", 1).orElseThrow().need() == 7);
        check("a step ends with the last of it, and not before", first.counted(6).on(steps[0]) && first.counted(6).done() == 6 && first.counted(6).counted(1).on(steps[1]) && first.counted(9).done() == 0);
        var s = first.withStar(12);
        int n = 0, drive = -1;
        boolean lines = true;
        while (s.at().isPresent() && n < 50) {
            if (!s.grounded() && drive < 0) drive = n;
            var g = dev.primordia.core.voyage.FirstFlights.goal(s, "Vela", 2).orElseThrow();
            lines &= !g.text().isBlank() && g.need() == s.at().get().need;
            s = s.withPlace("a|1|2").counted(s.at().get().need);
            lines &= s.place().isEmpty() && s.star() == 12;
            n++;
        }
        check("every step has its line, and its place is its own", lines && n == steps.length);
        check("the drive comes with the wreck", drive == dev.primordia.core.voyage.FirstFlights.Step.RUINS.ordinal());
        check("after the last there is nothing more", s.counted(1).equals(s) && dev.primordia.core.voyage.FirstFlights.goal(s, "", 1).isEmpty() && !s.grounded());
        boolean apart = true;
        for (int i = 0; i < 7; i++) {
            double[] a = dev.primordia.core.voyage.FirstFlights.mark(i), b = dev.primordia.core.voyage.FirstFlights.mark((i + 1) % 7);
            apart &= Math.hypot(a[0] - b[0], a[2] - b[2]) > 4 * dev.primordia.core.voyage.FirstFlights.MARK_REACH && a[1] >= 30;
        }
        check("the marks are apart and over the roofs", apart);
    }

    public static void main(String[] args) {
        firstFlights();
        bestPost();
        voyageIsAnActStage();
        pilotAndToolsNeedYourOwnCivilization();
        padRules();
        hulls();
        shipRecords();
        flight();
        jumps();
        hazards();
        hazardSense();
        drives();
        edges();
        voids();
        life();
        shipDesigns();
        shipParts();
        colonies();
        homeStar();
        climate();
        marks();
        sculpting();
        colouring();
        sanctuary();
        foodWeb();
        depots();
        goodsFromHome();
        colonyPlots();
        vents();
        threats();
        sickness();
        spice();
        loadTemperaments();
        spacePays();
        empires();
        empirePolitics();
        shipPaint();
        energy();
        belt();
        specimens();
        generatedPlanets();
        System.out.println("Voyage tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void bestPost() {
        var pepper = dev.primordia.core.voyage.Spice.EMBERPEPPER;
        var salt = dev.primordia.core.voyage.Spice.MOONSALT;
        var known = java.util.List.of(new dev.primordia.core.voyage.BestPost.Price("a", salt, 210), new dev.primordia.core.voyage.BestPost.Price("a", pepper, 300),
                new dev.primordia.core.voyage.BestPost.Price("b", pepper, 340), new dev.primordia.core.voyage.BestPost.Price("c", pepper, 340));
        var one = dev.primordia.core.voyage.BestPost.of(java.util.Map.of(pepper, 2), known).orElseThrow();
        check("the post that pays best for one spice, the first of two that pay the same", one.post().equals("b") && one.pays() == 340 && one.worth() == 680);
        var both = dev.primordia.core.voyage.BestPost.of(java.util.Map.of(pepper, 2, salt, 1), known).orElseThrow();
        check("the whole hold counts, and the spice that earns most is named", both.post().equals("a") && both.spice() == pepper && both.pays() == 300 && both.worth() == 810);
        check("no post without a lot, or where nobody pays", dev.primordia.core.voyage.BestPost.of(java.util.Map.of(pepper, 0), known).isEmpty()
                && dev.primordia.core.voyage.BestPost.of(java.util.Map.of(pepper, 1), java.util.List.of(new dev.primordia.core.voyage.BestPost.Price("a", pepper, 0))).isEmpty());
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
        check("the Dart seats two", Hull.DART.seats == 2);
        check("the Ark seats a team", Hull.ARK.seats == 6);
        check("the Hauler carries most", Hull.HAULER.cargo > Hull.ARK.cargo && Hull.ARK.cargo > Hull.DART.cargo);
        check("the Dart is fastest", Hull.DART.speed > Hull.HAULER.speed && Hull.DART.speed > Hull.ARK.speed);
        boolean rows = true;
        for (Hull h : Hull.values()) if (h.cargo % 9 != 0 || h.cargo > 54) rows = false;
        check("cargo is whole chest rows", rows);
        check("ids round trip", Hull.byId("ark").orElseThrow() == Hull.ARK && Hull.byId("bogus").isEmpty());
    }

    static void shipRecords() {
        UUID me = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        var r = ShipRecord.fresh(me, Hull.DART);
        check("a fresh record has no body", r.body() == null && !r.crippled() && r.towed() == -1 && r.generation() == 0);
        var one = r.withBody(a);
        check("a body is generation 1", one.generation() == 1 && one.current(1, a));
        var beaten = one.withCrippled(true);
        check("a crippled ship keeps its body", beaten.crippled() && beaten.current(1, a));
        var two = beaten.withTowed(7).withBody(b);
        check("another body: a new generation, as crippled as the last", two.generation() == 2 && two.crippled() && two.towed() == 7 && two.current(2, b));
        check("a quarter of the hull is enough to fight", ShipRules.stillCrippled(0.24) && !ShipRules.stillCrippled(0.25));
        var flown = CrewRules.Flown.NONE;
        check("nobody is crew who never flew along", !flown.crew(0) && !flown.crew(1_000_000));
        for (int i = 0; i < 11; i++) flown = flown.and(5, 100 + 5 * i);
        check("under a minute together isn't enough", !flown.crew(150));
        flown = flown.and(5, 155);
        check("a minute together is, for ten minutes", flown.crew(155) && flown.crew(755) && !flown.crew(756));
        check("a long time apart starts it again", flown.and(5, 756).seconds() == 5 && flown.and(5, 700).seconds() == 65);
        check("a patched ship is fit and no more", !ShipRules.stillCrippled(CrewRules.patched(0.01)) && CrewRules.patched(0.01) == ShipRules.FIT);
        for (var j : List.of(new EmpireJob(EmpireJob.Kind.ARMADA, "3", 2, CrewRules.ARMADA_PAY, 8), new EmpireJob(EmpireJob.Kind.SWEEP, "3|4|5", 3, CrewRules.SWEEP_PAY, 7),
                new EmpireJob(EmpireJob.Kind.SWEEP, "3|4|5", 3, 1, 7)))
            check("a job for two ships pays its parts and no more: " + j.kind(), j.kind().crew() && CrewRules.part(j) * j.need() + CrewRules.last(j) == j.pay() && CrewRules.last(j) > 0);
        check("the second wave is the larger, and more ships meet more in all", CrewRules.wave(0, 2) < CrewRules.wave(1, 2)
                && CrewRules.wave(1, 4) * 4 > CrewRules.wave(1, 2) * 2);
        check("patched once in ten minutes", CrewRules.mayPatch(-1, 0) && !CrewRules.mayPatch(100, 699) && CrewRules.mayPatch(100, 700));
        check("one tow a day, for a crippled ship", ShipRules.mayTow(true, -1, 0) && ShipRules.mayTow(true, 3, 4) && !ShipRules.mayTow(true, 4, 4) && !ShipRules.mayTow(false, -1, 4));
        check("the old body is stale", !two.current(1, a));
        check("fuel never goes below zero", two.withFuel(-5).fuel() == 0);
    }

    static void flight() {
        check("the ceiling sits under the top of the world", VoyageRules.ceiling(320) == 312);
        check("the Dart outruns a sprint", Hull.DART.speed > 5.6);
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
        check("the Kiln can't be jumped to with a level 3 drive", PlanetRules.jumpRefusal(true, 210, "kiln", planet(0, true, "primordia:kiln"), home, home, 3, 3)
                .equals(Optional.of(PlanetRules.JumpRefusal.KILN_SHUT)));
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
        check("nothing eaten changes nothing", near(Meal.pace(List.of(), List.of(Hazard.COLD), Set.of(), Set.of()), 1) && near(Meal.pace(Meal.STEW, List.of(), Set.of(), Set.of()), 1));
        for (Hazard h : Hazard.values()) {
            check("a meal halves its hazard", near(Meal.pace(Meal.against(h), List.of(h), Set.of(), Set.of()), 0.5) && near(Meal.pace(Meal.against(h), List.of(h), Set.of("primordia:swim"), Set.of()), 0.5));
            for (Meal m : Meal.values()) if (m.hazard != h) check("and no other", near(Meal.pace(m, List.of(h), Set.of(), Set.of()), 1));
        }
        check("two meals do both", near(Meal.pace(List.of(Meal.STEW, Meal.PIE), List.of(Hazard.COLD, Hazard.DARK), Set.of(), Set.of()), 0.5));
        for (Meal m : Meal.values()) for (Meal.Need n : m.needs) check("a pot takes half, and never nothing", n.count(false) == n.count() && n.count(true) >= 1 && n.count(true) * 2 - n.count() <= 1 && n.count(true) <= n.count());
        check("with two hazards it does its share", near(Meal.pace(Meal.STEW, List.of(Hazard.COLD, Hazard.DARK), Set.of(), Set.of()), 0.75)
                && near(Meal.pace(Meal.STEW, List.of(Hazard.COLD, Hazard.DARK), Set.of("primordia:night_eyes"), Set.of()), 0.5));
        check("a worn piece covers its hazard", near(Hazard.NO_AIR.resist(Set.of(), Set.of(Hazard.NO_AIR)), 1));
        check("heatproof covers heat", near(Hazard.HEAT.resist(Set.of("primordia:heatproof"), Set.of()), 1));
        check("night eyes cover the dark", near(Hazard.DARK.resist(Set.of("primordia:night_eyes"), Set.of()), 1));
        check("cover is the worst hazard", near(PlanetRules.cover(List.of(Hazard.HEAT, Hazard.DARK),
                Set.of("primordia:heatproof"), Set.of()), 0));
        check("no hazards, full cover", near(PlanetRules.cover(List.of(), Set.of(), Set.of()), 1));
        double m = 0;
        for (int i = 0; i < 120; i++) m = PlanetRules.expose(m, 0, false);
        check("with no cover the meter fills in two minutes", near(m, 1));
        check("a cave eases it, more slowly than a ship", PlanetRules.expose(0.5, 0, PlanetRules.Shelter.ENCLOSED, 2) < 0.5
                && PlanetRules.expose(0.5, 0, PlanetRules.Shelter.ENCLOSED, 1) > PlanetRules.expose(0.5, 0, PlanetRules.Shelter.FULL, 1));
        check("full cover keeps it empty", near(PlanetRules.expose(0, 1, false), 0));
        check("shelter drains it", PlanetRules.expose(0.5, 0, true) < 0.5);
        check("the meter never goes past full", near(PlanetRules.expose(1, 0, false), 1));
        check("a full meter hurts every other second", PlanetRules.hurts(1, 4) && !PlanetRules.hurts(1, 5) && !PlanetRules.hurts(0.9, 4));
        check("every hazard has an id", java.util.Arrays.stream(Hazard.values()).allMatch(h -> Hazard.byId(h.id).isPresent()));
    }

    /** What the HUD makes of the meter, and that every hazard has its words and pictures. */
    static void hazardSense() {
        check("an empty meter leaves every mark whole", HazardSense.mark(0, 0) == HazardSense.Mark.WHOLE && HazardSense.mark(0, 9) == HazardSense.Mark.WHOLE);
        check("a full one leaves none", HazardSense.mark(1, 0) == HazardSense.Mark.SPENT);
        check("a mark fails before it goes", HazardSense.mark(0.02, 9) == HazardSense.Mark.WHOLE && HazardSense.mark(0.07, 9) == HazardSense.Mark.GOING
                && HazardSense.mark(0.1, 9) == HazardSense.Mark.SPENT && HazardSense.mark(0.1, 8) == HazardSense.Mark.WHOLE);
        check("filling starts, then fails, then is gone", HazardSense.feel(null, 0, 0.02) == HazardSense.Feel.STARTED
                && HazardSense.feel(HazardSense.Feel.STARTED, 0.49, 0.5) == HazardSense.Feel.FAILING && HazardSense.feel(HazardSense.Feel.FAILING, 0.99, 1) == HazardSense.Feel.GONE);
        check("shelter eases it until it is over", HazardSense.feel(HazardSense.Feel.GONE, 1, 0.8) == HazardSense.Feel.EASING && HazardSense.feel(HazardSense.Feel.EASING, 0.1, 0) == null);
        check("a still meter keeps its word", HazardSense.feel(HazardSense.Feel.EASING, 0.4, 0.4) == HazardSense.Feel.EASING);
        check("the seconds left are the meter's own", HazardSense.secondsLeft(29 / 60.0, 0.5) == 30 && HazardSense.secondsLeft(0.5, 0.4) == -1 && HazardSense.secondsLeft(1, 1) == -1);
        check("the edge waits, then only grows", HazardSense.edge(0.2) == 0 && HazardSense.edge(0.5) > 0 && HazardSense.edge(1) > HazardSense.edge(0.8) && HazardSense.edge(1) < 1);
        String lang = "";
        try { lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json")); }
        catch (java.io.IOException e) { check("lang file readable", false); }
        var art = java.nio.file.Path.of("src/main/resources/assets/primordia/textures");
        for (Hazard h : Hazard.values()) {
            boolean words = lang.contains("\"primordia.msg.voyage.hazard.half." + h.id + "\""), pictures = java.nio.file.Files.exists(art.resolve("misc/hazard_" + h.id + ".png"));
            for (var f : HazardSense.Feel.values()) words &= lang.contains("\"primordia.ui.voyage.hazard." + h.id + "." + f.id + "\"");
            for (var k : HazardSense.Mark.values()) pictures &= java.nio.file.Files.exists(art.resolve("gui/sprites/tidepool/icon_hazard_" + h.id + k.suffix + ".png"));
            check(h.id + " has its words", words);
            check(h.id + " has its pictures", pictures);
        }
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
        Planet kiln = new Planet("The Kiln", 0, 0, "primordia:kiln", true, 1, List.of("no_air", "heat", "cold", "dark"), List.of(List.of(0, 0)), 300, "",
                new Planet.Life("", "primordia:kiln_forge", "", "primordia:apex/kiln.json", List.of(0, -36)));
        check("the Kiln needs a level 4 drive, and no marks", PlanetRules.jumpRefusal(true, 210, "kiln", kiln, "minecraft:overworld", "minecraft:overworld", 3, 9)
                .equals(Optional.of(PlanetRules.JumpRefusal.KILN_SHUT))
                && PlanetRules.jumpRefusal(true, 210, "kiln", kiln, "minecraft:overworld", "minecraft:overworld", 4, 3).isEmpty()
                && PlanetRules.jumpRefusal(true, 210, "kiln", kiln, "minecraft:overworld", "minecraft:overworld", 4, 0).equals(Optional.of(PlanetRules.JumpRefusal.NO_FUEL)));
        check("a ship already beside it goes down with any drive", PlanetRules.jumpRefusal(true, 210, "kiln", kiln, "minecraft:overworld", "minecraft:overworld", 2, 0, 0).isEmpty());
        driveLicences();
        posts();
        hauling();
        gloamRaids();
        check("every voice carries in the Kiln, airless as it is", !kiln.silent() && kiln.hazards().contains("no_air"));
        var kilnPage = SurveyRules.page("primordia:kiln", kiln, List.of(), Set.of(SurveyRules.LANDED, SurveyRules.APEX, SurveyRules.APEX_CALMED), 1);
        check("the Kiln's page reads landing, Keeper seen, Keeper and rekindling", kilnPage.lines().size() == 4
                && kilnPage.lines().get(1).key().equals("keeper_seen") && kilnPage.lines().get(2).key().equals("keeper_calmed")
                && kilnPage.lines().get(3).key().equals("rekindle") && !kilnPage.lines().get(3).done());
        var keeper = new dev.primordia.core.social.Taste(List.of(dev.primordia.core.social.Display.CALL), dev.primordia.core.social.Display.GLOW, 3, "minecraft:apple").every();
        java.util.Set<dev.primordia.core.social.Display> asked = new java.util.HashSet<>();
        var keeperRng = new java.util.Random(11);
        for (int i = 0; i < 300; i++) keeper.nextWish(keeperRng, true).display().ifPresent(asked::add);
        check("the Keeper likes and asks for all four displays", asked.size() == 4 && java.util.Arrays.stream(dev.primordia.core.social.Display.values()).allMatch(keeper::likes));
        check("a Starseed answers only a Kindler with a land body by water",
                dev.primordia.core.tidepool.NewGeneration.starseedBlocked(true, true, false, true, true).equals(dev.primordia.core.tidepool.NewGeneration.NOT_KINDLER)
                && dev.primordia.core.tidepool.NewGeneration.starseedBlocked(true, true, true, false, true).equals(dev.primordia.core.tidepool.NewGeneration.STARSEED_BODY)
                && dev.primordia.core.tidepool.NewGeneration.starseedBlocked(true, true, true, true, false).equals(dev.primordia.core.tidepool.NewGeneration.NO_WATER)
                && dev.primordia.core.tidepool.NewGeneration.starseedBlocked(true, true, true, true, true).isEmpty());
        Planet dead = new Planet("Fallow", 3, 0, "primordia:fallow", true, 1, List.of("no_air"), List.of(), 0, "",
                new Planet.Life("", "primordia:fallow_waste", "", "", List.of(140, -130)));
        check("a dead world has a Waymark and no apex", dead.life().hasWaymark() && !dead.life().hasApex() && kiln.life().hasApex());
        check("its Waymark is dark until the land is Living", SurveyRules.waymarkRefusal(true, Set.of(), false).equals(Optional.of(SurveyRules.WaymarkRefusal.LAND_DEAD))
                && SurveyRules.waymarkRefusal(true, Set.of(SurveyRules.LIVING), false).isEmpty()
                && SurveyRules.waymarkRefusal(true, Set.of(SurveyRules.APEX), false).equals(Optional.of(SurveyRules.WaymarkRefusal.LAND_DEAD))
                && SurveyRules.dna(SurveyRules.LIVING) == SurveyRules.APEX_DNA);
        var deadPage = SurveyRules.page("primordia:fallow", dead, List.of(), Set.of(SurveyRules.LIVING), 1);
        check("a dead world's page reads landing, Living and the Waymark", deadPage.lines().size() == 3 && deadPage.lines().get(1).key().equals("living")
                && deadPage.lines().get(1).done() && deadPage.lines().get(2).key().equals("waymark"));
        var plain = new dev.primordia.core.social.Taste(List.of(dev.primordia.core.social.Display.CALL, dev.primordia.core.social.Display.DANCE), dev.primordia.core.social.Display.GLOW, 3, "minecraft:apple");
        var pair = plain.only(List.of(dev.primordia.core.social.Display.GLOW, dev.primordia.core.social.Display.FLARE));
        java.util.Set<dev.primordia.core.social.Display> pairAsked = new java.util.HashSet<>();
        for (int i = 0; i < 200; i++) pair.nextWish(keeperRng, true).display().ifPresent(pairAsked::add);
        check("an outer apex asks for its two voices and nothing else", pairAsked.equals(Set.of(dev.primordia.core.social.Display.GLOW, dev.primordia.core.social.Display.FLARE))
                && !pair.likes(dev.primordia.core.social.Display.CALL) && pair.strict() && !plain.strict());
        for (var c : List.of(dev.primordia.core.wild.Climate.VERDANCE, dev.primordia.core.wild.Climate.LOFT))
            check(c + " keeps its own coat and plans", c.isAlien() && !c.plans().isEmpty());
        check("Voyage has a Lineage mark", dev.primordia.core.lineage.LineageRules.Mark.KINDLER.stage.equals(dev.primordia.core.stage.Stage.VOYAGE));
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

    static void voids() {
        check("no Corsairs at home or the Kiln", VoidRules.corsairChance(0) == 0);
        check("more Corsairs farther out", VoidRules.corsairChance(3) > VoidRules.corsairChance(1));
        var r = new java.util.Random(7);
        boolean packOk = true;
        boolean two = false;
        for (int i = 0; i < 200; i++) { int n = VoidRules.corsairPack(i % 2 == 0 ? 3 : 5, r); if (n < 1 || n > 2) packOk = false; if (n == 2) two = true; }
        check("a pack is one or two, never three, whatever the rank", packOk && two);
        int most2 = 0, most9 = 0;
        for (int i = 0; i < 400; i++) { most2 = Math.max(most2, VoidRules.corsairPack(3, 2, r)); most9 = Math.max(most9, VoidRules.corsairPack(3, 9, r)); }
        check("two ships flying together meet up to three", most2 == 3);
        check("a group never meets more than four", most9 == 4);
        check("two ships at the first rank meet one or two", VoidRules.corsairPack(1, 2, r) <= 2);
        check("a pack at the first rank is one", VoidRules.corsairPack(1, r) == 1);
        check("a Corsair always drops fuel", VoidRules.corsairLoot(r).containsKey("minecraft:blaze_rod"));
        check("the Ward shield halves a hit", near(VoidRules.afterWard(10, true), 5) && near(VoidRules.afterWard(10, false), 10));
        int events = 0, none = 0;
        for (int i = 0; i < 2000; i++) { if (VoidRules.rollEvent(2, r).isPresent()) events++; else none++; }
        check("about two landings in five bring an event", events > 600 && events < 1000);
        check("home landings bring none", VoidRules.rollEvent(0, r).isEmpty());
        boolean ion1 = false;
        for (int i = 0; i < 2000; i++) if (VoidRules.rollEvent(1, r).equals(java.util.Optional.of(VoidRules.Event.ION_STORM))) ion1 = true;
        check("no ion storms on the first ring", !ion1);
        check("events have ids", VoidRules.Event.byId("fold").equals(java.util.Optional.of(VoidRules.Event.FOLD)));
        check("a Derelict holds fuel", VoidRules.derelictLoot(1, r).containsKey("minecraft:blaze_rod"));
        var planets = java.util.Map.of("a", planet(1, true, "x:a"), "b", planet(3, true, "x:b"), "c", planet(2, false, ""),
                "k", planet(0, true, "x:k"));
        boolean foldOk = true;
        for (int i = 0; i < 100; i++) {
            var t = VoidRules.foldTarget(planets, "a", r);
            if (!t.equals(java.util.Optional.of("b"))) foldOk = false;
        }
        check("a fold throws you elsewhere, past your drive, never to a closed planet or the Kiln", foldOk);
        check("a fold with nowhere to go goes nowhere", VoidRules.foldTarget(java.util.Map.of("a", planet(1, true, "x:a")), "a", r).isEmpty());
        check("the Ward shield is a Corsair's find", dev.primordia.core.voyage.ShipPart.WARD_SHIELD.unlock.equals(VoidRules.CORSAIR_FIND));
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    static void shipDesigns() {
        ShipDesign dart = ShipDesign.starter(Hull.DART);
        ShipDesign scout = dart.withName("Scout").with(ShipPart.SPRINT_DRIVE).with(ShipPart.LIGHT_TANK).with(ShipPart.AFTERBURNER).with(ShipPart.FLOODLIGHT);
        check("the code round-trips", ShipDesign.decode(scout.encode()).orElseThrow().equals(scout));
        check("a design's code names every slot", scout.encode().equals("s1|Scout|dart|sprint_drive|light_tank|hold|afterburner,floodlight"));

        check("a part in the wrong slot isn't read", ShipDesign.decode("s1|x|dart|plating|tank|hold|").isEmpty());
        check("three tools aren't read", ShipDesign.decode("s1|x|dart|star_drive|tank|hold|plating,afterburner,floodlight").isEmpty());
        check("an unknown hull isn't read", ShipDesign.decode("s1|x|saucer|star_drive|tank|hold|").isEmpty());
        check("a vehicle code isn't a ship", ShipDesign.decode("v2|Cart|cart|wheels@under|0|0|1|").isEmpty());
        check("a wall of text is refused", ShipDesign.decode("s1|" + "x".repeat(400) + "|dart|star_drive|tank|hold|").isEmpty());
        check("a name can't carry the separator", !new ShipDesign("a|b", Hull.DART, null, null, null, List.of()).name().contains("|"));
        check("a blank name is the hull's", new ShipDesign("  ", Hull.HAULER, null, null, null, List.of()).name().equals("Hauler"));
        check("a new hull renames a ship still named for the old one", dart.withHull(Hull.HAULER).name().equals("Hauler")
                && scout.withHull(Hull.HAULER).name().equals("Scout"));

        check("a mount can be emptied", dart.with(ShipPart.PLATING).withTool(0, null).tools().isEmpty());
    }

    static void shipParts() {
        check("every slot has a standard part that draws nothing", ShipMesh.partShape(ShipPart.STAR_DRIVE).isEmpty()
                && ShipMesh.partShape(ShipPart.TANK).isEmpty() && ShipMesh.partShape(ShipPart.HOLD).isEmpty());
        java.util.Set<String> ids = new java.util.HashSet<>();
        boolean[][] used = new boolean[ShipMesh.partsHeight()][ShipMesh.ATLAS_W];
        boolean clash = false, inside = true;
        for (ShipPart p : ShipPart.values()) {
            check(p.id + " has a unique id", ids.add(p.id));
            check(p.id + " is found by its id", ShipPart.byId(p.id).orElseThrow() == p);
            check(p.id + " says what it does", !p.description.isBlank());
            if (p != ShipPart.standard(p.slot == ShipPart.Slot.TOOL || p.slot == ShipPart.Slot.BELT ? ShipPart.Slot.DRIVE : p.slot) && p != ShipPart.LIGHT_TANK)
                check(p.id + " can be seen on the ship", !ShipMesh.partShape(p).isEmpty());
            check(p.id + " has six faces a box", ShipMesh.partFaces(p).size() == ShipMesh.partShape(p).size() * 6);
            for (ShipMesh.Face f : ShipMesh.partFaces(p))
                for (int y = f.v(); y < f.v() + f.h(); y++)
                    for (int x = f.u(); x < f.u() + f.w(); x++) {
                        if (y >= used.length || x >= ShipMesh.ATLAS_W) { inside = false; continue; }
                        clash |= used[y][x];
                        used[y][x] = true;
                    }
        }
        check("part faces don't share texels", !clash);
        check("part faces fit the parts texture", inside);
    }

    static void shipPaint() {
        ShipDesign plain = ShipDesign.starter(Hull.DART);
        check("a stock ship keeps the old share code", plain.encode().startsWith("s1|") && !plain.painted());
        ShipDesign red = plain.withPaint(0xB02A22, ShipDesign.STOCK);
        check("a painted ship says so in its code", red.encode().startsWith("s2|") && red.encode().endsWith("|b02a22,-"));
        check("paint survives the share code", ShipDesign.decode(red.encode()).equals(java.util.Optional.of(red)));
        check("both colours survive", ShipDesign.decode(plain.withPaint(0x102030, 0xFFFFFF).encode()).map(d -> d.hullPaint() == 0x102030 && d.trimPaint() == 0xFFFFFF).orElse(false));
        check("bad paint is refused", ShipDesign.decode(red.encode().replace("b02a22", "zzzzzz")).isEmpty() && ShipDesign.decode(plain.encode().replace("s1|", "s2|")).isEmpty());
        check("fitting a part keeps the paint", red.with(ShipPart.SPRINT_DRIVE).hullPaint() == 0xB02A22 && red.withTool(0, ShipPart.PLATING).withHull(Hull.ARK).hullPaint() == 0xB02A22);
        check("a mount says what sits on it", red.in(ShipPart.Slot.DRIVE, 0) == ShipPart.STAR_DRIVE && red.in(ShipPart.Slot.TOOL, 1) == null && red.unpainted().equals(plain));
    }

    private static FoodWeb.Count count(String species, int n) {
        return new FoodWeb.Count(species, species, n);
    }

    /** Land with {@code plants} kinds of each size of plant, and herds of these animals. */
    private static FoodWeb.Census land(int plants, List<FoodWeb.Count> grazers, List<FoodWeb.Count> hunters, int gatherers, int stalkers) {
        java.util.Map<FoodWeb.Size, List<FoodWeb.Count>> p = new java.util.EnumMap<>(FoodWeb.Size.class);
        for (FoodWeb.Size s : FoodWeb.Size.values()) {
            List<FoodWeb.Count> kinds = new java.util.ArrayList<>();
            for (int i = 0; i < plants; i++) kinds.add(count(s + "" + i, FoodWeb.GROWING));
            p.put(s, kinds);
        }
        return new FoodWeb.Census(p, grazers, hunters, gatherers, stalkers);
    }

    static void climate() {
        var pump = Climate.Device.AIR_PUMP;
        var heater = Climate.Device.HEATER;
        check("a level is how far both gauges together are from the middle, as in Spore", Climate.start(50, 50).level() == 3 && Climate.start(44, 57).level() == 3
                && Climate.start(41, 50).level() == 3 && Climate.start(40, 50).level() == 2 && Climate.start(42, 56).level() == 2
                && Climate.start(36, 64).level() == 2 && Climate.start(35, 65).level() == 1 && Climate.start(50, 79).level() == 1 && Climate.start(50, 80).level() == 0
                && Climate.start(28, 72).level() == 0);
        check("raising to a level moves the gauges only as far as they must", Climate.start(0, 98).raisedTo(3).level() == 3 && Climate.start(0, 98).raisedTo(2).level() == 2
                && Climate.start(45, 50).raisedTo(2).equals(Climate.start(45, 50)) && Climate.start(20, 50).raisedTo(1).air() == 21);
        check("a world hot by nature wants cooling, and has as far to go", Climate.beginHot("primordia:galaxy/3/0", List.of(), 0.4).heat() > 60 && Climate.beginHot("primordia:galaxy/3/0", List.of(), 0.4).level() == 1);
        boolean own = true;
        for (TerraLook look : TerraLook.values()) for (int level = 1; level <= 3; level++) {
            Set<String> airs = new HashSet<>();
            for (int region = 0; region < 3; region++) {
                airs.add(look.at(level, region).biome());
                own &= look.at(level, region).cover().isEmpty() || FoodWeb.plant(look.at(level, region).cover()).isEmpty();
            }
            own &= airs.size() == 3 && look.at(level, 0).equals(look.at(level));
        }
        check("each region of a living planet is its own, and none fills the food web by itself", own);
        check("an airless moon has no air and a hot world too much heat", Climate.begin("primordia:hush", List.of(), 0.4).air() < 10 && Climate.begin("scald", List.of(), 0.4).heat() > 90);
        boolean match = true;
        for (int i = 0; i < 200; i++) {
            String id = "primordia:galaxy/3_1_" + i + "/0";
            match &= Climate.begin(id, List.of("no_air"), 0.4).air() < 10 && Climate.begin(id, List.of("pressure"), 0.4).air() > 90
                    && Climate.begin(id, List.of("heat"), 0.4).heat() > 90 && Climate.begin(id, List.of("cold"), 0.4).heat() < 10
                    && Climate.begin(id, List.of(), 0.4).level() == 1 && Climate.begin(id, List.of("no_air"), 0.4).equals(Climate.begin(id, List.of("no_air"), 0.4));
        }
        check("a made planet's climate follows from its hazards", match);

        Climate c = Climate.start(0, 50);
        check("a device moves its gauge two a dawn", c.dawn(List.of(pump), 3, 1, true).air() == 2 && c.dawn(List.of(pump, pump), 3, 3, true).air() == 12);
        check("only five devices count", c.dawn(java.util.Collections.nCopies(9, pump), 3, 1, true).air() == 10);
        check("a device rests at the middle", Climate.start(49, 50).dawn(List.of(pump, pump), 3, 5, true).air() == 50);
        check("a resting device takes nobody's place", Climate.start(50, 10).working(List.of(pump, pump, pump, pump, pump, heater)).equals(List.of(5)));
        check("a device on the wrong side does nothing", Climate.start(80, 50).dawn(List.of(pump), 3, 4, true).air() == 80 && Climate.start(80, 50).dawn(List.of(Climate.Device.AIR_VENT), 3, 4, true).air() == 72);
        check("an old Emitter helps the gauge that is further out", Climate.start(10, 30).dawn(List.of(Climate.Device.EMITTER), 3, 1, true).air() == 12
                && Climate.start(30, 90).dawn(List.of(Climate.Device.EMITTER), 3, 1, true).heat() == 88);

        // Drift: three dawns of grace, then back towards the start, and only while somebody is on.
        Climate raised = new Climate(50, 50, 0, 50, 0, 0, 0);
        Climate waiting = raised.dawn(List.of(), 0, 1, true).dawn(List.of(), 0, 1, true);
        check("a level holds for three dawns with no life", waiting.air() == 50 && !waiting.slipping(0) && waiting.unfilled() == 2);
        waiting = waiting.dawn(List.of(), 0, 1, true);
        check("then it slips", waiting.air() == 50 && waiting.slipping(0) && waiting.dawn(List.of(pump), 0, 1, true).air() == 48);
        check("nothing slips while everyone is away", waiting.dawn(List.of(), 0, 50, false).equals(waiting) && raised.dawn(List.of(), 0, 50, false).unfilled() == 0);
        check("coming back after a long time costs one dawn", raised.dawn(List.of(), 0, 400, true).air() == 50);
        check("a filled row stops it", !waiting.slipping(3) && waiting.dawn(List.of(), 3, 1, true).unfilled() == 0);
        Climate low = waiting;
        for (int i = 0; i < 100; i++) low = low.dawn(List.of(), 1, 1, true);
        check("it slips only as far as the life there holds", low.level() == 1);
        for (int i = 0; i < 100; i++) low = low.dawn(List.of(), 0, 1, true);
        check("with no life at all it goes back under the first level", low.level() == 0 && low.air() >= low.airStart());
        Climate old = Climate.start(0, 98).raisedTo(3).withRooted(3);
        for (int i = 0; i < 50; i++) old = old.dawn(List.of(), 0, 1, true);
        check("land from before food webs keeps its level", old.level() == 3);

        // A slip ends once, and the devices wait for more life.
        Climate slipped = new Climate(32, 50, 0, 50, 3, 0, 0);
        int alarms = 0;
        for (int i = 0; i < 80; i++) {
            boolean was = slipped.slipping(0);
            slipped = slipped.dawn(List.of(pump, pump), 0, 1, true);
            if (!was && slipped.slipping(0)) alarms++;
        }
        check("after a slip the devices rest and nobody is warned again", alarms == 0 && slipped.level() == 0 && slipped.resting() == 1 && slipped.working(List.of(pump)).isEmpty());
        check("a new row wakes them", slipped.dawn(List.of(pump, pump), 1, 1, true).air() == slipped.air() + 4 && slipped.dawn(List.of(pump), 1, 1, true).resting() == 0);
        Climate mild = Climate.begin("primordia:galaxy/3_1_7/0", List.of(), 0.4);
        Climate left = mild, pushed = mild;
        for (int i = 0; i < 20; i++) left = left.dawn(List.of(), 0, 1, true);
        check("a mild planet doesn't slip below where it began", left.equals(mild) && !left.slipping(0));
        for (int i = 0; i < 3; i++) pushed = pushed.dawn(List.of(pump, heater), 0, 1, true);
        check("and its devices work with no life there yet", pushed.air() > mild.air() && pushed.heat() > mild.heat());

        // Levels.
        // A ship's push: 4 a use, never past the middle on the way there, once a day, and never against a neighbour's work.
        check("each tool moves its own gauge its own way", Climate.start(20, 20).pushed(Climate.Push.CLOUD_SEEDER).equals(new Climate(24, 20, 20, 20, 0, 0, 0))
                && Climate.start(20, 20).pushed(Climate.Push.VAPORISER).air() == 16 && Climate.start(20, 20).pushed(Climate.Push.EMBER_STRIKE).heat() == 24
                && Climate.start(20, 20).pushed(Climate.Push.FROST_COMET).heat() == 16);
        check("a push is two dawns of a device", Climate.PUSH == 4 && Climate.start(20, 50).dawn(List.of(pump), 3, 2, true).air() == Climate.start(20, 50).pushed(Climate.Push.CLOUD_SEEDER).air());
        check("a push stops at the middle", Climate.start(48, 50).pushed(Climate.Push.CLOUD_SEEDER).air() == 50 && Climate.start(51, 50).pushed(Climate.Push.VAPORISER).air() == 50);
        check("and goes on past it if asked again", Climate.start(50, 50).pushed(Climate.Push.CLOUD_SEEDER).air() == 54);
        Climate tired = new Climate(30, 50, 0, 50, 2, 0, 1);
        check("a push doesn't stand in for life", tired.pushed(Climate.Push.CLOUD_SEEDER).unfilled() == 2 && tired.pushed(Climate.Push.CLOUD_SEEDER).resting() == 1);
        check("a pushed gauge slips back without life", new Climate(24, 50, 0, 50, 0, 0, 0).dawn(List.of(), 0, 1, true).dawn(List.of(), 0, 1, true).dawn(List.of(), 0, 1, true).dawn(List.of(), 0, 1, true).air() == 22);
        check("once a day", Climate.start(20, 20).refusal(Climate.Push.CLOUD_SEEDER, 7, 7, false, false).equals(Optional.of(Climate.PushRefusal.TODAY))
                && Climate.start(20, 20).refusal(Climate.Push.CLOUD_SEEDER, 7, 8, false, false).isEmpty());
        check("not past the end of a gauge", Climate.start(100, 20).refusal(Climate.Push.CLOUD_SEEDER, -1, 8, false, false).equals(Optional.of(Climate.PushRefusal.END)));
        check("not against a neighbour's work, but with it", Climate.start(20, 20).refusal(Climate.Push.VAPORISER, -1, 8, true, false).equals(Optional.of(Climate.PushRefusal.THEIRS))
                && Climate.start(20, 20).refusal(Climate.Push.CLOUD_SEEDER, -1, 8, true, false).isEmpty() && Climate.start(49, 20).refusal(Climate.Push.CLOUD_SEEDER, -1, 8, true, false).isEmpty()
                && Climate.start(20, 20).refusal(Climate.Push.VAPORISER, -1, 8, false, false).isEmpty());
        check("only a war with someone awake to fight it lifts that", Climate.spares(false, true) && Climate.spares(true, false) && !Climate.spares(true, true));
        for (Climate.Push p : Climate.Push.values()) check(p.tool.id + " is found by its tool", Climate.Push.of(p.tool).equals(Optional.of(p)));
        check("a licence opens a tool before its rank", !dev.primordia.core.voyage.ShipRules.available(ShipPart.FROST_COMET, java.util.Set.of())
                && dev.primordia.core.voyage.ShipRules.available(ShipPart.FROST_COMET, java.util.Set.of(dev.primordia.core.voyage.ShipRules.licence(ShipPart.FROST_COMET)))
                && !dev.primordia.core.voyage.ShipRules.available(ShipPart.EMBER_STRIKE, java.util.Set.of(dev.primordia.core.voyage.ShipRules.licence(ShipPart.FROST_COMET))));

        water(pump);

        check("a planet rises no higher than its rows", TerraRules.settle(TerraRules.Stage.BARREN, Climate.start(50, 50), 1) == TerraRules.Stage.SHELTERED
                && TerraRules.settle(TerraRules.Stage.BARREN, Climate.start(50, 50), 3) == TerraRules.Stage.LIVING && TerraRules.settle(TerraRules.Stage.BARREN, Climate.start(0, 50), 3) == TerraRules.Stage.BARREN);
        check("a herd gone for a day costs no level", TerraRules.settle(TerraRules.Stage.LIVING, Climate.start(50, 50), 0) == TerraRules.Stage.LIVING);
        check("a level falls with its climate", TerraRules.settle(TerraRules.Stage.LIVING, Climate.start(35, 50), 0) == TerraRules.Stage.SETTLED);
        check("hazards halve at the first level and stop at the last", TerraRules.Stage.SHELTERED.exposure == 0.5 && TerraRules.Stage.LIVING.exposure == 0 && TerraRules.Stage.BARREN.exposure == 1);
        check("old land keeps its stage", TerraRules.oldStage(0) == 0 && TerraRules.oldStage(3) == 1 && TerraRules.oldStage(8) == 2 && TerraRules.oldStage(99) == 3);
    }

    /** Water, the third gauge: it joins the level rule, has its own devices and tools, and shows on the planet. */
    static void water(Climate.Device pump) {
        var wet = Climate.Device.WATER_PUMP;
        check("air and heat set the level, and water never does", Climate.start(50, 50, 0).level() == 3 && Climate.start(50, 50, 100).level() == 3 && Climate.start(30, 50, 50).level() == 1);
        boolean ranged = true;
        for (int air = 0; air <= 100; air += 5) for (int heat = 0; heat <= 100; heat += 5) {
            int[] r = Climate.range(air, heat);
            ranged &= r[0] >= 0 && r[0] <= r[1] && r[1] <= 100 && r[0] <= 40 && Climate.start(air, heat, 0).water() == r[0] && Climate.start(air, heat, 100).water() == r[1];
        }
        check("water stays in the range its air and heat allow, and they alone never flood a planet", ranged);
        check("a hot planet with no air keeps none, a cold one ice, and a perfect one some", Climate.range(0, 100)[1] == 0 && Climate.range(50, 0)[0] > 15 && Climate.range(50, 50)[0] == 30 && Climate.range(50, 50)[1] == 100
                && Climate.range(0, 0)[0] < Climate.range(100, 0)[0] && Climate.range(100, 20)[0] > Climate.range(100, 90)[0]);
        Climate boiled = Climate.start(50, 50, 60).withGauges(5, 95, 60);
        check("a boiled planet's water comes back when it cools", boiled.water() < 20 && boiled.withGauges(50, 50, boiled.ownWater()).water() == 60);
        check("water has its own two devices", Climate.start(50, 50, 30).dawn(List.of(wet), 3, 1, true).water() == 32 && Climate.start(50, 50, 80).dawn(List.of(Climate.Device.DRAIN), 3, 1, true).water() == 78
                && Climate.start(50, 50, 80).working(List.of(wet, pump)).isEmpty());
        check("an Emitter leaves water alone", Climate.start(40, 45, 10).push(Climate.Device.EMITTER)[0] == 2);
        check("water has its own two tools", Climate.start(20, 20, 20).pushed(Climate.Push.RAIN_BRINGER).water() == 24 && Climate.start(20, 20, 20).pushed(Climate.Push.DRY_WIND).water() == 16
                && Climate.start(20, 20, 20).pushed(Climate.Push.RAIN_BRINGER).air() == 20);
        check("and the same refusals", Climate.start(50, 50, 40).refusal(Climate.Push.DRY_WIND, -1, 8, true, false).equals(Optional.of(Climate.PushRefusal.THEIRS))
                && Climate.start(50, 50, 0).refusal(Climate.Push.DRY_WIND, -1, 8, false, false).equals(Optional.of(Climate.PushRefusal.END)));
        check("raising a level brings the water too", Climate.start(0, 98, 5).raisedTo(3).level() == 3 && Climate.start(0, 98, 5).raisedTo(3).water() > 15);
        Climate slips = new Climate(50, 50, 50, 20, 50, 10, Climate.GRACE, 0, 0);
        check("water slips back too", slips.dawn(List.of(), 0, 1, true).water() == 48);

        Climate raised = Climate.start(5, 90, 40).raisedByEmpire();
        check("an empire leaves a world at air 50 and heat 65, held at T2 by its own life", raised.air() == 50 && raised.heat() == 65 && raised.level() == 2 && raised.rooted() == 2 && raised.airStart() == 5
                && !raised.dawn(List.of(), 0, 1, true).slipping(0));
        Climate old = new Climate(30, 60, 20, 60, 1, 1, 0), now = old.watered(77);
        check("a climate from before water gets the planet's own and keeps the rest", now.ownWater() == 77 && now.ownWaterStart() == 77 && now.level() == old.level() && now.air() == 30 && now.unfilled() == 1);
        boolean mild = true;
        for (int i = 0; i < 300; i++) for (double sea : new double[]{0, 0.5, 1}) {
            Climate c = Climate.begin("primordia:galaxy/5_1_" + i + "/0", List.of(), sea);
            mild &= c.level() == 1 && Climate.beginHot("primordia:galaxy/5_1_" + i + "/0", List.of(), sea).ownWater() == c.ownWater();
        }
        check("a planet with no hazards still begins at the first level, sea or none", mild);
        check("a planet that is all sea is wetter than one with none", Climate.begin("x:y", List.of(), 1).ownWater() == Climate.begin("x:y", List.of(), 0).ownWater() + 40);
        check("the story planets' water", Climate.begin("primordia:selke", List.of(), 0).water() == 85 && Climate.begin("primordia:kiln", List.of(), 1).ownWater() == 2
                && Climate.begin("primordia:hush", List.of(), 0).water() == 8 && Climate.begin("primordia:scald", List.of(), 0).water() == 12 && Climate.begin("primordia:brumal", List.of(), 0).water() == 30);

        // Rain, looks, floods.
        int rains = 0;
        for (int i = 0; i < 1000; i++) if (WaterRules.raining(Climate.start(50, 50, 90), false, 7, i * (long) WaterRules.SPELL)) rains++;
        check("a wet planet has rain most of the time", rains > 600 && rains < 800);
        check("a dry or airless one never, and one between has the world's weather", !WaterRules.raining(Climate.start(50, 80, 24), true, 7, 0) && !WaterRules.raining(Climate.start(5, 50, 90), true, 7, 0)
                && WaterRules.raining(Climate.start(50, 50, 50), true, 7, 0) && !WaterRules.raining(Climate.start(50, 50, 50), false, 7, 0));
        check("grass dries only on a dry planet", WaterRules.dry(40) == 0 && WaterRules.dry(100) == 0 && WaterRules.dry(20) == 0.5 && WaterRules.dry(0) == 0.75);
        int[] same = WaterRules.fromAfar(0x6FC06A, 0x3E86D0, 47, 47);
        check("a planet as it began looks as it always did", same[0] == 0x6FC06A && same[1] == 0x3E86D0 && WaterRules.fromAfar(0x6FC06A, 0x3E86D0, 80, 47)[1] != 0x3E86D0);
        check("only a colony on the shore floods", WaterRules.floods(86, 66, 63) && !WaterRules.floods(85, 66, 63) && !WaterRules.floods(86, 67, 63) && !WaterRules.floods(100, 60, null));
        check("a flood costs a quarter", WaterRules.flooded(8) == 6 && WaterRules.flooded(4) == 3 && WaterRules.flooded(0) == 0);

        // The sea in new land.
        check("the sea of new land follows the gauge a block for eight", WaterRules.shift(58, 50) == 1 && WaterRules.shift(57, 50) == 0 && WaterRules.shift(100, 50) == 6 && WaterRules.shift(0, 100) == -6
                && WaterRules.shift(85, 85) == 0 && WaterRules.shift(50, 85) == -4);
        check("alone it goes all the way", WaterRules.settle(6, (x, z) -> WaterRules.Around.UNMADE) == 6);
        check("beside old land it goes one block", WaterRules.settle(6, (x, z) -> x < 0 ? 0 : WaterRules.Around.UNMADE) == 1 && WaterRules.settle(-6, (x, z) -> x < 0 ? 0 : WaterRules.Around.UNMADE) == -1);
        check("and rises a block a chunk", WaterRules.settle(6, (x, z) -> x <= -4 ? 0 : WaterRules.Around.UNMADE) == 4);
        check("between two coasts it can't join, the lower wins", WaterRules.settle(6, (x, z) -> x == -1 ? 3 : x == 1 ? 0 : WaterRules.Around.UNMADE) == 1);
        int west = WaterRules.lips(1, (x, z) -> x == -1 && z == 0 ? 0 : x == 1 ? 1 : WaterRules.Around.UNMADE);
        check("the edge by lower land keeps its sea", WaterRules.onLip(west, 0, 8) && WaterRules.onLip(west, 7, 0) && !WaterRules.onLip(west, 8, 8) && !WaterRules.onLip(0, 0, 0));
        int corner = WaterRules.lips(1, (x, z) -> x == 1 && z == 1 ? 0 : WaterRules.Around.UNMADE);
        check("a corner too", WaterRules.onLip(corner, 15, 15) && !WaterRules.onLip(corner, 15, 0) && !WaterRules.onLip(corner, 0, 15));
    }

    /** What fighting does to a planet: tiny marks that add up, a cap for each team, and a neighbour's work left alone. */
    static void marks() {
        java.util.UUID us = new java.util.UUID(0, 1), them = new java.util.UUID(0, 2);
        Climate middle = Climate.start(50, 50, 50);
        var bomb = ShipPart.GROUND_BOMB.sideEffect();
        check("a bomb warms the ground and boils the sea", bomb.on(SideEffect.Hit.GROUND).heat() > 0 && bomb.on(SideEffect.Hit.GROUND).air() < 0 && bomb.on(SideEffect.Hit.SEA).water() < 0);
        check("frost cools the ground and leaves ice on the sea", ShipPart.FROST_COMET.sideEffect().on(SideEffect.Hit.GROUND).heat() < 0 && ShipPart.FROST_COMET.sideEffect().on(SideEffect.Hit.SEA).water() > 0);
        check("a ship shot down thins the air", SideEffect.WRECK.on(SideEffect.Hit.GROUND).air() < 0 && SideEffect.WRECK.on(SideEffect.Hit.SEA).water() < 0 && SideEffect.WRECK.on(SideEffect.Hit.SKY).air() < 0);
        boolean marksAll = true;
        for (ShipPart p : ShipPart.of(ShipPart.Slot.BELT)) if (BeltRules.tool(p).weapon() && p != ShipPart.STATIC_LANCE) marksAll &= !p.sideEffect().on(SideEffect.Hit.GROUND).isNone();
        check("every weapon that burns leaves a mark, and the Static lance, the scanner and the Lift beam none", marksAll && ShipPart.STATIC_LANCE.sideEffect().equals(SideEffect.NONE) && ShipPart.SURVEY_SCANNER.sideEffect().equals(SideEffect.NONE) && ShipPart.LIFT_BEAM.sideEffect().equals(SideEffect.NONE));

        Marks m = new Marks();
        for (int i = 0; i < 49; i++) m.add(us, bomb.on(SideEffect.Hit.GROUND), middle, false, false);
        check("less than a point waits", m.dawn().by()[1] == 0 && m.last()[1] == 0);
        m.add(us, bomb.on(SideEffect.Hit.GROUND), middle, false, false);
        Marks.Dawn d = m.dawn();
        check("and counts with the next day's", d.by()[1] == 1 && d.by()[0] == 0 && d.teams().equals(List.of(us)) && m.last()[1] == 1);
        for (int i = 0; i < 5000; i++) m.add(us, bomb.on(SideEffect.Hit.GROUND), middle, false, false);
        check("a team moves a gauge two points a day at most", m.dawn().by()[1] == 2);
        for (int i = 0; i < 5000; i++) {
            m.add(us, bomb.on(SideEffect.Hit.GROUND), middle, false, false);
            m.add(them, bomb.on(SideEffect.Hit.GROUND), middle, false, false);
        }
        d = m.dawn();
        check("each team has its own two", d.by()[1] == 4 && d.teams().equals(List.of(us, them)));
        for (int i = 0; i < 500; i++) for (int t = 1; t <= 5; t++) m.add(new java.util.UUID(0, t), bomb.on(SideEffect.Hit.GROUND), middle, false, false);
        d = m.dawn();
        check("five teams move a planet four points a day between them", d.by()[1] == 4 && d.by()[0] == -4);
        check("a quiet day does nothing", m.dawn().teams().isEmpty() && m.last()[1] == 0);

        Marks spared = new Marks();
        for (int i = 0; i < 500; i++) spared.add(us, bomb.on(SideEffect.Hit.GROUND), middle, true, false);
        check("nothing moves away from the middle where a neighbour lives", java.util.Arrays.equals(spared.dawn().by(), new int[3]));
        for (int i = 0; i < 500; i++) spared.add(us, bomb.on(SideEffect.Hit.GROUND), Climate.start(80, 49, 50), true, false);
        check("but it may move towards it, and stops there", java.util.Arrays.equals(spared.dawn().by(), new int[]{-2, 1, 0}));
        Marks shore = new Marks();
        var rain = new SideEffect.Change(0, 0, 0.5);
        for (int i = 0; i < 9; i++) shore.add(us, rain, Climate.start(50, 50, 84), false, true);
        check("nobody's marks flood a planet another team lives on, not even in a war", shore.dawn().by()[2] == 1 && !shore.add(us, rain, Climate.start(50, 50, 85), false, true)
                && shore.add(us, rain, Climate.start(50, 50, 85), false, false));
        check("nor does a push", Climate.start(50, 50, 82).refusal(Climate.Push.RAIN_BRINGER, -1, 8, false, true).equals(Optional.of(Climate.PushRefusal.THEIRS))
                && Climate.start(50, 50, 81).refusal(Climate.Push.RAIN_BRINGER, -1, 8, false, true).isEmpty() && Climate.start(50, 50, 82).refusal(Climate.Push.RAIN_BRINGER, -1, 8, false, false).isEmpty());
        Marks saved = Marks.of(new double[]{0.5, -0.25, 0}, java.util.Map.of(us, new double[]{2, 0, 0}), new int[]{0, 1, 0});
        check("a saved day goes on where it was", !saved.add(us, new SideEffect.Change(0.1, 0, 0), middle, false, false) && saved.last()[1] == 1 && saved.owed()[0] == 0.5);
    }

    static void foodWeb() {
        var two = List.of(count("cow", 4), count("sheep", 5));
        var wolf = List.of(count("wolf", 4));
        check("a full row holds a level", FoodWeb.filled(FoodWeb.rows(List.of(land(1, two, wolf, 0, 0)))) == 1);
        check("no life, no rows", FoodWeb.filled(FoodWeb.rows(List.of())) == 0 && FoodWeb.rows(List.of()).size() == FoodWeb.ROWS);
        check("seven plants and three animals are too few", FoodWeb.filled(FoodWeb.rows(List.of(land(1, List.of(count("cow", 3), count("sheep", 9)), wolf, 0, 0)))) == 0);
        check("the same kinds don't fill a second row", FoodWeb.filled(FoodWeb.rows(List.of(land(3, two, wolf, 0, 0)))) == 1);
        var six = List.of(count("a", 4), count("b", 4), count("c", 4), count("d", 4), count("e", 4), count("f", 4));
        var three = List.of(count("x", 4), count("y", 4), count("z", 4));
        check("three rows need nine plants and nine animals", FoodWeb.filled(FoodWeb.rows(List.of(land(3, six, three, 0, 0)))) == 3
                && FoodWeb.filled(FoodWeb.rows(List.of(land(2, six, three, 0, 0)))) == 2);
        check("colonies' lands count together", FoodWeb.filled(FoodWeb.rows(List.of(land(1, two, List.of(), 0, 0), land(0, List.of(), wolf, 0, 0)))) == 1);
        check("a resident Hunter stands in for a hunter", FoodWeb.filled(FoodWeb.rows(List.of(land(1, two, List.of(), 0, 1)))) == 1);
        check("a resident Gatherer stands in for one grazer", FoodWeb.filled(FoodWeb.rows(List.of(land(1, List.of(count("cow", 4)), wolf, 1, 0)))) == 1);
        check("residents fill one place in a row, never two", FoodWeb.filled(FoodWeb.rows(List.of(land(1, List.of(count("cow", 4)), List.of(), 9, 9)))) == 0
                && FoodWeb.filled(FoodWeb.rows(List.of(land(1, List.of(), wolf, 9, 9)))) == 0);
        check("one resident can't stand in two rows", FoodWeb.filled(FoodWeb.rows(List.of(land(3, six, List.of(), 0, 1)))) == 1);
        var both = List.of(count("bear", 4));
        check("an omnivore goes where it is wanted, once", FoodWeb.filled(FoodWeb.rows(List.of(land(1, List.of(count("cow", 4), count("sheep", 4), count("bear", 4)), both, 0, 0)))) == 1
                && FoodWeb.filled(FoodWeb.rows(List.of(land(1, List.of(count("cow", 4), count("bear", 4)), both, 0, 0)))) == 0);
        check("a tree counts as a sapling or grown, and grass doesn't count", FoodWeb.plant("minecraft:oak_sapling").equals(FoodWeb.plant("minecraft:oak_log")) && FoodWeb.plant("minecraft:short_grass").isEmpty());
        check("a wolf hunts, a cow grazes and a zombie does neither", FoodWeb.hunts("minecraft:wolf").orElseThrow() && !FoodWeb.hunts("minecraft:cow").orElseThrow() && FoodWeb.hunts("minecraft:zombie").isEmpty());
    }

    private static dev.primordia.core.civ.TownBuilding.Placed stand(dev.primordia.core.civ.TownBuilding kind, dev.primordia.core.civ.CityPlan.Plot plot) {
        return new dev.primordia.core.civ.TownBuilding.Placed(kind, plot, UUID.randomUUID(), true);
    }

    /** Home's own barrels: 2 loads a dawn, 1 more a city, 8 at most. */
    static void goodsFromHome() {
        check("home sends 2 loads, 1 more for each city, 8 at most", dev.primordia.core.voyage.CargoLink.homeLoads(0) == 2 && dev.primordia.core.voyage.CargoLink.homeLoads(3) == 5 && dev.primordia.core.voyage.CargoLink.homeLoads(20) == 8);
    }

    /** A Depot: where it may stand, when it is open, and whom it serves. */
    static void depots() {
        var R = dev.primordia.core.voyage.DepotRules.State.class;
        var plots = dev.primordia.core.civ.CityPlan.plots(ColonyRules.RINGS);
        var depot = dev.primordia.core.civ.TownBuilding.DEPOT;
        Outpost bare = Outpost.found(UUID.randomUUID(), "primordia:hush", "primordia:hush", 0, 64, 0, 10), o = bare.add(stand(depot, plots.get(0)));
        var Sheltered = TerraRules.Stage.SHELTERED;
        check("a Depot needs a Sheltered world, one a colony", !dev.primordia.core.voyage.DepotRules.may(bare, TerraRules.Stage.BARREN) && dev.primordia.core.voyage.DepotRules.may(bare, Sheltered)
                && !dev.primordia.core.voyage.DepotRules.may(o, Sheltered));
        check("a Depot is a colony's, never a town's or built by hand", depot.colonyOnly() && !dev.primordia.core.civ.HandBuilt.may(depot) && ColonyRules.effect(depot).isPresent()
                && dev.primordia.core.civ.TownBuilding.refusal(depot, Optional.of(plots.get(0)), 9, List.of(), 9999, 99999).equals(Optional.of(dev.primordia.core.civ.TownBuilding.Refusal.COLONY_ONLY)));
        java.util.List<String> states = new java.util.ArrayList<>();
        states.add(dev.primordia.core.voyage.DepotRules.state(bare, Sheltered, true, false, false, -1, 5).name());
        states.add(dev.primordia.core.voyage.DepotRules.state(o, TerraRules.Stage.BARREN, true, false, false, -1, 5).name());
        states.add(dev.primordia.core.voyage.DepotRules.state(o, Sheltered, true, true, true, 5, 5).name());
        states.add(dev.primordia.core.voyage.DepotRules.state(o, Sheltered, true, false, true, 5, 5).name());
        states.add(dev.primordia.core.voyage.DepotRules.state(o, Sheltered, true, false, true, 4, 5).name());
        states.add(dev.primordia.core.voyage.DepotRules.state(o, Sheltered, true, false, false, 4, 5).name());
        check("a Depot is none, idle, off, shut, empty or open", states.equals(java.util.Arrays.stream(R.getEnumConstants()).map(Enum::name).toList()));
        check("switched off or idle, it burns nothing", java.util.Arrays.stream(R.getEnumConstants()).filter(dev.primordia.core.voyage.DepotRules::burns).count() == 3);
        check("it serves a ship that holds still, once a dawn, with no enemy near",
                dev.primordia.core.voyage.DepotRules.service(false, true, true, 9).name().equals("NOTHING_TO_DO") && dev.primordia.core.voyage.DepotRules.service(true, true, true, 9).name().equals("SERVED_TODAY")
                && dev.primordia.core.voyage.DepotRules.service(true, false, true, 9).name().equals("ENEMIES") && dev.primordia.core.voyage.DepotRules.service(true, false, false, 2).name().equals("HOLD_STILL")
                && dev.primordia.core.voyage.DepotRules.service(true, false, false, 3).name().equals("SERVE"));
    }

    static void colonyPlots() {
        var B = dev.primordia.core.civ.TownBuilding.HOUSE;
        var works = dev.primordia.core.civ.TownBuilding.WORKSHOP;
        var hall = dev.primordia.core.civ.TownBuilding.TEMPLE;
        var plots = dev.primordia.core.civ.CityPlan.plots(ColonyRules.RINGS);
        var a = plots.stream().filter(p -> !p.neighbours(ColonyRules.RINGS).isEmpty()).findFirst().orElseThrow();
        var next = a.neighbours(ColonyRules.RINGS).get(0);
        var apart = plots.stream().filter(p -> !p.equals(a) && !a.neighbours(ColonyRules.RINGS).contains(p)).findFirst().orElseThrow();
        Outpost o = Outpost.found(UUID.randomUUID(), "primordia:hush", "primordia:hush", 0, 64, 0, 10);
        var T0 = TerraRules.Stage.BARREN;
        var moon = Optional.of(dev.primordia.core.voyage.Spice.MOONSALT);
        List<int[]> vents = List.of(new int[]{0, 0}), far = List.of(new int[]{500, 0});
        var Living = TerraRules.Stage.LIVING;
        java.util.function.ToIntFunction<Outpost> makes = x -> ColonyIncome.made(x, moon, T0, vents, false, 50, 99);
        int bare = makes.applyAsInt(o);
        Outpost alone = o.add(stand(works, a));
        check("a Works by a vent makes spice, and more on better land", makes.applyAsInt(alone) == bare + 1
                && ColonyIncome.made(alone, moon, Living, vents, false, 50, 99) == ColonyIncome.made(o, moon, Living, vents, false, 50, 99) + 4);
        check("a colony gathers 2, 3, 4 and 6", bare == 2 && SpiceRules.gathers(moon, TerraRules.Stage.SHELTERED) == 3 && SpiceRules.gathers(moon, TerraRules.Stage.SETTLED) == 4 && SpiceRules.gathers(moon, Living) == 6);
        check("a Works far from a vent makes none", ColonyIncome.made(alone, moon, T0, far, false, 50, 99) == bare && ColonyIncome.fedWorks(alone, far) == 0);
        List<int[]> edge = List.of(new int[]{48, 0});
        check("on a vent, every Works in the colony is fed", ColonyIncome.onVent(o, edge) && plots.stream().allMatch(p -> ColonyIncome.fedWorks(o.add(stand(works, p)), edge) == 1));
        check("a House beside a Works adds one", makes.applyAsInt(alone.add(stand(B, next))) == bare + 2);
        check("a House across the colony doesn't", makes.applyAsInt(alone.add(stand(B, apart))) == bare + 1);
        check("a Works needs 5 colonists", ColonyIncome.staffed(alone, 5) == 1 && ColonyIncome.staffed(alone, 2) == 0.4 && ColonyIncome.staffed(o, 0) == 1
                && ColonyIncome.made(alone, moon, Living, vents, false, 50, 2) == 8 && ColonyIncome.made(alone, moon, Living, vents, false, 50, 5) == 10);
        check("extras add up, to three quarters more", ColonyIncome.extras(4, 0.15, false) == 5 && ColonyIncome.extras(40, 0.15, false) == 46 && ColonyIncome.extras(40, 0.9, false) == 60
                && ColonyIncome.extras(40, 0, true) == 60 && ColonyIncome.extras(40, 0.5, true) == 70 && ColonyIncome.extras(0, 0.15, true) == 0 && ColonyIncome.extras(40, 0, false) == 40);
        Outpost first = Outpost.found(new UUID(0, 5), "p", "p", 0, 0, 0, 1), later = Outpost.found(new UUID(0, 5), "q", "q", 0, 0, 0, 9);
        check("the best colony at a star pays in full, the oldest of equals, and others half", ColonyIncome.best(java.util.Map.of(first, 8, later, 8)).orElseThrow().equals(first)
                && ColonyIncome.best(java.util.Map.of(first, 8, later, 9)).orElseThrow().equals(later) && ColonyIncome.other(9) == 5 && ColonyIncome.other(0) == 0);
        check("an old colony loses a tenth of what it made each dawn, at most", ColonyIncome.oldFloor(80, 0) == 80 && ColonyIncome.oldFloor(80, 1) == 72 && ColonyIncome.oldFloor(80, 10) == 0 && ColonyIncome.oldFloor(80, 99) == 0);
        Outpost packed = o;
        for (int i = 0; i < 20; i++) packed = packed.add(stand(works, plots.get(i)));
        check("20 Works on a Living world made 84, and under 10 by the new rules without Houses", ColonyIncome.old(packed, moon, Living, vents, false, 0, 0, false) == 84 && ColonyIncome.made(packed, moon, Living, vents, false, 50, 2) < 10);
        var tower = dev.primordia.core.civ.TownBuilding.WATCHTOWER;
        check("a Works is shown by a House, a House by a Works and a Hall away from it", a.neighbours(ColonyRules.RINGS).contains(ColonyAdvice.spots(o.add(stand(B, a)), works, vents).get(0))
                && a.neighbours(ColonyRules.RINGS).contains(ColonyAdvice.spots(alone, B, vents).get(0)) && !a.neighbours(ColonyRules.RINGS).contains(ColonyAdvice.spots(alone, hall, vents).get(0)));
        check("no plot is shown twice, nor one that is built on", ColonyAdvice.spots(alone, tower, vents).size() == plots.size() - 1 && !ColonyAdvice.spots(alone, tower, vents).contains(a));
        check("a colony opens on what needs the player most", ColonyAdvice.most(99, 100, true, 0, 3, T0) == ColonyAdvice.Step.WORLD && ColonyAdvice.most(75, 100, false, 0, 3, T0) == ColonyAdvice.Step.SPICE
                && ColonyAdvice.most(74, 100, false, 0, 3, T0) == ColonyAdvice.Step.BUILD && ColonyAdvice.most(0, 0, false, 1, 0, T0) == ColonyAdvice.Step.QUIET
                && ColonyAdvice.most(0, 100, false, 2, 0, T0) == ColonyAdvice.Step.WORLD && ColonyAdvice.most(0, 100, false, 2, 0, Living) == ColonyAdvice.Step.SPICE);
        java.util.function.ToDoubleFunction<Outpost> heads = x -> TownMood.target(ColonyMood.rows(x, T0, 0, 0));
        check("a Hall lifts the mood, more beside a House, and a Works lowers it, more beside a Hall", heads.applyAsDouble(o.add(stand(hall, a))) == 55
                && heads.applyAsDouble(o.add(stand(hall, a)).add(stand(B, next))) == 58 && heads.applyAsDouble(alone) == 47
                && heads.applyAsDouble(o.add(stand(hall, a)).add(stand(works, next))) == 49 && heads.applyAsDouble(o.add(stand(hall, a)).add(stand(works, apart))) == 52);
        Outpost starter = alone.add(stand(B, next)).add(stand(B, apart)).add(stand(B, apart)), crowded = starter.add(stand(B, apart));
        check("a first Sheltered colony of 1 Works and 3 Houses is content", TownMood.target(ColonyMood.rows(starter, TerraRules.Stage.SHELTERED, 0, 0)) == 52);
        check("ten colonists want a Hall", heads.applyAsDouble(crowded) == 42 && heads.applyAsDouble(crowded.add(stand(hall, apart))) == 52);
        check("a governor and a feast help", TownMood.target(ColonyMood.rows(alone, T0, 3, 1)) == 53);
        check("it works at a town's speeds, and at half when Angry", ColonyRules.made(crowded, T0) == 5 && ColonyRules.made(crowded, T0, 80.0) == 6 && ColonyRules.made(crowded, T0, 49.0) == 5
                && ColonyRules.made(crowded, T0, 34.0) == 4 && ColonyRules.made(crowded, T0, 19.0) == 3 && ColonyIncome.made(crowded, moon, T0, vents, false, 19, 99) == 2);
        var sad = ColonyMood.rows(alone, T0, 0, 0);
        double mood = ColonyMood.first(sad);
        check("a colony begins in the middle, or higher with reason", mood == 50 && ColonyMood.first(ColonyMood.rows(o, TerraRules.Stage.LIVING, 0, 0)) == 65);
        check("a mood moves a dawn at a time, and stops where it was heading", ColonyMood.dawn(mood, sad) == 49 && ColonyMood.dawn(47.5, sad) == 47 && ColonyMood.dawn(47, sad) == 47 && ColonyMood.dawn(97, sad) == 87);
        check("no cause outweighs a town's own", ColonyMood.rows(o, TerraRules.Stage.LIVING, 99, 99).stream().allMatch(r -> r.value() <= 20));
        int well = 0;
        for (long day = 0; day < 1000; day++) if (dev.primordia.core.voyage.Sickness.keepsWell(7, "p", day, 2)) well++;
        int blights = 0;
        for (long day = 0; day < 1000; day++) if (dev.primordia.core.voyage.Threats.comes(dev.primordia.core.voyage.Threats.Kind.BLIGHT, T0, 7, "p", day, 2)) blights++;
        check("two full rows halve blights, three end them, and raiders come all the same", blights > 430 && blights < 570
                && dev.primordia.core.voyage.Threats.comes(dev.primordia.core.voyage.Threats.Kind.BLIGHT, T0, 7, "p", 1, 1) && !dev.primordia.core.voyage.Threats.comes(dev.primordia.core.voyage.Threats.Kind.BLIGHT, T0, 7, "p", 1, 3)
                && dev.primordia.core.voyage.Threats.comes(dev.primordia.core.voyage.Threats.Kind.RAID, T0, 7, "p", 1, 3));
        check("two full rows halve sickness, and three end it", well > 430 && well < 570 && dev.primordia.core.voyage.Sickness.keepsWell(7, "p", 1, 3) && !dev.primordia.core.voyage.Sickness.keepsWell(7, "p", 1, 1));
        check("no spice, no work for a Works", ColonyIncome.made(alone, Optional.empty(), T0, vents, false, 50, 99) == 0);
        check("each Works makes room for more", ColonyRules.spiceRoom(alone) == 2 * ColonyRules.spiceRoom(o));

        Outpost older = Outpost.found(new UUID(0, 9), "p", "p", 0, 0, 0, 3), newer = Outpost.found(new UUID(0, 1), "p", "p", 0, 0, 0, 7);
        check("the oldest colonies stay awake", TerraRules.inOrder(List.of(newer, older)).equals(List.of(older, newer))
                && TerraRules.awake(0, T0) && !TerraRules.awake(1, T0) && TerraRules.awake(2, TerraRules.Stage.LIVING) && !TerraRules.awake(3, TerraRules.Stage.LIVING));
        var link = dev.primordia.core.voyage.CargoLink.NONE.withTo("scald").pack("minecraft:stone", 20).pack("minecraft:dirt", 20);
        var sent = link.send(2, 99);
        check("a load of cargo is 16 items and takes a lot's place", sent.lots() == 2 && dev.primordia.core.voyage.CargoLink.count(sent.items()) == 32
                && sent.left().out().equals(java.util.Map.of("minecraft:dirt", 8)));
        check("cargo goes no further than the room there is", link.send(9, 5).items().equals(java.util.Map.of("minecraft:stone", 5)) && link.send(9, 5).lots() == 1);
        check("no route or no room, no cargo", link.send(0, 99).lots() == 0 && link.send(2, -3).items().isEmpty());
        check("unlinked, what was packed goes back to the chests", link.withTo("").out().isEmpty() && link.withTo("").in().equals(link.out()));
        check("pointed elsewhere, it stays packed", link.withTo("brumal").out().equals(link.out()));
        check("the colony's goods get what cargo leaves of the route", ColonyRules.dawn(o.worked(5, 10), T0, true, false, 0, 0, 99, 50.0, 1).sent() == 1
                && ColonyRules.dawn(o.worked(5, 10), T0, true, false, 0, 0, 99, 50.0, 2).sent() == 0 && ColonyRules.dawn(o.worked(5, 10), T0, true, false, 0, 0, 99, 50.0, 2).waiting() == 5);
        var asleep = ColonyRules.dawn(o.worked(3, 10), T0, false, false, 5, 0, 99);
        check("a sleeping colony makes nothing and loses nothing", asleep.made() == 0 && asleep.sent() + asleep.waiting() == 3);
        check("a second colony has its own key", o.key().equals("primordia:hush") && o.withNumber(2).key().equals("primordia:hush#2"));
    }

    static void vents() {
        boolean counted = true, inside = true, apart = true, same = true, close = true;
        List<List<Integer>> zones = List.of(List.of(40, -200), List.of(-300, 90));
        for (long seed = 0; seed < 200; seed++) {
            var v = Vents.spots(seed, 700, zones);
            var again = Vents.spots(seed, 700, zones);
            counted &= v.size() >= Vents.LEAST && v.size() <= Vents.MOST;
            for (int i = 0; i < v.size(); i++) {
                same &= java.util.Arrays.equals(v.get(i), again.get(i));
                for (int c : v.get(i)) inside &= Math.floorMod(c, 16) >= 1 && Math.floorMod(c, 16) <= 14 && Math.abs(c) < 700;
                for (int j = 0; j < i; j++) apart &= Math.hypot(v.get(i)[0] - v.get(j)[0], v.get(i)[1] - v.get(j)[1]) >= 100;
            }
            int[] n = Vents.nearest(v, 40, -200);
            close &= Math.hypot(n[0] - 40, n[1] + 200) <= 235;
        }
        check("a planet has six to ten vents", counted);
        check("they follow from the seed", same);
        check("each mound stays inside its own chunk and the charted area", inside);
        check("they stand apart, and one is a short walk from the landing zone", apart && close);
        check("a small world still has its vents", Vents.spots(4, 400, List.of()).size() >= Vents.LEAST);
        check("a vent reaches 48 blocks", Vents.reaches(List.of(new int[]{48, 0}), 0, 0) && !Vents.reaches(List.of(new int[]{49, 0}), 0, 0) && !Vents.reaches(List.of(), 0, 0));

        var R = dev.primordia.core.voyage.Spice.values();
        int[] seen = new int[R.length];
        for (int i = 0; i < 4000; i++) seen[dev.primordia.core.voyage.SpiceRules.of("primordia:galaxy/" + i + "_2_3/1", 77).orElseThrow().ordinal()]++;
        boolean rarer = true;
        for (int i = 0; i < R.length; i++) rarer &= seen[i] > 0;
        check("every spice grows out there, the dearest on the fewest worlds", rarer && seen[0] > 2 * seen[4] && seen[4] > seen[6]);
        check("a story planet keeps its own spice", dev.primordia.core.voyage.SpiceRules.of("primordia:hush", 1).orElseThrow() == dev.primordia.core.voyage.Spice.MOONSALT && dev.primordia.core.voyage.SpiceRules.of("primordia:the_end", 1).isEmpty());
        check("a route sells for seven tenths", dev.primordia.core.voyage.SpiceRules.byRoute(10) == 7 && dev.primordia.core.voyage.SpiceRules.byRoute(1) == 1);
    }

    static void sickness() {
        java.util.Set<String> reach = java.util.Set.of("a", "b");
        var sick = dev.primordia.core.voyage.Sickness.Case.begin("a", "s", "town", 10);
        long never = Long.MIN_VALUE / 2;
        check("one sick planet at a time in reach", !dev.primordia.core.voyage.Sickness.mayStart(java.util.List.of(sick), reach, never, 20)
                && dev.primordia.core.voyage.Sickness.mayStart(java.util.List.of(sick), java.util.Set.of("b", "c"), never, 20));
        check("never more than one new one in three days", !dev.primordia.core.voyage.Sickness.mayStart(java.util.List.of(), reach, 10, 12)
                && dev.primordia.core.voyage.Sickness.mayStart(java.util.List.of(), reach, 10, 13));
        // Time runs out only on days the town was online.
        var t = sick;
        for (int i = 0; i < dev.primordia.core.voyage.Sickness.LASTS - 1; i++) t = t.dawn().seenToday();
        check("it fails after four days the town was online", t.failed().isEmpty() && t.daysLeft() == 1
                && t.dawn().failed().orElseThrow() == dev.primordia.core.voyage.Sickness.Failure.TIME);
        var away = sick.dawn();
        check("a day nobody of the town was online doesn't count", away.daysLeft() == 3 && away.dawn().daysLeft() == 3 && away.dawn().dawn().failed().isEmpty());
        var harm = sick;
        for (int i = 0; i < dev.primordia.core.voyage.Sickness.HEALTHY; i++) harm = harm.harmed();
        check("four healthy kills are allowed, the fifth fails it", harm.failed().isEmpty() && harm.harmed().failed().orElseThrow() == dev.primordia.core.voyage.Sickness.Failure.HARM);
        var out = sick.mustering(12);
        check("one sickness brings out at most fifteen in all", sick.toMuster(0) == 6 && sick.toMuster(3) == 3 && out.toMuster(0) == 3
                && out.mustering(9).mustered() == dev.primordia.core.voyage.Sickness.MOST && out.mustering(9).toMuster(0) == 0 && out.destroy().mustered() == 12);
        boolean herds = true;
        for (long seed = 0; seed < 200; seed++) {
            int n = dev.primordia.core.voyage.Sickness.herd(seed, 6);
            herds &= n >= 2 && n <= 4;
        }
        check("they come out in herds of two to four, never more than may", herds && dev.primordia.core.voyage.Sickness.herd(5, 1) == 1 && dev.primordia.core.voyage.Sickness.herd(5, 0) == 0);
        var c = sick;
        for (int i = 0; i < dev.primordia.core.voyage.Sickness.KILLS - 1; i++) c = c.destroy();
        check("six destroyed cure it, and no more count", !c.cured() && c.left() == 1 && c.destroy().cured() && c.destroy().destroy().destroyed() == dev.primordia.core.voyage.Sickness.KILLS
                && c.destroy().harmed().harmed().harmed().harmed().harmed().dawn().dawn().dawn().dawn().failed().isEmpty());
        var climate = dev.primordia.core.voyage.Climate.start(20, 50).raisedTo(2);
        var damp = dev.primordia.core.voyage.Climate.start(20, 50, 12).raisedTo(3).fellTo(1);
        check("and its water stays as it was", damp.level() == 1 && damp.ownWater() == 12 && damp.ownWaterStart() == 12);
        check("a planet's climate can fall a level, and no further than asked", climate.level() == 2 && climate.fellTo(1).level() == 1 && climate.fellTo(0).level() == 0
                && climate.fellTo(2).equals(climate) && dev.primordia.core.voyage.Climate.start(20, 50).raisedTo(3).fellTo(2).level() == 2);
        // Over a long while, a team's reach falls sick about one dawn in three once allowed, never closer than the gap.
        long last = never;
        int starts = 0, open = 0;
        boolean spaced = true, same = true;
        java.util.List<dev.primordia.core.voyage.Sickness.Case> now = new java.util.ArrayList<>();
        for (long day = 0; day < 3000; day++) {
            now.replaceAll(k -> k.dawn().seenToday()); // someone of the town is online every day
            now.removeIf(k -> k.failed().isPresent());
            same &= dev.primordia.core.voyage.Sickness.today(7, "town", day) == dev.primordia.core.voyage.Sickness.today(7, "town", day);
            if (dev.primordia.core.voyage.Sickness.today(7, "town", day)) open++;
            if (dev.primordia.core.voyage.Sickness.mayStart(now, reach, last, day) && dev.primordia.core.voyage.Sickness.today(7, "town", day)) {
                spaced &= day - last >= dev.primordia.core.voyage.Sickness.GAP;
                now.add(dev.primordia.core.voyage.Sickness.Case.begin("a", "s", "town", day));
                last = day;
                starts++;
            }
        }
        check("the dawn roll is the same each time, about one in three: " + open, same && open > 800 && open < 1200);
        check("sicknesses keep their distance: " + starts, spaced && starts > 300 && starts < 3000 / dev.primordia.core.voyage.Sickness.LASTS + 1);
        check("a pick is the same each time", dev.primordia.core.voyage.Sickness.pick(3, "t", 5, java.util.List.of("x", "y", "z")).equals(dev.primordia.core.voyage.Sickness.pick(3, "t", 5, java.util.List.of("x", "y", "z")))
                && dev.primordia.core.voyage.Sickness.pick(3, "t", 5, java.util.List.of()).isEmpty());
    }

    static void threats() {
        java.util.Set<String> bare = java.util.Set.of();
        java.util.Set<Hazard> nothing = java.util.Set.of();
        check("Hush's lack is air", PlanetRules.lacks(List.of(Hazard.NO_AIR), bare, nothing).equals(java.util.Optional.of(Hazard.NO_AIR)));
        check("a shell on the head is enough there", PlanetRules.lacks(List.of(Hazard.NO_AIR), bare, java.util.Set.of(Hazard.NO_AIR)).isEmpty());
        check("the worst covered first", PlanetRules.lacks(List.of(Hazard.NO_AIR, Hazard.HEAT), java.util.Set.of("primordia:swim"), nothing).equals(java.util.Optional.of(Hazard.HEAT)));
        int[] came = new int[13];
        boolean same = true, calm = true;
        for (int n : new int[]{1, 2, 3, 6, 12}) {
            Map<String, Long> founded = new java.util.HashMap<>();
            for (int i = 0; i < n; i++) founded.put("hush#" + i, 0L);
            long last = Long.MIN_VALUE / 2;
            for (long day = 3; day < 8000; day++) {
                var t = Threats.today(5, "town", day, founded, last, 1);
                same &= t.equals(Threats.today(5, "town", day, founded, last, 1));
                if (t.isEmpty()) continue;
                calm &= day - last > Threats.CALM;
                last = day;
                came[n]++;
            }
        }
        check("a threat comes about one dawn in nine to a town with one colony, and the day decides it: " + came[1], same && came[1] > 780 && came[1] < 1000);
        check("two colonies draw more, three more still: " + came[2] + ", " + came[3], came[2] > came[1] * 1.5 && came[3] > came[2] * 1.2);
        check("six or twelve draw no more than three: a threat every three or four dawns at most: " + came[6], came[6] == came[3] && came[12] == came[3] && came[3] < 8000 / 3);
        check("there is a calm day after each", calm);
        check("a new colony is left alone", java.util.stream.LongStream.range(10, 13).allMatch(d -> Threats.today(5, "a", d, Map.of("x", 10L), Long.MIN_VALUE / 2, 1).isEmpty()));
        boolean old = true;
        for (long day = 10; day < 300; day++) old &= Threats.today(5, "a", day, Map.of("new", day - 1, "old", 0L), Long.MIN_VALUE / 2, 1).map(c -> c.colony().equals("old")).orElse(true);
        check("a raid never falls on the new one in place of an old one", old);
        check("the most lost is a quarter", Threats.loss(16, 0, false, 10) == 4 && Threats.loss(3, 0, false, 10) == 1 && Threats.loss(0, 0, false, 10) == 0 && Threats.loss(16, 0, false, 1) == 1 && Threats.loss(64, 0, false, 1) == 2);
        check("a turret halves it and two stop it", Threats.loss(16, 1, false, 10) == 2 && Threats.loss(16, 2, false, 10) == 0 && Threats.loss(16, 2, true, 10) == 0);
        check("only blights come to Living land", Threats.at(Threats.Kind.RAID, TerraRules.Stage.LIVING) == Threats.Kind.BLIGHT && Threats.at(Threats.Kind.RAID, TerraRules.Stage.SETTLED) == Threats.Kind.RAID);
        check("full stakes risk the store", Threats.loss(16, 0, true, 1) == 16);
    }

    /** Room for newcomers: at the home star each town counts for itself, and its jobs pay the way out. */
    static void homeStar() {
        UUID first = new UUID(0, 1), later = new UUID(0, 2);
        String hush = "primordia:hush";
        var T0 = TerraRules.Stage.BARREN;
        Outpost a = Outpost.found(first, hush, hush, 0, 64, 0, 1), a2 = Outpost.found(first, hush, hush, 600, 64, 0, 2).withNumber(2), b = Outpost.found(later, hush, hush, 100, 64, 0, 9);
        List<Outpost> all = List.of(b, a2, a);
        check("each town's oldest is awake at the home star", HomeStar.awake(all, a, T0, true) && HomeStar.awake(all, b, T0, true) && !HomeStar.awake(all, a2, T0, true));
        check("anywhere else the oldest of all", HomeStar.awake(all, a, T0, false) && !HomeStar.awake(all, b, T0, false) && !HomeStar.awake(all, b, TerraRules.Stage.SETTLED, false));
        check("a town doesn't fill a planet for another", HomeStar.refusal(List.of(a), later, T0, 96, 0, 1500).isEmpty());
        check("but it fills its own room", HomeStar.refusal(List.of(a), first, T0, 700, 0, 1500).equals(Optional.of(ColonyRules.Refusal.TOWN_FULL))
                && HomeStar.refusal(List.of(a), first, TerraRules.Stage.SETTLED, 700, 0, 1500).isEmpty());
        check("96 blocks from another town, 256 from your own", HomeStar.refusal(List.of(a), later, T0, 95, 0, 1500).equals(Optional.of(ColonyRules.Refusal.TOWN_TOO_CLOSE))
                && HomeStar.refusal(List.of(a), first, TerraRules.Stage.SETTLED, 255, 0, 1500).equals(Optional.of(ColonyRules.Refusal.TOWN_TOO_CLOSE)));
        check("a planet with no ground left says so, and one with no edge never does", HomeStar.refusal(List.of(a), later, T0, 10, 0, 60).equals(Optional.of(ColonyRules.Refusal.NO_GROUND))
                && HomeStar.refusal(List.of(a), later, T0, 10, 0, 0).equals(Optional.of(ColonyRules.Refusal.TOWN_TOO_CLOSE)));
        for (TerraRules.Stage s : TerraRules.Stage.values()) check(s.title + " says whose room it is", s == TerraRules.Stage.SHELTERED || s.gives(true).contains("ach town"));

        java.util.Set<String> planets = java.util.Set.of(hush, "primordia:selke", "primordia:the_end");
        EmpireJob salt = new EmpireJob(EmpireJob.Kind.DELIVER, "moonsalt", 8, 16, 5), pepper = new EmpireJob(EmpireJob.Kind.DELIVER, "emberpepper", 8, 24, 5);
        check("a first drive reaches the home star's spice and life", HomeStar.near(salt, planets) && HomeStar.near(new EmpireJob(EmpireJob.Kind.SURVEY, hush, 2, 16, 6), planets));
        check("and nothing further", !HomeStar.near(pepper, planets) && !HomeStar.near(new EmpireJob(EmpireJob.Kind.SURVEY, "primordia:scald", 2, 24, 6), planets)
                && !HomeStar.near(new EmpireJob(EmpireJob.Kind.CHART, "7", 1, 16, 5), planets) && !HomeStar.near(new EmpireJob(EmpireJob.Kind.CORSAIRS, "near", 3, 24, 6), planets));
        EmpireJob begun = new EmpireJob(EmpireJob.Kind.CORSAIRS, "near", 3, 24, 6).counted(2);
        check("the job with nothing done gives way", HomeStar.givesWay(List.of(pepper, begun)) == 0 && HomeStar.givesWay(List.of(begun, pepper, pepper)) == 2);
        check("a planet two towns share is steady, one town's two colonies aren't", HomeStar.shared(all) && !HomeStar.shared(List.of(a, a2)) && !HomeStar.shared(List.of()));
        Climate high = Climate.begin(hush, List.of(), 0).withGauges(50, 50, 50), steady = high;
        for (int i = 0; i < 9; i++) steady = steady.steady().dawn(List.of(), 0, 1, false);
        check("so nine dawns with no life leave it", steady.equals(high));

        FoodWeb.Census herd = land(1, List.of(count("cow", 4), count("sheep", 5)), List.of(count("wolf", 4)), 0, 1);
        check("a lift from the smallest herd empties the row, from a bigger one not", FoodWeb.filled(FoodWeb.rows(List.of(herd.without("cow", "")))) == 0
                && FoodWeb.filled(FoodWeb.rows(List.of(herd.without("sheep", "")))) == 1 && herd.without("", "hunter").stalkers() == 0);
    }

    static void colonies() {
        UUID town = UUID.randomUUID();
        Outpost o = Outpost.found(town, "primordia:hush", "primordia:hush", 0, 64, 0, 10);
        check("a new outpost makes one lot a day", ColonyRules.made(o, TerraRules.Stage.BARREN) == 1 && ColonyRules.colonists(o) == 2 && ColonyRules.store(o) == ColonyRules.STORE);
        check("Hush sends quartz and amethyst", ColonyRules.products("primordia:hush").equals(List.of("minecraft:quartz", "minecraft:amethyst_shard")));
        check("the products take turns", !ColonyRules.product("primordia:hush", 4, 0).equals(ColonyRules.product("primordia:hush", 5, 0)));
        check("a datapack planet sends something", !ColonyRules.products("mypack:far").isEmpty());

        var plot = dev.primordia.core.civ.CityPlan.plots(ColonyRules.RINGS);
        check("a colony has thirty plots, a village's ten first among them", plot.size() == 30 && plot.containsAll(dev.primordia.core.civ.CityPlan.plots(2)));
        check("Spore's 6, 12 and 20 buildings, and 4 on Barren land", java.util.Arrays.stream(TerraRules.Stage.values()).map(s -> s.buildings).toList().equals(List.of(4, 6, 12, 20)));
        Outpost full = o;
        for (int i = 0; i < 20; i++) {
            check("there is room for building " + (i + 1), ColonyRules.room(full, TerraRules.Stage.LIVING));
            full = full.add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, plot.get(i), UUID.randomUUID(), true));
        }
        check("and none for a 21st", !ColonyRules.room(full, TerraRules.Stage.LIVING));
        check("a planet that fell takes no plans", !ColonyRules.room(full, TerraRules.Stage.SETTLED));
        check("only the first ten Houses bring kin", ColonyRules.colonists(full) == 22 && ColonyRules.colonists(full, 1) == 24
                && ColonyRules.made(full, TerraRules.Stage.LIVING) == 23);
        Outpost unbuilt = o.add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, plot.get(0), UUID.randomUUID(), false));
        check("a house still being built adds nothing", ColonyRules.made(unbuilt, TerraRules.Stage.BARREN) == 1);
        Outpost grown = o.add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, plot.get(0), UUID.randomUUID(), true))
                .add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, plot.get(1), UUID.randomUUID(), true));
        check("each finished house adds a lot and two colonists", ColonyRules.made(grown, TerraRules.Stage.BARREN) == 3 && ColonyRules.colonists(grown) == 6);
        Outpost traded = grown.add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.MARKET, plot.get(2), UUID.randomUUID(), true))
                .add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.GRANARY, plot.get(3), UUID.randomUUID(), true));
        check("a market widens the route", ColonyRules.carries(traded, 0) == ColonyRules.carries(grown, 0) + ColonyRules.MARKET_LOTS);
        Outpost markets = o;
        for (int i = 0; i < 5; i++) markets = markets.add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.MARKET, plot.get(i), UUID.randomUUID(), true));
        check("each Market widens the route, up to three", ColonyRules.carries(markets, 0) == ColonyRules.ROUTE_LOTS + 3 * ColonyRules.MARKET_LOTS);
        check("a parked ship widens it more", ColonyRules.carries(grown, 2) == ColonyRules.ROUTE_LOTS + 2);
        check("a granary stores more", ColonyRules.store(traded) == ColonyRules.GRANARY_STORE);
        check("a barracks has no use out there", ColonyRules.effect(dev.primordia.core.civ.TownBuilding.BARRACKS).isEmpty()
                && ColonyRules.effect(dev.primordia.core.civ.TownBuilding.WORKSHOP).isPresent());

        ColonyRules.Day d = ColonyRules.dawn(o, TerraRules.Stage.BARREN, true, false, 1, 0, 99);
        check("a dawn makes a lot and the route takes it", d.made() == 1 && d.sent() == 1 && d.waiting() == 0);
        d = ColonyRules.dawn(grown, TerraRules.Stage.BARREN, true, false, 1, 0, 99);
        check("what the route can't carry waits", d.made() == 3 && d.sent() == 2 && d.waiting() == 1);
        d = ColonyRules.dawn(grown, TerraRules.Stage.BARREN, true, false, 1, 1, 99);
        check("a parked ship carries the rest", d.sent() == 3 && d.waiting() == 0);
        d = ColonyRules.dawn(grown, TerraRules.Stage.BARREN, true, false, 30, 0, 99);
        check("a month away fills the store and no more", d.made() == ColonyRules.STORE && d.waiting() == ColonyRules.STORE - 2);
        d = ColonyRules.dawn(grown.worked(ColonyRules.STORE, 10), TerraRules.Stage.BARREN, true, false, 5, 0, 99);
        check("a full store rests; nothing is thrown away", d.made() == 0 && d.sent() == 2 && d.waiting() == ColonyRules.STORE - 2);
        d = ColonyRules.dawn(grown, TerraRules.Stage.BARREN, true, false, 1, 0, 0);
        check("a full depot at home sends nothing and loses nothing", d.sent() == 0 && d.waiting() == 3);
        check("no dawn, no lots", ColonyRules.dawn(grown, TerraRules.Stage.BARREN, true, false, 0, 0, 99).made() == 0);

        check("no town, no outpost", ColonyRules.refusal(false, true, true, false, -1).orElseThrow() == ColonyRules.Refusal.NO_TOWN);
        check("the tools need your own Civilization", ColonyRules.refusal(true, false, true, false, -1).orElseThrow() == ColonyRules.Refusal.NO_TOOLS);
        check("home is not a planet", ColonyRules.refusal(true, true, false, false, -1).orElseThrow() == ColonyRules.Refusal.NOT_A_PLANET);
        check("a full planet takes no more colonies", ColonyRules.refusal(true, true, true, true, -1).orElseThrow() == ColonyRules.Refusal.FULL);
        check("not within 256 blocks of another colony", ColonyRules.refusal(true, true, true, false, 255.0 * 255).orElseThrow() == ColonyRules.Refusal.TOO_CLOSE
                && ColonyRules.refusal(true, true, true, false, 256.0 * 256).isEmpty());
        check("the first outpost on an empty planet stands", ColonyRules.refusal(true, true, true, false, -1).isEmpty());
    }

    static void spice() {
        var S = dev.primordia.core.voyage.Spice.class;
        var moon = dev.primordia.core.voyage.Spice.MOONSALT;
        var glow = dev.primordia.core.voyage.Spice.GLOWMACE;
        var dust = dev.primordia.core.voyage.Spice.DUSTROOT;
        check("every planet with a colony product but the End grows one spice", dev.primordia.core.voyage.Spice.ofPlanet("primordia:hush").orElseThrow() == moon
                && dev.primordia.core.voyage.Spice.ofPlanet("fallow").orElseThrow() == dust && dev.primordia.core.voyage.Spice.ofPlanet("the_end").isEmpty()
                && dev.primordia.core.voyage.Spice.ofPlanet("kiln").isEmpty());
        java.util.Set<String> planets = new java.util.HashSet<>();
        for (var s : dev.primordia.core.voyage.Spice.values()) planets.add(s.planet);
        check("no two spices share a planet", planets.size() == dev.primordia.core.voyage.Spice.values().length && S != null);
        boolean three = true, neverOwn = true, inRange = true, sameForAll = true;
        int redrawn = 0, draws = 0;
        java.util.Set<Double> shares = new java.util.HashSet<>();
        for (long day = 0; day < 40; day++) for (var own : dev.primordia.core.voyage.Spice.values()) {
            var w = dev.primordia.core.voyage.SpiceRules.wants(7, own.planet, Optional.of(own), day);
            three &= w.size() == dev.primordia.core.voyage.SpiceRules.WANTED;
            neverOwn &= !w.containsKey(own);
            for (double share : w.values()) {
                inRange &= share >= 0.6 - 1e-9 && share <= 3.0 + 1e-9;
                shares.add(Math.round(share * 1000) / 1000.0);
            }
            sameForAll &= w.equals(dev.primordia.core.voyage.SpiceRules.wants(7, "primordia:" + own.planet, Optional.of(own), day));
            draws++;
            if (!w.equals(dev.primordia.core.voyage.SpiceRules.wants(7, own.planet, Optional.of(own), day + 1))) redrawn++;
        }
        check("as in Spore, a post buys three spices, never its own", three && neverOwn);
        check("each is priced at one of ten steps from 0.6 to 3 times its worth", inRange && shares.size() == 10 && shares.contains(0.6) && shares.contains(3.0));
        check("the three and their prices are drawn again each day, the same for everyone", sameForAll && redrawn > draws * 0.95);
        boolean noCounterProfit = true, runsPay = false, glutBites = true, alliedMore = true, unwanted = true;
        int ask = dev.primordia.core.voyage.SpiceRules.asks(moon, false);
        for (long day = 0; day < 300; day++) {
            var hushWants = dev.primordia.core.voyage.SpiceRules.wants(9, "hush", Optional.of(moon), day).keySet();
            var bought = hushWants.iterator().next();
            noCounterProfit &= dev.primordia.core.voyage.SpiceRules.pays(moon, "hush", Optional.of(moon), 9, day, 0, false) == 0;
            for (var s : dev.primordia.core.voyage.Spice.values()) unwanted &= hushWants.contains(s) == (dev.primordia.core.voyage.SpiceRules.pays(s, "hush", Optional.of(moon), 9, day, 0, false) > 0);
            for (var post : List.of("selke", "scald", "brumal", "verdance", "loft", "fallow"))
                runsPay |= dev.primordia.core.voyage.SpiceRules.pays(moon, post, dev.primordia.core.voyage.Spice.ofPlanet(post), 9, day, 0, false) > ask;
            int full = dev.primordia.core.voyage.SpiceRules.pays(bought, "hush", Optional.of(moon), 9, day, 0, false), glutted = dev.primordia.core.voyage.SpiceRules.pays(bought, "hush", Optional.of(moon), 9, day, 6, false);
            glutBites &= glutted < full && glutted >= 1;
            alliedMore &= dev.primordia.core.voyage.SpiceRules.pays(bought, "hush", Optional.of(moon), 9, day, 0, true) >= full;
        }
        check("a post never buys its own spice back, and pays nothing for spices it doesn't want", noCounterProfit && unwanted);
        check("carrying spice to a post that wants it pays", runsPay);
        check("a glut lowers the price and an ally's post pays more", glutBites && alliedMore);
        check("the glut stops at the floor", dev.primordia.core.voyage.SpiceRules.glutFactor(99) == 0.4 && dev.primordia.core.voyage.SpiceRules.glutAfterSale(5, 19) == 15 && Math.abs(dev.primordia.core.voyage.SpiceRules.glutFactor(15) - 0.4) < 1e-9);
        check("a glut clears in a few days", dev.primordia.core.voyage.SpiceRules.glutAfterDays(15, 1) == 7 && dev.primordia.core.voyage.SpiceRules.glutAfterDays(15, 4) == 0);
        check("the dead world's spice is the dearest", dust.base > glow.base && glow.base > moon.base);
        check("a post's stock refills each day", dev.primordia.core.voyage.SpiceRules.stockLeft(4, 4, 4) == 0 && dev.primordia.core.voyage.SpiceRules.stockLeft(4, 4, 5) == 4);
        check("an outpost gathers its planet's spice, more on better land", dev.primordia.core.voyage.SpiceRules.gathers(dev.primordia.core.voyage.Spice.ofPlanet("hush"), TerraRules.Stage.BARREN) == 2
                && dev.primordia.core.voyage.SpiceRules.gathers(dev.primordia.core.voyage.Spice.ofPlanet("hush"), TerraRules.Stage.LIVING) == 6 && dev.primordia.core.voyage.SpiceRules.gathers(dev.primordia.core.voyage.Spice.ofPlanet("the_end"), TerraRules.Stage.LIVING) == 0);
        check("a dead world grows spice only once it is Living", dev.primordia.core.voyage.SpiceRules.gathers(dev.primordia.core.voyage.Spice.ofPlanet("fallow"), TerraRules.Stage.SETTLED) == 0
                && dev.primordia.core.voyage.SpiceRules.gathers(dev.primordia.core.voyage.Spice.ofPlanet("fallow"), TerraRules.Stage.LIVING) > 0);
        check("the spice store fills and rests", dev.primordia.core.voyage.SpiceRules.stored(10, 100, 2, 16) == 16 && dev.primordia.core.voyage.SpiceRules.stored(0, 3, 2, 16) == 6);
    }

    private static dev.primordia.core.voyage.Empire empire(String trait, String craves, String... posts) {
        return new dev.primordia.core.voyage.Empire("the " + trait, trait, 0xFFFFFF, "", craves, List.of(posts), 0, "");
    }

    /** The temperaments as the mod ships them, read from its own data files. */
    static void loadTemperaments() {
        var dir = java.nio.file.Path.of("src/main/resources/data/primordia/temperaments");
        java.util.Map<String, dev.primordia.core.voyage.Temperament> all = new java.util.LinkedHashMap<>();
        try (var files = java.nio.file.Files.list(dir)) {
            for (var f : files.sorted().toList()) {
                @SuppressWarnings("unchecked")
                var m = (java.util.Map<String, Object>) dev.primordia.core.look.Json.parse(java.nio.file.Files.readString(f));
                java.util.Map<String, Integer> likes = new java.util.HashMap<>();
                if (m.get("likes") != null) ((java.util.Map<?, ?>) m.get("likes")).forEach((k, v) -> likes.put((String) k, ((Double) v).intValue()));
                java.util.function.ToIntFunction<String> n = k -> ((Double) m.get(k)).intValue();
                all.put(f.getFileName().toString().replace(".json", ""), new dev.primordia.core.voyage.Temperament((String) m.get("name"), (Boolean) m.get("common"),
                        n.applyAsInt("start"), (Double) m.get("gifts"), n.applyAsInt("drift"), n.applyAsInt("war_at"), n.applyAsInt("declares_at"), (Boolean) m.get("fights"),
                        (Boolean) m.get("brokers"), Boolean.TRUE.equals(m.get("demands")), n.applyAsInt("bored_after"), strings(m.get("cools")), likes, strings(m.get("titles")), (String) m.get("blurb")));
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        // The same ids the game's loader gives: the file's name, for the mod's own.
        dev.primordia.core.voyage.Temperament.REGISTRY.load(all, List.of());
        loadDeedKinds();
        loadMinds();
    }

    /** How empires weigh their turns, as the mod ships it ({@code empire_minds}), read the way the game's codec reads it. */
    static void loadMinds() {
        var dir = java.nio.file.Path.of("src/main/resources/data/primordia/empire_minds");
        java.util.Map<String, dev.primordia.core.voyage.mind.MindWeights> all = new java.util.LinkedHashMap<>();
        try (var files = java.nio.file.Files.list(dir)) {
            for (var f : files.sorted().toList()) {
                @SuppressWarnings("unchecked")
                var m = (java.util.Map<String, Object>) dev.primordia.core.look.Json.parse(java.nio.file.Files.readString(f));
                java.util.function.BiFunction<String, Double, Double> n = (k, d) -> m.get(k) == null ? d : (Double) m.get(k);
                java.util.Map<dev.primordia.core.voyage.mind.EmpireMind.Act, List<dev.primordia.core.voyage.mind.MindWeights.Row>> acts = new java.util.EnumMap<>(dev.primordia.core.voyage.mind.EmpireMind.Act.class);
                if (m.get("acts") != null) ((java.util.Map<?, ?>) m.get("acts")).forEach((k, v) -> acts.put(dev.primordia.core.voyage.mind.EmpireMind.Act.byId((String) k).orElseThrow(),
                        ((List<?>) v).stream().map(r -> {
                            var x = (java.util.Map<?, ?>) r;
                            java.util.function.ToDoubleFunction<String> d = key -> x.get(key) == null ? 0 : (Double) x.get(key);
                            return new dev.primordia.core.voyage.mind.MindWeights.Row(d.applyAsDouble("base"), d.applyAsDouble("own"), d.applyAsDouble("allies"), d.applyAsDouble("neutral"),
                                    d.applyAsDouble("enemies"), d.applyAsDouble("at_war"), d.applyAsDouble("ally"), d.applyAsDouble("player"), d.applyAsDouble("opinion"),
                                    d.applyAsDouble("stars"), d.applyAsDouble("developed"));
                        }).toList()));
                all.put("primordia:" + f.getFileName().toString().replace(".json", ""), new dev.primordia.core.voyage.mind.MindWeights(n.apply("turn_chance", -1.0), n.apply("floor", 0.0),
                        n.apply("jitter", -1.0), acts));
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        dev.primordia.core.voyage.mind.MindWeights.REGISTRY.load(all, List.of());
    }

    /** Every kind of deed's tuning as the mod ships it, and the bands, read from its own data files. */
    static void loadDeedKinds() {
        var dir = java.nio.file.Path.of("src/main/resources/data/primordia/empire_deeds");
        java.util.Map<String, dev.primordia.core.faction.DeedKind> all = new java.util.LinkedHashMap<>();
        try (var files = java.nio.file.Files.list(dir)) {
            for (var f : files.sorted().toList()) {
                @SuppressWarnings("unchecked")
                var m = (java.util.Map<String, Object>) dev.primordia.core.look.Json.parse(java.nio.file.Files.readString(f));
                java.util.Map<String, dev.primordia.core.faction.DeedTuning> by = new java.util.HashMap<>();
                if (m.get("by_temperament") != null) ((java.util.Map<?, ?>) m.get("by_temperament")).forEach((k, v) -> by.put((String) k, row(v)));
                all.put("primordia:" + f.getFileName().toString().replace(".json", ""), new dev.primordia.core.faction.DeedKind(row(m.get("default")), by));
            }
            @SuppressWarnings("unchecked")
            var b = (java.util.Map<String, Object>) dev.primordia.core.look.Json.parse(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/data/primordia/empire_bands/standing.json")));
            dev.primordia.core.faction.Bands.REGISTRY.load(java.util.Map.of(dev.primordia.core.faction.Bands.ID,
                    new dev.primordia.core.faction.Bands(((List<?>) b.get("thresholds")).stream().map(x -> ((Double) x).intValue()).toList())), List.of());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        dev.primordia.core.faction.DeedKind.REGISTRY.load(all, List.of());
    }

    private static dev.primordia.core.faction.DeedTuning row(Object o) {
        var m = (java.util.Map<?, ?>) o;
        java.util.function.ToDoubleFunction<String> n = k -> m.get(k) == null ? 1 : (Double) m.get(k);
        return new dev.primordia.core.faction.DeedTuning(n.applyAsDouble("base"), n.applyAsDouble("repeat"), n.applyAsDouble("min"), n.applyAsDouble("max"),
                n.applyAsDouble("decay"), n.applyAsDouble("size"));
    }

    private static List<String> strings(Object list) {
        return ((List<?>) list).stream().map(String.class::cast).toList();
    }

    /** What the Space stage pays in DNA by its fixed firsts, and that what it sells costs less (no grind: Sky's rule for DNA in every stage). */
    static void spacePays() {
        var S = dev.primordia.core.voyage.SurveyRules.class;
        java.util.Map<String, Integer> pays = new java.util.TreeMap<>();
        java.util.Set<String> kinds = new java.util.TreeSet<>(), none = new java.util.TreeSet<>();
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("src/main/resources/data/primordia/planets"))) {
            for (var f : files.filter(x -> x.toString().endsWith(".json")).toList()) {
                var m = (java.util.Map<?, ?>) dev.primordia.core.look.Json.parse(java.nio.file.Files.readString(f));
                var l = (java.util.Map<?, ?>) m.get("life");
                String id = f.getFileName().toString().replace(".json", "");
                var life = l == null ? dev.primordia.core.voyage.Planet.Life.NONE
                        : new dev.primordia.core.voyage.Planet.Life((String) l.get("family"), (String) l.get("biome"), (String) l.get("tag"), (String) l.get("apex"), List.of(0, 0));
                var p = new dev.primordia.core.voyage.Planet((String) m.get("name"), ((Double) m.get("ring")).intValue(), 0, (String) m.get("dimension"), true, 1, List.of(), List.of(), 0, "", life);
                dev.primordia.core.progress.BodyGrowth.planetKind(p).ifPresentOrElse(kinds::add, () -> none.add(id));
                if (life.family().isEmpty()) continue; // the End, Fallow and the Kiln pay in ways of their own
                // Four species at the least, as every habitat has; sites, small finds, badges, relics and jobs come on top.
                pays.put(id, dev.primordia.core.voyage.PlanetRules.firstLandingDna(p) + 4 * dev.primordia.core.voyage.SurveyRules.SPECIES_DNA + dev.primordia.core.voyage.SurveyRules.allSpeciesDna(4)
                        + dev.primordia.core.voyage.SurveyRules.APEX_SEEN_DNA + dev.primordia.core.voyage.SurveyRules.APEX_DNA + dev.primordia.core.voyage.SurveyRules.WAYMARK_DNA);
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        System.out.println("Space pays by its firsts: " + pays + ", " + pays.values().stream().mapToInt(Integer::intValue).sum() + " in all");
        check("the story planets are seven kinds, and neither the End nor the Kiln is one: " + kinds + none, kinds.size() == 7 && none.equals(java.util.Set.of("the_end", "kiln")) && S != null);
        int[] cost = dev.primordia.core.tribe.TribeUpgrades.COLONIST_TRAINING_DNA;
        check("one planet pays for the first colonist training", pays.values().stream().allMatch(n -> n >= cost[0]));
        check("the first two stars' planets pay for both, with a third left over for parts", (cost[0] + cost[1]) * 1.5 <= pays.get("hush") + pays.get("selke") + pays.get("scald") + pays.get("brumal"));
        var s = dev.primordia.core.tribe.TribeUpgrades.State.NONE;
        check("colonist training has two tiers", s.nextColonistDna() == 600 && s.colonistBonus() == 0
                && s.trainColonists().colonistTier() == 1 && s.trainColonists().trainColonists().nextColonistDna() == -1 && s.trainColonists().trainColonists().trainColonists().colonistBonus() == 0.30);
    }

    static void empires() {
        var R = dev.primordia.core.voyage.EmpireRules.class;
        dev.primordia.core.voyage.Empire trader = empire("trader", "moonsalt"), devout = empire("devout", ""), gloam = empire("hoarder", ""), warlike = empire("warlike", "");
        var NEUTRAL = dev.primordia.core.faction.Stance.NEUTRAL;
        var WAR = dev.primordia.core.faction.Stance.WAR;
        var ALLIED = dev.primordia.core.faction.Stance.ALLIED;
        check("an empire's ledger side round-trips its id", dev.primordia.core.voyage.Empire.idOf(dev.primordia.core.voyage.Empire.side("primordia:vashti")).equals("primordia:vashti") && R != null);
        check("only the hoarder is the core power", gloam.core() && !trader.core() && gloam.temperament().start() == -100);
        check("the craved spice is the better gift, and the devout love gifts", dev.primordia.core.voyage.EmpireRules.giftWorth(dev.primordia.core.voyage.Spice.MOONSALT, 1, trader) == 4
                && dev.primordia.core.voyage.EmpireRules.giftWorth(dev.primordia.core.voyage.Spice.GLOWMACE, 1, trader) == 2
                && dev.primordia.core.voyage.EmpireRules.giftWorth(dev.primordia.core.voyage.Spice.GLOWMACE, 2, devout) == 6);
        check("the Gloam take gifts at half worth", dev.primordia.core.voyage.EmpireRules.giftWorth(dev.primordia.core.voyage.Spice.GLOWMACE, 4, gloam) == 4);
        check("only the Gloam take gifts from an enemy", dev.primordia.core.voyage.EmpireRules.takesGifts(gloam, WAR) && !dev.primordia.core.voyage.EmpireRules.takesGifts(trader, WAR)
                && dev.primordia.core.voyage.EmpireRules.takesGifts(trader, NEUTRAL));
        check("a post at war turns you away", !dev.primordia.core.voyage.EmpireRules.trades(WAR) && dev.primordia.core.voyage.EmpireRules.trades(ALLIED));
        check("war parties grow with the ring; the Gloam's is fixed", dev.primordia.core.voyage.EmpireRules.partySize(trader, 1) == 4 && dev.primordia.core.voyage.EmpireRules.partySize(trader, 3) == 6
                && dev.primordia.core.voyage.EmpireRules.partySize(gloam, 0) == 5);
        check("a warlike empire declares war sooner", dev.primordia.core.voyage.EmpireRules.declares(warlike, NEUTRAL, -40) && !dev.primordia.core.voyage.EmpireRules.declares(trader, NEUTRAL, -40)
                && dev.primordia.core.voyage.EmpireRules.declares(trader, NEUTRAL, -60) && !dev.primordia.core.voyage.EmpireRules.declares(warlike, ALLIED, -90));
        check("three beaten war parties bring an offer of peace, never from the Gloam", dev.primordia.core.voyage.EmpireRules.suesForPeace(warlike, 3) && !dev.primordia.core.voyage.EmpireRules.suesForPeace(warlike, 2)
                && !dev.primordia.core.voyage.EmpireRules.suesForPeace(gloam, 30));
        var Ask = dev.primordia.core.voyage.EmpireRules.Ask.class;
        check("an alliance needs the meter at 70", dev.primordia.core.voyage.EmpireRules.refusal(dev.primordia.core.voyage.EmpireRules.Ask.ALLY, NEUTRAL, 69, false).orElse("").equals("not_friendly")
                && dev.primordia.core.voyage.EmpireRules.refusal(dev.primordia.core.voyage.EmpireRules.Ask.ALLY, NEUTRAL, 70, false).isEmpty() && Ask != null);
        check("peace needs the meter out of the hostile band", dev.primordia.core.voyage.EmpireRules.refusal(dev.primordia.core.voyage.EmpireRules.Ask.PEACE, WAR, -10, false).orElse("").equals("still_hostile")
                && dev.primordia.core.voyage.EmpireRules.refusal(dev.primordia.core.voyage.EmpireRules.Ask.PEACE, WAR, -9, false).isEmpty());
        check("a stance can't flip twice in a day", dev.primordia.core.voyage.EmpireRules.refusal(dev.primordia.core.voyage.EmpireRules.Ask.WAR, NEUTRAL, 0, true).orElse("").equals("too_soon"));
        check("no asking for what already is", dev.primordia.core.voyage.EmpireRules.refusal(dev.primordia.core.voyage.EmpireRules.Ask.WAR, WAR, 0, false).isPresent()
                && dev.primordia.core.voyage.EmpireRules.refusal(dev.primordia.core.voyage.EmpireRules.Ask.END_ALLIANCE, NEUTRAL, 0, false).isPresent());
        check("the Gloam come at the Kiln and on the last ring, while at war", dev.primordia.core.voyage.EmpireRules.gloamCome(WAR, 0, false, false) && dev.primordia.core.voyage.EmpireRules.gloamCome(WAR, 3, false, false)
                && !dev.primordia.core.voyage.EmpireRules.gloamCome(WAR, 1, false, false) && !dev.primordia.core.voyage.EmpireRules.gloamCome(NEUTRAL, 0, false, false));
        check("the Gloam never step onto Living land or into a rekindled Kiln's light", !dev.primordia.core.voyage.EmpireRules.gloamCome(WAR, 3, false, true) && !dev.primordia.core.voyage.EmpireRules.gloamCome(WAR, 0, true, false));
        check("the cordon bars the hearth while a guard stands, and only in war", dev.primordia.core.voyage.EmpireRules.cordonBars(WAR, false, 1) && !dev.primordia.core.voyage.EmpireRules.cordonBars(WAR, false, 0)
                && !dev.primordia.core.voyage.EmpireRules.cordonBars(NEUTRAL, false, 5) && !dev.primordia.core.voyage.EmpireRules.cordonBars(WAR, true, 5));
    }

    static void empirePolitics() {
        java.util.Map<String, dev.primordia.core.voyage.Empire> all = new java.util.LinkedHashMap<>();
        all.put("p:trader", empire("trader", "", "hush", "loft"));
        all.put("p:warlike", empire("warlike", "", "scald", "brumal"));
        all.put("p:devout", empire("devout", "", "selke"));
        all.put("p:builder", empire("builder", "", "verdance"));
        all.put("p:gloam", empire("hoarder", ""));
        java.util.function.ToIntFunction<String> strength = id -> id.equals("p:warlike") ? 30 : 10;
        java.util.function.Function<Long, java.util.Map<String, String>> run = seed -> {
            var ledger = new dev.primordia.core.faction.RelationLedger();
            java.util.Map<String, String> owners = new java.util.TreeMap<>();
            all.forEach((id, e) -> e.posts().forEach(pl -> owners.put(pl, id)));
            for (long day = 1; day <= 200; day++) {
                // A new war every ten days between two who aren't at war.
                if (day % 10 == 1) {
                    String a = day % 20 == 1 ? "p:trader" : "p:devout";
                    var sa = dev.primordia.core.voyage.Empire.side(a);
                    var sb = dev.primordia.core.voyage.Empire.side("p:warlike");
                    if (ledger.stance(sa, sb) != dev.primordia.core.faction.Stance.WAR)
                        ledger.restore(sa, sb, new dev.primordia.core.faction.Relation(-60, dev.primordia.core.faction.Stance.WAR, day * 24000, 0, 0));
                }
                for (var ev : dev.primordia.core.voyage.EmpirePolitics.wars(ledger, all, owners, null, strength, day, seed, day * 24000, 24000)) {
                    if (ev.kind() == dev.primordia.core.voyage.EmpirePolitics.Kind.PEACE) owners.put("#peace" + day, ev.a() + ev.b());
                    if (ev.kind() == dev.primordia.core.voyage.EmpirePolitics.Kind.POST_TAKEN) owners.put("#taken" + day, ev.a());
                }
                for (String id : all.keySet())
                    if (!id.equals("p:gloam")) {
                        var r = ledger.get(dev.primordia.core.voyage.Empire.side(id), dev.primordia.core.voyage.Empire.side("p:gloam"));
                        if (r.stance() != dev.primordia.core.faction.Stance.WAR || r.meter() != -100) owners.put("#gloam-peace", id);
                    }
            }
            return owners;
        };
        var o = run.apply(1234L);
        check("a war between empires lasts its six days", o.containsKey("#peace7") && o.keySet().stream().noneMatch(k -> k.matches("#peace[2-6]")));
        long taken = o.keySet().stream().filter(k -> k.startsWith("#taken")).count();
        check("a war's winner takes a post (" + taken + ")", taken >= 2);
        check("the Gloam are at war with every empire, always", !o.containsKey("#gloam-peace"));
        check("no empire loses its last post", all.keySet().stream().filter(id -> !id.equals("p:gloam")).allMatch(id -> o.entrySet().stream().anyMatch(e -> !e.getKey().startsWith("#") && e.getValue().equals(id))));
        check("the same seed tells the same history", o.equals(run.apply(1234L)));
    }

    /** A generated planet's address and recipe (docs/runtime-planets.md). */
    static void generatedPlanets() {
        var id = new dev.primordia.core.galaxy.PlanetId("a7-12", 3);
        check("a planet's id reads back", dev.primordia.core.galaxy.PlanetId.ofDimension(id.dimension()).equals(Optional.of(id)));
        for (String not : List.of("minecraft:overworld", "primordia:hush", "primordia:galaxy/", "primordia:galaxy/3", "primordia:galaxy/a/03",
                "primordia:galaxy/a/b/3", "primordia:galaxy/../3", "primordia:galaxy/a/-1", "primordia:galaxy//1"))
            check("not a generated planet: " + not, dev.primordia.core.galaxy.PlanetId.ofDimension(not).isEmpty());
        boolean refused = false;
        try {
            new dev.primordia.core.galaxy.PlanetId("..", 0);
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        check("a star's address can't climb out of its folder", refused);
        var moon = dev.primordia.core.galaxy.TestPlanets.MOON;
        Planet p = moon.planet();
        check("a recipe makes a planet a ship can reach", p.reachable() && p.dimension().equals(moon.id().dimension()) && p.gravity() == moon.gravity());
        check("ships land on its first pad", p.zones().get(0).equals(List.of(moon.script().pads().get(0).x(), moon.script().pads().get(0).z())));
        check("the same recipe twice is the same planet", dev.primordia.core.galaxy.TestPlanets.moon(moon.id(), moon.seed()).equals(moon));
    }

    /** The tank: whole units for hops, hundredths for tools, and what fills it. */
    static void energy() {
        ShipRecord r = ShipRecord.fresh(UUID.randomUUID(), Hull.DART).withEnergy(3);
        int full = r.full();
        check("a unit is a hundred hundredths", r.hundredths() == 3 * BeltRules.UNIT && full == r.stats().tank() * BeltRules.UNIT);
        ShipRecord used = r.withHundredths(r.hundredths() - 5);
        check("a tool takes part of a unit", used.energy() == 2 && used.charge() == 95 && used.hundredths() == 295);
        check("a hop then takes whole units and leaves the rest", used.withEnergy(1).hundredths() == 195);
        check("the tank never holds more than it can, or less than nothing", r.withHundredths(99999).hundredths() == full && r.withHundredths(-4).hundredths() == 0);
        check("a part unit rides through a new body, a beating and a refit", used.withBody(UUID.randomUUID()).withCrippled(true)
                .withDesign(dev.primordia.core.voyage.ship.ShipLayout.starter(Hull.ARK)).hundredths() == 295);
        check("a port fills it at once", BeltRules.recharge(12, full, true, false, 1) == full);
        int day = 0, night = 0;
        for (int s = 0; s < 300; s++) {
            day = BeltRules.recharge(day, full, false, true, s);
            night = BeltRules.recharge(night, full, false, false, s);
        }
        check("daylight gives a unit in five minutes, night nothing", day == BeltRules.UNIT && night == 0);
        check("a bumper steps one tool along the belt, round either end of the hotbar", BeltRules.hotbarStep(3, 4) == 1 && BeltRules.hotbarStep(8, 0) == 1
                && BeltRules.hotbarStep(3, 2) == -1 && BeltRules.hotbarStep(0, 8) == -1);
        check("a slot chosen for you is not a step", BeltRules.hotbarStep(3, 3) == 0 && BeltRules.hotbarStep(3, 6) == 0 && BeltRules.hotbarStep(0, 4) == 0);
        check("daylight stops at a full tank", BeltRules.recharge(full, full, false, true, 0) == full);
        for (ShipPart p : ShipPart.of(ShipPart.Slot.BELT))
            check(p.id + " costs less than a hop to use", BeltRules.tool(p).energy() > 0 && BeltRules.tool(p).energy() < BeltRules.UNIT && BeltRules.tool(p).cooldown() > 0);
    }

    /** Belt sizes, the share code with a belt, who may use what, and the check before every use. */
    static void belt() {
        ShipDesign dart = ShipDesign.starter(Hull.DART);
        ShipDesign armed = dart.with(ShipPart.PULSE_CANNON).with(ShipPart.LIFT_BEAM).with(ShipPart.PLATING);
        check("tools go on the belt and fittings on the mounts", armed.belt().equals(List.of(ShipPart.PULSE_CANNON, ShipPart.LIFT_BEAM)) && armed.tools().equals(List.of(ShipPart.PLATING)));
        check("a belt survives its code", ShipDesign.decode(armed.encode()).orElseThrow().equals(armed) && armed.encode().startsWith("s3|"));
        ShipDesign painted = armed.withPaint(0x112233, 0x445566);
        check("so does its paint", ShipDesign.decode(painted.encode()).orElseThrow().equals(painted));
        ShipDesign old = ShipDesign.decode("s1|Old|dart|star_drive|tank|hold|pulse_cannon,plating").orElseThrow();
        check("a tool on an old ship's mount moves to its belt", old.belt().equals(List.of(ShipPart.PULSE_CANNON)) && old.tools().equals(List.of(ShipPart.PLATING)));
        check("a fitting isn't read on a belt", ShipDesign.decode("s3|x|dart|star_drive|tank|hold||plating|-,-").isEmpty());
        ShipDesign four = dart.with(ShipPart.PULSE_CANNON).with(ShipPart.BEAM).with(ShipPart.SEEKER).with(ShipPart.GROUND_BOMB);
        for (ShipPart p : ShipPart.of(ShipPart.Slot.BELT)) {
            int rank = dev.primordia.core.voyage.Ranks.toolRank(p.id);
            check(p.id + " is locked in the editor by the rank that opens it", rank == 1 ? !p.unlock.startsWith("rank") : p.unlock.equals("rank" + rank));
        }
        for (ShipPart p : ShipPart.of(ShipPart.Slot.BELT))
            check(p.id + " asks for its badges, if badges open it", p.unlock.startsWith(ToolBadges.UNLOCK) == ToolBadges.NEEDS.containsKey(p.id)
                    && (!ToolBadges.NEEDS.containsKey(p.id) || p.unlock.equals(ToolBadges.UNLOCK + p.id)));
        check("five of a new species, or as many as fit", SpeciesMaking.fit(6, n -> n <= 45) == 5 && SpeciesMaking.fit(9, n -> n <= 20) == 2 && SpeciesMaking.fit(3, n -> false) == 0);
        check("every badge a tool names is one, at a tier it has", ToolBadges.NEEDS.values().stream().flatMap(List::stream).allMatch(n -> Badges.get(n.badge()).isPresent() && n.tier() >= 1 && n.tier() <= Badges.TIERS));
        check("either badge is enough, and none is not", ToolBadges.open("fireworks", b -> b.equals("job_done") ? 1 : 0) && ToolBadges.open("fireworks", b -> b.equals("star_charted") ? 1 : 0)
                && !ToolBadges.open("fireworks", b -> 0) && !ToolBadges.open("world_wipe", b -> 1) && !ToolBadges.open("beam", b -> 3));
        check("one alliance opens the embassy; a few stars charted do not", ToolBadges.open("embassy", b -> b.equals("alliance") ? 1 : 0)
                && !ToolBadges.open("embassy", b -> b.equals("star_charted") ? 2 : 0) && !ToolBadges.open("embassy", b -> 0));
        check("the editor says which", ShipRules.howFound(ShipPart.FIREWORKS).equals("Opens with the badge Hired hand, tier 1 or Stargazer, tier 1."));
        check("each cheer ray does more than the last, and no tool takes more energy", FriendlyTools.cheer(ShipPart.SMALL_CHEER_RAY) < FriendlyTools.cheer(ShipPart.CHEER_RAY)
                && FriendlyTools.cheer(ShipPart.CHEER_RAY) < FriendlyTools.cheer(ShipPart.GRAND_CHEER_RAY)
                && ShipPart.of(ShipPart.Slot.BELT).stream().allMatch(p -> BeltRules.tool(p).energy() <= BeltRules.tool(ShipPart.CHEER_RAY).energy()));
        check("the rings lie within their radius", FriendlyTools.rings().stream().allMatch(o -> Math.hypot(o[0], o[1]) <= FriendlyTools.RADIUS + 1.6));
        check("a wipe takes thefts and frights, never a war or a kill", !FriendlyTools.EMPIRE_FORGETS.contains(EmpireDeeds.WAS_AT_WAR) && !FriendlyTools.CAMP_FORGETS.contains("kill")
                && !FriendlyTools.CITY_FORGETS.contains("destroyed"));
        check("a belt slot can be emptied", four.withBelt(1, null).belt().equals(List.of(ShipPart.PULSE_CANNON, ShipPart.SEEKER, ShipPart.GROUND_BOMB)));

        check("the pilot does everything", BeltRules.mayUse(ShipPart.BEAM, true, 0, false) && BeltRules.mayUse(ShipPart.LIFT_BEAM, true, 0, false));
        check("the gunner fires and nothing else, at any stage", BeltRules.mayUse(ShipPart.SEEKER, false, BeltRules.GUNNER, false) && !BeltRules.mayUse(ShipPart.LIFT_BEAM, false, BeltRules.GUNNER, true));
        check("the operator works tools with Voyage's tools", BeltRules.mayUse(ShipPart.WARD_SHIELD, false, BeltRules.OPERATOR, true)
                && !BeltRules.mayUse(ShipPart.WARD_SHIELD, false, BeltRules.OPERATOR, false) && !BeltRules.mayUse(ShipPart.BEAM, false, BeltRules.OPERATOR, true));
        check("a passenger does nothing", !BeltRules.mayUse(ShipPart.BEAM, false, 3, true) && !BeltRules.crew(false, 3, true));
        check("an owner who can't fly yet does nothing", !BeltRules.mayUse(ShipPart.BEAM, false, 0, true));

        ShipPart b = ShipPart.BEAM;
        check("a ready tool works", BeltRules.refusal(b, true, 100, 50, 50).isEmpty());
        check("an empty slot doesn't", BeltRules.refusal(null, true, 100, 0, 0).equals(Optional.of(BeltRules.Refusal.NO_TOOL)));
        check("a dry tank doesn't", BeltRules.refusal(b, true, BeltRules.tool(b).energy() - 1, 0, 0).equals(Optional.of(BeltRules.Refusal.NO_ENERGY)));
        check("a cooling tool doesn't", BeltRules.refusal(b, true, 100, 49, 50).equals(Optional.of(BeltRules.Refusal.COOLING)));
        check("a bomb fades with distance", BeltRules.bombDamage(0) == BeltRules.tool(ShipPart.GROUND_BOMB).damage() && BeltRules.bombDamage(4) == 9f && BeltRules.bombDamage(4.1) == 0);
        check("weapons hurt another team only in a war with PvP on", BeltRules.mayHurtOwned(false, true, true) && !BeltRules.mayHurtOwned(false, true, false)
                && !BeltRules.mayHurtOwned(false, false, true) && !BeltRules.mayHurtOwned(true, true, true));
    }

    /** The Shaper's brush, the River line's channel, and what both may do in a second. */
    static void sculpting() {
        check("the brush grows with rank from 3 to 9", Sculpt.radius(1) == 3 && Sculpt.radius(3) == 3 && Sculpt.radius(6) == 6 && Sculpt.radius(10) == 9);
        for (int radius = Sculpt.SMALLEST; radius <= Sculpt.LARGEST; radius++) {
            int r = radius;
            var disc = Sculpt.disc(r);
            Set<String> seen = new HashSet<>();
            disc.forEach(c -> seen.add(c[0] + "," + c[1]));
            check("disc " + r + " is round, whole and starts in the middle", seen.size() == disc.size() && disc.get(0)[0] == 0 && disc.get(0)[1] == 0 && seen.contains(r + ",0") && seen.contains("0," + -r)
                    && !seen.contains(r + "," + r) && disc.stream().allMatch(c -> seen.contains(-c[0] + "," + c[1]) && seen.contains(c[1] + "," + c[0])));
        }
        // Six passes over flat ground: a hill with a rim no more than a step lower each time, and a bowl like it.
        for (Sculpt.Mode mode : List.of(Sculpt.Mode.RAISE, Sculpt.Mode.LOWER)) {
            int[] at = heights(mode, 6, 6, (x, z) -> 60);
            int by = mode == Sculpt.Mode.RAISE ? 1 : -1;
            check(mode + " works the middle most and the rim least", at[0] == 60 + 6 * by && at[4] == 60 + 3 * by && at[6] == 60 + 2 * by);
        }
        check("level brings all to the middle's height", java.util.Arrays.stream(heights(Sculpt.Mode.LEVEL, 6, 12, (x, z) -> 60 + x)).allMatch(y -> y == 60));
        check("level leaves level ground", Sculpt.change(Sculpt.Mode.LEVEL, 2, 1, 5, 0, 60, (x, z) -> 60) == 0);
        check("smooth takes down a spike and fills a hole", Sculpt.change(Sculpt.Mode.SMOOTH, 0, 0, 3, 0, 0, (x, z) -> x == 0 && z == 0 ? 70 : 60) == -1
                && Sculpt.change(Sculpt.Mode.SMOOTH, 0, 0, 3, 0, 0, (x, z) -> x == 0 && z == 0 ? 50 : 60) == 1);
        check("smooth leaves a slope alone", Sculpt.change(Sculpt.Mode.SMOOTH, 0, 0, 3, 0, 0, (x, z) -> 60 + x) == 0);
        check("smooth looks past the edge of the land", Sculpt.change(Sculpt.Mode.SMOOTH, 0, 0, 3, 0, 0, (x, z) -> x < 0 ? Sculpt.NONE : 60) == 0);
        for (Sculpt.Mode mode : Sculpt.Mode.values()) {
            check(mode + " does nothing where there is no ground", Sculpt.change(mode, 0, 0, 3, 0, 60, (x, z) -> Sculpt.NONE) == 0);
            check(mode + " is known by its number", Sculpt.Mode.of(mode.ordinal()) == mode);
        }
        check("a number that is no mode raises", Sculpt.Mode.of(-1) == Sculpt.Mode.RAISE && Sculpt.Mode.of(99) == Sculpt.Mode.RAISE);

        Sculpt.Allowance mine = new Sculpt.Allowance();
        int second = 0;
        for (long t = 100; t < 120; t++) {
            // Two tools in one tick share it.
            int first = Math.min(7, mine.left(t));
            mine.spend(first);
            int rest = Math.min(7, mine.left(t));
            mine.spend(rest);
            second += first + rest;
        }
        check("200 columns a second at most, whatever is asked", second == 200 && Sculpt.COLUMNS_A_SECOND == 200 && mine.left(119) == 0 && mine.left(120) == 10);
        int paid = 0;
        for (int n = 0; n < 95; n++) paid += Sculpt.energy(n, 1);
        check("every ten columns cost a hundredth, begun or done", paid == 10 && Sculpt.energy(0, 1) == 1 && Sculpt.energy(1, 9) == 0 && Sculpt.energy(0, 95) == 10);

        // Rivers.
        Sculpt.River dry = Sculpt.river(0, 0, 40, 0, 1, Sculpt.NONE, (x, z) -> 90 - Math.floorDiv(x, 8));
        check("a spring fills a river that never meets the sea", dry.no().isEmpty() && dry.spring());
        int last = Integer.MIN_VALUE;
        boolean down = true, inBanks = true;
        for (Sculpt.Cut c : dry.cuts()) if (c.z() == 0) {
            down &= c.water() >= last;
            last = c.water();
        }
        for (Sculpt.Cut c : dry.cuts()) inBanks &= c.water() <= 90 - Math.floorDiv(c.x(), 8) && c.water() - c.bed() == Sculpt.RIVER_DEPTH;
        check("its water runs down from the head and stays in its banks", down && inBanks);
        check("either end may come first", Sculpt.river(40, 0, 0, 0, 1, Sculpt.NONE, (x, z) -> 90 - Math.floorDiv(x, 8)).cuts().stream().anyMatch(c -> c.x() == 0 && c.water() == 90));
        Sculpt.River over = Sculpt.river(0, 0, 40, 0, 1, Sculpt.NONE, (x, z) -> x >= 18 && x <= 22 ? 78 : 70);
        check("it cuts through a hill and never climbs it", over.no().isEmpty() && over.cuts().stream().allMatch(c -> c.water() == 70));
        check("but not one too high", Sculpt.river(0, 0, 40, 0, 1, Sculpt.NONE, (x, z) -> x >= 18 && x <= 22 ? 90 : 70).no().equals(Optional.of(Sculpt.NoRiver.HILL)));
        Sculpt.River sea = Sculpt.river(0, 0, 30, 0, 2, 62, (x, z) -> x < 10 ? 55 : 66);
        check("the sea fills one that reaches it, at its own height", sea.no().isEmpty() && !sea.spring() && sea.cuts().stream().allMatch(c -> c.water() == 62)
                && sea.cuts().stream().anyMatch(c -> c.x() == 5 && c.bed() == 55) && sea.cuts().stream().anyMatch(c -> c.x() == 25 && c.bed() == 60));
        check("each column is cut once", sea.cuts().stream().map(c -> c.x() + "," + c.z()).distinct().count() == sea.cuts().size());
        check("a river has a shortest and a longest", Sculpt.river(0, 0, 3, 0, 1, Sculpt.NONE, (x, z) -> 70).no().equals(Optional.of(Sculpt.NoRiver.SHORT))
                && Sculpt.river(0, 0, 65, 0, 1, Sculpt.NONE, (x, z) -> 70).no().equals(Optional.of(Sculpt.NoRiver.LONG))
                && Sculpt.river(0, 0, 64, 0, 1, Sculpt.NONE, (x, z) -> 70).no().isEmpty());
        check("and needs ground all the way", Sculpt.river(0, 0, 30, 0, 1, Sculpt.NONE, (x, z) -> x == 12 ? Sculpt.NONE : 70).no().equals(Optional.of(Sculpt.NoRiver.NO_GROUND)));
        check("both tools open at rank 3", ShipPart.SHAPER.unlock.equals("rank3") && ShipPart.RIVER_LINE.unlock.equals("rank3"));
    }

    /** The Tinter's squares and choices, and the colours of a Living planet. */
    static void sanctuary() {
        check("only a Living planet can be a sanctuary", java.util.Arrays.stream(TerraRules.Stage.values()).allMatch(s ->
                Sanctuary.refusal(true, false, false, s).isEmpty() == (s == TerraRules.Stage.LIVING)));
        check("one for each town", Sanctuary.refusal(true, true, false, TerraRules.Stage.LIVING).orElse(null) == Sanctuary.Refusal.HAS_ONE);
        check("and one town for each", Sanctuary.refusal(true, false, true, TerraRules.Stage.LIVING).orElse(null) == Sanctuary.Refusal.TAKEN);
        check("the town's leaders decide", Sanctuary.refusal(false, false, false, TerraRules.Stage.LIVING).orElse(null) == Sanctuary.Refusal.NOT_LEAD);
        Sanctuary s = Sanctuary.declare("p", 7);
        check("it starts empty, with no visitors owed", s.species() == 0 && s.since() == 7 && s.visited() == 7 && Sanctuary.takings(0, 9) == 0);
        for (int i = 0; i < 20; i++) {
            s = s.with("a" + i, new Sanctuary.Resident("kind" + i, "Kind " + i, "from" + i / 5));
            int n = i + 1;
            check(n + " species", s.species() == n && s.counted() == n && Sanctuary.tier(n) == (n >= 20 ? 3 : n >= 10 ? 2 : n >= 5 ? 1 : 0));
        }
        Sanctuary all = s;
        check("the same creature twice is no news", all.with("a0", new Sanctuary.Resident("kind0", "Kind 0", "from0")) == all && all.without("nobody") == all);
        check("a lone one and a pair are spared", all.spared("a0") && all.with("b", new Sanctuary.Resident("kind0", "Kind 0", "")).spared("a0"));
        Sanctuary three = all.with("b", new Sanctuary.Resident("kind0", "Kind 0", "")).with("c", new Sanctuary.Resident("kind0", "Kind 0", ""));
        check("a third is not, nor one that doesn't live there", !three.spared("a0") && !three.spared("nobody"));
        check("the board counts each kind and keeps where the first came from", three.kinds().size() == 20 && three.kinds().get(0).equals(new Sanctuary.Kind("kind0", "Kind 0", "from0", 3)));
        check("one that leaves is counted no more", three.without("b").count("kind0") == 2 && all.without("a0").species() == 19);
        Sanctuary six = all.with("d", new Sanctuary.Resident("kind20", "Kind 20", "from0"));
        check("a sixth from one world doesn't count", six.species() == 21 && six.from("from0") == 6 && six.counted() == 20);
        java.util.Map<String, Sanctuary.Resident> many = new java.util.HashMap<>();
        for (int i = 0; i < Sanctuary.ROOM; i++) {
            check("room for one more at " + i, Sanctuary.full(many, "k" + i % 4).isEmpty());
            many.put("m" + i, new Sanctuary.Resident("k" + i % 4, "", ""));
            if (i == Sanctuary.ROOM - 2) check("twelve of a kind is the most", Sanctuary.full(many, "k0").orElse(null) == Sanctuary.Full.SPECIES);
        }
        check("and forty-eight in all", Sanctuary.full(many, "new").orElse(null) == Sanctuary.Full.PLANET);
        check("the next milestone", Sanctuary.next(0) == 5 && Sanctuary.next(5) == 10 && Sanctuary.next(19) == 20 && Sanctuary.next(20) == 20);
        check("visitors pay by milestone and by empire, up to a limit", Sanctuary.takings(4, 3) == 0 && Sanctuary.takings(5, 1) == 100 && Sanctuary.takings(20, 2) == 600
                && Sanctuary.takings(20, 100) == 3 * Sanctuary.VISIT_PAYS * Sanctuary.VISITORS && Sanctuary.takings(20, 0) == 0);
        check("the badge's tiers are the milestones", Badges.get("sanctuary_species").orElseThrow().tiers().equals(Sanctuary.MILESTONES));
        loadTemperaments();
        check("those who come are real temperaments", Temperament.REGISTRY.all().keySet().containsAll(Sanctuary.CURIOUS));
    }

    static void colouring() {
        for (int radius = Sculpt.SMALLEST; radius <= Sculpt.LARGEST; radius++) {
            var cells = Sculpt.cells(-13, 21, radius, 4);
            int r = radius;
            check("the Tinter reaches as far as the Shaper at " + r, !cells.isEmpty() && cells.stream().allMatch(c -> Math.floorMod(c[0], 4) == 0 && Math.floorMod(c[1], 4) == 0
                    && Math.hypot(c[0] + 2 + 13, c[1] + 2 - 21) <= r + 1) && cells.stream().map(c -> c[0] + "," + c[1]).distinct().count() == cells.size());
        }
        Sculpt.Allowance mine = new Sculpt.Allowance();
        int painted = 0;
        for (long t = 0; t < 200; t++) if (mine.left(t) > 0) {
            mine.spend(16);
            painted += 16;
        }
        check("squares of 16 columns keep to 200 columns a second", painted <= 2016 && painted >= 1990);
        for (dev.primordia.core.voyage.TerraLook look : dev.primordia.core.voyage.TerraLook.values()) {
            var one = look.allowed(1);
            var three = look.allowed(3);
            check(look + " allows more with each level, and never moves what it had", look.allowed(0).isEmpty() && !one.isEmpty() && look.allowed(2).size() >= one.size() && three.size() > one.size()
                    && three.subList(0, one.size()).equals(one) && three.stream().distinct().count() == three.size() && three.size() < 16);
        }
        var own = new dev.primordia.core.galaxy.PlanetSky(0x78A7FF, 0xC0D8FF, 0x3F76E4, 0x050533);
        check("no strength leaves a planet its own colours", PlanetTint.NONE.over(own).equals(own) && new PlanetTint(0, 0, 0).none());
        var red = new PlanetTint(0, 120, 100).over(own);
        check("a sky turns red and water green", (red.sky() >> 16 & 0xFF) > (red.sky() & 0xFF) && (red.water() >> 8 & 0xFF) > (red.water() & 0xFF));
        check("strength is how far it goes", (new PlanetTint(0, 120, 50).over(own).sky() & 0xFF) > (red.sky() & 0xFF));
        check("what a client sends is kept in bounds", PlanetTint.decode("725,-10,400").equals(Optional.of(new PlanetTint(5, 350, 100))) && PlanetTint.decode("1,2").isEmpty() && PlanetTint.decode("a,b,c").isEmpty()
                && PlanetTint.decode(new PlanetTint(285, 160, 70).encode()).equals(Optional.of(new PlanetTint(285, 160, 70))));
        check("only a team alone on a Living planet chooses", PlanetTint.refusal(TerraRules.Stage.LIVING, false, false).isEmpty() && PlanetTint.refusal(TerraRules.Stage.LIVING, true, true).equals(Optional.of(PlanetTint.Refusal.SHARED))
                && PlanetTint.refusal(TerraRules.Stage.SETTLED, false, false).equals(Optional.of(PlanetTint.Refusal.NOT_LIVING))
                && PlanetTint.refusal(TerraRules.Stage.LIVING, false, true).equals(Optional.of(PlanetTint.Refusal.TODAY)));
    }

    /** Heights along the disc's radius after some passes of the brush. */
    private static int[] heights(Sculpt.Mode mode, int radius, int passes, Sculpt.Ground start) {
        java.util.Map<String, Integer> now = new java.util.HashMap<>();
        Sculpt.Ground ground = (x, z) -> now.getOrDefault(x + "," + z, start.at(x, z));
        for (int pass = 0; pass < passes; pass++) {
            java.util.Map<String, Integer> next = new java.util.HashMap<>(now);
            for (int[] c : Sculpt.disc(radius)) next.put(c[0] + "," + c[1], ground.at(c[0], c[1]) + Sculpt.change(mode, c[0], c[1], radius, pass, 60, ground));
            now.putAll(next);
        }
        int[] out = new int[radius + 1];
        for (int i = 0; i <= radius; i++) out[i] = ground.at(i, 0);
        return out;
    }

    /** The bay slots creatures take. */
    static void specimens() {
        check("small, middling and large take 3, 6 and 9", SpecimenRules.slots(0.6, 0.7) == 3 && SpecimenRules.slots(1.4, 1.6) == 6 && SpecimenRules.slots(0.9, 2.6) == 9);
        check("the taller side counts", SpecimenRules.slots(0.5, 1.5) == 6);
        check("slots add up", SpecimenRules.used(List.of(3, 6, 9)) == 18 && SpecimenRules.used(List.of()) == 0);
        check("items keep what creatures leave", SpecimenRules.itemSlots(27, 0, 9) == 18 && SpecimenRules.itemSlots(9, 0, 9) == 0 && SpecimenRules.itemSlots(9, 0, 18) == 0);
        check("creatures fill the pens first", SpecimenRules.itemSlots(27, 9, 9) == 27 && SpecimenRules.itemSlots(27, 9, 12) == 24);
        check("a creature fits beside the cargo", SpecimenRules.fits(9, 0, 3, 3, 3) && !SpecimenRules.fits(9, 0, 3, 4, 3));
        check("none fits a ship with no hold", !SpecimenRules.fits(0, 0, 0, 0, 3) && SpecimenRules.fits(0, 9, 0, 0, 3));
    }

    /** The Gloam's raids: how often, what stops one, what it takes and what beating them brings. */
    static void gloamRaids() {
        var one = Map.of("a", 1);
        var two = Map.of("a", 2);
        int near = 0, far = 0;
        for (long day = 0; day < 4000; day++) {
            if (dev.primordia.core.voyage.GloamRules.comes(3, "town", day, one).isPresent()) near++;
            if (dev.primordia.core.voyage.GloamRules.comes(3, "town", day, two).isPresent()) far++;
        }
        check("one dawn in four a hop away, one in eight at two: " + near + ", " + far, near > 850 && near < 1150 && far > 400 && far < 600);
        check("never further away", dev.primordia.core.voyage.GloamRules.comes(3, "town", 1, Map.of("a", 0)).isEmpty());
        check("three hold them, one of it soldiers or a hero", dev.primordia.core.voyage.GloamRules.holds(3, 1) && !dev.primordia.core.voyage.GloamRules.holds(5, 0) && !dev.primordia.core.voyage.GloamRules.holds(2, 2));
        check("turrets alone only halve the loss", dev.primordia.core.voyage.GloamRules.loss(16, 5, 0, false, 10) == 2 && dev.primordia.core.voyage.GloamRules.loss(16, 0, 0, false, 10) == 4 && dev.primordia.core.voyage.GloamRules.loss(16, 3, 1, false, 10) == 0);
        check("three wins thin a stop", dev.primordia.core.voyage.GloamRules.thinned(3, 2) == 3 && dev.primordia.core.voyage.GloamRules.thinned(3, 3) == 2 && dev.primordia.core.voyage.GloamRules.thinned(1, 9) == 1);
        check("they come to Living land too", Threats.at(Threats.Kind.GLOAM, TerraRules.Stage.LIVING) == Threats.Kind.GLOAM && Threats.comes(Threats.Kind.GLOAM, TerraRules.Stage.LIVING, 7, "p", 1, 3));
    }

    /** Haulers at a colony: a vent each, four at work, and none on a vent a Works has. */
    static void hauling() {
        var spice = dev.primordia.core.voyage.HaulRules.Job.SPICE;
        var minerals = dev.primordia.core.voyage.HaulRules.Job.MINERALS;
        java.util.function.BiFunction<dev.primordia.core.voyage.HaulRules.Job, Integer, dev.primordia.core.voyage.HaulRules.Hauler> of = dev.primordia.core.voyage.HaulRules.Hauler::new;
        check("a hold brings 1 to 3", dev.primordia.core.voyage.HaulRules.brings(0) == 0 && dev.primordia.core.voyage.HaulRules.brings(3) == 1 && dev.primordia.core.voyage.HaulRules.brings(18) == 2 && dev.primordia.core.voyage.HaulRules.brings(54) == 3);
        check("a vent each", dev.primordia.core.voyage.HaulRules.haul(List.of(of.apply(spice, 27), of.apply(spice, 27)), 1, true, 20).equals(new dev.primordia.core.voyage.HaulRules.Haul(3, 0)));
        check("four at work", dev.primordia.core.voyage.HaulRules.haul(java.util.Collections.nCopies(6, of.apply(minerals, 9)), 0, true, 0).equals(new dev.primordia.core.voyage.HaulRules.Haul(0, 4)));
        check("no mineral, none hauled", dev.primordia.core.voyage.HaulRules.haul(List.of(of.apply(minerals, 9), of.apply(spice, 9)), 3, false, 20).equals(new dev.primordia.core.voyage.HaulRules.Haul(1, 0)));
        java.util.function.IntUnaryOperator full = made -> dev.primordia.core.voyage.HaulRules.haul(java.util.Collections.nCopies(4, of.apply(spice, 27)), 4, true, made).spice();
        check("half of what the colony makes, and never over 8", full.applyAsInt(0) == 0 && full.applyAsInt(1) == 0 && full.applyAsInt(7) == 3 && full.applyAsInt(16) == 8 && full.applyAsInt(60) == 8);
        check("each is sent to a vent of its own, and the rest stand by", java.util.Arrays.equals(dev.primordia.core.voyage.HaulRules.sent(List.of(of.apply(spice, 0), of.apply(spice, 9), of.apply(minerals, 9), of.apply(spice, 9), of.apply(spice, 9)), 2, true),
                new int[]{dev.primordia.core.voyage.HaulRules.STANDS_BY, 0, dev.primordia.core.voyage.HaulRules.DIGGING, 1, dev.primordia.core.voyage.HaulRules.STANDS_BY}));
        var free = dev.primordia.core.voyage.HaulRules.free(List.of(new int[]{500, 0}, new int[]{0, 40}, new int[]{200, 0}), List.of(new int[]{0, 0}), 0, 0);
        check("a Works keeps its own vent, and the nearest of the others is first", free.size() == 2 && free.get(0)[0] == 200);
    }

    /** Soldiers at a colony: who fits, what they hold and what they eat. */
    static void posts() {
        check("twelve fit, those on the way among them", dev.primordia.core.voyage.PostRules.room(3, 4) == 5 && dev.primordia.core.voyage.PostRules.room(12, 3) == 0);
        check("four Guards are a Turret", dev.primordia.core.voyage.PostRules.turrets(3.9) == 0 && dev.primordia.core.voyage.PostRules.turrets(4) == 1 && dev.primordia.core.voyage.PostRules.turrets(12) == 3);
        check("4 on a one-row world cost 1 spice", dev.primordia.core.voyage.PostRules.meal(0, 64, 1, 4, 10).equals(new dev.primordia.core.voyage.PostRules.Meal(0, 1, true)));
        check("12 on a Living world cost 3", dev.primordia.core.voyage.PostRules.meal(0, 64, 3, 12, 10).equals(new dev.primordia.core.voyage.PostRules.Meal(0, 3, true)));
        check("the store goes first, and what grew is kept up to its room", dev.primordia.core.voyage.PostRules.meal(63, 64, 3, 1, 10).equals(new dev.primordia.core.voyage.PostRules.Meal(64, 0, true)));
        check("a store over its room isn't thrown away", dev.primordia.core.voyage.PostRules.meal(100, 64, 1, 1, 0).food() == 100);
        check("too little of both: the spice stays and they are hungry", dev.primordia.core.voyage.PostRules.meal(5, 64, 0, 12, 5).equals(new dev.primordia.core.voyage.PostRules.Meal(0, 0, false)));
    }

    /** The Rift and Heart drives: a badge puts one on sale, allies give it, and a hundred stars give the Rift drive to anyone. */
    static void driveLicences() {
        var rift = dev.primordia.core.voyage.DriveLicences.RIFT;
        var heart = dev.primordia.core.voyage.DriveLicences.HEART;
        java.util.function.BiFunction<Integer, Integer, java.util.function.ToIntFunction<String>> tiers = (stars, allies) -> b -> b.equals("star_charted") ? stars : b.equals("alliance") ? allies : 0;
        check("a new pilot has neither, nor can buy one", dev.primordia.core.voyage.DriveLicences.given(tiers.apply(1, 0)).isEmpty() && !rift.onSale(tiers.apply(1, 0)));
        check("25 stars put the Rift drive on sale", rift.stars() == 25 && rift.onSale(tiers.apply(2, 0)) && !rift.given(tiers.apply(2, 0)) && !heart.onSale(tiers.apply(2, 0)));
        check("one alliance gives nothing, three the Rift drive", dev.primordia.core.voyage.DriveLicences.given(tiers.apply(0, 1)).isEmpty() && dev.primordia.core.voyage.DriveLicences.given(tiers.apply(0, 2)).equals(Set.of("ring4")));
        check("they cost 20,000 and 60,000", rift.price() == 20_000 && heart.price() == 60_000);
        check("whoever had them for fewer keeps them", dev.primordia.core.voyage.DriveLicences.oldGifts(0).isEmpty() && dev.primordia.core.voyage.DriveLicences.oldGifts(2).equals(java.util.List.of("ring4"))
                && dev.primordia.core.voyage.DriveLicences.oldGifts(3).equals(java.util.List.of("ring4", "ring5")));
        check("so do 100 stars, for a pilot at war with everyone, and they put the Heart drive on sale", dev.primordia.core.voyage.DriveLicences.given(tiers.apply(3, 0)).equals(Set.of("ring4")) && heart.onSale(tiers.apply(3, 0)));
        check("eight alliances give both", dev.primordia.core.voyage.DriveLicences.given(tiers.apply(0, 3)).equals(Set.of("ring4", "ring5")));
        check("the Shipyard says how", dev.primordia.core.voyage.ShipRules.howFound("ring4").contains("25 stars") && dev.primordia.core.voyage.ShipRules.howFound("ring4").contains("3 alliances") && dev.primordia.core.voyage.ShipRules.howFound("ring5").contains("8 alliances"));
        Set<String> old = new java.util.HashSet<>(Set.of("ring2", "landed:primordia:hush", "oldmark:primordia:hush", "oldmark:primordia:selke", "oldmark:primordia:scald", "oldmark:primordia:brumal"));
        check("four old marks weren't enough", !dev.primordia.core.voyage.DriveLicences.hadOpened(old, "primordia:kiln", 7));
        old.add("oldmark:primordia:loft");
        check("five were", dev.primordia.core.voyage.DriveLicences.hadOpened(old, "primordia:kiln", 7));
        check("or all there were, in a world with fewer", dev.primordia.core.voyage.DriveLicences.hadOpened(Set.of("oldmark:a", "oldmark:b"), "primordia:kiln", 2)
                && !dev.primordia.core.voyage.DriveLicences.hadOpened(Set.of(), "primordia:kiln", 0));
        check("a very small galaxy asks for half its stars, any other for a hundred", dev.primordia.core.voyage.DriveLicences.lastStars(100) == 50
                && dev.primordia.core.voyage.DriveLicences.lastStars(300) == 100
                && rift.given(dev.primordia.core.voyage.DriveLicences.tiers(tiers.apply(2, 0), 50, 50)) && !rift.given(dev.primordia.core.voyage.DriveLicences.tiers(tiers.apply(2, 0), 49, 50)));
        check("and so was lighting it", dev.primordia.core.voyage.DriveLicences.hadOpened(Set.of("oldmark:primordia:kiln"), "primordia:kiln", 7));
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
