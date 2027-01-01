package dev.primordia.core.genome;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Pure edit operations the creature editor applies to its draft genome. Each returns a new genome. */
public final class GenomeEdits {
    private GenomeEdits() {}

    public static final double MIN_LENGTH = 0.6, MAX_LENGTH = 2.6;
    public static final double MIN_RADIUS = 0.15, MAX_RADIUS = 0.6;

    /**
     * Where each redesigned head, back, tail, body-form and eye part sits when first added: {seg, angle, mirror (1 or 0),
     * roll}. The part art was drawn for these spots (tools/art/redesign); ram horns need their roll to stand upright.
     */
    private static final Map<String, double[]> HOME = Map.ofEntries(
            // What Minecraft's own mobs are known by (core/look/MobPieces).
            Map.entry("wither_heads", new double[]{0.72, 58, 1, 0}),
            Map.entry("blaze_rods", new double[]{0.8, 0, 0, 0}),
            Map.entry("mooshroom_caps", new double[]{0.5, 14, 0, 0}),
            Map.entry("guardian_spikes", new double[]{0.5, 0, 0, 0}),
            Map.entry("creeper_pods", new double[]{0.5, 0, 0, 0}),
            Map.entry("bee_stinger", new double[]{0, 0, 0, 0}),
            Map.entry("fox_brush", new double[]{0, 0, 0, 0}),
            Map.entry("ravager_horns", new double[]{0.88, 66, 1, 0}),
            Map.entry("shulker_lid", new double[]{0.52, 0, 0, 0}),
            Map.entry("squid_arms", new double[]{0.95, 180, 0, 0}),
            Map.entry("breeze_coil", new double[]{0.5, 0, 0, 0}),
            Map.entry("puffer_spines", new double[]{0.5, 74, 1, 0}),
            Map.entry("woolly_fleece", new double[]{0.46, 0, 0, 0}),
            Map.entry("strider_bristles", new double[]{0.9, 66, 1, 0}),
            Map.entry("hoglin_mane", new double[]{0.6, 0, 0, 0}),
            Map.entry("detail_horns", new double[]{0.9, 38, 1, 0}),
            Map.entry("horns_ram", new double[]{0.87, 80, 1, -80}),
            Map.entry("horns_goat", new double[]{0.9, 32, 1, 0}),
            Map.entry("warden_horns", new double[]{0.89, 62, 1, 0}),
            Map.entry("axolotl_gills", new double[]{0.86, 84, 1, 0}),
            Map.entry("warden_chest", new double[]{0.78, 180, 0, 0}),
            Map.entry("detail_antlers", new double[]{0.9, 36, 1, 0}),
            Map.entry("horn_single", new double[]{0.98, 0, 0, 0}),
            Map.entry("snout_barb", new double[]{0.98, 0, 0, 0}),
            Map.entry("ears_pointed", new double[]{0.88, 42, 1, 0}),
            Map.entry("ears_round", new double[]{0.88, 48, 1, 0}),
            Map.entry("ears_long", new double[]{0.88, 40, 1, 0}),
            Map.entry("ear_plates", new double[]{0.87, 44, 1, 0}),
            Map.entry("antennae", new double[]{0.93, 30, 1, 0}),
            Map.entry("detail_frill", new double[]{0.84, 0, 0, 0}),
            Map.entry("detail_crest", new double[]{0.92, 0, 0, 0}),
            Map.entry("brow_ridges", new double[]{0.97, 0, 0, 0}),
            Map.entry("cheek_spines", new double[]{0.88, 100, 1, 0}),
            Map.entry("chin_barbels", new double[]{0.9, 180, 0, 0}),
            Map.entry("gill_slits", new double[]{0.88, 92, 1, 0}),
            Map.entry("eyes_lidded", new double[]{0.95, 22, 1, 0}),
            Map.entry("lure_light", new double[]{0.95, 0, 0, 0}),
            Map.entry("lung_sac", new double[]{0.68, 180, 0, 0}),
            Map.entry("side_line", new double[]{0.55, 78, 1, 0}),
            Map.entry("slime_skin", new double[]{0.5, 0, 0, 0}),
            Map.entry("spikes_back", new double[]{0.5, 0, 0, 0}),
            Map.entry("detail_quills", new double[]{0.6, 0, 0, 0}),
            Map.entry("quill_back", new double[]{0.55, 0, 0, 0}),
            Map.entry("beam_organ", new double[]{0.72, 0, 0, 0}),
            Map.entry("rail_spine", new double[]{0.55, 0, 0, 0}),
            Map.entry("stun_gland", new double[]{0.62, 0, 0, 0}),
            Map.entry("shock_fan", new double[]{0.74, 0, 0, 0}),
            Map.entry("shock_horn", new double[]{0.95, 0, 0, 0}),
            Map.entry("acid_sac", new double[]{0.62, 0, 0, 0}),
            Map.entry("body_plates", new double[]{0.5, 0, 0, 0}),
            Map.entry("back_ridge", new double[]{0.5, 34, 1, 0}),
            Map.entry("shoulder_spurs", new double[]{0.66, 68, 1, 0}),
            Map.entry("tail_fins", new double[]{0, 0, 0, 0}),
            Map.entry("tail_blade", new double[]{0, 0, 0, 0}),
            Map.entry("detail_tail_club", new double[]{0, 0, 0, 0}),
            Map.entry("eyes_slit", new double[]{0.95, 15, 1, 0}),
            Map.entry("eyes_cluster", new double[]{0.95, 5, 1, 0}),
            Map.entry("eyes_turret", new double[]{0.95, 20, 1, 0}),
            Map.entry("head_cowl", new double[]{0.93, 0, 0, 0}),
            Map.entry("head_dome", new double[]{0.92, 0, 0, 0}),
            Map.entry("head_jowls", new double[]{0.9, 115, 1, 0}),
            Map.entry("head_casque", new double[]{0.93, 0, 0, 0}),
            Map.entry("torso_keel", new double[]{0.62, 180, 0, 0}),
            Map.entry("torso_hump", new double[]{0.64, 0, 0, 0}),
            Map.entry("torso_shell", new double[]{0.48, 0, 0, 0}),
            Map.entry("torso_segments", new double[]{0.3, 0, 0, 0}),
            Map.entry("torso_ruff", new double[]{0.74, 0, 0, 0}),
            Map.entry("torso_belly", new double[]{0.45, 180, 0, 0}),
            Map.entry("eyes_almond", new double[]{0.95, 50, 1, 0}),
            Map.entry("eyes_dot", new double[]{0.95, 50, 1, 0}),
            Map.entry("eyes_beads", new double[]{0.95, 50, 1, 0}),
            Map.entry("eyes_lantern", new double[]{0.95, 50, 1, 0}),
            Map.entry("eyes_orb", new double[]{0.95, 50, 1, 0}),
            Map.entry("eyes_goat", new double[]{0.95, 22, 1, 0}),
            Map.entry("eyes_doe", new double[]{0.95, 22, 1, 0}),
            Map.entry("eyes_owl", new double[]{0.95, 22, 1, 0}),
            Map.entry("eyes_gecko", new double[]{0.95, 22, 1, 0}),
            Map.entry("eyes_cuttle", new double[]{0.95, 22, 1, 0}),
            Map.entry("eyes_frog", new double[]{0.95, 22, 1, 0}),
            Map.entry("eyes_hawk", new double[]{0.95, 22, 1, 0}),
            Map.entry("eyes_masked", new double[]{0.95, 22, 1, 0}));

    /** Whether part {@code i} is ranged but another ranged part before it is the body's shot ({@code Shot.live}). */
    public static boolean shotWaits(Genome g, int i, dev.primordia.core.part.PartLookup parts) {
        if (!ranged(g, i, parts)) return false;
        for (int k = 0; k < i; k++) if (ranged(g, k, parts) && !g.parts().get(k).partId().equals(g.parts().get(i).partId())) return true;
        return false;
    }

    private static boolean ranged(Genome g, int i, dev.primordia.core.part.PartLookup parts) {
        return parts.get(g.parts().get(i).partId()).map(d -> dev.primordia.core.companion.Shot.isRanged(d.abilities())).orElse(false);
    }

    /** The same body with part {@code i} first in the list, which makes a ranged part its shot. */
    public static Genome toFront(Genome g, int i) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.add(0, parts.remove(i));
        return g.withParts(parts);
    }

    /** Where a freshly added part goes, by slot: legs mirrored at the sides, mouth at the head, and so on. */
    public static PartPlacement defaultPlacement(PartDefinition def, Genome g) {
        String id = def.id();
        double[] home = HOME.get(PartTiers.baseOf(id).substring(id.indexOf(':') + 1));
        if (home != null) return new PartPlacement(id, home[0], home[1], Vec3.ZERO, 1.0, home[2] > 0,
                home[3] == 0 ? PartShape.DEFAULT : PartShape.DEFAULT.withRoll(home[3]));
        if (def.slot().is(PartSlot.FIN)) switch (PartTiers.baseOf(id)) { // a pair at the flanks, a sail on the back, and the rest at the tail
            case "primordia:fin_side", "primordia:fin_flipper" -> { return new PartPlacement(id, 0.62, 105, Vec3.ZERO, 1.0, true); }
            case "primordia:fin_dorsal" -> { return new PartPlacement(id, 0.5, 0, Vec3.ZERO, 1.0, false); }
            default -> { }
        }
        return slotPlacement(def, g);
    }

    /** Where a part goes by its slot alone, when it has no place of its own. */
    public static PartPlacement slotPlacement(PartDefinition def, Genome g) {
        String id = def.id();
        return switch (def.slot().kind()) {
            case LEG -> new PartPlacement(id, freeLegSpot(g), 90, Vec3.ZERO, 1.0, true);
            case MOUTH -> new PartPlacement(id, 1.0, 0, Vec3.ZERO, 1.0, false);
            case EYES -> new PartPlacement(id, 0.92, 40, Vec3.ZERO, 1.0, true);
            case WING -> new PartPlacement(id, 0.6, 75, Vec3.ZERO, 0.8, true);
            case FIN -> new PartPlacement(id, 0.0, 0, Vec3.ZERO, 1.0, false);
            case ARM -> new PartPlacement(id, 0.75, 100, Vec3.ZERO, 1.0, true);
            // Horns, antlers, frills, crests and antennae belong on the head (the look mounts details at 0.84 and up on it).
            case DETAIL -> id.endsWith("_horns") || id.endsWith("_antlers") ? new PartPlacement(id, 0.9, 35, Vec3.ZERO, 1.0, true)
                    : id.contains(":ears_") ? new PartPlacement(id, 0.88, 45, Vec3.ZERO, 1.0, true)
                    : id.endsWith("_frill") ? new PartPlacement(id, 0.86, 0, Vec3.ZERO, 1.0, false)
                    : id.endsWith("_crest") ? new PartPlacement(id, 0.9, 0, Vec3.ZERO, 1.0, false)
                    : id.endsWith("_antennae") ? new PartPlacement(id, 0.93, 0, Vec3.ZERO, 1.0, false)
                    : new PartPlacement(id, 0.5, 0, Vec3.ZERO, 1.0, false);
            case BODY -> new PartPlacement(id, 0.5, 0, Vec3.ZERO, 1.0, false);
        };
    }

    /** Picks a spine position for a new pair of legs that doesn't sit on top of existing ones. */
    static double freeLegSpot(Genome g) {
        double[] candidates = {0.75, 0.25, 0.5, 0.9, 0.1};
        for (double c : candidates) {
            boolean taken = g.parts().stream().anyMatch(p -> p.partId().contains("leg") && Math.abs(p.seg() - c) < 0.12);
            if (!taken) return c;
        }
        return 0.5;
    }

    public static Genome addPart(Genome g, PartDefinition def) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.add(defaultPlacement(def, g));
        return g.withParts(parts);
    }

    public static Genome setPart(Genome g, int index, PartPlacement p) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.set(index, p);
        return g.withParts(parts);
    }

    /** How far along the spine a duplicate sits from its original, so it doesn't hide inside it. */
    public static final double DUPLICATE_STEP = 0.08;

    /**
     * A copy of part {@code index} (shape, size, mirror and all), a step toward the head from it (toward the tail
     * when that would pass the head), added last so it becomes the selected part.
     */
    public static Genome duplicatePart(Genome g, int index) {
        if (index < 0 || index >= g.parts().size()) return g;
        PartPlacement p = g.parts().get(index);
        double seg = p.seg() + DUPLICATE_STEP <= 1 ? p.seg() + DUPLICATE_STEP : p.seg() - DUPLICATE_STEP;
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.add(withSeg(p, seg));
        return g.withParts(parts);
    }

    public static Genome removePart(Genome g, int index) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.remove(index);
        return g.withParts(parts);
    }

    public static PartPlacement withSeg(PartPlacement p, double seg) {
        return new PartPlacement(p.partId(), clamp(seg, 0, 1), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape());
    }

    public static PartPlacement withAngle(PartPlacement p, double angleDeg) {
        return new PartPlacement(p.partId(), p.seg(), ((angleDeg % 360) + 360) % 360, p.offset(), p.scale(), p.mirror(), p.shape());
    }

    public static PartPlacement withScale(PartPlacement p, double scale) {
        return new PartPlacement(p.partId(), p.seg(), p.angleDeg(), p.offset(), clamp(scale, 0.5, 1.5), p.mirror(), p.shape());
    }

    public static PartPlacement withMirror(PartPlacement p, boolean mirror) {
        // A mirrored part on the centre line would overlap itself; nudge it to the side.
        double angle = p.angleDeg();
        if (mirror && (Math.abs(angle) < 1e-6 || Math.abs(angle - 180) < 1e-6)) angle = 90;
        return new PartPlacement(p.partId(), p.seg(), angle, p.offset(), p.scale(), mirror, p.shape());
    }

    /** Sets spine length and the thickest body radius; the body's taper is kept. */
    public static Genome reshape(Genome g, double length, double maxRadius) {
        double len = clamp(length, MIN_LENGTH, MAX_LENGTH);
        double r = clamp(maxRadius, MIN_RADIUS, MAX_RADIUS);
        double current = g.maxRadius();
        double k = current <= 0 ? 1 : r / current;
        List<SpineSegment> segs = g.segments().stream()
                .map(s -> s.withRadius(s.radius() * k)).toList();
        return new Genome(g.format(), g.id(), g.name(), g.author(), segs, len, g.parts(), g.paint(), g.generation(), g.dnaSpent(), g.build());
    }

    /** Spine length after dragging an end: {@code factor} times the current length, within limits. */
    public static Genome stretch(Genome g, double factor) {
        return reshape(g, g.spineLength() * factor, g.maxRadius());
    }

    /**
     * Fattens or thins the body around spine position {@code t} (0 tail, 1 head): the nearest control point
     * changes most, its neighbours a little, so the body stays smooth.
     */
    public static Genome scaleRadiusAt(Genome g, double t, double factor) {
        List<SpineSegment> segs = new ArrayList<>();
        int nearest = 0;
        for (int i = 1; i < g.segments().size(); i++)
            if (Math.abs(g.segments().get(i).t() - t) < Math.abs(g.segments().get(nearest).t() - t)) nearest = i;
        for (int i = 0; i < g.segments().size(); i++) {
            SpineSegment s = g.segments().get(i);
            double k = i == nearest ? factor : Math.abs(i - nearest) == 1 ? 1 + (factor - 1) * 0.35 : 1;
            segs.add(s.withRadius(clamp(s.radius() * k, MIN_RADIUS, MAX_RADIUS)));
        }
        return new Genome(g.format(), g.id(), g.name(), g.author(), segs, g.spineLength(), g.parts(), g.paint(), g.generation(), g.dnaSpent(), g.build());
    }

    // ---- vertebrae: the spine's control points ----------------------------------------------------------

    /** Most a vertebra can bend the spine, in degrees (the rig turns the spine by a quarter of this). */
    public static final double MAX_PITCH = 120;

    /** Longest creature name the editor takes; the server holds saves to it too. */
    public static final int MAX_NAME = 24;

    /**
     * A name typed in the editor, as the server keeps it: printable characters only (no colour codes), trimmed, at
     * most {@link #MAX_NAME}. A name that comes out blank keeps {@code fallback}.
     */
    public static String cleanName(String typed, String fallback) {
        StringBuilder b = new StringBuilder();
        if (typed != null) for (char c : typed.toCharArray()) if (c >= 32 && c != 127 && c != '\u00a7') b.append(c);
        String s = b.toString().trim();
        if (s.length() > MAX_NAME) s = s.substring(0, MAX_NAME).trim();
        return s.isEmpty() ? (fallback == null ? "" : fallback) : s;
    }
    /** Closest two vertebrae may sit, as a fraction of the spine. */
    public static final double MIN_GAP = 0.06;
    public static final int MAX_VERTEBRAE = 8;

    /** Adds a vertebra at {@code t} with the body's current thickness and bend there; unchanged if full or crowded. */
    public static Genome addVertebra(Genome g, double t) {
        List<SpineSegment> segs = g.segments();
        if (segs.size() >= MAX_VERTEBRAE) return g;
        double at = clamp(t, MIN_GAP, 1 - MIN_GAP);
        for (SpineSegment s : segs) if (Math.abs(s.t() - at) < MIN_GAP) return g;
        List<SpineSegment> out = new ArrayList<>(segs);
        int i = 0;
        while (i < out.size() && out.get(i).t() < at) i++;
        out.add(i, new SpineSegment(at, interpolate(segs, at, true), interpolate(segs, at, false), depthAt(segs, at)));
        return g.withSegments(out);
    }

    /** Removes an inner vertebra; the two ends always stay. */
    public static Genome removeVertebra(Genome g, int index) {
        List<SpineSegment> segs = g.segments();
        if (index <= 0 || index >= segs.size() - 1) return g;
        List<SpineSegment> out = new ArrayList<>(segs);
        out.remove(index);
        return g.withSegments(out);
    }

    /** Slides an inner vertebra along the spine, keeping it between its neighbours. Ends don't move. */
    public static Genome moveVertebra(Genome g, int index, double t) {
        List<SpineSegment> segs = g.segments();
        if (index <= 0 || index >= segs.size() - 1) return g;
        double lo = segs.get(index - 1).t() + MIN_GAP, hi = segs.get(index + 1).t() - MIN_GAP;
        if (lo > hi) return g;
        SpineSegment s = segs.get(index);
        return setVertebra(g, index, s.withT(clamp(t, lo, hi)));
    }

    /** Sets how much the spine bends at a vertebra: positive turns the body upward toward the head. */
    public static Genome bendVertebra(Genome g, int index, double pitchDeg) {
        if (index < 0 || index >= g.segments().size()) return g;
        SpineSegment s = g.segments().get(index);
        return setVertebra(g, index, s.withPitch(clamp(pitchDeg, -MAX_PITCH, MAX_PITCH)));
    }

    /** Sets the body's thickness at a vertebra. */
    public static Genome sizeVertebra(Genome g, int index, double radius) {
        if (index < 0 || index >= g.segments().size()) return g;
        SpineSegment s = g.segments().get(index);
        return setVertebra(g, index, s.withRadius(clamp(radius, MIN_RADIUS, MAX_RADIUS)));
    }

    /** Sets the body's height over its width at a vertebra: below 1 flat and wide, above 1 tall and narrow. */
    public static Genome deepenVertebra(Genome g, int index, double depth) {
        if (index < 0 || index >= g.segments().size()) return g;
        return setVertebra(g, index, g.segments().get(index).withDepth(depth));
    }

    /** The body's depth at {@code t}, linearly between vertebrae like its radius. */
    public static double depthAt(List<SpineSegment> segs, double t) {
        if (segs.isEmpty()) return 1;
        SpineSegment first = segs.get(0), last = segs.get(segs.size() - 1);
        if (t <= first.t()) return first.depth();
        for (int i = 1; i < segs.size(); i++) {
            SpineSegment a = segs.get(i - 1), b = segs.get(i);
            if (t <= b.t()) return a.depth() + (t - a.t()) / Math.max(1e-9, b.t() - a.t()) * (b.depth() - a.depth());
        }
        return last.depth();
    }

    private static Genome setVertebra(Genome g, int index, SpineSegment s) {
        List<SpineSegment> out = new ArrayList<>(g.segments());
        out.set(index, s);
        return g.withSegments(out);
    }

    /** Radius (or pitch) of the spine at {@code t}, linearly between vertebrae as the rig does it. */
    static double interpolate(List<SpineSegment> segs, double t, boolean radius) {
        SpineSegment first = segs.get(0), last = segs.get(segs.size() - 1);
        if (t <= first.t()) return radius ? first.radius() : first.pitchDeg();
        for (int i = 1; i < segs.size(); i++) {
            SpineSegment a = segs.get(i - 1), b = segs.get(i);
            if (t <= b.t()) {
                double f = (t - a.t()) / Math.max(1e-9, b.t() - a.t());
                return radius ? a.radius() + f * (b.radius() - a.radius()) : a.pitchDeg() + f * (b.pitchDeg() - a.pitchDeg());
            }
        }
        return radius ? last.radius() : last.pitchDeg();
    }

    /** Puts every sculpt value of a part back to its default. */
    public static PartPlacement resetShape(PartPlacement p) {
        return p.withShape(PartShape.DEFAULT);
    }

    public static Genome withPaint(Genome g, Paint paint) {
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), paint, g.generation(), g.dnaSpent(), g.build());
    }

    public static Genome withName(Genome g, String name) {
        String n = cleanName(name, g.name());
        return new Genome(g.format(), g.id(), n, g.author(), g.segments(), g.spineLength(), g.parts(), g.paint(), g.generation(), g.dnaSpent(), g.build());
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
