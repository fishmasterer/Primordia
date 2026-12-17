package dev.primordia.core;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.VoyageRules;

import java.util.Optional;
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
