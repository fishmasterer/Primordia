package dev.primordia.core;

import dev.primordia.core.anim.ArmyFlag;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopLook;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.List;

/**
 * The belt that holds an army's flag lies on the body that wears it, and the pole stands on its back (Sky, 27 Dec 2026: "why does
 * the frame for the flag look so awkward on him").
 */
final class ArmyFlagTests {
    private ArmyFlagTests() {}

    private static final PartLookup PARTS = TroopParts.with(RealParts.PARTS);
    /** The widest gap between leather and body, as a share of the belt's own size: a bent body leaves a small hollow under it. */
    private static final double GAP = 0.1;

    static void run() {
        Troop troop = Troop.all().get(0);
        ArtLookup art = RealParts.art();
        List<Genome> all = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (String kit : RealParts.ALL.keySet()) {
            if (!kit.contains(":kit_home_")) continue;
            Genome g = HomeBodies.wear(LookPreview.starter(Paint.DEFAULT), kit, RealParts.PARTS);
            all.add(g);
            names.add(kit);
            all.add(bent(g));
            names.add(kit + " upright");
        }
        for (int i = 0; i < 78; i++) {
            all.add(RealParts.species(7000 + i / 39, i % 13, i / 13 % 6));
            names.add("species " + i);
        }
        List<String> loose = new ArrayList<>(), floating = new ArrayList<>(), cloaked = new ArrayList<>();
        java.util.stream.IntStream.range(0, all.size()).parallel().forEach(i -> {
            TroopLook.Look of = TroopLook.of(all.get(i), troop, RealParts.PARTS);
            double size = of.body().size();
            CreatureRig rig = new CreatureRig(of.genome(), PARTS);
            CreatureLook look = CreatureLook.build(of.genome(), PARTS, rig, art, of.body());
            CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
            CreatureRig.Pose stands = rig.pose(rest, CreatureRig.FLAT, look.lift());
            List<OrientedBox> boxes = BodyMesher.build(of.genome(), PARTS, rig, stands, rest, 0, look, FaceInput.NONE), body = boxes.subList(0, look.bodyBoxes());
            ArmyFlag flag = ArmyFlag.cut(stands, boxes, look.bodyBoxes(), size);
            List<OrientedBox> belt = flag.pole(stands, size, false).stream().filter(b -> b.paint() == OrientedBox.Paint.DETAIL).toList();
            Vec3 mid = belt.stream().map(OrientedBox::center).reduce(new Vec3(0, 0, 0), Vec3::add).scale(1.0 / belt.size());
            double wide = belt.stream().mapToDouble(b -> b.center().distanceTo(mid)).max().orElse(0), gap = 0;
            for (OrientedBox b : belt) gap = Math.max(gap, gap(b, body));
            List<OrientedBox> pole = flag.pole(stands, size, true);
            double foot = pole.stream().mapToDouble(b -> body.stream().mapToDouble(c -> apart(b, c)).min().orElse(9)).min().orElse(9) * size;
            synchronized (loose) {
                if (gap > GAP * wide) loose.add(String.format("%s: %.2f", names.get(i), gap / wide));
                if (foot > 0.12) floating.add(String.format("%s: %.2f blocks", names.get(i), foot));
                if (pole.stream().anyMatch(b -> b.paint() == OrientedBox.Paint.DETAIL) || pole.stream().filter(b -> b.paint() == OrientedBox.Paint.ACCENT).count() != 1) cloaked.add(names.get(i));
            }
        });
        CoreTests.check("A flag's belt lies on all " + all.size() + " bodies: " + loose.size() + " " + loose.stream().sorted().limit(12).toList(), loose.isEmpty());
        CoreTests.check("Its pole stands on them: " + floating.stream().sorted().limit(12).toList(), floating.isEmpty());
        CoreTests.check("Under a cloak only the pole and its knob show: " + cloaked, cloaked.isEmpty());
    }

    /** The same body bent up from the hips, as a player can in the editor. */
    private static Genome bent(Genome g) {
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments().stream().map(s -> s.t() < 0.35 ? s : s.withPitch(120)).toList(), g.spineLength(), g.parts(), g.paint(), g.generation(), g.dnaSpent(), g.build());
    }

    /** How far the inner face of a piece of the belt is from the body at the nearest place along it. */
    private static double gap(OrientedBox piece, List<OrientedBox> body) {
        double least = 9;
        for (int i = -4; i <= 4; i++) for (int k = -1; k <= 1; k++) {
            Vec3 p = piece.center().sub(piece.ay().scale(piece.hy())).add(piece.ax().scale(piece.hx() * i / 4)).add(piece.az().scale(piece.hz() * k));
            for (OrientedBox b : body) least = Math.min(least, away(b, p));
        }
        return least;
    }

    /** How far apart two boxes are, by the corners and the middle of the first. */
    private static double apart(OrientedBox a, OrientedBox b) {
        double least = away(b, a.center());
        for (int i = 0; i < 8; i++) least = Math.min(least, away(b, a.corner(i)));
        return least;
    }

    private static double away(OrientedBox b, Vec3 p) {
        Vec3 at = p.sub(b.center());
        double x = Math.max(0, Math.abs(at.dot(b.ax())) - b.hx()), y = Math.max(0, Math.abs(at.dot(b.ay())) - b.hy()), z = Math.max(0, Math.abs(at.dot(b.az())) - b.hz());
        return Math.sqrt(x * x + y * y + z * z);
    }

    public static void main(String[] a) { run(); }
}
