package dev.primordia.core;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipMesh;

/**
 * Prints every hull's faces, and the parts' own sheet, for {@code tools/ship-preview/paint.py}, which paints the textures and the previews:
 * {@code # hull width height}, then one face a line: side, material, texels wide and high, place on the texture,
 * and the four corners in pixels.
 */
public final class ShipMeshExport {
    public static void main(String[] args) {
        for (Hull h : Hull.values()) {
            System.out.println("# " + h.id + " " + ShipMesh.ATLAS_W + " " + ShipMesh.atlasHeight(h));
            for (ShipMesh.Face f : ShipMesh.faces(h)) {
                StringBuilder b = new StringBuilder();
                b.append(f.side()).append(' ').append(f.box().mat()).append(' ').append(f.w()).append(' ').append(f.h())
                        .append(' ').append(f.u()).append(' ').append(f.v());
                for (float[] c : f.corners()) b.append(' ').append(c[0]).append(' ').append(c[1]).append(' ').append(c[2]);
                System.out.println(b);
            }
        }
        // The parts' own texture, one for every hull: each part's faces where its shape was measured.
        System.out.println("# parts " + ShipMesh.ATLAS_W + " " + ShipMesh.partsHeight());
        for (dev.primordia.core.voyage.ShipPart p : dev.primordia.core.voyage.ShipPart.values()) {
            for (ShipMesh.Face f : ShipMesh.partFaces(p)) {
                StringBuilder b = new StringBuilder();
                b.append(f.side()).append(' ').append(f.box().mat()).append(' ').append(f.w()).append(' ').append(f.h())
                        .append(' ').append(f.u()).append(' ').append(f.v());
                for (float[] c : f.corners()) b.append(' ').append(c[0]).append(' ').append(c[1]).append(' ').append(c[2]);
                System.out.println(b);
            }
        }
    }
}
