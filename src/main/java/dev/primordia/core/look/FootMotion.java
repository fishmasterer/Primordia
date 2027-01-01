package dev.primordia.core.look;

import dev.primordia.core.anim.Tread;
import dev.primordia.core.anim.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How the pieces of a foot move with its {@link Tread}. A foot is the bone ik_foot, which turns about its ball or its heel, and bones on it,
 * known by the start of their names (tools/art/redesign/fine_feet.py makes them):
 *
 * <ul>
 *   <li>toe_: lies flat while the heel comes off behind it, spreads under weight and hangs when carried. tip_ is its end, which curls.</li>
 *   <li>web_: goes with the toes beside it. arm_: a soft toe, whose tip is never quite still.</li>
 *   <li>hoof_: half of a hoof, which parts a little from the other under weight.</li>
 *   <li>prop_: a toe that points back, or anything else that only curls. spur_: a claw carried off the ground, which rises before a tap.</li>
 * </ul>
 *
 * All of it is worked out in the model's own pixels, the front being -z, about the resting foot.
 */
final class FootMotion {
    /** A turn and a move: where a point of the resting foot goes. */
    record Turn(Vec3 x, Vec3 y, Vec3 z, Vec3 by) {
        static final Turn NONE = new Turn(new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), Vec3.ZERO);

        Vec3 dir(Vec3 v) { return x.scale(v.x()).add(y.scale(v.y())).add(z.scale(v.z())); }

        Vec3 at(Vec3 v) { return dir(v).add(by); }

        /** Turned by {@code deg} about an axis (a unit vector) through {@code pivot}, before this. */
        Turn after(Vec3 axis, double deg, Vec3 pivot) {
            if (Math.abs(deg) < 1e-6) return this;
            double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg));
            Vec3 rx = about(axis, c, s, NONE.x), ry = about(axis, c, s, NONE.y), rz = about(axis, c, s, NONE.z);
            Vec3 moved = pivot.sub(rx.scale(pivot.x()).add(ry.scale(pivot.y())).add(rz.scale(pivot.z())));
            return new Turn(dir(rx), dir(ry), dir(rz), at(moved));
        }

        private static Vec3 about(Vec3 k, double c, double s, Vec3 v) {
            return v.scale(c).add(k.cross(v).scale(s)).add(k.scale(k.dot(v) * (1 - c)));
        }
    }

    private FootMotion() {}

    private static final Vec3 UP = new Vec3(0, 1, 0);
    /** Degrees: how far the outermost toes go out under weight, how far a tip closes, and how far a tap lifts a toe. */
    private static final double SPREAD = 9, HOOF_SPREAD = 4, CLOSE = 48, TAP = 24;
    /** A foot with no toes to stand on rolls over its front edge, and only so much as far. */
    private static final double STIFF = 0.5;

    static boolean onFoot(GeoModel.Bone b) { return "ik_foot".equals(b.name()) || b.name().startsWith("toe_") || b.name().startsWith("tip_") || b.name().startsWith("web_")
            || b.name().startsWith("arm_") || b.name().startsWith("hoof_") || b.name().startsWith("prop_") || b.name().startsWith("spur_"); }

    /** Where each bone of the foot goes, by name. {@code px} is how big a pixel of the model is drawn, in blocks, and {@code fold} how far its toes are held together, 0 to 1. */
    static Map<String, Turn> pose(List<GeoModel.Bone> foot, Tread t, double px, double ground, double fold) {
        double ball = 0, heel = 0, front = 0;
        int toes = 0;
        for (GeoModel.Bone b : foot) {
            if (b.name().startsWith("toe_") || b.name().startsWith("arm_")) if (Math.abs(heading(b)) < 80) {
                ball += b.pivot().z();
                toes++;
            }
            for (GeoModel.Cube c : b.cubes()) {
                if (c.rotation().length() < 1e-9) heel = Math.max(heel, c.origin().z() + c.size().z());
                front = Math.min(front, c.origin().z());
            }
        }
        double stiff = toes == 0 ? STIFF : 1, sole = t.sole() * stiff;
        ball = toes == 0 ? front : ball / toes;
        Map<String, Turn> pose = new HashMap<>();
        Vec3 across = new Vec3(1, 0, 0);
        Turn body = Turn.NONE.after(across, sole, new Vec3(0, ground, sole < 0 ? ball : heel));
        pose.put("ik_foot", body);
        int nth = 0;
        for (GeoModel.Bone b : foot) {
            String n = b.name();
            if (n.equals("ik_foot") || n.startsWith("tip_")) continue;
            double to = heading(b), way = Math.toRadians(to);
            Vec3 axis = new Vec3(Math.cos(way), 0, Math.sin(way)); // turned about this its front goes up
            double out = Math.max(-1, Math.min(1, to / 35));
            Turn turn;
            if (n.startsWith("hoof_")) turn = body.after(UP, -HOOF_SPREAD * t.spread() * Math.signum(b.pivot().x()), b.pivot());
            else if (n.startsWith("prop_") || Math.abs(to) > 80) { // one that points back lies flat too while the heel is down
                Vec3 at = b.pivot();
                turn = sole <= 0 ? body : new Turn(Turn.NONE.x(), Turn.NONE.y(), Turn.NONE.z(), body.at(at).sub(at));
            }
            else if (n.startsWith("spur_")) turn = body.after(axis, 16 * Math.sin(Math.PI * Math.min(1, 2 * t.tap())) - 14 * t.curl(), b.pivot());
            else {
                // It hangs no further down than there is room for under it.
                double down = -Math.toDegrees(Math.asin(Math.min(0.95, Math.max(0, t.lift()) / Math.max(1e-6, reach(foot, b) * px))));
                double tap = t.tap() <= 0 ? 0 : TAP * Math.max(0, Math.sin(Math.PI * Math.max(0, Math.min(1, (t.tap() - 0.12 * nth) / 0.5))));
                Vec3 at = b.pivot(), by = body.at(at).sub(at);
                turn = new Turn(Turn.NONE.x(), Turn.NONE.y(), Turn.NONE.z(), by).after(UP, to * fold - SPREAD * t.spread() * (1 - fold) * out, at)
                        .after(axis, Math.max(t.toes(), 0.8 * down) + (n.startsWith("web_") ? 0.5 : 1) * tap, at);
                nth++;
            }
            pose.put(n, turn);
        }
        for (GeoModel.Bone b : foot) {
            if (!b.name().startsWith("tip_")) continue;
            Turn on = pose.getOrDefault(b.parent(), body);
            double way = Math.toRadians(heading(b)), room = Math.min(1, t.lift() / Math.max(1e-6, reach(foot, b) * px) * 0.6);
            boolean soft = b.parent().startsWith("arm_");
            double bend = -CLOSE * t.curl() * room + (soft ? 5 + 5 * Math.sin(2.2 * t.time() + b.pivot().x() * 1.3 + b.pivot().z()) : 0);
            pose.put(b.name(), on.after(new Vec3(Math.cos(way), 0, Math.sin(way)), bend, b.pivot()));
        }
        // Whatever still reaches into the ground holds the whole foot up on it.
        double low = ground - Math.max(0, t.lift()) / px, sunk = 0;
        for (GeoModel.Bone b : foot) for (GeoModel.Cube c : b.cubes()) sunk = Math.max(sunk, low - lowest(c, pose.getOrDefault(b.name(), body)));
        if (sunk > 0.02) {
            Vec3 up = new Vec3(0, sunk, 0);
            pose.replaceAll((name, turn) -> new Turn(turn.x(), turn.y(), turn.z(), turn.by().add(up)));
        }
        return pose;
    }

    /** The height of a cube's lowest corner once it is turned. */
    private static double lowest(GeoModel.Cube c, Turn t) {
        Vec3 x = Turn.NONE.x(), y = Turn.NONE.y(), z = Turn.NONE.z();
        if (c.rotation().length() > 1e-9) {
            LocomotionLook.Xf r = LocomotionLook.Xf.turn(c.rotation(), Vec3.ZERO);
            x = r.dir(x);
            y = r.dir(y);
            z = r.dir(z);
        }
        return t.at(LocomotionLook.centreOf(c)).y() - Math.abs(t.dir(x).y()) * c.size().x() / 2 - Math.abs(t.dir(y).y()) * c.size().y() / 2 - Math.abs(t.dir(z).y()) * c.size().z() / 2;
    }

    /** Which way a bone points as it rests, degrees out from straight ahead: from its joint to the middle of what is on it. */
    private static double heading(GeoModel.Bone b) {
        double x = 0, z = 0;
        for (GeoModel.Cube c : b.cubes()) {
            Vec3 m = LocomotionLook.centreOf(c);
            x += m.x() - b.pivot().x();
            z += m.z() - b.pivot().z();
        }
        return Math.toDegrees(Math.atan2(x, -z));
    }

    /** How far a toe's end is from its joint, in pixels. */
    private static double reach(List<GeoModel.Bone> foot, GeoModel.Bone b) {
        double far = 0;
        for (GeoModel.Bone on : foot) if (on == b || b.name().equals(on.parent())) for (GeoModel.Cube c : on.cubes()) {
            Vec3 m = LocomotionLook.centreOf(c).sub(b.pivot());
            far = Math.max(far, Math.hypot(m.x(), m.z()) + c.size().z() / 2);
        }
        return far;
    }
}
