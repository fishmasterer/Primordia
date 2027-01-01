package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook.Frame;
import dev.primordia.core.look.CreatureLook.Hold;
import dev.primordia.core.look.CreatureLook.Mount;
import dev.primordia.core.look.MobPieces.Hide;
import dev.primordia.core.look.MobPieces.Mood;
import dev.primordia.core.part.PartTiers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** More of the parts that Minecraft's own mobs are known by (tools/art/redesign/fine_beasts.py), beside those of {@link MobPieces}. */
final class BeastPieces {
    private BeastPieces() {}

    private static final double PX = 1 / 16.0;
    private static final Set<String> ALL = Set.of("ravager_horns", "squid_arms", "breeze_coil", "puffer_spines", "woolly_fleece", "strider_bristles", "hoglin_mane", "shulker_lid");

    private static String name(String id) { return PartTiers.baseOf(id).substring(id.indexOf(':') + 1); }

    static boolean is(String id) { return id.startsWith("primordia:") && ALL.contains(name(id)); }

    static List<Mount> draw(CreatureLook look, List<OrientedBox> out, PartArt art, PartPlacement p, Hide hide, Frame middle, Mood m, Vec3 size, double off) {
        List<Mount> held = new ArrayList<>();
        String name = name(p.partId());
        boolean head = p.seg() >= CreatureLook.HEAD_SEG;
        switch (name) {
            case "breeze_coil" -> wind(look, out, art, p, hide, middle, m, size, off, held);
            case "woolly_fleece", "hoglin_mane" -> {
                boolean wool = name.equals("woolly_fleece");
                double[][] rows = wool ? FLEECE : MANE;
                for (int i = 0; i < rows.length; i++) {
                    double seg = p.seg() + (head ? 0.25 : 1) * rows[i][0];
                    seg = head ? Math.max(CreatureLook.HEAD_SEG, Math.min(1, seg)) : Math.max(0.04, Math.min(CreatureLook.HEAD_SEG - 0.01, seg));
                    Frame f = hide.at(seg, p.angleDeg() + rows[i][1], i);
                    if (i == 0) held.add(new Mount(Hold.SURFACE, f, 1, 1, f.o()));
                    double wave = Math.sin(2 * Math.PI * (0.3 * m.t() + off) - 0.8 * i), step = Math.sin(2 * Math.PI * 1.9 * m.t() - 0.9 * i);
                    if (wool) look.pose(out, art, CreatureLook.turned(f, p.shape()), Map.of("lock", new Vec3(3 * step * m.moving(), 13 * i % 40, 0)), 0, 0, b -> true, size.scale(rows[i][2] * (1 + 0.02 * wave)));
                    else look.pose(out, art, CreatureLook.turned(f, p.shape()), Map.of("tuft", new Vec3(5 * wave * (1 - m.rest()) + 6 * step * m.moving() - 26 * m.threat() + 22 * m.rest(), 0, 0)), 0, 0, b -> true,
                            new Vec3(size.x(), size.y() * (1 + 0.35 * m.threat()), size.z()).scale(rows[i][2]));
                }
            }
            default -> {
                for (int k = 0; k < (p.mirror() ? 2 : 1); k++) {
                    double angle = k == 0 ? p.angleDeg() : 360 - p.angleDeg(), side = Math.sin(Math.toRadians(angle)) < -1e-6 ? -1 : 1;
                    Frame on = hide.at(p.seg(), angle, k);
                    held.add(new Mount(Hold.SURFACE, on, 1, 1, on.o()));
                    boolean upright = name.equals("ravager_horns") || name.equals("strider_bristles");
                    Map<String, Vec3> pose = new HashMap<>();
                    Vec3 grown = size;
                    switch (name) {
                        case "shulker_lid" -> { lid(pose, m, off + 0.4 * k); grown = size.scale(0.86); }
                        case "ravager_horns" -> grown = size.scale(1.15);
                        case "squid_arms" -> arms(pose, m, off);
                        case "puffer_spines" -> {
                            double go = Math.max(m.threat(), 0.7 * m.cheer()), breath = Math.sin(2 * Math.PI * (0.32 * m.t() + off));
                            for (int i = 0; i < 11; i++) pose.put("spine" + i, new Vec3((48 + 5 * breath) * (1 - go) + 3 * go * Math.sin(2 * Math.PI * 6 * m.t() + i), 0, 0));
                            grown = new Vec3(size.x() * (1 + 0.3 * go), size.y() * (0.8 + 0.05 * breath + 1.7 * go), size.z() * (1 + 0.25 * go));
                        }
                        case "strider_bristles" -> {
                            for (int i = 0; i < 6; i++) {
                                double w = Math.sin(2 * Math.PI * (0.4 * m.t() + off) - 0.6 * i), s = Math.sin(2 * Math.PI * 1.9 * m.t() - 0.5 * i);
                                pose.put("hair" + i, new Vec3(0, -10 * m.moving(), 3 * w + 5 * s * m.moving() + (12 - 5 * i) * m.threat() - 10 * m.rest()));
                                pose.put("end" + i, new Vec3(0, -12 * m.moving(), 6 * Math.sin(2 * Math.PI * (0.4 * m.t() + off) - 0.6 * i - 1) + 9 * s * m.moving() + 22 * m.threat()));
                            }
                        }
                        default -> { }
                    }
                    Frame f = upright ? upright(on, side) : new Frame(on.o(), on.x().scale(side), on.y(), on.z());
                    look.pose(out, art, CreatureLook.turned(f, k == 0 ? p.shape() : p.shape().mirrored()), pose, 0, 0, b -> true, grown);
                }
            }
        }
        return held;
    }

    /** Out to its own side, up, and back, for pieces that are drawn as they stand on the side of a head. */
    private static Frame upright(Frame on, double side) {
        Vec3 up = Vec3.UP.sub(on.z().scale(Vec3.UP.dot(on.z()))).normalize(), x = up.cross(on.z()).normalize();
        double lean = on.y().dot(x);
        if (Math.abs(lean) > 0.2 ? lean < 0 : side < 0) x = x.scale(-1);
        return new Frame(on.o(), x, up, on.z());
    }

    /** The shell stands a crack open, lifts now and then for a look round, and claps up and down in a fight. */
    private static void lid(Map<String, Vec3> pose, Mood m, double off) {
        double peek = Math.max(0, Math.min(1, 3 * Math.sin(2 * Math.PI * (0.16 * m.t() + off)) - 1.2)) * (1 - m.rest()) * (1 - 0.7 * m.moving());
        double snap = m.threat() * (0.75 + 0.25 * Math.sin(2 * Math.PI * 2.2 * m.t()));
        pose.put("lid", new Vec3((7 + 15 * peek) * (1 - m.threat()) * (1 - 0.8 * m.rest()) + 44 * snap + 30 * m.cheer(), 0, 0));
        pose.put("face", new Vec3(0, 14 * Math.sin(2 * Math.PI * 0.4 * m.t()) * Math.max(peek, m.threat()), 0));
    }

    /** Each arm curls in its own time, a wave that runs down to the tip; they trail on the move and spread wide in a fight. */
    private static void arms(Map<String, Vec3> pose, Mood m, double off) {
        for (int i = 0; i < 6; i++) for (int j = 0; j < 5; j++) {
            double w = Math.sin(2 * Math.PI * (0.35 * m.t() + off) + 1.9 * i - 0.8 * j), quick = Math.sin(2 * Math.PI * 1.4 * m.t() + 1.9 * i - 0.8 * j);
            double curl = (3 + 3.5 * j) * w * (1 - 0.6 * m.rest()) + 6 * quick * m.moving();
            pose.put("arm" + i + "_" + j, new Vec3((2 + j) * Math.sin(2 * Math.PI * 0.23 * m.t() + 2.3 * i), 0, curl + m.threat() * (j == 0 ? -34 : j < 3 ? -8 : 26) + m.rest() * (j == 0 ? 8 : 12)));
        }
    }

    private static final int RIBBONS = 3, LENGTHS = 9;

    /** Three ribbons of wind that wind round the body on a slant, each thin at both ends, faster and wider in a fight. */
    private static void wind(CreatureLook look, List<OrientedBox> out, PartArt art, PartPlacement p, Hide hide, Frame middle, Mood m, Vec3 size, double off, List<Mount> held) {
        double wide = 0;
        for (int i = 0; i < 5; i++) wide = Math.max(wide, hide.at(p.seg(), -90 + 45 * i, i).o().distanceTo(middle.o()));
        Frame top = hide.at(p.seg(), 0, 2), mid = CreatureLook.turned(middle, p.shape());
        held.add(new Mount(Hold.SURFACE, top, 1, 1, top.o()));
        double far = wide + PX * size.y() * (3 + 3 * m.threat() - m.rest()), step = 6 * PX * size.x() / far;
        for (int r = 0; r < RIBBONS; r++) for (int i = 0; i < LENGTHS; i++) {
            double u = i / (LENGTHS - 1.0), a = 2 * Math.PI * ((double) r / RIBBONS + (0.16 + 0.05 * m.moving()) * m.t() + off) - step * i, thin = Math.sin(Math.PI * (0.12 + 0.8 * u));
            double low = Math.max(0.35, Math.min(1, 1.15 + 0.85 * Math.cos(a)));
            Vec3 y = mid.y().scale(Math.cos(a)).add(mid.x().scale(Math.sin(a))), z = mid.z();
            double along = PX * size.z() * (7 * (r - 1) + 9 * (u - 0.5) + 1.5 * Math.sin(2 * Math.PI * 0.5 * m.t() + r * 2));
            Vec3 o = mid.o().add(y.scale(far * (0.75 + 0.25 * low) + PX * 1.5 * Math.sin(2 * Math.PI * (0.6 * m.t()) + r + 3 * u))).add(z.scale(along));
            look.pose(out, art, new Frame(o, y.cross(z).normalize(), y, z), Map.of(), 0, 0, b -> true, new Vec3(size.x() * (0.85 + 0.15 * low), size.y() * 0.6, size.z() * (0.25 + 1.05 * thin) * low));
        }
    }

    /** Where the locks of a fleece and the tufts of a mane sit: along the body from the part's place, degrees round from it, and how big. */
    private static final double[][] FLEECE = fleece(), MANE = {{0.2, 0, 1.0}, {0.12, 0, 1.15}, {0.04, 0, 1.2}, {-0.04, 0, 1.1}, {-0.12, 0, 1.0}, {-0.2, 0, 0.9}, {-0.28, 0, 0.8}, {-0.36, 0, 0.66}};

    private static double[][] fleece() {
        List<double[]> all = new ArrayList<>();
        for (int r = 0; r < 5; r++) for (int c = -2; c <= 2; c++) {
            double angle = 34 * c + (r % 2 == 0 ? 0 : 17);
            if (Math.abs(angle) < 82) all.add(new double[]{0.13 * (r - 2), angle, 1 + 0.12 * Math.sin(5 * r + 3 * c)});
        }
        return all.toArray(double[][]::new);
    }
}
