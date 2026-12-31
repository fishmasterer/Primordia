package dev.primordia.core.look;

import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.Life;
import dev.primordia.core.anim.Personality;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.List;
import java.util.function.Function;

/**
 * A small eye made of moving pieces (Sky, 27 Dec 2026: painted eyes that never move are "creepy and soulless"): a white, a dark pupil in a
 * thin iris that slides over it, and lids of the creature's own hide. It blinks, glances about and looks at whoever comes close, and its
 * lids show its mood. Everything follows from the time and the creature's seed, so nothing is kept between frames and all players see the same.
 *
 * <p>A part has living eyes when its model holds the pieces: bones {@code iris}, {@code pupil}, {@code lid}, {@code lid_line} and
 * {@code lid_low} with one cube each, which only say where their colours are on the sheet, and by their width how broad an iris and a pupil
 * are. An iris as wide as the eye fills it and stays, so only the pupil moves. A pupil may be of several cubes: they keep their places
 * to one another. Hair on the upper lid ({@code lash}) goes up and down with it. An eye with a bone {@code bare} has no iris and no
 * lids: its pupil wanders over the facets. Beads beside it ({@code beads}) go when it shuts. Sizes here are in pixels of the eye.
 */
final class LivingEye {
    private static final List<String> PIECES = List.of("iris", "pupil", "lid", "lid_line", "lid_low", "lash");
    /** How far of its height the upper lid comes down; the lower one meets it there. */
    private static final double REACH = 0.84;

    private LivingEye() {}

    static boolean is(PartArt art) { return art.geo().bone("lid_line").isPresent(); }

    /** Whether it has no iris and no lids, as an insect's. */
    static boolean bare(PartArt art) { return art.geo().bone("bare").isPresent(); }

    /** Whether a bone is one of the pieces that are placed here and not by the model. */
    static boolean piece(GeoModel.Bone b) { return PIECES.contains(b.name()); }

    /** Whether a bone is drawn as the model has it. */
    static boolean drawn(GeoModel.Bone b, boolean shut) { return !piece(b) && !(shut && b.name().equals("beads")); }

    /**
     * How an eye is held.
     *
     * @param up    how far the upper lid is down, 0 to 1 (shut)
     * @param low   how far the lower lid is up, 0 to 1
     * @param tilt  degrees the upper lid leans: positive toward the nose (angry), negative away from it (worried)
     * @param pupil size of the pupil
     */
    record Look(double up, double low, double tilt, double pupil) {
        Look to(double up, double low, double tilt, double pupil, double k) {
            k = clamp(k, 0, 1);
            return new Look(this.up + (up - this.up) * k, this.low + (low - this.low) * k, this.tilt + (tilt - this.tilt) * k, this.pupil + (pupil - this.pupil) * k);
        }
    }

    /** The mood of a face. Each mood fades in with what causes it, so the lids glide from one to the next. */
    static Look look(Life life, FaceInput face, double attack, long seed, double t, boolean lidless) {
        Quirks.Eye held = face.eyes();
        Look l = new Look(0.16, 0.04, 0, face.dark() ? 1.25 : 1);
        l = l.to(0.05, 0, -4, 1.12, life.actHold(Personality.Act.LOOK_AROUND)); // curious
        l = l.to(0.2, 0.05, -8, 0.95, 1.6 * (0.6 - life.health())); // badly hurt
        double drowsy = Math.max(Math.max(life.actHold(Personality.Act.SCRATCH), life.actHold(Personality.Act.STRETCH)), Math.max(life.eat(), Math.max(life.spent(), 2 * life.rest())));
        l = l.to(0.5, 0.1, -2, 1, held == Quirks.Eye.HALF ? 1 : drowsy);
        l = l.to(0.3, 0.75, -3, 1.1, held == Quirks.Eye.HAPPY || face.happy() && held == null ? 1 : Math.max(life.celebrate(), Math.max(life.actHold(Personality.Act.HOP), 0.6 * life.happy())));
        l = l.to(0.27, 0.2, 11, 0.85, held == Quirks.Eye.ANGRY ? 1 : Math.max(8 * attack, Math.max(2.5 * life.windup(), life.fight().get(FightPose.Ch.ON))));
        l = l.to(0, 0, -7, 0.75, 4 * life.hurt()); // startled, and then it winces
        // Without lids it can't blink or wince; asleep, dazed or down a skin still draws over it, so a player can tell.
        if (lidless) return new Look(held == Quirks.Eye.CLOSED || face.downed() ? 1 : clamp(Math.max(4 * (life.rest() - 0.5), 4 * (life.stunned() - 0.4)), 0, 1), 0, 0, l.pupil);
        double shut = held == Quirks.Eye.CLOSED || face.downed() ? 1 : Math.max(blink(seed, t), Math.max(5 * (life.hurt() - 0.4), Math.max(4 * (life.rest() - 0.5), Math.max(4 * (life.stunned() - 0.4),
                2 * (life.act(Personality.Act.YAWN) * Math.sin(Math.PI * life.actT()) - 0.3)))));
        return new Look(l.up + (1 - l.up) * clamp(shut, 0, 1), l.low, l.tilt, l.pupil);
    }

    /** How far shut a blink has the lids, 0 to 1: down in a tenth of a second, and up again. */
    static double blink(long seed, double t) {
        int shut = 0;
        for (int i = 0; i < 5; i++) if (Quirks.blinking(seed, t - 0.02 * i)) shut++;
        return shut / 5.0;
    }

    /** Which way it looks of its own accord: turned to its right and up, in radians. Now straight ahead, now at something to a side, with a quick move between. */
    static double[] glance(long seed, double t) {
        double beat = t / 1.4 + Quirks.hash(seed, 1, 0, 11);
        long k = (long) Math.floor(beat);
        double e = clamp((beat - k) * 1.4 / 0.11, 0, 1);
        double[] was = aim(seed, k - 1), is = aim(seed, k);
        return new double[]{was[0] + (is[0] - was[0]) * e, was[1] + (is[1] - was[1]) * e, was[2] + (is[2] - was[2]) * e};
    }

    /** The way it looks in one beat, and whether it looks at what is near instead (1). */
    private static double[] aim(long seed, long k) {
        // Two beats of the same kind in a row are common, so it doesn't look about to a clock.
        double what = Quirks.hash(seed, k / 2, k % 3 == 0 ? k : 0, 12);
        if (what < 0.62) return new double[]{0, 0, 1};
        return new double[]{1.8 * (Quirks.hash(seed, k, 0, 13) - 0.5), 0.7 * (Quirks.hash(seed, k, 0, 14) - 0.4), 0};
    }

    /** The point the eyes look at: straight before the head, off to a side, or at {@link FaceInput#watch}. */
    static Vec3 target(CreatureLook.Frame head, FaceInput face, Life life, long seed, double t) {
        double[] g = glance(seed, t);
        boolean busy = life.fight().get(FightPose.Ch.ON) > 0.5 || life.windup() > 0.2;
        double yaw = busy ? 0 : g[0], pitch = busy ? 0 : g[1], near = busy ? 0 : g[2];
        Vec3 ahead = head.z().scale(Math.cos(yaw) * Math.cos(pitch)).add(head.x().scale(Math.sin(yaw) * Math.cos(pitch))).add(head.y().scale(Math.sin(pitch))).normalize();
        if (face.watch() == null || near <= 0) return head.o().add(ahead.scale(5));
        Vec3 to = face.watch().sub(head.o());
        double far = to.length();
        // It comes into view and leaves it by degrees, so the eyes never jump.
        near *= clamp((9 - far) / 2, 0, 1) * clamp((to.dot(head.z()) / Math.max(1e-6, far) - 0.25) / 0.2, 0, 1);
        return head.o().add(ahead.scale(5 * (1 - near))).add(to.scale(near));
    }

    /**
     * Adds the moving pieces before an eye's white.
     *
     * @param white the white as it is drawn; its x points away from the nose
     * @param size  the size of an eye pixel, in blocks
     * @param pad   how thick the hide behind it is, in blocks: an eye that stands off the head has no air under it
     * @param lidless whether nothing covers it while it is awake: it is nearly all iris then, as a fish's
     * @param skin  a cube's place in the atlas
     */
    static void add(List<OrientedBox> out, PartArt art, OrientedBox white, double size, Look look, Vec3 target, double pad, boolean lidless, Function<GeoModel.Cube, Skin> skin) {
        double w = 2 * white.hx() / size, h = 2 * white.hy() / size, half = w / 2, top = h / 2, front = white.hz() / size;
        GeoModel.Cube eye = cube(art, "eye");
        double k = eye.px().y() / eye.size().y(); // sheet pixels to one of the model's
        Vec3 to = target.sub(white.center());
        double f = Math.max(0.35 * to.length(), Math.max(1e-6, to.dot(white.az())));
        // What is behind an eye, it can't look at: the pupil comes back to the middle.
        double sees = clamp(1 + to.dot(white.az()) / Math.max(1e-6, to.length()), 0, 1);
        double x = sees * clamp(to.dot(white.ax()) / f, -1, 1) * (half - 0.95), y = sees * clamp(to.dot(white.ay()) / f, -1, 1) * (top - 1);
        Skin hide = skin.apply(cube(art, "lid"));
        if (pad > 0.1 * size) box(out, white, size, 0, 0.1, -front - pad / size / 2 + 0.05, w + 0.2, h + 0.3, pad / size, 0, hide);
        if (look.up < 0.9) {
            GeoModel.Cube iris = cube(art, "iris");
            List<GeoModel.Cube> pupil = art.geo().bone("pupil").orElseThrow().cubes();
            double l = 1e9, r = -1e9, b = 1e9, t = -1e9;
            for (GeoModel.Cube c : pupil) {
                l = Math.min(l, c.origin().scale(k).x());
                r = Math.max(r, c.origin().scale(k).x() + c.px().x());
                b = Math.min(b, c.origin().scale(k).y());
                t = Math.max(t, c.origin().scale(k).y() + c.px().y());
            }
            // It opens and closes across its narrow side; one that is as broad as it is tall, all round.
            double kx = 0.75 * (r - l <= t - b ? look.pupil : 1), ky = 2.2 / 3 * (r - l >= t - b ? look.pupil : 1), dark = (r - l) * kx;
            boolean full = iris.px().x() >= eye.px().x();
            double broad = full ? w : lidless ? w - 0.9 : iris.px().x() > 1.5 ? iris.px().x() : 2.1;
            if (!bare(art)) rect(out, white, size, full ? 0 : x, full ? 0 : y, Math.max(broad, dark + 0.6), full || iris.px().y() <= 1 ? h : iris.px().y(), front + 0.03, half, top, skin.apply(iris));
            if (full || bare(art)) { // it stays clear of the edge, so its shape is seen
                x *= 0.6 * Math.max(0.2, half - dark / 2 - 0.2) / (half - 0.95);
                y *= Math.max(0.1, top - (t - b) * ky / 2) / Math.max(0.1, top - 1) * 0.6;
            }
            for (GeoModel.Cube c : pupil) {
                Vec3 mid = c.origin().scale(k).add(c.px().scale(0.5));
                rect(out, white, size, x + (mid.x() - (l + r) / 2) * kx, y - 0.1 + (mid.y() - (b + t) / 2) * ky, c.px().x() * kx, c.px().y() * ky, front + 0.08, half, top, skin.apply(c));
            }
        }
        if (lidless && look.up < 0.1) return;
        double down = look.up * REACH * h, low = Math.max(look.low * (1 - REACH) * h, look.up > 0.9 ? (1 - REACH) * h : 0), lean = look.up > 0.8 ? 0 : look.tilt, deep = 0.9, lid = front - 0.15;
        if (Math.abs(lean) < 1 || down <= 0.35) box(out, white, size, 0, top + 0.55 - (down + 0.55) / 2, lid, w + 0.4, Math.max(0.9, down + 0.55), deep, 0, hide);
        else { // its upper edge stays level while the fold leans
            box(out, white, size, 0, top + 0.1, lid - 0.02, w + 0.4, 0.9, deep, 0, hide);
            box(out, white, size, 0, top - 0.2 - (down - 0.35) / 2, lid, w + 0.4, down - 0.05, deep, lean, hide);
        }
        box(out, white, size, 0, top - down, lid + 0.03, w + 0.4, 0.38, deep, lean, skin.apply(cube(art, "lid_line")));
        art.geo().bone("lash").ifPresent(hair -> {
            for (GeoModel.Cube c : hair.cubes()) {
                Vec3 at = c.origin().scale(k).add(c.px().scale(0.5));
                box(out, white, size, at.x(), top - down + at.y(), lid + 0.4 - at.z(), c.px().x(), c.px().y(), c.px().z(), lean, skin.apply(c));
            }
        });
        if (low > 0.12) box(out, white, size, 0, -top + low / 2 - 0.1, lid - 0.05, w + 0.1, low + 0.2, deep, 0, skin.apply(cube(art, "lid_low")));
    }

    private static GeoModel.Cube cube(PartArt art, String bone) { return art.geo().bone(bone).orElseThrow().cubes().get(0); }

    /** A flat piece on the white, cut off at its edges. */
    private static void rect(List<OrientedBox> out, OrientedBox on, double size, double x, double y, double w, double h, double z, double half, double top, Skin skin) {
        double x0 = Math.max(-half, x - w / 2), x1 = Math.min(half, x + w / 2), y0 = Math.max(-top, y - h / 2), y1 = Math.min(top, y + h / 2);
        if (x1 - x0 > 0.05 && y1 - y0 > 0.05) {
            box(out, on, size, (x0 + x1) / 2, (y0 + y1) / 2, z, x1 - x0, y1 - y0, 0.06, 0, skin);
            OrientedBox b = out.remove(out.size() - 1);
            out.add(new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), OrientedBox.Paint.WHITE, b.skin())); // kept far away (MeshLod)
        }
    }

    private static void box(List<OrientedBox> out, OrientedBox on, double size, double x, double y, double z, double w, double h, double d, double degrees, Skin skin) {
        double c = Math.cos(Math.toRadians(degrees)), s = Math.sin(Math.toRadians(degrees));
        Vec3 ax = on.ax().scale(c).add(on.ay().scale(s)), ay = on.ay().scale(c).sub(on.ax().scale(s));
        out.add(OrientedBox.skinned(on.center().add(on.ax().scale(x * size)).add(on.ay().scale(y * size)).add(on.az().scale(z * size)), ax, ay, on.az(),
                w * size / 2, h * size / 2, d * size / 2, skin));
    }

    private static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }
}
