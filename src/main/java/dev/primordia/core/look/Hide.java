package dev.primordia.core.look;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

/**
 * The material a creature's body is painted in. The texture runs in body space, so it crosses from one box into
 * the next without restarting, and it only ever moves a pixel half a ramp step, so it stays quiet at a distance.
 */
public enum Hide {
    /** Offset rows of small scales with a dark notch under each and a glint on some; cross scutes on the belly. */
    SCALES,
    /** Slanted strands over the whole flank and a soft, plain belly. */
    FUR,
    /** Bare skin: creases where the boxes meet, a few short wrinkles and pale flecks. */
    SMOOTH,
    /** Scutes with dark seams on the back and upper flanks, scales below. */
    PLATES,
    /** Flat leaning panes with bright edges: the living crystal of some other stars' creatures, and never a home one's. */
    FACETS;

    /**
     * The hide for a body. Torso parts decide it when they say what the body is covered in (a shell or plates mean
     * plates, fur or a ruff mean fur, fins mean smooth skin); otherwise the species' seed picks one, so every member
     * of a species wears the same hide.
     */
    public static Hide of(Genome g, long seed) {
        boolean fins = false;
        for (PartPlacement p : g.parts()) {
            String id = p.partId();
            if (id.endsWith(":body_shell") || id.endsWith(":torso_shell") || id.endsWith(":body_plates") || id.endsWith(":torso_segments")
                    || id.contains(":cinder_hide") || id.contains(":slag_plates")) {
                return PLATES;
            }
            if (id.endsWith(":back_crystals") || id.endsWith(":leg_shard")) return FACETS;
            if (id.endsWith(":head_mane") || id.endsWith(":leg_hoof") || id.endsWith(":arm_knuckle") || id.endsWith(":mouth_muzzle")) return FUR;
            if (id.endsWith(":leg_tentacle") || id.endsWith(":arm_tentacle") || id.endsWith(":mouth_tendrils")) return SMOOTH;
            if (id.endsWith(":body_fur") || id.endsWith(":torso_ruff")) return FUR;
            if (id.contains(":fin_") || id.endsWith(":mouth_filter")) fins = true;
        }
        if (fins) return SMOOTH;
        double h = Quirks.hash(seed, 21, 0, 0);
        return h < 0.38 ? SCALES : h < 0.72 ? FUR : h < 0.92 ? SMOOTH : PLATES;
    }
}
