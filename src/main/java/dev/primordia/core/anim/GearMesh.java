package dev.primordia.core.anim;

import dev.primordia.core.voyage.GearRules.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * Captain's gear on a posed body, as boxes built from the spine the way {@link TrainingMarks} are, so it sits on a body of
 * any size, with or without arms or legs. Sizes follow the body's own radius.
 */
public final class GearMesh {
    private GearMesh() {}

    public record Piece(OrientedBox box, int rgb) {}

    static final int STEEL = 0x8A96A3, DARK = 0x3C4450, TEAL = 0x4FD8CC, GOLD = 0xE0B04A, CLOTH = 0xD8C9A0, WHITE = 0xF2F2F2, RED = 0xD04848;

    /** @param open whether a glider's vanes are spread */
    public static List<Piece> boxes(Kind kind, int tier, CreatureRig rig, CreatureRig.Pose pose, boolean open) {
        List<Piece> out = new ArrayList<>();
        List<Vec3> spine = pose.spine();
        int n = spine.size() - 1;
        if (n < 1) return out;
        int mid = n / 2, back = Math.max(0, mid - 1), front = Math.max(mid, n - 2);
        // The tier shows in the trim: teal, then gold, then white light.
        int trim = tier >= 3 ? WHITE : tier == 2 ? GOLD : TEAL;
        switch (kind) {
            case SHIELD_BAND -> {
                add(out, spine, rig, mid, n, trim, (r, l) -> new double[]{0, 0, 0, r * 1.07 + 0.02, r * 0.97 + 0.02, Math.min(l * 0.3, 0.06)});
                add(out, spine, rig, mid, n, STEEL, (r, l) -> new double[]{0, r * 0.95 + 0.03, 0, r * 0.3, 0.04, Math.min(l * 0.5, 0.1)});
            }
            case JUMP_PACK -> {
                for (int side = -1; side <= 1; side += 2) {
                    int sd = side;
                    add(out, spine, rig, back, n, STEEL, (r, l) -> new double[]{sd * r * 0.4, r * 1.1 + 0.02, 0, r * 0.28, r * 0.28 + 0.02, Math.min(l * 0.8, r * 1.1)});
                    add(out, spine, rig, back, n, trim, (r, l) -> new double[]{sd * r * 0.4, r * 1.1 + 0.02, -Math.min(l * 0.8, r * 1.1), r * 0.2, r * 0.2 + 0.01, 0.03});
                }
            }
            case GLIDER -> {
                add(out, spine, rig, mid, n, DARK, (r, l) -> new double[]{0, r * 0.98 + 0.02, 0, r * 0.25, 0.04, Math.min(l * 0.7, r)});
                for (int side = -1; side <= 1; side += 2) {
                    int sd = side;
                    add(out, spine, rig, mid, n, CLOTH, (r, l) -> open ? new double[]{sd * (r * 1.6 + 0.15), r * 0.95 + 0.03, 0, r * 1.3 + 0.15, 0.015, Math.max(l * 0.8, r * 0.6)}
                            : new double[]{sd * (r * 0.62), r * 0.95 + 0.03, 0, r * 0.35, 0.02, Math.max(l * 0.7, r * 0.5)});
                    add(out, spine, rig, mid, n, trim, (r, l) -> new double[]{sd * (open ? r * 2.9 + 0.3 : r * 0.97), r * 0.95 + 0.03, 0, 0.02, 0.025, Math.max(l * 0.7, r * 0.5)});
                }
            }
            case STRIDERS -> {
                boolean feet = false;
                for (BodyMesher.ArmourPlate p : BodyMesher.armour(rig, pose)) {
                    if (p.slot() != BodyMesher.ArmourSlot.FEET) continue;
                    OrientedBox b = p.box();
                    out.add(new Piece(new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx() * 1.12, b.hy() * 1.12, b.hz() * 0.45, OrientedBox.Paint.WHITE), trim));
                    feet = true;
                }
                // A body with no legs wears its band by the tail.
                if (!feet) add(out, spine, rig, 0, n, trim, (r, l) -> new double[]{0, 0, 0, r * 1.07 + 0.02, r * 0.97 + 0.02, Math.min(l * 0.4, 0.08)});
            }
            case MENDER -> {
                add(out, spine, rig, front, n, WHITE, (r, l) -> new double[]{r * 0.85 + 0.03, r * 0.35, 0, r * 0.18 + 0.02, r * 0.26 + 0.02, r * 0.26 + 0.02});
                add(out, spine, rig, front, n, RED, (r, l) -> new double[]{r * 1.03 + 0.055, r * 0.35, 0, 0.01, r * 0.2, r * 0.06});
                add(out, spine, rig, front, n, RED, (r, l) -> new double[]{r * 1.03 + 0.055, r * 0.35, 0, 0.01, r * 0.06, r * 0.2});
                add(out, spine, rig, front, n, trim, (r, l) -> new double[]{r * 0.85 + 0.03, r * 0.62 + 0.03, 0, r * 0.1 + 0.01, 0.02, r * 0.1 + 0.01});
            }
            case PACK_CALLER -> {
                add(out, spine, rig, front, n, CLOTH, (r, l) -> new double[]{-(r * 0.85 + 0.03), r * 0.3, 0, r * 0.13 + 0.01, r * 0.13 + 0.01, r * 0.5 + 0.03});
                add(out, spine, rig, front, n, trim, (r, l) -> new double[]{-(r * 0.85 + 0.03), r * 0.3, r * 0.5 + 0.05, r * 0.22 + 0.015, r * 0.22 + 0.015, 0.035});
            }
        }
        return out;
    }

    private static void add(List<Piece> out, List<Vec3> spine, CreatureRig rig, int i, int n, int rgb, TrainingMarks.Shape shape) {
        out.add(new Piece(TrainingMarks.onSection(spine, rig, i, n, shape, OrientedBox.Paint.WHITE), rgb));
    }
}
