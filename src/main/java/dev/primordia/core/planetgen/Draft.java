package dev.primordia.core.planetgen;

import dev.primordia.core.galaxy.PlanetSky;
import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Dressing.Band;
import dev.primordia.core.terrain.Dressing.Patch;
import dev.primordia.core.terrain.Dressing.Shape;
import dev.primordia.core.terrain.Dressing.Thing;
import dev.primordia.core.terrain.Land;
import dev.primordia.core.terrain.LandForm;
import dev.primordia.core.terrain.Region;
import dev.primordia.core.terrain.StampField;
import dev.primordia.core.terrain.TerrainScript;
import dev.primordia.core.terrain.TerrainScript.Fill;
import dev.primordia.core.terrain.TerrainScript.Kind;
import dev.primordia.core.terrain.TerrainScript.Layer;
import dev.primordia.core.terrain.TerrainScript.Pad;
import dev.primordia.core.terrain.TerrainScript.Paint;
import dev.primordia.core.terrain.TerrainScript.Zone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A planet being rolled: a look ({@link PlanetLooks}) writes itself on one of these, each number it gives being the
 * middle of a range the planet's own seed picks from.
 */
final class Draft {
    /** The colours a planet is made in: its ground, what is under it, its cliffs' bands, a dark and a light accent. */
    record Palette(String name, String top, String under, String dark, String light, List<Band> bands) {}

    /** Where pilots land: the same three spots on every rolled planet, inside its charted edge. */
    static final int[][] ZONES = LandForm.LANDING;
    static final int PAD = 16, EASE = 28;
    /** How much wider a region's patches are than its look says: a few minutes' walk each, and a handful to a planet. */
    private static final double WIDE = 1.7;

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
    private List<Patch> patches = new ArrayList<>();
    private List<Thing> things = new ArrayList<>();
    private final List<Region> regions = new ArrayList<>();
    /** What each region was made with, for a planet of another look to make it again in its own air. */
    private final List<Made> made = new ArrayList<>();

    private record Made(Palette colours, int[] air, double lean) {}

    /** The land forms this look's planets are dealt from: plain, and those its look lists. */
    private final List<LandForm.Kind> forms = new ArrayList<>(List.of(LandForm.Kind.PLAIN));
    /** The one it was dealt. */
    LandForm.Kind form = LandForm.Kind.PLAIN;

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

    /** The land forms that go with this look ({@link LandForm}), beside plain ground. */
    Draft forms(LandForm.Kind... kinds) {
        for (LandForm.Kind k : kinds) if (!forms.contains(k)) forms.add(k);
        return this;
    }

    /** Plain first, then the look's own, in the order it gave them. */
    List<LandForm.Kind> forms() {
        return List.copyOf(forms);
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

    /** The first of these that are not the planet's own colours. */
    Palette other(Palette... of) {
        for (Palette p : of) if (!p.name().equals(palette.name())) return p;
        throw new IllegalArgumentException("Nothing but " + palette.name());
    }

    /** How high ground is, {@code k} of the way from the middle to the swells' tops, or to the hollows' floors below 0. */
    double level(double k) {
        return k > 0 ? mid + (high - mid) * k : mid + (mid - low) * k;
    }

    /**
     * A part of the planet with ground of its own ({@link Region}): {@code dress} lays its patches, rocks and plants as
     * a look lays the planet's. Its rolls are its own, so the rest of the planet is the same with it or without.
     *
     * @param colours its ground
     * @param air     a sky and a horizon that the planet's own lean towards here, by {@code lean}
     */
    Draft region(String name, Palette colours, int[] air, double lean, Region.Where where, Consumer<Draft> dress) {
        long rolls = h;
        h = StampField.mix(h ^ name.hashCode());
        Palette own = palette;
        List<Patch> ownPatches = patches;
        List<Thing> ownThings = things;
        String ownBed = bed, ownSteep = steep;
        double ownSlope = slope;
        palette = colours;
        patches = new ArrayList<>();
        things = new ArrayList<>();
        if (where.share() < 1) where = where.patches(Math.min(0.9, about(where.share(), 0.15)), (int) (WIDE * about(where.scale(), 0.2)));
        dress.accept(this);
        made.add(new Made(colours, air, lean));
        regions.add(new Region(name, where, dressing(), swaps(own, colours), PlanetSky.mix(sky, air[0], lean), PlanetSky.mix(fog, air[1], lean)));
        palette = own;
        patches = ownPatches;
        things = ownThings;
        bed = ownBed;
        steep = ownSteep;
        slope = ownSlope;
        h = rolls;
        return this;
    }

    private static Map<String, String> swaps(Palette own, Palette colours) {
        Map<String, String> swaps = new HashMap<>();
        swap(swaps, own.light(), colours.light());
        swap(swaps, own.dark(), colours.dark());
        swap(swaps, own.under(), colours.under());
        swap(swaps, own.top(), colours.top());
        return swaps;
    }

    /** The regions that would do as well on another look's planet, by their place: those that lie in patches anywhere, not by a height or a layer. */
    List<Integer> loose() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < regions.size(); i++) {
            Region.Where w = regions.get(i).where();
            if (w.layer().isEmpty() && w.share() < 1 && w.above() == Region.Where.NO_FLOOR && w.below() == Region.Where.NO_ROOF
                    && regions.get(i).dressing().patches().stream().allMatch(p -> p.layer().isEmpty())) out.add(i);
        }
        return out;
    }

    /**
     * Puts another look's region in place of one of this planet's, in this planet's air and with its sea and cliffs.
     * False, with nothing changed, if it would not show beside what is here or its plants need a sea there isn't.
     */
    boolean borrow(int slot, Draft from, int theirs) {
        Region r = from.regions.get(theirs);
        Made m = from.made.get(theirs);
        Dressing d = r.dressing();
        if (d.top().equals(id(palette.top())) || sea == Dressing.NO_SEA && d.things().stream().anyMatch(Thing::wet)) return false;
        for (int i = 0; i < regions.size(); i++) if (regions.get(i).name().equals(r.name()) || i != slot && regions.get(i).dressing().top().equals(d.top())) return false;
        made.set(slot, m);
        regions.set(slot, new Region(r.name(), r.where(), new Dressing(d.top(), d.under(), bed, sea, d.patches(), steep, slope, d.bands(), d.things()),
                swaps(palette, m.colours()), PlanetSky.mix(sky, m.air()[0], m.lean()), PlanetSky.mix(fog, m.air()[1], m.lean())));
        return true;
    }

    private static void swap(Map<String, String> swaps, String from, String to) {
        if (!from.equals(to)) swaps.put(id(from), id(to));
    }

    private Dressing dressing() {
        return new Dressing(id(palette.top()), id(palette.under()), bed, sea, patches, steep, slope, palette.bands(), things);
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

    /**
     * The numbers of a land form, from rolls of their own so the rest of the planet is as it would be on plain ground.
     * Heights are 1.4 times as tall under low gravity and 0.75 under high.
     */
    private LandForm shape(LandForm.Kind kind, double gravity) {
        Draft r = new Draft(StampField.mix(seed ^ 0x4C3B2A1908F7E6D5L));
        double tall = gravity < 0.55 ? 1.4 : gravity > 1.05 ? 0.75 : 1;
        // Nothing digs into the world's bottom layers: the deepest a form goes leaves room under it for the deepest stamp.
        double drop = layers.stream().mapToDouble(Layer::maxDrop).max().orElse(0), floor = LandForm.FLOOR + drop, under = mid - (low - hills);
        return switch (kind) {
            case PLAIN -> LandForm.PLAIN;
            case CONTINENTS -> new LandForm(kind, sea, Math.round(Math.min(r.about(34, 0.2) * tall, sea - floor - 0.3 * under)), 0.02 + 0.14 * r.roll());
            case RIFT -> {
                double depth = Math.min((60 + 50 * r.roll()) * tall, mid - floor - 0.1 * under), wide = 40 + 50 * r.roll();
                yield new LandForm(kind, depth, wide, turn(r, LandForm.clearance(kind, depth, wide)));
            }
            case BASIN -> {
                double wide = 500 + 200 * r.roll(), depth = Math.min((40 + 30 * r.roll()) * tall, mid - floor - 0.35 * under);
                yield new LandForm(kind, wide, depth, rimTurn(r, wide, depth));
            }
            case SHELVES -> {
                double height = (50 + 30 * r.roll()) * tall;
                yield new LandForm(kind, height, r.roll() < 0.5 ? -1 : 1, turn(r, LandForm.clearance(kind, height, 0)));
            }
            case SPINE -> {
                double height = (110 + 40 * r.roll()) * tall, wide = 170 + 70 * r.roll();
                yield new LandForm(kind, height, wide, turn(r, LandForm.clearance(kind, height, wide)));
            }
            case SINKS -> {
                double radius = 10 + 15 * r.roll();
                yield new LandForm(kind, radius, Math.min(r.about(0.95, 0.15) * tall, (mid - 0.7 * under - floor) / (2 * radius * 1.35)), sea);
            }
            case NEEDLES -> new LandForm(kind, (48 + 20 * r.roll()) * tall, 7 + 4 * r.roll(), 40 + 20 * r.roll());
            case MAZE -> new LandForm(kind, Math.min((30 + 20 * r.roll()) * tall, mid - 0.3 * under - floor), 6 + 6 * r.roll(), 60 + 40 * r.roll());
        };
    }

    /** Which way a line form runs: the first of some tries that keeps far enough from every pad, or the roomiest. */
    private static double turn(Draft r, double clear) {
        double best = 0, room = -1;
        for (int i = 0; i < 32; i++) {
            double turn = r.roll() * Math.PI;
            double here = LandForm.room(turn);
            if (here >= clear) return turn;
            if (here > room) {
                room = here;
                best = turn;
            }
        }
        return best;
    }

    /** Which way a basin lies from the pad on its rim: one that keeps the other pads off its walls, inside or out. */
    private double rimTurn(Draft r, double wide, double depth) {
        double radius = wide / 2, wall = 26 + 0.25 * 1.5 * depth, best = 0, worst = -1;
        for (int i = 0; i < 32; i++) {
            double turn = r.roll() * Math.PI * 2;
            double[] mid = LandForm.basinMiddle(seed, wide, turn);
            double room = 1e9;
            for (int[] z : ZONES) {
                double away = Math.hypot(z[0] - mid[0], z[1] - mid[1]);
                if (Math.abs(away - radius) < 1) continue; // the one on the rim
                // Clear of the wall, its foot and the rim's outer slope.
                room = Math.min(room, Math.max(radius - wall - 50 - away, away - radius * 1.3));
            }
            if (room >= 0) return turn;
            if (room > worst) {
                worst = room;
                best = turn;
            }
        }
        return best;
    }

    /**
     * A form with low ground gives it a region of its own where the look has one that fits: one it already keeps
     * below a height, or else one of two that lie in patches anywhere. It comes first, so it holds all the low ground.
     */
    private void lowGround(LandForm.Kind kind, LandForm f) {
        double y = switch (kind) {
            case RIFT -> mid - f.a() * 0.55;
            case BASIN -> mid - f.b() * 0.45;
            default -> (low + high) / 2 + Math.abs(f.a()) / 2;
        };
        int pick = -1;
        for (int i = 0; i < regions.size() && pick < 0; i++) if (regions.get(i).where().below() < Region.Where.NO_ROOF) pick = i;
        // Else one lying in patches, if another does too: the patches the planet keeps need not be its only ones.
        List<Integer> loose = new ArrayList<>();
        for (int i = 0; i < regions.size(); i++) if (regions.get(i).where().layer().isEmpty() && regions.get(i).where().above() == Region.Where.NO_FLOOR) loose.add(i);
        if (pick < 0 && loose.size() > 1) pick = loose.get(0);
        if (pick < 0) return;
        Region r = regions.remove(pick);
        regions.add(0, new Region(r.name(), Region.Where.ANY.below(y), r.dressing(), r.swaps(), r.sky(), r.fog()));
        made.add(0, made.remove(pick));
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
        if (form != LandForm.Kind.PLAIN) {
            land = land.with(shape(form, RolledPlanet.gravity(seed, air)));
            if (form.low()) lowGround(form, land.form());
        }
        if (regions.size() > Region.MOST) throw new IllegalArgumentException(look + ": " + regions.size() + " regions");
        return new RolledPlanet(seed, kind, look, palette.name(), climate, air, sky, fog, "minecraft:stone", fluid, sea, rough,
                new TerrainScript(layers, pads, set, land, dressing(), regions));
    }
}
