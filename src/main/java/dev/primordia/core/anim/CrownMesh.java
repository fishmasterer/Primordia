package dev.primordia.core.anim;

import dev.primordia.core.progress.StageGoals.Style;

import java.util.ArrayList;
import java.util.List;

/**
 * The crest a King of creatures wears (docs/crowns.md), as boxes on top of the head box that is really drawn, so it sits on any body.
 * Kindred: a wreath of leaves and blossoms. Adaptive: a gold band with points. Hunter: a dark band with fangs.
 */
public final class CrownMesh {
    private CrownMesh() {}

    static final int LEAF = 0x5FA04A, LIGHT_LEAF = 0x8CC45C, BLOSSOM = 0xF6C7DC, GOLD = 0xE8B83E, GEM = 0x4FD8CC, HIDE = 0x6B2F2A, BONE = 0xEFE6D0;

    /**
     * @param drawn      the boxes of the body as it stands, of which the first {@code bodyBoxes} are the body without its parts
     */
    public static List<GearMesh.Piece> boxes(Style kind, CreatureRig rig, CreatureRig.Pose pose, List<OrientedBox> drawn, int bodyBoxes) {
        List<GearMesh.Piece> out = new ArrayList<>();
        OrientedBox head = head(rig, pose, drawn, bodyBoxes);
        if (head == null) return out;
        // The head's side that looks up, whichever way the body carries it, and the two across it.
        Vec3[] ax = {head.ax(), head.ay(), head.az()};
        double[] half = {head.hx(), head.hy(), head.hz()};
        int u = 0;
        for (int i = 1; i < 3; i++) if (Math.abs(ax[i].y()) > Math.abs(ax[u].y())) u = i;
        Vec3 up = ax[u].y() < 0 ? ax[u].scale(-1) : ax[u], x = ax[(u + 1) % 3], z = ax[(u + 2) % 3];
        double r = Math.max(0.05, 0.82 * Math.min(half[(u + 1) % 3], half[(u + 2) % 3])), t = r * 0.16;
        Vec3 foot = head.center().add(up.scale(half[u]));
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        double band = switch (kind) {
            case KINDRED -> r * 0.16;
            case HUNTER -> r * 0.14;
            default -> r * 0.2;
        };
        for (int[] s : sides) {
            Vec3 at = foot.add(x.scale(s[0] * (r - t))).add(z.scale(s[1] * (r - t))).add(up.scale(band));
            out.add(new GearMesh.Piece(new OrientedBox(at, x, up, z, s[0] != 0 ? t : r, band, s[0] != 0 ? r : t, OrientedBox.Paint.WHITE),
                    kind == Style.KINDRED ? LEAF : kind == Style.HUNTER ? HIDE : GOLD));
        }
        for (int i = 0; i < 8; i++) {
            // Round the band: the corners and the middles between them, by turns.
            double cx = i % 2 == 0 ? (i % 4 == 0 ? (i == 0 ? 1 : -1) : 0) : i == 1 || i == 7 ? 1 : -1, cz = i % 2 == 0 ? (i % 4 == 0 ? 0 : i == 2 ? 1 : -1) : i < 4 ? 1 : -1;
            Vec3 at = foot.add(x.scale(cx * (r - t))).add(z.scale(cz * (r - t))).add(up.scale(2 * band));
            boolean corner = i % 2 == 1;
            switch (kind) {
                case KINDRED -> {
                    add(out, at, x, up, z, r * 0.22, r * 0.14, corner ? LIGHT_LEAF : LEAF);
                    if (!corner) add(out, at.add(up.scale(r * 0.2)), x, up, z, r * 0.13, r * 0.1, BLOSSOM);
                }
                case HUNTER -> {
                    double tall = corner ? r * 0.55 : r * 0.32;
                    add(out, at.add(up.scale(tall * 0.5)), x, up, z, t * 1.05, tall * 0.5, BONE);
                    if (corner) add(out, at.add(up.scale(tall * 1.2)).add(x.scale(cx * t * 0.5)).add(z.scale(cz * t * 0.5)), x, up, z, t * 0.6, tall * 0.3, BONE);
                }
                default -> {
                    double tall = corner ? r * 0.34 : r * 0.2;
                    add(out, at.add(up.scale(tall)), x, up, z, t, tall, GOLD);
                    if (!corner) add(out, at.add(x.scale(cx * t * 0.7)).add(z.scale(cz * t * 0.7)).add(up.scale(-band)), x, up, z, t * 0.7, t * 0.7, GEM);
                }
            }
        }
        return out;
    }

    private static void add(List<GearMesh.Piece> out, Vec3 at, Vec3 x, Vec3 up, Vec3 z, double wide, double tall, int rgb) {
        out.add(new GearMesh.Piece(new OrientedBox(at, x, up, z, wide, tall, wide, OrientedBox.Paint.WHITE), rgb));
    }

    /** The largest box of the body near the front end of the spine; without one, the plain head. */
    private static OrientedBox head(CreatureRig rig, CreatureRig.Pose pose, List<OrientedBox> drawn, int bodyBoxes) {
        if (pose.spine().size() < 2) return null;
        OrientedBox best = null;
        double most = 0;
        for (int i = 0; i < Math.min(bodyBoxes, drawn == null ? 0 : drawn.size()); i++) {
            OrientedBox b = drawn.get(i);
            double size = b.hx() * b.hy() * b.hz();
            if (BodyMesher.spineParam(pose.spine(), b.center()) >= 0.9 && size > most) {
                most = size;
                best = b;
            }
        }
        if (best != null) return best;
        for (BodyMesher.ArmourPlate p : BodyMesher.armour(rig, pose)) if (p.slot() == BodyMesher.ArmourSlot.HEAD) best = p.box();
        return best;
    }
}
