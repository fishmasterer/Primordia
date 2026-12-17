package dev.primordia.core;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Life;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * Renders sleep and the idle acts as PNG frames with {@link LookPreview}'s software rasteriser, one scene per cell:
 * sleeping (curled, sighing, dreaming), waking up (stretch then yawn, from a real {@link RigAnimator}), and each
 * idle act on a loop. Usage: java -cp ... dev.primordia.core.IdlePreview outDir
 */
public final class IdlePreview {
    static final String[] SCENES = {"sleeping", "waking up", "look around", "stretch", "yawn", "scratch", "sit", "hop", "shake"};
    static final String[] ACTS = {null, null, "LOOK_AROUND", "STRETCH", "YAWN", "SCRATCH", "SIT", "HOP", "SHAKE"};
    static final long SEED = 0x1234_5678_9ABCL;

    public static void main(String[] args) throws IOException {
        String dir = args.length > 0 ? args[0] : "idle";
        new File(dir).mkdirs();
        ArtLookup art = LookPreview.classpathArt();
        Genome g = LifePreview.member(new Paint(0xB8743A, 0xF0DDB0, 0x5A3320, "spots"));
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, art);
        int cw = 300, ch = 240, cols = 3, rows = 3, frames = Integer.getInteger("frames", 60);
        double fps = 15;
        RigAnimator wake = new RigAnimator();
        wake.seed(SEED); // ACT
        int tick = 0;
        for (int f = 0; f < frames; f++) {
            double time = f / fps;
            while (tick < time * 20) {
                // Asleep for the first second, then woken calmly.
                Activity a = tick < 20 ? Activity.REST : Activity.NONE;
                wake.tick(rig.plan(), g.spineLength(), new RigAnimator.Move(0, 0, 0, true, 0, 1, false, false, false),
                        new RigAnimator.Cues(0, a, false, false, 1, false, false, true));
                if (tick == 0) for (int k = 0; k < 120; k++) wake.tick(rig.plan(), g.spineLength(), new RigAnimator.Move(0, 0, 0, true, 0, 1, false, false, false),
                        new RigAnimator.Cues(0, Activity.REST, false, false, 1, false, false, true));
                tick++;
            }
            LookPreview r = new LookPreview(cw * cols, ch * rows);
            for (int i = 0; i < SCENES.length; i++) {
                int ox = (i % cols) * cw, oy = (i / cols) * ch;
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.45, 0.1), i == 0 ? 180 : i == 5 ? (dev.primordia.core.anim.Personality.sleepSide(SEED) > 0 ? 235 : 125) : 135, i == 0 ? 70 : 16, 5.4, ox, oy, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                CreatureRig.Motion m;
                if (i == 1) {
                    m = wake.motion(0);
                } else {
                    double t = 30 + time;
                    String act = ACTS[i];
                    m = new CreatureRig.Motion(0, t, 0, 0).withLife(life(i == 0 ? 1 : 0, act, t));
                }
                r.creature(c, g, look, m, 0, new FaceInput(0, 0, SEED, false, false));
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

    /** A life layer: asleep or awake, playing an act on a loop (null for none). */
    static Life life(double rest, String act, double t) {
        if (act == null) return new Life(0, 0, 0, 0, rest, 0, 1, 0, true, 0, dev.primordia.core.companion.MoveRules.Pose.NONE, 0, 0
                , dev.primordia.core.anim.Personality.Act.NONE, 0, 0, SEED // ACT
        );
        var a = dev.primordia.core.anim.Personality.Act.valueOf(act); // ACT
        double len = a.seconds + 1; // ACT
        double k = (t % len) / a.seconds; // ACT
        return new Life(0, 0, 0, 0, rest, a == dev.primordia.core.anim.Personality.Act.SHAKE && k < 1 ? Math.sin(Math.PI * k) : 0, 1, 0, true, 0, dev.primordia.core.companion.MoveRules.Pose.NONE, 0, 0 // ACT
                , k < 1 ? a : dev.primordia.core.anim.Personality.Act.NONE, Math.min(1, k), k < 1 ? 1 : 0, SEED // ACT
        );
    }
}
