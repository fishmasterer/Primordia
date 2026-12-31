package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.PartArt;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Every kind of wing on one body, close up, through all that wings do: folded on the ground, beating, spread, one big wingbeat, a turn, a
 * dive, coming in to land and folding again. As a film (60 pictures a second in a folder) or a contact sheet with a column for each kind.
 * Usage: java -cp ... dev.primordia.core.WingPreview (folder | sheet.png) [degrees round the body the camera stands]
 */
public final class WingPreview {
    static final String[] WINGS = {"wing_membrane", "wing_feather", "thermal_sails", "wing_stub", "wing_dragon", "wing_great", "wing_insect"};
    private static final int END = 230;
    private static double round = 28;
    /** The ticks a sheet shows. */
    private static final int[] SHOWN = {10, 28, 31, 34, 60, 72, 74, 76, 79, 84, 112, 146, 172, 183, 200};

    public static void main(String[] args) throws IOException {
        File to = new File(args.length > 0 ? args[0] : "wings");
        if (args.length > 1) round = Double.parseDouble(args[1]);
        boolean sheet = to.getName().endsWith(".png");
        if (!sheet) to.mkdirs();
        int n = WINGS.length, cw = sheet ? 300 : 480, ch = sheet ? 210 : 360;
        Genome[] g = new Genome[n];
        CreatureRig[] rig = new CreatureRig[n];
        CreatureLook[] look = new CreatureLook[n];
        RigAnimator[] a = new RigAnimator[n];
        for (int i = 0; i < n; i++) {
            Genome f = FlightPreview.flier();
            List<PartPlacement> parts = new ArrayList<>();
            for (PartPlacement p : f.parts()) parts.add(p.partId().contains("wing_") ? LookPreview.p(WINGS[i].startsWith("wing_") ? WINGS[i] : "wing_membrane", p.seg(), p.angleDeg(), p.mirror()) : p);
            g[i] = new Genome(f.format(), f.id(), f.name(), f.author(), f.segments(), f.spineLength(), parts, f.paint(), f.generation(), f.dnaSpent());
            rig[i] = new CreatureRig(g[i], LookPreview.PARTS);
            // The preview's parts have no Thermal Sails: they are shown as another wing's art.
            String own = "primordia:" + WINGS[i], as = "primordia:" + (WINGS[i].startsWith("wing_") ? WINGS[i] : "wing_membrane");
            var art = LookPreview.classpathArt(List.of(WINGS[i])).get(own);
            var all = LookPreview.classpathArt();
            look[i] = CreatureLook.build(g[i], LookPreview.PARTS, rig[i], id -> !id.equals(as) ? all.get(id) : art.map(p -> new PartArt(as, p.geo(), p.texture(), p.mask(), p.glow())));
            a[i] = new RigAnimator();
        }
        BufferedImage shots = sheet ? new BufferedImage(cw * n * 2, ch * ((SHOWN.length + 1) / 2), BufferedImage.TYPE_INT_RGB) : null;
        int shown = 0;
        for (int t = 0; t < END; t++) {
            boolean ground = t < 24 || t >= 180, glides = t >= 46 && !ground;
            double dy = ground ? 0 : t < 46 ? 0.1 : t >= 136 && t < 160 ? -0.8 : -0.08, turn = t >= 98 && t < 122 ? 5 : 0;
            for (int i = 0; i < n; i++) {
                if (t == 70) a[i].flap();
                a[i].landing(t >= 168);
                a[i].tick(rig[i].plan(), g[i].spineLength(), new RigAnimator.Move(0, ground ? 0 : 0.5, dy, ground, turn, 1, false, false, glides));
            }
            if (sheet) {
                if (shown < SHOWN.length && SHOWN[shown] == t) {
                    shots.createGraphics().drawImage(picture(cw, ch, 1, g, rig, look, a), shown % 2 * cw * n, shown / 2 * ch, null);
                    shown++;
                }
            } else for (int k = 0; k < 3; k++) ImageIO.write(picture(cw, ch, k / 3f, g, rig, look, a), "png", new File(to, String.format("f%04d.png", shown++)));
        }
        if (sheet) ImageIO.write(shots, "png", to);
    }

    private static BufferedImage picture(int cw, int ch, float pt, Genome[] g, CreatureRig[] rig, CreatureLook[] look, RigAnimator[] a) {
        LookPreview r = new LookPreview(cw * g.length, ch);
        for (int i = 0; i < g.length; i++) {
            var c = LookPreview.Cam.orbit(new Vec3(0, 0.8, 0), round, 30, 5.6, i * cw, 0, cw, ch);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            var m = a[i].motion(pt);
            FlightPreview.draw(r, c, g[i], rig[i], look[i], m, 0, a[i].pitch(pt) + rig[i].flightPitch(m), rig[i].flightRoll(m), 0);
        }
        var out = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        out.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        return out;
    }
}
