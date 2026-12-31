package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.Dress;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.KinWear;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.core.look.ToolHold;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.List;

/**
 * A tribe's people in what each job wears, drawn with no game running: {@code KinLineUp out.png tribeColour yaw widthEach world:row:index...},
 * a row for each species. {@code KIN_JOBS} in the environment, such as {@code guard,healer:3:war}, picks who stands in a row.
 */
public final class KinLineUp {
    private static final PartLookup PARTS = TroopParts.with(RealParts.PARTS);

    public static void main(String[] a) throws Exception {
        int colour = Integer.parseInt(a[1], 16), each = Integer.parseInt(a[3]);
        double yaw = Double.parseDouble(a[2]);
        String env = System.getenv("KIN_JOBS");
        String[] who = (env == null ? "none,plain,gatherer:1,hunter:3,builder:1,guard:2,trader:1,healer:2" : env).split(",");
        int rows = a.length - 4, high = (int) (each * 0.95);
        LookPreview r = new LookPreview(each * who.length, high * rows);
        for (int row = 0; row < rows; row++) {
            String[] s = a[4 + row].split(":");
            Genome g = RealParts.species(Long.parseLong(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]));
            double tall = 0, wide = 0;
            for (int pass = 0; pass < 2; pass++) for (int i = 0; i < who.length; i++) {
                String[] w = who[i].split(":");
                Dress d = w[0].equals("none") ? Dress.NONE : Dress.of(Dress.Job.of(w[0]), w.length > 1 ? Integer.parseInt(w[1]) : 0, w.length > 2 && w[2].equals("war"), colour, g.paint().base()).with(w.length > 3 ? Dress.face(new java.util.UUID(Long.parseLong(w[3]), 77)) : 0);
                KinWear.Look of = KinWear.dressed(g, d);
                CreatureRig rig = new CreatureRig(of.genome(), PARTS);
                CreatureLook look = CreatureLook.build(of.genome(), PARTS, rig, RealParts.art(), of.body());
                CreatureRig.Motion still = new CreatureRig.Motion(0, 1, 0, 0);
                CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
                List<OrientedBox> boxes = look.mesh(PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE).boxes();
                if (pass == 0) {
                    for (OrientedBox b : boxes) for (int k = 0; k < 8; k++) {
                        tall = Math.max(tall, b.corner(k).y());
                        wide = Math.max(wide, Math.max(Math.abs(b.corner(k).x()), Math.abs(b.corner(k).z())));
                    }
                    continue;
                }
                Img skin = LivingSkin.of(look, look.mesh(PARTS, rig, rig.pose(rest, CreatureRig.FLAT), rest, 0, FaceInput.NONE)).atlas();
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, tall * 0.48, 0), yaw, 12, Math.max(tall * 0.6, wide * 0.8) / Math.tan(Math.toRadians(15)), i * each, row * high, each, high);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                for (int x = -4; x < 4; x++) for (int z = -4; z < 4; z++)
                    r.quad(c, new Vec3[]{new Vec3(x, 0, z), new Vec3(x + 1, 0, z), new Vec3(x + 1, 0, z + 1), new Vec3(x, 0, z + 1)}, null, null, (x + z & 1) == 0 ? 0x9DB06A : 0x95A862, 1, false);
                for (OrientedBox b : boxes) r.box(c, b, skin, 0x888888, false);
                String tool = d.on() ? KinWear.tool(d.job()) : "";
                if (!tool.isEmpty()) hold(r, c, tool, ToolHold.of(of.genome(), PARTS, rig, look, tool).now(dev.primordia.core.look.Grasp.hold(of.genome(), PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, look), rig.pose(still, CreatureRig.FLAT), still), KinWear.toolSize(g.maxRadius()));
            }
        }
        r.save(a[0]);
    }

    /** Draws an item's model where CreatureRenderer holds it. */
    static void hold(LookPreview r, LookPreview.Cam c, String tool, ToolHold.Held at, double size) throws java.io.IOException {
        Img sheet = LookPreview.png("/assets/primordia/textures/item/tribe_tools.png");
        for (OrientedBox b : boxes(tool, at, size)) r.box(c, b, sheet, 0x888888, false);
    }

    /** An item's model as it is held, in the rig's space. */
    static List<OrientedBox> boxes(String tool, ToolHold.Held at, double size) throws java.io.IOException {
        var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/models/item/" + tool + ".json"))).getAsJsonObject().getAsJsonObject("base");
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
            Vec3 put = turned(lie, mid.sub(KinWear.GRIP)).scale(size / 16);
            for (int i = 0; i < 3; i++) ax[i] = turned(lie, ax[i]);
            float[] uv = new float[24];
            String[] sides = {"west", "east", "down", "up", "north", "south"};
            for (int f = 0; f < 6; f++) for (int i = 0; i < 4; i++) uv[f * 4 + i] = o.getAsJsonObject("faces").getAsJsonObject(sides[f]).getAsJsonArray("uv").get(i).getAsFloat() * 4;
            out.add(new OrientedBox(at.at().add(put), ax[0], ax[1], ax[2], (hi[0] - lo[0]) * k, (hi[1] - lo[1]) * k, (hi[2] - lo[2]) * k, OrientedBox.Paint.BASE, new dev.primordia.core.look.Skin(uv, false)));
        }
        return out;
    }

    private static Vec3 turned(Vec3[] axes, Vec3 v) { return axes[0].scale(v.x()).add(axes[1].scale(v.y())).add(axes[2].scale(v.z())); }

    private static double[] three(com.google.gson.JsonObject o, String name) {
        var a = o.getAsJsonArray(name);
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }
}
