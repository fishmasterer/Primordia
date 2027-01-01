package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher.ArmourSlot;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.Barding;
import dev.primordia.core.look.BardingPainter;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;

import java.util.ArrayList;
import java.util.List;

/** Worn armour on every body a player can start from, in every style (docs/creature-armour.md). Run by ./gradlew bardingTests. */
public final class BardingTests {
    private BardingTests() {}

    private static int failed, checks;

    private static void check(String what, boolean ok) {
        checks++;
        if (ok) return;
        failed++;
        System.out.println("FAIL " + what);
    }

    public static void main(String[] args) {
        var art = RealParts.art();
        Genome plain = LookPreview.starter(Paint.DEFAULT);
        List<String> kits = new ArrayList<>(RealParts.ALL.keySet().stream().filter(id -> id.startsWith("primordia:kit_home_")).toList());
        check("there are home bodies to dress: " + kits.size(), kits.size() > 15);
        kits.add("");
        for (String kit : kits) {
            Genome g = kit.isEmpty() ? plain : HomeBodies.wear(plain, kit, RealParts.PARTS);
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            body(kit.isEmpty() ? "plain" : kit, rig, CreatureLook.build(g, RealParts.PARTS, rig, art));
        }
        Genome legless = plain.withParts(plain.parts().stream().filter(p -> !p.partId().contains("leg")).toList());
        CreatureRig rig = new CreatureRig(legless, RealParts.PARTS);
        var rest = mesh(rig, CreatureLook.build(legless, RealParts.PARTS, rig, art), 0, 0);
        check("a legless body wears leggings on its rear", !Barding.cut(rest.boxes(), rest.wear(), ArmourSlot.LEGS, Barding.Style.PLATE).plates().isEmpty());
        check("and no boots", Barding.cut(rest.boxes(), rest.wear(), ArmourSlot.FEET, Barding.Style.PLATE).plates().isEmpty());
        styles();
        System.out.println(checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static CreatureLook.Mesh mesh(CreatureRig rig, CreatureLook look, double cycle, double moving) {
        var m = new CreatureRig.Motion(cycle, 0, 0, moving);
        return look.mesh(RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, 0, FaceInput.NONE);
    }

    private static void body(String name, CreatureRig rig, CreatureLook look) {
        var rest = mesh(rig, look, 0, 0);
        var walk = mesh(rig, look, 0.3, 1);
        check(name + ": as many places to hang armour in every pose", rest.wear().frames().size() == walk.wear().frames().size());
        List<Vec3[]> eyes = new ArrayList<>();
        for (OrientedBox b : rest.boxes()) if (b.paint() == OrientedBox.Paint.WHITE && b.skin() != null) eyes.add(new Vec3[]{b.center(), b.az()});
        check(name + " has eyes", !eyes.isEmpty());
        for (Barding.Style style : Barding.Style.values()) for (ArmourSlot slot : ArmourSlot.values()) {
            String what = name + " " + style + " " + slot;
            Barding.Piece piece = Barding.cut(rest.boxes(), rest.wear(), slot, style);
            check(what + " has somewhere to go", !piece.plates().isEmpty());
            List<OrientedBox> still = piece.in(rest.wear()), moved = piece.in(walk.wear());
            check(what + " keeps all its plates on the move", still.size() == piece.plates().size() && moved.size() == still.size());
            for (List<OrientedBox> worn : List.of(still, moved)) for (OrientedBox b : worn) {
                var on = worn == still ? rest : walk;
                double near = on.boxes().stream().mapToDouble(o -> gap(o, b.center())).min().orElse(9);
                check(what + " lies on the body (" + near + ")", near < 0.4); // the tips of a dark helmet's horns are the farthest
            }
            if (slot == ArmourSlot.HEAD) for (Vec3[] eye : eyes) for (double d = 0; d < 0.5; d += 0.01) {
                Vec3 at = eye[0].add(eye[1].scale(d));
                if (still.stream().anyMatch(b -> gap(b, at) <= 0)) {
                    check(what + " leaves the eyes free", false);
                    break;
                }
            }
            Img img = BardingPainter.paint(piece, style, new BardingPainter.Colours(GREYS, GREYS, GREYS));
            for (var s : piece.skins()) for (int f = 0; f < 6; f++) if (!s.bare(f)) check(what + "'s picture holds every face", s.uv()[f * 4 + 2] <= img.w() && s.uv()[f * 4 + 3] <= img.h());
        }
        // A far body is drawn from shared poses: they have to know where its armour hangs as well.
        var far = new MeshLod.Keyframes(m -> new MeshLod.Posed(rig.pose(m, CreatureRig.FLAT, look.lift()), rest.boxes()).wearing(rest.wear())).get(new CreatureRig.Motion(0, 0, 0, 0));
        check(name + ": armour stays on far away", far.wear() != null);
    }

    private static final int[] GREYS = {0x101010, 0x303030, 0x505050, 0x808080, 0xB0B0B0, 0xF0F0F0};

    /** How far a point is from a box, 0 inside it. */
    private static double gap(OrientedBox b, Vec3 p) {
        Vec3 d = p.sub(b.center());
        double x = Math.max(0, Math.abs(d.dot(b.ax())) - b.hx()), y = Math.max(0, Math.abs(d.dot(b.ay())) - b.hy()), z = Math.max(0, Math.abs(d.dot(b.az())) - b.hz());
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static void styles() {
        check("iron is plate", Barding.Style.of("iron", false) == Barding.Style.PLATE);
        check("our hide is hide", Barding.Style.of("hide", true) == Barding.Style.HIDE);
        check("another mod's armour is plate, or leather if it takes dye", Barding.Style.of("mythril", false) == Barding.Style.PLATE && Barding.Style.of("silk", true) == Barding.Style.LEATHER);
        Img one = new Img(2, 1);
        one.set(0, 0, 0xFF8080FF);
        int[] t = BardingPainter.tones(one, 0xFFFFFF);
        for (int i = 1; i < t.length; i++) check("a texture of one colour still gives light and shade", (t[i] & 255) >= (t[i - 1] & 255) && t[i] != t[0]);
        check("an empty texture gives none", BardingPainter.tones(new Img(2, 2), 0xFFFFFF) == null);
    }
}
