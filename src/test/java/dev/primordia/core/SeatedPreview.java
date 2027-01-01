package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Seated;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ShipLayout;

import java.util.ArrayList;
import java.util.List;

/** Draws bodies on the seats of vehicles without starting the game: {@code java -cp ... dev.primordia.core.SeatedPreview out.png}. */
public final class SeatedPreview {
    /** One body aboard, drawn as the game does: at its place, turned as its seat is, in the size that fits. */
    static void rider(LookPreview r, LookPreview.Cam c, Genome g, FrameStats.Place at, double size, boolean sits, Seated.Ride ride) {
        CreatureRig rig = new CreatureRig(g, SeatedTests.PARTS);
        CreatureLook look = CreatureLook.build(g, SeatedTests.PARTS, rig, SeatedTests.ART);
        double scale = SeatedTests.scale(g, rig) * Double.parseDouble(System.getProperty("tall", "1.8")) / 1.8;
        CreatureRig.Motion m = new CreatureRig.Motion(0, 1, 0, 0);
        var sat = Seated.sit(rig, m, at.seat(), scale, ride, g, SeatedTests.PARTS);
        m = Seated.still(m, ride);
        CreatureRig.Pose pose = sits && !at.stands() ? sat.pose() : rig.pose(m, CreatureRig.FLAT);
        double k = sits && !at.stands() ? scale * sat.size() : scale, turn = -at.turn() * Math.PI / 2;
        List<OrientedBox> boxes = BodyMesher.build(g, SeatedTests.PARTS, rig, pose, m, 0, look, FaceInput.NONE);
        double over = sits && !at.stands() ? k * Seated.over(boxes, look.bodyBoxes(), at.edge() / k) : 0;
        if (sits && sat.helm() != null) {
            var h = sat.helm();
            boxes = new ArrayList<>(boxes);
            double w = 0.054 / k;
            boxes.add(OrientedBox.between(h.at(), h.foot(), w, w, Vec3.UP.add(new Vec3(1, 0, 0)), OrientedBox.Paint.WHITE));
            boxes.add(OrientedBox.between(h.at().add(h.end(-1).sub(h.at()).scale(1.5)), h.at().add(h.end(1).sub(h.at()).scale(1.5)), w, w, Vec3.UP, OrientedBox.Paint.WHITE));
        }
        for (OrientedBox b : boxes) {
            for (int f = 0; f < 6; f++) {
                int[] idx = OrientedBox.FACES.get(f);
                Vec3[] pts = new Vec3[4];
                float[][] uv = b.skin() == null ? null : new float[4][];
                for (int i = 0; i < 4; i++) {
                    int ci = idx[i];
                    Vec3 p = b.corner(ci).scale(k);
                    p = new Vec3(-p.x(), p.y(), p.z());
                    pts[i] = new Vec3(p.x() * Math.cos(turn) + p.z() * Math.sin(turn) + at.x(), p.y() + at.y() - over, p.z() * Math.cos(turn) - p.x() * Math.sin(turn) + at.z());
                    if (uv != null) uv[i] = b.skin().corner(f, (ci & 1) != 0 ? 1 : -1, (ci & 2) != 0 ? 1 : -1, (ci & 4) != 0 ? 1 : -1);
                }
                int flat = switch (b.paint()) { case BASE -> g.paint().base(); case ACCENT -> g.paint().accent(); case DETAIL -> g.paint().detail(); case WHITE -> 0xF2EFE6; };
                Vec3 n = pts[1].sub(pts[0]).cross(pts[2].sub(pts[0])).normalize();
                r.quad(c, pts, uv, uv == null ? null : look.atlas(), flat, LookPreview.light(n.y() < -0.5 ? n.scale(-1) : n), false);
            }
        }
    }

    static void vehicle(LookPreview r, LookPreview.Cam c, ShipLayout l) {
        double size = FrameStats.size(l), wide = size / ShipLayout.WIDE, high = size / ShipLayout.HIGH;
        for (ShipMesh.Face f : ShipMesh.model(l).faces()) {
            int col = switch (f.box().mat()) { case HULL -> 0x3C8D93; case TRIM, CLOTH -> 0xE9C46A; case WOOD -> 0x8A6A48; case GLASS -> -1; default -> 0x5A5F66; };
            if (col < 0) continue;
            Vec3[] pts = new Vec3[4];
            for (int i = 0; i < 4; i++) pts[i] = new Vec3(f.corners()[i][0] * wide, f.corners()[i][1] * high, f.corners()[i][2] * wide);
            Vec3 n = pts[1].sub(pts[0]).cross(pts[2].sub(pts[0])).normalize();
            r.quad(c, pts, null, null, col, LookPreview.light(n), false);
        }
    }

    public static void main(String[] args) throws Exception {
        List<Genome> bodies = SeatedTests.bodies();
        double[] a = java.util.Arrays.stream(System.getProperty("ride", "0,0,0").split(",")).mapToDouble(Double::parseDouble).toArray();
        List<ShipLayout> on = new ArrayList<>();
        boolean sits = System.getProperty("stand") == null;
        String[] seats = System.getProperty("seats", "v_bench,v_chair,v_sofa").split(",");
        int cw = Integer.getInteger("cell", 420), ch = cw * 38 / 42;
        LookPreview r = new LookPreview(cw * bodies.size(), ch * seats.length);
        if (System.getProperty("peoples") != null) {
            peoples(args[0], bodies.get(Integer.getInteger("body", 1)), cw, ch);
            return;
        }
        for (int row = 0; row < seats.length; row++) {
            ShipLayout l = SeatedTests.cart(seats[row]);
            List<FrameStats.Place> at = FrameStats.seats(l);
            for (int i = 0; i < bodies.size(); i++) {
                FrameStats.Place p = at.get(0);
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, p.y() + 0.3, p.z()), row == 0 ? 235 : row == 1 ? 270 : 215, 14, 7.5, i * cw, row * ch, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                vehicle(r, c, l);
                for (int k = 0; k < at.size(); k++) rider(r, c, bodies.get((i + k) % bodies.size()), at.get(k), FrameStats.size(l), sits, new Seated.Ride(k == 0 && System.getProperty("ride") != null, a[0], a[1], a[2]));
            }
        }
        r.save(args[0]);
    }

    /** What every people drives, a row each, with one of its own aboard. */
    private static void peoples(String file, Genome g, int cw, int ch) throws Exception {
        var ways = dev.primordia.core.people.WayOfLife.values();
        var kinds = dev.primordia.core.civ.rival.RoadParties.Kind.values();
        var body = dev.primordia.core.craft.Rider.of(g, RealParts.PARTS);
        body = new dev.primordia.core.craft.Rider(body.rig(), body.raw(), Double.parseDouble(System.getProperty("tall", "1.8")), body.arms(), body.longArms(), body.perception(), body.abilities());
        LookPreview r = new LookPreview(cw * 4, ch * ways.length);
        for (int row = 0; row < ways.length; row++) for (int i = 0; i < 4; i++) {
            VehicleDesign d = i < 3 ? dev.primordia.core.civ.vehicle.PeopleCraft.cart(kinds[i], ways[row], body, 0x4E8BBF) : dev.primordia.core.civ.vehicle.PeopleCraft.boat(ways[row], body, 0x4E8BBF);
            ShipLayout l = d.layout();
            LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 1.1, 0.4), 222, 16, 12, i * cw, row * ch, cw, ch);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            r.ground(c);
            vehicle(r, c, l);
            rider(r, c, g, FrameStats.seats(l).get(0), FrameStats.size(l), true, new Seated.Ride(FrameStats.seats(l).get(0).pull() == 0, 0, 0, 0));
        }
        r.save(file);
    }
}
