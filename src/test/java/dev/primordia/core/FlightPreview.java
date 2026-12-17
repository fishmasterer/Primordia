package dev.primordia.core;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Renders flight and the detail parts' motion as PNG frames with {@link LookPreview}'s software rasteriser, one
 * scene per cell, each driven by a real {@link RigAnimator} at 20 Hz: flapping, gliding, a banking turn, a
 * landing, bristling at a threat, and walking (barbels and antennae sway). The body pitch and bank the game's
 * renderer applies are applied to the boxes here. Usage: java -cp ... dev.primordia.core.FlightPreview outDir
 */
public final class FlightPreview {
    static final String[] SCENES = {"flapping", "gliding", "banking turn", "landing", "threat (bristle)", "walking"};

    /** A winged hunter with horns, back spikes, a crest, brow ridges, chin barbels and a beak. */
    static Genome flier() {
        return new Genome(Genome.CURRENT_FORMAT, new UUID(7, 8), "Flier", new UUID(3, 4),
                List.of(new SpineSegment(0, 0.18, 8), new SpineSegment(0.5, 0.3, 0), new SpineSegment(1, 0.22, 6)), 1.4,
                List.of(LookPreview.p("leg_talon", 0.3, 90, true), LookPreview.p("leg_talon", 0.68, 90, true),
                        LookPreview.p("wing_membrane", 0.62, 80, true),
                        LookPreview.p("mouth_beak", 1.0, 0, false), LookPreview.p("eyes_basic", 0.95, 30, true),
                        LookPreview.p("detail_horns", 0.93, 25, true), LookPreview.p("brow_ridges", 0.96, 0, false),
                        LookPreview.p("chin_barbels", 0.97, 180, false),
                        LookPreview.p("spikes_back", 0.4, 0, false), LookPreview.p("detail_crest", 0.15, 0, false),
                        LookPreview.p("cheek_spines", 0.9, 70, true)),
                new Paint(0x5B3A7A, 0xE0B45A, 0x2E2440, "stripes"), 1, 0);
    }

    public static void main(String[] args) throws IOException {
        String dir = args.length > 0 ? args[0] : "flight";
        new File(dir).mkdirs();
        ArtLookup art = LookPreview.classpathArt();
        Genome g = flier();
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, art);
        int cw = 340, ch = 280, cols = 3, rows = 2, frames = 45;
        double fps = 15;
        RigAnimator[] anims = new RigAnimator[SCENES.length];
        double[] height = new double[SCENES.length];
        for (int i = 0; i < anims.length; i++) anims[i] = new RigAnimator();
        int tick = 0;
        for (int f = 0; f < frames; f++) {
            double time = f / fps;
            while (tick < time * 20) {
                for (int i = 0; i < anims.length; i++) height[i] = step(i, anims[i], rig, g, tick);
                tick++;
            }
            LookPreview r = new LookPreview(cw * cols, ch * rows);
            for (int i = 0; i < SCENES.length; i++) {
                int ox = (i % cols) * cw, oy = (i / cols) * ch;
                boolean side = i == 0 || i == 3;
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.6 + (i <= 2 ? 0.9 : 0.4), 0), i == 2 ? 180 : side ? 100 : 140, i == 2 ? 8 : 12, 6.2, ox, oy, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                CreatureRig.Motion m = anims[i].motion(0);
                double pitch = anims[i].pitch(0);
                double roll = 0;
                pitch += rig.flightPitch(m); // FLIGHT
                roll = rig.flightRoll(m); // FLIGHT
                draw(r, c, g, rig, look, m, i == 4 ? 0.5 : 0, pitch, roll, height[i]);
            }
            BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
            bi.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
            java.awt.Graphics2D gfx = bi.createGraphics();
            gfx.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 15));
            for (int i = 0; i < SCENES.length; i++) {
                int ox = (i % cols) * cw, oy = (i / cols) * ch;
                gfx.setColor(new java.awt.Color(0x1B2A30));
                gfx.drawString(SCENES[i], ox + 8, oy + 20);
                gfx.setColor(new java.awt.Color(0x0B1316));
                gfx.drawRect(ox, oy, cw - 1, ch - 1);
            }
            gfx.dispose();
            ImageIO.write(bi, "png", new File(dir, String.format("f%03d.png", f)));
        }
    }

    /** One game tick of scene i; returns how high above the ground the body is, in blocks. */
    static double step(int i, RigAnimator a, CreatureRig rig, Genome g, int tick) {
        boolean air = i <= 2 || (i == 3 && tick < 30);
        double dy = i == 1 ? -0.1 : i == 3 && tick < 30 ? -0.3 : 0;
        double speed = i == 5 ? 0.18 : i == 1 || i == 2 ? 0.25 : i == 0 ? 0.08 : 0;
        double yaw = i == 2 ? 6 * Math.sin(2 * Math.PI * tick / 60.0) : 0;
        RigAnimator.Move m = new RigAnimator.Move(0, speed, dy, !air, yaw, 1, false, false, i == 1);
        int hurt = 0;
        Activity act = Activity.NONE;
        RigAnimator.Combat combat = i == 4 && tick % 40 < 30
                ? new RigAnimator.Combat(dev.primordia.core.companion.MoveRules.Kind.CHARGE, dev.primordia.core.companion.MoveRules.Phase.TELL, (tick % 40) / 30.0)
                : RigAnimator.Combat.NONE;
        a.tick(rig.plan(), g.spineLength(), m, new RigAnimator.Cues(hurt, act, false, false, 1, false, false, true, combat));
        return i <= 2 ? 0.9 : i == 3 ? Math.max(0, (30 - tick) * 0.3 * 0.25) : 0;
    }

    static void draw(LookPreview r, LookPreview.Cam c, Genome g, CreatureRig rig, CreatureLook look, CreatureRig.Motion m,
                     double attack, double pitch, double roll, double lift) {
        CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT);
        List<OrientedBox> boxes = BodyMesher.build(g, LookPreview.PARTS, rig, pose, m, attack, look, new FaceInput(0, 0, 0x5EEDL, false, false));
        double mid = pose.bodyHeight();
        List<OrientedBox> moved = new ArrayList<>();
        for (OrientedBox b : boxes) {
            Vec3 ctr = turn(b.center().sub(new Vec3(0, mid, 0)), pitch, roll).add(new Vec3(0, mid + lift, 0));
            moved.add(new OrientedBox(ctr, turn(b.ax(), pitch, roll), turn(b.ay(), pitch, roll), turn(b.az(), pitch, roll),
                    b.hx(), b.hy(), b.hz(), b.paint(), b.skin()));
        }
        // Shadow on the ground.
        for (int k = 0; k < 24; k++) {
            double a0 = 2 * Math.PI * k / 24, a1 = 2 * Math.PI * (k + 1) / 24, s = 1 / (1 + lift);
            r.tri(c, new Vec3(0, 0.001, 0), new Vec3(0.5 * s * Math.sin(a0), 0.001, 0.7 * s * Math.cos(a0)),
                    new Vec3(0.5 * s * Math.sin(a1), 0.001, 0.7 * s * Math.cos(a1)), null, null, 0x557A38, 1.0, false);
        }
        for (OrientedBox b : moved) {
            int flat = b.skin() != null ? 0 : switch (b.paint()) {
                case BASE -> g.paint().base();
                case ACCENT -> g.paint().accent();
                case DETAIL -> g.paint().detail();
                case WHITE -> 0xF2EFE6;
            };
            r.box(c, b, look.atlas(), flat, false);
        }
    }

    /** Nose-up pitch about +x (rig: +z forward, +y up), then a roll that dips the creature's right (+x) side. */
    static Vec3 turn(Vec3 v, double pitch, double roll) {
        double cp = Math.cos(pitch), sp = Math.sin(pitch);
        Vec3 p = new Vec3(v.x(), v.y() * cp + v.z() * sp, -v.y() * sp + v.z() * cp);
        double cr = Math.cos(roll), sr = Math.sin(roll);
        return new Vec3(p.x() * cr + p.y() * sr, -p.x() * sr + p.y() * cr, p.z());
    }
}
