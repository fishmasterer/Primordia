package dev.primordia.core.tidepool;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The parts a Spawnling can use in the Swim Editor, and the growth step that unlocks each. They are ordinary
 * creature parts, so they keep working on land and stay unlocked after crawling out: finishing the Tide Pool is a
 * head start of a few parts, not a separate part set.
 */
public final class SwimParts {
    private SwimParts() {}

    /** Part id to the growth step that unlocks it (0 = from hatching). Order is the Swim Editor's palette order. */
    public static final Map<String, Integer> UNLOCK_STEP;
    static {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("primordia:fin_tail", 0);
        m.put("primordia:mouth_basic", 0);
        m.put("primordia:eyes_basic", 0);
        m.put("primordia:fin_side", 1);
        m.put("primordia:mouth_filter", 1);
        m.put("primordia:mouth_fangs", 2);
        m.put("primordia:eyes_stalk", 2);
        m.put("primordia:spikes_back", 3);
        m.put("primordia:fin_dorsal", 3);
        m.put("primordia:eyes_compound", 4);
        m.put("primordia:detail_quills", 4);
        UNLOCK_STEP = java.util.Collections.unmodifiableMap(m);
    }

    /** Whether the Swim Editor offers this part at all. */
    public static boolean isSwimPart(String partId) {
        return UNLOCK_STEP.containsKey(partId);
    }

    /** Swim parts unlocked at or before {@code step}. */
    public static Set<String> unlockedAt(int step) {
        Set<String> out = new TreeSet<>();
        UNLOCK_STEP.forEach((id, s) -> { if (s <= step) out.add(id); });
        return out;
    }

    /** Swim parts that {@code step} newly unlocks. */
    public static Set<String> newAt(int step) {
        Set<String> out = new TreeSet<>();
        UNLOCK_STEP.forEach((id, s) -> { if (s == step) out.add(id); });
        return out;
    }

    /** Whether every part of a body is a swim part unlocked by {@code step}: what the Swim Editor may save. */
    public static boolean allowed(Genome g, int step) {
        for (PartPlacement p : g.parts()) {
            Integer s = UNLOCK_STEP.get(p.partId());
            if (s == null || s > step) return false;
        }
        return true;
    }

    /** The body every Spawnling hatches with: a short tadpole with a tail fin, a small mouth and two eyes. */
    public static Genome starter(UUID author, String name) {
        return new Genome(Genome.CURRENT_FORMAT, UUID.randomUUID(), name, author,
                List.of(new SpineSegment(0, 0.15, 0), new SpineSegment(0.6, 0.24, 0), new SpineSegment(1, 0.2, 0)),
                0.8,
                List.of(new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 1.0, false),
                        new PartPlacement("primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 1.0, false),
                        new PartPlacement("primordia:eyes_basic", 0.9, 40, Vec3.ZERO, 1.0, true)),
                new Paint(0x4E8C8A, 0xBFE3D0, 0x1D3436, "belly"), 1, 0);
    }
}
