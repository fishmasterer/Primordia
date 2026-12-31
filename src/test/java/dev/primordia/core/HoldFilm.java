package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.HandMoves;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Grasp;
import dev.primordia.core.look.ToolHold;

import java.util.List;

/**
 * Bodies that use what they hold, before this and now, drawn with no game running: {@code HoldFilm outDir minecraftTextures widthEach frames
 * from world:row:index[:arm],... what:item[:pitch],...}, two frames a tick from frame {@code from}. Each body has two rows, before and now; each
 * column is one thing to do: PICK, AXE, SHOVEL, HAND, PLACE, BOW, SHIELD, DRINK, or WALK to only carry it.
 */
public final class HoldFilm {
    public static void main(String[] a) throws Exception {
        String dir = a[0], tex = a[1];
        int each = Integer.parseInt(a[2]), frames = Integer.parseInt(a[3]), from = Integer.parseInt(a[4]);
        String[] bodies = a[5].split(","), acts = a[6].split(",");
        HoldSheet.Who[] who = new HoldSheet.Who[bodies.length];
        for (int i = 0; i < who.length; i++) who[i] = new HoldSheet.Who(bodies[i]);
        RigAnimator[][][] anim = new RigAnimator[who.length][acts.length][2];
        for (RigAnimator[][] x : anim) for (RigAnimator[] y : x) for (int k = 0; k < 2; k++) y[k] = new RigAnimator().seed(7);
        for (int f = 0; f < from + frames; f++) {
            LookPreview r = f < from ? null : new LookPreview(each * acts.length, each * 2 * who.length);
            for (int b = 0; b < who.length; b++) for (int i = 0; i < acts.length; i++) for (int now = 0; now < 2; now++)
                one(r, tex, each, who[b], acts[i].split(":"), anim[b][i][now], now == 1, f, i * each, (2 * b + now) * each);
            if (r != null) r.save(String.format("%s/%04d.png", dir, f - from));
        }
    }

    private static void one(LookPreview r, String tex, int each, HoldSheet.Who w, String[] act, RigAnimator an, boolean now, int f, int ox, int oy) {
        int tick = f / 2;
        float pt = f % 2 / 2f;
        String item = act[1];
        double pitch = act.length > 2 ? Double.parseDouble(act[2]) : 0;
        boolean arms = Grasp.of(w.g, HoldSheet.PARTS, w.rig, w.rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT), new CreatureRig.Motion(0, 0, 0, 0), 0, w.look, w.look.mesh(HoldSheet.PARTS, w.rig, w.rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT), new CreatureRig.Motion(0, 0, 0, 0), 0, FaceInput.NONE)).right() != null;
        boolean swings = List.of("PICK", "AXE", "SHOVEL", "HAND", "PLACE", "BLADE").contains(act[0]), walks = act[0].equals("WALK"), full = !item.equals("none");
        int again = act[0].equals("PLACE") ? 16 : 6, held = tick % 50;
        double attack = !swings || tick % again >= 6 ? 0 : (tick % again + pt) / 6.0;
        if (f % 2 == 0) {
            if (now) {
                if (swings) an.hands(attack == 0 && again > 6 ? FightPose.NONE : HandMoves.swing(HandMoves.Swing.valueOf(act[0]), attack, pitch, arms, (tick / 6 & 1) == 0), 0.75, full, false);
                else if (walks) an.hands(FightPose.NONE, 0.35, full, false);
                else an.hands(held > 38 ? FightPose.NONE : HandMoves.use(HandMoves.Use.valueOf(act[0]), held / 20.0, held, pitch, arms, false), 0.4, full, false);
            }
            an.tick(w.rig.plan(), w.g.spineLength(), RigAnimator.Move.walking(0, walks ? 0.1 : 0, 0, true, 0), RigAnimator.Cues.NONE);
        }
        if (r == null) return;
        CreatureRig.Motion m = an.motion(pt);
        CreatureRig.Pose pose = w.rig.pose(m, CreatureRig.FLAT, w.look.lift());
        BodyMesher.Built built = BodyMesher.built(w.g, HoldSheet.PARTS, w.rig, pose, m, attack, w.look, new FaceInput(0, Math.toRadians(pitch) * 0.6, 3, false, false));
        double tall = w.rig.top(), spin = Math.toRadians(CreatureRig.spin(m));
        LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, tall * 0.5, w.g.spineLength() * 0.35), 125, 10, Math.max(tall, 1.1) * 0.86 / Math.tan(Math.toRadians(15)), ox, oy, each, each);
        r.clear(0x9CC7F0, 0xD7E8F7, c);
        r.ground(c);
        for (OrientedBox b : built.boxes()) r.box(c, turned(b, spin), w.skin, 0x888888, false);
        if (item.equals("none")) return;
        String shown = item.equals("bow") && act[0].equals("BOW") && held > 1 && held <= 38 ? "bow_pulling_" + (held < 13 ? 0 : held < 18 ? 1 : 2) : item;
        HoldSheet.Mat at;
        if (now) at = HoldSheet.now(shown, Grasp.of(w.g, HoldSheet.PARTS, w.rig, pose, m, attack, w.look, built.mesh()), false, w.g.maxRadius(), m.life().fight(FightPose.Ch.TOOL), Math.min(1, m.life().fight(FightPose.Ch.AIM)));
        else {
            BodyMesher.Hold hold = BodyMesher.holdPoint(w.g, HoldSheet.PARTS, w.rig, w.rig.neckPose(pose, m, attack, false), m, attack);
            at = HoldSheet.before(shown, ToolHold.of(w.g, HoldSheet.PARTS, w.rig, w.look, "").now(hold, pose, m).at(), hold.forward(), hold.inMouth());
        }
        HoldSheet.item(r, c, tex, shown, new HoldSheet.Mat(turn(at.x(), spin), turn(at.y(), spin), turn(at.z(), spin), turn(at.o(), spin)));
    }

    /** The whole body turned to its right, as the game's renderer does it. */
    private static Vec3 turn(Vec3 v, double by) { return by == 0 ? v : new Vec3(v.x() * Math.cos(by) + v.z() * Math.sin(by), v.y(), v.z() * Math.cos(by) - v.x() * Math.sin(by)); }

    private static OrientedBox turned(OrientedBox b, double by) {
        return by == 0 ? b : new OrientedBox(turn(b.center(), by), turn(b.ax(), by), turn(b.ay(), by), turn(b.az(), by), b.hx(), b.hy(), b.hz(), b.paint(), b.skin());
    }
}
