package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.List;

/** How the engines and the ladder rack of a siege camp, a player's or a lord's, are put together, in the order in which the pieces go up. */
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

    private static final List<Part> RAM = ram(), TOWER = tower(), CATAPULT = catapult(), LADDERS = ladders();

    /** So many of the first pieces of {@link CampWork#LADDERS} are the rack alone, with no ladder on it. */
    public static final int RACK = 5;

    public static List<Part> of(CampWork work) {
        return switch (work) {
            case RAM -> RAM;
            case TOWER -> TOWER;
            case CATAPULT -> CATAPULT;
            case LADDERS -> LADDERS;
            default -> List.of();
        };
    }

    private static void wheels(List<Part> out, double ahead, double aside) {
        for (int a : new int[]{-1, 1}) for (int s : new int[]{-1, 1}) out.add(new Part("spruce_planks", a * ahead, 0.45, s * aside, 0.9, 0.9, 0.2));
    }

    /** A log with an iron head, hung under a roof on wheels. */
    private static List<Part> ram() {
        List<Part> out = new ArrayList<>();
        wheels(out, 1.4, 1.2);
        for (int s : new int[]{-1, 1}) out.add(new Part("spruce_log", 0, 0.7, s * 0.95, 4.2, 0.3, 0.3));
        for (int a : new int[]{-1, 1}) for (int s : new int[]{-1, 1}) out.add(new Part("stripped_spruce_log", a * 1.8, 1.8, s * 0.95, 0.25, 2, 0.25));
        out.add(new Part("stripped_oak_log", 0.6, 1.5, 0, 5, 0.55, 0.55));
        out.add(new Part("iron_block", 3.3, 1.5, 0, 0.6, 0.75, 0.75));
        for (int s : new int[]{-1, 1}) out.add(new Part("dark_oak_planks", 0, 2.85, s * 0.75, 4.6, 0.2, 1.5));
        out.add(new Part("brown_wool", 0, 3.05, 0, 4.7, 0.25, 1));
        return List.copyOf(out);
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

    /** A trestle, and two ladders with their feet on the ground that lean on its beam. */
    private static List<Part> ladders() {
        List<Part> out = new ArrayList<>();
        for (int s : new int[]{-1, 1}) out.add(new Part("spruce_log", 0, 0.1, s * 1.25, 1.5, 0.2, 0.25));
        for (int s : new int[]{-1, 1}) out.add(new Part("spruce_log", 0, 1, s * 1.25, 0.2, 1.8, 0.2));
        out.add(new Part("stripped_spruce_log", 0, 1.9, 0, 0.2, 0.2, 2.9));
        double slope = 2.2, length = 3.4, run = 1 / Math.hypot(1, slope), rise = slope * run, up = length / 2 * rise + 0.05, ahead = -0.2 - (1.9 - up) / slope;
        for (int s : new int[]{-1, 1}) {
            for (int r : new int[]{-1, 1}) out.add(new Part("stripped_oak_log", ahead, up, s * 0.6 + r * 0.4, length, 0.12, 0.12, slope));
            for (int k = -3; k <= 3; k++) out.add(new Part("oak_planks", ahead + k * 0.46 * run, up + k * 0.46 * rise, s * 0.6, 0.08, 0.08, 0.7, slope));
        }
        return List.copyOf(out);
    }
}
