package dev.primordia.core.terrain;

import dev.primordia.core.terrain.Dressing.Patch;
import dev.primordia.core.terrain.Dressing.Shape;
import dev.primordia.core.terrain.Dressing.Thing;
import dev.primordia.core.terrain.TerrainScript.Pad;

/**
 * Lays a planet's {@link Dressing} on its stamped ground: which block each spot shows, and which rocks and plants
 * stand in each chunk. Like {@link StampField} it keeps nothing and works everything out from the planet's number, so
 * a chunk made again is the same chunk.
 */
public final class DressingField {
    private final StampField field;
    private final TerrainScript script;
    private final long salt;
    /** The planet's own ground, then each region's. */
    private final Part[] parts;
    private final int[] regionLayer;
    private final double[] regionCut;

    /** One dressing, with what can be worked out about it beforehand. */
    private static final class Part {
        final Dressing dressing;
        final int[] patchLayer;
        final double[] patchCut;
        final int bandsThick;
        /** Keeps a region's patches and groves from lying as the planet's own do. The planet's own is 0. */
        final int channel;

        Part(StampField field, Dressing dressing, int index) {
            this.dressing = dressing;
            this.channel = 200 * index;
            var patches = dressing.patches();
            patchLayer = new int[patches.size()];
            patchCut = new double[patches.size()];
            for (int i = 0; i < patchLayer.length; i++) {
                Patch p = patches.get(i);
                patchLayer[i] = layer(field, p.layer(), "A patch of " + p.block());
                patchCut[i] = cut(p.share());
            }
            int thick = 0;
            for (var b : dressing.bands()) thick += b.thick();
            bandsThick = thick;
        }
    }

    public DressingField(StampField field) {
        this.field = field;
        this.script = field.script();
        this.salt = StampField.mix(field.salt() ^ 0x3C6EF372FE94F82BL);
        var dressings = Region.dressings(script);
        parts = new Part[dressings.size()];
        for (int i = 0; i < parts.length; i++) parts[i] = new Part(field, dressings.get(i), i);
        regionLayer = new int[script.regions().size()];
        regionCut = new double[regionLayer.length];
        for (int i = 0; i < regionLayer.length; i++) {
            Region r = script.regions().get(i);
            regionLayer[i] = layer(field, r.where().layer(), "Region " + r.name());
            regionCut[i] = cut(r.where().share());
        }
    }

    private static int layer(StampField field, String name, String what) {
        int i = name.isEmpty() ? -1 : field.layer(name);
        if (i < 0 && !name.isEmpty()) throw new IllegalArgumentException(what + " lies on no layer called " + name);
        return i;
    }

    /** The level the noise stands above over {@code share} of the ground (its spread is close to a bell curve's). */
    private static double cut(double share) {
        if (share >= 1) return -9;
        double p = 1 - share;
        return 0.36 * 4.91 * (Math.pow(p, 0.14) - Math.pow(1 - p, 0.14));
    }

    private double speck(int x, int z, long of) {
        return StampField.unit(StampField.mix(salt ^ StampField.mix(x * 0x9E3779B97F4A7C15L + of) ^ StampField.mix(z * 0xC2B2AE3D27D4EB4FL)));
    }

    /** Which region a spot is in: 0 for the planet's own ground, or one more than its place in the script's list. */
    public int region(int x, int z, double y) {
        return region(x, z, y, 0);
    }

    /** @param fray -0.5 to 0.5, to mix two regions' ground where they meet */
    private int region(int x, int z, double y, double fray) {
        for (int i = 0; i < regionLayer.length; i++) {
            var w = script.regions().get(i).where();
            if (w.above() > Region.Where.NO_FLOOR || w.below() < Region.Where.NO_ROOF) {
                double at = y + 4 * Land.noise(salt, 80 + i, x / 38.0, z / 38.0) + 3 * fray;
                if (at < w.above() || at >= w.below()) continue;
            }
            if (w.share() < 1) {
                double wide = w.scale(), n = 0.85 * Land.noise(salt, 90 + i, x / wide, z / wide) + 0.25 * Land.noise(salt, 100 + i, x * 3.1 / wide, z * 3.1 / wide);
                if (n + 0.07 * fray < 0.87 * regionCut[i]) continue;
            }
            if (regionLayer[i] >= 0 && !(w.within() > 0 ? field.covered(regionLayer[i], x, z, w.within() + 0.12 * fray + 0.15 * Land.noise(salt, 110 + i, x / 24.0, z / 24.0))
                    : field.inField(regionLayer[i], x, z))) continue;
            return i + 1;
        }
        return 0;
    }

    /**
     * What the ground is at a spot: its top block and how deep that goes, and the block beneath. "" is what the world
     * generator laid. The top may be {@link Dressing#BANDS}, which are the region's own.
     */
    public record Surface(String top, int depth, String under, int region) {}

    /**
     * The ground at x, z.
     *
     * @param y     its height
     * @param slope how steep it is, in blocks of rise to a block along
     */
    public Surface surface(int x, int z, double y, double slope) {
        int region = regionLayer.length == 0 ? 0 : region(x, z, y, speck(x, z, 90) - 0.5);
        Part part = parts[region];
        Dressing dressing = part.dressing;
        StampField.Painted paint = field.paint(x, z);
        if (paint != null) {
            String block = region == 0 ? paint.block() : script.regions().get(region - 1).swaps().getOrDefault(paint.block(), paint.block());
            return new Surface(block, paint.depth(), dressing.under(), region);
        }
        if (!dressing.steep().isEmpty() && slope + 0.25 * (speck(x, z, 1) - 0.5) > dressing.slope()) {
            return new Surface(dressing.steep(), Math.min(12, 3 + (int) Math.ceil(slope * 2)), "", region);
        }
        if (dressing.sea() > Dressing.NO_SEA && y < dressing.sea() - 1 && !dressing.bed().isEmpty()) return new Surface(dressing.bed(), 2, dressing.under(), region);
        var patches = dressing.patches();
        for (int i = 0; i < patches.size(); i++) {
            Patch p = patches.get(i);
            int on = part.patchLayer[i];
            if (on >= 0 && !(script.layers().get(on).field() < 1 ? field.inField(on, x, z) : field.covered(on, x, z, 1))) continue;
            // Frayed at its edge, not cut out with scissors.
            double wide = p.scale(), n = 0.8 * Land.noise(salt, part.channel + 20 + i, x / wide, z / wide) + 0.35 * Land.noise(salt, part.channel + 60 + i, x * 2.7 / wide, z * 2.7 / wide);
            if (n + 0.16 * (speck(x, z, 2 + i) - 0.5) >= 0.87 * part.patchCut[i]) return new Surface(p.block(), 1, dressing.under(), region);
        }
        return new Surface(dressing.top(), 1, dressing.under(), region);
    }

    /** The band of rock at a height in a region. The bands rise and fall a little from place to place. */
    public String band(int region, int x, int y, int z) {
        Part part = parts[region];
        if (part.bandsThick == 0) return "";
        int at = Math.floorMod((int) Math.floor(y + 4 * Land.noise(salt, 11, x / 140.0, z / 140.0)), part.bandsThick);
        for (var b : part.dressing.bands()) {
            at -= b.thick();
            if (at < 0) return b.block();
        }
        return "";
    }

    /** The lie of the ground, before caves. */
    public interface Lie {
        double height(int x, int z);

        double slope(int x, int z);
    }

    /** Takes a rock or a plant: where its foot is, how big, and the number that makes it a little unlike the others. */
    @FunctionalInterface
    public interface Things {
        void stand(Thing thing, int x, int z, int size, long seed);
    }

    /** Every rock and plant whose foot is in a chunk. */
    public void things(int chunkX, int chunkZ, Lie lie, Things out) {
        for (int region = 0; region < parts.length; region++) things(region, chunkX, chunkZ, lie, out);
    }

    private void things(int region, int chunkX, int chunkZ, Lie lie, Things out) {
        Dressing dressing = parts[region].dressing;
        int channel = parts[region].channel;
        var things = dressing.things();
        for (int k = 0; k < things.size(); k++) {
            Thing thing = things.get(k);
            int i = channel + k;
            long h = StampField.mix(salt ^ StampField.mix(chunkX * 0x9E3779B97F4A7C15L + i * 31L) ^ StampField.mix(chunkZ * 0xD6E8FEB86659FD93L + i));
            double cut = cut(thing.field());
            int n = (int) (thing.count() + StampField.unit(h));
            for (int m = 0; m < n; m++) {
                h = StampField.mix(h + 0x9E3779B97F4A7C15L);
                int x = (chunkX << 4) + (int) (h >>> 60), z = (chunkZ << 4) + (int) (h >>> 56 & 15);
                // Small ones are the common ones.
                double u = StampField.unit(StampField.mix(h));
                int size = thing.min() + (int) (u * u * (thing.max() - thing.min() + 1));
                if (thing.field() < 1 && Land.noise(salt, 40 + i, x / (double) thing.scale(), z / (double) thing.scale()) < cut) continue;
                if (nearPad(x, z, thing.shape() == Shape.COVER ? 0 : size)) continue;
                double y = lie.height(x, z);
                boolean under = dressing.sea() > Dressing.NO_SEA && y < dressing.sea() + 0.5;
                if (under != thing.wet() || under && y > dressing.sea() - 3) continue;
                if (parts.length > 1 && region(x, z, y) != region) continue;
                if (lie.slope(x, z) > (thing.shape() == Shape.BOULDER || thing.shape() == Shape.SHARD ? 1.4 : 0.8)) continue;
                if (field.fill(x, z) != null) continue;
                out.stand(thing, x, z, size, StampField.mix(h ^ i));
            }
        }
    }

    /** Whether a thing of this size would stand on a pad, hang over it, or crowd its edge. */
    private boolean nearPad(int x, int z, int size) {
        for (Pad pad : script.pads()) {
            double keep = pad.radius() + 3 + size, dx = x - pad.x(), dz = z - pad.z();
            if (dx * dx + dz * dz < keep * keep) return true;
        }
        return false;
    }
}
