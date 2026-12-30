package dev.primordia.core;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Rearing up to look ({@link dev.primordia.core.anim.Lookout}) on bodies of every build, without the game: stands, rears, holds
 * and comes down, with the real {@link RigAnimator} at 20 ticks a second and three pictures a tick.
 * Usage: java -cp ... dev.primordia.core.LookoutPreview outDir [yaw]
 */
public final class LookoutPreview {
    static final String[] NAMES = {"four legs", "two legs", "six legs", "no legs", "long neck", "wings and a tail", "short and stout", "long legs"};
    private static final dev.primordia.core.look.ArtLookup ART = RealParts.art();
    static final int FROM = 16, TO = 136, END = 160;

    static Genome body(int i) {
        var p = new Paint[]{new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes"), new Paint(0xB8662E, 0xF1E0B0, 0x3A2A1C, "spots"), new Paint(0x5E8C3A, 0xE6E08A, 0x2C3F1E, "stripes"),
                new Paint(0x8C4A6E, 0xF0C8D8, 0x3A1F30, "spots"), new Paint(0xC9A24A, 0xFFF1C2, 0x6A4A1E, "spots"), new Paint(0x5B3A7A, 0xE0B45A, 0x2E2440, "stripes"),
                new Paint(0x7A6A5A, 0xE8DCC8, 0x30261E, "spots"), new Paint(0x3F6E5A, 0xCFE8B0, 0x1E3A2C, "stripes")}[i];
        return switch (i) {
            case 0 -> LookPreview.grazer(p);
            case 1 -> g("Two", 1.1, List.of(new SpineSegment(0, 0.12, 20), new SpineSegment(0.45, 0.34, 25), new SpineSegment(1, 0.24, 10)),
                    List.of(LookPreview.p("leg_raptor", 0.45, 90, true), LookPreview.p("arm_claw", 0.78, 100, true), LookPreview.p("mouth_basic", 1, 0, false), LookPreview.p("eyes_basic", 0.95, 30, true)), p);
            case 2 -> g("Six", 1.5, List.of(new SpineSegment(0, 0.2, 0), new SpineSegment(0.5, 0.3, 0), new SpineSegment(1, 0.22, 5)),
                    List.of(LookPreview.p("leg_insect", 0.2, 90, true), LookPreview.p("leg_insect", 0.5, 90, true), LookPreview.p("leg_insect", 0.8, 90, true),
                            LookPreview.p("mouth_basic", 1, 0, false), LookPreview.p("eyes_basic", 0.95, 30, true)), p);
            case 3 -> g("None", 1.7, List.of(new SpineSegment(0, 0.1, 0), new SpineSegment(0.5, 0.22, 0), new SpineSegment(1, 0.2, 0)),
                    List.of(LookPreview.p("mouth_basic", 1, 0, false), LookPreview.p("eyes_basic", 0.95, 30, true)), p);
            case 4 -> g("Neck", 1.6, List.of(new SpineSegment(0, 0.14, -10), new SpineSegment(0.4, 0.36, 0), new SpineSegment(0.7, 0.2, 70), new SpineSegment(1, 0.16, 90)),
                    List.of(LookPreview.p("leg_stout", 0.2, 90, true), LookPreview.p("leg_stout", 0.6, 90, true), LookPreview.p("mouth_grazer", 1, 0, false), LookPreview.p("eyes_basic", 0.95, 30, true)), p);
            case 5 -> {
                var f = FlightPreview.flier();
                var parts = new java.util.ArrayList<>(f.parts());
                parts.add(LookPreview.p("tail_blade", 0, 0, false));
                yield new Genome(f.format(), f.id(), f.name(), f.author(), f.segments(), f.spineLength(), parts, f.paint(), f.generation(), f.dnaSpent(), f.build());
            }
            case 6 -> g("Stout", 0.8, List.of(new SpineSegment(0, 0.3, 0), new SpineSegment(0.5, 0.42, 0), new SpineSegment(1, 0.32, 5)),
                    List.of(LookPreview.p("leg_stout", 0.25, 90, true), LookPreview.p("leg_stout", 0.75, 90, true), LookPreview.p("mouth_basic", 1, 0, false), LookPreview.p("eyes_basic", 0.95, 30, true),
                            LookPreview.p("ears_pointed", 0.92, 55, true)), p);
            default -> g("Low", 2.0, List.of(new SpineSegment(0, 0.1, 0), new SpineSegment(0.5, 0.24, 0), new SpineSegment(1, 0.18, 0)),
                    List.of(LookPreview.p("leg_crawler", 0.3, 90, true), LookPreview.p("leg_crawler", 0.7, 90, true), LookPreview.p("mouth_basic", 1, 0, false), LookPreview.p("eyes_basic", 0.95, 30, true),
                            LookPreview.p("tail_fins", 0, 0, false)), p);
        };
    }

    private static Genome g(String name, double length, List<SpineSegment> spine, List<PartPlacement> parts, Paint paint) {
        return new Genome(Genome.CURRENT_FORMAT, new UUID(11, name.hashCode()), name, new UUID(3, 4), spine, length, parts, paint, 1, 0);
    }

    public static void main(String[] args) throws IOException {
        File dir = new File(args.length > 0 ? args[0] : "lookout");
        double yaw = args.length > 1 ? Double.parseDouble(args[1]) : 125;
        dir.mkdirs();
        int n = NAMES.length, cols = 4, rows = 2, cw = 320, ch = 300;
        Genome[] g = new Genome[n];
        CreatureRig[] rig = new CreatureRig[n];
        CreatureLook[] look = new CreatureLook[n];
        RigAnimator[] a = new RigAnimator[n];
        for (int i = 0; i < n; i++) {
            g[i] = body(i);
            rig[i] = new CreatureRig(g[i], RealParts.PARTS);
            look[i] = CreatureLook.build(g[i], RealParts.PARTS, rig[i], ART);
            a[i] = new RigAnimator();
            System.out.printf("%s: eyes %.2f, reared %.2f%n", NAMES[i], dev.primordia.core.anim.BodyFit.of(g[i], RealParts.PARTS).eyeHeight(), 0.0);
        }
        int shown = 0;
        for (int t = 0; t < END; t++) {
            for (int i = 0; i < n; i++) {
                boolean on = t >= FROM && t < TO;
                a[i].talks(on ? BodyTalk.LOOKOUT : BodyTalk.NONE, t - FROM);
                a[i].tick(rig[i].plan(), g[i].spineLength(), new RigAnimator.Move(0, 0, 0, true, 0, 1, false, false, false), RigAnimator.Cues.NONE);
            }
            for (int k = 0; k < 3; k++) {
                LookPreview r = new LookPreview(cw * cols, ch * rows);
                for (int i = 0; i < n; i++) {
                    int ox = i % cols * cw, oy = i / cols * ch;
                    LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.8, 0), yaw, 10, 6.6, ox, oy, cw, ch);
                    r.clear(0x9CC7F0, 0xD7E8F7, c);
                    r.ground(c);
                    // Up there it looks left, right, down and up, as a player does with the view.
                    double at = t + k / 3.0 - FROM - 24, on = t >= FROM && t < TO ? Math.max(0, Math.min(1, at / 6)) : 0;
                    double lookYaw = on * 0.85 * Math.sin(2 * Math.PI * at / 44), lookPitch = on * 0.45 * Math.sin(2 * Math.PI * at / 30);
                    r.creature(c, g[i], RealParts.PARTS, look[i], a[i].motion(k / 3f), 0, new FaceInput(lookYaw, lookPitch, 0x5EEDL, false, false));
                }
                BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
                bi.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
                var pen = bi.createGraphics();
                pen.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                pen.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 16));
                pen.setColor(new java.awt.Color(0x1B2A30));
                for (int i = 0; i < n; i++) pen.drawString(NAMES[i], i % cols * cw + 10, i / cols * ch + 22);
                pen.dispose();
                ImageIO.write(bi, "png", new File(dir, String.format("f%04d.png", shown++)));
            }
        }
    }
}
