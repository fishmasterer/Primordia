package dev.primordia.core;

import dev.primordia.core.civ.Ending;
import dev.primordia.core.anim.CityPoses;
import dev.primordia.core.anim.ActPoses;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.fx.ActFx;
import dev.primordia.core.fx.LightPen;
import dev.primordia.core.moment.ActBeats;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityFront;
import dev.primordia.core.civ.rival.RivalAims;
import dev.primordia.core.civ.rival.RivalShow;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.fx.GateFx;
import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.CrossBeats;
import dev.primordia.core.moment.GreetBeats;
import dev.primordia.core.moment.RaidBeats;
import dev.primordia.core.moment.KilnBeats;
import dev.primordia.core.moment.StarBeats;
import dev.primordia.core.moment.WakeBeats;
import dev.primordia.core.moment.EndingBeats;
import dev.primordia.core.moment.Cut;
import dev.primordia.core.anim.GrantPoses;
import dev.primordia.core.fx.GrantFx;
import dev.primordia.core.voyage.EndingGifts;
import dev.primordia.core.moment.FallenStone;
import dev.primordia.core.moment.GrantBeats;
import dev.primordia.core.moment.Founding;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.HomeBeats;
import dev.primordia.core.moment.VoyageBeats;
import dev.primordia.core.moment.Logo;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Sleep;
import dev.primordia.core.moment.SleepShell;
import dev.primordia.core.moment.SleepStage;
import dev.primordia.core.moment.Spots;
import dev.primordia.core.moment.SquareShow;
import dev.primordia.core.moment.Staged;
import dev.primordia.core.moment.Turn;
import dev.primordia.core.moment.View;
import dev.primordia.core.moment.Watch;
import dev.primordia.core.start.Habit;

import java.util.ArrayList;
import java.util.List;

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
        square();
        turns();
        giantOnLand();
        watch();
        grants();
        ring();
        founding();
        cities();
        acts();
        fronts();
        shows();
        stars();
        homes();
        greetings();
        raids();
        crossings();
        kiln();
        rest();
        wakes();
        voyage();
        endings();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** What stands before each kind of rival's gate. */
    private static void fronts() {
        var kinds = new java.util.HashSet<CityFront.Kind>();
        for (RivalTrait t : RivalTrait.values()) for (var l : RivalAims.Leaning.values()) kinds.add(CityFront.of(t, java.util.Optional.of(l)));
        check("every kind of front is some rival's", kinds.size() == CityFront.Kind.values().length);
        check("a Hermit and a Builder are that whatever they lean to", CityFront.of(RivalTrait.HERMIT, java.util.Optional.empty()) == CityFront.Kind.HERMIT
                && CityFront.of(RivalTrait.BUILDER, java.util.Optional.of(RivalAims.Leaning.HAWK)) == CityFront.Kind.BUILDER && CityFront.of(RivalTrait.MERCHANT, java.util.Optional.of(RivalAims.Leaning.HAWK)) == CityFront.Kind.RAIDER);
        for (var k : CityFront.Kind.values()) {
            var day = CityFront.people(k, false, false);
            check(k + ": few enough people, all near the gate, and the road clear", day.size() <= CityFront.MOST && CityFront.people(k, false, true).size() <= CityFront.MOST / 2
                    && day.stream().allMatch(s -> s.z() > 0 && s.z() <= CityFront.DEEP) && day.stream().map(CityFront.Stand::nth).distinct().count() == day.size());
            check(k + ": by night only a Raider has anyone out", CityFront.people(k, true, false).isEmpty() == (k != CityFront.Kind.RAIDER));
            int[] sides = {0};
            double[] far = {0, 0};
            var pen = new dev.primordia.core.fx.FxPen() {
                @Override
                protected void side(String block, float[] p, float u0, float v0, float u1, float v1, int argb, boolean bright) {
                    sides[0]++;
                    for (int i = 0; i < 4; i++) {
                        far[0] = Math.max(far[0], p[3 * i]);
                        far[1] = Math.min(far[1], p[3 * i]);
                    }
                }
            };
            new GateFx(pen, 0, 0, 0, 1, 0, (x, z) -> 0, 3).front(k, null, "red"); // a gate to the east
            check(k + ": its things stand outside whichever way the gate looks, and not too many", sides[0] > 100 && sides[0] < 6000 && far[0] <= CityFront.DEEP && far[1] > -1.5);
            sides[0] = 0;
            new GateFx(pen, 0, 0, 0, 0, 1, (x, z) -> Double.NaN, 3).front(k, CityFront.Kind.PREACHER, "red");
            check(k + ": nothing hangs in the air where there is no ground", sides[0] == 0);
        }
    }

    /** A rival's move, its scorn, and a neighbour that digs in. */
    private static void shows() {
        var flat = RivalShow.spots((x, z) -> 0);
        check("a square has room for all a rival brings, apart and off the bell", flat.size() == RivalShow.PIECES && flat.stream().allMatch(a -> Math.hypot(a[0], a[1]) > 4 && flat.stream().allMatch(b -> a == b || Math.hypot(a[0] - b[0], a[1] - b[1]) >= 5)));
        check("a full square has none", RivalShow.spots((x, z) -> Double.NaN).isEmpty());
        check("each quarter won back takes a piece", RivalShow.pieces(1) == 4 && RivalShow.pieces(0.76) == 4 && RivalShow.pieces(0.75) == 3 && RivalShow.pieces(0.5) == 2 && RivalShow.pieces(0.01) == 1 && RivalShow.pieces(0) == 0);
        boolean calm = true, few = true, own = true, ends = true;
        double fastest = 0;
        for (var w : RivalShow.What.values()) for (var way : Bar.values()) for (var kind : CityFront.Kind.values()) for (int amount = 0; amount <= 5; amount++) for (boolean night : new boolean[]{false, true}) {
            java.util.Map<Integer, RivalShow.Actor> was = new java.util.HashMap<>();
            for (double t = 0; t < (w.seconds > 0 ? w.seconds : 3); t += 0.05) {
                var all = RivalShow.people(w, way, kind, amount, night, false, flat, t);
                few &= all.size() <= CityFront.MOST && RivalShow.people(w, way, kind, amount, night, true, flat, t).size() <= CityFront.MOST / 2;
                own &= all.stream().map(RivalShow.Actor::nth).distinct().count() == all.size();
                for (var a : all) {
                    var b = was.put(a.nth(), a);
                    if (b != null) fastest = Math.max(fastest, Math.hypot(a.x() - b.x(), a.z() - b.z()) / 0.05);
                    calm &= Double.isFinite(a.x() + a.z() + a.turn());
                }
            }
            ends &= amount > 0 || w != RivalShow.What.LEADING || RivalShow.people(w, way, kind, 0, night, false, flat, 1).isEmpty();
        }
        check("few enough people in every show, each with a number of its own", few && own);
        check("nobody jumps from place to place: " + fastest, calm && fastest < 7);
        check("nothing settled, nobody there", ends);
        check("a ring that lies still stays faint", java.util.stream.IntStream.range(0, 100).mapToDouble(i -> RivalShow.breath(i * 0.1)).allMatch(k -> k >= 0.249 && k <= 0.451));
        var thrown = RivalShow.people(RivalShow.What.NEMESIS, Bar.FORCE, CityFront.Kind.RAIDER, 0, false, true, flat, RivalShow.ROARS);
        boolean smooth = true, apart = true;
        for (var kind : CityFront.Kind.values()) for (boolean angry : new boolean[]{false, true}) {
            var was = dev.primordia.core.anim.GatePoses.rules(kind, angry, 0);
            for (double t = 0.05; t < 8; t += 0.05) {
                var now = dev.primordia.core.anim.GatePoses.rules(kind, angry, t);
                for (var c : dev.primordia.core.anim.FightPose.Ch.values()) smooth &= Math.abs(now.get(c) - was.get(c)) < (c == dev.primordia.core.anim.FightPose.Ch.SPIN ? 13 : 0.25);
                was = now;
            }
            for (var other : CityFront.Kind.values()) apart &= other == kind || !java.util.Arrays.equals(was.of(), dev.primordia.core.anim.GatePoses.rules(other, angry, 7.95).of());
        }
        check("every kind of ruler bears itself in its own way, and none of them jerks", smooth && apart);
        check("a ruler is there with half the crowd too", thrown.stream().anyMatch(RivalShow.Actor::ruler));
    }

    /** The ring of light: it leaves from its middle, gets to the end, and never goes back over what it has passed. */
    private static void ring() {
        var r = new LightRing(10, 64, -5, 45, 1, LightRing.seconds(45));
        double was = 0;
        boolean on = true, fine = true;
        for (double t = 0; t < 6; t += 0.05) {
            on &= r.radius(t) >= was && r.radius(t) <= 45.001;
            fine &= r.strength(t) >= 0 && r.strength(t) <= 1 && (r.over(t) || t < 1 || r.passed(10 + was * 0.99, -5, t));
            was = r.radius(t);
        }
        check("a ring runs out and never back", on && Math.abs(was - 45) < 0.001);
        check("its light and what it has passed go with it", fine && !r.passed(10, -5, 0.9) && !r.passed(50, -5, 1.2) && r.passed(500, -5, 9) && r.strength(0.9) == 0 && r.strength(9) == 0);
        check("every way has a light of its own", java.util.Arrays.stream(dev.primordia.core.civ.rival.Bar.values()).map(LightRing.Light::of).distinct().count() == 3);
    }

    /** A tribe becomes a city: the flame and the Hall stay in the picture, the view never jumps, and the Hall can be drawn in few lines. */
    private static void founding() {
        boolean seen = true, smooth = true;
        for (double far : new double[]{0, 9, 25, 60}) for (double turn : new double[]{30, -85, 120}) for (double up : new double[]{0, 18}) {
            double[] flame = {100.5, 70.6, -40.5}, hall = {100.5 + far * 0.8, 68, -40.5 + far * 0.6};
            var place = new Founding.Place(flame, hall, turn, up, turn, up);
            View was = null;
            for (double t = 0; t < Founding.LENGTH; t += 0.05) {
                View v = Founding.view(place, t, 0);
                double[] at = t < Founding.LANDS - 0.3 ? Founding.flame(flame, hall, t) : t > Founding.LANDS + 1.4 ? new double[]{hall[0], hall[1] + 4, hall[2]} : null;
                if (at != null) {
                    double dx = at[0] - v.x(), dy = at[1] - v.y(), dz = at[2] - v.z();
                    double yaw = Math.toDegrees(Math.atan2(-dx, dz)), pitch = -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
                    seen &= Math.abs(Math.IEEEremainder(yaw - v.yaw(), 360)) < 1 && Math.abs(pitch - v.pitch()) < 1;
                }
                if (was != null) smooth &= Math.hypot(Math.hypot(v.x() - was.x(), v.z() - was.z()), v.y() - was.y()) < 3.5;
                was = v;
            }
        }
        check("the view keeps the flame, then the Hall, in its middle", seen);
        check("and never jumps", smooth);
        check("the flame lands on the Hall", java.util.Arrays.equals(Founding.flame(new double[]{0, 5, 0}, new double[]{30, 2, 8}, Founding.LANDS), new double[]{30, 2, 8}));

        List<int[]> cube = new ArrayList<>();
        for (int x = 0; x < 3; x++) for (int y = 0; y < 2; y++) for (int z = 0; z < 4; z++) cube.add(new int[]{x, y, z});
        var lines = Founding.outline(cube, (x, y, z) -> x >= 0 && x < 3 && y >= 0 && y < 2 && z >= 0 && z < 4, 600);
        check("a block of any size is twelve lines", lines.size() == 12 && lines.getFirst()[5] - lines.getFirst()[2] == 4);
        int most = 0, least = 999;
        for (int stage = 1; stage <= dev.primordia.core.civ.TownDress.STAGES; stage++) {
            var plan = dev.primordia.core.civ.TownDress.hall(dev.primordia.core.civ.TownWall.kit("oak"), stage, 0);
            List<int[]> blocks = new ArrayList<>();
            plan.forEach((x, y, z, id) -> { if (y > 0 && !dev.primordia.core.civ.TownWall.isAir(id)) blocks.add(new int[]{x, y, z}); });
            int n = Founding.outline(blocks, (x, y, z) -> y > 0 && plan.get(x, y, z) != null && !dev.primordia.core.civ.TownWall.isAir(plan.get(x, y, z)), Founding.LINES).size();
            most = Math.max(most, n);
            least = Math.min(least, n);
        }
        check("every Hall is drawn in 600 lines at most (" + least + " to " + most + ")", most <= Founding.LINES && least > 60);
        LightRing ring = new LightRing(0, 64, 0, Founding.RING, Founding.LANDS, 2.6);
        check("a line is drawn once the ring has passed, and all are before the card", Founding.drawn(ring, new double[]{5, 1, 5, 5, 4, 5}, 0, 1, 0, Founding.LANDS) == 0
                && Founding.drawn(ring, new double[]{10, 14, -18, 10, 14, -10}, 0, 1, 0, Founding.CARD) == 1);
    }

    /** The space stage's moments keep to their times, whole or short. */
    static void voyage() {
        for (var k : VoyageBeats.Kind.values()) for (boolean first : new boolean[]{true, false}) {
            double from = k.from(first), card = k.cardAt(first);
            check(k + " leaves time to read its card", from >= 0 && card >= from && k.length - card >= 1.4);
            if (k.turns < 0) continue;
            LightRing r = k.ring(0, 64, 0, first);
            check(k + "'s ring runs inside its scene", r.starts() >= from && r.over(k.length) && r.lasts() >= 1.5 && r.passed(k.far - 1, 0, k.length));
        }
        LightRing dark = new LightRing(0, 64, 0, 50, 1, 3, LightRing.Light.GLOAM.inward());
        boolean closes = true;
        double was = 50;
        for (double t = 1; t < 5; t += 0.05) {
            closes &= dark.radius(t) <= was + 1e-9;
            was = dark.radius(t);
        }
        check("the Gloam's ring alone runs inward, from its edge to its middle", closes && was < 0.001 && !dark.passed(0, 1, 1.5) && dark.passed(49.9, 0, 2) && dark.passed(0, 1, 9)
                && java.util.Arrays.stream(LightRing.Light.values()).filter(LightRing.Light::inward).count() == 1);
        boolean falls = true, hangs = false;
        for (int i = 0; i < 200; i++) {
            falls &= dev.primordia.core.fx.VoyageFx.dust(i, 3.2, 5, false)[1] < 0;
            hangs |= dev.primordia.core.fx.VoyageFx.dust(i, 0.5, 5, true)[1] > 0;
        }
        check("dust without air is down again in three seconds", falls && hangs);
        var home = dev.primordia.core.galaxy.SkyBall.home();
        check("home hangs over Hush, round, with sea and land", home.at()[1] > 0.3 && Math.abs(home.at()[0] * home.at()[0] + home.at()[1] * home.at()[1] + home.at()[2] * home.at()[2] - 1) < 1e-9
                && java.util.Arrays.stream(home.skin(0, 24)).distinct().count() > 2);
        check("a level short of Living runs a ring of 48 or 96 blocks", VoyageBeats.risesFar(0) == 0 && VoyageBeats.risesFar(1) == 48 && VoyageBeats.risesFar(2) == 96);
    }

    /** An empire is won at its headquarters: the view, the floor and the ships work at every model there is. */
    private static void homes() {
        for (var kind : dev.primordia.core.voyage.headquarters.HqKind.values()) {
            var plan = dev.primordia.core.voyage.headquarters.HqModels.plan(kind, new dev.primordia.core.voyage.headquarters.HqModels.Dress("red", 0));
            HomeBeats.Seat s = HomeBeats.seat(plan, 100, 64, -40);
            HomeBeats.Open open = (x, y, z) -> plan.open(x - 100, y - 64, z + 40);
            boolean in = true;
            double near = 99;
            for (int side = -1; side <= 1; side += 2) for (double t = 0; t < HomeBeats.OVER; t += 0.5) {
                double[] e = s.eye(side, t)[0];
                for (int i = 0; i < 3; i++) in &= e[i] > s.box()[i] && e[i] < s.box()[i + 3];
                near = Math.min(near, Math.hypot(e[0] - s.x(), e[2] - s.z()));
            }
            check(kind + ": the view stands in the leader's hall, " + Math.round(near) + " blocks off", in && near >= 3);
            for (LightRing.Light way : WAYS) {
                var cast = HomeBeats.cast(way, 3, false);
                int stand = 0;
                for (HomeBeats.Actor a : cast) {
                    double[] at = s.at(a.left(), a.front());
                    if (!Double.isNaN(HomeBeats.floor(open, at[0], s.y(), at[1]))) stand++;
                }
                check(kind + ", " + way + ": most have a floor to stand on (" + stand + " of " + cast.size() + ")", stand * 3 >= cast.size() * 2);
            }
            HomeBeats.Whole w = HomeBeats.whole(plan, 100, 64, -40);
            double[] e = w.eye(HomeBeats.OFF[0], 8)[0];
            check(kind + ": from outside it is all in view (" + Math.round(w.half()) + ")", w.half() >= 24 && w.half() <= 150 && Math.hypot(e[0] - w.x(), e[2] - w.z()) > w.half() * 1.3 && w.ring().over(VoyageBeats.Kind.HOME.length - 0.4));
            check(kind + ": it has guns to smoke", HomeBeats.guns(plan).size() == 4);
        }
        for (LightRing.Light way : WAYS) {
            check(way + ": 12 ships at most, 6 for a phone", HomeBeats.ships(way, 1, false).size() <= 12 && HomeBeats.ships(way, 1, true).size() <= 6);
            var cast = HomeBeats.cast(way, 3, false);
            boolean clear = true;
            for (int i = 0; i < cast.size(); i++) for (int j = 0; j < i; j++) clear &= Math.hypot(cast.get(i).left() - cast.get(j).left(), cast.get(i).front() - cast.get(j).front()) > 0.9;
            check(way + ": they stand clear of each other", clear);
        }
        VoyageBeats.Kind k = VoyageBeats.Kind.HOME;
        check("its parts and its card come in turn", k.from(false) == HomeBeats.OVER && HomeBeats.OUTSIDE < k.cardAt(true) && k.cardAt(true) == 9 && k.cardAt(false) == 9
                && StarBeats.ring(true).over(HomeBeats.OUTSIDE - HomeBeats.STAR) && k.ordinal() == VoyageBeats.Kind.RAID.ordinal() - 1);
    }

    private static final LightRing.Light[] WAYS = {LightRing.Light.FORCE, LightRing.Light.INFLUENCE, LightRing.Light.TRADE};

    /** A star is won: its worlds apart, the ring over each before the card is read, the ships few enough, and people who stand clear of each other. */
    private static void stars() {
        var r = new java.util.Random(4);
        boolean apart = true, lit = true, inside = true, few = true, steady = true;
        for (int n = 0; n < 300; n++) {
            int[] giants = new int[r.nextInt(3)], worlds = new int[r.nextInt(7)];
            for (int i = 0; i < giants.length; i++) giants[i] = 3 + 3 * i | r.nextInt(16) << 4 | r.nextInt(360) << 8;
            for (int i = 0; i < worlds.length; i++) {
                boolean moon = giants.length > 0 && r.nextInt(3) == 0;
                worlds[i] = i + 1 | (moon ? 1 + r.nextInt(giants.length) : 0) << 4 | (moon ? 1 : 0) << 7 | r.nextInt(360) << 8;
            }
            int[] gone = worlds.length > 2 ? new int[]{1} : new int[0];
            var bodies = StarBeats.bodies(worlds, giants, gone);
            few &= bodies.size() == worlds.length + giants.length - gone.length && bodies.stream().noneMatch(b -> gone.length > 0 && b.world() == 1);
            for (var a : bodies) for (var b : bodies) if (a != b && a.orbit() != b.orbit()) apart &= a.orbit() < 1 || b.orbit() < 1 || Math.abs(a.orbit() - b.orbit()) > 0.2;
            for (boolean whole : new boolean[]{true, false}) for (var b : bodies) {
                double at = b.passed(StarBeats.ring(whole));
                lit &= at >= StarBeats.ring(whole).starts() && at + 0.5 < VoyageBeats.Kind.STAR.length - 0.4;
                inside &= Math.hypot(b.x(), b.y()) + b.size() * 0.3 < StarBeats.FAR + 0.2;
            }
            double[] on = StarBeats.looks(bodies, 5), next = StarBeats.looks(bodies, 5.05);
            steady &= Math.abs(Math.hypot(on[0], on[1]) - 1) < 1e-9 && Math.hypot(on[0] - next[0], on[1] - next[1]) < 0.01;
        }
        check("a star's worlds each have an orbit, but for those that are broken", few && apart);
        check("the ring lights each of them before its card goes", lit && inside);
        check("the view over it turns slowly", steady);
        check("its ring is over before its scene is", StarBeats.ring(true).over(7.7) && StarBeats.ring(false).over(7.7) && StarBeats.SHORT_SETS_OUT >= VoyageBeats.Kind.STAR.from(false));
        check("a tall window stands further off", StarBeats.off(0.5, 6) > StarBeats.off(1.8, 6) && StarBeats.off(1.8, 6) < 7.5);
        for (var way : new LightRing.Light[]{LightRing.Light.FORCE, LightRing.Light.INFLUENCE, LightRing.Light.TRADE}) {
            boolean ok = true, both = false;
            for (double s = -0.5; s <= 4; s += 0.05) {
                var all = StarBeats.ships(way, s, false, true);
                both |= all.stream().anyMatch(x -> x.ours()) && all.stream().anyMatch(x -> !x.ours());
                ok &= !all.isEmpty() && all.size() <= 12 && StarBeats.ships(way, s, true, true).size() <= 6 && StarBeats.ships(way, s, false, false).stream().allMatch(x -> x.ours())
                        && all.stream().allMatch(x -> Math.hypot(x.toRight(), x.toAway()) > 1e-6 && x.away() > -4 && Math.hypot(x.right(), x.away()) > 0.9);
                for (var a : all) for (var b : all) ok &= a == b || Math.hypot(a.right() - b.right(), a.away() - b.away()) > 0.25;
            }
            check(way + "'s ships are few enough, apart and clear of the sun", ok && both);
            var people = new java.util.ArrayList<>(StarBeats.theirs(way, false));
            people.addAll(StarBeats.ours(way, false));
            people.add(StarBeats.hero(way));
            boolean stand = true, view = true;
            for (var a : people) for (var b : people) stand &= a == b || Math.hypot(a.x() - b.x(), a.z() - b.z()) > 1;
            for (double t = 0; t <= StarBeats.OVER; t += 0.1) for (var a : people) view &= StarBeats.eye(way, t)[0][2] - a.z() > 2.5;
            check(way + "'s people stand apart, and none in the view's way", stand && view && StarBeats.theirs(way, true).size() < StarBeats.theirs(way, false).size());
        }
    }

    /** Whoever hangs still in the air by flight of their own sees a moment, as whoever sits in a still ship does. */
    private static void rest() {
        check("one who stands, or hangs still in a ship or by their own flight, is at rest", VoyageBeats.rests(true, false, 0.01) && VoyageBeats.rests(false, true, 0));
        check("one who falls or flies on isn't", !VoyageBeats.rests(false, false, 0) && !VoyageBeats.rests(false, true, 0.04));
    }

    /** The Kiln is lit: cold until each fire's second, everyone apart and out of the view's way, and the light past every star before the card is read. */
    private static void kiln() {
        double end = VoyageBeats.Kind.KILN.length;
        boolean cold = true, sinks = true, smooth = true;
        for (int i = 0; i < 8; i++) {
            cold &= KilnBeats.cold(i, false, 0) && KilnBeats.cold(i, false, KilnBeats.lights(i) - 0.01) && !KilnBeats.cold(i, false, KilnBeats.lights(i)) && KilnBeats.fire(i, false, KilnBeats.FIRES - 0.01) == 0;
            sinks &= KilnBeats.fire(i, true, 0) == 1 && KilnBeats.fire(i, true, 3) < 0.2 && !KilnBeats.cold(i, true, 0) && KilnBeats.cold(i, true, 3) && KilnBeats.fire(i, true, KilnBeats.lights(i) + 0.4) > 1.3;
            for (boolean burnt : new boolean[]{false, true}) smooth &= Math.abs(KilnBeats.fire(i, burnt, KilnBeats.ABOVE) - 1) < 1e-9;
        }
        check("the Kiln's fires stay cold until each one's second", cold);
        check("fires that burnt before sink under the hand and leap up again", sinks);
        check("and all burn as they will for good before the view leaves them", smooth && KilnBeats.lights(7) < KilnBeats.LEANS && KilnBeats.column(KilnBeats.LEANS + 0.5) == 1);
        var people = new java.util.ArrayList<>(KilnBeats.OURS);
        people.addAll(KilnBeats.ALLIES);
        people.add(KilnBeats.HERO);
        boolean stand = true, view = true, faces = true;
        for (var a : people) {
            for (var b : people) stand &= a == b || Math.hypot(a.x() - b.x(), a.z() - b.z()) > 1.8;
            for (int[] c : KilnBeats.CAPS) stand &= Math.hypot(a.x() - c[0], a.z() - c[2]) > 1.8;
            stand &= Math.max(Math.abs(a.x()), Math.abs(a.z())) > 1.7;
            double yaw = Math.toRadians(a.yaw()), away = Math.hypot(a.x(), a.z());
            faces &= Math.abs(-Math.sin(yaw) * away + a.x()) < 1e-9 && Math.abs(Math.cos(yaw) * away + a.z()) < 1e-9;
            for (double t = 0; t < KilnBeats.FIRES - 0.3; t += 0.1) view &= KilnBeats.eye(t)[0][2] - a.z() > 3;
        }
        check("whoever is at the Kiln stands clear of the others, the pillars and the plinth, and looks at the hearth", stand && faces);
        check("and none stands in the view's way", view);
        for (double radius : new double[]{40, 120}) {
            LightRing ring = KilnBeats.galaxy(radius);
            boolean right = ring.starts() >= KilnBeats.ABOVE && ring.over(end - 1.4);
            for (double away = 0; away < ring.far(); away += radius / 50) right &= Math.abs(ring.radius(KilnBeats.reaches(ring, away)) - away) < 1e-6;
            check("the light comes to each star as it passes, and to all of them", right && ring.far() > radius);
        }
        check("few enough ships hang there", KilnBeats.SHIPS.length + KilnBeats.GLOAM.length <= 12);
    }

    /** The fifth of the Gloam's worlds wakes: the light goes all the way round before the card comes, and nothing in the picture covers anything else. */
    private static void wakes() {
        VoyageBeats.Kind kind = VoyageBeats.Kind.WOKEN;
        boolean on = WakeBeats.front(0) == 0 && Math.abs(WakeBeats.front(WakeBeats.ROUND) - Math.PI) < 1e-9;
        for (double t = 0; t < kind.length; t += 0.05) on &= WakeBeats.front(t + 0.05) >= WakeBeats.front(t) && (WakeBeats.edge(t) < 0.02 || WakeBeats.front(t) > 0);
        check("the light runs round the planet once the beam has struck, all the way before the card", on && WakeBeats.along(WakeBeats.STRUCK) == 1 && WakeBeats.ROUND < kind.card);
        check("its own light is up in time, whole or short", WakeBeats.own(true, kind.card) == 1 && WakeBeats.own(false, kind.from(false)) == 0 && WakeBeats.own(false, kind.length - 1) == 1);
        double[][] flat = new double[WakeBeats.ROW.length + 1][];
        flat[0] = new double[]{WakeBeats.RIGHT / WakeBeats.OFF, WakeBeats.UP / WakeBeats.OFF, 1 / WakeBeats.OFF};
        for (int i = 0; i < WakeBeats.ROW.length; i++) {
            double[] r = WakeBeats.ROW[i];
            double far = WakeBeats.OFF + r[2];
            flat[i + 1] = new double[]{r[0] / far, r[1] / far, r[3] / far};
        }
        boolean apart = WakeBeats.ROW.length == dev.primordia.core.voyage.Kindling.WAKE - 1, shown = true;
        for (double[] a : flat) {
            shown &= Math.abs(a[0]) + a[2] < 0.55 && a[1] + a[2] < 0.37; // of the lens, 1.2 times the window's height, less the bar over it
            for (double[] b : flat) apart &= a == b || Math.hypot(a[0] - b[0], a[1] - b[1]) > a[2] + b[2] + 0.01;
        }
        check("every world is in the picture, each clear of the others", apart && shown);
        check("the beam strikes the side that is seen", WakeBeats.STRIKES[2] < -0.5);
    }

    /** An empire's ships come to look: where the table of moments puts them, apart, and never on top of the pilot. */
    private static void greetings() {
        check("how they stand is what the memory is worth", GreetBeats.Stand.of(12) == GreetBeats.Stand.FULL && GreetBeats.Stand.of(6) == GreetBeats.Stand.COMES && GreetBeats.Stand.of(3) == GreetBeats.Stand.COMES
                && GreetBeats.Stand.of(0) == GreetBeats.Stand.WAITS && GreetBeats.Stand.of(-3) == GreetBeats.Stand.SIDE && GreetBeats.Stand.of(-6) == GreetBeats.Stand.SIDE && GreetBeats.Stand.of(-12) == GreetBeats.Stand.WARY);
        for (var stand : GreetBeats.Stand.values()) for (var heard : GreetBeats.Heard.values()) {
            boolean ok = true, open = true;
            var was = GreetBeats.ships(stand, heard, 0, false);
            for (double t = 0; t <= GreetBeats.LENGTH; t += 0.05) {
                var all = GreetBeats.ships(stand, heard, t, false);
                ok &= all.size() == was.size() && all.size() <= 12 && GreetBeats.ships(stand, heard, t, true).size() <= 6 && GreetBeats.ships(stand, heard, t, true).size() >= 2;
                for (int i = 0; i < all.size(); i++) {
                    var a = all.get(i);
                    ok &= Math.hypot(a.right(), a.ahead()) >= 20 && Math.hypot(a.right() - was.get(i).right(), a.ahead() - was.get(i).ahead()) < 7;
                    for (var b : all) ok &= a == b || Math.hypot(a.right() - b.right(), a.ahead() - b.ahead()) > 9;
                }
                if (stand == GreetBeats.Stand.FULL && heard == GreetBeats.Heard.TRADE) open &= all.stream().allMatch(s -> Math.abs(s.right()) > 8);
                was = all;
            }
            check(stand + " after " + heard + ": they come and go without jumps, apart and clear of the pilot", ok && open);
        }
        check("their light is out before they leave", GreetBeats.light(GreetBeats.LEAVE) == 0 && GreetBeats.light(0) == 0 && GreetBeats.light(6) > 0.99);
    }

    /** A Gloam raid over play: the dark comes in with its ring, leaves a floor of light, and lifts lamp by lamp. */
    private static void raids() {
        var ring = new LightRing(0, 0, 0, RaidBeats.FAR, LightRing.LEADS, LightRing.seconds(RaidBeats.FAR), true);
        check("the lamps go out with the ring, and some light is left", RaidBeats.comes(ring, 0) == 0 && RaidBeats.comes(ring, ring.starts() + ring.lasts()) == 1 && RaidBeats.FLOOR >= 0.25);
        for (int n : new int[]{0, 1, 7, RaidBeats.LAMPS}) {
            boolean ok = RaidBeats.back(n, 0) > 0.99 && RaidBeats.back(n, RaidBeats.BACK) < 0.01;
            for (double t = 0; t < RaidBeats.BACK; t += 0.05) ok &= RaidBeats.back(n, t + 0.05) <= RaidBeats.back(n, t) + 1e-9;
            check(n + " lamps: they come back and stay", ok);
        }
        check("the nearest lamp burns first", RaidBeats.lit(0, 9, 0.6) == 1 && RaidBeats.lit(8, 9, 0.6) == 0);
        check("the dark ends a way out", RaidBeats.reach(0) == 1 && RaidBeats.reach(RaidBeats.FAR) == 1 && RaidBeats.reach(RaidBeats.FAR + RaidBeats.FADES) == 0);
        check("crates stand for the share, a quarter at most", RaidBeats.crates(0, 60) == 0 && RaidBeats.crates(1, 400) == 1 && RaidBeats.crates(15, 60) == RaidBeats.CRATES && RaidBeats.crates(60, 60) == RaidBeats.CRATES && RaidBeats.crates(8, 64) == 4 && RaidBeats.crates(3, 0) == 0);
        check("a crate goes up once", RaidBeats.crate(1, 0) < 0 && RaidBeats.crate(0, 0) == 0 && RaidBeats.crate(0, RaidBeats.RISES) < 0);
        check("a raider falls all the way", RaidBeats.falls(0) == 0 && RaidBeats.falls(RaidBeats.FALLS) == 1 && RaidBeats.falls(9) == 1);
    }

    /** The way to the Kiln: allies come up beside the pilot or turn back, and the Gloam's ships leave the way open. */
    private static void crossings() {
        for (int n = 1; n <= 5; n++) {
            boolean apart = true, smooth = true, seen = true;
            List<GreetBeats.Ship> was = List.of(), wasBack = CrossBeats.back(n, 0);
            for (double t = 0; t <= CrossBeats.LENGTH; t += 0.05) {
                var all = CrossBeats.fleet(n, t);
                var home = CrossBeats.back(n, t);
                for (var ships : List.of(all, home)) for (int i = 0; i < ships.size(); i++) {
                    var a = ships.get(i);
                    apart &= Math.abs(a.right()) >= 12;
                    for (var b : ships) apart &= a == b || Math.hypot(a.right() - b.right(), a.ahead() - b.ahead()) > 5;
                }
                smooth &= all.size() >= was.size() && home.size() <= wasBack.size();
                for (int i = 0; i < was.size(); i++) smooth &= Math.abs(all.get(i).ahead() - was.get(i).ahead()) < 14;
                for (int i = 0; i < home.size(); i++) smooth &= Math.hypot(home.get(i).right() - wasBack.get(i).right(), home.get(i).ahead() - wasBack.get(i).ahead()) < 6;
                if (t > 5.1 && t < 10) seen &= all.size() == n && all.stream().allMatch(s -> s.ahead() > Math.abs(s.right()) * 0.7);
                was = all;
                wasBack = home;
            }
            check(n + " allies come up one after another, seen by the pilot and clear of them", apart && smooth && seen);
            check(n + " allies have all turned back when it is over", CrossBeats.back(n, 0).size() == n && CrossBeats.back(n, CrossBeats.backLength(n) + 0.01).isEmpty());
        }
        for (boolean few : new boolean[]{false, true}) {
            var lane = CrossBeats.lane(few);
            check("the Gloam's lane is open down the middle, and at most 8 ships" + (few ? ", or 4" : ""), lane.size() <= (few ? 4 : 8) && lane.stream().allMatch(s -> Math.abs(s[0]) >= 18 && s[2] > 30));
            check("they look on until the pilot is past", !CrossBeats.laneOver(0, 0, 1, few) && !CrossBeats.laneOver(lane.get(lane.size() - 1)[2], 150, 30, few) && CrossBeats.laneOver(180, 180, 30, few) && CrossBeats.laneOver(0, 0, 91, few));
        }
        check("their eyes are dim until somebody fires", CrossBeats.eyes(3, false) < 0.4 && CrossBeats.eyes(3, true) == 1);
    }

    /** A city changes hands: its pictures, its crowds and its light, for each way of winning it. */
    private static void cities() {
        var open = new CityBeats.Ground() {
            @Override
            public double top(double x, double z) { return 1; }

            @Override
            public boolean clear(double[] a, double[] b) { return true; }
        };
        var shut = new CityBeats.Ground() { // a cave, or a square built full
            @Override
            public double top(double x, double z) { return Double.NaN; }

            @Override
            public boolean clear(double[] a, double[] b) { return false; }
        };
        var stall = new CityBeats.Ground() { // a stall east of where the view would stand first
            @Override
            public double top(double x, double z) { return 1; }

            @Override
            public boolean clear(double[] a, double[] b) { return !(a[0] > 0 && b[0] > 7); }
        };
        check("the view steps aside for a stall", CityBeats.eyes(open).near()[0] == 0.8 && CityBeats.eyes(stall).near()[0] < 0 && CityBeats.eyes(stall).above() != null);
        check("a square with no room has a view all the same", CityBeats.eyes(shut).near() != null && CityBeats.eyes(shut).above() == null);
        for (var way : new LightRing.Light[]{LightRing.Light.FORCE, LightRing.Light.INFLUENCE, LightRing.Light.TRADE}) {
            for (double from : new double[]{0, CityBeats.SHORT_FROM}) for (var g : new CityBeats.Ground[]{open, shut}) {
                var eyes = CityBeats.eyes(g);
                boolean fine = true;
                for (double t = from; t <= CityBeats.LENGTH; t += 0.05) {
                    var v = CityBeats.view(way, new double[]{100, 64, -20}, eyes, t, from);
                    fine &= Double.isFinite(v.x() + v.y() + v.z() + v.yaw() + v.pitch()) && v.fov() > 30 && v.fov() < 90 && Math.hypot(v.x() - 100, v.z() + 20) < 90;
                }
                check(way + " has a picture at every moment, from " + from, fine);
                check(way + " comes out of the dark and goes back", CityBeats.view(way, new double[3], eyes, from, from).black() > 0.99 && CityBeats.view(way, new double[3], eyes, CityBeats.LENGTH, from).black() > 0.99);
                var r = CityBeats.ring(way, 0, 0, 0, 70, from);
                check(way + "'s light is out before the end, and its card can be read", r.over(CityBeats.LENGTH - 0.3) && CityBeats.card(way, from) < CityBeats.LENGTH - 1.5);
            }
            for (boolean ours : new boolean[]{true, false}) {
                var crowd = CityBeats.crowd(way, ours, 24, 5, open);
                boolean apart = true;
                for (var a : crowd) for (var b : crowd) apart &= a == b || Math.hypot(a.x() - b.x(), a.z() - b.z()) >= 1.7;
                check(way + "'s crowd stands apart, and the same each time", crowd.size() >= (ours ? 4 : 10) && apart && crowd.equals(CityBeats.crowd(way, ours, 24, 5, open)));
                check("nobody stands where nobody can", CityBeats.crowd(way, ours, 24, 5, shut).isEmpty());
            }
            boolean poses = true;
            for (double t = 0; t <= CityBeats.LENGTH; t += 0.1) poses &= CityPoses.hero(way, t) != null && CityPoses.ours(way, 1, t) != null && CityPoses.theirs(way, 1, 0.5, t) != null;
            check(way + "'s people have a pose at every moment", poses);
        }
    }

    /** The stage ends: a picture at every moment of each ending, in the open and where nothing is clear, and a place for every ruler. */
    private static void endings() {
        double[] at = {100, 64, -20};
        java.util.function.BiFunction<Double, java.util.function.Predicate<double[]>, CityBeats.Ground> land = (y, sees) -> new CityBeats.Ground() {
            @Override
            public double top(double x, double z) { return y; }

            @Override
            public boolean clear(double[] a, double[] b) { return sees.test(a); }
        };
        var open = land.apply(0.0, a -> true);
        var shut = land.apply(Double.NaN, a -> false);
        var hill = land.apply(0.0, a -> a[2] < 0); // a hill to the south of the Spire
        var north = java.util.List.of(new double[]{-150, -900}, new double[]{60, -700}, new double[]{800, 0});
        double top = EndingBeats.SPIRE_TOP;
        for (var g : java.util.List.of(open, shut, hill)) for (Ending e : Ending.values()) {
            var eyes = EndingBeats.eyes(g, top, north);
            boolean fine = true;
            for (double t = 0; t <= EndingBeats.LENGTH; t += 0.05) {
                var v = EndingBeats.view(e, at, eyes, top, t);
                fine &= Double.isFinite(v.x() + v.y() + v.z() + v.yaw() + v.pitch()) && v.fov() > 30 && v.fov() < 90 && v.y() > 64 && Math.hypot(v.x() - 100, v.z() + 20) < 90;
            }
            check(e + " has a picture at every moment", fine);
            check(e + " comes out of the dark and goes back", EndingBeats.view(e, at, eyes, top, 0).black() > 0.99 && EndingBeats.view(e, at, eyes, top, EndingBeats.LENGTH).black() > 0.99
                    && EndingBeats.view(e, at, eyes, top, 7).black() < 0.01);
        }
        var eyes = EndingBeats.eyes(open, top, north);
        check("the wide view looks to where most cities lie", eyes.wide() != null && eyes.wide()[2] > 40 && Math.sin(eyes.heads()) < -0.7);
        check("in the open the player stands to the south", Math.abs(eyes.front() - Math.PI / 2) < 0.01 && EndingBeats.hero(eyes, open).z() > 6);
        check("a hill sends the views to the other side", EndingBeats.eyes(hill, top, north).near()[2] < 0 && EndingBeats.eyes(hill, top, north).wide()[2] < 0);
        check("where nothing is clear there is no wide view", EndingBeats.eyes(shut, top, north).wide() == null && EndingBeats.eyes(shut, top, north).near() != null);
        check("a far city is seen in its own direction", Math.abs(EndingBeats.seen(-300, 400, 100)[0] + 60) < 0.001 && EndingBeats.seen(3, 4, 100)[1] == 4);
        for (int n = 1; n <= 12; n++) {
            var ring = EndingBeats.rulers(eyes, n, open);
            boolean apart = true, seen = true;
            for (var a : ring) for (var b : ring) apart &= a == b || Math.hypot(a.x() - b.x(), a.z() - b.z()) >= 3;
            var hero = EndingBeats.hero(eyes, open);
            for (var a : ring) seen &= Math.hypot(a.x() - hero.x(), a.z() - hero.z()) > 3;
            check(n + " rulers stand apart and clear of the player", ring.size() == Math.min(n, EndingBeats.RULERS) && apart && seen);
            check("all " + n + " lights are up before the card", EndingBeats.meets(Math.min(n, EndingBeats.RULERS)) < EndingBeats.CARD && EndingBeats.arc(n - 1, n) + EndingBeats.FLIES < EndingBeats.CARD);
        }
        check("one ally alone is not behind the Spire", EndingBeats.rulers(eyes, 1, open).get(0).z() > 0);
        check("nobody stands where nobody can", EndingBeats.rulers(eyes, 3, shut).stream().allMatch(java.util.Objects::isNull) && EndingBeats.town(eyes, 4, shut).isEmpty());
        var ring = EndingBeats.ring(0, 0, 0, 160);
        check("the last act's light is out before the card", ring.over(EndingBeats.CARD) && !ring.passed(1, 0, EndingBeats.OPENS));
        double[] a = EndingBeats.along(top, 90, 20, -40, 0), b = EndingBeats.along(top, 90, 20, -40, 1), m = EndingBeats.along(top, 90, 20, -40, 0.5);
        check("an arc goes from the top to its city, over the land", a[0] == 0 && a[1] == top && Math.abs(b[0] - 90) < 0.001 && Math.abs(b[1] - 20) < 0.001 && m[1] > 30);
        boolean poses = true;
        for (double t = 0; t <= EndingBeats.LENGTH; t += 0.1) poses &= dev.primordia.core.anim.EndingPoses.hero(t) != null && dev.primordia.core.anim.EndingPoses.town(2, t) != null && dev.primordia.core.anim.EndingPoses.ruler(1, 3, t) != null;
        for (dev.primordia.core.moment.LightRing.Light way : dev.primordia.core.moment.LightRing.Light.values()) for (double s = 0; s <= dev.primordia.core.anim.EndingPoses.GLAD; s += 0.25) poses &= dev.primordia.core.anim.EndingPoses.street(way, 1, s) != null;
        check("everyone has a pose at every moment", poses);
        // What each gives the Voyage.
        check("a city sends by how it came in", EndingGifts.items(false, true, false, false) == 4 && EndingGifts.items(false, true, true, false) == 2 && EndingGifts.items(false, true, true, true) == 0
                && EndingGifts.items(false, false, false, false) == 1 && EndingGifts.items(true, true, false, false) == 2);
        check("a last act's cities came in on one day", EndingGifts.together(java.util.Map.of("a", 3L, "b", 9L, "c", 9L, "d", 12L)).equals(java.util.Set.of("b", "c"))
                && EndingGifts.together(java.util.Map.of("a", 3L, "b", 9L)).equals(java.util.Set.of("b")) && EndingGifts.together(java.util.Map.<String, Long>of()).isEmpty());
        check("all of them send no more than fits", EndingGifts.fits(4, 22, 0, 256) == 2 && EndingGifts.fits(4, 24, 0, 256) == 0 && EndingGifts.fits(4, 0, 255, 256) == 1 && EndingGifts.fits(4, 0, 300, 256) == 0);
        check("an ally comes along three times, and never on the way home", EndingGifts.along(Ending.UNION, 2, false) && !EndingGifts.along(Ending.UNION, 3, false) && !EndingGifts.along(Ending.UNION, 0, true) && !EndingGifts.along(Ending.LAST_ACT, 0, false));
        for (Ending e : Ending.values()) check(e + " is known by its id", Ending.byId(e.id).orElseThrow() == e);
    }

    /** An apex's move becomes a player's: a place for it in each of the four arenas, whatever the seed, and a picture for every moment. */
    private static void grants() {
        var lands = new java.util.TreeMap<String, dev.primordia.core.arena.ArenaLand>(java.util.Map.of("mire", dev.primordia.core.arena.ArenaLand.HOLLOW, "ravager", dev.primordia.core.arena.ArenaLand.MESA, "scree", dev.primordia.core.arena.ArenaLand.SLOPE, "wreck", dev.primordia.core.arena.ArenaLand.SHIP,
                "mantis", dev.primordia.core.arena.ArenaLand.FIELD, "hart", dev.primordia.core.arena.ArenaLand.WOOD, "sun", dev.primordia.core.arena.ArenaLand.SAVANNA, "dune", dev.primordia.core.arena.ArenaLand.TEMPLE, "colossus", dev.primordia.core.arena.ArenaLand.LAKE, "stalker", dev.primordia.core.arena.ArenaLand.GROVE));
        lands.put("bellow", dev.primordia.core.arena.ArenaLand.CAVE);
        lands.put("elder", dev.primordia.core.arena.ArenaLand.CITY);
        var bodies = new java.util.TreeSet<>(lands.keySet());
        bodies.add("ribwalker"); // the Nether's has no arena
        for (var m : dev.primordia.core.tribe.ApexMove.values()) check(m + " has a scene", GrantBeats.known(m.body) && bodies.contains(m.body));
        for (var e : lands.entrySet()) for (long seed : new long[]{1, 7, 20261228L}) {
            var plan = dev.primordia.core.arena.ArenaPlan.of(e.getValue(), seed);
            var at = plan.apex();
            double[] cost = new double[1];
            var stage = GrantBeats.find(new GrantBeats.Ground() {
                @Override
                public double top(int x, int z) {
                    int y = plan.ground(x, z);
                    return y == 0 ? Double.NaN : y;
                }

                @Override
                public boolean open(double x, double y, double z) {
                    String b = plan.block((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
                    return b.equals("air") || b.equals("water") && e.getKey().equals("elder") || b.contains("grass") && !b.contains("block") || b.contains("fern") || b.contains("flower") || b.contains("vine")
                            || b.contains("wheat") || b.contains("bush") || b.equals("snow[layers=1]") || b.equals("snow[layers=2]"); // low, or taken away
                }
            }, GrantBeats.sight(e.getKey(), false, 1), at.x(), at.z(), 0, 0, 40, GrantBeats.grown(e.getKey(), 2), cost);
            check("a place for the " + e.getKey() + "'s scene, seed " + seed + ": " + cost[0], stage != null && cost[0] < 30);
        }
        var flat = new GrantBeats.Stage(10, 64, -5, 90, 1.3);
        double[] ahead = flat.at(0, 0, 1);
        check("a stage that faces west has its front there", Math.abs(ahead[0] - 8.7) < 1e-9 && Math.abs(ahead[2] + 5) < 1e-9);
        check("whoever stands before it looks back east", Math.abs(Math.cos(Math.toRadians(flat.facing(new double[]{0, 5}, new double[]{0, 0}) + 90)) - 1) < 1e-9);
        for (String body : bodies) for (boolean friend : new boolean[]{true, false}) {
            boolean fine = true;
            for (int players = 1; players <= 4; players++) for (double[] mark : GrantBeats.marks(players)) for (double t = 0; t <= GrantBeats.LENGTH; t += 0.05) {
                View v = GrantBeats.view(flat, friend, mark, players, t, 0);
                fine &= Double.isFinite(v.x() + v.y() + v.z() + v.yaw() + v.pitch()) && v.black() >= 0 && v.black() <= 1 && v.y() > 64.5;
            }
            for (double t = 0; t <= GrantBeats.LENGTH; t += 0.05) {
                var p = GrantPoses.player(body, friend, t);
                var q = friend ? GrantPoses.apex(body, t) : GrantPoses.spirit(body, t);
                for (var c : dev.primordia.core.anim.FightPose.Ch.values()) fine &= Double.isFinite(p.get(c) + q.get(c));
                for (int i = 0; i < GrantFx.foes(body, friend); i++) for (double n : GrantFx.foe(body, i, t)) fine &= Double.isFinite(n) && Math.abs(n) < 500;
            }
            int[] sides = {0, 0};
            int most = 0;
            var pen = new dev.primordia.core.fx.FxPen() {
                @Override
                protected void side(String block, float[] p, float u0, float v0, float u1, float v1, int argb, boolean bright) {
                    sides[0]++;
                    for (float n : p) if (!Float.isFinite(n)) sides[1]++;
                }
            };
            for (double t = 0; t <= GrantBeats.LENGTH; t += 0.05) {
                sides[0] = 0;
                GrantFx.draw(pen, flat, new double[]{0, 60, 0}, new double[]{0, 4.9}, body, friend, t);
                fine &= sides[1] == 0 && sides[0] < 14000;
                most = Math.max(most, sides[0]);
            }
            check("every moment of the " + body + (friend ? " befriended" : " beaten") + " can be drawn, " + most + " sides at most", fine && most > 50);
        }
        for (var e : GrantSight.apexes().entrySet()) {
            double shakes = GrantSight.shakes(e.getValue(), e.getKey());
            check(e.getKey() + " lies still when it is beaten: " + shakes, shakes < 0.001);
            double under = GrantSight.lies(e.getValue(), e.getKey())[0];
            check(e.getKey() + " lies on the ground when it is beaten and not in it: " + under, under < 0.2);
            for (boolean friend : new boolean[]{true, false}) for (double high : GrantSight.HEIGHTS) for (double t : new double[]{2.4, 4, 8.5}) {
                double hidden = GrantSight.hidden(GrantSight.frame(e.getValue(), e.getKey(), friend, LookPreview.starter(dev.primordia.core.genome.Paint.DEFAULT), high, t));
                check(e.getKey() + " leaves a player " + high + " high to be seen, friend " + friend + " at " + t + ": " + hidden, hidden < 0.2);
            }
        }
        check("it starts and ends in the dark", GrantBeats.view(flat, true, new double[]{0, 4.9}, 1, 0, 0).black() > 0.99 && GrantBeats.view(flat, true, new double[]{0, 4.9}, 1, GrantBeats.LENGTH, 0).black() > 0.99);
    }

    private static void watch() {
        Watch.Stand dawn = Watch.stand(21_600), noon = Watch.stand(24_000 + 6000), night = Watch.stand(24_000 + 15_000);
        check("a new world's first star stands low beyond the valley, in the first view", dawn.ahead() > 500 && Math.toDegrees(Math.atan2(dawn.up(), dawn.ahead())) < 20 && dawn.beam() == 0);
        check("by noon it is over its spot, high", noon.ahead() == 0 && noon.up() > 200);
        check("by night it hangs where the opening finds it, lit", Math.abs(night.up() - Watch.HANG) < 0.01 && night.reveal() > 1 && night.beam() > 0.99 && Watch.lights(24_000 + 15_000));
        check("it takes no light to the first dark hours", !Watch.lights(21_600) && !Watch.lights(15_000));
        Watch.Stand was = dawn;
        for (int t = 21_600; t < 24_000 * 4; t += 20) {
            Watch.Stand s = Watch.stand(t);
            check("it never jumps, at " + t, Math.hypot(s.ahead() - was.ahead(), s.up() - was.up()) < 8);
            check("its light is only on the ground while it hangs, at " + t, s.beam() < 0.01 || s.up() < Watch.HANG + 0.5);
            check("the day runs down, at " + t, Watch.dayLeft(t) >= 0 && Watch.dayLeft(t) <= 1 && (Watch.stand(t).beam() < 0.5 || Watch.dayLeft(t) == 0));
            was = s;
        }
        double[] before = Watch.shadow(24_000 + 5600, Watch.stand(24_000 + 5600)), at = Watch.shadow(30_000, noon), after = Watch.shadow(24_000 + 6400, Watch.stand(24_000 + 6400));
        check("its shadow crosses from west to east and lies on the spot at noon", before[0] < -10 && Math.abs(at[0]) < 0.01 && after[0] > 10 && at[1] > 0.3);
        check("there is none at night", Watch.shadow(40_000, night)[1] == 0);
        check("taken away, it is dark and gone", Watch.leaving(night, Watch.LEAVES).up() > 400 && Watch.leaving(night, 1).beam() == 0 && Watch.leaving(night, 0).equals(night));
        check("it blinks twice and stops", Watch.answer(0) < 0.01 && Watch.answer(Watch.ANSWERS / 4) > 0.99 && Watch.answer(Watch.ANSWERS) < 0.01 && Watch.answer(9) == 0);
        check("whoever only made a Nest is known by nothing", Habit.most(Habit.points(0, 14, 0, 0, 180)).isEmpty());
        check("three kills make a hunter, and a long swim a swimmer", Habit.most(Habit.points(3, 16, 20, 10, 300)).orElseThrow() == Habit.HUNTER && Habit.most(Habit.points(1, 10, 0, 200, 300)).orElseThrow() == Habit.SWIMMER);
        for (Habit h : Habit.values()) check(h + " is found by its id", Habit.byId(h.id()).orElseThrow() == h);
    }

    private static void cuts() {
        Cut c = Cut.of(10, 12, 20, 23);
        check("a cut is as long as its pieces", c.length() == 5);
        check("it jumps from piece to piece", c.film(1) == 11 && c.film(2) == 20 && c.film(9) == 23);
        check("and knows when the film gets somewhere", c.clock(11) == 1 && c.clock(21) == 3 && c.clock(15) == 2 && c.clock(5) == 0);
        check("full is about a minute, short is twelve seconds", Opening.FULL.length() == 70 && Math.abs(Opening.SHORT.length() - 12) < 0.05);
        for (Cut k : new Cut[]{Opening.FULL, Opening.HANGING, Opening.SHORT, Opening.ENCLOSED}) {
            double swap = k.clock(Opening.SWAP), splash = k.clock(Opening.SPLASH), free = k.clock(Opening.FREE);
            check("every cut swaps, then splashes, then frees the player", swap < splash && splash < free && free <= k.length());
            // From the swap to the splash the player must not see the pool they already lie in.
            Spots s = Spots.find(HERE, FLAT);
            View v = Opening.view(k.film(swap), HERE, s, STAND, k != Opening.ENCLOSED);
            check("the swap is hidden", v.black() > 0.9 || v.white() > 0.9 || Opening.inside(k.film(swap)) || k == Opening.SHORT);
        }
        check("under a roof there is one cut", Opening.cut(Opening.Length.FULL, false, true) == Opening.ENCLOSED && Opening.cut(Opening.Length.SHORT, false, false) == Opening.ENCLOSED);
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
        check("in open water the last view looks where it likes", open.under() == 0);
        double bank = Math.hypot(HERE.poolX() - HERE.x(), HERE.poolZ() - HERE.z()) + 1; // a wall of earth just past the stone
        Spots.Ground shut = new Spots.Ground() {
            @Override
            public double top(double x, double z) { return 64; }

            @Override
            public boolean clear(double[] a, double[] b) { return Math.hypot(b[0] - HERE.x(), b[2] - HERE.z()) < bank; }
        };
        View last = Opening.view(Opening.CRACK, HERE, Spots.find(HERE, shut), STAND, true);
        double yaw = Math.toRadians(last.yaw());
        double[] eye = {last.x(), last.y(), last.z()}, look = {last.x() - Math.sin(yaw) * 3, last.y(), last.z() + Math.cos(yaw) * 3};
        check("and with a wall there it turns to the water", shut.clear(eye, look));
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
        SleepStage stage = SleepStage.find(BED, FLAT, land((x, z) -> 64), FEET), none = new SleepStage(BED, 1, null, null, 1);
        double[] spot = stage.spot(), eye = {0.5, 65.6, 2.2};
        check("the outside view has a place, beside the Nest", spot != null && Math.hypot(spot[0] - BED.x(), spot[2] - BED.z()) < 7);
        boolean fine = true, still = true;
        View first = Sleep.view(4, BED, stage, eye, 30, 10);
        for (Cut k : new Cut[]{Sleep.FULL, Sleep.SHORT, Sleep.ENCLOSED}) for (double at = 0; at < k.length(); at += 0.05) {
            double t = k.film(at);
            fine &= !bad(Sleep.view(t, BED, stage, eye, 30, 10)) && !bad(Sleep.view(t, BED, none, eye, 30, 10));
            View v = Sleep.view(t, BED, stage, eye, 30, 10);
            if (v.body()) still &= v.x() == first.x() && v.y() == first.y() && v.z() == first.z() && v.yaw() == first.yaw() && v.pitch() == first.pitch();
        }
        check("every view of the sleep is a real one", fine);
        check("the view never moves while the land closes and the winter goes by", still && first.body());
        View end = Sleep.view(Sleep.END, BED, stage, eye, 30, 10), begins = Sleep.view(0, BED, stage, eye, 30, 10);
        check("it begins and ends in the player's own eyes", begins.x() == eye[0] && Math.abs(begins.yaw() - 30) < 1e-6 && begins.bars() == 0 && end.own() == 1 && end.bars() == 0 && end.white() == 0 && end.black() == 0);
        // The way the view faces and the place face: the game's degrees, 0 south and 90 west.
        check("they wake looking ahead", Math.abs(Sleep.view(45, BED, stage, eye, 0, 0).yaw() - 45) < 1.5);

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
        check("the giant comes, bends to the shell and goes on", Sleep.giant(18).along() < -6 && stops.bows() > 0.9 && stops.walks() < 0.1 && Math.abs(stops.along()) < 0.1 && Sleep.giant(25.9).along() > 12 && Sleep.giant(10) == null);
        check("pushes break it", Sleep.broken(37, 0) == 0 && Sleep.broken(37, 1) == 1 && Sleep.broken(38, 2) == 2 && Sleep.broken(Sleep.BREAKS, 0) == Sleep.PUSHES);
        check("left alone it breaks by itself, a crack at a time", Sleep.broken(41, 0) == 1 && Sleep.broken(43, 0) == 2 && Sleep.BREAKS - Sleep.PUSH == 8);
        check("in the short one a single push does it", Sleep.broken(Sleep.SHORT.film(Sleep.SHORT.clock(42)), 0) == Sleep.PUSHES - 1);
        check("both hands change, the right one first", Sleep.changed(true, 30.5) == 1 && Sleep.changed(false, 30.5) == 0 && Sleep.changed(false, 34) == 1);
        check("the heart quickens in the shell", Sleep.beats(30) - Sleep.beats(27) < Sleep.beats(43) - Sleep.beats(40));
        check("the sleeper shows until the shell has closed, and again when it opens", Sleep.bodyShown(9) && !Sleep.bodyShown(30) && Sleep.bodyShown(45));
    }

    private static final SleepStage.Feet FEET = new SleepStage.Feet(3.2, 2, 1);

    private interface Hills { double at(int x, int z); }

    private static SleepStage.Land land(Hills h) {
        return new SleepStage.Land() {
            @Override
            public double top(int x, int z) { return h.at(x, z); }

            @Override
            public boolean blocked(int x, int z) { return false; }
        };
    }

    /** Whatever the land, the giant's feet are on it: never over a drop, never deep in a hill. */
    private static void giantOnLand() {
        // How far a column lies ahead of the Nest, and to its right.
        double k = Math.sqrt(0.5);
        java.util.Map<String, Hills> lands = new java.util.LinkedHashMap<>();
        lands.put("flat", (x, z) -> 64);
        lands.put("half blocks and snow layers", (x, z) -> 64 + ((x * 7 + z * 3 & 7) / 8.0) * 0.5);
        lands.put("a ledge with a deep drop ahead", (x, z) -> (z - x) * k > 3 ? 50 : 64);
        lands.put("a ledge with the drop to its left", (x, z) -> (-x - z) * k < -4 ? 48 : 64);
        lands.put("a ledge that ends on three sides", (x, z) -> (z - x) * k > 9 || (-x - z) * k > 4 ? 40 : 64);
        lands.put("a small ledge", (x, z) -> Math.abs(x) > 9 || Math.abs(z) > 14 ? 40 : 64);
        lands.put("a steady slope", (x, z) -> 64 + Math.floor((z - x) * k * 0.4));
        lands.put("a slope across", (x, z) -> 64 + Math.floor(-(x + z) * k * 0.35));
        lands.put("a terraced shore", (x, z) -> 64 + Math.max(-4, Math.min(0, Math.floor((4 - (z - x) * k) / 5))));
        lands.put("bumpy ground", (x, z) -> 64 + Math.floor(1.4 * Math.sin(x * 0.21) + 1.2 * Math.cos(z * 0.17) + 0.4));
        lands.put("a frozen lake", (x, z) -> (z - x) * k > 4 ? 63.95 : 65);
        for (var l : lands.entrySet()) {
            SleepStage.Land land = land((x, z) -> l.getValue().at(x, z));
            Place bed = new Place(BED.x(), land.top(0, 0), BED.z(), BED.poolX(), BED.water(), BED.poolZ(), BED.bed());
            Spots.Ground sees = new Spots.Ground() {
                @Override
                public double top(double x, double z) { return land.top((int) Math.floor(x), (int) Math.floor(z)); }

                @Override
                public boolean clear(double[] a, double[] b) { return true; }
            };
            boolean seen = true, off = true, smooth = true;
            double worst = 0;
            String where = "";
            int came = 0;
            SleepStage first = null;
            for (dev.primordia.core.genome.Genome g : giants()) {
                var rig = new dev.primordia.core.anim.CreatureRig(g, RealParts.PARTS);
                double full = Math.clamp(5.2 / Math.max(0.1, rig.bodyHeight() + g.maxRadius()), 2, 10);
                SleepStage s = SleepStage.find(bed, sees, land, SleepStage.Feet.of(rig, full));
                if (s.walk() == null) continue;
                double size = full * s.share();
                came++;
                if (first == null) first = s;
                SleepStage.Stand was = null;
                for (double t = Sleep.WINTER + 0.2; t <= Sleep.INSIDE; t += 0.05) {
                    SleepStage.Stand at = s.walk().at(t);
                    off &= Math.hypot(at.x() - bed.x(), at.z() - bed.z()) > 1.9;
                    smooth &= was == null || Math.abs(at.y() - was.y()) < 0.35;
                    was = at;
                    var ground = at.ground(land, size);
                    var pose = rig.pose(new dev.primordia.core.anim.CreatureRig.Motion(at.gone() / size * rig.plan().frequency(1), t, 0, at.walks()), ground);
                    for (var leg : pose.legs()) if (leg.planted()) {
                        double gap = Math.abs(leg.foot().y() - ground.at(leg.foot().x(), leg.foot().z())) * size;
                        if (gap > worst) where = String.format("%.1f, %.1f size at %.2f s, along %.1f", gap, size, t, at.gone());
                        worst = Math.max(worst, gap);
                    }
                    if (t > 21 && t < 22.6) {
                        View v = Sleep.view(t, bed, s, new double[]{0.5, 65.6, 2.2}, 0, 0);
                        double way = Math.toDegrees(Math.atan2(-(at.x() - v.x()), at.z() - v.z())) - v.yaw();
                        seen &= Math.abs(((way % 360) + 540) % 360 - 180) < 40;
                    }
                }
            }
            check("on " + l.getKey() + " most giants find a way (" + came + ")", came >= 10);
            if (first == null) continue;
            check("on " + l.getKey() + " its feet are on the ground (" + where + ")", worst < 0.3);
            check("on " + l.getKey() + " it is in the picture, goes round the shell and never jumps", seen && off && smooth);
            System.out.printf("  %s: %d of 16 come, turned %.0f, hand %d, feet at most %.2f blocks off%n", l.getKey(), came, Math.IEEEremainder(Math.toDegrees(first.place().turn() - bed.turn()), 360), first.hand(), worst);
        }
        SleepStage peak = SleepStage.find(BED, FLAT, land((x, z) -> Math.hypot(x, z) < 4 ? 64 : 30), FEET);
        check("on a peak no giant comes, and the scene still has its view", peak.walk() == null && peak.spot() != null);
        check("nor over land that isn't there yet", SleepStage.find(BED, FLAT, land((x, z) -> Double.NaN), FEET).walk() == null);
        check("a foot stands on the column it is over", SleepStage.under(land((x, z) -> x), 3.2, 1) == 3 && SleepStage.under(land((x, z) -> x), 3.85, 1) == 3);
    }

    /** The bodies a land may send: the wild designs' own, with four legs, two and more. */
    private static java.util.List<dev.primordia.core.genome.Genome> giants() {
        var out = new java.util.ArrayList<dev.primordia.core.genome.Genome>();
        for (int row = 0; row < 4; row++) for (int i = 0; i < 4; i++) out.add(RealParts.species(7, row, i));
        return out;
    }

    /** The grand acts: when each thing comes, and that what is drawn stays within its bounds. */
    private static void acts() {
        check("the strike sets out while the call is still seen", ActBeats.SETS_OUT < ActBeats.CALL && ActPoses.call(ActBeats.SETS_OUT) != null && ActPoses.call(ActBeats.POSE) == null);
        check("the line goes up, then goes out from the ground up", ActBeats.head(0.5) == 0 && ActBeats.head(2) == 1 && ActBeats.foot(2) == 0 && ActBeats.foot(3) == 1);
        check("every stone lands within the strike", ActBeats.lands(ActBeats.STONES - 1) < ActBeats.STRIKE - 1);
        int most = 0;
        for (double from = 0; from < 40; from += 0.05) {
            int in = 0;
            for (int i = 0; i < 12; i++) if (ActBeats.flash(i) >= from && ActBeats.flash(i) < from + 1) in++;
            most = Math.max(most, in);
        }
        check("lightning never flashes more than three times in a second: " + most, most <= 3);
        check("a flash is seen when it strikes and gone soon after", ActBeats.flashes(ActBeats.flash(2) + 0.01) != null && ActBeats.flashes(ActBeats.flash(2) + 0.4) == null && ActBeats.flashes(1) == null && ActBeats.flashes(ActBeats.flash(5) + 0.01)[0] == 5);
        double[][] gates = {{0, 36, 0, 1}, {-36, 0, -1, 0}, {0, -36, 0, -1}, {36, 0, 1, 0}};
        for (GrandAct a : GrandAct.values()) {
            check(a + " stays while it is told of, and goes when it isn't", ActBeats.stays(a, 100, 0.9) == 1 && !ActBeats.over(a, 100, 2) && ActBeats.over(a, 100, 12) && !ActBeats.over(a, 2, 12));
            if (a.kind == GrandAct.Kind.LAST || a == GrandAct.HARD_HULLS) continue;
            boolean[] fine = {true};
            int[] n = new int[2], top = new int[2];
            var place = new ActFx.Place(0, 0, 0, 40, 12, a == GrandAct.STONEFALL ? new double[][]{{10, 5}, {-12, 8}} : gates, false, false, false, (x, z) -> Math.hypot(x, z) > 9 && Math.hypot(x, z) < 30 ? 8 : 1);
            var solid = new dev.primordia.core.fx.FxPen() {
                @Override
                protected void side(String block, float[] p, float u0, float v0, float u1, float v1, int argb, boolean bright) {
                    n[0]++;
                    for (float f : p) fine[0] &= Math.abs(f) < 200;
                }
            };
            LightPen light = new LightPen() {
                private void lit(double k, double... at) {
                    if (k < 0.01) return;
                    n[1]++;
                    for (double d : at) fine[0] &= Math.abs(d) < 200;
                }

                @Override
                public void glow(double x, double y, double z, double r, int rgb, double k) { lit(k, x, y, z, r); }

                @Override
                public void spark(double x, double y, double z, double size, int hot, int rgb, double k) { lit(k, x, y, z, size); }

                @Override
                public void ring(double x, double y, double z, double r, double wide, double high, int rgb, double k) { lit(k, x, y, z, r); }

                @Override
                public void beam(double ax, double ay, double az, double bx, double by, double bz, double wide, int rgb, double k, double far) { lit(k, ax, ay, az, bx, by, bz); }

                @Override
                public void pixel(double x, double y, double z, double right, double up, double size, int rgb, double k) { fine[0] &= Math.abs(x) + Math.abs(y) + Math.abs(z) < 300; }
            };
            for (double t = 0; t < 60; t += 0.1) {
                n[0] = n[1] = 0;
                ActFx.solids(solid, a, place, t, 1);
                ActFx.lights(light, a, place, t, 1);
                for (int i = 0; i < 2; i++) top[i] = Math.max(top[i], n[i]);
            }
            check(a + " is seen, near its city, with at most 400 bits of light: " + top[0] / 6 + " solids, " + top[1], fine[0] && top[0] + top[1] > 0 && top[1] <= 400 && top[0] / 6 <= 800);
        }
        double[][] four = {{0, 60, 0, 1}, {-60, 0, -1, 0}, {0, -60, 0, -1}, {60, 0, 1, 0}};
        ActFx.nearest(four, 90, 10);
        check("what happens at one gate happens at the one nearest to whoever looks, and the way out goes with it", four[0][0] == 60 && four[0][2] == 1 && four[3][0] == -60);
        check("the plate that turns a blow stands towards it", ActFx.plate(1, 0) == 10 && ActFx.plate(0, 1) != ActFx.plate(0, -1) && ActFx.plate(-1, -0.01) < 20);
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

    private static void square() {
        int n = SquareShow.STRINGS * SquareShow.LANTERNS;
        check("a string is tied at both ends and hangs in the middle", SquareShow.sag(0) == 0 && SquareShow.sag(1) == 0 && SquareShow.sag(0.5) == 1);
        check("lanterns go up one after another", SquareShow.up(0, 0.3, -1) > 0 && SquareShow.up(5, 0.3, -1) == 0 && SquareShow.up(n - 1, 10, -1) == 1);
        check("and come down one after another, all of them by the end", SquareShow.up(0, 60, 0.6) == 0 && SquareShow.up(n - 1, 60, 0.6) == 1 && SquareShow.over(n, 5) && SquareShow.up(n - 1, 60, 5) == 0 && !SquareShow.over(n, 1) && !SquareShow.over(n, -1));
        boolean above = true;
        for (int i = 0; i < SquareShow.COINS; i++) for (double t = 0; t < 6; t += 0.05) above &= SquareShow.coin(i, t)[1] >= -1e-9;
        check("coins hop and never sink, and are gone before the scene is", above && SquareShow.coin(SquareShow.COINS - 1, SquareShow.Kind.COINS.seconds())[2] == 0);
        check("a kind nobody knows is none", SquareShow.Kind.of(99) == SquareShow.Kind.NONE && SquareShow.Kind.of(-1) == SquareShow.Kind.NONE);
    }

    private static void turns() {
        var all = java.util.EnumSet.allOf(Turn.class);
        check("of all that want the top middle one has it", all.stream().filter(t -> t.has(all)).count() == 1 && Turn.SCENE.has(all));
        var founding = java.util.EnumSet.of(Turn.FOUNDING);
        check("the founding card shows when it is alone", Turn.FOUNDING.has(founding) && Turn.reading(founding));
        founding.add(Turn.BEFRIENDING);
        check("it waits for a befriending, and there is nothing to read then", !Turn.FOUNDING.may(founding) && Turn.BEFRIENDING.has(founding) && !Turn.reading(founding));
        var after = java.util.EnumSet.of(Turn.MOMENT, Turn.FOUNDING, Turn.SHIP_KEYS);
        check("the card after a scene goes before the founding's, and that before a ship's keys", Turn.MOMENT.has(after) && !Turn.FOUNDING.has(after) && !Turn.SHIP_KEYS.has(after));
        check("a large title goes before the recap and the founding card", !Turn.FOUNDING.may(java.util.EnumSet.of(Turn.TITLE)) && !Turn.RECAP.may(java.util.EnumSet.of(Turn.TITLE)));
        check("a call waits for a siege, a scene and a card, and then has its turn", !Turn.CALL.may(java.util.EnumSet.of(Turn.FIGHT, Turn.CALL)) && !Turn.CALL.may(java.util.EnumSet.of(Turn.SCENE))
                && !Turn.CALL.may(java.util.EnumSet.of(Turn.RECAP)) && Turn.CALL.has(java.util.EnumSet.of(Turn.CALL)));
        check("cards don't wait for a fight", Turn.RECAP.may(java.util.EnumSet.of(Turn.FIGHT)) && Turn.SHIP_KEYS.may(java.util.EnumSet.of(Turn.FIGHT)));
        check("nothing is read under an open screen", !Turn.reading(java.util.EnumSet.of(Turn.SCREEN, Turn.RECAP)));
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
