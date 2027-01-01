package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.KeepClear;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import java.util.ArrayList;
import java.util.List;

import static dev.primordia.core.CoreTests.check;

/** Sky's playtest: "why he clipping through the ground?" A body drawn beside a ledge or a wall is not inside it, wherever its hitbox can stand. */
final class KeepClearTests {
    private KeepClearTests() {}

    private static final dev.primordia.core.look.ArtLookup ART = RealParts.art();
    static final CreatureRig.Motion REST = new CreatureRig.Motion(0, 0, 0, 0);

    /** Solid boxes round a hitbox {@code w} wide whose feet are at 0: {x0, y0, z0, x1, y1, z1}. */
    interface Place { List<double[]> at(double w); }

    static final double[] FLOOR = {-9, -3, -9, 9, 0, 9};
    static final Place OPEN = w -> List.of(FLOOR),
            WALL = w -> List.of(FLOOR, new double[]{w / 2, 0, -9, 9, 4, 9}),
            LEDGE = w -> List.of(FLOOR, new double[]{w / 2, 0, -9, 9, 1, 9}),
            CORNER = w -> List.of(FLOOR, new double[]{w / 2, 0, -9, 9, 4, 9}, new double[]{-9, 0, w / 2, 9, 4, 9}),
            // Sky's picture: a bank two high on one side, and the hill going down in steps on the other.
            HILL = w -> List.of(new double[]{-1.5, -3, -9, 9, 0, 9}, new double[]{-3, -3, -9, -1.5, -1, 9}, new double[]{-9, -3, -9, -3, -2, 9}, new double[]{w / 2, 0, -9, 9, 2, 9});

    record Body(Genome genome, CreatureRig rig, CreatureLook look, KeepClear.Outline outline, double width) {
        static Body of(Genome g) {
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, ART);
            return new Body(g, rig, look, KeepClear.Outline.of(g, RealParts.PARTS, rig, look), Math.min(2.0, Math.max(0.5, 2 * g.maxRadius() + 0.3))); // as CreatureEntity has it
        }
    }

    static KeepClear.Blocks blocks(Body b, List<double[]> solid) {
        KeepClear.Blocks out = new KeepClear.Blocks(b.outline().reach() + KeepClear.most(b.outline(), 1, b.width()));
        for (double[] s : solid) out.add(s[0], s[1], s[2], s[3], s[4], s[5]);
        return out;
    }

    /** From the body's own frame to the world's, as the renderer turns it. */
    static double[] world(double x, double z, double yaw, double[] off) {
        double c = Math.cos(Math.toRadians(yaw)), s = Math.sin(Math.toRadians(yaw));
        return new double[]{off[0] - x * c - z * s, off[1] - x * s + z * c};
    }

    /** What the feet find, as {@code LevelGround} does. */
    static CreatureRig.GroundHeight ground(List<double[]> solid, double yaw, double[] off) {
        return (x, z) -> {
            double[] at = world(x, z, yaw, off);
            double top = -CreatureRig.LOOK_DOWN;
            for (double[] s : solid) if (at[0] >= s[0] && at[0] < s[3] && at[1] >= s[2] && at[1] < s[5]) {
                if (s[1] < CreatureRig.LOOK_UP && s[4] > CreatureRig.LOOK_UP) return 0;
                top = Math.max(top, s[4]);
            }
            return top;
        };
    }

    static List<OrientedBox> drawn(Body b, List<double[]> solid, double yaw, double[] off) {
        return BodyMesher.built(b.genome(), RealParts.PARTS, b.rig(), b.rig().pose(REST, ground(solid, yaw, off), b.look().lift()), REST, 0, b.look(), FaceInput.NONE).boxes();
    }

    /** The share of what is really drawn that is inside blocks, deeper than a tenth of one. */
    static double inside(Body b, List<double[]> solid, double yaw, double[] off) {
        int in = 0, all = 0;
        for (OrientedBox o : drawn(b, solid, yaw, off)) for (int c = 0; c < 9; c++) {
            Vec3 p = c == 8 ? o.center() : o.corner(c);
            double[] at = world(p.x(), p.z(), yaw, off);
            all++;
            for (double[] s : solid) if (at[0] > s[0] + 0.1 && at[0] < s[3] - 0.1 && at[1] > s[2] + 0.1 && at[1] < s[5] - 0.1 && p.y() > s[1] && p.y() < s[4] - 0.1) {
                in++;
                break;
            }
        }
        return in / (double) all;
    }

    static List<Body> wild() {
        List<Body> out = new ArrayList<>();
        for (int row = 0; row < 6; row++) for (int i = 0; i < 4; i++) out.add(Body.of(RealParts.species(20261228L, row, i)));
        return out;
    }

    static void run() {
        List<Body> bodies = wild();
        stays(bodies);
        Place[] places = {WALL, LEDGE, CORNER, HILL};
        String[] names = {"a wall", "a ledge", "a corner", "a hillside"};
        long spent = 0;
        int asked = 0;
        for (int p = 0; p < places.length; p++) {
            double before = 0, after = 0, worst = 0;
            int n = 0;
            for (Body b : bodies) {
                List<double[]> solid = places[p].at(b.width());
                KeepClear.Blocks blocks = blocks(b, solid);
                for (int yaw = 0; yaw < 360; yaw += 45) {
                    long t = System.nanoTime();
                    double[] off = new KeepClear().best(b.outline(), blocks, yaw, 1, b.width());
                    spent += System.nanoTime() - t;
                    asked++;
                    double in = inside(b, solid, yaw, off);
                    before += inside(b, solid, yaw, new double[2]);
                    after += in;
                    worst = Math.max(worst, in);
                    n++;
                    if (Math.hypot(off[0], off[1]) > KeepClear.most(b.outline(), 1, b.width()) + 1e-6) check("never drawn too far off", false);
                }
            }
            String said = String.format(" (%.1f%% before, %.1f%% after, at worst %.1f%%)", 100 * before / n, 100 * after / n, 100 * worst);
            System.out.println(names[p] + said);
            check("beside " + names[p] + " next to nothing of a body is inside it" + said, after < before * 0.2 || after < 0.0075 * n); // a head held high is over the ledge to begin with: then under 1 in 130 is as good
        }
        System.out.printf("%.3f ms a look%n", spent / 1e6 / asked);
        eases();
    }

    private static void stays(List<Body> bodies) {
        boolean still = true;
        for (Body b : bodies) for (int yaw = 0; yaw < 360; yaw += 45) {
            double[] off = new KeepClear().best(b.outline(), blocks(b, OPEN.at(b.width())), yaw, 1, b.width());
            still &= off[0] == 0 && off[1] == 0;
        }
        check("in the open every body is right in its place", still);
    }

    private static void eases() {
        KeepClear k = new KeepClear();
        double[] to = {0.8, -0.3};
        double was = 0, most = 0;
        for (int i = 0; i < 40; i++) {
            k.tick(to);
            most = Math.max(most, Math.abs(k.x(1) - was));
            was = k.x(1);
        }
        check("it glides to where it is clear, and gets there", most < 0.13 && Math.abs(k.x(1) - 0.8) < 0.01 && Math.abs(k.z(1) + 0.3) < 0.01);
        k.tick(new double[2]);
        check("a frame between ticks is between them", k.x(0) > k.x(0.5) && k.x(0.5) > k.x(1));
    }

    public static void main(String[] args) { run(); }
}
