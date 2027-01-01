package dev.primordia.core;

import dev.primordia.core.anim.ArmyFlag;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.Cloak;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.Dress;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.KinWear;
import dev.primordia.core.look.ToolHold;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.core.look.Skin;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.TroopLook;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.List;

/**
 * Lords and rulers at their true size beside their troops, drawn with no game running: {@code LordLineUp out.png width height
 * blocksWide yaw pitch gap who:colour:weapon:world:row:index...}, where who is lord, ruler, one of {@link KinWear#REGENTS} (its colour is then the empire's, on its people's hide), folk for one of its people, or the id of a troop, and weapon a model or "-".
 */
public final class LordLineUp {
    private static final PartLookup PARTS = TroopParts.with(RealParts.PARTS);
    private static final double PHASE = Double.parseDouble(System.getProperty("phase", "0")), MOVING = Double.parseDouble(System.getProperty("moving", "0")), ROLL = Double.parseDouble(System.getProperty("roll", "0"));
    /** The number on an army's flag that each of them carries, or none. */
    private static final int FLAG = Integer.getInteger("flag", 0);
    static final double LORD = 1.2, RULER = 1.4;

    private record Group(List<OrientedBox> boxes, Img skin, List<Cloak.Sheet> cloth) {
        Group(List<OrientedBox> boxes, Img skin) { this(boxes, skin, List.of()); }
    }

    public static void main(String[] a) throws Exception {
        int w = Integer.parseInt(a[1]), h = Integer.parseInt(a[2]);
        double wide = Double.parseDouble(a[3]), yaw = Double.parseDouble(a[4]), pitch = Double.parseDouble(a[5]), gap = Double.parseDouble(a[6]);
        List<List<Group>> all = new ArrayList<>();
        List<double[]> spans = new ArrayList<>();
        double total = 0;
        for (int i = 7; i < a.length; i++) {
            List<Group> of = stand(a[i].split(":"), yaw);
            double lo = 9e9, hi = -9e9;
            for (OrientedBox b : of.get(0).boxes) for (int k = 0; k < 8; k++) {
                lo = Math.min(lo, b.corner(k).x());
                hi = Math.max(hi, b.corner(k).x());
            }
            all.add(of);
            spans.add(new double[]{lo, hi});
            total += hi - lo + (i > 7 ? gap : 0);
        }
        LookPreview r = new LookPreview(w, h);
        double far = 40, high = wide * h / w;
        LookPreview.Cam o = LookPreview.Cam.orbit(new Vec3(0, high * 0.42, 0), 180, pitch, far, 0, 0, w, h), c = new LookPreview.Cam(o.eye(), o.right(), o.up(), o.fwd(), w / wide * far, 0, 0, w, h);
        r.clear(0x9CC7F0, 0xD7E8F7, c);
        for (int x = -24; x < 24; x++) for (int z = -14; z < 8; z++) {
            double sx = Math.sin(Math.toRadians(yaw)) * ROLL, sz = Math.cos(Math.toRadians(yaw)) * ROLL;
            r.quad(c, new Vec3[]{new Vec3(x, 0, z).add(new Vec3(-sx, 0, -sz)), new Vec3(x + 1, 0, z).add(new Vec3(-sx, 0, -sz)), new Vec3(x + 1, 0, z + 1).add(new Vec3(-sx, 0, -sz)), new Vec3(x, 0, z + 1).add(new Vec3(-sx, 0, -sz))}, null, null, (x + z & 1) == 0 ? 0x9DB06A : 0x95A862, 1, false);
        }
        double at = -total / 2;
        for (int i = 0; i < all.size(); i++) {
            Vec3 to = new Vec3(at - spans.get(i)[0], 0, 0);
            for (Group g : all.get(i)) for (Cloak.Sheet b : g.cloth) {
                Cloak.Sheet at0 = b.moved(p -> p.add(to));
                boolean in = b.out().dot(o.eye().sub(at0.corners()[0])) < 0;
                float[][] uv = new float[4][];
                for (int k = 0; k < 4; k++) uv[k] = new float[]{b.uv()[k * 2], b.uv()[k * 2 + 1]};
                r.quad(c, at0.corners(), uv, g.skin, 0x888888, LookPreview.light(in ? b.out().scale(-1) : b.out()) * (in ? Cloak.Sheet.INSIDE : 1), false);
            }
            for (Group g : all.get(i)) for (OrientedBox b : g.boxes)
                r.box(c, new OrientedBox(b.center().add(to), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), b.paint(), b.skin()), g.skin, 0x888888, false);
            at += spans.get(i)[1] - spans.get(i)[0] + gap;
        }
        r.save(a[0]);
    }

    private static List<Group> stand(String[] s, double yaw) throws Exception {
        int colour = Integer.parseInt(s[1], 16);
        Genome g = RealParts.species(Long.parseLong(s[3]), Integer.parseInt(s[4]), Integer.parseInt(s[5]));
        int kind = KinWear.REGENTS.indexOf(s[0]);
        boolean folk = s[0].equals("folk");
        if (kind >= 0 || folk) {
            int hide = colour;
            java.util.function.DoubleFunction<Integer> shade = by -> { int o = 0; for (int k = 0; k <= 16; k += 8) o |= (int) Math.min(255, (hide >> k & 255) * by) << k; return o; };
            g = new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), new dev.primordia.core.genome.Paint(hide, shade.apply(0.45), shade.apply(1.35), g.paint().pattern()), g.generation(), g.dnaSpent(), g.build());
            if (!folk) colour = Dress.regentCloth(kind, hide);
        }
        boolean ruler = s[0].equals("ruler") || kind >= 0, noble = ruler || s[0].equals("lord");
        Genome on;
        TroopBody body;
        double size;
        if (noble) {
            Dress who = Dress.unpack(kind >= 0 ? Dress.regent(kind, colour, Long.parseLong(s[6])) : Dress.pack(ruler ? Dress.Job.RULER : Dress.Job.LORD, colour, Dress.leader(Long.parseLong(s[6]))), g.paint().base());
            Genome own = TroopLook.lord(g, who, RealParts.PARTS);
            KinWear.Look of = KinWear.dressed(own, who);
            on = of.genome();
            body = of.body();
            size = (ruler ? RULER : LORD) * body.size();
        } else if (folk) {
            on = g;
            body = TroopBody.NONE;
            size = 1;
        } else {
            TroopLook.Look of = TroopLook.of(g, Troop.all().stream().filter(t -> t.id().equals(s[0])).findFirst().orElseThrow(), RealParts.PARTS);
            on = of.genome();
            body = of.body().of(colour);
            size = body.size();
        }
        CreatureRig rig = new CreatureRig(on, PARTS);
        CreatureLook look = CreatureLook.build(on, PARTS, rig, RealParts.art(), body);
        CreatureRig.Motion still = new CreatureRig.Motion(PHASE % 1, 1 + PHASE * 0.924, 0, MOVING), rest = new CreatureRig.Motion(0, 0, 0, 0);
        if (Boolean.getBoolean("stride")) System.out.println("stride " + rig.plan().stepLength() / rig.plan().duty() * size);
        List<OrientedBox> boxes = look.mesh(PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE).boxes();
        Img skin = noble ? LivingSkin.of(look, look.mesh(PARTS, rig, rig.pose(rest, CreatureRig.FLAT), rest, 0, FaceInput.NONE)).atlas() : look.atlas();
        if (noble) { // nobody small is overlooked
            double tall = 0;
            for (OrientedBox b : boxes) for (int k = 0; k < 8; k++) tall = Math.max(tall, b.corner(k).y());
            size = Math.max(size, (ruler ? 2.2 : 1.9) / tall);
        }
        List<Group> out = new ArrayList<>(List.of(new Group(turned(boxes, size, yaw), skin)));
        if (noble) {
            CreatureRig.Pose stands = rig.pose(rest, CreatureRig.FLAT), now = rig.pose(still, CreatureRig.FLAT);
            var plain = look.mesh(PARTS, rig, stands, rest, 0, FaceInput.NONE).boxes();
            double by = size, turn = Math.toRadians(yaw);
            Cloak cloak = Cloak.cut(stands, plain.subList(0, look.bodyBoxes()), plain, size);
            out.add(new Group(List.of(), tint(LookPreview.png("/assets/primordia/textures/entity/cloak.png"), muted(colour)), cloak.cloth(now, still, size, Boolean.getBoolean("far")).stream().map(b -> b.moved(p -> BodyMesher.rotate(p, Vec3.UP, turn).scale(by))).toList()));
            for (OrientedBox b : cloak.clasp(now, size)) out.add(new Group(turned(List.of(flat(b)), size, yaw), plain(b.paint() == OrientedBox.Paint.ACCENT ? 0xC79A45 : mix(muted(colour), 0, 0.35))));
        }
        if (FLAG > 0) {
            CreatureRig.Pose stands = rig.pose(rest, CreatureRig.FLAT), now = rig.pose(still, CreatureRig.FLAT);
            ArmyFlag flag = ArmyFlag.cut(stands, look.mesh(PARTS, rig, stands, rest, 0, FaceInput.NONE).boxes(), look.bodyBoxes(), size);
            for (OrientedBox b : flag.pole(now, size, noble)) out.add(new Group(turned(List.of(flat(b)), size, yaw), plain(ArmyFlag.pole(b.paint()))));
            Vec3 top = BodyMesher.rotate(flag.top(now, size), Vec3.UP, Math.toRadians(yaw)).scale(size);
            for (OrientedBox b : ArmyFlag.cloth(FLAG, 0)) out.add(new Group(List.of(flat(new OrientedBox(b.center().add(top), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), b.paint()))), plain(ArmyFlag.cloth(colour, b.paint()))));
        }
        if (!s[2].equals("-")) out.add(new Group(turned(held(s[2], ToolHold.of(on, PARTS, rig, look, "tribe_chief_staff").now(dev.primordia.core.look.Grasp.hold(on, PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, look), rig.pose(still, CreatureRig.FLAT), still), KinWear.toolSize(on.maxRadius()) * 1.25), size, yaw),
                LookPreview.png("/assets/primordia/textures/item/tribe_tools.png")));
        return out;
    }

    private static OrientedBox flat(OrientedBox b) { return new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), b.paint(), new Skin(new float[]{0,0,1,1, 0,0,1,1, 0,0,1,1, 0,0,1,1, 0,0,1,1, 0,0,1,1}, false)); }

    private static Img plain(int rgb) { return new Img(1, 1, new int[]{0xFF000000 | rgb}); }

    static int mix(int a, int b, double t) {
        int o = 0;
        for (int k = 0; k <= 16; k += 8) o |= (int) Math.round((a >> k & 255) * (1 - t) + (b >> k & 255) * t) << k;
        return o;
    }

    static int muted(int rgb) { return mix(rgb, 0x6A5F55, 0.3); }

    private static Img tint(Img t, int rgb) {
        int[] o = t.argb().clone();
        for (int i = 0; i < o.length; i++) { double g = (o[i] & 255) / 214.0; int c = 0; for (int k = 0; k <= 16; k += 8) c |= (int) Math.min(255, (rgb >> k & 255) * g) << k; o[i] = 0xFF000000 | c; }
        return new Img(t.w(), t.h(), o);
    }

    private static List<OrientedBox> turned(List<OrientedBox> boxes, double size, double yaw) {
        Vec3 up = Vec3.UP;
        double by = Math.toRadians(yaw);
        return boxes.stream().map(b -> new OrientedBox(BodyMesher.rotate(b.center(), up, by).scale(size), BodyMesher.rotate(b.ax(), up, by), BodyMesher.rotate(b.ay(), up, by), BodyMesher.rotate(b.az(), up, by),
                b.hx() * size, b.hy() * size, b.hz() * size, b.paint(), b.skin())).toList();
    }

    /** An item's model as {@code CreatureRenderer} holds it. */
    private static List<OrientedBox> held(String model, ToolHold.Held at, double size) throws java.io.IOException {
        var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of(model))).getAsJsonObject();
        List<OrientedBox> out = new ArrayList<>();
        Vec3[] lie = at.lie();
        for (var e : json.getAsJsonArray("elements")) {
            var o = e.getAsJsonObject();
            double[] lo = three(o, "from"), hi = three(o, "to");
            Vec3[] ax = {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};
            Vec3 mid = new Vec3((lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2);
            if (o.has("rotation")) {
                var t = o.getAsJsonObject("rotation");
                double[] from = three(t, "origin");
                Vec3 about = new Vec3(from[0], from[1], from[2]), round = ax["xyz".indexOf(t.get("axis").getAsString())];
                double by = Math.toRadians(t.get("angle").getAsDouble());
                mid = BodyMesher.rotate(mid.sub(about), round, by).add(about);
                for (int k = 0; k < 3; k++) ax[k] = BodyMesher.rotate(ax[k], round, by);
            }
            double k = size / 32;
            Vec3 put = across(lie, mid.sub(KinWear.GRIP)).scale(size / 16);
            for (int i = 0; i < 3; i++) ax[i] = across(lie, ax[i]);
            float[] uv = new float[24];
            String[] sides = {"west", "east", "down", "up", "north", "south"};
            for (int f = 0; f < 6; f++) for (int i = 0; i < 4; i++) uv[f * 4 + i] = o.getAsJsonObject("faces").getAsJsonObject(sides[f]).getAsJsonArray("uv").get(i).getAsFloat() * 4;
            out.add(new OrientedBox(at.at().add(put), ax[0], ax[1], ax[2], (hi[0] - lo[0]) * k, (hi[1] - lo[1]) * k, (hi[2] - lo[2]) * k, OrientedBox.Paint.BASE, new Skin(uv, false)));
        }
        return out;
    }

    private static Vec3 across(Vec3[] axes, Vec3 v) { return axes[0].scale(v.x()).add(axes[1].scale(v.y())).add(axes[2].scale(v.z())); }

    private static double[] three(com.google.gson.JsonObject o, String name) {
        var a = o.getAsJsonArray(name);
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }
}
