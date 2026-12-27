package dev.primordia.core;

import dev.primordia.core.moment.Cut;
import dev.primordia.core.moment.FallenStone;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Spots;
import dev.primordia.core.moment.Staged;
import dev.primordia.core.moment.View;

/** Dependency-free checks of staged moments and the ship's opening. Run with {@code ./gradlew momentTests}. */
public final class MomentTests {
    private static int passed, failed;

    private static final Place HERE = new Place(100.5, 64, -20.5, 104.5, 63, -30.5, 59);
    private static final double[] STAND = {101, 65.62, -18};
    private static final Spots.Ground FLAT = new Spots.Ground() {
        @Override
        public double top(double x, double z) { return 64; }

        @Override
        public boolean clear(double[] a, double[] b) { return true; }
    };

    public static void main(String[] args) {
        cuts();
        spots();
        views();
        timeline();
        shapes();
        staged();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void cuts() {
        Cut c = Cut.of(10, 12, 20, 23);
        check("a cut is as long as its pieces", c.length() == 5);
        check("it jumps from piece to piece", c.film(1) == 11 && c.film(2) == 20 && c.film(9) == 23);
        check("and knows when the film gets somewhere", c.clock(11) == 1 && c.clock(21) == 3 && c.clock(15) == 2 && c.clock(5) == 0);
        check("full is about a minute, short is twelve seconds", Opening.FULL.length() == 70 && Math.abs(Opening.SHORT.length() - 12) < 0.05);
        for (Cut k : new Cut[]{Opening.FULL, Opening.SHORT, Opening.ENCLOSED}) {
            double swap = k.clock(Opening.SWAP), splash = k.clock(Opening.SPLASH), free = k.clock(Opening.FREE);
            check("every cut swaps, then splashes, then frees the player", swap < splash && splash < free && free <= k.length());
            // From the swap to the splash the player must not see the pool they already lie in.
            Spots s = Spots.find(HERE, FLAT);
            View v = Opening.view(k.film(swap), HERE, s, STAND, k != Opening.ENCLOSED);
            check("the swap is hidden", v.black() > 0.9 || v.white() > 0.9 || Opening.inside(k.film(swap)) || k == Opening.SHORT);
        }
        check("under a roof there is one cut", Opening.cut(Opening.Length.FULL, false) == Opening.ENCLOSED && Opening.cut(Opening.Length.SHORT, false) == Opening.ENCLOSED);
    }

    private static void spots() {
        Spots open = Spots.find(HERE, FLAT);
        check("on open ground every view has its place", open.beam() != null && open.rise() != null && open.far() != null && open.near() != null);
        Spots walled = Spots.find(HERE, new Spots.Ground() {
            @Override
            public double top(double x, double z) { return 64; }

            @Override
            public boolean clear(double[] a, double[] b) { return a[0] < HERE.x(); }
        });
        check("a wall on one side sends them to the other", walled.beam() != null && walled.beam()[0] < HERE.x() && walled.far() != null && walled.far()[0] < HERE.x());
        Spots none = Spots.find(HERE, new Spots.Ground() {
            @Override
            public double top(double x, double z) { return 200; }

            @Override
            public boolean clear(double[] a, double[] b) { return true; }
        });
        check("in a pit there are none", none.beam() == null && none.rise() == null && none.far() == null && none.near() == null);
        for (double t = 0; t < Opening.END; t += 0.1) if (bad(Opening.view(t, HERE, none, STAND, true))) {
            check("and the scene still has a view at " + t, false);
            break;
        }
    }

    private static boolean bad(View v) {
        double sum = v.x() + v.y() + v.z() + v.yaw() + v.pitch() + v.roll() + v.fov() + v.shake() + v.black() + v.white();
        return Double.isNaN(sum) || Double.isInfinite(sum) || Math.abs(v.pitch()) > 90.001 || v.own() < 0 || v.own() > 1 || v.bars() < 0 || v.bars() > 1;
    }

    private static void views() {
        Spots s = Spots.find(HERE, FLAT);
        boolean fine = true, roofed = true, flashes = true;
        double white = 0, whiteSince = -1;
        for (double t = 0; t <= Opening.END; t += 0.02) {
            View v = Opening.view(t, HERE, s, STAND, true);
            fine &= !bad(v);
            View in = Opening.view(t, HERE, s, STAND, false);
            // Under a roof the view never leaves the player, the Nest or the pool; the parts cut out don't count.
            if (shown(Opening.ENCLOSED, t)) roofed &= !in.body() && in.y() < HERE.y() + 3 && Math.hypot(in.x() - HERE.x(), in.z() - HERE.z()) < 13;
            if (v.white() > 0.5 && white <= 0.5) {
                flashes &= whiteSince < 0 || t - whiteSince > 1 / 3.0;
                whiteSince = t;
            }
            white = v.white();
        }
        check("every view is a real one", fine);
        check("under a roof the view stays in", roofed);
        check("never two flashes in a third of a second", flashes);
        View end = Opening.view(Opening.END, HERE, s, STAND, true);
        check("it ends in the player's own eyes with a clear screen", end.own() == 1 && end.bars() == 0 && end.black() == 0 && end.white() == 0);
        check("it begins there too", Opening.view(0, HERE, s, STAND, true).look() && Opening.view(0, HERE, s, STAND, true).bars() == 0);
        check("the mouse has the view until the ship takes it", Opening.view(3, HERE, s, STAND, true).x() == STAND[0]);
    }

    private static boolean shown(Cut cut, double t) {
        return cut.pieces().stream().anyMatch(p -> t >= p.from() && t < p.to());
    }

    private static void timeline() {
        boolean smooth = true;
        Opening.Ship was = Opening.ship(0, HERE, 250);
        for (double t = 0.05; t < Opening.END; t += 0.05) {
            Opening.Ship is = Opening.ship(t, HERE, 250);
            smooth &= Math.abs(is.x() - was.x()) + Math.abs(is.y() - was.y()) + Math.abs(is.z() - was.z()) < 6;
            was = is;
        }
        check("the ship never jumps", smooth);
        Opening.Ship over = Opening.ship(20, HERE, 250), pool = Opening.ship(36.9, HERE, 250);
        check("it hangs over the Nest, then over the pool", Math.hypot(over.x() - HERE.x(), over.z() - HERE.z()) < 0.5 && Math.hypot(pool.x() - HERE.poolX(), pool.z() - HERE.poolZ()) < 0.5);
        check("it comes no farther off than the player can see", Math.hypot(Opening.ship(0, HERE, 80).x() - HERE.x(), Opening.ship(0, HERE, 80).z() - HERE.z()) < 82);
        check("the light turns from amber to sea green", Opening.ship(20, HERE, 250).rgb()[0] > 0.9 && Opening.ship(45, HERE, 250).rgb()[1] > 0.9);
        double before = Opening.stone(Opening.DROP, HERE);
        check("the stone falls from the ship into the water", before > HERE.water() + 10 && Opening.stone(Opening.hit() - 0.02, HERE) > HERE.water() - 1 && Double.isNaN(Opening.stone(Opening.hit() + 0.2, HERE)));
        check("the heart quickens", Opening.beats(34) - Opening.beats(31) < Opening.beats(53) - Opening.beats(50));
        check("others see the player leave and come back", Opening.bodyShown(10) && !Opening.bodyShown(40) && Opening.bodyShown(65));
        check("the world's name comes last, and goes", Opening.title(60) == 0 && Opening.title(68.5) == 1 && Opening.title(Opening.END) < 0.01);
        Place alone = new Place(0.5, 64, 0.5, 0.5, 63, 0.5, 60);
        check("a pool right under the Nest still has a way to face", !Double.isNaN(alone.at(1, 0, 1)[0]) && !bad(Opening.view(30, alone, Spots.find(alone, FLAT), STAND, true)));
    }

    private static void staged() {
        for (Staged.Kind k : Staged.Kind.values()) for (boolean full : new boolean[]{true, false}) {
            double l = Staged.length(k, full), most = 0;
            boolean fits = Staged.pull(0, l) == 0 && Staged.shown(0, l) == 0 && Staged.pull(l, l) == 0 && Staged.shown(l, l) == 0;
            for (double t = 0; t < l; t += 0.05) most = Math.max(most, Staged.pull(t, l));
            check(k + " begins and ends with nothing, and never takes more than half the view", fits && most <= 0.5);
            check(k + " lasts 3 to 6 seconds the first time and under 2 after", full ? l >= 3 && l <= 6 : l < 2);
        }
        check("a name writes itself", Staged.written("Hobkin", 0, true).isEmpty() && Staged.written("Hobkin", 1, true).length() < 6 && Staged.written("Hobkin", 1.8, true).equals("Hobkin")
                && Staged.written("Hobkin", 0.7, false).equals("Hobkin") && Staged.written("", 1, true).isEmpty());
        var one = Staged.with(java.util.List.of(), Staged.entry("home", "body"));
        check("a thing is seen once in a world", Staged.with(one, Staged.entry("home", "body")) == one && Staged.with(one, Staged.entry("away", "body")).size() == 2);
        var many = one;
        for (int i = 0; i < Staged.MOST + 10; i++) many = Staged.with(many, Staged.entry("home", "s" + i));
        check("the list stops growing", many.size() == Staged.MOST);
        check("a roar's wind runs out and dies", Staged.gust(0) == 0 && Staged.gust(2) > 20 && Staged.gusts(0.5) == 1 && Staged.gusts(3) == 0 && Staged.gusts(-1) == 0);
    }

    private static void shapes() {
        boolean out = true, whole = true;
        for (int f = 0; f < FallenStone.FACES; f++) {
            double d = 0, l = 0;
            for (int x = 0; x < 3; x++) {
                d += FallenStone.NORMAL[f * 3 + x] * (FallenStone.AT[f * 12 + x] + FallenStone.AT[f * 12 + 6 + x]);
                l += FallenStone.NORMAL[f * 3 + x] * FallenStone.NORMAL[f * 3 + x];
            }
            out &= d > 0;
            whole &= Math.abs(l - 1) < 1e-3;
        }
        check("the stone's faces look outward", out && whole);
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
