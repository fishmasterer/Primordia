package dev.primordia.core.tribe;

import dev.primordia.core.work.Blueprint;

import java.util.Map;
import java.util.Optional;

/**
 * The huts of a tribe on the sea floor (docs/low-tribes.md): each is its land hut, cell for cell, in coral, shell and kelp
 * mats, with water in every gap. So it has the same footprint and does the same work.
 */
public final class ReefHut {
    private ReefHut() {}

    private static final String END = "_reef", WET = "waterlogged=true";
    private static final Map<String, String> OPPOSITE = Map.of("north", "south", "south", "north", "east", "west", "west", "east");

    /** Whether this hut can be built in water. Nothing smokes there. */
    public static boolean may(HutKind k) { return !k.old() && k != HutKind.SMOKE_RACK; }

    /** The blueprint id of this hut in the sea. */
    public static String id(HutKind k) { return "primordia:" + k.id() + END; }

    /** The hut a blueprint id stands for in the sea, if it is one of these. */
    public static Optional<HutKind> kind(String id) {
        return id != null && id.endsWith(END) ? HutKind.parse(id.substring(0, id.length() - END.length())).filter(k -> may(k) && id(k).equals(id)) : Optional.empty();
    }

    /** The land hut {@code land} rebuilt for the sea. */
    public static Blueprint of(HutKind k, Blueprint land) {
        String coral = "minecraft:" + switch (k) {
            case LARDER -> "horn";
            case WATCH_POST -> "fire";
            case MENDER -> "bubble";
            case DRUM_CIRCLE -> "brain";
            default -> "tube";
        } + "_coral_block";
        return land.withBlocks("Reef " + k.title(), p -> block(p, coral));
    }

    private static String block(Blueprint.Placement p, String coral) {
        String facing = Blueprint.states(p.block()).getOrDefault("facing", "north");
        return switch (p.id()) {
            case Blueprint.AIR, "primordia:hut_hanging", "primordia:tribe_pennant" -> "minecraft:water"; // cloth hangs in the wind
            case "primordia:hut_post" -> coral;
            case "primordia:hut_wall" -> p.y() == 0 ? "minecraft:dried_kelp_block" : "minecraft:cut_sandstone";
            case "primordia:hut_roof", "primordia:hut_roof_corner" -> // a ribbed shell; a stair's back is the roof's inside
                    "minecraft:" + (Math.floorMod(p.x() + p.z(), 3) == 0 ? "cherry" : "smooth_quartz") + "_stairs[facing=" + OPPOSITE.get(facing) + ",half=bottom," + WET + "]";
            case "primordia:hut_roof_top" -> "minecraft:smooth_quartz_slab[type=bottom," + WET + "]";
            case "primordia:hut_peak", "primordia:hut_brazier", "minecraft:campfire" -> "minecraft:sea_lantern";
            case "primordia:hut_floor" -> "minecraft:prismarine_bricks";
            case "primordia:hut_rail" -> "minecraft:bamboo_fence[" + WET + "]";
            case "primordia:straw_bed" -> "primordia:kelp_bed[" + WET + "]";
            case "primordia:hut_emblem", "primordia:hut_drum", "primordia:weapon_wall", "primordia:food_basket", "minecraft:ladder" -> with(p.block());
            default -> p.block();
        };
    }

    private static String with(String block) {
        return block.endsWith("]") ? block.substring(0, block.length() - 1) + "," + WET + "]" : block + "[" + WET + "]";
    }
}
