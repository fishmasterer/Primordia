package dev.primordia.core;

import dev.primordia.core.voyage.DockRules;
import dev.primordia.core.voyage.DockRules.Port;
import dev.primordia.core.voyage.DockRules.Pose;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Yards;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Dependency-free checks for docking: two ships' openings meet face to face with no hull in the other. Run with {@code ./gradlew dockTests}. */
public final class DockTests {
    private static int passed, failed;

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    public static void main(String[] args) {
        List<ShipLayout> mine = new ArrayList<>(), theirs = new ArrayList<>();
        for (Hull h : Hull.values()) mine.add(ShipLayout.starter(h));
        Random r = new Random(4);
        for (int i = 0; i < 12; i++) theirs.add(i % 2 == 0 ? Yards.corsair(r) : Yards.gloam(r));
        double longest = 0;
        for (ShipLayout a : mine) {
            Port by = DockRules.port(a, ModuleKind.COLLAR).orElseThrow();
            for (ShipLayout b : mine) longest = Math.max(longest, meets(a, by, b, DockRules.port(b, ModuleKind.COLLAR).orElseThrow(), 37));
            for (ShipLayout b : theirs) {
                check(Rooms.of(b).entry() != null, "A Corsair's ship has a way in: " + b.name());
                longest = Math.max(longest, meets(a, by, b, DockRules.port(b, ModuleKind.BAY_DOOR).orElseThrow(), -110));
            }
        }
        System.out.println("Longest sleeve: " + longest);
        check(longest <= 8, "The ships are really side by side, never at the ends of a long tube: " + longest);

        ShipDoor.Frame berth = new ShipDoor.Frame(100, 64, -20, 0, 1);
        Port by = DockRules.port(mine.get(0), ModuleKind.COLLAR).orElseThrow();
        Port at = by.placed(DockRules.meet(by, Port.of(berth), DockRules.LEAST));
        check(Math.abs(at.x() - 100) < 1e-6 && Math.abs(at.z() + 20 - DockRules.LEAST) < 1e-6 && Math.abs(at.y() - 65.3) < 1e-6 && Math.abs(at.oz() + 1) < 1e-6, "A ship lies at a berth with its collar before the doorway");

        Pose a = new Pose(0, 0, 0, 170), b = new Pose(10, 4, 0, -170);
        check(a.towards(b, 0).equals(a) && a.towards(b, 1).equals(b), "It starts where it was and ends where it should");
        check(Math.abs(a.towards(b, 0.5).yaw() - 180) < 1e-3, "It turns the short way");
        check(DockRules.ticks(a, a) == DockRules.SOONEST && DockRules.ticks(a, new Pose(900, 0, 0, 0)) == DockRules.LATEST, "It takes one to four seconds");
        System.out.println("Dock tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Lays one ship at another that lies anyhow, and returns the sleeve's length. */
    private static double meets(ShipLayout a, Port by, ShipLayout b, Port to, float yaw) {
        double gap = DockRules.gap(a, by, b, to);
        Port there = to.placed(new Pose(500, 80, -300, yaw)), here = by.placed(DockRules.meet(by, there, gap));
        double dx = here.x() - there.x(), dz = here.z() - there.z();
        check(Math.abs(here.ox() + there.ox()) < 1e-4 && Math.abs(here.oz() + there.oz()) < 1e-4, "They face each other: " + a.name() + " and " + b.name());
        check(Math.abs(dx * there.ox() + dz * there.oz() - gap) < 1e-3 && Math.abs(dx * there.oz() - dz * there.ox()) < 1e-3 && Math.abs(here.y() - there.y()) < 1e-6,
                "Straight before each other: " + a.name() + " and " + b.name());
        return gap;
    }
}
