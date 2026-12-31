package dev.primordia.core.part;

import dev.primordia.core.genome.CoatPatterns;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Server-side checks run on every save from the editor and every import. The client runs the same checks
 * to show red highlights, but only the server's answer counts.
 */
public final class GenomeValidator {
    /** The hard ceiling: the Creature stage's 110 plus every Tribe and Civilization raise ({@code BodyGrowth}). */
    public static final int MAX_COMPLEXITY = dev.primordia.core.progress.BodyGrowth.MAX_CAP;
    public static final int MAX_PLACED_PARTS = 24;
    public static final int MIN_SEGMENTS = 2, MAX_SEGMENTS = 8;
    public static final double MIN_SCALE = 0.5, MAX_SCALE = 1.5;
    public static final double MAX_LENGTH = 3.0, MAX_WIDTH = 2.0, MAX_HEIGHT = 2.0;
    /** Fraction of a leg's reach that sticks out sideways (matches the IK pole splay in the renderer). */
    static final double LEG_SPLAY = 0.3;
    /** The editor never moves a part off its socket; a hand-made file may nudge it, but not out of the body. */
    public static final double MAX_OFFSET = 0.5;
    public static final int MAX_PATTERN = 32;

    /** A reason a body can't be saved; {@code part} is the placement it is about (for the editor to point at), or -1. */
    public record Violation(String code, String message, int part) {
        public Violation(String code, String message) { this(code, message, -1); }
    }

    /** What the server knows about the player making the edit. */
    public record PlayerContext(Set<String> unlockedParts, int dnaBalance, int complexityCap) {
        public PlayerContext(Set<String> unlockedParts, int dnaBalance) {
            this(unlockedParts, dnaBalance, MAX_COMPLEXITY);
        }
    }

    private GenomeValidator() {}

    public static List<Violation> validate(Genome before, Genome after, PartLookup parts, PlayerContext player) {
        List<Violation> out = new ArrayList<>();

        if (after.format() != Genome.CURRENT_FORMAT) {
            out.add(new Violation("format", "Unsupported creature format " + after.format()));
        }
        // Every number comes from the client or a file. NaN slips through every "< min || > max" check below
        // (both are false), so non-finite values are refused first and the range checks can trust what is left.
        if (!finiteNumbers(after)) {
            out.add(new Violation("bad_number", "Creature has a broken number in it"));
            return out;
        }
        if (after.paint() != null && after.paint().pattern() != null && after.paint().pattern().length() > MAX_PATTERN) {
            out.add(new Violation("bad_paint", "Unknown paint pattern"));
        }
        // A pattern it already wears may stay, whoever gave it. With no body before there is no player choosing one.
        if (before != null && before.paint() != null && after.paint() != null
                && !CoatPatterns.kind(after.paint().pattern()).equals(CoatPatterns.kind(before.paint().pattern()))
                && !CoatPatterns.known(after.paint().pattern(), player.unlockedParts())) {
            out.add(new Violation("locked_pattern", "Befriend a creature that wears this pattern to use it."));
        }
        checkSpine(after, out);

        for (int i = 0; i < after.parts().size(); i++) {
            PartPlacement p = after.parts().get(i);
            if (parts.get(p.partId()).isEmpty()) {
                out.add(new Violation("unknown_part", "Unknown part " + p.partId(), i));
            } else if (!player.unlockedParts().contains(p.partId()) && !HomeBodies.isHome(p.partId())) { // home bodies are free for all
                out.add(new Violation("locked_part", "Part not unlocked yet: " + p.partId(), i));
            }
            if (p.seg() < 0 || p.seg() > 1) {
                out.add(new Violation("bad_position", "Part placed off the spine: " + p.partId(), i));
            }
            if (p.scale() < MIN_SCALE || p.scale() > MAX_SCALE) {
                out.add(new Violation("bad_scale", "Part scale must be 0.5 to 1.5: " + p.partId(), i));
            }
            if (p.offset() != null && p.offset().length() > MAX_OFFSET) {
                out.add(new Violation("bad_position", "Part moved too far from its socket: " + p.partId(), i));
            }
            if (!p.shape().valid()) {
                out.add(new Violation("bad_shape", "Part stretched or turned too far: " + p.partId(), i));
            }
        }

        if (after.placedCount() > MAX_PLACED_PARTS) {
            out.add(new Violation(TOO_MANY, "Too many parts (" + after.placedCount() + "/" + MAX_PLACED_PARTS + ")"));
        }

        // Slots from data can cap how many of their parts one body carries.
        // The editor points at the slot's newest part: most likely the one just added.
        java.util.Map<PartSlot, Integer> perSlot = new java.util.LinkedHashMap<>(), lastInSlot = new java.util.HashMap<>();
        for (int i = 0; i < after.parts().size(); i++) {
            PartPlacement p = after.parts().get(i);
            final int at = i;
            parts.get(p.partId()).ifPresent(d -> {
                perSlot.merge(d.slot(), p.mirror() ? 2 : 1, Integer::sum);
                lastInSlot.put(d.slot(), at);
            });
        }
        perSlot.forEach((slot, n) -> {
            if (slot.maxPerCreature() > 0 && n > slot.maxPerCreature())
                out.add(new Violation(SLOT_FULL, "Too many " + slot.displayName() + " parts (" + n + "/" + slot.maxPerCreature() + ")",
                        lastInSlot.get(slot)));
        });

        CreatureProfile profile = StatCalculator.profile(after, parts);
        int cap = Math.min(MAX_COMPLEXITY, player.complexityCap());
        if (profile.complexity() > MAX_COMPLEXITY) {
            out.add(new Violation("over_complexity", "Over complexity cap (" + profile.complexity() + "/" + MAX_COMPLEXITY + ")"));
        } else if (profile.complexity() > cap
                && (before == null || profile.complexity() > StatCalculator.profile(before, parts).complexity())) {
            // Your level's cap: a body already over it (from before caps, or a tide pool design) may still be
            // edited, as long as the edit doesn't make it more complex.
            out.add(new Violation("over_level_cap", "Over your complexity cap (" + profile.complexity() + "/" + cap
                    + "): level up, win rival tribes or raise your town to grow more complex"));
        }
        if (!profile.canMove()) {
            out.add(new Violation("no_locomotion", "Needs at least one way to move"));
        }

        int cost = StatCalculator.editCost(before, after, parts);
        if (cost > player.dnaBalance()) {
            out.add(new Violation("not_enough_dna", "Needs " + cost + " DNA, you have " + player.dnaBalance()));
        }

        checkSize(after, parts, out);
        return out;
    }

    /** Whether every number in the body is a real, finite value. */
    static boolean finiteNumbers(Genome g) {
        if (!Double.isFinite(g.spineLength())) return false;
        for (SpineSegment s : g.segments())
            if (!Double.isFinite(s.t()) || !Double.isFinite(s.radius()) || !Double.isFinite(s.pitchDeg())) return false;
        for (PartPlacement p : g.parts()) {
            if (!Double.isFinite(p.seg()) || !Double.isFinite(p.angleDeg()) || !Double.isFinite(p.scale())) return false;
            var o = p.offset();
            if (o != null && (!Double.isFinite(o.x()) || !Double.isFinite(o.y()) || !Double.isFinite(o.z()))) return false;
            var sh = p.shape();
            if (!Double.isFinite(sh.length()) || !Double.isFinite(sh.width()) || !Double.isFinite(sh.bend())
                    || !Double.isFinite(sh.pitch()) || !Double.isFinite(sh.yaw()) || !Double.isFinite(sh.roll())) return false;
        }
        return true;
    }

    private static void checkSpine(Genome g, List<Violation> out) {
        List<SpineSegment> segs = g.segments();
        if (segs.size() < MIN_SEGMENTS || segs.size() > MAX_SEGMENTS) {
            out.add(new Violation("bad_spine", "Spine needs 2 to 8 segments"));
            return;
        }
        for (int i = 0; i < segs.size(); i++) {
            SpineSegment s = segs.get(i);
            if (s.radius() <= 0 || s.radius() > 0.75) {
                out.add(new Violation("bad_spine", "Body radius must be above 0 and at most 0.75"));
            }
            if (Math.abs(s.pitchDeg()) > dev.primordia.core.genome.GenomeEdits.MAX_PITCH) {
                out.add(new Violation("bad_spine", "Spine bent too far"));
            }
            if (i > 0 && s.t() <= segs.get(i - 1).t()) {
                out.add(new Violation("bad_spine", "Spine segments must run tail to head"));
            }
        }
        if (g.spineLength() <= 0) out.add(new Violation("bad_spine", "Spine length must be positive"));
    }

    /**
     * Conservative bounding-box estimate so creatures fit Minecraft pathfinding: body radius plus the reach of
     * side parts for width, body plus the longest leg for height, spine plus head/tail parts for length.
     */
    static void checkSize(Genome g, PartLookup parts, List<Violation> out) {
        double[] s = size(g, parts);
        if (s[0] > MAX_WIDTH || s[1] > MAX_HEIGHT || s[2] > MAX_LENGTH) {
            out.add(new Violation(TOO_BIG, String.format(
                    "Too big: %.1f x %.1f x %.1f blocks (max %.0f x %.0f x %.0f)",
                    s[0], s[1], s[2], MAX_WIDTH, MAX_HEIGHT, MAX_LENGTH)));
        }
    }

    public static final String TOO_BIG = "too_big", TOO_MANY = "too_many_parts", SLOT_FULL = "slot_full";

    /** That estimate: width, height and length. */
    public static double[] size(Genome g, PartLookup parts) {
        double radius = g.maxRadius();
        double side = 0, below = 0, ends = 0;
        for (PartPlacement p : g.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null) continue;
            double reach = def.reach() * (def.slot().is(PartSlot.LEG) || def.slot().is(PartSlot.ARM) ? p.reachScale()
                    : p.scale() * Math.max(p.shape().length(), p.shape().width()));
            double a = Math.toRadians(p.angleDeg());
            if (def.slot().is(PartSlot.LEG)) {
                // Legs attach at the side but hang down: mostly height, a little splay sideways.
                below = Math.max(below, reach);
                side = Math.max(side, LEG_SPLAY * reach);
            } else {
                side = Math.max(side, Math.abs(Math.sin(a)) * reach);
            }
            if (p.seg() <= 0.05 || p.seg() >= 0.95) ends = Math.max(ends, Math.abs(Math.cos(a)) * reach * 0.5);
        }
        double width = 2 * (radius + side);
        // A bent spine stands taller (or sags lower) than a straight one.
        double[] rise = dev.primordia.core.anim.CreatureRig.spineRise(g);
        double height = 2 * radius + below + (rise[1] - rise[0]);
        double length = g.spineLength() + 2 * ends;
        return new double[]{width, height, length};
    }
}
