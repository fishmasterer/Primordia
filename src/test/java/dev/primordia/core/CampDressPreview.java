package dev.primordia.core;

import dev.primordia.core.tribe.CampDress;

import java.util.List;

/** Prints a camp's plan at each of its four stages, for the offline pictures: {@code wear x z n} and {@code thing kind x z way look}. */
public final class CampDressPreview {
    static final List<CampDress.Hut> HUTS = List.of(
            new CampDress.Hut(5, -9, 9, -5, 7, -4, false), new CampDress.Hut(-10, -4, -6, 0, -5, -2, true), new CampDress.Hut(-7, 6, -3, 10, -5, 5, false),
            new CampDress.Hut(5, 5, 9, 9, 7, 4, false), new CampDress.Hut(-2, -12, 2, -8, 0, -7, false));

    static CampDress.Site site(int huts, int members) { return new CampDress.Site(0, 4, 2, HUTS.subList(0, huts), members, 12345); }

    public static void main(String[] a) {
        int[][] at = {{0, 1}, {1, 4}, {3, 8}, {5, 13}};
        for (int i = 0; i < 4; i++) {
            CampDress.Plan p = CampDress.plan(site(at[i][0], at[i][1]));
            System.out.println("# stage-" + i + " " + p.radius() + " " + at[i][0]);
            p.wear().forEach((c, w) -> System.out.println("wear " + c.x() + " " + c.z() + " " + w));
            for (var t : p.things()) System.out.println("thing " + t.kind() + " " + t.x() + " " + t.z() + " " + t.way() + " " + t.look());
        }
    }
}
