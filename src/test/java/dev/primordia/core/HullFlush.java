package dev.primordia.core;

import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipMesh.Face;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds faces of a ship that lie in one plane, look the same way and share some of it: neither is in front, so they flicker through
 * each other as the camera moves. A ship's parts may meet in any way, so this looks at the ship as it is drawn, not at a part's file.
 */
final class HullFlush {
    private HullFlush() {}

    /** Nearer than this, in pixels, two faces share a plane; pieces made to lie a hair apart are 0.04 or more. */
    private static final float NEAR = 0.03f;
    /** A shared strip narrower than this, in pixels, is only an edge. */
    private static final float WIDE = 0.1f;

    private record Flat(Face face, float at, float a0, float a1, float b0, float b1) {}

    /** Each pair of faces that would flicker, in words. */
    static List<String> of(ShipMesh.Model m) {
        Map<Long, List<Flat>> planes = new HashMap<>();
        List<String> out = new ArrayList<>();
        for (List<Face> some : List.of(m.faces(), m.tools())) for (Face f : some) {
            if (f.box().mat() == ShipMesh.Mat.FLAME || f.box().moves() == ShipMesh.Moves.RAMP) continue; // see-through, or swung out onto the ground
            int along = "ew".indexOf(f.side()) >= 0 ? 0 : "ud".indexOf(f.side()) >= 0 ? 1 : 2, a = (along + 1) % 3, b = (along + 2) % 3;
            float[] lo = f.corners()[0].clone(), hi = lo.clone();
            for (float[] c : f.corners()) for (int k = 0; k < 3; k++) {
                lo[k] = Math.min(lo[k], c[k]);
                hi[k] = Math.max(hi[k], c[k]);
            }
            Flat is = new Flat(f, lo[along], lo[a], hi[a], lo[b], hi[b]);
            long slot = (long) Math.floor(is.at / NEAR);
            for (long s = slot - 1; s <= slot + 1; s++) for (Flat o : planes.getOrDefault(s * 128 + f.side(), List.of()))
                if (Math.abs(o.at - is.at) < NEAR && Math.min(o.a1, is.a1) - Math.max(o.a0, is.a0) > WIDE && Math.min(o.b1, is.b1) - Math.max(o.b0, is.b0) > WIDE)
                    out.add(f.side() + " " + o.face.box().mat() + "/" + f.box().mat() + " " + Math.min(o.face.cell(), f.cell()) + "-" + Math.max(o.face.cell(), f.cell())
                            + " by " + (Math.min(o.a1, is.a1) - Math.max(o.a0, is.a0)) + " x " + (Math.min(o.b1, is.b1) - Math.max(o.b0, is.b0)));
            planes.computeIfAbsent(slot * 128 + f.side(), k -> new ArrayList<>()).add(is);
        }
        return out;
    }
}
