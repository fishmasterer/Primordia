package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.List;

/** How the engines of a siege camp, a player's or a lord's, are put together, in the order in which the pieces go up. */
public final class CampModels {
    private CampModels() {}

    /** Where the fire and then each tent stands: how far behind the fire, and how far aside. */
    public static final List<int[]> TENTS = List.of(new int[]{0, 0}, new int[]{8, 0}, new int[]{0, 9}, new int[]{0, -9}, new int[]{7, 8}, new int[]{7, -8});

    /**
     * One piece: a block stretched to a size, with its middle so far ahead (towards the wall), up from the ground and aside.
     *
     * @param tilt how steeply its length goes up towards its front, 0 for level
     */
    public record Part(String block, double ahead, double up, double aside, double length, double height, double width, double tilt) {
        Part(String block, double ahead, double up, double aside, double length, double height, double width) {
            this(block, ahead, up, aside, length, height, width, 0);
        }
    }

    private static final List<Part> TOWER = tower(), CATAPULT = catapult();

    public static List<Part> of(CampWork work) {
        return switch (work) {
            case TOWER -> TOWER;
            case CATAPULT -> CATAPULT;
            default -> List.of();
        };
    }

    private static void wheels(List<Part> out, double ahead, double aside) {
        for (int a : new int[]{-1, 1}) for (int s : new int[]{-1, 1}) out.add(new Part("spruce_planks", a * ahead, 0.45, s * aside, 0.9, 0.9, 0.2));
    }

    /** Three floors on wheels, as high as a wall, with hides before them. */
    private static List<Part> tower() {
        List<Part> out = new ArrayList<>();
        wheels(out, 1.4, 1.6);
        out.add(new Part("spruce_planks", 0, 0.9, 0, 3.2, 0.3, 3.2));
        for (int a : new int[]{-1, 1}) for (int s : new int[]{-1, 1}) out.add(new Part("spruce_log", a * 1.4, 5, s * 1.4, 0.35, 8, 0.35));
        for (int f = 1; f <= 3; f++) out.add(new Part("spruce_planks", 0, 0.9 + f * 2.6, 0, 3, 0.2, 3));
        for (int f = 0; f < 3; f++) out.add(new Part("brown_wool", 1.65, 2.2 + f * 2.6, 0, 0.15, 2.4, 3.1));
        for (int s : new int[]{-1, 1}) out.add(new Part("dark_oak_planks", 0, 4.8, s * 1.65, 2.8, 7, 0.12));
        out.add(new Part("oak_planks", 1.7, 9.6, 0, 0.15, 1.8, 2.4)); // the bridge, still up
        return List.copyOf(out);
    }

    /** A frame on wheels with a long arm, and a stone in its cup. */
    private static List<Part> catapult() {
        List<Part> out = new ArrayList<>();
        wheels(out, 1.3, 1.2);
        for (int s : new int[]{-1, 1}) out.add(new Part("spruce_log", 0, 0.7, s * 0.9, 3.8, 0.35, 0.35));
        for (int a : new int[]{-1, 1}) out.add(new Part("spruce_log", a * 1.6, 0.7, 0, 0.35, 0.3, 1.6));
        for (int s : new int[]{-1, 1}) out.add(new Part("stripped_spruce_log", 0.4, 1.8, s * 0.9, 0.35, 2.2, 0.3));
        out.add(new Part("stripped_spruce_log", 0.4, 2.8, 0, 0.35, 0.35, 2.1));
        out.add(new Part("stripped_oak_log", -0.5, 1.8, 0, 3.6, 0.25, 0.25, 0.6));
        out.add(new Part("cobblestone", -2, 1.1, 0, 0.6, 0.6, 0.6));
        return List.copyOf(out);
    }
}
