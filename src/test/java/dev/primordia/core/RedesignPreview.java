package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.GeoModel;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.PartAnim;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Review renders for the part redesign (tools/art/redesign/make_redesign.py): contact sheets of every redesigned
 * part on a plain body, and three sample creatures built from them. The parts are read from a folder on disk
 * (the generator's output), not from the mod's resources, so nothing in the game changes.
 *
 * <p>Usage: java -cp ... dev.primordia.core.RedesignPreview partsDir outDir
 */
public final class RedesignPreview {
    record Entry(String id, PartSlot slot, double reach, Diet diet, String category, double seg, double angle, boolean mirror,
                 String view, int cubes, double roll) {}

    static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();
    static PartLookup parts;
    static ArtLookup art;

    static PartSlot slot(String s) {
        return switch (s) {
            case "MOUTH" -> PartSlot.MOUTH;
            case "EYES" -> PartSlot.EYES;
            case "LEG" -> PartSlot.LEG;
            case "ARM" -> PartSlot.ARM;
            case "WING" -> PartSlot.WING;
            case "FIN" -> PartSlot.FIN;
            case "BODY" -> PartSlot.BODY;
            default -> PartSlot.DETAIL;
        };
    }

    static Img png(Path p) throws IOException {
        if (!Files.exists(p)) return null;
        BufferedImage bi = ImageIO.read(p.toFile());
        Img img = new Img(bi.getWidth(), bi.getHeight());
        for (int y = 0; y < bi.getHeight(); y++) for (int x = 0; x < bi.getWidth(); x++) img.set(x, y, bi.getRGB(x, y));
        return img;
    }

    static void load(Path dir, Path existing) throws IOException {
        Map<String, PartDefinition> defs = new HashMap<>();
        Map<String, PartArt> arts = new HashMap<>();
        for (String line : Files.readAllLines(Files.exists(dir.resolve("manifest.tsv")) ? dir.resolve("manifest.tsv") : Path.of("build/redesign/manifest.tsv"))) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] f = line.split("\t");
            Entry e = new Entry(f[0], slot(f[1]), Double.parseDouble(f[2]), Diet.valueOf(f[3]), f[4], Double.parseDouble(f[5]),
                    Double.parseDouble(f[6]), f[7].equals("1"), f[8], Integer.parseInt(f[9]), f.length > 10 ? Double.parseDouble(f[10]) : 0);
            ENTRIES.put(e.id, e);
        }
        // The eyes are not redrawn: they come from the mod's own art.
        for (String id : List.of("eyes_basic", "eyes_compound", "eyes_glow", "eyes_stalk"))
            ENTRIES.put(id, new Entry(id, PartSlot.EYES, id.equals("eyes_stalk") ? 0.25 : 0.12, Diet.NONE, "old-eyes", 0.95, 30, true, "head", 0, 0));
        for (Entry e : ENTRIES.values()) {
            String id = "primordia:" + e.id;
            defs.put(id, new PartDefinition(id, e.slot, 6, 40, new Stats(0, 0, 0, 0, 0, 0), Set.of(), e.reach, e.diet, null));
            Path base = Files.exists(dir.resolve(e.id)) ? dir.resolve(e.id) : existing.resolve(e.id);
            GeoModel model = GeoModel.parse(Files.readString(base.resolve("geo.json")));
            PartAnim clips = Files.exists(base.resolve("anim.json")) ? PartAnim.parse(Files.readString(base.resolve("anim.json"))) : PartAnim.NONE;
            arts.put(id, new PartArt(id, model, png(base.resolve("texture.png")), png(base.resolve("mask.png")), png(base.resolve("glow.png")), clips));
        }
        parts = PartLookup.of(defs);
        art = ArtLookup.of(arts);
    }

    static PartPlacement p(String id, double seg, double angle, boolean mirror) {
        return new PartPlacement("primordia:" + id, seg, angle, Vec3.ZERO, 1.0, mirror);
    }

    static PartPlacement p(String id, double seg, double angle, boolean mirror, double scale, PartShape shape) {
        return new PartPlacement("primordia:" + id, seg, angle, Vec3.ZERO, scale, mirror, shape);
    }

    static PartShape shape(double length, double width, double bend, double pitch, double yaw, double roll) {
        return new PartShape(length, width, bend, pitch, yaw, roll);
    }

    /** Draws a creature and returns how many boxes it took. */
    static int draw(LookPreview r, LookPreview.Cam c, Genome g, CreatureRig.Motion m, double attack, double shadow) {
        CreatureRig rig = new CreatureRig(g, parts);
        CreatureLook look = CreatureLook.build(g, parts, rig, art);
        CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT);
        List<OrientedBox> boxes = BodyMesher.build(g, parts, rig, pose, m, attack, look, FaceInput.NONE);
        for (int i = 0; i < 24; i++) {
            double a0 = 2 * Math.PI * i / 24, a1 = 2 * Math.PI * (i + 1) / 24;
            r.tri(c, new Vec3(0, 0.001, 0), new Vec3(0.6 * shadow * Math.sin(a0), 0.001, shadow * Math.cos(a0)),
                    new Vec3(0.6 * shadow * Math.sin(a1), 0.001, shadow * Math.cos(a1)), null, null, 0x557A38, 1.0, false);
        }
        for (OrientedBox b : boxes) {
            int flat = 0;
            if (b.skin() == null) flat = switch (b.paint()) {
                case BASE -> g.paint().base();
                case ACCENT -> g.paint().accent();
                case DETAIL -> g.paint().detail();
                case WHITE -> 0xF2EFE6;
            };
            r.box(c, b, look.atlas(), flat, false);
        }
        if (look.glows()) for (OrientedBox b : boxes) if (b.skin() != null && b.skin().glow()) r.box(c, b, look.glow(), 0, true);
        return boxes.size();
    }

    static void bigGround(LookPreview r, LookPreview.Cam c) {
        for (int gx = -6; gx < 6; gx++) for (int gz = -6; gz < 6; gz++) {
            int col = ((gx + gz) & 1) == 0 ? 0x6FA048 : 0x679843;
            r.quad(c, new Vec3[]{new Vec3(gx, 0, gz), new Vec3(gx + 1, 0, gz), new Vec3(gx + 1, 0, gz + 1), new Vec3(gx, 0, gz + 1)},
                    null, null, col, 1.0, false);
        }
    }

    // ------------------------------------------------------------------------------------------ part sheets

    static final Paint[] PALETTES = {new Paint(0x4C5862, 0x9A8C74, 0x2B3138, "solid"), new Paint(0x5E4937, 0xB59C76, 0x7A3324, "solid"),
            new Paint(0x4F5B3E, 0xA89F72, 0x27311F, "solid")};

    /** A plain body wearing one part: lean, four runner legs, a basic muzzle and eyes. */
    static Genome mannequin(Entry e, Paint paint) {
        List<PartPlacement> list = new ArrayList<>();
        boolean leg = e.slot.is(PartSlot.LEG), mouth = e.slot.is(PartSlot.MOUTH);
        String legId = leg ? e.id : "leg_fast";
        list.add(p(legId, 0.26, 90, true));
        list.add(p(legId, 0.66, 90, true));
        list.add(p(mouth ? e.id : "mouth_basic", 1.0, 0, false));
        boolean eyes = e.slot.is(PartSlot.EYES);
        list.add(eyes ? p(e.id, e.seg, e.angle, e.mirror) : p("eyes_basic", 0.95, 20, true, 0.75, shape(1, 1.3, 0, 0, 0, 0)));
        if (!leg && !mouth && !eyes) list.add(p(e.id, e.seg, e.angle, e.mirror, 1, shape(1, 1, 0, 0, 0, e.roll)));
        return new Genome(Genome.CURRENT_FORMAT, new UUID(e.id.hashCode(), 7), e.id, new UUID(3, 4),
                List.of(new SpineSegment(0, 0.12, 8), new SpineSegment(0.28, 0.32, -4), new SpineSegment(0.58, 0.37, 0),
                        new SpineSegment(0.8, 0.24, 34), new SpineSegment(0.92, 0.22, 4), new SpineSegment(1, 0.15, 0)), 1.9, list, paint, 1, 0);
    }

    static LookPreview.Cam cam(String view, int ox, int oy, int cw, int ch) {
        return switch (view) {
            case "mouth" -> LookPreview.Cam.orbit(new Vec3(0, 1.25, 1.2), 135, 10, 3.4, ox, oy, cw, ch);
            case "head" -> LookPreview.Cam.orbit(new Vec3(0, 1.55, 0.95), 135, 10, 3.9, ox, oy, cw, ch);
            case "nmouth" -> LookPreview.Cam.orbit(new Vec3(0, 0.66, 1.3), 135, 10, 3.2, ox, oy, cw, ch);
            case "nthroat" -> LookPreview.Cam.orbit(new Vec3(0, 0.62, 1.05), 104, 1, 2.7, ox, oy, cw, ch);
            case "display" -> LookPreview.Cam.orbit(new Vec3(0, 1.35, 0.1), 118, 14, 5.6, ox, oy, cw, ch);
            case "nleg" -> LookPreview.Cam.orbit(new Vec3(0, 0.4, 0.15), 122, 9, 3.5, ox, oy, cw, ch);
            case "side" -> LookPreview.Cam.orbit(new Vec3(0, 0.75, 0.0), 108, 8, 6.0, ox, oy, cw, ch);
            case "rear" -> LookPreview.Cam.orbit(new Vec3(0, 1.35, -1.5), 48, 26, 4.6, ox, oy, cw, ch);
            case "top" -> LookPreview.Cam.orbit(new Vec3(0, 1.1, 0.0), 150, 42, 8.2, ox, oy, cw, ch);
            default -> LookPreview.Cam.orbit(new Vec3(0, 1.0, -0.05), 122, 24, 4.6, ox, oy, cw, ch);
        };
    }

    static void sheet(String category, String title, File out) throws IOException {
        List<Entry> list = ENTRIES.values().stream().filter(e -> e.category.equals(category)).toList();
        if (list.isEmpty()) return; // the manifest covers only the generators run since it was last written
        int cw = 360, ch = 300, cols = Math.min(Integer.getInteger("primordia.cols", 4), list.size()), rows = (list.size() + cols - 1) / cols, top = 46;
        LookPreview r = new LookPreview(cw * cols, ch * rows);
        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            Genome g = mannequin(e, PALETTES[i % PALETTES.length]);
            LookPreview.Cam c = cam(e.view, (i % cols) * cw, (i / cols) * ch, cw, ch);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            bigGround(r, c);
            boolean spread = e.slot.is(PartSlot.WING);
            CreatureRig.Motion m = spread ? new CreatureRig.Motion(0, 1.0, 0, 0, 1, 1, 0, 0, 0, 1) : new CreatureRig.Motion(0, 1.0, 0, 0);
            draw(r, c, g, m, 0, 0.8);
        }
        BufferedImage bi = new BufferedImage(r.w, r.h + top, BufferedImage.TYPE_INT_RGB);
        var gfx = bi.createGraphics();
        gfx.setColor(new java.awt.Color(0x14212B));
        gfx.fillRect(0, 0, r.w, top);
        gfx.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 22));
        gfx.setColor(java.awt.Color.WHITE);
        gfx.drawString(title, 14, 31);
        BufferedImage body = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        body.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        gfx.drawImage(body, 0, top, null);
        gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 15));
        for (int i = 0; i < cols * rows; i++) {
            int ox = (i % cols) * cw, oy = (i / cols) * ch + top;
            if (i >= list.size()) {
                gfx.setColor(new java.awt.Color(0x14212B));
                gfx.fillRect(ox, oy, cw, ch);
                continue;
            }
            Entry e = list.get(i);
            int n = e.cubes * (e.mirror || e.slot.is(PartSlot.LEG) ? 2 : 1);
            gfx.setColor(new java.awt.Color(0x10202A));
            gfx.drawString(e.id.replace('_', ' '), ox + 9, oy + 21);
            gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 13));
            gfx.drawString(e.cubes + " pieces" + (n != e.cubes ? " each, " + n + " a pair" : ""), ox + 9, oy + 38);
            gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 15));
            gfx.setColor(new java.awt.Color(0x0B1316));
            gfx.drawRect(ox, oy, cw - 1, ch - 1);
        }
        gfx.dispose();
        ImageIO.write(bi, "png", out);
    }

    // ------------------------------------------------------------------------------------------ sample creatures

    record Sample(String file, String name, String blurb, Genome genome, double dist, double height, boolean flies, dev.primordia.core.genome.BodyBuild build) {}

    static Genome genome(String name, double length, List<SpineSegment> spine, Paint paint, List<PartPlacement> list) {
        return new Genome(Genome.CURRENT_FORMAT, new UUID(name.hashCode(), 11), name, new UUID(3, 4), spine, length, list, paint, 1, 0);
    }

    static List<Sample> samples() {
        List<Sample> out = new ArrayList<>();
        // 1. Lean and long: a tucked waist under a deep keel, a long neck, a long flat cowled head with slit eyes.
        out.add(new Sample("sample-1-night-glider", "Night glider", "lean flying hunter",
                genome("Night glider", 2.3, List.of(new SpineSegment(0, 0.09, 8), new SpineSegment(0.25, 0.2, -4), new SpineSegment(0.55, 0.31, 0),
                                new SpineSegment(0.78, 0.17, 40), new SpineSegment(0.9, 0.2, 6), new SpineSegment(1, 0.1, -6)),
                        new Paint(0x2A2E38, 0x475674, 0x7FC8A9, "solid"), List.of(
                                p("leg_fast", 0.27, 90, true, 1, shape(1.1, 1, 0, 0, 0, 0)), p("leg_fast", 0.63, 90, true, 1, shape(1.1, 1, 0, 0, 0, 0)),
                                p("mouth_fangs", 1.0, 0, false),
                                p("eyes_slit", 0.95, 15, true),
                                p("head_cowl", 0.93, 0, false),
                                p("ear_plates", 0.86, 42, true),
                                p("cheek_spines", 0.88, 100, true),
                                p("torso_keel", 0.62, 180, false),
                                p("wing_membrane", 0.6, 38, true, 1.25, PartShape.DEFAULT),
                                p("spikes_back", 0.5, 0, false),
                                p("spikes_back", 0.24, 0, false, 0.75, PartShape.DEFAULT),
                                p("shoulder_spurs", 0.66, 62, true),
                                p("tail_fins", 0.0, 0, false))), 7.4, 1.05, true, new dev.primordia.core.genome.BodyBuild(0.72, 1.25, 0.8)));
        // 2. Massive and short: a barrel body under a shell and a shoulder hump, a huge wide head with jowls and small eyes.
        out.add(new Sample("sample-2-ridgeback", "Ridgeback", "armoured horned grazer",
                genome("Ridgeback", 2.0, List.of(new SpineSegment(0, 0.2, -4), new SpineSegment(0.28, 0.5, -4), new SpineSegment(0.58, 0.6, 0),
                                new SpineSegment(0.8, 0.4, 6), new SpineSegment(0.92, 0.36, -10), new SpineSegment(1, 0.36, -14)),
                        new Paint(0x6B5B45, 0xC2B089, 0x7A3324, "solid"), List.of(
                                p("leg_armored", 0.26, 90, true), p("leg_armored", 0.66, 90, true),
                                p("mouth_beak", 1.0, 0, false, 1.25, PartShape.DEFAULT),
                                p("eyes_basic", 0.92, 40, true),
                                p("brow_ridges", 0.97, 0, false, 1, shape(1, 1.5, 0, 0, 0, 0)),
                                p("head_jowls", 0.9, 115, true, 1.25, PartShape.DEFAULT),
                                p("horns_ram", 0.87, 80, true, 1.25, shape(1, 1, 0, 0, 0, ENTRIES.get("horns_ram").roll)),
                                p("horn_single", 0.93, 0, false),
                                p("detail_frill", 0.84, 0, false, 1.25, PartShape.DEFAULT),
                                p("torso_hump", 0.66, 0, false, 1.25, PartShape.DEFAULT),
                                p("torso_shell", 0.4, 0, false, 1.25, PartShape.DEFAULT),
                                p("torso_belly", 0.45, 180, false, 1.25, PartShape.DEFAULT),
                                p("shoulder_spurs", 0.68, 75, true),
                                p("detail_tail_club", 0.0, 0, false, 1.25, PartShape.DEFAULT))), 7.4, 1.05, false, new dev.primordia.core.genome.BodyBuild(1.3, 1.0, 1.1)));
        // 3. Low behind, upright in front: a ringed hindbody on six legs, a reared chest with scythe arms, a small swept head.
        out.add(new Sample("sample-3-scythe-stalker", "Scythe stalker", "six-legged ambusher",
                genome("Scythe stalker", 2.4, List.of(new SpineSegment(0, 0.08, 6), new SpineSegment(0.2, 0.25, 0), new SpineSegment(0.42, 0.28, 0),
                                new SpineSegment(0.6, 0.23, 20), new SpineSegment(0.74, 0.2, 60), new SpineSegment(0.88, 0.15, 52),
                                new SpineSegment(0.95, 0.17, 0), new SpineSegment(1, 0.1, -12)),
                        new Paint(0x4A2F3A, 0xC08A52, 0x1F1A22, "stripes"), List.of(
                                p("leg_insect", 0.16, 90, true), p("leg_insect", 0.34, 90, true), p("leg_insect", 0.52, 90, true),
                                p("arm_scythe", 0.74, 105, true, 1.2, PartShape.DEFAULT),
                                p("mouth_mandibles", 1.0, 0, false),
                                p("eyes_cluster", 0.95, 5, true),
                                p("head_casque", 0.93, 0, false),
                                p("antennae", 0.95, 40, true),
                                p("cheek_spines", 0.88, 100, true),
                                p("torso_segments", 0.3, 0, false),
                                p("detail_quills", 0.62, 0, false, 1.25, PartShape.DEFAULT),
                                p("tail_blade", 0.0, 0, false))), 7.4, 1.1, false, new dev.primordia.core.genome.BodyBuild(0.6, 1.0, 0.8)));
        return out;
    }

    static void sample(Sample s, File out) throws IOException {
        int cw = 760, ch = 560, top = 60;
        LookPreview r = new LookPreview(cw * 3, ch);
        Vec3 target = new Vec3(0, s.height, 0.0);
        LookPreview.Cam[] cams = {LookPreview.Cam.orbit(target, 145, 15, s.dist, 0, 0, cw, ch),
                LookPreview.Cam.orbit(target, 92, 6, s.dist, cw, 0, cw, ch),
                s.flies ? LookPreview.Cam.orbit(target.add(new Vec3(0, 0.15, 0)), 150, 26, s.dist * 1.25, 2 * cw, 0, cw, ch)
                        : LookPreview.Cam.orbit(target, 35, 18, s.dist, 2 * cw, 0, cw, ch)};
        CreatureRig.Motion[] motions = {new CreatureRig.Motion(0, 1.0, 0, 0), new CreatureRig.Motion(0.2, 2.0, 0, 1),
                s.flies ? new CreatureRig.Motion(0, 1.07, 0, 0, 1, 1, 0, 0, 0, 1) : new CreatureRig.Motion(0, 3.0, 0, 0)};
        String[] views = {"standing", "walking, from the side", s.flies ? "wings spread" : "from behind"};
        int boxes = 0;
        Genome built = s.genome.withBuild(s.build);
        for (int i = 0; i < 3; i++) {
            r.clear(0x9CC7F0, 0xD7E8F7, cams[i]);
            bigGround(r, cams[i]);
            boxes = Math.max(boxes, draw(r, cams[i], built, motions[i], 0, 1.0));
        }
        int placed = s.genome.parts().size();
        BufferedImage bi = new BufferedImage(r.w, r.h + top, BufferedImage.TYPE_INT_RGB);
        var gfx = bi.createGraphics();
        gfx.setColor(new java.awt.Color(0x14212B));
        gfx.fillRect(0, 0, r.w, top);
        BufferedImage body = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        body.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        gfx.drawImage(body, 0, top, null);
        gfx.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 26));
        gfx.setColor(java.awt.Color.WHITE);
        gfx.drawString(s.name + "  ·  " + s.blurb, 16, 38);
        gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 18));
        String info = boxes + " model pieces  ·  " + placed + " placed parts";
        gfx.drawString(info, r.w - 16 - gfx.getFontMetrics().stringWidth(info), 37);
        gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 16));
        gfx.setColor(new java.awt.Color(0x10202A));
        for (int i = 0; i < 3; i++) gfx.drawString(views[i], i * cw + 12, top + 24);
        gfx.dispose();
        ImageIO.write(bi, "png", out);
        System.out.println(s.name + ": " + boxes + " boxes, " + placed + " placements");
    }

    public static void main(String[] args) throws IOException {
        Path dir = Path.of(args.length > 0 ? args[0] : "src/main/resources/assets/primordia/parts");
        File out = new File(args.length > 1 ? args[1] : "build/redesign/renders");
        String only = args.length > 2 ? args[2] : "";
        out.mkdirs();
        load(dir, Path.of("src/main/resources/assets/primordia/parts"));
        String[][] sheets = {{"legs", "Legs"}, {"arms", "Arms and wings"}, {"mouths", "Mouths"}, {"head", "Head: horns, ears, crests"},
                {"back", "Back and body"}, {"tail", "Tails and fins"}, {"eyes", "Eyes"}, {"forms", "Head and body forms"},
                {"nether1", "Nether parts: Cinder Hide, Hollow Bones, Slag Plates, Magma Treads (tiers I, II, III)"},
                {"nether2", "Nether parts: Fungal Maw, Warp Gland, Soul Howl, Thermal Sails (tiers I, II, III)"},
                {"hush", "Hush parts"}, {"ring", "Planet parts: Verdance, Loft, Selke, Scald, Brumal"},
                {"ranged", "Ranged parts: Quill back, Acid sac (tiers I, II, III)"},
                {"space_weapons", "Space weapon parts (tiers I, II, III)"},
                {"elements", "Parts for more than one element: gills, lung sac, slime skin, lidded eyes, lure light"}};
        int n = 1;
        for (String[] s : sheets) {
            if (only.isEmpty() || only.contains(s[0])) sheet(s[0], s[1], new File(out, "parts-" + n + "-" + s[0] + ".png"));
            n++;
        }
        if (only.isEmpty() || only.contains("samples")) for (Sample s : samples()) sample(s, new File(out, s.file + ".png"));
    }
}
