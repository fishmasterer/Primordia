package dev.primordia.core;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalKind;

import java.util.Map;

/**
 * Dumps the five kinds of rival camp as blocks for the offline preview (tools/town-preview/render.py): a header {@code # name},
 * then {@code x y z block} a line. Arguments name the lands, such as {@code plains swamp crimson_forest}; plains without any.
 */
public final class CampPreviewExport {
    public static void main(String[] a) {
        for (Dwelling home : new Dwelling[]{Dwelling.WATER, Dwelling.UNDERGROUND}) for (RivalKind k : RivalKind.values()) if (a.length > 0 && a[0].equals("low")) {
            System.out.println("# " + home.id() + "-" + (k.ordinal() + 1) + "-" + k.id() + "\n! " + Integer.toHexString(CampPlan.paint(k.ordinal())) + " " + Integer.toHexString(CampPlan.accent(k.ordinal())));
            for (var e : CampPlan.turned(CampPlan.low(home, CampPlan.colour(k.ordinal()), 7 + k.ordinal(), k), 2).entrySet())
                System.out.println(e.getKey().x() + " " + e.getKey().y() + " " + e.getKey().z() + " " + e.getValue());
        }
        for (Dwelling home : new Dwelling[]{Dwelling.WATER, Dwelling.UNDERGROUND}) if (a.length > 0 && a[0].equals("low")) {
            System.out.println("# stones-" + home.id() + "\n! " + Integer.toHexString(CampPlan.paint(0)) + " " + Integer.toHexString(CampPlan.accent(0)));
            Map<CampPlan.Pos, String> plan = CampPlan.stones(home, CampPlan.colour(0));
            for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) plan.putIfAbsent(new CampPlan.Pos(x, 0, z), "minecraft:grass_block");
            for (var e : plan.entrySet()) System.out.println(e.getKey().x() + " " + e.getKey().y() + " " + e.getKey().z() + " " + e.getValue());
        }
        if (a.length > 0 && a[0].equals("low")) return;
        for (String land : a.length == 0 ? new String[]{"plains"} : a)
            for (RivalKind k : RivalKind.values()) {
                System.out.println("# camp-" + land + "-" + (k.ordinal() + 1) + "-" + k.id() + "\n! " + Integer.toHexString(CampPlan.paint(k.ordinal())) + " " + Integer.toHexString(CampPlan.accent(k.ordinal())));
                Map<CampPlan.Pos, String> plan = CampPlan.turned(CampPlan.camp(CampPlan.biome(land), CampPlan.colour(k.ordinal()), 7 + k.ordinal(), CampPlan.Mood.PLAIN, k), 2); // the gap toward the picture
                String ground = plan.getOrDefault(new CampPlan.Pos(12, 0, 6), "minecraft:grass_block");
                for (int x = -15; x <= 15; x++) for (int z = -15; z <= 15; z++) plan.putIfAbsent(new CampPlan.Pos(x, 0, z), ground.contains("trodden") ? "minecraft:grass_block" : ground); // the land round it
                for (Map.Entry<CampPlan.Pos, String> e : plan.entrySet())
                    System.out.println(e.getKey().x() + " " + e.getKey().y() + " " + e.getKey().z() + " " + e.getValue());
            }
    }
}
