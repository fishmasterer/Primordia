package dev.primordia.core.vanilla;

import java.util.List;

/** The pure rules of the vanilla bridges borrowed from other mods (docs/vanilla-bridges.md). */
public final class VanillaBridgeTests {
    private VanillaBridgeTests() {}

    private static int passed, failed;

    public static void main(String[] args) {
        wayLines();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    private static void wayLines() {
        check(WayLines.point(0, -10).equals("N"), "north is -z");
        check(WayLines.point(10, 0).equals("E"), "east is +x");
        check(WayLines.point(10, 10).equals("SE"), "south-east");
        check(WayLines.point(-10, -10).equals("NW"), "north-west");
        var nest = new WayLines.Place("Nest", 120, 0, true);
        check(WayLines.line(nest, 0, 0).equals("Nest 120 E"), "a line reads name, distance, point: " + WayLines.line(nest, 0, 0));
        check(WayLines.line(nest, 118, 2).equals("Nest here"), "a place beside the sign is here");
        var longName = new WayLines.Place("Thundering Hooves", 0, -3000, false);
        String l = WayLines.line(longName, 0, 0);
        check(l.length() <= WayLines.WIDTH && l.endsWith(" 3000 N"), "a long name is cut to fit: " + l);
        var met = List.of(new WayLines.Place("Far", 900, 0, false), new WayLines.Place("Near", 50, 0, false),
                new WayLines.Place("Mid", 300, 0, false), new WayLines.Place("Edge", 1200, 0, false));
        var own = List.of(new WayLines.Place("Totem", 2000, 0, true), new WayLines.Place("Nest", 600, 0, true));
        var all = new java.util.ArrayList<WayLines.Place>(met);
        all.addAll(own);
        var picked = WayLines.pick(all, 0, 0);
        check(picked.size() == WayLines.LINES, "four lines at most");
        check(picked.get(0).name().equals("Nest") && picked.get(1).name().equals("Totem"), "your own places first, nearest first");
        check(picked.get(2).name().equals("Near") && picked.get(3).name().equals("Mid"), "then the nearest places met");
    }
}
