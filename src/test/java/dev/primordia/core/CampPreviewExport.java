package dev.primordia.core;

import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalKind;

import java.util.Map;

/**
 * Dumps the five kinds of rival camp as blocks for the offline preview (tools/town-preview/render.py): a header {@code # name},
 * then {@code x y z block} a line. Arguments name the lands, such as {@code plains swamp crimson_forest}; plains without any.
 */
public final class CampPreviewExport {
    public static void main(String[] a) {
        for (String land : a.length == 0 ? new String[]{"plains"} : a)
            for (RivalKind k : RivalKind.values()) {
                System.out.println("# camp-" + land + "-" + (k.ordinal() + 1) + "-" + k.id());
                for (Map.Entry<CampPlan.Pos, String> e : CampPlan.turned(CampPlan.camp(CampPlan.biome(land), CampPlan.colour(k.ordinal()), 7 + k.ordinal(), CampPlan.Mood.PLAIN, k), 2).entrySet()) // the gap toward the picture
                    System.out.println(e.getKey().x() + " " + e.getKey().y() + " " + e.getKey().z() + " " + e.getValue());
            }
    }
}
