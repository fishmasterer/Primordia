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
    private final Dressing dressing;
    private final long salt;
    private final int[] patchLayer;
    private final double[] patchCut;
    private final int bandsThick;

    public DressingField(StampField field) {
        this.field = field;
        this.script = field.script();
        this.dressing = script.dressing();
        this.salt = StampField.mix(field.salt() ^ 0x3C6EF372FE94F82BL);
        var patches = dressing.patches();
        patchLayer = new int[patches.size()];
        patchCut = new double[patches.size()];
        for (int i = 0; i < patchLayer.length; i++) {
            Patch p = patches.get(i);
            patchLayer[i] = p.layer().isEmpty() ? -1 : field.layer(p.layer());
            if (!p.layer().isEmpty() && patchLayer[i] < 0) throw new IllegalArgumentException("A patch of " + p.block() + " lies on no layer called " + p.layer());
            patchCut[i] = cut(p.share());
        }
        int thick = 0;
        for (var b : dressing.bands()) thick += b.thick();
        bandsThick = thick;
    }

    public Dressing dressing() {
        return dressing;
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

    /**
     * What the ground is at a spot: its top block and how deep that goes, and the block beneath. "" is what the world
     * generator laid. The top may be {@link Dressing#BANDS}.
     */
    public record Surface(String top, int depth, String under) {}

    /**
     * The ground at x, z.
     *
     * @param y     its height
     * @param slope how steep it is, in blocks of rise to a block along
     */
    public Surface surface(int x, int z, double y, double slope) {
        StampField.Painted paint = field.paint(x, z);
        if (paint != null) return new Surface(paint.block(), paint.depth(), dressing.under());
        if (!dressing.steep().isEmpty() && slope + 0.25 * (speck(x, z, 1) - 0.5) > dressing.slope()) {
            return new Surface(dressing.steep(), Math.min(12, 3 + (int) Math.ceil(slope * 2)), "");
        }
        if (dressing.sea() > Dressing.NO_SEA && y < dressing.sea() - 1 && !dressing.bed().isEmpty()) return new Surface(dressing.bed(), 2, dressing.under());
        var patches = dressing.patches();
        for (int i = 0; i < patches.size(); i++) {
            Patch p = patches.get(i);
            if (patchLayer[i] >= 0) {
                var layer = script.layers().get(patchLayer[i]);
                if (!(layer.field() < 1 ? field.inField(patchLayer[i], x, z) : field.covered(patchLayer[i], x, z, 1))) continue;
            }
            // Frayed at its edge, not cut out with scissors.
            double wide = p.scale(), n = 0.8 * Land.noise(salt, 20 + i, x / wide, z / wide) + 0.35 * Land.noise(salt, 60 + i, x * 2.7 / wide, z * 2.7 / wide);
            if (n + 0.16 * (speck(x, z, 2 + i) - 0.5) >= 0.87 * patchCut[i]) return new Surface(p.block(), 1, dressing.under());
        }
        return new Surface(dressing.top(), 1, dressing.under());
    }

    /** The band of rock at a height. The bands rise and fall a little from place to place. */
    public String band(int x, int y, int z) {
        if (bandsThick == 0) return "";
        int at = Math.floorMod((int) Math.floor(y + 4 * Land.noise(salt, 11, x / 140.0, z / 140.0)), bandsThick);
        for (var b : dressing.bands()) {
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
        var things = dressing.things();
        for (int i = 0; i < things.size(); i++) {
            Thing thing = things.get(i);
            long h = StampField.mix(salt ^ StampField.mix(chunkX * 0x9E3779B97F4A7C15L + i * 31L) ^ StampField.mix(chunkZ * 0xD6E8FEB86659FD93L + i));
            double cut = cut(thing.field());
            int n = (int) (thing.count() + StampField.unit(h));
            for (int k = 0; k < n; k++) {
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
