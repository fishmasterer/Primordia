package dev.primordia.core.terrain;

import dev.primordia.core.terrain.TerrainScript.Kind;
import dev.primordia.core.terrain.TerrainScript.Layer;
import dev.primordia.core.terrain.TerrainScript.Pad;

/**
 * Lays a {@link TerrainScript}'s stamps over a planet. Stateless and safe to call from any thread: every stamp is
 * worked out afresh from the salt and the cell it sits in, so the same salt always gives the same ground, in any
 * order, chunk by chunk.
 *
 * <p>Stamp centres sit on a 4-block grid, the grid the world generator samples the ground on, so a thin stamp (a
 * spire) keeps its full height wherever it lands.
 */
public final class StampField {
    private final TerrainScript script;
    private final long salt;
    /** The stamps set by hand, by layer. */
    private final Stamp[][] set;

    /**
     * @param salt a number from the world's seed and the planet's name: a different salt, a different planet. A script
     *             with land of its own carries its own seed, and this is not used.
     */
    public StampField(TerrainScript script, long salt) {
        this.script = script;
        this.salt = script.land() == null ? salt : mix(script.land().seed());
        this.set = new Stamp[script.layers().size()][];
        for (int i = 0; i < set.length; i++) {
            java.util.List<Stamp> own = new java.util.ArrayList<>();
            for (TerrainScript.Set s : script.set()) {
                if (s.layer() != i) continue;
                long h = mix(this.salt ^ mix(s.x() * 0x9E3779B97F4A7C15L + i) ^ mix(s.z() * 0xC2B2AE3D27D4EB4FL));
                own.add(new Stamp(script.layers().get(i).kind(), snap(s.x()), snap(s.z()), s.radius(), s.relief(), unit(h) * Math.PI * 2, mix(h)));
            }
            set[i] = own.toArray(new Stamp[0]);
        }
    }

    /** How many stamps of a layer may touch a spot: those of its cell and the eight round it, and the ones set by hand. */
    private int near(int index) {
        return 9 + set[index].length;
    }

    /** The {@code k}th of the stamps that may touch a spot in cell cx, cz, or {@code null} for an empty cell. */
    private Stamp near(int index, int cx, int cz, int k) {
        return k < 9 ? stamp(index, cx + k / 3 - 1, cz + k % 3 - 1) : set[index][k - 9];
    }

    public TerrainScript script() {
        return script;
    }

    /** The number everything on this planet is worked out from. */
    long salt() {
        return salt;
    }

    /** One stamp: where it is and how big. {@code null} for a cell that holds none. */
    public record Stamp(Kind kind, double x, double z, double radius, double relief, double turn, long marks) {}

    /** The height, in blocks, the stamps add to the plain ground at x, z. Negative where they dig. */
    public double height(double x, double z) {
        double sum = 0;
        var layers = script.layers();
        for (int i = 0; i < layers.size(); i++) sum += height(i, layers.get(i), x, z);
        return sum;
    }

    private double height(int index, Layer layer, double x, double z) {
        int cx = Math.floorDiv((int) Math.floor(x), layer.cell()), cz = Math.floorDiv((int) Math.floor(z), layer.cell());
        // Where two stamps of a layer overlap, the higher rise and the deeper dig win: two craters cut into each
        // other, they do not make one twice as deep.
        double rise = 0, dig = 0;
        for (int k = 0, n = near(index); k < n; k++) {
            Stamp s = near(index, cx, cz, k);
            if (s == null) continue;
            double h = at(layer, s, x, z);
            if (h > rise) rise = h;
            else if (h < dig) dig = h;
        }
        return rise + dig;
    }

    /** The stamp in a layer's cell, or {@code null}. */
    public Stamp stamp(int index, int cx, int cz) {
        Layer layer = script.layers().get(index);
        long h = mix(salt ^ mix(index * 0x9E3779B97F4A7C15L + cx) ^ mix(cz * 0xC2B2AE3D27D4EB4FL + index));
        if (unit(h) >= layer.chance()) return null;
        h = mix(h);
        double x = snap((cx + unit(h)) * layer.cell());
        h = mix(h);
        double z = snap((cz + unit(h)) * layer.cell());
        if (layer.field() < 1 && fieldAt(index, x, z, layer.fieldScale()) < 1 - layer.field()) return null;
        h = mix(h);
        double radius = layer.minRadius() + (layer.maxRadius() - layer.minRadius()) * Math.pow(unit(h), layer.bias());
        double relief = Math.min(layer.maxRelief(), radius * layer.relief());
        h = mix(h);
        double turn = unit(h) * Math.PI * 2;
        return new Stamp(layer.kind(), x, z, radius, relief, turn, mix(h));
    }

    private static double snap(double v) {
        return Math.round(v / 4.0) * 4.0;
    }

    /**
     * Where x, z lies in a stamp's own terms: for a round stamp {@code a} is its distance out as a share of the
     * radius; for a line {@code a} is across and {@code b} along. {@code null} beyond its reach.
     */
    private static double[] local(Layer layer, Stamp s, double x, double z) {
        double dx = x - s.x(), dz = z - s.z();
        double reach = s.radius() * s.kind().reach;
        if (Math.abs(dx) >= reach * 1.5 || Math.abs(dz) >= reach * 1.5) return null;
        double p1 = unit(s.marks()) * Math.PI * 2, p2 = unit(mix(s.marks())) * Math.PI * 2;
        if (s.kind().line()) {
            double cos = Math.cos(s.turn()), sin = Math.sin(s.turn());
            double along = dx * cos + dz * sin, across = -dx * sin + dz * cos;
            if (Math.abs(along) >= s.radius()) return null;
            // It winds: two slow bends along its length, as wide as its wobble allows.
            double t = along / s.radius();
            double halfWidth = s.radius() * layer.width();
            across += layer.wobble() * s.radius() * 0.5 * (Math.sin(t * 4.1 + p1) * 0.65 + Math.sin(t * 9.3 + p2) * 0.35) * (1 - t * t);
            return new double[]{Math.abs(across) / halfWidth, Math.abs(t)};
        }
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d >= reach * 1.5) return null;
        double r = d / s.radius();
        if (layer.wobble() > 0 && d > 0) {
            double a = Math.atan2(dz, dx);
            r /= 1 + layer.wobble() * (0.6 * Math.sin(2 * a + p1) + 0.4 * Math.sin(3 * a + p2));
        }
        return new double[]{r, 0};
    }

    private static double at(Layer layer, Stamp s, double x, double z) {
        double[] l = local(layer, s, x, z);
        if (l == null) return 0;
        return s.kind().line() ? StampShapes.line(s.kind(), l[0], l[1], s.relief()) : StampShapes.round(s.kind(), l[0], s.relief(), s.radius());
    }

    /** The index of the layer with this name, or -1. */
    public int layer(String name) {
        var layers = script.layers();
        for (int i = 0; i < layers.size(); i++) if (layers.get(i).name().equals(name)) return i;
        return -1;
    }

    /**
     * Whether x, z lies in one of a layer's fields: the patches of the planet where its stamps gather. A layer found
     * everywhere has the whole planet for its field. Regions are drawn from this, so a spire biome is where the
     * spires are.
     */
    public boolean inField(int index, double x, double z) {
        Layer layer = script.layers().get(index);
        return layer.field() >= 1 || fieldAt(index, x, z, layer.fieldScale()) >= 1 - layer.field();
    }

    /** Whether x, z lies on one of a layer's stamps, out to {@code within} of its radius (1 is its edge). */
    public boolean covered(int index, double x, double z, double within) {
        Layer layer = script.layers().get(index);
        int cx = Math.floorDiv((int) Math.floor(x), layer.cell()), cz = Math.floorDiv((int) Math.floor(z), layer.cell());
        for (int k = 0, n = near(index); k < n; k++) {
            Stamp s = near(index, cx, cz, k);
            if (s == null) continue;
            double[] l = local(layer, s, x, z);
            if (l != null && l[0] < within && l[1] < 1) return true;
        }
        return false;
    }

    /** A block a stamp lays at a spot, and how deep. */
    public record Painted(String block, int depth) {}

    /** A fluid standing in a stamp's bowl: its block, and the height it stands to above the plain ground at x, z of the stamp's centre. */
    public record Filled(String block, double centreX, double centreZ, double above) {}

    /**
     * The block the stamps lay at x, z, or {@code null} where the planet's own ground shows. Later layers lie over
     * earlier ones (a spire in a crater is spire rock), and nothing is laid on a pad.
     */
    public Painted paint(int x, int z) {
        if (padWeight(script.pads(), x, z) > 0) return null;
        var layers = script.layers();
        long speck = mix(salt ^ mix(x * 0x9E3779B97F4A7C15L) ^ mix(z * 0xC2B2AE3D27D4EB4FL + 0x632BE59BD9B4E019L));
        for (int i = layers.size() - 1; i >= 0; i--) {
            Layer layer = layers.get(i);
            if (layer.paints().isEmpty()) continue;
            int cx = Math.floorDiv(x, layer.cell()), cz = Math.floorDiv(z, layer.cell());
            for (int k = 0, n = near(i); k < n; k++) {
                Stamp s = near(i, cx, cz, k);
                if (s == null) continue;
                double[] l = local(layer, s, x, z);
                if (l == null) continue;
                StampShapes.Spot spot = s.kind().line() ? StampShapes.lineZone(s.kind(), l[0], l[1]) : StampShapes.zone(s.kind(), l[0]);
                if (spot == null) continue;
                long h = speck;
                for (TerrainScript.Paint paint : layer.paints()) {
                    if (paint.zone() != spot.zone()) continue;
                    h = mix(h + i);
                    if (unit(h) < paint.cover() * spot.strength()) return new Painted(paint.block(), paint.depth());
                }
            }
        }
        return null;
    }

    /** The fluid standing over x, z in some stamp's bowl, or {@code null}. Never on a pad or within reach of one. */
    public Filled fill(int x, int z) {
        var layers = script.layers();
        for (int i = layers.size() - 1; i >= 0; i--) {
            Layer layer = layers.get(i);
            if (layer.fill() == null) continue;
            int cx = Math.floorDiv(x, layer.cell()), cz = Math.floorDiv(z, layer.cell());
            for (int k = 0, n = near(i); k < n; k++) {
                Stamp s = near(i, cx, cz, k);
                if (s == null) continue;
                double[] l = local(layer, s, x, z);
                if (l == null || l[0] >= StampShapes.fillReach(s.kind())) continue;
                if (nearPad(s)) continue;
                return new Filled(layer.fill().block(), s.x(), s.z(), StampShapes.fillLevel(s.kind(), s.relief(), layer.fill().share()));
            }
        }
        return null;
    }

    /** Whether a pad lies on or by a stamp: its bowl is then left dry, since the pad has reshaped it. */
    private boolean nearPad(Stamp s) {
        for (Pad pad : script.pads()) {
            double reach = s.radius() * s.kind().reach + pad.radius() + pad.ease();
            double dx = s.x() - pad.x(), dz = s.z() - pad.z();
            if (dx * dx + dz * dz < reach * reach) return true;
        }
        return false;
    }

    /** Smooth 0 to 1 noise of its own for a layer's fields, so stamps gather in patches about {@code scale} wide. */
    private double fieldAt(int index, double x, double z, int scale) {
        double fx = x / scale, fz = z / scale;
        int x0 = (int) Math.floor(fx), z0 = (int) Math.floor(fz);
        double tx = StampShapes.smooth(fx - x0), tz = StampShapes.smooth(fz - z0);
        double a = corner(index, x0, z0), b = corner(index, x0 + 1, z0), c = corner(index, x0, z0 + 1), d = corner(index, x0 + 1, z0 + 1);
        return (a + (b - a) * tx) + ((c + (d - c) * tx) - (a + (b - a) * tx)) * tz;
    }

    private double corner(int index, int x, int z) {
        return unit(mix(salt ^ 0x5851F42D4C957F2DL ^ mix(x * 0x9E3779B97F4A7C15L + index) ^ mix(z * 0xD6E8FEB86659FD93L - index)));
    }

    /**
     * The ground at x, z once the stamps and the pads are on it.
     *
     * @param plain    the plain ground's height at x, z
     * @param padPlain the plain ground's height at a pad's centre, asked only for a pad that x, z is on or near
     */
    public double ground(double x, double z, double plain, PadGround padPlain) {
        double weight = 0;
        double level = 0;
        var pads = script.pads();
        for (int i = 0; i < pads.size(); i++) {
            Pad pad = pads.get(i);
            double dx = x - pad.x(), dz = z - pad.z();
            double out = pad.radius() + pad.ease();
            if (Math.abs(dx) >= out || Math.abs(dz) >= out) continue;
            double w = 1 - StampShapes.step(pad.radius(), out, Math.sqrt(dx * dx + dz * dz));
            if (w > weight) {
                weight = w;
                level = Math.max(pad.minY(), padPlain.at(i, pad));
            }
        }
        if (weight >= 1) return level;
        double land = plain + height(x, z);
        return weight <= 0 ? land : land + (level - land) * weight;
    }

    /**
     * How much of a pad x, z stands on: 1 inside a pad's radius, 0 beyond its ease. The world generator calms its
     * rough 3D ground by this, so a pad is level to the block.
     */
    public static double padWeight(java.util.List<Pad> pads, double x, double z) {
        double weight = 0;
        for (int i = 0; i < pads.size(); i++) {
            Pad pad = pads.get(i);
            double dx = x - pad.x(), dz = z - pad.z();
            double out = pad.radius() + pad.ease();
            if (Math.abs(dx) >= out || Math.abs(dz) >= out) continue;
            weight = Math.max(weight, 1 - StampShapes.step(pad.radius(), out, Math.sqrt(dx * dx + dz * dz)));
        }
        return weight;
    }

    /** The plain ground's height at a pad's centre. */
    @FunctionalInterface
    public interface PadGround {
        double at(int index, Pad pad);
    }

    /** A well-mixed 64-bit number from another (splitmix64's finisher). */
    public static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** 0 up to, not including, 1. */
    public static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }
}
