package dev.primordia.core;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipMesh;

/** Prints each hull's boxes for tools/vehicle-preview/render.py (same format as {@link VehicleMeshExport}). */
public final class ShipMeshExport {
    public static void main(String[] args) {
        for (Hull h : Hull.values()) {
            System.out.println("# " + h.id + " ede6d6 3e8e9e LAND");
            for (var p : ShipMesh.pieces(h, 0, 0.8))
                System.out.println(p.x() + " " + p.y() + " " + p.z() + " " + p.hx() + " " + p.hy() + " " + p.hz() + " " + p.role() + " " + p.turn() + " " + p.roll() + " " + p.yaw());
        }
    }
}
