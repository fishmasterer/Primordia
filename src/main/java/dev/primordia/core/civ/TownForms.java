package dev.primordia.core.civ;

import dev.primordia.core.work.Blueprint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Your own town's buildings in the city-design spec's forms (sections 10 and 12, decision 4): the same houses and
 * ward buildings the rival cities stand in, in the timber look with your biome's wood, turned into blueprints your
 * builders raise block by block. A House fills a 7 x 7 plot; a Granary, Market, Barracks, Workshop, Temple, Playhouse
 * or Works placed in a free ward fills the whole 14 x 14 of it. The Watchtower, the civic objects and the Spire keep their own blueprints.
 *
 * <p>A town picks one of the six looks and a colour when its Hall is placed. A form's palette is then
 * {@code "martial:spruce"}, or {@code "martial:spruce:cyan"} in a colour other than the look's own; the timber look's
 * is just the wood. A town in its land's style ({@link Land}) has the land behind the wood: {@code "martial:birch@desert:cyan"}.
 */
public final class TownForms {
    private TownForms() {}

    /** The woods a town can be built in: the timber look's own and the ones its biome gives (CityKit.biomeWood). */
    public static final List<String> WOODS = List.of("oak", "spruce", "birch", "acacia", "jungle", "mangrove", "dark_oak");
    /** Blueprint ids start with this; they are kept off the Building Plans list. */
    public static final String PREFIX = "primordia:town_form/";
    /** Ends the id of a form that has been looked over. */
    private static final String TIDY = "/tidy";
    /** Storeys of a town's houses and ward buildings. */
    public static final int STOREYS = 2;
    /** Rows of a 7 x 7 house and of a ward. */
    public static final int LOT = CityGrid.LOT, WARD = CityGrid.WARD;
    /** The same seed for every town, so a form's blueprint never changes under an order. */
    static final int SEED = 7;
    /** Storeys of a House raised as far as it goes. */
    public static final int TALL = 3;
    /** How many kinds of House stand side by side. */
    public static final int VARIANTS = 4;
    /** The colours a town may fly: the eight that stay apart on a map and a banner. */
    public static final List<String> COLOURS = dev.primordia.core.tribe.CampPlan.COLOURS;

    /** Whether a kind fills a whole ward when it is placed in a free one. */
    public static boolean wardSized(TownBuilding kind) {
        return switch (kind) {
            case GRANARY, MARKET, BARRACKS, WORKSHOP, TEMPLE, PLAYHOUSE, WORKS -> true;
            default -> false;
        };
    }

    /** Whether a kind has a form on a single plot (the House). */
    public static boolean plotForm(TownBuilding kind) {
        return kind == TownBuilding.HOUSE;
    }

    /**
     * One form: a building in a palette, over a plot or a whole ward. A House also has a {@code variant} (what sets it
     * apart from the house next door, {@link #variantOf}) and its {@code storeys}. A form's blueprint never changes, so
     * a work order can name it: a change to a standing building is a new form with a new id. So one that {@link PlanTidy} has
     * looked over ({@code tidy}: no lamp hangs in the air, no bed is cut in half) is another form than the same without, which
     * stands in towns from before; what is raised now is tidy.
     */
    public record Form(TownBuilding kind, String palette, boolean ward, int variant, int storeys, boolean tidy) {
        public Form(TownBuilding kind, String palette, boolean ward, int variant, int storeys) {
            this(kind, palette, ward, variant, storeys, false);
        }

        /** The blueprint id. The plain two-storey form in a look's own colour keeps the id it always had. */
        public String id() {
            String colour = colourOf(palette), land = landOf(palette);
            return TownForms.id(kind, TownForms.palette(look(palette), woodOf(palette)), ward) + (land.isEmpty() ? "" : "/" + land) + (colour == null ? "" : "/" + colour)
                    + (variant == 0 ? "" : "/v" + variant) + (storeys == STOREYS ? "" : "/s" + storeys) + (tidy ? TIDY : "");
        }

        public Form in(String newPalette) {
            return new Form(kind, newPalette, ward, variant, storeys, tidy);
        }

        public Form raised() {
            return new Form(kind, palette, ward, variant, TALL, tidy);
        }

        /** Whether it is a House that can still take its third storey. */
        public boolean mayRise() {
            return kind == TownBuilding.HOUSE && storeys < TALL;
        }

        public Blueprint blueprint() {
            return TownForms.blueprint(this);
        }
    }

    /** Reads a form's blueprint id; empty for anything that isn't one. */
    public static Optional<Form> parse(String id) {
        if (id == null || !id.startsWith(PREFIX)) return Optional.empty();
        boolean tidy = id.endsWith(TIDY);
        String[] parts = id.substring(PREFIX.length(), id.length() - (tidy ? TIDY.length() : 0)).split("/", -1);
        String style = parts[0];
        int cut = style.indexOf('_');
        Optional<TownBuilding> kind = cut < 0 ? Optional.empty() : TownBuilding.byId(style.substring(0, cut));
        if (kind.isEmpty()) return Optional.empty();
        style = style.substring(cut + 1);
        boolean ward = style.startsWith("ward_");
        if (ward) style = style.substring("ward_".length());
        if (ward ? !wardSized(kind.get()) : !plotForm(kind.get())) return Optional.empty();
        CityKit.Look look = CityKit.Look.HEARTH;
        for (CityKit.Look l : CityKit.Look.values())
            if (l != CityKit.Look.HEARTH && style.startsWith(l.name().toLowerCase(Locale.ROOT) + "_")) look = l;
        String wood = look == CityKit.Look.HEARTH ? style : style.substring(look.name().length() + 1);
        if (!WOODS.contains(wood)) return Optional.empty();
        String colour = null, land = "";
        int variant = 0, storeys = STOREYS;
        for (int i = 1; i < parts.length; i++) {
            if (COLOURS.contains(parts[i])) colour = parts[i];
            else if (Land.named(parts[i]).isPresent()) land = parts[i];
            else if (plotForm(kind.get()) && parts[i].matches("v[1-" + (VARIANTS - 1) + "]")) variant = parts[i].charAt(1) - '0';
            else if (plotForm(kind.get()) && parts[i].equals("s" + TALL)) storeys = TALL;
            else return Optional.empty();
        }
        Form f = new Form(kind.get(), palette(look, wood, land, colour), ward, variant, storeys, tidy);
        return f.id().equals(id) ? Optional.of(f) : Optional.empty(); // one id for one form
    }

    /** What sets a House apart, by its plot: plain, a shopfront, gable to the street, or both; never the same as next door. */
    public static int variantOf(CityPlan.Plot plot) {
        return Math.floorMod(plot.quarter().ordinal() + plot.ex() + 2 * plot.ez(), VARIANTS);
    }

    /** The form a kind takes on a plot. */
    public static Form form(TownBuilding kind, String palette, boolean ward, CityPlan.Plot plot) {
        return new Form(kind, palette, ward, kind == TownBuilding.HOUSE ? variantOf(plot) : 0, STOREYS, true);
    }

    /** The plain form's blueprint id for a kind in a palette, in the look's own colour. */
    public static String id(TownBuilding kind, String palette, boolean ward) {
        CityKit.Look look = look(palette);
        String wood = woodOf(palette);
        String style = look == CityKit.Look.HEARTH ? wood : look.name().toLowerCase(Locale.ROOT) + "_" + wood;
        return PREFIX + kind.id + (ward ? "_ward_" : "_") + style;
    }

    /** A town's palette in its look's own colour: the wood alone in the timber look, else the look and the wood. */
    public static String palette(CityKit.Look look, String wood) {
        if (look == null || look == CityKit.Look.HEARTH) return wood(wood);
        return look.name().toLowerCase(Locale.ROOT) + ":" + wood(wood);
    }

    /** A town's palette in a colour it chose: {@code "martial:spruce:cyan"}. The look's own colour is left out. */
    public static String palette(CityKit.Look look, String wood, String colour) {
        return palette(look, wood, "", colour);
    }

    /** The same on a land ("" for none): {@code "birch@desert"}, {@code "martial:birch@desert:cyan"}. */
    public static String palette(CityKit.Look look, String wood, String land, String colour) {
        CityKit.Look l = look == null ? CityKit.Look.HEARTH : look;
        String w = wood(wood) + (Land.named(land).isPresent() ? "@" + land : "");
        boolean own = colour == null || !COLOURS.contains(colour) || colour.equals(l.defaultColour);
        if (own && l == CityKit.Look.HEARTH) return w;
        return l.name().toLowerCase(Locale.ROOT) + ":" + w + (own ? "" : ":" + colour);
    }

    /** The same palette in another colour (null for the look's own). */
    public static String recoloured(String palette, String colour) {
        return palette(look(palette), woodOf(palette), landOf(palette), colour);
    }

    /** A palette's look: the timber look unless one is named. */
    public static CityKit.Look look(String palette) {
        if (palette == null || palette.indexOf(':') < 0) return CityKit.Look.HEARTH;
        return lookNamed(palette.substring(0, palette.indexOf(':'))).orElse(CityKit.Look.HEARTH);
    }

    /** The look with this name, whatever its case. */
    public static Optional<CityKit.Look> lookNamed(String name) {
        for (CityKit.Look l : CityKit.Look.values()) if (l.name().equalsIgnoreCase(name)) return Optional.of(l);
        return Optional.empty();
    }

    /** A palette's wood. */
    public static String woodOf(String palette) {
        if (palette == null) return wood(null);
        return wood(ground(palette).split("@")[0]);
    }

    /** The name of the land a palette builds for, or "" for its look's own materials. */
    public static String landOf(String palette) {
        if (palette == null) return "";
        String g = ground(palette);
        int at = g.indexOf('@');
        return at < 0 ? "" : Land.named(g.substring(at + 1)).map(Land::name).orElse("");
    }

    /** A palette's wood with its land, if any. */
    private static String ground(String palette) {
        String[] p = palette.split(":");
        return p.length == 1 ? p[0] : p[1];
    }

    /** The colour a palette names, or null for its look's own. */
    public static String colourOf(String palette) {
        String[] p = palette == null ? new String[0] : palette.split(":");
        return p.length == 3 && COLOURS.contains(p[2]) ? p[2] : null;
    }

    /** A palette's kit. */
    public static CityKit kit(String palette) {
        return CityKit.of(look(palette), woodOf(palette), colourOf(palette)).on(Land.named(landOf(palette)).orElse(null));
    }

    /** The palette a town in a biome gets in a look: the look's wood in that biome (spec section 3). */
    public static String paletteIn(String biomeId, CityKit.Look look) {
        return paletteIn(biomeId, look, null);
    }

    public static String paletteIn(String biomeId, CityKit.Look look, String colour) {
        return palette(look, CityKit.biomeWood(biomeId, look), colour);
    }

    /** The palette of a look built for a land, in the land's own wood. */
    public static String paletteOn(String land, CityKit.Look look, String colour) {
        return palette(look, CityKit.landWood(land, look), land, colour);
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
            case PLAYHOUSE -> CityWards.Kind.PLAYHOUSE;
            case WORKS -> CityWards.Kind.WORKS;
            default -> CityWards.Kind.TEMPLE;
        };
    }

    /** The plain forms, by id: the House and each ward-sized kind, in every look and wood. The rest are made when asked for ({@link #parse}). */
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
    static Blueprint blueprint(Form form) {
        return blueprint(form, 1, 0);
    }

    /** The same raised to a level, a House in one of its coats ({@link GrandForms}). What hangs over the street is a row before the first. */
    static Blueprint blueprint(Form form, int level, int coat) {
        TownBuilding kind = form.kind();
        String palette = form.palette();
        boolean ward = form.ward();
        CityKit k = kit(palette);
        CityBuilder.Plan p = new CityBuilder.Plan(64);
        int n = ward ? WARD : LOT;
        // Turned twice, the spec's forms (written front to the south) face north.
        if (ward) CityWards.build(p, k, wardKind(kind), 0, 0, 2, level > 1 ? TALL : STOREYS, SEED);
        else if (level > 1) GrandForms.house(p, new CityBuilder.Frame(0, 0, LOT, 2), k, form, level, coat);
        else CityBuilder.house(p, new CityBuilder.Frame(0, 0, LOT, 2), k, form.storeys(), form.variant() % 2 == 1, form.variant() >= 2, SEED);
        if (ward && level > 1) GrandForms.crown(p, k, kind, level);
        LandShapes.settle(p, k);
        LandShapes.cover(p, k);
        if (form.tidy()) PlanTidy.tidy(p, k, (x, z) -> true);
        else if (!ward && level > 1) PlanTidy.lamps(p, k); // the plain forms keep the blueprint their ids always named
        if (k.land() != null && k.land().marsh()) p = LandShapes.lifted(p, k, n);
        int top = 0, front = !ward && level > 1 ? GrandForms.OVERHANG : 0;
        Map<Long, String> at = new HashMap<>();
        p.forEach((x, y, z, b) -> {
            if (x < 0 || z < -front || x >= n || z >= n || y < 0 || z < 0 && (y < GrandForms.HEADROOM || TownWall.isAir(b))) return;
            at.put(key(x, y, z), b);
        });
        for (long key : at.keySet()) top = Math.max(top, (int) (key >> 32));
        Map<String, String> keys = new LinkedHashMap<>();
        Map<String, Character> chars = new HashMap<>();
        List<List<String>> layers = new ArrayList<>();
        for (int y = 0; y <= top; y++) {
            List<String> rows = new ArrayList<>();
            for (int z = -front; z < n; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < n; x++) {
                    String b = at.get(key(x, y, z));
                    if (b == null && z >= 0 && (y == 1 || y == 2)) b = "air";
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
        String land = landOf(palette);
        String name = (ward ? kind.displayName + " (ward)" : kind.displayName) + ", " + woodOf(palette).replace('_', ' ')
                + (look == CityKit.Look.HEARTH ? "" : ", " + look.displayName) + (land.isEmpty() ? "" : ", " + land);
        Blueprint made = Blueprint.of(level > 1 && !ward ? name + ", level " + level : name, keys, layers, new int[] {n / 2, 0, n / 2 + front});
        return ward ? BuildingLevels.dress(form.id(), made, level) : made;
    }

    /** The plain form of a kind as a blueprint. */
    public static Blueprint blueprint(TownBuilding kind, String palette, boolean ward) {
        return blueprint(new Form(kind, palette, ward, 0, STOREYS));
    }

    static long key(int x, int y, int z) {
        return ((long) y << 32) | ((long) (x & 0xffff) << 16) | (z & 0xffff);
    }
}
