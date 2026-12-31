package dev.primordia.core;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.anim.WorkMoves;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.Dress;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.KinWear;
import dev.primordia.core.look.ToolHold;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartLookup;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Kin at work, drawn with no game running: {@code KinWorkFilm outDir texturesDir world:row:index frames each [FISH,DRUM,...]}, two frames a tick, a
 * panel for each kind of work side by side. The moves are the game's own ({@link RigAnimator}); the ground and what they work at are only put there
 * for the picture, from a folder of block pictures.
 */
public final class KinWorkFilm {
    private static final PartLookup PARTS = TroopParts.with(RealParts.PARTS);

    private record Bit(double[] at, double[] v, int born, int colour, double size) {}

    public static void main(String[] a) throws Exception {
        String dir = a[0], tex = a[1];
        int frames = Integer.parseInt(a[3]), each = Integer.parseInt(a[4]);
        List<Activity> all = new ArrayList<>();
        for (String s : (a.length > 5 ? a[5] : "FISH,HARVEST,HAMMER,HEW").split(",")) all.add(Activity.valueOf(s));
        Activity[] works = all.toArray(new Activity[0]);
        String[] jobs = new String[works.length], tools = new String[works.length];
        for (int i = 0; i < works.length; i++) {
            jobs[i] = switch (works[i]) { case FISH, HARVEST, POUR -> "gatherer"; case HEAL, KINDLE -> "healer"; case DRILL -> "guard"; case GIVE -> "trader"; default -> "builder"; };
            tools[i] = switch (works[i]) { case FISH -> "tribe_fishing_spear"; case HAMMER, HEW -> "tribe_mallet"; case HEAL, KINDLE -> "tribe_healer_staff"; case DRILL -> "tribe_spear"; default -> ""; };
        }
        String[] who = a[2].split(",");
        LookPreview r = new LookPreview(each * works.length, each);
        List<List<Bit>> bits = new ArrayList<>();
        RigAnimator[] anim = new RigAnimator[works.length];
        CreatureRig[] rig = new CreatureRig[works.length];
        CreatureLook[] look = new CreatureLook[works.length];
        Genome[] g = new Genome[works.length];
        Img[] skin = new Img[works.length];
        for (int i = 0; i < works.length; i++) {
            String[] s = who[i % who.length].split(":");
            Genome of = RealParts.species(Long.parseLong(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]));
            KinWear.Look l = KinWear.dressed(of, Dress.of(Dress.Job.of(jobs[i]), 1, false, 0x3FA7A0, of.paint().base()).with(Dress.face(new java.util.UUID(i + 3, 77))));
            g[i] = l.genome();
            rig[i] = new CreatureRig(g[i], PARTS);
            look[i] = CreatureLook.build(g[i], PARTS, rig[i], RealParts.art(), l.body());
            CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
            skin[i] = LivingSkin.of(look[i], look[i].mesh(PARTS, rig[i], rig[i].pose(rest, CreatureRig.FLAT), rest, 0, FaceInput.NONE)).atlas();
            anim[i] = new RigAnimator().seed(i + 5);
            bits.add(new ArrayList<>());
        }
        Img grass = png(tex, "grass_block_top"), water = png(tex, "water_still"), farm = png(tex, "farmland_moist"), wheat = png(tex, "wheat_stage7"), log = png(tex, "oak_log"),
                logTop = png(tex, "oak_log_top"), planks = png(tex, "oak_planks"), cod = png(tex, "cod"), sheaf = png(tex, "wheat");
        Random rnd = new Random(4);
        for (int f = 0; f < frames; f++) {
            int tick = f / 2;
            float pt = f % 2 / 2f;
            for (int i = 0; i < works.length; i++) {
                Activity now = works[i];
                // Every other round of fishing ends with a catch.
                int round = 2 * WorkMoves.length(Activity.FISH), into = tick % (round + WorkMoves.CATCH_TICKS);
                if (now == Activity.FISH && into >= round) now = Activity.CATCH;
                if (now == Activity.GIVE && tick % (WorkMoves.GIVE_TICKS + 14) >= WorkMoves.GIVE_TICKS) now = Activity.NONE;
                if (f % 2 == 0) anim[i].tick(rig[i].plan(), g[i].spineLength(), RigAnimator.Move.walking(0, 0, 0, true, 0),
                        new RigAnimator.Cues(0, now, false, false, 1, false, false, true));
                CreatureRig.Motion m = anim[i].motion(pt);
                CreatureRig.Pose pose = rig[i].pose(m, CreatureRig.FLAT);
                List<OrientedBox> boxes = look[i].mesh(PARTS, rig[i], pose, m, 0, FaceInput.NONE).boxes();
                double size = 1.5 / Math.max(0.6, rig[i].bodyHeight() + g[i].maxRadius()), front = g[i].spineLength() / 2 + 0.35, spot = front + 0.55;
                if (f % 2 == 0 && anim[i].struck() && now != Activity.DRILL) for (int k = 0; k < 22; k++) {
                    int c = switch (now) { case FISH, CATCH, POUR -> k % 2 == 0 ? 0xCFE6FF : 0x7FB2F0; case HARVEST -> k % 2 == 0 ? 0xD8B84A : 0x8FA03A; default -> k % 2 == 0 ? 0xB8945F : 0x7A5C36; };
                    double y = now == Activity.HAMMER ? 0.62 : now == Activity.HEW ? 0.8 : 0.1;
                    bits.get(i).add(new Bit(new double[]{0, y, spot}, new double[]{rnd.nextGaussian() * 0.035, 0.05 + rnd.nextDouble() * 0.09, rnd.nextGaussian() * 0.035}, tick, c, 0.018 + rnd.nextDouble() * 0.02));
                }
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, works[i] == Activity.FISH ? 1 : 0.55, front * 0.7), -118, 17, (works[i] == Activity.FISH ? 6.6 : 5.4) * Math.max(1, g[i].spineLength() / 1.5), i * each, 0, each, each);
                r.clear(0x8FBCEB, 0xD7E8F7, c);
                for (int x = -5; x < 6; x++) for (int z = -5; z < 7; z++) {
                    boolean pond = works[i] == Activity.FISH && z >= 0, field = (works[i] == Activity.HARVEST || works[i] == Activity.POUR) && z >= 0;
                    double z0 = z + front - 0.1, y = pond ? -0.14 : 0;
                    Img top = pond ? water : field ? farm : grass;
                    r.quad(c, new Vec3[]{new Vec3(x, y, z0), new Vec3(x + 1, y, z0), new Vec3(x + 1, y, z0 + 1), new Vec3(x, y, z0 + 1)}, WHOLE, top, 0, 1, false);
                    if (pond && z == 0) r.quad(c, new Vec3[]{new Vec3(x, y, z0), new Vec3(x + 1, y, z0), new Vec3(x + 1, 0, z0), new Vec3(x, 0, z0)}, null, null, 0x7A5A3A, 0.8, false);
                    if (field && works[i] == Activity.HARVEST && z < 2 && x >= -1 && x < 1) for (int k = 0; k < 2; k++) {
                        double p = z0 + 0.25 + 0.5 * k, q = x + 0.25 + 0.5 * k;
                        r.quad(c, new Vec3[]{new Vec3(x, 0.7, p), new Vec3(x + 1, 0.7, p), new Vec3(x + 1, -0.06, p), new Vec3(x, -0.06, p)}, WHOLE, wheat, 0, 1, false);
                        r.quad(c, new Vec3[]{new Vec3(q, 0.7, z0), new Vec3(q, 0.7, z0 + 1), new Vec3(q, -0.06, z0 + 1), new Vec3(q, -0.06, z0)}, WHOLE, wheat, 0, 1, false);
                    }
                }
                if (works[i] == Activity.DRUM || works[i] == Activity.KINDLE || works[i] == Activity.LIFT) block(r, c, spot, 0, 0.5, works[i] == Activity.DRUM ? 0.5 : 0.25, log, logTop);
                if (works[i] == Activity.HAMMER || works[i] == Activity.CRAFT) block(r, c, spot + 0.05, 0, 0.6, 0.6, planks, planks);
                if (works[i] == Activity.HEW) for (int y = 0; y < 4; y++) block(r, c, spot + 0.75, y, 0.9, 1, log, logTop);
                for (OrientedBox b : boxes) r.box(c, b, skin[i], 0x888888, false);
                BodyMesher.Hold at = dev.primordia.core.look.Grasp.hold(g[i], PARTS, rig[i], pose, m, 0, look[i]);
                ToolHold.Held held = ToolHold.of(g[i], PARTS, rig[i], look[i], tools[i]).now(at, pose, m);
                if (!tools[i].isEmpty()) KinLineUp.hold(r, c, tools[i], held, KinWear.toolSize(g[i].maxRadius()));
                boolean fish = now == Activity.CATCH && anim[i].toiled() >= WorkMoves.LANDED;
                if (fish || now == Activity.HARVEST && WorkMoves.holds(anim[i].toiled())) {
                    Vec3 p = !fish ? held.at() : KinWear.tip(held.at(), held.lie(), KinWear.toolSize(g[i].maxRadius()));
                    double q = 0.375 * KinWear.toolSize(g[i].maxRadius());
                    r.quad(c, new Vec3[]{p.add(new Vec3(0, q, -q)), p.add(new Vec3(0, q, q)), p.add(new Vec3(0, -q, q)), p.add(new Vec3(0, -q, -q))}, WHOLE, fish ? cod : sheaf, 0, 1, false);
                }
                if (now == Activity.GIVE) { // the load, in hand and then on the ground
                    double h = 0.17;
                    Vec3 p = anim[i].toiled() <= WorkMoves.GIVEN ? at.at() : new Vec3(0, h, spot);
                    r.box(c, new OrientedBox(p, new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), h, h, h, OrientedBox.Paint.BASE), null, 0x8A6238, false);
                }
                for (Bit b : bits.get(i)) {
                    double t = tick + pt - b.born;
                    double y = b.at[1] + b.v[1] * t - 0.006 * t * t;
                    if (t > 24 || y < -0.1) continue;
                    r.box(c, new OrientedBox(new Vec3(b.at[0] + b.v[0] * t, y, b.at[2] + b.v[2] * t), new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), b.size, b.size, b.size, OrientedBox.Paint.BASE), null, b.colour, false);
                }
            }
            r.save(String.format("%s/%04d.png", dir, f));
        }
    }

    private static final float[][] WHOLE = {{0, 0}, {16, 0}, {16, 16}, {0, 16}};

    private static void block(LookPreview r, LookPreview.Cam c, double z, double y, double w, double h, Img side, Img top) {
        double q = w / 2, lo = y, hi = y + h;
        Vec3[] n = {new Vec3(-q, 0, z - q), new Vec3(q, 0, z - q), new Vec3(q, 0, z + q), new Vec3(-q, 0, z + q)};
        for (int i = 0; i < 4; i++) {
            Vec3 a = n[i], b = n[(i + 1) % 4];
            r.quad(c, new Vec3[]{new Vec3(a.x(), hi, a.z()), new Vec3(b.x(), hi, b.z()), new Vec3(b.x(), lo, b.z()), new Vec3(a.x(), lo, a.z())}, WHOLE, side, 0, i % 2 == 0 ? 0.8 : 0.6, false);
        }
        r.quad(c, new Vec3[]{new Vec3(-q, hi, z - q), new Vec3(q, hi, z - q), new Vec3(q, hi, z + q), new Vec3(-q, hi, z + q)}, WHOLE, top, 0, 1, false);
    }

    private static Img png(String dir, String name) throws Exception {
        BufferedImage b = ImageIO.read(new File(dir, name + ".png"));
        int w = b.getWidth(), h = Math.min(w, b.getHeight());
        int[] px = b.getRGB(0, 0, w, h, null, 0, w);
        for (int i = 0; i < px.length; i++) { // the two that the game colours itself
            int tint = name.startsWith("grass") ? 0x7DB255 : name.startsWith("water") ? 0x3F76E4 : 0xFFFFFF, p = px[i];
            px[i] = p & 0xFF000000 | (p >> 16 & 255) * (tint >> 16) / 255 << 16 | (p >> 8 & 255) * (tint >> 8 & 255) / 255 << 8 | (p & 255) * (tint & 255) / 255;
            if (name.startsWith("water")) px[i] |= 0xFF000000;
        }
        return new Img(w, h, px);
    }
}
