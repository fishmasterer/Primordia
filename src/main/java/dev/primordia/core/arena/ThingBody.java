package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaPlan.Spot;
import dev.primordia.core.arena.ArenaThing.Kind;

import java.util.ArrayList;
import java.util.List;

/** Which blocks of an {@link ArenaPlan} an {@link ArenaThing} is made of: what is struck, what falls, and what is put back. */
public final class ThingBody {
    private ThingBody() {}

    /** Every block of it, in the plan's places. Empty for a thing that is only a place, such as a pool or a wind. */
    public static List<Spot> of(ArenaPlan p, ArenaThing t) {
        return switch (t.kind()) {
            case LOG -> find(p, t, 3, -1, 0, "stripped_jungle_log", "pointed_dripstone");
            case SNAPJAW -> find(p, t, 3, -1, 1, "red_mushroom_block", "crimson_nylium", "moss_block", "pointed_dripstone");
            case THIN_ICE -> find(p, t, t.reach(), -1, -1, "ice", "light_blue_stained_glass");
            case SHELF -> find(p, t, t.reach(), -4, 5, "snow_block", "ice", "packed_ice").stream().filter(s -> p.number(s.x(), t.y() - 6, s.z()) == 0).toList(); // not the cliff it hangs from
            case PILLAR -> find(p, t, 3, 0, 16, "packed_ice", "blue_ice");
            case TOOTH -> find(p, t, 3, -1, 10, "dripstone_block", "pointed_dripstone");
            case CRYSTAL -> find(p, t, 5, 0, 6, "pearlescent_froglight", "ochre_froglight", "verdant_froglight", "sea_lantern");
            case CANNON -> find(p, t, 2, 0, 1, "polished_basalt", "blackstone_wall", "dark_oak_slab");
            case BARREL -> find(p, t, 0, 0, 0, "barrel");
            case MAST -> {
                List<Spot> all = new ArrayList<>(find(p, t, 2, 0, 30, "stripped_spruce_log", "ladder"));
                all.addAll(find(p, t, 11, 12, 30, "spruce_log", "white_wool", "light_gray_wool", "dark_oak_planks"));
                yield all;
            }
            case STACK -> find(p, t, (int) (t.reach() * 1.5 + 1), 0, 18, "terracotta", "red_sandstone").stream().toList();
            case BOULDER -> find(p, t, 3, 0, 4, "terracotta", "red_sandstone");
            case CART -> find(p, t, 0, 0, 0, "rail");
            case GONG -> find(p, t, 2, 1, 5, "gold_block", "raw_gold_block");
            case ROOT_WALL -> find(p, t, 7, 0, 8, "dark_oak_wood", "moss_block");
            case HIVE -> find(p, t, 2, -1, 3, "bee_nest", "chain");
            case HEART_ROOT -> find(p, t, 5, -3, 5, "verdant_froglight");
            case SCARECROW -> find(p, t, 2, 0, 4, "spruce_fence", "hay_block", "red_wool", "carved_pumpkin");
            case BALE -> find(p, t, 2, 0, 2, "hay_block");
            case LILY_PAD -> find(p, t, t.reach(), 0, 0, "lime_terracotta", "lime_concrete", "green_concrete");
            case DAM -> find(p, t, 8, -16, 8, "dark_oak_planks", "iron_block", "chain", "dark_oak_log");
            case DRY_GRASS -> find(p, t, t.reach(), -1, 5, "tall_grass");
            case GAS -> find(p, t, 1, -9, 0, "slime_block"); // its vent
            case PEN -> find(p, t, 6, 0, 6, "stripped_spruce_log", "spruce_log", "cobblestone", "stone");
            case BRIDGE -> find(p, t, t.reach(), -4, 0, "spruce_planks", "stripped_spruce_log", "spruce_fence");
            case CLAM -> find(p, t, 7, 0, 6, "purpur_block", "purpur_pillar").stream().filter(s -> s.z() <= t.z() - 2).toList(); // its lid
            case COLUMN -> find(p, t, 3, 0, 20, "prismarine_bricks", "dark_prismarine");
            case HOT_POOL, WIND, TIDE, STONE_FLOOR, QUICKSAND, MUSHROOM, WHEAT, WINDMILL, WATERHOLE, SHADE, FIN, SCREE, CURRENT, AIR -> List.of();
        };
    }

    private static List<Spot> find(ArenaPlan p, ArenaThing t, int wide, int low, int high, String... names) {
        List<Spot> out = new ArrayList<>();
        for (int y = t.y() + low; y <= t.y() + high; y++) for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) {
            if (x * x + z * z > (wide + 0.4) * (wide + 0.4) || p.number(t.x() + x, y, t.z() + z) == 0) continue;
            String b = p.block(t.x() + x, y, t.z() + z), name = b.indexOf('[') < 0 ? b : b.substring(0, b.indexOf('['));
            for (String n : names) if (name.equals(n) || n.equals("terracotta") && name.endsWith("terracotta")) {
                out.add(new Spot(t.x() + x, y, t.z() + z));
                break;
            }
        }
        return out;
    }

    /** Whether it moves when it is set off, and is gone until it is back. The rest stay where they are, or crumble. */
    public static Motion motion(Kind k) {
        return switch (k) {
            case LOG -> Motion.SWING;
            case TOOTH, SHELF, HIVE -> Motion.FALL;
            case MAST, STACK, COLUMN -> Motion.TOPPLE;
            case BARREL, BOULDER, BALE, PEN -> Motion.ROLL;
            case SNAPJAW, CLAM -> Motion.SHUT;
            case LILY_PAD -> Motion.TIP;
            case THIN_ICE, PILLAR, ROOT_WALL, BRIDGE, HEART_ROOT, DAM -> Motion.CRUMBLE;
            default -> Motion.STAY;
        };
    }

    public enum Motion { SWING, FALL, TOPPLE, ROLL, SHUT, TIP, CRUMBLE, STAY }
}
