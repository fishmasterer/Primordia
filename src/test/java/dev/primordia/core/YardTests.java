package dev.primordia.core;

import dev.primordia.core.civ.hero.HeroLine;
import dev.primordia.core.civ.rival.EnvoySquare;
import dev.primordia.core.civ.rival.StallShots;
import dev.primordia.core.civ.rival.TalkShots;
import dev.primordia.core.civ.war.CampGround;
import dev.primordia.core.civ.war.SquareRanks;
import dev.primordia.core.civ.war.TakenSquare;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.TroopPage;
import dev.primordia.core.civ.war.TroopTree;
import dev.primordia.core.civ.war.YardRanks;
import dev.primordia.core.civ.war.YardRanks.Kind;
import dev.primordia.core.civ.war.YardSearch;
import dev.primordia.core.tribe.CampShots;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Where troops stand for the Party screen: nobody in anybody else, everybody in the picture, however many there are. */
public final class YardTests {
    private static int checks;
    private static final double[][] WINDOWS = {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {854, 480}, {1280, 360}};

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
        for (boolean right : new boolean[] {false, true}) {
            double[] to = YardRanks.facing(middle, dir, right);
            check((to[0] < middle[0]) == right && to[2] - middle[2] > Math.abs(to[0] - middle[0]), "Each side is turned to the other, and more to the viewer");
        }
        check(YardRanks.bodies(200, 1) == YardRanks.BODIES && YardRanks.bodies(3, 1) == 3, "A few stand for many");
        for (double size : new double[] {0.6, 1.2, 2, 5}) for (int groups = 1; groups <= 4; groups++) for (int each = 0; each <= 3; each++) for (int along = 0; along <= groups * each; along++) square(middle, dir, size, groups, each, along);
        List<TalkShots.Body> bodies = List.of(MAN, MOUSE, DOG, GIRAFFE, CROCODILE, BISON, GIANT);
        for (TalkShots.Body speaker : bodies) for (TalkShots.Body player : bodies) for (double aspect : new double[] {4 / 3.0, 16 / 9.0, 32 / 9.0}) for (boolean fixed : new boolean[] {false, true}) talk(middle, dir, speaker, player, aspect, OUTSIDE, fixed);
        // A Hall of nine by nine with a roof four blocks up, the speaker by its far wall.
        for (TalkShots.Body speaker : List.of(MAN, MOUSE, DOG, GIRAFFE)) for (TalkShots.Body player : bodies) for (double aspect : new double[] {4 / 3.0, 16 / 9.0, 32 / 9.0})
            talk(middle, dir, speaker, player, aspect, new Room(6, 64, -6, 15, 68, 3), false);
        for (double[] window : WINDOWS) for (double half : new double[] {4, 6, 9, 12}) views(middle, dir, half, window[0] / window[1]);
        for (double[] window : WINDOWS) for (double half : new double[] {4, 9}) hidden(half, window[0] / window[1]);
        for (double[] window : WINDOWS) stall(middle, dir, window[0], window[1]);
        for (double[] window : WINDOWS) for (int plots : new int[] {3, 4}) for (double away : new double[] {8, 14, 30, 64}) for (double rise : new double[] {-3, 0, 5}) siege(plots, away, rise, window[0], window[1]);
        for (double[] window : WINDOWS) taken(middle, dir, window[0], window[1]);
        for (double[] window : WINDOWS) for (int n = 0; n <= 14; n++) heroes(middle, dir, n, window[0], window[1]);
        for (double[] window : WINDOWS) {
            for (String land : TroopTree.lands()) tree(TroopTree.of(land), window[0], window[1]);
            for (double size : new double[] {0.4, 1, 2, 4, 9}) one(middle, dir, size, window[0], window[1]);
        }
        for (double[] window : WINDOWS) for (int n = 1; n <= EnvoySquare.MOST; n++) envoys(middle, dir, n, window[0], window[1]);
        check(EnvoySquare.first(7, 20) == 0 && EnvoySquare.first(8, 20) == 8 && EnvoySquare.first(19, 20) == 16 && EnvoySquare.first(0, 0) == 0, "They come in turns");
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
        double[] you = q.at().get("you");
        for (int g = 0; g < groups; g++) {
            double[] who = q.at().get("g" + g);
            if (who[0] < 0) check(Math.abs(who[1] - you[1]) > 0.5 + 0.55 * Math.min(size, YardRanks.LARGEST), "The player hides nobody who offers troops: " + of);
            for (int r = 0; r < each; r++) {
                double[] one = q.at().get("g" + g + "r" + r);
                if (g * each + r >= along && one[0] < 0) check(Math.abs(one[1] - you[1]) > 0.5 + 0.55 * Math.min(size, YardRanks.LARGEST), "The player hides no recruit: " + of);
                if (g * each + r >= along) check(one[1] - who[1] > 0.9 + 0.55 * Math.min(size, YardRanks.LARGEST) || one[1] < who[1], "Whoever offers troops stands apart from them: " + of);
            }
        }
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

    /** Every view of a line-up shows all of it, from one end to the other; the last two are near ones, for where there is no room. */
    private static void views(double[] middle, double[] dir, double half, double aspect) {
        YardSearch.Views views = YardRanks.views(half, aspect);
        for (int v = 0; v < views.count() - 2; v++) for (double deep : new double[] {2.4, -2.2}) for (double side : new double[] {0.5 - half, 0, half - 0.5}) for (double up : new double[] {0, 1.8}) {
            double[] p = CampShots.spot(middle, dir, deep, side), at = on(views.at(middle, dir, v), p[0], p[1] + up, p[2], aspect);
            check(Math.abs(at[0]) < 1.02 && Math.abs(at[1]) < 0.95, "In view " + v + ": " + half + " " + aspect + " " + deep + " " + side + " " + up + ": " + at[0] + " " + at[1]);
        }
    }

    /** Flat ground with blocks on it. */
    private static final class Blocks implements YardSearch.Ground {
        private final Set<List<Integer>> all = new HashSet<>();

        /** Fills all from one corner to the other. */
        Blocks fill(int x, int y, int z, int toX, int toY, int toZ) {
            for (int a = x; a <= toX; a++) for (int b = y; b <= toY; b++) for (int c = z; c <= toZ; c++) all.add(List.of(a, b, c));
            return this;
        }

        /** Everything east of this is a cliff, far over the ground. */
        private double edge = 999;

        private boolean full(double x, double y, double z) { return y < (x < edge ? 64 : 20) || all.contains(List.of((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z))); }

        @Override
        public double floor(double[] at) {
            for (int y = (int) Math.floor(at[1] + 2.6); y > at[1] - 3.4; y--) if (full(at[0], y - 1, at[2])) return y;
            return at[1];
        }

        @Override
        public boolean stands(double[] at) { return full(at[0], at[1] - 0.1, at[2]) && !full(at[0], at[1] + 0.6, at[2]) && !full(at[0], at[1] + 1.6, at[2]); }

        @Override
        public boolean open(double[] a, double[] b) {
            int n = (int) Math.ceil(Math.hypot(Math.hypot(b[0] - a[0], b[1] - a[1]), b[2] - a[2]) * 8);
            for (int i = 0; i <= n; i++) if (full(a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n, a[2] + (b[2] - a[2]) * i / n)) return false;
            return true;
        }
    }

    /** Things in the way of a line-up: it stands, or is seen from, where none of them hides anybody. */
    private static void hidden(double half, double aspect) {
        double[] at = {0.5, 64, 0.5};
        double[][] ways = new double[8][];
        for (int i = 0; i < 8; i++) ways[i] = CampShots.turned(new double[] {0, 1}, i);
        List<YardSearch.Try> here = List.of(new YardSearch.Try(at, 0)), round = new ArrayList<>(here);
        for (double out : new double[] {5, 10, 20, 30}) for (double[] way : ways) round.add(new YardSearch.Try(CampShots.spot(at, way, out, 0), 0.008 * out));
        double[] turns = {0, 0.01, 0.02, 0.03, 0.04, 0.03, 0.02, 0.01};
        YardSearch.Views views = YardRanks.views(half, aspect);
        String of = half + " " + aspect;
        YardSearch.Found open = YardSearch.find(round, ways, turns, half, aspect, null, views, new Blocks());
        // In a very wide window the plain view cuts off the ends of a long line.
        check((open.view() == 0 && open.shown() == 1 || aspect > 3 && open.shown() > 0.95) && open.middle()[0] == at[0] && open.middle()[2] == at[2] && open.dir()[1] == 1, "On open ground they stand where the player is, in the plain view: " + of + " " + open);
        int end = (int) half;
        // The corner of a building before the right end, as the city had it, and a market's roof over the way to the viewer.
        for (Blocks world : List.of(new Blocks().fill(end - 3, 64, 5, end + 8, 75, 16), new Blocks().fill(-6, 67, 5, 6, 67, 9), new Blocks().fill(-20, 64, 5, 20, 66, 5))) {
            YardSearch.Found f = YardSearch.find(round, ways, turns, half, aspect, null, views, world);
            check(f.shown() > 0.97 && YardSearch.clutter(views.at(f.middle(), f.dir(), f.view()), aspect, world) < 0.1, "Nobody is hidden: " + of + " " + f.shown());
        }
        // The bell on a city's square, right before the line.
        Blocks bell = new Blocks().fill(1, 64, 4, 1, 65, 4);
        YardSearch.Found by = YardSearch.find(round, ways, turns, half, aspect, null, views, bell);
        double[] to = {1.5 - by.middle()[0], 4.5 - by.middle()[2]};
        double deep = to[0] * by.dir()[0] + to[1] * by.dir()[1], across = Math.abs(to[0] * by.dir()[1] - to[1] * by.dir()[0]);
        check(across > half - 0.6 || deep < -4 || deep > 6, "Nothing stands before the line or in it: " + of + " " + deep + " " + across);
        Blocks cliff = new Blocks();
        cliff.edge = 2;
        YardSearch.Found edge = YardSearch.find(round, ways, turns, half, aspect, null, views, cliff);
        for (double side : new double[] {0.5 - half, 0, half - 0.5}) for (double d : new double[] {2.4, -2.2}) check(CampShots.spot(edge.middle(), edge.dir(), d, side)[0] < cliff.edge, "Nobody stands in the air beside a cliff: " + of);
        // A low wall before the only place there is, on the only side: seen from higher up.
        YardSearch.Found over = YardSearch.find(here, new double[][] {{0, 1}}, new double[] {0}, half, aspect, null, views, new Blocks().fill(-40, 64, 5, 40, 66, 5));
        check(over.view() != 0 && over.shown() > 0.99, "Seen over a wall: " + of + " " + over.view() + " " + over.shown());
        // A tunnel, where no view shows all of them: still one that shows somebody.
        YardSearch.Found under = YardSearch.find(round, ways, turns, half, aspect, null, views, new Blocks().fill(-40, 64, -40, -4, 72, 40).fill(4, 64, -40, 40, 72, 40).fill(-4, 68, -40, 4, 72, 40));
        check(under != null && under.shown() > 0.2, "In a tunnel: " + of + " " + (under == null ? "none" : under.shown()));
    }

    /** Where a spot is on the screen, from -1 to 1 each way, up and to the right. */
    private static double[] on(CampShots.Shot s, double x, double y, double z, double aspect) {
        double fx = s.at()[0] - s.eye()[0], fy = s.at()[1] - s.eye()[1], fz = s.at()[2] - s.eye()[2], flat = Math.hypot(fx, fz), len = Math.hypot(flat, fy);
        double dx = x - s.eye()[0], dy = y - s.eye()[1], dz = z - s.eye()[2], ahead = (dx * fx + dy * fy + dz * fz) / len;
        double right = (-dx * fz + dz * fx) / flat, up = (dy * flat - (dx * fx + dz * fz) / flat * fy) / len, tall = Math.tan(Math.toRadians(s.fov() / 2)) * ahead;
        check(ahead > 0.3, "Before the viewer");
        return new double[] {right / tall / aspect, up / tall};
    }

    /** A room of open floor with walls and a roof, for the views of a talk. */
    private record Room(double west, double floor, double north, double east, double roof, double south) implements TalkShots.Place {
        boolean in(double[] p) { return p[0] > west && p[0] < east && p[1] >= floor && p[1] < roof && p[2] > north && p[2] < south; }

        @Override
        public boolean open(double[] a, double[] b) { return in(a) && in(b); }

        @Override
        public double[] stand(double[] at, double[] dir) { return new double[] {Math.clamp(at[0], west + 0.4, east - 0.4), at[1], Math.clamp(at[2], north + 0.4, south - 0.4)}; }

        @Override
        public double near(CampShots.Shot s) { return in(s.eye()) ? 0 : 1; }
    }

    private static final Room OUTSIDE = new Room(-999, -999, -999, 999, 999, 999);
    private static final TalkShots.Body MAN = TalkShots.Body.plain(1.8, 0.6), MOUSE = new TalkShots.Body(0.45, 0.35, 0.3, 0.4, 0.1, 0.12), DOG = new TalkShots.Body(1.3, 1.05, 0.7, 0.8, 0.3, 0.35),
            GIRAFFE = new TalkShots.Body(4.2, 3.9, 1.1, 1.1, 0.3, 0.5), CROCODILE = new TalkShots.Body(1, 0.7, 2.4, 2.6, 0.35, 0.7), BISON = new TalkShots.Body(2.6, 2, 1, 1.4, 0.5, 1.4), GIANT = new TalkShots.Body(9, 8, 3, 4, 0.9, 1.6);

    /** Talking to somebody: both faces are in the picture and clear of the words, neither body is before the other's face, and the viewer is in neither. */
    private static void talk(double[] feet, double[] dir, TalkShots.Body speaker, TalkShots.Body player, double aspect, Room room, boolean fixed) {
        TalkShots.Talk t = TalkShots.of(feet, dir, speaker, player, aspect, fixed, room);
        String of = "talk " + speaker + " " + player + " " + aspect + " " + room;
        double[] eye = t.shot().eye();
        check(room.in(eye), "The viewer is in no wall: " + of);
        double last = -2;
        for (TalkShots.Stood q : List.of(t.you(), t.speaker())) {
            double[] f = q.face(), at = on(t.shot(), f[0], f[1], f[2], aspect), top = on(t.shot(), f[0], f[1] + q.body().head(), f[2], aspect);
            check(Math.abs(at[0]) < 0.97 && top[1] < 1 - 2 * TalkShots.TOP + 0.02 && at[1] > 2 * TalkShots.BOTTOM - 1, "Each face is in the picture over the words: " + of + " " + at[0] + " " + at[1]);
            check(at[0] > last, "The player is at the left: " + of);
            last = at[0];
            check(room.in(f), "No head is in a roof or a wall: " + of);
            check(!TalkShots.covers(q == t.you() ? t.speaker() : t.you(), eye, f), "Nobody is before the other's face: " + of);
            check(!TalkShots.within(q, eye, 0.3), "The viewer is in nobody: " + of);
        }
    }

    /** The market in a window of so many fine pixels: every crate, the keeper and the player in it, over the lines at the bottom and under those at the top. */
    private static void stall(double[] middle, double[] dir, double wide, double high) {
        int fits = StallShots.fits(wide);
        double aspect = wide / high;
        for (double lift : new double[] {0, 2, 4.5}) {
            CampShots.Shot s = StallShots.shot(middle, dir, fits, aspect, lift);
            String of = "market " + wide + " by " + high + " from " + lift;
            double last = -2;
            for (boolean cart : new boolean[] {false, true}) for (int i = 0; i < fits; i++) {
                double[] c = StallShots.crate(cart, i, fits), p = CampShots.spot(middle, dir, c[0], c[1]);
                double[] foot = on(s, p[0], p[1] + c[2], p[2], aspect), top = on(s, p[0], p[1] + c[2] + StallShots.CRATE + 0.46, p[2], aspect);
                double y = (1 - foot[1]) / 2 * high, up = (1 - top[1]) / 2 * high, apart = (foot[0] - last) / 2 * wide;
                check(Math.abs(foot[0]) < 0.95 && foot[0] > last, "In the picture, from left to right: " + of + " " + foot[0]);
                check(last < -1 || apart > 27, "Room for a price over each: " + of + " " + apart);
                check(y < high - (wide < 400 ? 102 : 62) && up > (lift > 0 ? 42 : 54), "Between the words: " + of + " " + up + " " + y);
                last = foot[0];
            }
            double[] k = StallShots.keeper(), kp = CampShots.spot(middle, dir, k[0], k[1]), kt = on(s, kp[0], kp[1] + StallShots.KEEPER, kp[2], aspect);
            check(Math.abs(kt[0]) < 0.05 && kt[1] < 0.85, "The keeper is in the middle: " + of);
            double[] y = StallShots.player(fits), yp = CampShots.spot(middle, dir, y[0], y[1]), yt = on(s, yp[0], yp[1] + StallShots.PLAYER, yp[2], aspect);
            double[] near = StallShots.crate(true, fits - 1, fits), np = CampShots.spot(middle, dir, near[0], near[1]), nt = on(s, np[0], np[1] + near[2], np[2], aspect);
            check(yt[0] > 0 && yt[0] < 0.98 && yt[1] < nt[1], "The player doesn't hide the crates: " + of + " " + yt[1] + " " + nt[1]);
        }
    }

    /** A siege camp so far before a gate: the gate, all of each plot and the troops can be seen, over the lines at the bottom. */
    private static void siege(int plots, double away, double rise, double wide, double high) {
        double[] banner = {100.5, 70, 40.5}, gate = {100.5 + away * 0.6, 70 + rise, 40.5 - away * 0.8}, dir = CampGround.dir(banner, gate);
        double aspect = wide / high;
        CampShots.Shot s = CampGround.shot(banner, gate, plots, aspect);
        String of = "siege of " + plots + " from " + away + " under " + rise + ", " + wide + " by " + high;
        double[] top = on(s, gate[0], gate[1] + CampGround.WALL, gate[2], aspect), foot = on(s, gate[0], gate[1], gate[2], aspect);
        check(Math.abs(top[0]) < 0.02 && top[1] < 0.88 && foot[1] > -0.3 && foot[1] < top[1] - 0.1, "The whole gate is in the middle: " + of + " " + foot[1] + " " + top[1]);
        double last = -2;
        for (int i = 0; i < plots; i++) {
            double[] m = CampGround.plot(banner, dir, i, plots), at = on(s, m[0], m[1] + 1, m[2], aspect);
            check(at[0] - last > 34 / wide * 2 || last == -2, "Room for a name over each plot: " + of + " " + (at[0] - last));
            last = at[0];
            for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) {
                double[] c = CampShots.spot(m, dir, a * CampGround.HALF, b * CampGround.HALF), p = on(s, c[0], c[1], c[2], aspect);
                check(Math.abs(p[0]) <= 1 && p[1] > -0.3 && p[1] < Math.max(foot[1] + 0.02, (foot[1] + top[1]) / 2), "All of each plot is before the gate and over the words: " + of + " " + p[0] + " " + p[1] + " " + foot[1]);
            }
        }
        check(CampGround.APART > 2 * CampGround.HALF + 0.5, "Room between the plots");
        for (int n = 1; n <= 9; n++) for (double size : new double[] {0.6, 1.2, 2}) {
            List<double[]> round = CampGround.round(n, size);
            for (int a = 0; a < n; a++) {
                check(round.get(a)[0] > -CampGround.BEFORE + CampGround.HALF, "Nobody stands on a plot");
                for (int b = 0; b < a; b++) check(Math.hypot(round.get(a)[0] - round.get(b)[0], round.get(a)[1] - round.get(b)[1]) > 0.9, "Nobody stands in anybody at the fire: " + n);
            }
        }
        for (int i = 0; i < plots; i++) {
            double[] m = CampGround.plot(banner, dir, i, plots);
            CampShots.Shot near = CampGround.plot(m, dir, aspect);
            double[] up = on(near, m[0], m[1] + 3, m[2], aspect), low = on(near, m[0], m[1], m[2], aspect);
            check(up[1] < 0.8 && low[1] > -0.3, "What to build is over the words: " + of + " " + low[1] + " " + up[1]);
        }
    }

    /** A city just taken: the governor and the crates can be seen, and nobody stands in anybody. */
    private static void taken(double[] middle, double[] dir, double wide, double high) {
        double aspect = wide / high;
        CampShots.Shot s = YardRanks.shot(middle, dir, TakenSquare.HALF, aspect);
        List<double[]> all = new ArrayList<>(List.of(TakenSquare.GOVERNOR, TakenSquare.YOU, TakenSquare.GOODS));
        all.addAll(TakenSquare.TROOPS);
        all.addAll(TakenSquare.PEOPLE);
        all.addAll(TakenSquare.BANNERS);
        for (int a = 0; a < all.size(); a++) for (int b = 0; b < a; b++) check(Math.hypot(all.get(a)[0] - all.get(b)[0], all.get(a)[1] - all.get(b)[1]) > 1.1, "Nobody stands in anybody in a taken city: " + a + " " + b);
        for (double[] at : List.of(TakenSquare.GOVERNOR, TakenSquare.GOODS, TakenSquare.TROOPS.get(0), TakenSquare.TROOPS.get(1))) {
            double[] p = CampShots.spot(middle, dir, at[0], at[1]), foot = on(s, p[0], p[1], p[2], aspect), top = on(s, p[0], p[1] + 1.9, p[2], aspect);
            check(Math.abs(foot[0]) < 0.95 && foot[1] > -0.35 && top[1] < 0.7, "Seen in a taken city, " + wide + " by " + high + ": " + foot[0] + " " + foot[1] + " " + top[1]);
        }
        double[] you = CampShots.spot(middle, dir, TakenSquare.YOU[0], TakenSquare.YOU[1]), governor = CampShots.spot(middle, dir, TakenSquare.GOVERNOR[0], TakenSquare.GOVERNOR[1]);
        check(on(s, governor[0], governor[1], governor[2], aspect)[0] - on(s, you[0], you[1], you[2], aspect)[0] > 0.25, "You don't hide the governor");
        check(TakenSquare.crates(0).isEmpty() && TakenSquare.crates(0.2).size() < TakenSquare.crates(0.4).size(), "More crates for more loot");
    }

    /** Somebody to be chosen among so many: all of them can be seen, and nobody stands before who has the place now. */
    private static void heroes(double[] middle, double[] dir, int n, double wide, double high) {
        double aspect = wide / high;
        List<double[]> all = new ArrayList<>(HeroLine.spots(n));
        check(all.size() == n, "A place for each hero: " + n);
        for (double[] at : all) check(Math.abs(at[1]) > 1.3, "Nobody hides the door: " + n);
        all.add(HeroLine.DOOR);
        CampShots.Shot s = YardRanks.shot(middle, dir, HeroLine.half(n), aspect);
        for (int a = 0; a < all.size(); a++) {
            for (int b = 0; b < a; b++) check(Math.hypot(all.get(a)[0] - all.get(b)[0], all.get(a)[1] - all.get(b)[1]) > 1.3, "Nobody stands in anybody: " + n);
            double[] p = CampShots.spot(middle, dir, all.get(a)[0], all.get(a)[1]), foot = on(s, p[0], p[1], p[2], aspect), top = on(s, p[0], p[1] + HeroLine.LARGEST, p[2], aspect);
            check(Math.abs(foot[0]) < 0.95 && foot[1] > -0.35 && top[1] < 0.75, "Each hero is in the picture: " + n + ", " + wide + " by " + high + ": " + foot[0] + " " + foot[1] + " " + top[1]);
        }
    }

    /** A land's tree of troops: all portraits right of the troop itself, between the words, none over another, and large enough to be told apart. */
    private static void tree(TroopTree tree, double wide, double high) {
        double top = 42, bottom = high - (wide < 560 ? 100 : 80);
        for (boolean named : new boolean[] {false, true}) {
            TroopPage page = TroopPage.of(wide, top, bottom, 9, tree.depth(), named);
            String of = "the tree of " + tree.land() + ", " + wide + " by " + high + ": " + page;
            if (!named) check(page.size() >= 13, "Large enough: " + of);
            List<double[]> all = new ArrayList<>();
            for (var e : tree.rows().entrySet()) all.add(new double[] {page.left(e.getKey().tier()), page.up(e.getValue())});
            for (int a = 0; a < all.size(); a++) {
                double[] at = all.get(a);
                check(at[0] >= wide * TroopPage.OWN && at[0] + page.size() <= wide - 9 && at[1] >= top - 0.01 && at[1] + page.size() + (named ? TroopPage.NAME : 0) <= bottom + 0.01, "In its place: " + of);
                for (int b = 0; b < a; b++) check(Math.abs(at[0] - all.get(b)[0]) >= page.size() + 5 || Math.abs(at[1] - all.get(b)[1]) >= page.size() + 2, "None over another: " + of);
            }
        }
    }

    /** The troop whose page it is: all of it at the left, over the words. */
    private static void one(double[] middle, double[] dir, double size, double wide, double high) {
        double aspect = wide / high, low = 1 - 2 * (high - (wide < 560 ? 100 : 80)) / high, top = 1 - 2 * 45 / high;
        CampShots.Shot s = TroopPage.shot(middle, dir, size, aspect, low, top);
        double[] foot = on(s, middle[0], middle[1], middle[2], aspect), head = on(s, middle[0], middle[1] + size, middle[2], aspect), end = on(s, middle[0] + size / 2, middle[1], middle[2], aspect), start = on(s, middle[0] - size / 2, middle[1], middle[2], aspect);
        check(foot[1] >= Math.min(low, -0.1) - 0.001 && head[1] <= top && head[1] > foot[1] + 0.2 && start[0] > -1 && end[0] < 2 * TroopPage.OWN - 1 + 0.02, "The troop at the left: " + size + ", " + wide + " by " + high + ": " + foot[1] + " " + head[1] + " " + start[0] + " " + end[0]);
    }

    /** Those whom other towns sent: all in the picture beside their banners, and nobody before anybody else. */
    private static void envoys(double[] middle, double[] dir, int n, double wide, double high) {
        double aspect = wide / high;
        CampShots.Shot s = YardRanks.shot(middle, dir, EnvoySquare.half(n), aspect);
        String of = n + " envoys, " + wide + " by " + high;
        List<double[]> all = EnvoySquare.spots(n), seen = new ArrayList<>();
        for (double[] at : all) {
            double[] p = CampShots.spot(middle, dir, at[0], at[1]), foot = on(s, p[0], p[1], p[2], aspect), top = on(s, p[0], p[1] + EnvoySquare.LARGEST, p[2], aspect);
            double[] b = EnvoySquare.banner(at), q = CampShots.spot(middle, dir, b[0], b[1]), cloth = on(s, q[0], q[1] + 2.7, q[2], aspect);
            check(Math.abs(foot[0]) < 0.95 && foot[1] > -0.4 && top[1] < 0.75 && Math.abs(cloth[0]) < 1, "In the picture: " + of + " " + foot[0] + " " + foot[1] + " " + top[1] + " " + cloth[0]);
            check(Math.hypot(at[0] - EnvoySquare.YOU[0], at[1] - EnvoySquare.YOU[1]) > 2, "Not where you stand: " + of);
            double[] one = CampShots.spot(middle, dir, at[0], at[1] + 1);
            seen.add(new double[] {foot[0], on(s, one[0], one[1], one[2], aspect)[0] - foot[0]});
        }
        for (int a = 0; a < n; a++) for (int b = 0; b < a; b++) check(Math.abs(seen.get(a)[0] - seen.get(b)[0]) > 0.9 * Math.max(seen.get(a)[1], seen.get(b)[1]), "Nobody hides anybody: " + of + " " + a + " " + b + " " + seen.get(a)[0] + " " + seen.get(b)[0]);
    }
}
