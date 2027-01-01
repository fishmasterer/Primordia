package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.GeoModel;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.look.PartAnim;
import dev.primordia.core.look.Quirks;
import dev.primordia.core.look.Skin;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Renders creatures in the Tidepool look to PNG with a tiny software rasteriser (nearest-neighbour textures,
 * z-buffer, vanilla-like two-light entity shading), so the art can be reviewed without starting the game.
 *
 * <p>Usage: java -cp ... dev.primordia.core.LookPreview out.png [before|after|sheet]
 */
public final class LookPreview {
    static final PartLookup PARTS = PartLookup.of(Map.<String, PartDefinition>ofEntries(
            Map.entry("primordia:leg_stout", new PartDefinition("primordia:leg_stout", PartSlot.LEG, 8, 20, new Stats(2, 0.01, 0, 1, 0, 0.02), Set.of(), 0.6)),
            Map.entry("primordia:mouth_basic", new PartDefinition("primordia:mouth_basic", PartSlot.MOUTH, 4, 10, new Stats(0, 0, 1, 0, 0, 0), Set.of(), 0.2,
                    Diet.OMNIVORE, null)),
            Map.entry("primordia:mouth_grazer", new PartDefinition("primordia:mouth_grazer", PartSlot.MOUTH, 6, 40, new Stats(4, 0, 0, 0, 1, 0), Set.of(), 0.25,
                    Diet.HERBIVORE, null)),
            Map.entry("primordia:spikes_back", new PartDefinition("primordia:spikes_back", PartSlot.DETAIL, 6, 35, new Stats(0, 0, 0, 3, 0, 0), Set.of(), 0.4)),
            Map.entry("primordia:eyes_basic", new PartDefinition("primordia:eyes_basic", PartSlot.EYES, 2, 5, new Stats(0, 0, 0, 0, 2, 0), Set.of(), 0.1)),
            // Locomotion parts (tools/art/make_locomotion.py).
            loco("leg_fast", PartSlot.LEG, 0.7), loco("leg_jumper", PartSlot.LEG, 0.7), loco("leg_armored", PartSlot.LEG, 0.6),
            loco("leg_strider", PartSlot.LEG, 0.9), loco("leg_paddle", PartSlot.LEG, 0.5),
            loco("wing_membrane", PartSlot.WING, 0.75), loco("wing_feather", PartSlot.WING, 0.75), loco("wing_stub", PartSlot.WING, 0.4),
            loco("wing_dragon", PartSlot.WING, 0.75), loco("wing_great", PartSlot.WING, 0.75), loco("wing_insect", PartSlot.WING, 0.75),
            loco("fin_dorsal", PartSlot.FIN, 0.4), loco("fin_side", PartSlot.FIN, 0.3), loco("fin_tail", PartSlot.FIN, 0.4),
            loco("detail_tail_club", PartSlot.DETAIL, 0.5),
            // Head and weapon parts (stats here only matter for the rig; the game reads data/primordia/parts).
            Map.entry("primordia:mouth_fangs", mouth("mouth_fangs", Diet.CARNIVORE, 0.3)),
            Map.entry("primordia:mouth_crusher", mouth("mouth_crusher", Diet.CARNIVORE, 0.3)),
            Map.entry("primordia:mouth_beak", mouth("mouth_beak", Diet.HERBIVORE, 0.3)),
            Map.entry("primordia:mouth_filter", mouth("mouth_filter", Diet.HERBIVORE, 0.25)),
            Map.entry("primordia:mouth_tusks", mouth("mouth_tusks", Diet.OMNIVORE, 0.35)),
            Map.entry("primordia:mouth_spitter", mouth("mouth_spitter", Diet.OMNIVORE, 0.35)),
            Map.entry("primordia:eyes_compound", simple("eyes_compound", PartSlot.EYES, 0.15)),
            Map.entry("primordia:eyes_glow", simple("eyes_glow", PartSlot.EYES, 0.12)),
            Map.entry("primordia:eyes_stalk", simple("eyes_stalk", PartSlot.EYES, 0.25)),
            Map.entry("primordia:detail_horns", simple("detail_horns", PartSlot.DETAIL, 0.4)),
            Map.entry("primordia:detail_frill", simple("detail_frill", PartSlot.DETAIL, 0.4)),
            Map.entry("primordia:detail_quills", simple("detail_quills", PartSlot.DETAIL, 0.35)),
            Map.entry("primordia:body_plates", simple("body_plates", PartSlot.BODY, 0.3)),
            Map.entry("primordia:arm_claw", simple("arm_claw", PartSlot.ARM, 0.6)),
            Map.entry("primordia:arm_pincer", simple("arm_pincer", PartSlot.ARM, 0.5)),
            Map.entry("primordia:arm_grasper", simple("arm_grasper", PartSlot.ARM, 0.6)),
            Map.entry("primordia:ears_pointed", simple("ears_pointed", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:ears_round", simple("ears_round", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:ears_long", simple("ears_long", PartSlot.DETAIL, 0.3)),
            // Creature-stage variety parts (tools/art/make_creature_parts.py).
            Map.entry("primordia:mouth_mandibles", mouth("mouth_mandibles", Diet.CARNIVORE, 0.3)),
            Map.entry("primordia:mouth_proboscis", mouth("mouth_proboscis", Diet.HERBIVORE, 0.35)),
            Map.entry("primordia:detail_antlers", simple("detail_antlers", PartSlot.DETAIL, 0.45)),
            Map.entry("primordia:detail_crest", simple("detail_crest", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:detail_antennae", simple("detail_antennae", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:detail_sail", simple("detail_sail", PartSlot.DETAIL, 0.4)),
            Map.entry("primordia:arm_scythe", simple("arm_scythe", PartSlot.ARM, 0.5)),
            loco("detail_tail_spikes", PartSlot.DETAIL, 0.5), loco("leg_insect", PartSlot.LEG, 0.6),
            // Part redesign (tools/art/redesign).
            loco("leg_talon", PartSlot.LEG, 0.65), Map.entry("primordia:horns_ram", simple("horns_ram", PartSlot.DETAIL, 0.4)),
            Map.entry("primordia:horn_single", simple("horn_single", PartSlot.DETAIL, 0.4)),
            Map.entry("primordia:ear_plates", simple("ear_plates", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:antennae", simple("antennae", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:brow_ridges", simple("brow_ridges", PartSlot.DETAIL, 0.15)),
            Map.entry("primordia:cheek_spines", simple("cheek_spines", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:chin_barbels", simple("chin_barbels", PartSlot.DETAIL, 0.25)),
            Map.entry("primordia:back_ridge", simple("back_ridge", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:shoulder_spurs", simple("shoulder_spurs", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:tail_fins", simple("tail_fins", PartSlot.DETAIL, 0.4)),
            Map.entry("primordia:tail_blade", simple("tail_blade", PartSlot.DETAIL, 0.5)),
            Map.entry("primordia:eyes_slit", simple("eyes_slit", PartSlot.EYES, 0.1)),
            Map.entry("primordia:eyes_cluster", simple("eyes_cluster", PartSlot.EYES, 0.12)),
            Map.entry("primordia:eyes_turret", simple("eyes_turret", PartSlot.EYES, 0.15)),
            Map.entry("primordia:head_cowl", simple("head_cowl", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:head_dome", simple("head_dome", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:head_jowls", simple("head_jowls", PartSlot.DETAIL, 0.25)),
            Map.entry("primordia:head_casque", simple("head_casque", PartSlot.DETAIL, 0.3)),
            Map.entry("primordia:torso_keel", simple("torso_keel", PartSlot.BODY, 0.3)),
            Map.entry("primordia:torso_hump", simple("torso_hump", PartSlot.BODY, 0.3)),
            Map.entry("primordia:torso_shell", simple("torso_shell", PartSlot.BODY, 0.4)),
            Map.entry("primordia:torso_segments", simple("torso_segments", PartSlot.BODY, 0.3)),
            Map.entry("primordia:torso_ruff", simple("torso_ruff", PartSlot.BODY, 0.35)),
            Map.entry("primordia:torso_belly", simple("torso_belly", PartSlot.BODY, 0.2))));

    static Map.Entry<String, PartDefinition> loco(String id, PartSlot slot, double reach) {
        return Map.entry("primordia:" + id, new PartDefinition("primordia:" + id, slot, 10, 50, new Stats(0, 0, 0, 0, 0, 0), Set.of(), reach));
    }

    static PartDefinition mouth(String id, Diet diet, double reach) {
        return new PartDefinition("primordia:" + id, PartSlot.MOUTH, 8, 50, new Stats(0, 0, 2, 0, 0, 0), Set.of(), reach, diet, null);
    }

    static PartDefinition simple(String id, PartSlot slot, double reach) {
        return new PartDefinition("primordia:" + id, slot, 6, 40, new Stats(0, 0, 0, 1, 0, 0), Set.of(), reach);
    }

    /** Every part with art, by part id. */
    static final List<String> ART_IDS = List.of("eyes_basic", "mouth_basic", "leg_stout", "mouth_grazer", "spikes_back",
            "leg_fast", "leg_jumper", "leg_armored", "leg_strider", "leg_paddle", "wing_membrane", "wing_feather", "wing_stub", "wing_dragon", "wing_great", "wing_insect",
            "fin_dorsal", "fin_side", "fin_tail", "detail_tail_club",
            "mouth_fangs", "mouth_crusher", "mouth_beak", "mouth_filter", "mouth_tusks", "mouth_spitter", "eyes_compound", "eyes_glow", "eyes_stalk",
            "detail_horns", "detail_frill", "detail_quills", "body_plates", "arm_claw", "arm_pincer", "arm_grasper",
            "ears_pointed", "ears_round", "ears_long",
            "mouth_mandibles", "mouth_proboscis", "detail_antlers", "detail_crest", "detail_antennae", "detail_sail",
            "detail_tail_spikes", "arm_scythe", "leg_insect",
            "leg_talon", "horns_ram", "horn_single", "ear_plates", "antennae", "brow_ridges", "cheek_spines", "chin_barbels",
            "back_ridge", "shoulder_spurs", "tail_fins", "tail_blade", "eyes_slit", "eyes_cluster", "eyes_turret", "head_cowl",
            "head_dome", "head_jowls", "head_casque", "torso_keel", "torso_hump", "torso_shell", "torso_segments", "torso_ruff", "torso_belly");

    public static ArtLookup classpathArt() { return Read.ART; }

    /** Read once, and only by who asks. */
    private static final class Read {
        static final ArtLookup ART = classpathArt(ART_IDS);
    }

    public static ArtLookup classpathArt(Iterable<String> ids) {
        Map<String, PartArt> map = new HashMap<>();
        for (String id : ids) {
            try {
                String base = "/assets/primordia/parts/" + id + "/";
                InputStream geo = LookPreview.class.getResourceAsStream(base + "geo.json");
                if (geo == null) continue;
                GeoModel model = GeoModel.parse(new String(geo.readAllBytes(), StandardCharsets.UTF_8));
                InputStream anim = LookPreview.class.getResourceAsStream(base + "anim.json");
                PartAnim clips = anim == null ? PartAnim.NONE : PartAnim.parse(new String(anim.readAllBytes(), StandardCharsets.UTF_8));
                map.put("primordia:" + id, new PartArt("primordia:" + id, model, png(base + "texture.png"), png(base + "mask.png"), png(base + "glow.png"), clips));
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return ArtLookup.of(map);
    }

    static Img png(String path) throws IOException {
        InputStream in = LookPreview.class.getResourceAsStream(path);
        if (in == null) return null;
        BufferedImage bi = ImageIO.read(in);
        Img img = new Img(bi.getWidth(), bi.getHeight());
        for (int y = 0; y < bi.getHeight(); y++) for (int x = 0; x < bi.getWidth(); x++) img.set(x, y, bi.getRGB(x, y));
        return img;
    }

    public static Genome starter(Paint paint) {
        return new Genome(Genome.CURRENT_FORMAT, new UUID(1, 2), "Starter", new UUID(3, 4),
                List.of(new SpineSegment(0, 0.25, 0), new SpineSegment(0.5, 0.4, -5), new SpineSegment(1, 0.25, 10)), 1.2,
                List.of(p("leg_stout", 0.25, 90, true), p("leg_stout", 0.75, 90, true), p("mouth_basic", 1.0, 0, false),
                        p("eyes_basic", 0.95, 30, true)), paint, 1, 0);
    }

    /** The style guide's first-batch creature: grazer mouth, basic eyes, four stout legs, back spikes. */
    public static Genome grazer(Paint paint) {
        return new Genome(Genome.CURRENT_FORMAT, new UUID(5, 6), "Grazer", new UUID(3, 4),
                List.of(new SpineSegment(0, 0.27, 0), new SpineSegment(0.5, 0.42, -5), new SpineSegment(1, 0.27, 10)), 1.3,
                List.of(p("leg_stout", 0.22, 90, true), p("leg_stout", 0.75, 90, true), p("mouth_grazer", 1.0, 0, false),
                        p("eyes_basic", 0.95, 40, true), new PartPlacement("primordia:spikes_back", 0.55, 0, Vec3.ZERO, 1.25, false)),
                paint, 1, 0);
    }

    /** The starter with one part added, or swapped in for the starter part of the same slot. */
    public static Genome withPart(String id, Paint paint) {
        Genome s = starter(paint);
        List<PartPlacement> parts = new ArrayList<>();
        PartSlot slot = PARTS.get("primordia:" + id).orElseThrow().slot();
        for (PartPlacement q : s.parts()) {
            PartSlot qs = PARTS.get(q.partId()).orElseThrow().slot();
            if (qs != slot || slot.is(PartSlot.LEG)) parts.add(q);
        }
        parts.add(switch (id) {
            case "detail_horns" -> p(id, 0.9, 35, true);
            case "detail_frill" -> p(id, 0.86, 0, false);
            case "detail_quills", "body_plates" -> p(id, 0.5, 0, false);
            case "arm_claw", "arm_pincer", "arm_grasper", "arm_scythe" -> p(id, 0.72, 100, true);
            case "detail_antlers" -> p(id, 0.9, 35, true);
            case "detail_crest" -> p(id, 0.9, 0, false);
            case "detail_antennae" -> p(id, 0.93, 0, false);
            case "detail_sail" -> p(id, 0.5, 0, false);
            default -> slot.is(PartSlot.EYES) ? p(id, 0.95, 30, true) : p(id, 1.0, 0, false);
        });
        return new Genome(Genome.CURRENT_FORMAT, new UUID(id.hashCode(), 2), id, new UUID(3, 4), s.segments(), s.spineLength(), parts, paint, 1, 0);
    }

    static final List<String> HEAD_PARTS = List.of("mouth_fangs", "mouth_crusher", "mouth_beak", "mouth_filter", "mouth_tusks", "mouth_spitter",
            "eyes_compound", "eyes_glow", "eyes_stalk", "detail_horns", "detail_frill",
            "detail_quills", "body_plates", "arm_claw", "arm_pincer", "arm_grasper",
            "mouth_mandibles", "mouth_proboscis", "detail_antlers", "detail_crest", "detail_antennae", "detail_sail", "arm_scythe");

    /**
     * The contact sheet for the head and weapon parts: each part on the starter, in one of three palettes, at rest
     * (front three-quarter) and in action (mid-attack: jaws open, frills flared, arms reaching, eyes angry), plus a
     * side view.
     */
    static void partsSheet(String out, ArtLookup art) throws IOException {
        Paint[] palettes = {Paint.DEFAULT, new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes"), new Paint(0x3B3550, 0x9E7BC9, 0x5CE1CF, "spots")};
        int cw = 300, ch = 250, cols = 5, views = 3;
        int rows = (HEAD_PARTS.size() + cols - 1) / cols;
        LookPreview r = new LookPreview(cw * cols, ch * rows * views);
        for (int i = 0; i < HEAD_PARTS.size(); i++) {
            String id = HEAD_PARTS.get(i);
            Genome g = withPart(id, palettes[i % 3]);
            CreatureLook look = CreatureLook.build(g, PARTS, new CreatureRig(g, PARTS), art);
            for (int v = 0; v < views; v++) {
                int ox = (i % cols) * cw, oy = ((i / cols) * views + v) * ch;
                boolean side = v == 2;
                Cam c = Cam.orbit(new Vec3(0, 0.68, side ? 0.2 : 0.45), side ? 95 : 150, side ? 6 : 16, side ? 4.4 : 4.0, ox, oy, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                double attack = v == 1 ? 0.36 : 0;
                r.creature(c, g, look, new CreatureRig.Motion(0, 1.0, 0, 0), attack, FaceInput.NONE);
            }
        }
        BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        bi.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        java.awt.Graphics2D gfx = bi.createGraphics();
        gfx.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 15));
        String[] viewNames = {"rest", "attack", "side"};
        for (int i = 0; i < HEAD_PARTS.size(); i++) {
            for (int v = 0; v < views; v++) {
                int ox = (i % cols) * cw, oy = ((i / cols) * views + v) * ch;
                gfx.setColor(new java.awt.Color(0x1B2A30));
                gfx.drawString(HEAD_PARTS.get(i) + "  \u00b7  " + viewNames[v], ox + 8, oy + 20);
                gfx.setColor(new java.awt.Color(0x0B1316));
                gfx.drawRect(ox, oy, cw - 1, ch - 1);
            }
        }
        gfx.dispose();
        ImageIO.write(bi, "png", new File(out));
    }

    /**
     * Animation frames of the head and weapon parts, one PNG per frame in the folder {@code dir}: an attack swing,
     * then the part's own idle clip (found on its timer), or a walk for parts without one.
     */
    static void partsFrames(String dir, ArtLookup art) throws IOException {
        new File(dir).mkdirs();
        Paint[] palettes = {Paint.DEFAULT, new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes"), new Paint(0x3B3550, 0x9E7BC9, 0x5CE1CF, "spots")};
        int cw = 300, ch = 250, cols = 5, rows = 3, frames = 50;
        double fps = 12.5, swing = 1.0;
        Genome[] gs = new Genome[HEAD_PARTS.size()];
        CreatureLook[] looks = new CreatureLook[gs.length];
        double[] idleAt = new double[gs.length];
        for (int i = 0; i < gs.length; i++) {
            String id = HEAD_PARTS.get(i);
            gs[i] = withPart(id, palettes[i % 3]);
            looks[i] = CreatureLook.build(gs[i], PARTS, new CreatureRig(gs[i], PARTS), art);
            long seed = gs[i].id().getMostSignificantBits() ^ gs[i].id().getLeastSignificantBits();
            PartArt a = art.get("primordia:" + id).orElseThrow();
            idleAt[i] = -1;
            String clip = a.anim().has("idle") ? "idle" : a.anim().has("flare") ? "flare" : null;
            if (clip != null) {
                long s = clip.equals("idle") ? seed ^ a.partId().hashCode() : seed ^ (a.partId().hashCode() * 31L);
                for (double t = 0; t < 60; t += 0.01) {
                    if (Quirks.burst(s, t, clip.equals("idle") ? 5 : 9, clip.equals("idle") ? 7 : 9, a.anim().clip(clip).length()) >= 0) {
                        idleAt[i] = t - 0.2;
                        break;
                    }
                }
            }
        }
        for (int f = 0; f < frames; f++) {
            double t = f / fps;
            LookPreview r = new LookPreview(cw * cols, ch * rows);
            for (int i = 0; i < gs.length; i++) {
                int ox = (i % cols) * cw, oy = (i / cols) * ch;
                Cam c = Cam.orbit(new Vec3(0, 0.68, 0.45), 150, 16, 4.0, ox, oy, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                double attack = t < swing ? t / swing : 0;
                CreatureRig.Motion m;
                if (t < swing) m = new CreatureRig.Motion(0, 1.0 + t, 0, 0);
                else if (idleAt[i] >= 0) m = new CreatureRig.Motion(0, idleAt[i] + (t - swing), 0, 0);
                else m = new CreatureRig.Motion(((t - swing) * 1.6) % 1.0, 1.0 + t, 0, 1);
                r.creature(c, gs[i], looks[i], m, attack, FaceInput.NONE);
            }
            BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
            bi.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
            java.awt.Graphics2D gfx = bi.createGraphics();
            gfx.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 15));
            for (int i = 0; i < gs.length; i++) {
                int ox = (i % cols) * cw, oy = (i / cols) * ch;
                gfx.setColor(new java.awt.Color(0x1B2A30));
                String phase = t < swing ? "attack" : idleAt[i] >= 0 ? "idle" : "walk";
                gfx.drawString(HEAD_PARTS.get(i) + "  \u00b7  " + phase, ox + 8, oy + 20);
                gfx.setColor(new java.awt.Color(0x0B1316));
                gfx.drawRect(ox, oy, cw - 1, ch - 1);
            }
            gfx.dispose();
            ImageIO.write(bi, "png", new File(dir, String.format("f%03d.png", f)));
        }
    }

    static PartPlacement p(String id, double seg, double angle, boolean mirror) {
        return new PartPlacement("primordia:" + id, seg, angle, Vec3.ZERO, 1.0, mirror);
    }

    // ------------------------------------------------------------------------------------------ raster

    final int w, h;
    final int[] rgb;
    final float[] depth;

    LookPreview(int w, int h) {
        this.w = w;
        this.h = h;
        rgb = new int[w * h];
        depth = new float[w * h];
    }

    /** Camera: looks at {@code target} from yaw/pitch (degrees) at distance, field of view 30 degrees. */
    record Cam(Vec3 eye, Vec3 right, Vec3 up, Vec3 fwd, double focal, int ox, int oy, int vw, int vh) {
        static Cam orbit(Vec3 target, double yawDeg, double pitchDeg, double dist, int ox, int oy, int vw, int vh) {
            double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
            Vec3 dir = new Vec3(Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)); // view direction
            Vec3 eye = target.sub(dir.scale(dist));
            Vec3 right = dir.cross(Vec3.UP).normalize();
            Vec3 up = right.cross(dir).normalize();
            return new Cam(eye, right, up, dir, vh / 2.0 / Math.tan(Math.toRadians(15)), ox, oy, vw, vh);
        }

        double[] project(Vec3 p) {
            Vec3 d = p.sub(eye);
            double z = d.dot(fwd);
            return new double[]{ox + vw / 2.0 + d.dot(right) * focal / z, oy + vh / 2.0 - d.dot(up) * focal / z, z};
        }
    }

    void clear(int top, int bottom, Cam c) {
        for (int y = c.oy; y < c.oy + c.vh; y++) {
            double t = (double) (y - c.oy) / c.vh;
            int col = lerp(top, bottom, t);
            for (int x = c.ox; x < c.ox + c.vw; x++) {
                rgb[y * w + x] = col;
                depth[y * w + x] = Float.MAX_VALUE;
            }
        }
    }

    static int lerp(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    static final Vec3 L0 = new Vec3(0.2, 1, -0.7).normalize(), L1 = new Vec3(-0.2, 1, 0.7).normalize();

    static double light(Vec3 n) {
        return Math.min(1, 0.4 + 0.6 * (Math.max(0, n.dot(L0)) + Math.max(0, n.dot(L1))));
    }

    /** Draws a textured or flat quad (corners in order a b c d). */
    void quad(Cam c, Vec3[] pts, float[][] uv, Img tex, int flat, double shade, boolean additive) {
        tri(c, pts[0], pts[1], pts[2], uv == null ? null : new float[][]{uv[0], uv[1], uv[2]}, tex, flat, shade, additive);
        tri(c, pts[0], pts[2], pts[3], uv == null ? null : new float[][]{uv[0], uv[2], uv[3]}, tex, flat, shade, additive);
    }

    void tri(Cam c, Vec3 a, Vec3 b, Vec3 d, float[][] uv, Img tex, int flat, double shade, boolean additive) {
        double[] p0 = c.project(a), p1 = c.project(b), p2 = c.project(d);
        if (p0[2] < 0.05 || p1[2] < 0.05 || p2[2] < 0.05) return;
        int minX = (int) Math.max(c.ox, Math.floor(Math.min(p0[0], Math.min(p1[0], p2[0]))));
        int maxX = (int) Math.min(c.ox + c.vw - 1, Math.ceil(Math.max(p0[0], Math.max(p1[0], p2[0]))));
        int minY = (int) Math.max(c.oy, Math.floor(Math.min(p0[1], Math.min(p1[1], p2[1]))));
        int maxY = (int) Math.min(c.oy + c.vh - 1, Math.ceil(Math.max(p0[1], Math.max(p1[1], p2[1]))));
        double area = (p1[0] - p0[0]) * (p2[1] - p0[1]) - (p2[0] - p0[0]) * (p1[1] - p0[1]);
        if (Math.abs(area) < 1e-9) return;
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                double px = x + 0.5, py = y + 0.5;
                double w0 = ((p1[0] - px) * (p2[1] - py) - (p2[0] - px) * (p1[1] - py)) / area;
                double w1 = ((p2[0] - px) * (p0[1] - py) - (p0[0] - px) * (p2[1] - py)) / area;
                double w2 = 1 - w0 - w1;
                if (w0 < -1e-6 || w1 < -1e-6 || w2 < -1e-6) continue;
                double iz = w0 / p0[2] + w1 / p1[2] + w2 / p2[2];
                double z = 1 / iz;
                int i = y * w + x;
                if (z >= depth[i] - (additive ? -1e-4 : 0)) {
                    if (!additive) continue;
                    if (z > depth[i] + 1e-3) continue;
                }
                int col;
                if (tex != null) {
                    double u = (w0 * uv[0][0] / p0[2] + w1 * uv[1][0] / p1[2] + w2 * uv[2][0] / p2[2]) * z;
                    double v = (w0 * uv[0][1] / p0[2] + w1 * uv[1][1] / p1[2] + w2 * uv[2][1] / p2[2]) * z;
                    int tx = Math.max(0, Math.min(tex.w() - 1, (int) Math.floor(u)));
                    int ty = Math.max(0, Math.min(tex.h() - 1, (int) Math.floor(v)));
                    col = tex.get(tx, ty);
                    if (additive) {
                        if ((col & 0xFFFFFF) == 0) continue;
                        rgb[i] = add(rgb[i], col);
                        continue;
                    }
                    if (Img.alpha(col) < 128) continue;
                } else col = flat;
                rgb[i] = scale(col, shade);
                depth[i] = (float) z;
            }
        }
    }

    static int scale(int c, double s) {
        int r = (int) Math.min(255, ((c >> 16) & 255) * s), g = (int) Math.min(255, ((c >> 8) & 255) * s), b = (int) Math.min(255, (c & 255) * s);
        return (r << 16) | (g << 8) | b;
    }

    static int add(int a, int b) {
        int r = Math.min(255, ((a >> 16) & 255) + ((b >> 16) & 255)), g = Math.min(255, ((a >> 8) & 255) + ((b >> 8) & 255)),
                bl = Math.min(255, (a & 255) + (b & 255));
        return (r << 16) | (g << 8) | bl;
    }

    void box(Cam c, OrientedBox b, Img atlas, int flat, boolean additive) {
        for (int f = 0; f < 6; f++) {
            if (b.skin() != null && b.skin().bare(f)) continue;
            int[] idx = OrientedBox.FACES.get(f);
            Vec3 n = b.faceNormal(f);
            Vec3[] pts = new Vec3[4];
            float[][] uv = b.skin() == null ? null : new float[4][];
            for (int k = 0; k < 4; k++) {
                int ci = idx[k];
                pts[k] = b.corner(ci);
                if (uv != null) uv[k] = b.skin().corner(f, (ci & 1) != 0 ? 1 : -1, (ci & 2) != 0 ? 1 : -1, (ci & 4) != 0 ? 1 : -1);
            }
            quad(c, pts, uv, b.skin() == null ? null : atlas, flat, light(n), additive);
        }
    }

    void ground(Cam c) {
        // Grass blocks: 1-block checker in two greens, with a 1 px darker grid every 16 px.
        for (int gx = -3; gx < 3; gx++) {
            for (int gz = -3; gz < 3; gz++) {
                int col = ((gx + gz) & 1) == 0 ? 0x6FA048 : 0x679843;
                Vec3[] pts = {new Vec3(gx, 0, gz), new Vec3(gx + 1, 0, gz), new Vec3(gx + 1, 0, gz + 1), new Vec3(gx, 0, gz + 1)};
                quad(c, pts, null, null, col, 1.0, false);
            }
        }
    }

    void creature(Cam c, Genome g, CreatureLook look, CreatureRig.Motion m, double attack, FaceInput face) {
        creature(c, g, PARTS, look, m, attack, face);
    }

    void creature(Cam c, Genome g, PartLookup parts, CreatureLook look, CreatureRig.Motion m, double attack, FaceInput face) {
        CreatureRig rig = new CreatureRig(g, parts);
        CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT, look == null ? 0 : look.lift());
        List<OrientedBox> boxes = look == null ? BodyMesher.build(g, parts, rig, pose, m, attack)
                : BodyMesher.build(g, parts, rig, pose, m, attack, look, face);
        // Soft shadow blob.
        for (int i = 0; i < 24; i++) {
            double a0 = 2 * Math.PI * i / 24, a1 = 2 * Math.PI * (i + 1) / 24;
            Vec3[] pts = {new Vec3(0, 0.001, 0), new Vec3(0.55 * Math.sin(a0), 0.001, 0.7 * Math.cos(a0)),
                    new Vec3(0.55 * Math.sin(a1), 0.001, 0.7 * Math.cos(a1)), new Vec3(0, 0.001, 0)};
            tri(c, pts[0], pts[1], pts[2], null, null, 0x557A38, 1.0, false);
        }
        for (OrientedBox b : boxes) {
            int flat = 0;
            if (b.skin() == null) {
                int rgbv = switch (b.paint()) {
                    case BASE -> g.paint().base();
                    case ACCENT -> g.paint().accent();
                    case DETAIL -> g.paint().detail();
                    case WHITE -> 0xF2EFE6;
                };
                flat = rgbv;
            }
            box(c, b, look == null ? null : look.atlas(), flat, false);
        }
        if (look != null && look.glows()) for (OrientedBox b : boxes) if (b.skin() != null && b.skin().glow()) box(c, b, look.glow(), 0, true);
    }

    void save(String path) throws IOException {
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        bi.setRGB(0, 0, w, h, rgb, 0, w);
        ImageIO.write(bi, "png", new File(path));
    }

    void label(String text, int x, int y) {
        // Tiny 3x5 caps font is overkill; leave labels to the caller's image tools.
    }

    /** An apex by its design's file name, from the front, the side, behind and above. */
    private static void apexSheet(String out, String design, ArtLookup art) throws IOException {
        var data = java.nio.file.Path.of("src/main/resources/data/primordia");
        PartLookup parts = id -> {
            var file = data.resolve("parts/" + id.substring(id.indexOf(':') + 1) + ".json");
            if (!java.nio.file.Files.exists(file)) return java.util.Optional.empty();
            try {
                var j = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject();
                return java.util.Optional.of(new PartDefinition(id, PartSlot.valueOf(j.get("slot").getAsString().toUpperCase(java.util.Locale.ROOT)), 1, 1, Stats.ZERO, java.util.Set.of(),
                        j.has("reach") ? j.get("reach").getAsDouble() : 0.3, Diet.NONE, dev.primordia.core.progress.UnlockRule.NONE));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
        Genome g = dev.primordia.core.wild.ApexDesign.read(com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(data.resolve("apex/" + design + ".json"))).getAsJsonObject(),
                new java.util.UUID(1, 1), parts);
        CreatureLook look = CreatureLook.build(g, parts, new CreatureRig(g, parts), art);
        int cw = 640, ch = 480;
        LookPreview r = new LookPreview(cw * 2, ch * 2);
        double[][] views = {{150, 12}, {90, 4}, {30, 18}, {180, 6}};
        for (int i = 0; i < 4; i++) {
            Cam c = Cam.orbit(new Vec3(0, 0.6, 0), views[i][0], views[i][1], Double.parseDouble(System.getProperty("far", "7")), i % 2 * cw, i / 2 * ch, cw, ch);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            r.ground(c);
            r.creature(c, g, look, new CreatureRig.Motion(0, 1, 0, 0), 0, new FaceInput(i == 3 ? 0.6 : 0, 0, 0, false, false));
        }
        r.save(out);
    }

    public static void main(String[] args) throws IOException {
        String out = args.length > 0 ? args[0] : "preview.png";
        String mode = args.length > 1 ? args[1] : "sheet";
        ArtLookup art = classpathArt();
        if (mode.equals("parts")) {
            partsSheet(out, art);
            return;
        }
        if (mode.equals("partsAnim")) {
            partsFrames(out, art);
            return;
        }
        Paint[] palettes = {Paint.DEFAULT, new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes"), new Paint(0x3B3550, 0x9E7BC9, 0x5CE1CF, "spots")};
        if (mode.startsWith("apex:")) {
            apexSheet(out, mode.substring(5), classpathArt(List.of(new File("src/main/resources/assets/primordia/parts").list())));
            return;
        }
        if (mode.equals("sheet") || mode.equals("grazer")) {
            int cw = 420, ch = 360;
            LookPreview r = new LookPreview(cw * 3, ch * 3);
            double[][] views = {{150, 18}, {90, 8}, {200, 22}};
            for (int row = 0; row < 3; row++) {
                Genome g = mode.equals("grazer") ? grazer(palettes[row]) : starter(palettes[row]);
                CreatureLook look = CreatureLook.build(g, PARTS, new CreatureRig(g, PARTS), art);
                for (int col = 0; col < 3; col++) {
                    Cam c = Cam.orbit(new Vec3(0, 0.45, 0.05), views[col][0], views[col][1], 3.6, col * cw, row * ch, cw, ch);
                    r.clear(0x9CC7F0, 0xD7E8F7, c);
                    r.ground(c);
                    double phase = col == 1 ? 0.25 : 0;
                    r.creature(c, g, look, new CreatureRig.Motion(phase, 1.0 + col, 0, col == 1 ? 1 : 0), 0, new FaceInput(col == 2 ? 0.4 : 0, 0, 0, false, false));
                }
            }
            r.save(out);
        } else {
            boolean after = mode.equals("after");
            LookPreview r = new LookPreview(900, 600);
            Genome g = starter("stripes".equals(System.getProperty("palette")) ? new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes") : Paint.DEFAULT);
            CreatureLook look = after ? CreatureLook.build(g, PARTS, new CreatureRig(g, PARTS), art) : null;
            boolean close = System.getProperty("close") != null;
            Cam c = close ? Cam.orbit(new Vec3(0, 0.45, 0.15), 145, 22, 3.3, 0, 0, 900, 600)
                    : Cam.orbit(new Vec3(0, 0.4, 0.15), 140, 14, 4.2, 0, 0, 900, 600);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            r.ground(c);
            r.creature(c, g, look, new CreatureRig.Motion(0, 1, 0, 0), 0, FaceInput.NONE);
            r.save(out);
        }
    }
}
