package dev.primordia.core;

import dev.primordia.core.anim.Activity; // LIFE
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Renders the life layer (idle fidgets, eating, working, celebrating, flinching, resting, the wet shake, running)
 * as PNG frames with {@link LookPreview}'s software rasteriser, one scene per cell, each driven by a real
 * {@link RigAnimator} ticking at 20 Hz. Usage: java -cp ... dev.primordia.core.LifePreview outDir
 */
public final class LifePreview {
    static final String[] SCENES = {"idle (grazing, fidgets)", "eating (fed)", "working (builder)", "celebrating",
            "hurt (two hits)", "resting at night", "shaking off water", "running"};

    /** A plant-eating tribe member: grazer mouth, eyes, pointed ears, four stout legs. */
    static Genome member(Paint paint) {
        return new Genome(Genome.CURRENT_FORMAT, new UUID(5, 6), "Kin", new UUID(3, 4),
                List.of(new SpineSegment(0, 0.27, 0), new SpineSegment(0.5, 0.42, -5), new SpineSegment(1, 0.27, 10)), 1.3,
                List.of(LookPreview.p("leg_stout", 0.22, 90, true), LookPreview.p("leg_stout", 0.75, 90, true),
                        LookPreview.p("mouth_grazer", 1.0, 0, false), LookPreview.p("eyes_basic", 0.95, 30, true),
                        LookPreview.p("ears_pointed", 0.92, 55, true)), paint, 1, 0);
    }

    public static void main(String[] args) throws IOException {
        String dir = args.length > 0 ? args[0] : "life";
        new File(dir).mkdirs();
        ArtLookup art = LookPreview.classpathArt();
        Genome g = member(new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes"));
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, art);
        int cw = 300, ch = 250, cols = 4, rows = 2, frames = 60;
        double fps = 15;
        RigAnimator[] anims = new RigAnimator[SCENES.length];
        for (int i = 0; i < anims.length; i++) anims[i] = new RigAnimator();
        // Idle starts a moment before this creature's first graze so it shows in a short clip.
        long seed = 0x5EEDL;
        long lookSeed = look.seed(); // LIFE
        double idleStart = 0; // BEFORE-IDLE
        for (double t = 0; t < 60; t += 0.05) if (dev.primordia.core.look.Quirks.graze(lookSeed, t) > 0) { idleStart = t - 0.8; break; } // LIFE
        System.out.println("idleStart=" + idleStart); // LIFE
        int tick = 0;
        for (int f = 0; f < frames; f++) {
            double time = f / fps;
            while (tick < time * 20) {
                for (int i = 0; i < anims.length; i++) step(i, anims[i], rig, g, tick);
                tick++;
            }
            LookPreview r = new LookPreview(cw * cols, ch * rows);
            for (int i = 0; i < SCENES.length; i++) {
                int ox = (i % cols) * cw, oy = (i / cols) * ch;
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.5, 0.1), 145, 16, 4.4, ox, oy, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                CreatureRig.Motion m = anims[i].motion(0);
                double t0 = i == 0 ? idleStart : 0;
                m = new CreatureRig.Motion(m.cyclePhase(), m.timeSeconds() + t0, m.bend(), m.moving(), m.stride(), m.airborne(), m.swim(),
                        m.crouch(), m.land(), m.glide()
                        , m.life() // LIFE
                );
                r.creature(c, g, look, m, 0, new FaceInput(0, 0, seed, false, false));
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

    /** One game tick of scene i. */
    static void step(int i, RigAnimator a, CreatureRig rig, Genome g, int tick) {
        boolean water = i == 6 && tick < 20;
        double speed = i == 7 ? 0.32 : 0;
        RigAnimator.Move m = new RigAnimator.Move(0, speed, 0, !water, 0, 1, water, false, false);
        int hurt = i == 4 ? Math.max(hurtLeft(tick, 8), hurtLeft(tick, 48)) : 0;
        a.tick(rig.plan(), g.spineLength(), m
                , new RigAnimator.Cues(hurt, i == 2 ? Activity.WORK : i == 3 ? Activity.CELEBRATE : i == 5 ? Activity.REST : Activity.NONE, // LIFE
                        i == 1, false, i == 4 ? 0.45 : 1, false, false, true) // LIFE
        );
    }

    static int hurtLeft(int tick, int at) {
        return tick >= at && tick < at + 10 ? 10 - (tick - at) : 0;
    }
}
