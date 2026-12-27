package dev.primordia.core;

import dev.primordia.core.moment.Cut;
import dev.primordia.core.moment.FallenStone;
import dev.primordia.core.moment.Logo;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Sleep;
import dev.primordia.core.moment.SleepShell;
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
        sleep();
        sleepShell();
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
        check("the logo comes last, and goes", Opening.title(60) == 0 && Opening.title(68.5) == 1 && Opening.title(Opening.END) < 0.01 && Opening.TITLE >= Opening.FREE);
        boolean stands = true, comes = true;
        for (Logo.Piece p : Logo.PIECES) {
            Logo.Pose then = Logo.pose(p, Logo.WHOLE);
            stands &= Math.abs(then.dx()) < 1e-6 && Math.abs(then.dy()) < 1e-6 && then.size() == 1 && then.shown() > 0;
            comes &= Logo.pose(p, 0).shown() == 0 && p.u() >= 0 && p.v() >= 0 && p.u() + p.w() <= Logo.WIDE && p.v() + p.h() <= Logo.HIGH;
        }
        check("the logo starts from nothing, and all of it stands before it is time to go", comes && stands && Logo.line(Logo.SHONE) == 1 && Opening.TITLE + Logo.SHONE < 69.4 && Sleep.TITLE + Logo.SHONE < 48.7);
        check("the shine crosses the logo once", Logo.shine(50, Logo.WHOLE) == 0 && Logo.shine(50, (Logo.WHOLE + Logo.SHONE) / 2) > 0.9 && Logo.shine(50, Logo.SHONE) == 0);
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
        double low = 9, high = -9, wide = 0;
        boolean lit = false;
        for (FallenStone.Block b : FallenStone.CLUMP) {
            low = Math.min(low, b.y());
            high = Math.max(high, b.y() + 1);
            wide = Math.max(wide, Math.max(Math.abs(b.x() + 0.5), Math.abs(b.z() + 0.5)) + 0.5);
            for (boolean covered : b.next()) lit |= !covered && b.stuff() == FallenStone.Stuff.LANTERN;
        }
        check("the stone is whole blocks round its middle, with a light showing", low == -2 && high == 2 && wide == 1.5 && lit);
        boolean see = true, before = true, cracks = true, goes = true;
        for (FallenStone.Block b : FallenStone.ROUND) {
            see &= !(b.x() < 0 && b.x() + 1 > 0 && b.y() < 0 && b.y() + 1 > 0);
            before &= b.z() + 1 <= -FallenStone.AWAY + 1 + 1e-9;
            cracks &= FallenStone.cracked(b, Opening.SPLASH - 0.1) < 0 && FallenStone.cracked(b, Opening.CRACK) == 9;
            goes &= FallenStone.gone(b, 0) == 0 && FallenStone.gone(b, 1) == 1;
        }
        check("from inside there is a hole to see out by, and no block touches the eye", see && before);
        check("every block is whole till the splash, cracked through by the break, then gone", cracks && goes);
    }

    /** Looking south-west, on a shore. */
    private static final Place BED = new Place(0.5, 64, 0.5, -6.5, 64, 7.5, 64);

    private static void sleep() {
        check("the long sleep is about 50 seconds, the short one ten", Sleep.FULL.length() == 50 && Math.abs(Sleep.SHORT.length() - 10) < 0.7);
        for (Cut k : new Cut[]{Sleep.FULL, Sleep.SHORT, Sleep.ENCLOSED}) {
            double swap = k.clock(Sleep.SWAP), breaks = k.clock(Sleep.BREAKS), free = k.clock(Sleep.FREE);
            check("every cut changes them, breaks open, then frees them", swap < breaks && breaks < free && free <= k.length());
            check("they change where nobody sees", Sleep.inside(k.film(swap)) && Sleep.inside(k.film(swap + 0.3)));
        }
        double[] spot = Sleep.spot(BED, FLAT), eye = {0.5, 65.6, 2.2};
        check("the outside view has a place, beside the Nest", spot != null && Math.hypot(spot[0] - BED.x(), spot[2] - BED.z()) < 7);
        boolean fine = true, still = true;
        View first = Sleep.view(4, BED, spot, eye, 30, 10);
        for (Cut k : new Cut[]{Sleep.FULL, Sleep.SHORT, Sleep.ENCLOSED}) for (double at = 0; at < k.length(); at += 0.05) {
            double t = k.film(at);
            fine &= !bad(Sleep.view(t, BED, spot, eye, 30, 10)) && !bad(Sleep.view(t, BED, null, eye, 30, 10));
            View v = Sleep.view(t, BED, spot, eye, 30, 10);
            if (v.body()) still &= v.x() == first.x() && v.y() == first.y() && v.z() == first.z() && v.yaw() == first.yaw() && v.pitch() == first.pitch();
        }
        check("every view of the sleep is a real one", fine);
        check("the view never moves while the land closes and the winter goes by", still && first.body());
        View end = Sleep.view(Sleep.END, BED, spot, eye, 30, 10), begins = Sleep.view(0, BED, spot, eye, 30, 10);
        check("it begins and ends in the player's own eyes", begins.x() == eye[0] && Math.abs(begins.yaw() - 30) < 1e-6 && begins.bars() == 0 && end.own() == 1 && end.bars() == 0 && end.white() == 0 && end.black() == 0);
        // The way the view faces and the place face: the game's degrees, 0 south and 90 west.
        check("they wake looking ahead", Math.abs(Sleep.view(45, BED, spot, eye, 0, 0).yaw() - 45) < 1.5);

        for (double real : new double[]{0, 6000, 12000, 14000, 18000, 21600, 23500, 24000 * 7 + 3000}) {
            double was = Sleep.hour(0, real), now = ((real % 24000) + 24000) % 24000;
            boolean on = Math.abs(was - now) < 1;
            for (double t = 0.05; t < Sleep.INSIDE; t += 0.05) {
                double h = Sleep.hour(t, real);
                on &= h >= was - 1e-6;
                was = h;
            }
            double night = Sleep.hour(10, real) % 24000, noon = Sleep.hour(21, real) % 24000;
            check("time only goes forward, to night and then a day, from " + real, on && night >= 13500 && night < 22000 && noon > 1000 && noon < 11000);
        }
        check("then the hour is the world's own", Double.isNaN(Sleep.hour(Sleep.INSIDE, 6000)) && Sleep.trails(3) == 0 && Sleep.trails(12) == 1 && Sleep.trails(17) == 0);
        check("the snow comes and is gone before they wake", Sleep.snow(16) == 0 && Sleep.snow(21) > 0.3 && Sleep.snow(Sleep.INSIDE) == 0);
        Sleep.Giant stops = Sleep.giant(21.8);
        check("the giant comes from the left, bends to the shell and goes on", Sleep.giant(18).side() < -10 && stops.bows() > 0.9 && stops.walks() < 0.1 && Math.abs(stops.side()) < 10 && Sleep.giant(25.9).side() > 4 && Sleep.giant(10) == null);
        check("pushes break it", Sleep.broken(37, 0) == 0 && Sleep.broken(37, 1) == 1 && Sleep.broken(38, 2) == 2 && Sleep.broken(Sleep.BREAKS, 0) == Sleep.PUSHES);
        check("left alone it breaks by itself, a crack at a time", Sleep.broken(41, 0) == 1 && Sleep.broken(43, 0) == 2 && Sleep.BREAKS - Sleep.PUSH == 8);
        check("in the short one a single push does it", Sleep.broken(Sleep.SHORT.film(Sleep.SHORT.clock(42)), 0) == Sleep.PUSHES - 1);
        check("both hands change, the right one first", Sleep.changed(true, 30.5) == 1 && Sleep.changed(false, 30.5) == 0 && Sleep.changed(false, 34) == 1);
        check("the heart quickens in the shell", Sleep.beats(30) - Sleep.beats(27) < Sleep.beats(43) - Sleep.beats(40));
        check("the sleeper shows until the shell has closed, and again when it opens", Sleep.bodyShown(9) && !Sleep.bodyShown(30) && Sleep.bodyShown(45));
    }

    private static void sleepShell() {
        int left = 0, standing = 0;
        boolean fits = true, nears = true;
        for (int n = 0; n < SleepShell.CUBES.size(); n++) {
            SleepShell.Cube c = SleepShell.CUBES.get(n);
            if (c.leaf() >= 0) left |= 1 << c.leaf();
            else standing++;
            fits &= Math.abs(c.x()) <= 1.5 && Math.abs(c.z()) <= 1.5 && c.y() < 2.9 && c.grows() >= 0 && c.grows() <= 1;
            for (int f = 0; f < 6; f++) if (c.next()[f] >= 0) nears &= SleepShell.CUBES.get(c.next()[f]).next()[f ^ 1] == n;
        }
        check("the shell is about three blocks wide and whole when it has grown", fits && SleepShell.CUBES.size() > 1500);
        check("every cube knows its neighbours", nears);
        check("it falls open in every leaf, and something stays standing", left == (1 << SleepShell.LEAVES) - 1 && standing > 200);
        check("nothing has grown before the land closes, and everything before the winter", Sleep.grown(Sleep.CLOSES) == 0 && Sleep.grown(Sleep.WINTER + 0.3) == 1);
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
