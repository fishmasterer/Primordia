package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a player sees of their own body in first person: the arm or the mouth their creature really wears, posed in
 * front of the camera from the same hand-built art, atlas and clips as the body others see ({@link CreatureLook}).
 *
 * <p>Boxes are in camera space: x right, y up, -z into the view, in blocks. The arm is the right one; the caller
 * mirrors x for a left-handed player.
 */
public final class FirstPersonLook {
    private FirstPersonLook() {}

    private static final double PX = CreatureLook.PX;
    private static final Vec3 RIGHT = new Vec3(1, 0, 0);

    /** Where the wrist rests, which way the forearm points, and where the upper arm goes from the elbow (out of view). */
    static final Vec3 WRIST = new Vec3(0.45, -0.39, -0.74), FOREARM = new Vec3(-0.26, 0.46, -0.85).normalize(),
            TO_SHOULDER = new Vec3(0.35, -0.8, 0.5).normalize();
    /** The longest a hand is drawn, wrist to fingertip, in blocks: scythes and blades are drawn smaller to fit the view. */
    static final double HAND_REACH = 0.62;
    /** The widest a mouth is drawn, in blocks. */
    static final double MOUTH_WIDTH = 0.42;
    /** Where the back of the mouth rests, and which way it points. */
    static final Vec3 MOUTH = new Vec3(0.46, -0.42, -0.66), MUZZLE = new Vec3(-0.62, 0.2, -0.76).normalize();
    /** The neck's thickness behind a mouth, in the mouth's own pixels, and how far it runs, in blocks. */
    static final double NECK_SIZE = 5.5, NECK_RUN = 1.6;
    /** How many times its drawn length the upper arm runs on, so a strike never shows where it ends. */
    static final double UPPER_RUN = 2;
    /**
     * How much of a 16:9 view a part may cover at rest, and how far in from the right and up from the bottom it may reach: about as
     * much as Minecraft's own arm, which covers 0.044 and reaches 0.3 both ways. Bigger ones are drawn smaller.
     */
    public static final double REST_COVER = 0.05, REST_REACH = 0.36;
    /** The lower right corner of a 16:9 view, where limbs come in: shrinking toward it keeps what is out of view out of view. */
    private static final Vec3 CORNER = new Vec3(0.92, -0.518, -0.74);
    /** What a strike adds for an arm that was shrunk to nothing, so that a small one still gets to the crosshair. */
    private static final Vec3 ARM_LUNGE = new Vec3(-0.6, 0.36, -0.2);

    /** How far a mouth is raised to bite: enough to see the lower jaw, too little to see where the neck goes. */
    private static final Vec3 BITE_RISE = new Vec3(0.02, 0.12, 0);

    /** The size last worked out: only the player's own body is ever drawn this way, so one is enough. */
    private record Size(CreatureLook look, PartPlacement part, double scale) {}
    private static volatile Size last;

    /** The arm this body shows in first person: its first one with art, or null. */
    public static PartPlacement armOf(CreatureLook look, PartLookup parts) {
        return first(look, parts, PartSlot.ARM);
    }

    /** The mouth this body shows in first person: the one on its head ({@link CreatureLook#mouthShown}), or its first elsewhere, or null. */
    public static PartPlacement mouthOf(CreatureLook look, PartLookup parts) {
        int at = CreatureLook.mouthShown(look.genome(), parts, id -> look.art(id) != null && look.sheetAt(id) != null);
        return at >= 0 ? look.genome().parts().get(at) : first(look, parts, PartSlot.MOUTH);
    }

    private static PartPlacement first(CreatureLook look, PartLookup parts, PartSlot slot) {
        for (PartPlacement p : look.genome().parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def != null && def.slot().is(slot) && look.art(p.partId()) != null && look.sheetAt(p.partId()) != null) return p;
        }
        return null;
    }

    /**
     * The right arm: forearm, hand and fingers, with the upper arm running out of view. It breathes at rest, and on a
     * strike reaches for the crosshair with the fingers open, then rakes down as they snap shut.
     *
     * @param swing attack or mining swing, 0..1
     * @param time  seconds, for the idle sway
     */
    public static List<OrientedBox> arm(CreatureLook look, PartPlacement p, double swing, double time) {
        double k = scale(look, p, true);
        return sized(armAsMade(look, p, swing, time), k, ARM_LUNGE.scale((1 - k) * Math.sin(Math.PI * Math.sqrt(swing))));
    }

    private static List<OrientedBox> armAsMade(CreatureLook look, PartPlacement p, double swing, double time) {
        List<OrientedBox> out = new ArrayList<>();
        PartArt art = look.art(p.partId());
        int[] at = look.sheetAt(p.partId());
        GeoModel geo = art.geo();
        GeoModel.Bone hand = geo.bone("hand").orElse(null);
        double fit = Math.min(1, HAND_REACH / Math.max(1e-6, handLength(geo, hand)));
        double thick = Math.max(0.8, Math.min(1.25, p.shape().width())) * fit;

        double reach = Math.sin(Math.PI * Math.sqrt(swing)), rake = Math.sin(2 * Math.PI * swing);
        double sway = Math.sin(2 * Math.PI * 0.2 * time);
        Vec3 wrist = WRIST.add(new Vec3(-0.2, 0.12, -0.2).scale(reach)).add(new Vec3(0, 0.006 * sway, 0));
        // Lift, then rake down through the crosshair.
        Vec3 fore = BodyMesher.rotate(FOREARM, RIGHT, 0.4 * rake + 0.015 * sway);
        // The palm faces down and a little inward, square to the forearm, so the back of the hand is what you see.
        Vec3 palm = new Vec3(-0.35, -1, 0);
        palm = palm.sub(fore.scale(palm.dot(fore))).normalize();
        Vec3 side = fore.cross(palm).normalize();
        if (side.x() < 0) side = side.scale(-1);

        GeoModel.Cube upper = cube(geo, "ik_upper"), lower = cube(geo, "ik_lower");
        double foreLen = (lower == null ? 6 : lower.size().y()) * PX * fit;
        Vec3 elbow = wrist.sub(fore.scale(foreLen));
        if (upper != null) look.armLimb(out, at, upper, geo.bone("ik_upper_plus").orElse(null),
                elbow.add(TO_SHOULDER.scale(UPPER_RUN * upper.size().y() * PX * fit)), elbow, side, side, thick);
        if (lower != null) look.armLimb(out, at, lower, geo.bone("ik_lower_plus").orElse(null), elbow, wrist, side, side, thick);
        if (hand == null) return apart(out);

        // Thumbs are drawn on the model's outer side; turn the hand so its thumb is toward the middle of the view.
        Vec3 x = geo.bone("grip_9_0").filter(t -> t.pivot().x() > 0).isPresent() ? side.scale(-1) : side, y = fore.scale(-1);
        Vec3 hp = hand.pivot().scale(fit);
        Vec3 o = wrist.sub(x.scale(hp.x() * PX)).sub(y.scale(hp.y() * PX)).add(palm.scale(hp.z() * PX));
        double grip = 0.25 + 0.1 * Math.sin(2 * Math.PI * 0.15 * time + 1);
        if (swing > 0) grip = swing < 0.4 ? grip * (1 - swing / 0.4) : swing < 0.7 ? (swing - 0.4) / 0.3 : 1 - (1 - grip) * (swing - 0.7) / 0.3;
        Map<String, Vec3> pose = new HashMap<>();
        PartAnim.Clip clip = art.anim().clip("grip");
        if (clip != null) CreatureLook.add(pose, clip.sampleFraction(grip), 1);
        look.pose(out, art, new CreatureLook.Frame(o, x, y, palm), pose, 0, 0, b -> geo.under(b, "hand"), new Vec3(fit, fit, fit));
        return apart(out);
    }

    /**
     * The mouth of a body without arms, on a stretch of neck. Straight ahead and from above, jaws hide themselves, so
     * it reaches in from the side as an arm does, turned enough to show its teeth in profile. On a bite it
     * darts out of its corner with the jaws wide and snaps shut ({@link #thrust}).
     *
     * @param swing attack or mining swing, 0..1
     * @param time  seconds, for the idle breath
     */
    public static List<OrientedBox> mouth(CreatureLook look, PartPlacement p, double swing, double time) {
        return sized(mouthAsMade(look, p, swing, time), scale(look, p, false) * thrust(swing), BITE_RISE.scale(rise(swing)));
    }

    /**
     * How far a biting mouth is thrust out of the corner it sits in, as a share of its size: it draws back a little, darts in as the
     * jaws shut and settles. It grows out of the corner and never leaves it, so no more of the neck shows than at rest.
     */
    static double thrust(double swing) {
        if (swing <= 0 || swing >= 1) return 1;
        if (swing < 0.2) return 1 - 0.14 * Math.sin(Math.PI / 2 * swing / 0.2);
        if (swing < 0.45) return 0.86 + 0.29 * smooth((swing - 0.2) / 0.25);
        return 1.15 - 0.15 * smooth((swing - 0.45) / 0.55);
    }

    /** How far a biting mouth is raised, 0..1: up as it opens, so the lower jaw is seen to shut, and down again after. */
    private static double rise(double swing) {
        return swing <= 0 || swing >= 1 ? 0 : swing < 0.3 ? smooth(swing / 0.3) : swing < 0.55 ? 1 : 1 - smooth((swing - 0.55) / 0.45);
    }

    private static double smooth(double t) { return t * t * (3 - 2 * t); }

    private static List<OrientedBox> mouthAsMade(CreatureLook look, PartPlacement p, double swing, double time) {
        List<OrientedBox> out = new ArrayList<>();
        PartArt art = look.art(p.partId());
        double lunge = Math.sin(Math.PI * Math.sqrt(swing)), open = CreatureLook.biteCurve(swing);
        double breath = Math.sin(2 * Math.PI * 0.2 * time);
        Vec3 st = CreatureLook.stretch(p.shape(), PartSlot.MOUTH, false);
        double fit = Math.min(1, MOUTH_WIDTH / Math.max(1e-6, width(art.geo()) * PX * st.x()));
        st = st.scale(fit);
        Vec3 at = MOUTH.add(new Vec3(0, 0.006 * breath, 0));
        // The upper jaw lifts a little as the lower one drops, and the head nods down into the snap.
        Vec3 z = BodyMesher.rotate(MUZZLE, RIGHT, 0.25 * open - 0.12 * lunge + 0.012 * breath).normalize();
        Vec3 y = z.upAcross();
        Vec3 x = z.cross(y).normalize();
        if (x.x() < 0) x = x.scale(-1);

        // The neck, a little slimmer than the mouth, curves down and back out of view.
        CreatureLook.Piece neck = look.piece(CreatureLook.Kind.NECK);
        double k = NECK_SIZE * fit / Math.max(neck.h(), neck.w()), len = Math.max(neck.d() * PX * k, 0.2);
        Skin hide = Skin.box(neck.u(), neck.v(), neck.w(), neck.h(), neck.d(), neck.glow());
        Vec3 from = at.add(y.scale(PX * fit)).sub(z.scale(0.5 * PX * fit)), nz = z;
        for (double run = 0; run < NECK_RUN; run += len) {
            Vec3 ny = nz.cross(x).normalize();
            if (ny.y() < 0) ny = ny.scale(-1);
            Vec3 to = from.sub(nz.scale(len));
            // Half a pixel of overlap closes the bends, and each length is a little thicker than the last, so no faces share a plane.
            k *= 1.03;
            out.add(OrientedBox.skinned(from.add(to).scale(0.5), x, ny, nz, neck.w() * PX * k / 2, neck.h() * PX * k / 2, len / 2 + 0.5 * PX, hide));
            from = to;
            if (run < NECK_RUN / 2) nz = BodyMesher.rotate(nz, x, 0.2).normalize();
        }

        Map<String, Vec3> pose = new HashMap<>();
        PartAnim.Clip bite = art.anim().clip("bite");
        if (bite != null && swing > 0) CreatureLook.add(pose, bite.sampleFraction(swing), 1);
        else CreatureLook.add(pose, Map.of("jaw", new Vec3(-Math.toDegrees(0.7 * open), 0, 0)), 1);
        // Never quite shut at rest, so the line of the jaws shows.
        CreatureLook.add(pose, Map.of("jaw", new Vec3(-5 - 1.5 * breath, 0, 0)), 1 - lunge);
        look.pose(out, art, new CreatureLook.Frame(at, x, y, z), pose, 0, 0, b -> true, st);
        return apart(out);
    }

    /** How much smaller than it was made this part is drawn, 0..1, from what it covers at rest. */
    private static double scale(CreatureLook look, PartPlacement p, boolean arm) {
        Size known = last;
        if (known != null && known.look == look && known.part.equals(p)) return known.scale;
        List<OrientedBox> made = arm ? armAsMade(look, p, 0, 0) : mouthAsMade(look, p, 0, 0);
        double k = 1;
        // What is nearer the eye than the corner shrinks a little less on screen than in space, so look again at the result.
        for (int i = 0; i < 3; i++) {
            double[] c = cover(sized(new ArrayList<>(made), k, Vec3.ZERO));
            k *= Math.min(1, Math.min(Math.sqrt(REST_COVER / Math.max(1e-6, c[0])), REST_REACH / Math.max(1e-6, Math.max(c[1], c[2]))));
        }
        last = new Size(look, p, k);
        return k;
    }

    /** The boxes shrunk toward the corner they come in from, then moved. */
    private static List<OrientedBox> sized(List<OrientedBox> boxes, double k, Vec3 move) {
        Vec3 shift = CORNER.scale(1 - k).add(move);
        boxes.replaceAll(b -> new OrientedBox(b.center().scale(k).add(shift), b.ax(), b.ay(), b.az(), b.hx() * k, b.hy() * k, b.hz() * k, b.paint(), b.skin()));
        return boxes;
    }

    /**
     * How much of a 16:9 view these boxes cover (0..1), how far in from the right they reach and how far up from the bottom, as shares of
     * its width and height.
     */
    public static double[] cover(List<OrientedBox> boxes) {
        int w = 128, h = 72;
        boolean[] hit = new boolean[w * h];
        double f = h / 2.0 / Math.tan(Math.toRadians(35)), near = 0.05;
        for (OrientedBox b : boxes) for (int py = 0; py < h; py++) for (int px = 0; px < w; px++) {
            if (hit[py * w + px]) continue;
            Vec3 d = new Vec3((px + 0.5 - w / 2.0) / f, (h / 2.0 - py - 0.5) / f, -1);
            double in = near, out = 1e9;
            Vec3[] axes = {b.ax(), b.ay(), b.az()};
            double[] half = {b.hx(), b.hy(), b.hz()};
            for (int i = 0; i < 3; i++) {
                double c = axes[i].dot(b.center()), v = axes[i].dot(d), t1 = (c - half[i]) / v, t2 = (c + half[i]) / v;
                in = Math.max(in, Math.min(t1, t2));
                out = Math.min(out, Math.max(t1, t2));
            }
            hit[py * w + px] = in < out;
        }
        int n = 0, left = w, top = h;
        for (int i = 0; i < hit.length; i++) if (hit[i]) {
            n++;
            left = Math.min(left, i % w);
            top = Math.min(top, i / w);
        }
        return new double[]{n / (double) hit.length, 1 - left / (double) w, 1 - top / (double) h};
    }

    /**
     * Overlapping cubes of a part often share a face, which flickers this close to the eye: each box is grown a hair
     * more than the one before it (at most a tenth of a pixel or so), so one of them always wins.
     */
    private static List<OrientedBox> apart(List<OrientedBox> boxes) {
        double step = 0.12 * PX / Math.max(1, boxes.size());
        for (int i = 0; i < boxes.size(); i++) {
            OrientedBox b = boxes.get(i);
            double g = step * i;
            boxes.set(i, new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx() + g, b.hy() + g, b.hz() + g, b.paint(), b.skin()));
        }
        return boxes;
    }

    private static GeoModel.Cube cube(GeoModel geo, String bone) {
        return geo.bone(bone).filter(b -> !b.cubes().isEmpty()).map(b -> b.cubes().get(0)).orElse(null);
    }

    /** How far the hand's cubes reach past the wrist, in blocks, fingers straight. */
    private static double handLength(GeoModel geo, GeoModel.Bone hand) {
        if (hand == null) return 0;
        double low = hand.pivot().y();
        for (GeoModel.Bone b : geo.bones()) if (geo.under(b, "hand")) for (GeoModel.Cube c : b.cubes()) low = Math.min(low, c.origin().y());
        return (hand.pivot().y() - low) * PX;
    }

    private static double width(GeoModel geo) {
        double half = 0;
        for (GeoModel.Bone b : geo.bones()) for (GeoModel.Cube c : b.cubes())
            half = Math.max(half, Math.max(Math.abs(c.origin().x()), Math.abs(c.origin().x() + c.size().x())));
        return 2 * half;
    }
}
