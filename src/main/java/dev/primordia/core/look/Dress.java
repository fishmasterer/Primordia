package dev.primordia.core.look;

import java.util.Locale;
import java.util.UUID;

/**
 * What a tribe's people paint on themselves and wear (docs/kin-look.md): a job's body paint and cloth, marks of skill, and war
 * paint. It is worked out for each texel from where that lies on the creature ({@link DressPainter}), so it follows any shape.
 * Only a look: it changes no number.
 *
 * @param job   what they do, as they are dressed for it
 * @param skill how good they are at it, 0 to 3
 * @param war   whether the tribe is at arms: war paint goes on
 * @param cloth the tribe's own colour, 0xRRGGBB, on hems, stripes and sashes
 * @param paint what they paint their hide with
 * @param face  what sets this one apart from its kin, born to it ({@link #face(UUID)}); 0 for a body as its species is
 */
public record Dress(Job job, int skill, boolean war, int cloth, int paint, int face) {
    public Dress(Job job, int skill, boolean war, int cloth, int paint) { this(job, skill, war, cloth, paint, 0); }

    /** The same clothes on someone with this face. */
    public Dress with(int face) { return on() ? new Dress(job, skill, war, cloth, paint, face) : this; }

    public enum Job {
        /** In no tribe: wears nothing. */
        NONE,
        /** Between jobs, or in one with no clothes of its own. */
        PLAIN, GATHERER, HUNTER, BUILDER, GUARD, TRADER, HEALER, CHIEF,
        /** Who leads a city's troops on the roads, and who rules a civilization: in a cloak ({@link dev.primordia.core.anim.Cloak}), a ruler with a crown. */
        LORD, RULER;

        /** By a role's id; anything without clothes of its own is dressed plainly. */
        public static Job of(String role) {
            for (Job j : values()) if (j != NONE && j.name().toLowerCase(Locale.ROOT).equals(role)) return j;
            return PLAIN;
        }
    }

    public static final Dress NONE = new Dress(Job.NONE, 0, false, 0, 0);

    /** Chalk, soot, red earth and woad: what paint is made of. */
    public static final int CHALK = 0xEFE4C6, SOOT = 0x2B2426, OCHRE = 0xB2452A, WOAD = 0x3F74A8, YELLOW = 0xD9A02E;
    private static final int[] PIGMENTS = {CHALK, OCHRE, WOAD, YELLOW, SOOT};

    /** Dressed in the colours of a tribe, with paint that shows on this hide. */
    public static Dress of(Job job, int skill, boolean war, int tribe, int hide) {
        return new Dress(job, Math.max(0, Math.min(3, skill)), war, tribe & 0xFFFFFF, paintOn(hide, tribe));
    }

    /** Markings of the face and of the back, a keepsake worn, the shade of the hide, and the size. */
    static final int MARKS = 7, BACKS = 4, KEEPSAKES = 4, SHADES = 4, SIZES = 5;

    /** The face someone is born with, never 0: from their id, so it needs no saving and is the same wherever they are drawn. */
    public static int face(UUID who) {
        long h = who.getMostSignificantBits() * 0x9E3779B97F4A7C15L ^ who.getLeastSignificantBits();
        h = (h ^ h >>> 31) * 0x94D049BB133111EBL;
        return 1 + (int) Long.remainderUnsigned(h ^ h >>> 29, MARKS * BACKS * KEEPSAKES * SHADES * SIZES);
    }

    /** One of a face's traits: 0 for the marking of the face, 1 of the back, 2 the keepsake, 3 the shade, 4 the size. */
    int trait(int which) {
        if (face == 0) return 0;
        int f = face - 1;
        int[] of = {MARKS, BACKS, KEEPSAKES, SHADES, SIZES};
        for (int i = 0; i < which; i++) f /= of[i];
        return f % of[which];
    }

    /** How big they are drawn beside their kin: up to a twelfth smaller or bigger. Only drawn so; their body is their species'. */
    public double size() { return face == 0 ? 1 : 0.92 + 0.04 * trait(4); }

    /** Whether they wear a cloak and no paint, as lords and rulers do. */
    public boolean noble() { return job == Job.LORD || job == Job.RULER; }

    public boolean on() { return job != Job.NONE; }

    /** The tribe's colour where it stands out on a hide, or else the pigment that does. */
    static int paintOn(int hide, int tribe) {
        if (apart(hide, tribe) > 0.42) return tribe & 0xFFFFFF;
        int best = CHALK;
        for (int p : PIGMENTS) if (apart(hide, p) > apart(hide, best) + 0.08) best = p;
        return best;
    }

    /** The colour a tribe wears: the second colour of its people's hide, or a pigment where that is lost on the first. */
    public static int tribeColour(int base, int accent) {
        return apart(base, accent) > 0.25 ? accent & 0xFFFFFF : paintOn(base, base);
    }

    /** How different two colours look, 0 to about 1: by lightness more than by hue. */
    static double apart(int a, int b) {
        double dr = ((a >> 16 & 255) - (b >> 16 & 255)) / 255.0, dg = ((a >> 8 & 255) - (b >> 8 & 255)) / 255.0, db = ((a & 255) - (b & 255)) / 255.0;
        double l = 0.3 * dr + 0.59 * dg + 0.11 * db;
        return Math.sqrt(l * l * 1.6 + (dr * dr + dg * dg + db * db) / 3 * 0.6);
    }

    /** As one number for the network: job, skill, war, and the tribe's colour in 5 bits a channel. 0 is no dress. */
    public static int pack(Job job, int skill, boolean war, int tribe) {
        return job == Job.NONE ? 0 : job.ordinal() << 20 | Math.max(0, Math.min(3, skill)) << 18 | (war ? 1 << 17 : 0)
                | (tribe >> 19 & 31) << 10 | (tribe >> 11 & 31) << 5 | tribe >> 3 & 31;
    }

    /** What {@link #pack} made, on a creature with this hide. */
    public static Dress unpack(int bits, int hide) {
        int job = bits >> 20 & 15, r = bits >> 10 & 31, g = bits >> 5 & 31, b = bits & 31;
        if (job == 0 || job >= Job.values().length) return NONE;
        return of(Job.values()[job], bits >> 18 & 3, (bits >> 17 & 1) != 0, (r << 3 | r >> 2) << 16 | (g << 3 | g >> 2) << 8 | b << 3 | b >> 2, hide);
    }
}
