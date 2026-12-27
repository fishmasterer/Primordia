package dev.primordia.core;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.ground.BodyMarks;
import dev.primordia.core.ground.FootStamp;
import dev.primordia.core.ground.PlantLean;
import dev.primordia.core.ground.ShadowMask;
import dev.primordia.core.ground.SunSlant;

import java.util.List;

/** Dependency-free checks for how bodies touch the ground: shadows, footprints, plants and what they carry. Run with {@code ./gradlew groundTests}. */
public final class GroundTests {
    private static int passed, failed;

    public static void main(String[] args) {
        sun();
        shadow();
        prints();
        marks();
        plants();
        trails();
        System.out.println("Ground tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void sun() {
        SunSlant noon = SunSlant.of(0, 1), morning = SunSlant.of(-1, 1), evening = SunSlant.of(1, 1), night = SunSlant.of(Math.PI, 1), roof = SunSlant.of(-1, 0);
        check("at noon a shadow lies under the body, a little to the north", Math.abs(noon.dx()) < 1e-6 && noon.dz() < 0 && noon.dz() > -0.4);
        check("a morning's falls to the west", morning.dx() < -0.8);
        check("an evening's falls to the east", evening.dx() > 0.8);
        check("moonlight casts a fainter one", night.alpha() < noon.alpha() && night.alpha() > roof.alpha());
        check("under a roof it lies straight under the body", roof.dx() == 0 && roof.dz() == 0 && roof.alpha() > 0);
        double last = SunSlant.of(0, 1).dx(), jump = 0;
        for (double a = 0; a < Math.PI * 2; a += 0.002) {
            SunSlant s = SunSlant.of(a, 1);
            jump = Math.max(jump, Math.abs(s.dx() - last));
            last = s.dx();
            if (Math.hypot(s.dx(), s.dz()) > SunSlant.LONGEST + 1e-9) check("no shadow is longer than the longest at " + a, false);
        }
        check("the sun's turn and the change to the moon never make it jump (" + jump + ")", jump < 0.05);
    }

    private static final ShadowMask.Place HERE = (x, y, z, out) -> {
        out[0] = x;
        out[1] = y;
        out[2] = z;
    };

    private static OrientedBox box(double x, double y, double z, double half) {
        return new OrientedBox(new Vec3(x, y, z), new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), half, half, half, OrientedBox.Paint.BASE);
    }

    /** The shadow's area on a flat floor (or one {@code up} higher), and its middle. */
    private static double[] area(ShadowMask m, double up) {
        double[] a = new double[4];
        for (int x = -8; x < 8; x++) for (int z = -8; z < 8; z++) m.column(x, z, up, (x0, z0, x1, z1) -> {
            double s = (x1 - x0) * (z1 - z0);
            a[0] += s;
            a[1] += s * (x0 + x1) / 2;
            a[2] += s * (z0 + z1) / 2;
            a[3]++;
        });
        a[1] /= a[0];
        a[2] /= a[0];
        return a;
    }

    private static void shadow() {
        ShadowMask m = new ShadowMask();
        SunSlant down = new SunSlant(0, 0, 1), slant = new SunSlant(1, 0, 1);
        check("nothing casts nothing", !m.cast(List.of(), HERE, 0.5, 0.5, 0, down));
        check("a box casts", m.cast(List.of(box(0, 1, 0, 0.5)), HERE, 0.5, 0.5, 0, down));
        double[] flat = area(m, 0);
        check("a block casts a block's shadow straight down: " + flat[0], Math.abs(flat[0] - 1) < 0.02);
        check("as one rectangle", flat[3] == 1);
        m.cast(List.of(box(0, 1, 0, 0.5), box(0.1, 1.2, 0, 0.3)), HERE, 0.5, 0.5, 0, down);
        check("a box in another's shadow adds nothing", Math.abs(area(m, 0)[0] - 1) < 0.02);
        m.cast(List.of(box(0, 1, 0, 0.5)), HERE, 0.5, 0.5, 0, slant);
        double[] side = area(m, 0);
        check("a slanting light moves it along by its height: " + side[1], Math.abs(side[1] - 1.5) < 0.07);
        check("and draws it out: " + side[0], Math.abs(side[0] - 2) < 0.15);
        double[] step = area(m, 0.5);
        check("on ground half a block up it falls half a block nearer: " + step[1], Math.abs(step[1] - 1) < 0.07);
        check("and is as large", Math.abs(step[0] - side[0]) < 0.02);
        check("a small body has the ground's own pixels", m.res() == 16);
        m.cast(List.of(box(0, 6, 0, 6)), HERE, 0.5, 0.5, 0, down);
        check("a giant has bigger ones, and all of its shadow: " + m.res(), m.res() == 8 && Math.abs(m.east() - m.west() - 12) < 0.5);
    }

    private static void prints() {
        for (FootStamp.Kind k : FootStamp.Kind.values()) for (int s = 0; s < FootStamp.SIZES.length; s++) {
            int least = Integer.MAX_VALUE, most = 0;
            boolean edge = false;
            for (int h = 0; h < FootStamp.HEADINGS; h++) {
                int n = 0;
                for (int x = 0; x < FootStamp.CELL; x++) for (int y = 0; y < FootStamp.CELL; y++) {
                    if (FootStamp.depth(FootStamp.column(h) + x, FootStamp.row(k, s) + y) == 0) continue;
                    n++;
                    edge |= x == 0 || y == 0 || x == FootStamp.CELL - 1 || y == FootStamp.CELL - 1;
                }
                least = Math.min(least, n);
                most = Math.max(most, n);
            }
            check(k + " " + FootStamp.SIZES[s] + " leaves a mark whichever way it points: " + least + " to " + most, least >= 1 && most <= least * 2 + 4);
            check(k + " " + FootStamp.SIZES[s] + " fits its square", !edge);
        }
        // Looking south (yaw 0) toes point down the sheet; looking west (yaw 90), to the left.
        int row = FootStamp.row(FootStamp.Kind.TALON, 4);
        check("a talon's middle toe points where it looks", FootStamp.depth(FootStamp.column(0) + 8, row + 14) > 0 && FootStamp.depth(FootStamp.column(4) + 1, row + 8) > 0);
        check("headings wrap round", FootStamp.heading(-90) == FootStamp.heading(270) && FootStamp.heading(359) == 0);
        check("legs leave their own feet", FootStamp.Kind.of("primordia:leg_raptor") == FootStamp.Kind.TALON && FootStamp.Kind.of("leg_pillar") == FootStamp.Kind.PILLAR
                && FootStamp.Kind.of("other:leg_new") == FootStamp.Kind.PAW);
    }

    private static void marks() {
        BodyMarks m = new BodyMarks();
        var mud = new BodyMarks.Around(false, false, false, true, false, false, false, true);
        var water = new BodyMarks.Around(true, false, false, false, false, false, false, true);
        for (int i = 0; i < 100; i++) m.step(mud, 0.2);
        check("walking in mud muddies", m.mud() == 1 && m.wet() == 0);
        m.step(water, 0.2);
        check("water soaks at once", m.wet() == 1 && m.mud() < 1);
        for (int i = 0; i < 20; i++) m.step(water, 0.2);
        check("and washes the mud off", m.mud() == 0);
        for (int i = 0; i < 100; i++) m.step(BodyMarks.Around.NOTHING, 0.2);
        check("a body dries", m.clean());
        for (int i = 0; i < 100; i++) m.step(new BodyMarks.Around(false, true, false, false, false, false, false, false), 0.2);
        check("rain wets it, less than a swim", m.wet() > 0.5 && m.wet() < 0.8);
        BodyMarks snow = new BodyMarks();
        for (int i = 0; i < 200; i++) snow.step(new BodyMarks.Around(false, false, true, false, true, false, false, false), 0.2);
        check("snow settles on it", snow.snow() == 1);
    }

    private static void trails() {
        var t = new dev.primordia.core.ground.Trail(0, 0, 30, 10, 5);
        check("a path begins at the nest and ends at the water", t.wear(0, 0) > 0.95 && t.wear(30, 10) > 0.95 && t.wear(33, 11) == 0 && t.wear(-2, -1) == 0);
        boolean whole = true;
        int worn = 0;
        for (double s = 0; s <= t.length(); s += 0.5) {
            double best = 0;
            for (double side = -4; side <= 4; side += 0.25) best = Math.max(best, t.wear((30 * s - 10 * side) / t.length(), (10 * s + 30 * side) / t.length()));
            whole &= best > 0.9;
        }
        for (int x = -5; x < 40; x++) for (int z = -10; z < 25; z++) if (t.wear(x + 0.5, z + 0.5) > 0) worn++;
        check("it has no gaps", whole);
        check("it is a path and not a road: " + worn, worn > 60 && worn < 130);
        double[] off = new double[3];
        for (int k = 0; k < 3; k++) for (int z = 0; z < 12; z++) off[k] += z * new dev.primordia.core.ground.Trail(0, 0, 30, 10, k == 2 ? 6 : 5).wear(15, z);
        check("the same nest has the same path, another its own", off[0] == off[1] && Math.abs(off[0] - off[2]) > 0.1);
        check("the nest's own ground is barest in the middle", dev.primordia.core.ground.Trail.step(dev.primordia.core.ground.Trail.patch(0)) == 4
                && dev.primordia.core.ground.Trail.step(dev.primordia.core.ground.Trail.patch(4)) < 3 && dev.primordia.core.ground.Trail.step(dev.primordia.core.ground.Trail.patch(6)) == 0);
        var none = new dev.primordia.core.ground.Trail(3, 3, 3, 3, 1);
        check("a nest in the water has no path to it", Double.isFinite(none.wear(3, 3)));
    }

    private static void plants() {
        PlantLean p = new PlantLean();
        for (int i = 0; i < 12; i++) {
            p.push(0.4, 0, 1);
            p.step();
        }
        check("a plant leans away from a body: " + p.x(1), p.x(1) < -0.4 && Math.abs(p.z(1)) < 1e-6);
        double most = 0;
        for (int i = 0; i < 40; i++) {
            p.push(-0.1, 0.1, 2);
            p.push(-0.1, 0.1, 2);
            p.step();
            most = Math.max(most, Math.hypot(p.x(1), p.z(1)));
        }
        check("no further than it can: " + most, most < PlantLean.MOST + 1e-9);
        int n = 0;
        while (p.idle() < 5 && n < 200) {
            p.step();
            n++;
        }
        check("and springs back within a few seconds: " + n, n < 100 && Math.abs(p.x(1)) < 0.02);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
