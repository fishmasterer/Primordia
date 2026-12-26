package dev.primordia.core;

import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlace;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldScore;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Dependency-free checks for the battlefields (docs/battlefields.md). Run with {@code ./gradlew fieldTests}. */
public final class FieldTests {
    private static final AtomicInteger passed = new AtomicInteger(), failed = new AtomicInteger();

    public static void main(String[] args) {
        fit();
        same();
        sides();
        System.out.println("Field tests: " + passed + " passed, " + failed + " failed");
        if (failed.get() > 0) System.exit(1);
    }

    /** Every kind of land, flat to hilly, open to wooded, dry and with water, comes out fit to fight on. */
    private static void fit() {
        List<FieldPlace> places = new ArrayList<>();
        for (FieldLand land : FieldLand.values()) for (int i = 0; i < 8; i++) places.add(new FieldPlace(land, i % 4 / 3.0, i % 3 == 0, i % 5 / 4.0, 9001 + i * 7919L));
        Set<FieldPlan.Form> met = ConcurrentHashMap.newKeySet();
        places.parallelStream().forEach(place -> {
            FieldPlan p = FieldPlan.of(place);
            met.add(p.form());
            String who = place + " " + p.form();
            check(FieldScore.of(p).faults().isEmpty(), who + ": " + FieldScore.of(p).faults());
            check(p.features().size() >= 2, who + " has ground worth holding");
            check(Math.hypot(p.features().getFirst().x(), p.features().getFirst().z()) < 40 || p.form() == FieldPlan.Form.SHORE, who + " has something in the middle");
            boolean clear = true;
            for (int x = -160; x < 160; x += 16) for (int z = -160; z < 160; z += 16) for (FieldPlan.Tree t : p.trees(x, z)) clear &= !zone(p, t.x(), t.z());
            check(clear, who + ": no tree stands in a zone");
            for (int x = -140; x <= 140; x += 7) for (int z = -140; z <= 140; z += 7) if (zone(p, x, z)) clear &= p.pieces(x, z).stream().noneMatch(b -> b.up() > 1);
            check(clear, who + ": nothing is built in a zone");
            // Neighbouring battlefields share a world, so all end at one height.
            check(p.ground(511, 40) == p.ground(-512, 40) && p.ground(511, 40) == FieldPlan.WATER + 6, who + " ends level");
        });
        check(met.equals(EnumSet.allOf(FieldPlan.Form.class)), "every form is met: " + met);
    }

    private static boolean zone(FieldPlan p, int x, int z) {
        for (FieldSide s : FieldSide.values()) for (FieldSize size : FieldSize.values()) {
            int out = x * s.x + z * s.z - size.between / 2, side = x * s.z + z * s.x;
            if (p.open(s) && out >= 0 && out < FieldSize.ZONE_DEEP && Math.abs(side) <= FieldSize.ZONE_HALF) return true;
        }
        return false;
    }

    /** One place has one battlefield, however often it is asked for. */
    private static void same() {
        FieldPlace place = new FieldPlace(FieldLand.FOREST, 0.6, false, 0.7, 42);
        FieldPlan a = FieldPlan.of(place), b = FieldPlan.of(place), c = FieldPlan.of(new FieldPlace(FieldLand.FOREST, 0.6, false, 0.7, 43));
        boolean same = a.features().equals(b.features()), other = false;
        for (int x = -300; x < 300; x += 13) for (int z = -300; z < 300; z += 13) {
            same &= a.ground(x, z) == b.ground(x, z) && a.pieces(x, z).equals(b.pieces(x, z));
            other |= a.ground(x, z) != c.ground(x, z);
        }
        check(same && a.trees(-64, 32).equals(b.trees(-64, 32)), "the same place gives the same ground");
        check(other, "another place gives other ground");
    }

    private static void sides() {
        check(FieldSide.from(5, -60) == FieldSide.NORTH && FieldSide.from(-70, 20) == FieldSide.WEST, "a side is where a party came from");
        check(FieldSide.EAST.across() == FieldSide.WEST && FieldSide.NORTH.across() == FieldSide.SOUTH, "sides face each other");
        FieldPlan shore = FieldPlan.of(new FieldPlace(FieldLand.COAST, 0.3, true, 0.3, 5));
        int open = 0;
        for (FieldSide s : FieldSide.values()) {
            if (shore.open(s)) open++;
            check(shore.open(shore.side(s.x * 50, s.z * 50)), "nobody deploys in the sea");
        }
        check(open == 2, "a shore is fought along");
        check(FieldSize.of(39) == FieldSize.SMALL && FieldSize.of(80) == FieldSize.MEDIUM && FieldSize.of(81) == FieldSize.LARGE, "size follows the armies");
    }

    private static void check(boolean ok, String what) {
        if (ok) passed.incrementAndGet();
        else {
            failed.incrementAndGet();
            System.out.println("FAILED: " + what);
        }
    }
}
