package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The space a ship takes in the world, in blocks. It moves as one square box that never turns, so it is kept narrower than a
 * big ship is long; what is hit and clicked are smaller boxes that follow the modules round.
 *
 * @param width the moving box's side
 * @param high  the moving box's height
 * @param parts the boxes to hit, never more than {@link #MOST}
 */
public record ShipBody(float width, float high, List<Part> parts) {
    public static final int MOST = 16;
    /** The widest box a ship moves as, which pads and landing places leave room for. */
    public static final int WIDEST = 7;
    /** Cells on a side of the modules one part covers. */
    private static final int GROUP = 2;

    /** One box to hit: the middle of its floor in rig space ({@link ShipMesh}), its side and its height. */
    public record Part(double x, double y, double z, float width, float high) {}

    public static ShipBody of(ShipLayout l) {
        float[] origin = ShipMesh.model(l).origin();
        int loX = 99, hiX = -99, loZ = 99, hiZ = -99, top = 0, floor = 99;
        for (Placed p : l.modules()) {
            for (ShipLayout.Cell c : p.cells()) {
                loX = Math.min(loX, c.x());
                hiX = Math.max(hiX, c.x());
                loZ = Math.min(loZ, c.z());
                hiZ = Math.max(hiZ, c.z());
            }
            if (p.variant().map(v -> v.kind() == ModuleKind.GEAR).orElse(false)) continue;
            top = Math.max(top, p.y() + p.size().high() - 1);
            floor = Math.min(floor, p.y());
        }
        if (l.modules().isEmpty() || floor == 99) return new ShipBody(3, 1.2f, List.of());
        double side = Math.min(hiX - loX + 1, hiZ - loZ + 1) * ShipLayout.ACROSS;
        return new ShipBody((float) Math.max(3, Math.min(WIDEST, side)), (float) Math.max(1.2, Math.min(5, (top - floor + 1) * ShipLayout.UP)),
                parts(l, origin));
    }

    /** The first module on the line from an eye through a point of a ship, both in rig space, a little past the point. */
    public static java.util.Optional<Placed> seen(ShipLayout l, double ex, double ey, double ez, double x, double y, double z) {
        float[] o = ShipMesh.model(l).origin();
        double wide = ShipLayout.ACROSS, up = ShipLayout.UP, dx = x - ex, dy = y - ey, dz = z - ez, len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6) return java.util.Optional.empty();
        for (double d = Math.max(0, len - 0.5); d < len + GROUP * wide * 1.5; d += 0.1) {
            double k = d / len;
            var hit = l.at((int) Math.floor((ex + dx * k - o[0] / 16.0) / wide), (int) Math.floor((ey + dy * k - o[1] / 16.0) / up),
                    (int) Math.floor((ez + dz * k - o[2] / 16.0) / wide));
            if (hit.isPresent()) return hit;
        }
        return java.util.Optional.empty();
    }

    private static List<Part> parts(ShipLayout l, float[] origin) {
        for (int group = GROUP; ; group++) {
            Map<List<Integer>, double[]> boxes = new LinkedHashMap<>();
            for (Placed m : l.modules()) for (ShipLayout.Cell p : m.cells()) {
                List<Integer> k = List.of(Math.floorDiv(p.x() + 1, group), Math.floorDiv(p.y(), group), Math.floorDiv(p.z() + 1, group));
                double[] at = {origin[0] / 16.0 + p.x() * ShipLayout.ACROSS, origin[1] / 16.0 + p.y() * ShipLayout.UP, origin[2] / 16.0 + p.z() * ShipLayout.ACROSS};
                double[] b = boxes.computeIfAbsent(k, x -> new double[]{1e9, 1e9, 1e9, -1e9, -1e9, -1e9});
                for (int i = 0; i < 3; i++) {
                    b[i] = Math.min(b[i], i == 1 ? Math.max(0, at[i]) : at[i]);
                    b[i + 3] = Math.max(b[i + 3], at[i] + ShipLayout.side(i) / 16.0);
                }
            }
            if (boxes.size() > MOST) continue;
            List<Part> out = new ArrayList<>();
            for (double[] b : boxes.values())
                out.add(new Part((b[0] + b[3]) / 2, b[1], (b[2] + b[5]) / 2, (float) Math.max(b[3] - b[0], b[5] - b[2]), (float) (b[4] - b[1])));
            return List.copyOf(out);
        }
    }
}
