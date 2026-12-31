package dev.primordia.core;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.Handling;
import dev.primordia.core.civ.vehicle.Suspension;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ShipAnim;
import dev.primordia.core.voyage.ship.ShipLayout;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Draws a vehicle's drive over the rough ground of the game tests without the game: where it went each tick is read from a file that a
 * test wrote ({@code x y z yaw} a line), and how its body and wheels lie on the way is {@link Suspension}'s and {@link Handling.Body}'s own.
 * Usage: {@code java -cp ... dev.primordia.core.DrivePreview folder trace.txt starter (rides | level) (side | chase) [every n-th picture]}.
 */
public final class DrivePreview {
    private static final int W = 640, H = 540, PER_TICK = 2;

    /** The same ground as {@code VehicleGameTests.rough}. */
    static int rough(int x, int z) {
        double in = Math.min(1, Math.max(0, z - 5) / 8.0);
        return 4 + (int) Math.round(in * (2.2 * Math.sin((z - 5) / 7.5) + 1.2 * Math.sin(z / 3.1 + x / 4.0) + 0.8 * Math.sin(x / 2.7 + z / 9.0)));
    }

    private record Shot(Vec3 at, Handling.Lie lie, Map<Integer, Double> lifts, ShipAnim.Moment moment, Vec3 look) {}

    public static void main(String[] args) throws Exception {
        File to = new File(args[0]);
        to.mkdirs();
        VehicleDesign d = VehicleDesign.framed(VehicleStarter.valueOf(args[2]).layout(VehicleLooks.DEFAULT));
        boolean rides = args[3].equals("rides"), side = args[4].equals("side");
        int every = args.length > 5 ? Integer.parseInt(args[5]) : 1;
        List<Suspension.Wheel> wheels = Suspension.wheels(d);
        double middle = FrameStats.box(d.frame().layout()).tall() / 2, size = FrameStats.size(d);
        Handling.Body body = new Handling.Body();
        ShipAnim.Running rig = new ShipAnim.Running();
        List<Shot> film = new ArrayList<>();
        double[] was = null, lifts = new double[wheels.size()];
        Vec3 look = null;
        double jolt = 0, high0 = 0, most = 0;
        for (String line : Files.readAllLines(Path.of(args[1]))) {
            String[] w = line.split(" ");
            double[] now = {Double.parseDouble(w[0]), Double.parseDouble(w[1]), Double.parseDouble(w[2])};
            if (was == null) was = now;
            double[] liftsWas = lifts;
            if (rides) {
                double[] high = Suspension.stands(ground(now), wheels, size);
                body.ride(Suspension.lie(wheels, high), was[1], now[1]);
                body.lift(Suspension.sunk(wheels, high, body.at(1), middle));
                lifts = Suspension.travel(wheels, high, body.at(1), middle);
            }
            rig.tell(ShipAnim.On.SPEED, (now[2] - was[2]) * 20 / 6.6);
            rig.tell(ShipAnim.On.ENERGY, 1);
            rig.tick();
            most = Math.max(most, Math.abs(body.at(1).nose()));
            if (film.size() > 0) jolt = Math.max(jolt, Math.abs(now[1] + body.at(1).rise() - high0));
            high0 = now[1] + body.at(1).rise();
            for (int k = 0; k < PER_TICK; k++) {
                double p = k / (double) PER_TICK;
                Vec3 at = new Vec3(was[0] + (now[0] - was[0]) * p, was[1] + (now[1] - was[1]) * p, was[2] + (now[2] - was[2]) * p);
                Map<Integer, Double> up = new HashMap<>();
                for (int i = 0; i < wheels.size(); i++) up.put(wheels.get(i).cell(), liftsWas[i] + (lifts[i] - liftsWas[i]) * p);
                Vec3 eye = new Vec3(at.x(), at.y(), at.z());
                look = look == null ? eye : new Vec3(eye.x(), look.y() + (eye.y() - look.y()) * 0.06, eye.z());
                film.add(new Shot(at, body.at(p), up, rig.at((float) p), look));
            }
            was = now;
        }
        System.out.println("nose at most " + most + " degrees, up or down in one tick at most " + jolt + " blocks");
        IntStream.range(0, film.size()).filter(i -> i % every == 0).parallel().forEach(i -> {
            try {
                ImageIO.write(draw(film.get(i), d.frame().layout(), size, middle, side), "png", new File(to, String.format("f%04d.png", i / every)));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    private static Suspension.Ground ground(double[] at) {
        return (x, z, from) -> {
            double h = rough(Math.clamp((int) Math.floor(at[0] + x), -7, 7), (int) Math.floor(at[2] + z)) - at[1];
            return h > from + 1.05 ? Suspension.Ground.WALL : h < from - 2 ? Suspension.Ground.HOLE : h;
        };
    }

    private static BufferedImage draw(Shot s, ShipLayout l, double size, double middle, boolean side) {
        LookPreview r = new LookPreview(W, H);
        LookPreview.Cam c = LookPreview.Cam.orbit(s.look.add(new Vec3(0, 1.3, side ? 0.5 : 2)), side ? 72 : 8, side ? 14 : 22, side ? 21 : 17, 0, 0, W, H);
        r.clear(0x78A7FF, 0xD7E8F7, c);
        int z0 = (int) Math.floor(s.at.z());
        for (int x = side ? -4 : -7; x <= 7; x++) for (int z = z0 - (side ? 22 : 16); z <= z0 + (side ? 22 : 40); z++) {
            int h = rough(x, z), g = (x + z & 1) == 0 ? 0x6FA544 : 0x79B04C;
            face(r, c, g, new Vec3(x, h, z), new Vec3(x + 1, h, z), new Vec3(x + 1, h, z + 1), new Vec3(x, h, z + 1), 1);
            for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                boolean edge = x + n[0] < (side ? -4 : -7) || x + n[0] > 7;
                int low = edge ? h - 3 : rough(x + n[0], z + n[1]);
                if (low >= h) continue;
                double fx = x + (n[0] > 0 ? 1 : 0), fz = z + (n[1] > 0 ? 1 : 0), ex = n[0] != 0 ? 0 : 1, ez = n[0] != 0 ? 1 : 0;
                double grass = h - 0.22, lit = n[0] != 0 ? 0.62 : 0.78;
                face(r, c, g, new Vec3(fx, h, fz), new Vec3(fx + ex, h, fz + ez), new Vec3(fx + ex, grass, fz + ez), new Vec3(fx, grass, fz), lit);
                face(r, c, 0x8A6244, new Vec3(fx, grass, fz), new Vec3(fx + ex, grass, fz + ez), new Vec3(fx + ex, low, fz + ez), new Vec3(fx, low, fz), lit);
            }
        }
        double wide = size / ShipLayout.WIDE, high = size / ShipLayout.HIGH;
        for (ShipMesh.Face f : ShipMesh.model(l).faces()) {
            int col = switch (f.box().mat()) { case HULL -> 0x3C8D93; case TRIM, CLOTH -> 0xE9C46A; case WOOD -> 0x8A6A48; case GLASS, FLAME -> -1; default -> 0x5A5F66; };
            if (col < 0) continue;
            double up = s.lifts.getOrDefault(f.cell(), 0.0);
            Vec3[] pts = new Vec3[4];
            for (int i = 0; i < 4; i++) {
                float[] at = f.corners()[i].clone();
                if (!f.motions().isEmpty()) s.moment.place(f.motions(), at, ShipLayout.VEHICLE_TALL);
                pts[i] = spot(s, middle, at[0] * wide, at[1] * high + up, at[2] * wide);
            }
            Vec3 n = pts[1].sub(pts[0]).cross(pts[2].sub(pts[0])).normalize();
            r.quad(c, pts, null, null, col, LookPreview.light(n), false);
        }
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int j = 0; j < H; j++) for (int i = 0; i < W; i++) out.setRGB(i, j, r.rgb[j * W + i]);
        return out;
    }

    private static Vec3 spot(Shot s, double middle, double x, double y, double z) {
        double[] at = Handling.tipped(s.lie, middle, x, y, z);
        return new Vec3(at[0], at[1], at[2]).add(s.at);
    }

    private static void face(LookPreview r, LookPreview.Cam c, int col, Vec3 a, Vec3 b, Vec3 d, Vec3 e, double lit) {
        r.quad(c, new Vec3[]{a, b, d, e}, null, null, col, lit, false);
    }
}
