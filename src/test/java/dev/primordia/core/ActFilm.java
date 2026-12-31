package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.Clip;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.HandMoves;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Grasp;

/**
 * Bodies that use what they hold, drawn with no game running: {@code ActFilm outDir minecraftTextures widthEach perTick from,to,step world:row:index[:arm],...
 * pick:iron_pickaxe,eat:apple stopAfter}. A row for each body; for each thing it does a column from the side and one from the front.
 */
public final class ActFilm {
    public static void main(String[] a) throws Exception {
        String dir = a[0], tex = a[1];
        int each = Integer.parseInt(a[2]), per = Integer.parseInt(a[3]), stop = Integer.parseInt(a[7]);
        String[] span = a[4].split(","), bodies = a[5].split(","), acts = a[6].split(",");
        int from = Integer.parseInt(span[0]), to = Integer.parseInt(span[1]), step = Integer.parseInt(span[2]);
        HoldSheet.Who[] who = new HoldSheet.Who[bodies.length];
        RigAnimator[][] anim = new RigAnimator[who.length][acts.length];
        Vec3[][] rocks = new Vec3[who.length][acts.length];
        Clip[][] clips = new Clip[who.length][acts.length];
        for (int i = 0; i < who.length; i++) {
            who[i] = new HoldSheet.Who(bodies[i]);
            double[] mouth = Grasp.toMouth(who[i].g, HoldSheet.PARTS, who[i].rig, who[i].look, HandMoves.EATS);
            System.out.println(bodies[i] + " to its mouth " + java.util.Arrays.toString(mouth));
            for (int k = 0; k < acts.length; k++) {
                anim[i][k] = new RigAnimator().seed(7);
                clips[i][k] = clip(acts[k].split(":")[0], mouth);
                if (!acts[k].startsWith("pick")) continue;
                rocks[i][k] = point(who[i], clips[i][k], 9.6, acts[k].split(":")[1]);
                for (double t : new double[]{0, 2, 4, 7, 8, 8.5, 9, 9.3, 9.6, 11, 12, 13, 14, 15}) System.out.println(t + " " + point(who[i], clips[i][k], t, acts[k].split(":")[1]));
            }
        }
        for (int f = 0; f < to; f++) {
            int tick = f / per;
            float pt = f % per / (float) per;
            boolean draws = f >= from && (f - from) % step == 0;
            LookPreview r = draws ? new LookPreview(each * acts.length * 2, each * who.length) : null;
            for (int b = 0; b < who.length; b++) for (int i = 0; i < acts.length; i++) {
                if (f % per == 0) {
                    String act = acts[i].split(":")[0];
                    boolean arms = Grasp.toMouth(who[b].g, HoldSheet.PARTS, who[b].rig, who[b].look, HandMoves.EATS) != null;
                    int on = tick - 4, turn = on < 0 ? 0 : on % 18;
                    Clip now = tick < 4 || tick >= stop ? null : switch (act) { // blows are begun and end by themselves
                        case "slash" -> turn == 0 ? HandMoves.slash(arms, false) : turn == 7 ? HandMoves.slash(arms, true) : null;
                        case "place", "toss" -> turn == 0 ? clips[b][i] : null;
                        case "draw", "poise" -> on % 42 < 27 ? clips[b][i] : on % 42 == 27 ? act.equals("draw") ? HandMoves.loose(arms) : HandMoves.hurl(arms) : null;
                        case "wind" -> on % 54 < 25 ? clips[b][i] : on % 54 < 44 ? HandMoves.level(arms) : null;
                        default -> clips[b][i];
                    };
                    anim[b][i].does(now);
                    anim[b][i].holds(true, false);
                    anim[b][i].tick(who[b].rig.plan(), who[b].g.spineLength(), RigAnimator.Move.walking(0, 0, 0, true, 0), RigAnimator.Cues.NONE);
                }
                if (draws) for (int view = 0; view < 2; view++) draw(r, tex, each, who[b], acts[i].split(":")[1], HoldSheet.holding(anim[b][i].motion(pt), acts[i].split(":")[1]), view == 0 ? rocks[b][i] : null, view == 0 ? 268 : 200, (2 * i + view) * each, b * each);
            }
            if (draws) r.save(String.format("%s/%04d.png", dir, (f - from) / step));
        }
    }

    private static Clip clip(String act, double[] mouth) {
        boolean arms = mouth != null;
        return switch (act) {
            case "pick" -> HandMoves.pick(arms, 0);
            case "axe" -> HandMoves.axe(arms);
            case "shovel" -> HandMoves.shovel(arms);
            case "slash" -> HandMoves.slash(arms, false);
            case "place" -> HandMoves.place(arms);
            case "toss" -> HandMoves.toss(arms);
            case "poise" -> HandMoves.poise(arms);
            case "draw" -> HandMoves.draw(arms);
            case "wind" -> HandMoves.wind(arms, 24);
            case "guard" -> HandMoves.guard(arms);
            case "drink" -> HandMoves.drink(mouth);
            case "raise" -> HandMoves.raise(mouth);
            default -> HandMoves.eat(mouth);
        };
    }

    /** Where the point of its pickaxe is at a tick of the clip. */
    private static Vec3 point(HoldSheet.Who w, Clip c, double t, String item) {
        CreatureRig.Motion m = new CreatureRig.Motion(0, 0, 0, 0);
        m = m.withLife(m.life().fighting(c.at(t), null));
        m = HoldSheet.holding(m, item);
        CreatureRig.Pose pose = w.rig.pose(m, CreatureRig.FLAT, w.look.lift());
        CreatureLook.Mesh mesh = w.look.mesh(HoldSheet.PARTS, w.rig, pose, m, 0, FaceInput.NONE);
        HoldSheet.Mat at = HoldSheet.now(item, Grasp.of(w.g, HoldSheet.PARTS, w.rig, pose, m, 0, w.look, mesh), false, w.g.maxRadius(), m.life().fight(FightPose.Ch.TOOL), 0);
        Vec3 a = at.at(14, 4, 8), b = at.at(5, 14, 8); // the two ends of its head
        return a.z() > b.z() ? a : b;
    }

    private static void draw(LookPreview r, String tex, int each, HoldSheet.Who w, String item, CreatureRig.Motion m, Vec3 rock, double yaw, int ox, int oy) {
        yaw -= CreatureRig.spin(m); // whoever draws it turns it
        CreatureRig.Pose pose = w.rig.pose(m, CreatureRig.FLAT, w.look.lift());
        BodyMesher.Built built = BodyMesher.built(w.g, HoldSheet.PARTS, w.rig, pose, m, 0, w.look, FaceInput.NONE);
        double tall = w.rig.top();
        LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, tall * 0.6, w.g.spineLength() * (yaw > 262 ? 0.5 : 0.3)), yaw, 8, Math.max(tall, 1.1) * 0.95 / Math.tan(Math.toRadians(15)), ox, oy, each, each);
        r.clear(0x9CC7F0, 0xD7E8F7, c);
        r.ground(c);
        if (rock != null) { // what it mines, stood where the point lands
            double one = 1 / 16.0, z = rock.z() - 1.5 * one, x = rock.x() - 0.5, y0 = Math.max(0, Math.floor(rock.y()));
            for (double y = 0; y <= y0; y++) HoldSheet.item(r, c, tex, "stone", new HoldSheet.Mat(new Vec3(one, 0, 0), new Vec3(0, one, 0), new Vec3(0, 0, one), new Vec3(x, y, z)));
        }
        for (OrientedBox b : built.boxes()) r.box(c, b, w.skin, 0x888888, false);
        HoldSheet.item(r, c, tex, item, HoldSheet.now(item, Grasp.of(w.g, HoldSheet.PARTS, w.rig, pose, m, 0, w.look, built.mesh()), false, w.g.maxRadius(), m.life().fight(FightPose.Ch.TOOL), Math.min(1, m.life().fight(FightPose.Ch.AIM))));
    }
}
