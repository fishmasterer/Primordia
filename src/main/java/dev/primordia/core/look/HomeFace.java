package dev.primordia.core.look;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartTiers;

/**
 * The starter mouth's own drawing on each sculpted home body: a beak on the birds, mandibles on the ant, a flat wide mouth on the
 * newt. The mouth is the same part on all of them, with the same stats and the same id in every save; only its art differs, as a
 * swimmer's does ({@link SeaFace}): {@code mouth_basic_home_<body>}, drawn by tools/art/redesign/fine_faces.py.
 */
public final class HomeFace {
    private HomeFace() {}

    /** The part that has a drawing for each body. */
    public static final String MOUTH = "primordia:mouth_basic";
    /** The bone every one of these drawings holds, which is how the look knows them: they are made for their head, and sized to it. */
    static final String MARK = "own_face";
    /** The bone of an eating clip that turns the whole head and not a piece of the mouth: a peck, a tug, a gulp. */
    static final String HEAD = "head";

    /** The id of the drawing a body has for the starter mouth. */
    public static String id(String kitId) {
        return MOUTH + kitId.substring(kitId.indexOf(":kit_") + 4);
    }

    /** The same art, with the starter mouth drawn for the home body this creature wears. */
    static ArtLookup art(ArtLookup art, Genome g) {
        String kit = HomeBodies.worn(g);
        if (kit == null) return art;
        String face = id(kit);
        return id -> {
            if (!PartTiers.baseOf(id).equals(MOUTH)) return art.get(id);
            var tier = art.get(PartTiers.id(face, Math.min(PartTiers.FOUND_MAX, PartTiers.tierOf(id))));
            if (tier.isPresent()) return tier;
            var own = art.get(face);
            return own.isPresent() ? own : art.get(id);
        };
    }

    /** Whether this is a mouth drawn for the head it is on. */
    static boolean is(PartArt art) {
        return art.geo().bone(MARK).isPresent();
    }
}
