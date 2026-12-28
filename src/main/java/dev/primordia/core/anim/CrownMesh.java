package dev.primordia.core.anim;

import dev.primordia.core.progress.StageGoals.Style;

import java.util.ArrayList;
import java.util.List;

/**
 * The crests a King of creatures and the King of the world wear (docs/crowns.md), as boxes on top of the head box that is really drawn, so it sits on any body.
 * Kindred: a wreath of leaves and blossoms. Adaptive: a gold band with points. Hunter: a dark band with fangs.
 * King of the world: a closed crown with the world on top.
 */
public final class CrownMesh {
    private CrownMesh() {}

    static final int LEAF = 0x5FA04A, LIGHT_LEAF = 0x8CC45C, BLOSSOM = 0xF6C7DC, GOLD = 0xE8B83E, GEM = 0x4FD8CC, HIDE = 0x6B2F2A, BONE = 0xEFE6D0, VELVET = 0xA5283C, SEA = 0x3F8FD0, LAND = 0x6DB34F;

    /** Where a crown sits: its foot, the head's three ways, half its width and how thick it is. */
    private record Seat(Vec3 foot, Vec3 x, Vec3 up, Vec3 z, double r, double t) {}

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /**
     * @param drawn      the boxes of the body as it stands, of which the first {@code bodyBoxes} are the body without its parts
     */
    public static List<GearMesh.Piece> boxes(Style kind, CreatureRig rig, CreatureRig.Pose pose, List<OrientedBox> drawn, int bodyBoxes) {
        List<GearMesh.Piece> out = new ArrayList<>();
        Seat seat = seat(rig, pose, drawn, bodyBoxes);
        if (seat == null) return out;
        Vec3 foot = seat.foot(), x = seat.x(), up = seat.up(), z = seat.z();
        double r = seat.r(), t = seat.t();
        double band = switch (kind) {
            case KINDRED -> r * 0.16;
            case HUNTER -> r * 0.14;
            default -> r * 0.2;
        };
        band(out, seat, band, kind == Style.KINDRED ? LEAF : kind == Style.HUNTER ? HIDE : GOLD);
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

    /** The crown of the King of the world: arches over red velvet, with the world on top. Taller than any other. */
    public static List<GearMesh.Piece> world(CreatureRig rig, CreatureRig.Pose pose, List<OrientedBox> drawn, int bodyBoxes) {
        List<GearMesh.Piece> out = new ArrayList<>();
        Seat s = seat(rig, pose, drawn, bodyBoxes);
        if (s == null) return out;
        double r = s.r(), t = s.t(), band = r * 0.18, tall = r * 0.42;
        band(out, s, band, GOLD);
        Vec3 rim = s.foot().add(s.up().scale(2 * band));
        out.add(new GearMesh.Piece(new OrientedBox(rim.add(s.up().scale(tall * 0.6)), s.x(), s.up(), s.z(), r * 0.72, tall * 0.8, r * 0.72, OrientedBox.Paint.WHITE), VELVET));
        for (int[] d : SIDES) {
            Vec3 out1 = s.x().scale(d[0]).add(s.z().scale(d[1])), side = s.x().scale(d[1]).add(s.z().scale(d[0]));
            add(out, rim.add(out1.scale(r - t)).add(s.up().scale(tall)), s.x(), s.up(), s.z(), t, tall, GOLD);
            add(out, s.foot().add(out1.scale(r)).add(s.up().scale(band)), s.x(), s.up(), s.z(), t * 0.7, t * 0.7, GEM);
            for (int e = -1; e <= 1; e += 2) if (d[0] != 0) add(out, rim.add(out1.scale(r - t)).add(side.scale(e * (r - t))).add(s.up().scale(r * 0.16)), s.x(), s.up(), s.z(), t, r * 0.16, GOLD);
        }
        Vec3 top = rim.add(s.up().scale(2 * tall));
        out.add(new GearMesh.Piece(new OrientedBox(top, s.x(), s.up(), s.z(), r, t * 0.8, t, OrientedBox.Paint.WHITE), GOLD));
        out.add(new GearMesh.Piece(new OrientedBox(top, s.x(), s.up(), s.z(), t, t * 0.78, r, OrientedBox.Paint.WHITE), GOLD));
        double globe = r * 0.3;
        Vec3 world = top.add(s.up().scale(t * 0.8 + globe));
        add(out, world, s.x(), s.up(), s.z(), globe, globe, SEA);
        add(out, world.add(s.x().scale(globe * 0.45)).add(s.up().scale(globe * 0.35)), s.x(), s.up(), s.z(), globe * 0.62, globe * 0.4, LAND);
        add(out, world.add(s.z().scale(-globe * 0.5)).add(s.up().scale(-globe * 0.4)).add(s.x().scale(-globe * 0.3)), s.x(), s.up(), s.z(), globe * 0.56, globe * 0.35, LAND);
        return out;
    }

    /** The ring on the head, of four bars. */
    private static void band(List<GearMesh.Piece> out, Seat s, double band, int rgb) {
        double r = s.r(), t = s.t();
        for (int[] d : SIDES) {
            Vec3 at = s.foot().add(s.x().scale(d[0] * (r - t))).add(s.z().scale(d[1] * (r - t))).add(s.up().scale(band));
            out.add(new GearMesh.Piece(new OrientedBox(at, s.x(), s.up(), s.z(), d[0] != 0 ? t : r, band, d[0] != 0 ? r : t, OrientedBox.Paint.WHITE), rgb));
        }
    }

    private static Seat seat(CreatureRig rig, CreatureRig.Pose pose, List<OrientedBox> drawn, int bodyBoxes) {
        OrientedBox head = head(rig, pose, drawn, bodyBoxes);
        if (head == null) return null;
        // The head's side that looks up, whichever way the body carries it, and the two across it.
        Vec3[] ax = {head.ax(), head.ay(), head.az()};
        double[] half = {head.hx(), head.hy(), head.hz()};
        int u = 0;
        for (int i = 1; i < 3; i++) if (Math.abs(ax[i].y()) > Math.abs(ax[u].y())) u = i;
        Vec3 up = ax[u].y() < 0 ? ax[u].scale(-1) : ax[u], x = ax[(u + 1) % 3], z = ax[(u + 2) % 3];
        double r = Math.max(0.05, 0.82 * Math.min(half[(u + 1) % 3], half[(u + 2) % 3])), t = r * 0.16;
        return new Seat(head.center().add(up.scale(half[u])), x, up, z, r, t);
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
