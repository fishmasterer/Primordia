package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.progress.Diet;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How one genome looks in the Tidepool style: the fur body kit sized to its spine (pixel sizes fixed per
 * genome), and one texture atlas holding the body painted in body space plus every hand-built part sheet in
 * the genome's colours. Build once per genome and reuse it every frame; {@link #mesh} poses it.
 *
 * <p>Body kit pieces, tail to head: three tail cubes that shrink 2 px each, hips, chest (with a fur coat
 * overlay 0.5 px out), neck and a big head. One cube per mass: roundness comes from the light bands in the
 * texture and the outline, not from extra cubes. The head sits higher than the back so the top line rises and
 * falls; the hips are 1 px lower than the chest.
 */
public final class CreatureLook {
    public static final double PX = 1 / 16.0;

    public enum Kind { TAIL3, TAIL2, TAIL1, HIPS, CHEST, NECK, HEAD }

    /**
     * One body piece. Sizes are whole pixels: w across, h tall, d long. s0..s1 is where it sits on the spine
     * (tail pieces past the spine's end have none). along0 is its back end measured from the tail tip, in px.
     */
    public record Piece(Kind kind, int w, int h, int d, double s0, double s1, int along0,
                        int u, int v, int coatU, int coatV, boolean coat, boolean glow) {}

    /** A placed frame in rig space: x right (or outward), y up, z forward; units are blocks. */
    public record Frame(Vec3 o, Vec3 x, Vec3 y, Vec3 z) {
        /** A point given in model pixels (model north = -Z = this frame's forward). */
        public Vec3 at(double mx, double my, double mz) {
            return o.add(x.scale(mx * PX)).add(y.scale(my * PX)).add(z.scale(-mz * PX));
        }
    }

    /** The posed look: boxes to draw, the head frame, and which placements it drew (the rest use slot shapes). */
    /**
     * How many boxes at the start of every {@link #mesh} are the body kit (spine, head, neck and coats), before
     * the parts. The same for every pose; 0 until the first mesh.
     */
    public int bodyBoxes() {
        return bodyBoxes;
    }

    public record Mesh(List<OrientedBox> boxes, Frame head, double headHalfW, double headHalfH, double headHalfL,
                       Set<Integer> drawnPlacements) {}

    private final Genome genome;
    private int bodyBoxes;
    private final List<Piece> pieces;
    private final Map<String, int[]> sheetAt = new HashMap<>();
    private final Map<String, PartArt> arts = new HashMap<>();
    private final Img atlas, glow;
    private final int pupilRow;
    private final long seed;
    private final int headRaisePx;
    private final boolean anyGlow;

    private CreatureLook(Genome genome, List<Piece> pieces, Img atlas, Img glow, int pupilRow, long seed, int headRaisePx, boolean anyGlow) {
        this.genome = genome;
        this.pieces = pieces;
        this.atlas = atlas;
        this.glow = glow;
        this.pupilRow = pupilRow;
        this.seed = seed;
        this.headRaisePx = headRaisePx;
        this.anyGlow = anyGlow;
    }

    public Img atlas() { return atlas; }

    /** Full-bright layer, premultiplied, same size as the atlas; black where nothing glows. */
    public Img glow() { return glow; }

    public boolean hasGlow() { return anyGlow; }

    public List<Piece> pieces() { return pieces; }

    public Genome genome() { return genome; }

    static int px(double blocks) { return Math.max(2, (int) Math.round(blocks * 16)); }

    // ------------------------------------------------------------------------------------------ building

    public static CreatureLook build(Genome g, PartLookup parts, CreatureRig rig, ArtLookup art) {
        double len = g.spineLength();
        boolean shaggy = g.parts().stream().anyMatch(p -> p.partId().endsWith("body_fur"));

        // Kit sizes, from the rig's radius at a few points. Chest is the reference mass.
        int chestW = px(2 * rig.radiusAt(0.58)), chestH = px(1.8 * rig.radiusAt(0.58));
        int hipsW = Math.max(4, px(2 * rig.radiusAt(0.3)) - 1), hipsH = Math.max(4, px(1.8 * rig.radiusAt(0.3)) - 1);
        int tail1W = Math.max(3, hipsW - 2), tail1H = Math.max(3, hipsH - 2);
        int neckW = Math.max(4, (int) Math.round(chestW * 0.7)), neckH = Math.max(4, (int) Math.round(chestH * 0.7));
        // Big heads read as charming: 0.85 to 0.9 of the chest, never too small to hold a face.
        int headH = Math.max(10, (int) Math.round(chestH * 0.9)), headW = Math.max(10, (int) Math.round(chestW * 0.9));
        int headL = Math.max(px(0.28 * len), (int) Math.round(headH * 0.8));
        int headRaise = (int) Math.round(chestH / 2.0 + 1.5 - headH / 2.0);

        double[][] spans = {{0.00, 0.15}, {0.13, 0.45}, {0.42, 0.74}, {0.70, 0.84}};
        int tailSegL = Math.max(3, px(len * 0.13));
        int hipsL = px(len * (spans[1][1] - spans[1][0])), chestL = px(len * (spans[2][1] - spans[2][0]));
        int neckL = px(len * (spans[3][1] - spans[3][0]));

        record Dim(Kind kind, int w, int h, int d, double s0, double s1, boolean coat) {}
        List<Dim> dims = List.of(
                new Dim(Kind.TAIL3, Math.max(2, tail1W - 4), Math.max(2, tail1H - 4), tailSegL, -1, -1, false),
                new Dim(Kind.TAIL2, Math.max(2, tail1W - 2), Math.max(2, tail1H - 2), tailSegL, -1, -1, false),
                new Dim(Kind.TAIL1, tail1W, tail1H, tailSegL, spans[0][0], spans[0][1], false),
                new Dim(Kind.HIPS, hipsW, hipsH, hipsL, spans[1][0], spans[1][1], shaggy),
                new Dim(Kind.CHEST, chestW, chestH, chestL, spans[2][0], spans[2][1], true),
                new Dim(Kind.NECK, neckW, neckH, neckL, spans[3][0], spans[3][1], false),
                new Dim(Kind.HEAD, headW, headH, headL, 0.84, 1.0, shaggy));

        // Parts with art: one coloured sheet each.
        Map<String, PartArt> used = new LinkedHashMap<>();
        Diet diet = Diet.NONE;
        for (PartPlacement p : g.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null) continue;
            if (def.slot() == PartSlot.MOUTH) diet = diet.combine(def.diet());
            art.get(p.partId()).ifPresent(a -> used.putIfAbsent(p.partId(), a));
        }

        // Pack: body blocks, coats, then part sheets, tallest first on shelves.
        record Item(String key, int w, int h) {}
        List<Item> items = new ArrayList<>();
        for (Dim d : dims) {
            items.add(new Item(d.kind.name(), 2 * d.d + 2 * d.w, d.d + d.h));
            if (d.coat) items.add(new Item(d.kind.name() + "_coat", 2 * d.d + 2 * d.w, d.d + d.h));
        }
        for (var e : used.entrySet()) items.add(new Item("part:" + e.getKey(), e.getValue().texture().w(), e.getValue().texture().h()));
        int width = 128;
        for (Item it : items) while (it.w > width) width *= 2;
        List<Item> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingInt((Item it) -> -it.h));
        Map<String, int[]> at = new HashMap<>();
        int x = 0, y = 0, shelf = 0;
        for (Item it : sorted) {
            if (x + it.w > width) { x = 0; y += shelf; shelf = 0; }
            at.put(it.key, new int[]{x, y});
            x += it.w;
            shelf = Math.max(shelf, it.h);
        }
        int height = 16;
        while (height < y + shelf) height *= 2;

        long seed = g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits();
        // Eye sockets on the head's front face (column 0 at the creature's right), for the face markings.
        List<int[]> eyeRects = new ArrayList<>();
        boolean mouthArt = false;
        for (PartPlacement p : g.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def != null && def.slot() == PartSlot.MOUTH && p.seg() >= 0.8 && used.containsKey(p.partId())) mouthArt = true;
        }
        for (PartPlacement p : g.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null || def.slot() != PartSlot.EYES || p.seg() < 0.8 || !used.containsKey(p.partId())) continue;
            double[] e = eyeCentre(headW, headH, p.angleDeg(), mouthArt);
            double sin = Math.sin(Math.toRadians(p.angleDeg()));
            List<Double> xs = Math.abs(sin) < 0.2 && !p.mirror() ? List.of(0.0) : p.mirror() ? List.of(e[0], -e[0]) : List.of(Math.signum(sin) * e[0]);
            for (double ex : xs) {
                int col = (int) Math.round(headW / 2.0 - ex - 2), row = (int) Math.round(headH / 2.0 - e[1] - 2.5);
                eyeRects.add(new int[]{col, row, 4, 5, ex > 0.01 ? 1 : ex < -0.01 ? -1 : 0});
            }
        }
        Img atlas = new Img(width, height), glow = new Img(width, height);
        int[][] ramps = {Ramp.of(g.paint().base()), Ramp.of(g.paint().accent()), Ramp.of(g.paint().detail())};

        List<Piece> pieces = new ArrayList<>();
        int along = 0;
        String pattern = g.paint().pattern() == null ? "solid" : g.paint().pattern();
        int total = 0;
        for (Dim d : dims) total += d.d;
        boolean anyGlow = false;
        for (Dim d : dims) {
            int[] main = at.get(d.kind.name());
            int[] coat = d.coat ? at.get(d.kind.name() + "_coat") : new int[]{0, 0};
            Piece p = new Piece(d.kind, d.w, d.h, d.d, d.s0, d.s1, along, main[0], main[1], coat[0], coat[1], d.coat, false);
            boolean lit = BodyPainter.paint(atlas, glow, p, ramps, pattern, seed, total, false, d.kind == Kind.HEAD ? eyeRects : List.of());
            if (d.coat) BodyPainter.paint(atlas, glow, p, ramps, pattern, seed, total, true, List.of());
            if (lit) p = new Piece(p.kind, p.w, p.h, p.d, p.s0, p.s1, p.along0, p.u, p.v, p.coatU, p.coatV, p.coat, true);
            anyGlow |= lit;
            pieces.add(p);
            along += d.d;
        }

        int pupilRow = diet == Diet.HERBIVORE ? 1 : diet == Diet.CARNIVORE ? 2 : 0;
        CreatureLook look = new CreatureLook(g, List.copyOf(pieces), atlas, glow, pupilRow, seed, headRaise, anyGlow);
        for (var e : used.entrySet()) {
            int[] pos = at.get("part:" + e.getKey());
            atlas.blit(e.getValue().colour(ramps), pos[0], pos[1]);
            if (e.getValue().glow() != null) {
                glow.blit(e.getValue().glowLayer(g.paint().detail()), pos[0], pos[1]);
                look.anyGlowParts = true;
            }
            look.sheetAt.put(e.getKey(), pos);
            look.arts.put(e.getKey(), e.getValue());
        }
        return look;
    }

    private boolean anyGlowParts;

    public boolean glows() { return anyGlow || anyGlowParts; }

    public Piece piece(Kind k) {
        for (Piece p : pieces) if (p.kind == k) return p;
        throw new IllegalStateException(k.name());
    }

    // ------------------------------------------------------------------------------------------ posing

    /**
     * Poses the body kit and every hand-built part for a frame.
     *
     * @param motion null for a still pose
     * @param attack attack swing progress 0..1
     */
    public Mesh mesh(PartLookup parts, CreatureRig rig, CreatureRig.Pose pose, CreatureRig.Motion motion, double attack, FaceInput face) {
        if (face == null) face = FaceInput.NONE;
        List<OrientedBox> out = new ArrayList<>();
        BodyMesher.Spine spine = new BodyMesher.Spine(pose.spine());
        double t = motion == null ? 0 : motion.timeSeconds();
        double moving = motion == null ? 0 : motion.moving();

        // Spine pieces follow the posed spine.
        for (Piece p : pieces) {
            if (p.s0 < 0 || p.kind == Kind.HEAD || p.kind == Kind.NECK) continue;
            Vec3 a = spine.pointAt(p.s0), b = spine.pointAt(p.s1);
            int dropPx = p.kind == Kind.HIPS ? 0 : 0;
            spineBox(out, p, a, b, dropPx);
        }

        // Tail past the spine's end: rises, sways, and the tip lags (follow-through).
        Piece t1 = piece(Kind.TAIL1);
        Vec3 back = spine.pointAt(0);
        Vec3 dir = spine.tangentAt(0).scale(-1);
        double wag = 0.22 * Math.sin(2 * Math.PI * 0.5 * t) * (1 - moving)
                + 0.18 * Math.sin(2 * Math.PI * (motion == null ? 0 : motion.cyclePhase())) * moving;
        double bend = motion == null ? 0 : motion.bend();
        Vec3 joint = back.add(dir.scale(PX)); // overlap 1 px
        double tilt = 0.30;
        for (Kind k : new Kind[]{Kind.TAIL2, Kind.TAIL3}) {
            Piece p = piece(k);
            double follow = k == Kind.TAIL2 ? 1 : 1.7;
            Vec3 flat = new Vec3(dir.x(), 0, dir.z()).normalize();
            Vec3 side = Vec3.UP.cross(flat).normalize();
            Vec3 d = BodyMesher.rotate(dir, side, -tilt * follow);   // tip up
            d = BodyMesher.rotate(d, Vec3.UP, (wag + 0.6 * bend) * follow).normalize();
            Vec3 end = joint.add(d.scale(p.d * PX));
            spineBox(out, p, end, joint, 0);
            joint = end.sub(d.scale(PX));
            dir = d;
        }

        // Head: raised above the back, turned toward where the creature looks, dipping on a sniff, lagging
        // the breath by 4 ticks.
        Piece head = piece(Kind.HEAD), neck = piece(Kind.NECK);
        Vec3 neckBase = spine.pointAt(neck.s0);
        Vec3 fwd = spine.tangentAt(1.0);
        Vec3 flatFwd = new Vec3(fwd.x(), 0, fwd.z()).normalize();
        double yaw = clamp(face.lookYaw(), -0.9, 0.9) * (face.downed() ? 0 : 1);
        double sniff = face.downed() ? 0 : Quirks.sniff(seed, t) * (1 - moving);
        double pitch = clamp(face.lookPitch(), -0.5, 0.5) + 0.35 * sniff + (face.downed() ? 0.3 : 0);
        Vec3 hz = BodyMesher.rotate(fwd, Vec3.UP, yaw); // positive turns toward +x, the right
        Vec3 hRight = Vec3.UP.cross(hz).normalize();
        hz = BodyMesher.rotate(hz, hRight, pitch).normalize(); // positive pitch looks down
        Vec3 hy = hz.cross(hRight).normalize();
        double breathe = 0.5 * PX * Math.sin(2 * Math.PI * 0.25 * (t - 0.2));
        Vec3 neckTop = spine.pointAt(neck.s1).add(Vec3.UP.scale(headRaisePx * PX * 0.6 + breathe));
        Vec3 headCentre = neckTop.add(hz.scale((head.d / 2.0 - 1) * PX)).add(hy.scale(headRaisePx * PX * 0.4));
        Frame headFrame = new Frame(headCentre, hRight, hy, hz);
        out.add(OrientedBox.skinned(headCentre, hRight, hy, hz, head.w * PX / 2, head.h * PX / 2, head.d * PX / 2,
                Skin.box(head.u, head.v, head.w, head.h, head.d, head.glow)));
        if (head.coat) out.add(coat(head, headCentre, hRight, hy, hz));
        // Neck bridges the chest and the back of the head.
        Vec3 headBack = headCentre.sub(hz.scale((head.d / 2.0 - 1) * PX));
        spineBox(out, neck, neckBase.add(flatFwd.scale(-PX)), headBack, 0);
        bodyBoxes = out.size();

        Set<Integer> drawn = new java.util.HashSet<>();
        double hw = head.w * PX / 2, hh = head.h * PX / 2, hl = head.d * PX / 2;

        // Hand-built parts.
        boolean mouthModel = false;
        List<PartPlacement> placements = genome.parts();
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = arts.get(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null) continue;
            if (def.slot() == PartSlot.MOUTH && p.seg() >= 0.8 && !mouthModel) {
                mouthModel = true;
                // The jaw hangs just under the head like a chin, leaving room for low, friendly eyes.
                Frame socket = new Frame(headFrame.at(0, -head.h / 2.0, -head.d / 2.0), hRight, hy, hz);
                double bite = attack <= 0 ? 0 : attack < 0.4 ? attack / 0.4 : Math.max(0, 1 - (attack - 0.4) / 0.2);
                double chew = def.diet() == Diet.HERBIVORE && attack <= 0 ? 0.12 * Quirks.chew(seed, t) * (1 - moving) : 0;
                double jaw = Math.max(0.7 * bite, face.downed() ? 0.25 : 0) + 0.06 * sniff + chew;
                placeModel(out, art, socket, Map.of("jaw", jaw), 0, 0);
                drawn.add(i);
            }
        }
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = arts.get(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null) continue;
            if (def.slot() == PartSlot.EYES && p.seg() >= 0.8) {
                Quirks.Eye expr = face.downed() ? Quirks.Eye.CLOSED
                        : attack > 0 ? Quirks.Eye.ANGRY
                        : Quirks.blinking(seed + i, t) ? Quirks.Eye.CLOSED
                        : face.happy() ? Quirks.Eye.HAPPY
                        : sniff > 0.5 ? Quirks.Eye.HALF
                        : Quirks.Eye.OPEN;
                double du = expr.ordinal() * 12, dv = pupilRow * 7;
                double[] e = eyeCentre(head.w, head.h, p.angleDeg(), mouthModel);
                double ex = e[0], ey = e[1];
                double sin = Math.sin(Math.toRadians(p.angleDeg()));
                if (Math.abs(sin) < 0.2 && !p.mirror()) {
                    eye(out, art, headFrame, hRight, hy, hz, 0, ey, head.d, du, dv);
                } else {
                    double side = sin >= 0 ? 1 : -1;
                    eye(out, art, headFrame, hRight.scale(side), hy, hz, side * ex, ey, head.d, du, dv);
                    if (p.mirror()) eye(out, art, headFrame, hRight.scale(-side), hy, hz, -side * ex, ey, head.d, du, dv);
                }
                drawn.add(i);
            }
        }

        // Surface details (spikes and the like): stand on the kit's surface, +Y outward, -Z toward the head.
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = arts.get(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null || def.slot() != PartSlot.DETAIL) continue;
            int handle = (int) Math.round((p.scale() - 1) * 4);
            placeModel(out, art, surface(spine, p.seg(), p.angleDeg()), Map.of(), 0, 0, handle);
            if (p.mirror()) placeModel(out, art, surface(spine, p.seg(), 360 - p.angleDeg()), Map.of(), 0, 0, handle);
            drawn.add(i);
        }

        // Legs with art.
        List<String> legParts = new ArrayList<>();
        for (PartPlacement p : placements) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null || def.slot() != PartSlot.LEG) continue;
            legParts.add(p.partId());
            if (p.mirror()) legParts.add(p.partId());
        }
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def != null && def.slot() == PartSlot.LEG && arts.containsKey(p.partId())) drawn.add(i);
        }
        for (CreatureRig.LegPose leg : pose.legs()) {
            int idx = leg.leg().index();
            String id = idx < legParts.size() ? legParts.get(idx) : null;
            PartArt art = id == null ? null : arts.get(id);
            PartDefinition def = id == null ? null : parts.get(id).orElse(null);
            if (art == null || def == null) BodyMesher.plainLeg(out, leg, spine);
            else leg(out, art, sheetAt.get(id), leg, spine, leg.leg().reach() / Math.max(1e-6, def.reach()));
        }
        return new Mesh(out, headFrame, hw, hh, hl, drawn);
    }

    /**
     * Where an eye sits on the head's front face, in pixels from its centre: {x to the side, y up}. Wide, and at
     * or just below the midline, reads young and friendly; the placement angle nudges it up or down.
     */
    static double[] eyeCentre(int headW, int headH, double angleDeg, boolean mouthModel) {
        double mouthTop = mouthModel ? -headH / 2.0 + 3 : -headH / 2.0 + 1;
        double ey = clamp(headH / 2.0 * (0.25 - angleDeg / 180.0 * 0.9), mouthTop + 2.5, headH / 2.0 - 3.5);
        double ex = Math.min(headW / 2.0 - 2, Math.max(2.5, headW / 2.0 * 0.62));
        return new double[]{ex, ey};
    }

    /** A frame on the body kit's surface at spine position s, angle around it (0 = top, 90 = right). */
    Frame surface(BodyMesher.Spine spine, double s, double angleDeg) {
        Piece piece = piece(Kind.CHEST);
        for (Piece p : pieces) if (p.s0 >= 0 && p.kind != Kind.HEAD && s >= p.s0 && s <= p.s1) { piece = p; break; }
        Vec3 fwd = spine.tangentAt(s);
        Vec3 radial = BodyMesher.radialDir(fwd, angleDeg);
        double a = Math.toRadians(angleDeg);
        double hw = piece.w * PX / 2, hh = piece.h * PX / 2;
        double dist = Math.min(Math.abs(Math.sin(a)) < 1e-6 ? 1e9 : hw / Math.abs(Math.sin(a)),
                Math.abs(Math.cos(a)) < 1e-6 ? 1e9 : hh / Math.abs(Math.cos(a)));
        Vec3 o = spine.pointAt(s).add(radial.scale(dist));
        Vec3 x = radial.cross(fwd).normalize();
        return new Frame(o, x, radial, fwd);
    }

    private void eye(List<OrientedBox> out, PartArt art, Frame head, Vec3 x, Vec3 y, Vec3 z, double ex, double ey, int headD,
                     double du, double dv) {
        Frame socket = new Frame(head.at(ex, ey, -headD / 2.0), x, y, z);
        placeModel(out, art, socket, Map.of(), du, dv);
    }

    private void spineBox(List<OrientedBox> out, Piece p, Vec3 from, Vec3 to, int dropPx) {
        Vec3 dz = to.sub(from);
        double len = dz.length();
        Vec3 az = len < 1e-9 ? new Vec3(0, 0, 1) : dz.scale(1 / len);
        Vec3 ay = Vec3.UP.sub(az.scale(Vec3.UP.dot(az)));
        ay = ay.length() < 1e-6 ? new Vec3(0, 0, -1) : ay.normalize();
        Vec3 ax = ay.cross(az).normalize();
        Vec3 c = from.add(to).scale(0.5).sub(ay.scale(dropPx * PX));
        // Pieces keep their pixel length (texture stays 1:1); the spine only places and turns them.
        out.add(OrientedBox.skinned(c, ax, ay, az, p.w * PX / 2, p.h * PX / 2, Math.max(len, p.d * PX) / 2,
                Skin.box(p.u, p.v, p.w, p.h, p.d, p.glow)));
        if (p.coat) out.add(coat(p, c, ax, ay, az, Math.max(len, p.d * PX) / 2));
    }

    private OrientedBox coat(Piece p, Vec3 c, Vec3 ax, Vec3 ay, Vec3 az) {
        return coat(p, c, ax, ay, az, p.d * PX / 2);
    }

    /** The fur coat: the same block 0.5 px further out, mostly clear, with clumps and a shaggy fringe. */
    private OrientedBox coat(Piece p, Vec3 c, Vec3 ax, Vec3 ay, Vec3 az, double halfLen) {
        double in = 0.5 * PX;
        return OrientedBox.skinned(c, ax, ay, az, p.w * PX / 2 + in, p.h * PX / 2 + in, halfLen + in,
                Skin.box(p.coatU, p.coatV, p.w, p.h, p.d, false));
    }

    /**
     * Places a part's cubes on a socket frame. A cube's own rotation turns it about its pivot in model space;
     * bone angles (radians) then turn a bone's cubes about the frame's x axis through the bone's pivot (positive
     * opens a jaw: its front moves down). Cubes in bones named handle_* grow {@code handlePx} whole pixels taller
     * (upward in model space) instead of being scaled.
     */
    void placeModel(List<OrientedBox> out, PartArt art, Frame socket, Map<String, Double> boneAngles, double du, double dv) {
        placeModel(out, art, socket, boneAngles, du, dv, 0);
    }

    void placeModel(List<OrientedBox> out, PartArt art, Frame socket, Map<String, Double> boneAngles, double du, double dv, int handlePx) {
        int[] at = sheetAt.get(art.partId());
        for (GeoModel.Bone b : art.geo().bones()) {
            double angle = boneAngles.getOrDefault(b.name(), 0.0);
            int grow = b.name().startsWith("handle_") ? handlePx : 0;
            Vec3 pivot = socket.at(b.pivot().x(), b.pivot().y(), b.pivot().z());
            for (GeoModel.Cube c : b.cubes()) {
                Vec3 size = c.size().add(new Vec3(0, grow, 0));
                Vec3 mc = c.origin().add(size.scale(0.5));
                // Model-space axes of the cube (x, y, and its north = -z), turned by the cube's rotation.
                Vec3 ex = new Vec3(1, 0, 0), ey = new Vec3(0, 1, 0), en = new Vec3(0, 0, -1);
                if (c.rotation().length() > 1e-9) {
                    Vec3 r = c.rotation();
                    mc = c.pivot().add(turn(mc.sub(c.pivot()), r));
                    ex = turn(ex, r);
                    ey = turn(ey, r);
                    en = turn(en, r);
                }
                Vec3 centre = socket.at(mc.x(), mc.y(), mc.z());
                Vec3 ax = dir(socket, ex), ay = dir(socket, ey), az = dir(socket, en);
                if (angle != 0) {
                    Vec3 axis = socket.x().normalize();
                    centre = pivot.add(BodyMesher.rotate(centre.sub(pivot), axis, angle));
                    ax = BodyMesher.rotate(ax, axis, angle);
                    ay = BodyMesher.rotate(ay, axis, angle);
                    az = BodyMesher.rotate(az, axis, angle);
                }
                double inf = c.inflate() * PX;
                boolean lit = art.glow() != null;
                Skin skin = Skin.box(at[0] + c.u(), at[1] + c.v(), c.size().x(), c.size().y(), c.size().z(), lit);
                if (du != 0 || dv != 0) skin = skin.shifted(du, dv);
                out.add(OrientedBox.skinned(centre, ax, ay, az, size.x() * PX / 2 + inf, size.y() * PX / 2 + inf,
                        size.z() * PX / 2 + inf, skin));
            }
        }
    }

    /** A model-space direction in the socket's rig frame (model -Z is the frame's forward). */
    private static Vec3 dir(Frame f, Vec3 v) {
        return f.x().scale(v.x()).add(f.y().scale(v.y())).add(f.z().scale(-v.z()));
    }

    /** Turns a model-space vector by Euler degrees: X, then Y, then Z, right-handed. */
    static Vec3 turn(Vec3 v, Vec3 deg) {
        if (deg.x() != 0) v = BodyMesher.rotate(v, new Vec3(1, 0, 0), Math.toRadians(deg.x()));
        if (deg.y() != 0) v = BodyMesher.rotate(v, new Vec3(0, 1, 0), Math.toRadians(deg.y()));
        if (deg.z() != 0) v = BodyMesher.rotate(v, new Vec3(0, 0, 1), Math.toRadians(deg.z()));
        return v;
    }

    /**
     * A leg from its ik_upper, ik_lower and ik_foot bones. Each bone's cube keeps its pixel width and depth (times
     * the part's scale) and stretches its height to the solved bone; the foot sits flat on the ground.
     */
    private void leg(List<OrientedBox> out, PartArt art, int[] at, CreatureRig.LegPose leg, BodyMesher.Spine spine, double k) {
        GeoModel.Cube upper = art.geo().bone("ik_upper").map(b -> b.cubes().get(0)).orElse(null);
        GeoModel.Cube lower = art.geo().bone("ik_lower").map(b -> b.cubes().get(0)).orElse(null);
        GeoModel.Cube foot = art.geo().bone("ik_foot").map(b -> b.cubes().get(0)).orElse(null);
        if (upper == null || lower == null || foot == null) { BodyMesher.plainLeg(out, leg, spine); return; }
        int side = leg.leg().side() >= 0 ? 1 : -1;
        Vec3 fwd = spine.tangentAt(leg.leg().seg());
        Vec3 flat = new Vec3(fwd.x(), 0, fwd.z()).normalize();
        double s = Math.max(0.6, k);
        double footH = foot.size().y() * PX * s;
        Vec3 ankle = leg.foot().add(new Vec3(0, footH, 0));
        // The thigh starts 2 px up inside the body so the joint never shows a gap.
        limb(out, at, upper, leg.hip().add(new Vec3(0, 2 * PX, 0)), leg.knee(), flat, side, s, 0);
        limb(out, at, lower, leg.knee(), ankle, flat, side, s, 0);
        Vec3 outward = Vec3.UP.cross(flat).normalize().scale(side);
        double fwdOff = -(foot.origin().z() + foot.size().z() / 2) * PX * s;
        Vec3 c = leg.foot().add(new Vec3(0, footH / 2, 0)).add(flat.scale(fwdOff));
        out.add(OrientedBox.skinned(c, outward, Vec3.UP, flat, foot.size().x() * PX * s / 2, footH / 2, foot.size().z() * PX * s / 2,
                Skin.box(at[0] + foot.u(), at[1] + foot.v(), foot.size().x(), foot.size().y(), foot.size().z(), false)));
    }

    private void limb(List<OrientedBox> out, int[] at, GeoModel.Cube c, Vec3 top, Vec3 bottom, Vec3 flatFwd, int side, double s, int extraPx) {
        Vec3 d = top.sub(bottom);
        double len = d.length();
        if (len < 1e-6) return;
        Vec3 ay = d.scale(1 / len);
        Vec3 az = flatFwd.sub(ay.scale(flatFwd.dot(ay)));
        az = az.length() < 1e-6 ? new Vec3(0, 0, 1) : az.normalize();
        Vec3 ax = ay.cross(az).normalize().scale(side);
        double w = (c.size().x() + extraPx) * PX * s, dep = (c.size().z() + extraPx) * PX * s;
        out.add(OrientedBox.skinned(top.add(bottom).scale(0.5), ax, ay, az, w / 2, len / 2 + 0.5 * PX, dep / 2,
                Skin.box(at[0] + c.u(), at[1] + c.v(), c.size().x(), c.size().y(), c.size().z(), false)));
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
