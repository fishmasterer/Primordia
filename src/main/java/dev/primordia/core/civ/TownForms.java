package dev.primordia.core.civ;

import dev.primordia.core.work.Blueprint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Your own town's buildings in the city-design spec's forms (sections 10 and 12, decision 4): the same houses and
 * ward buildings the rival cities stand in, in the timber look with your biome's wood, turned into blueprints your
 * builders raise block by block. A House fills a 7 x 7 plot; a Granary, Market, Barracks, Workshop or Temple placed in
 * a free ward fills the whole 14 x 14 of it. The Watchtower and the Spire keep their own blueprints.
 *
 * <p>A town may swap the timber look for a trait's (Merchant, Devout, Martial, Builder or Hermit: its stone, plaster
 * and roofs). A form's palette is then {@code "martial:spruce"}; the timber look's is just the wood, as before.
 */
public final class TownForms {
    private TownForms() {}

    /** The woods a town can be built in: the timber look's own and the ones its biome gives (CityKit.biomeWood). */
    public static final List<String> WOODS = List.of("oak", "spruce", "birch", "acacia", "jungle", "mangrove", "dark_oak");
    /** Blueprint ids start with this; they are kept off the Building Plans list. */
    public static final String PREFIX = "primordia:town_form/";
    /** Storeys of a town's houses and ward buildings. */
    public static final int STOREYS = 2;
    /** Rows of a 7 x 7 house and of a ward. */
    public static final int LOT = CityGrid.LOT, WARD = CityGrid.WARD;
    /** The same seed for every town, so a form's blueprint never changes under an order. */
    static final int SEED = 7;

    /** Whether a kind fills a whole ward when it is placed in a free one. */
    public static boolean wardSized(TownBuilding kind) {
        return switch (kind) {
            case GRANARY, MARKET, BARRACKS, WORKSHOP, TEMPLE -> true;
            default -> false;
        };
    }

    /** Whether a kind has a form on a single plot (the House). */
    public static boolean plotForm(TownBuilding kind) {
        return kind == TownBuilding.HOUSE;
    }

    /** The form's blueprint id for a kind in a palette (a wood for the timber look, else "look:wood"). */
    public static String id(TownBuilding kind, String palette, boolean ward) {
        CityKit.Look look = look(palette);
        String wood = woodOf(palette);
        String style = look == CityKit.Look.HEARTH ? wood : look.name().toLowerCase(java.util.Locale.ROOT) + "_" + wood;
        return PREFIX + kind.id + (ward ? "_ward_" : "_") + style;
    }

    /** A town's palette: the wood alone in the timber look, else the look and the wood. */
    public static String palette(CityKit.Look look, String wood) {
        if (look == null || look == CityKit.Look.HEARTH) return wood(wood);
        return look.name().toLowerCase(java.util.Locale.ROOT) + ":" + wood(wood);
    }

    /**
     * The looks a town may build in: always the timber look, and a trait's once the town holds a city of that trait
     * (it learns their builders' ways).
     */
    public static java.util.List<CityKit.Look> looksOpen(java.util.Collection<dev.primordia.core.civ.rival.RivalTrait> held) {
        java.util.List<CityKit.Look> out = new ArrayList<>();
        out.add(CityKit.Look.HEARTH);
        for (CityKit.Look l : CityKit.Look.values())
            if (l != CityKit.Look.HEARTH && held.stream().anyMatch(t -> CityKit.Look.of(t) == l)) out.add(l);
        return out;
    }

    /** A palette's look: the timber look unless one is named. */
    public static CityKit.Look look(String palette) {
        if (palette == null || palette.indexOf(':') < 0) return CityKit.Look.HEARTH;
        String name = palette.substring(0, palette.indexOf(':')).toUpperCase(java.util.Locale.ROOT);
        for (CityKit.Look l : CityKit.Look.values()) if (l.name().equals(name)) return l;
        return CityKit.Look.HEARTH;
    }

    /** A palette's wood. */
    public static String woodOf(String palette) {
        return wood(palette == null ? null : palette.substring(palette.indexOf(':') + 1));
    }

    /** A palette's kit. */
    public static CityKit kit(String palette) {
        return CityKit.of(look(palette), woodOf(palette), null);
    }

    /** The palette a town in a biome gets in a look: the look's wood in that biome (spec section 3). */
    public static String paletteIn(String biomeId, CityKit.Look look) {
        return palette(look, CityKit.biomeWood(biomeId, look));
    }

    /** A known wood, or the timber look's own. */
    public static String wood(String wood) {
        return wood != null && WOODS.contains(wood) ? wood : CityKit.Look.HEARTH.defaultWood;
    }

    static CityWards.Kind wardKind(TownBuilding kind) {
        return switch (kind) {
            case GRANARY -> CityWards.Kind.GRANARY;
            case MARKET -> CityWards.Kind.MARKET_HALL;
            case BARRACKS -> CityWards.Kind.BARRACKS;
            case WORKSHOP -> CityWards.Kind.WORKSHOP;
            default -> CityWards.Kind.TEMPLE;
        };
    }

    /** Every form, by id: the House and each ward-sized kind, in every wood. */
    public static Map<String, Blueprint> all() {
        Map<String, Blueprint> out = new LinkedHashMap<>();
        for (CityKit.Look look : CityKit.Look.values())
            for (String w : WOODS)
                for (TownBuilding kind : TownBuilding.values()) {
                    String pal = palette(look, w);
                    if (plotForm(kind)) out.put(id(kind, pal, false), blueprint(kind, pal, false));
                    if (wardSized(kind)) out.put(id(kind, pal, true), blueprint(kind, pal, true));
                }
        return out;
    }

    /**
     * A form as a blueprint, its front on the first row (north, unturned) as blueprints have it, anchored on the
     * middle of its ground layer. The ground layer is part of it; grass and flowers on the two layers above are
     * cleared where the form leaves the ground open.
     */
    public static Blueprint blueprint(TownBuilding kind, String palette, boolean ward) {
        CityKit k = kit(palette);
        CityBuilder.Plan p = new CityBuilder.Plan(64);
        int n = ward ? WARD : LOT;
        // Turned twice, the spec's forms (written front to the south) face north.
        if (ward) CityWards.build(p, k, wardKind(kind), 0, 0, 2, STOREYS, SEED);
        else CityBuilder.house(p, new CityBuilder.Frame(0, 0, LOT, 2), k, STOREYS, false, SEED);
        int top = 0;
        Map<Long, String> at = new HashMap<>();
        p.forEach((x, y, z, b) -> {
            if (x < 0 || z < 0 || x >= n || z >= n || y < 0) return;
            at.put(key(x, y, z), b);
        });
        for (long key : at.keySet()) top = Math.max(top, (int) (key >> 32));
        Map<String, String> keys = new LinkedHashMap<>();
        Map<String, Character> chars = new HashMap<>();
        List<List<String>> layers = new ArrayList<>();
        for (int y = 0; y <= top; y++) {
            List<String> rows = new ArrayList<>();
            for (int z = 0; z < n; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < n; x++) {
                    String b = at.get(key(x, y, z));
                    if (b == null && (y == 1 || y == 2)) b = "air";
                    if (b == null) { row.append(' '); continue; }
                    Character c = chars.get(b);
                    if (c == null) {
                        c = (char) (0x100 + chars.size());
                        chars.put(b, c);
                        keys.put(String.valueOf(c), b);
                    }
                    row.append(c);
                }
                rows.add(row.toString());
            }
            layers.add(rows);
        }
        CityKit.Look look = look(palette);
        String name = (ward ? kind.displayName + " (ward)" : kind.displayName) + ", " + woodOf(palette).replace('_', ' ')
                + (look == CityKit.Look.HEARTH ? "" : ", " + look.displayName);
        return Blueprint.of(name, keys, layers, new int[] {n / 2, 0, n / 2});
    }

    static long key(int x, int y, int z) {
        return ((long) y << 32) | ((long) (x & 0xffff) << 16) | (z & 0xffff);
    }
}
