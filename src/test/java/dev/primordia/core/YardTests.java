package dev.primordia.core;

import dev.primordia.core.civ.war.SquareRanks;
import dev.primordia.core.civ.war.YardRanks;
import dev.primordia.core.civ.war.YardRanks.Kind;
import dev.primordia.core.tribe.CampShots;

import java.util.ArrayList;
import java.util.List;

/** Where troops stand for the Party screen: nobody in anybody else, everybody in the picture, however many there are. */
public final class YardTests {
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        double[] middle = {10.5, 64, -3.5}, dir = {0, 1};
        for (double size : new double[] {0.6, 1.2, 2, 5}) for (int kinds = 0; kinds <= 4; kinds++) for (int named = 0; named <= 6; named++) for (int count : new int[] {1, 3, 5, 200}) {
            List<Kind> who = new ArrayList<>(), troops = new ArrayList<>();
            for (int i = 0; i < named; i++) who.add(new Kind("n" + i, 1, size));
            for (int i = 0; i < kinds; i++) troops.add(new Kind("k" + i, count, size));
            YardRanks.Side side = YardRanks.side(who, troops);
            String of = size + " " + kinds + " " + named + " " + count;
            check(side.at().size() == Math.min(kinds, YardRanks.KINDS) + Math.min(named, YardRanks.NAMED), "A place for each that fits: " + of);
            List<double[]> all = side.at().values().stream().flatMap(List::stream).toList();
            for (int a = 0; a < all.size(); a++) {
                check(all.get(a)[1] > 1 && all.get(a)[1] < side.end(), "On its own side of the way: " + of);
                for (int b = 0; b < a; b++) check(Math.hypot(all.get(a)[0] - all.get(b)[0], all.get(a)[1] - all.get(b)[1]) > 0.45 + 0.4 * Math.min(size, YardRanks.LARGEST), "Nobody stands in anybody: " + of);
            }
            for (double aspect : new double[] {4 / 3.0, 16 / 9.0, 32 / 9.0}) {
                CampShots.Shot s = YardRanks.shot(middle, dir, side.end(), aspect);
                for (boolean right : new boolean[] {false, true}) for (double[] at : all) {
                    double[] p = YardRanks.spot(middle, dir, at, right, 0);
                    double fx = s.at()[0] - s.eye()[0], fy = s.at()[1] - s.eye()[1], fz = s.at()[2] - s.eye()[2], len = Math.sqrt(fx * fx + fy * fy + fz * fz);
                    double ahead = ((p[0] - s.eye()[0]) * fx + (p[1] - s.eye()[1]) * fy + (p[2] - s.eye()[2]) * fz) / len;
                    check(ahead > 2 && Math.abs(p[0] - middle[0]) < ahead * Math.tan(Math.toRadians(s.fov() / 2)) * aspect, "In the picture at " + aspect + ": " + of);
                }
            }
        }
        check(YardRanks.bodies(200, 1) == YardRanks.BODIES && YardRanks.bodies(3, 1) == 3, "A few stand for many");
        for (double size : new double[] {0.6, 1.2, 2, 5}) for (int groups = 1; groups <= 4; groups++) for (int each = 0; each <= 3; each++) for (int along = 0; along <= groups * each; along++) square(middle, dir, size, groups, each, along);
        System.out.println("YardTests: " + checks + " checks passed");
    }

    /** The Recruits screen: so many who offer troops, each with so many recruits, of whom so many come along. */
    private static void square(double[] middle, double[] dir, double size, int groups, int each, int along) {
        List<SquareRanks.Group> all = new ArrayList<>();
        List<SquareRanks.One> with = new ArrayList<>();
        for (int g = 0; g < groups; g++) {
            List<SquareRanks.One> recruits = new ArrayList<>();
            for (int r = 0; r < each; r++) {
                recruits.add(new SquareRanks.One("g" + g + "r" + r, size));
                if (with.size() < along) with.add(new SquareRanks.One("g" + g + "r" + r, size));
            }
            all.add(new SquareRanks.Group(new SquareRanks.One("g" + g, size), recruits));
        }
        SquareRanks.Square q = SquareRanks.stand(all, new SquareRanks.One("you", size), with);
        String of = "square " + size + " " + groups + " " + each + " " + along;
        check(q.at().size() == groups * (each + 1) + 1, "A place for everybody: " + of);
        List<double[]> at = List.copyOf(q.at().values());
        for (int a = 0; a < at.size(); a++) for (int b = 0; b < a; b++) check(Math.hypot(at.get(a)[0] - at.get(b)[0], at.get(a)[1] - at.get(b)[1]) > 0.45 + 0.4 * Math.min(size, YardRanks.LARGEST), "Nobody stands in anybody: " + of);
        for (double aspect : new double[] {4 / 3.0, 16 / 9.0, 32 / 9.0}) {
            CampShots.Shot s = YardRanks.shot(middle, dir, q.half(), aspect);
            for (double[] o : at) {
                double[] p = YardRanks.spot(middle, dir, o, true, 0);
                double fx = s.at()[0] - s.eye()[0], fy = s.at()[1] - s.eye()[1], fz = s.at()[2] - s.eye()[2], len = Math.sqrt(fx * fx + fy * fy + fz * fz);
                double ahead = ((p[0] - s.eye()[0]) * fx + (p[1] - s.eye()[1]) * fy + (p[2] - s.eye()[2]) * fz) / len;
                check(ahead > 2 && Math.abs(p[0] - middle[0]) < ahead * Math.tan(Math.toRadians(s.fov() / 2)) * aspect, "In the picture at " + aspect + ": " + of + " " + o[1]);
            }
        }
    }
}
