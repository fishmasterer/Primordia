package dev.primordia.core.planetgen;

import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Dressing.Band;
import dev.primordia.core.terrain.Dressing.Patch;
import dev.primordia.core.terrain.Dressing.Shape;
import dev.primordia.core.terrain.Dressing.Thing;
import dev.primordia.core.terrain.Land;
import dev.primordia.core.terrain.StampField;
import dev.primordia.core.terrain.TerrainScript;
import dev.primordia.core.terrain.TerrainScript.Fill;
import dev.primordia.core.terrain.TerrainScript.Kind;
import dev.primordia.core.terrain.TerrainScript.Layer;
import dev.primordia.core.terrain.TerrainScript.Pad;
import dev.primordia.core.terrain.TerrainScript.Paint;
import dev.primordia.core.terrain.TerrainScript.Zone;

import java.util.ArrayList;
import java.util.List;

/**
 * A planet being rolled: a look ({@link PlanetLooks}) writes itself on one of these, each number it gives being the
 * middle of a range the planet's own seed picks from.
 */
final class Draft {
    /** The colours a planet is made in: its ground, what is under it, its cliffs' bands, a dark and a light accent. */
    record Palette(String name, String top, String under, String dark, String light, List<Band> bands) {}

    /** Where pilots land: the same three spots on every rolled planet, inside its charted edge. */
    static final int[][] ZONES = {{0, 0}, {500, 400}, {-600, -300}};
    static final int PAD = 16, EASE = 28;

    final long seed;
    private long h;
    Palette palette;
    int sky, fog;
    String fluid = "minecraft:air";
    int sea = Dressing.NO_SEA;
    double rough = 0.35;
    private double low = 56, mid = 70, high = 100, hills = 5, warp = 24, peaks, range, terrace;
    private int scale = 260;
    private final List<Layer> layers = new ArrayList<>();
    private final List<Patch> patches = new ArrayList<>();
    private final List<Thing> things = new ArrayList<>();
    private String steep = Dressing.BANDS, bed = "";
    private double slope = 1.1;
    private int mark = -1;
    private double markMin, markMax, markRelief;

    Draft(long seed) {
        this.seed = seed;
        this.h = StampField.mix(seed ^ 0x6A09E667F3BCC909L);
    }

    double roll() {
        h = StampField.mix(h + 0x9E3779B97F4A7C15L);
        return (h >>> 11) * 0x1.0p-53;
    }

    /** A number near {@code v}, up to a share {@code spread} either way. */
    double about(double v, double spread) {
        return v * (1 - spread + 2 * spread * roll());
    }

    <T> T pick(List<T> of) {
        return of.get((int) (roll() * of.size()));
    }

    static String id(String block) {
        return block.isEmpty() || block.equals(Dressing.BANDS) || block.indexOf(':') >= 0 ? block : "minecraft:" + block;
    }

    /** The plain ground: hollows, middle and swells in blocks, and how wide a swell is. */
    Draft land(double low, double mid, double high, int scale) {
        double shift = (roll() - 0.5) * 6;
        this.low = low + shift;
        this.mid = mid + shift;
        this.high = mid + shift + about(high - mid, 0.25);
        this.scale = (int) about(scale, 0.25);
        return this;
    }

    Draft hills(double height, double warp) {
        hills = about(height, 0.35);
        this.warp = about(warp, 0.3);
        return this;
    }

    Draft peaks(double height, double range) {
        peaks = about(height, 0.25);
        this.range = Math.min(1, about(range, 0.2));
        return this;
    }

    Draft terrace(double step) {
        terrace = Math.round(about(step, 0.3));
        return this;
    }

    Draft sea(String fluid, int level) {
        this.fluid = id(fluid);
        this.sea = level;
        return this;
    }

    Draft bed(String block) {
        bed = id(block);
        return this;
    }

    Draft steep(String block, double slope) {
        steep = id(block);
        this.slope = slope;
        return this;
    }

    /** Patches of a block; of what lies under the ground where that block is already the ground. */
    Draft patch(String block, double share, int scale) {
        if (id(block).equals(id(palette.top()))) block = palette.under();
        patches.add(new Patch(id(block), "", Math.min(0.9, about(share, 0.3)), (int) Math.max(4, about(scale, 0.3))));
        return this;
    }

    /** A patch lying where a layer's stamps are. */
    Draft patchOn(String layer, String block) {
        patches.add(new Patch(id(block), layer, 0.75, 22));
        return this;
    }

    Draft thing(Shape shape, String body, String accent, double count, int min, int max) {
        return grove(shape, body, accent, count, min, max, 1, 0);
    }

    Draft grove(Shape shape, String body, String accent, double count, int min, int max, double field, int scale) {
        things.add(new Thing(shape.name().toLowerCase(java.util.Locale.ROOT) + " " + things.size(), shape, id(body), id(accent), about(count, 0.3), min, max, field, scale, false));
        return this;
    }

    Draft wet(Shape shape, String body, String accent, double count, int min, int max) {
        things.add(new Thing("sea " + things.size(), shape, id(body), id(accent), about(count, 0.3), min, max, 0.6, 60, true));
        return this;
    }

    /** One layer of stamps, being described. */
    final class Stamps {
        private final String name;
        private final Kind kind;
        private final int cell;
        private final double chance;
        private double min, max, relief, maxRelief, bias = 1.4, wobble, width, field = 1;
        private int fieldScale;
        private final List<Paint> paints = new ArrayList<>();
        private Fill fill;

        Stamps(String name, Kind kind, int cell, double chance) {
            this.name = name;
            this.kind = kind;
            this.cell = cell;
            this.chance = chance;
        }

        Stamps size(double min, double max, double relief, double maxRelief) {
            double k = about(1, 0.25);
            this.min = min * k;
            this.max = max * k;
            this.relief = about(relief, 0.2);
            this.maxRelief = about(maxRelief, 0.2);
            return this;
        }

        Stamps wobble(double w) {
            wobble = Math.min(0.4, about(w, 0.3));
            return this;
        }

        Stamps width(double w) {
            width = about(w, 0.3);
            return this;
        }

        Stamps field(double share, int scale) {
            field = Math.min(1, about(share, 0.25));
            fieldScale = (int) about(scale, 0.25);
            return this;
        }

        Stamps paint(Zone zone, String block, int depth, double cover) {
            paints.add(new Paint(zone, id(block), depth, cover));
            return this;
        }

        /** A bowl's lake; a world without air has none. */
        Stamps fill(String block, double share) {
            fill = new Fill(id(block), share);
            return this;
        }

        Draft lay() {
            double reach = max * kind.reach * (kind.line() ? 1 : 1 + wobble);
            layers.add(new Layer(name, kind, (int) Math.max(about(cell, 0.2), reach + 4), Math.min(0.95, about(chance, 0.25)), min, max, bias, relief, maxRelief,
                    wobble, width, field, fieldScale, paints, fill));
            return Draft.this;
        }

        /** Lays it, and stands one of this size and height in sight of every landing pad. */
        Draft landmark(double small, double large, double height) {
            mark = layers.size();
            markMin = small;
            markMax = large;
            markRelief = height;
            return lay();
        }
    }

    Stamps stamps(String name, Kind kind, int cell, double chance) {
        return new Stamps(name, kind, cell, chance);
    }

    /** How far from a pad's centre a landmark of this radius stands: clear of the pad's edge, and close enough to see. */
    static double markDistance(double radius, double roll) {
        return PAD + EASE + radius * 1.25 + 8 + 22 * roll;
    }

    RolledPlanet done(String kind, String look, Climate climate, boolean air) {
        List<Pad> pads = new ArrayList<>();
        List<TerrainScript.Set> set = new ArrayList<>();
        for (int[] zone : ZONES) {
            pads.add(new Pad(zone[0], zone[1], PAD, EASE, sea > Dressing.NO_SEA ? sea + 3 : -40));
            if (mark < 0) continue;
            double radius = markMin + (markMax - markMin) * roll(), away = markDistance(radius, roll()), turn = roll() * Math.PI * 2;
            set.add(new TerrainScript.Set(mark, zone[0] + (int) (Math.cos(turn) * away), zone[1] + (int) (Math.sin(turn) * away), radius, about(markRelief, 0.2)));
        }
        Land land = new Land(seed, low, mid, high, scale, hills, Math.max(24, scale / 5), warp, peaks, range, terrace);
        Dressing dressing = new Dressing(id(palette.top()), id(palette.under()), bed, sea, patches, steep, slope, palette.bands(), things);
        return new RolledPlanet(seed, kind, look, palette.name(), climate, air, sky, fog, "minecraft:stone", fluid, sea, rough,
                new TerrainScript(layers, pads, set, land, dressing));
    }
}
