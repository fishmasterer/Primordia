package dev.primordia.core;

import dev.primordia.core.battle.BlowKind;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Shove;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The moves of the troops (docs/troop-moves.md): when they land, and that no body is torn, sunk or blinded by them. */
public final class TroopMoveTests {
    private static final PartLookup PARTS = TroopParts.with(RealParts.PARTS);
    /** Moments of {@link TroopMovesPreview.Actor}'s script that are looked at, and what each is. */
    private static final Map<Integer, String> MOMENTS = new LinkedHashMap<>();

    static {
        MOMENTS.put(20, "ready");
        MOMENTS.put(TroopMovesPreview.BLOW + 7, "coil");
        MOMENTS.put(TroopMovesPreview.BLOW + 12, "hit");
        MOMENTS.put(TroopMovesPreview.BLOW + 15, "follow");
        MOMENTS.put(TroopMovesPreview.GUARD + 10, "guard");
        MOMENTS.put(TroopMovesPreview.SECOND + 7, "coil");
        MOMENTS.put(TroopMovesPreview.SECOND + 12, "hit");
        MOMENTS.put(TroopMovesPreview.SHOT + 6, "coil");
        MOMENTS.put(TroopMovesPreview.SHOT + 10, "hit");
        MOMENTS.put(TroopMovesPreview.SHOT + 25, "charge");
        MOMENTS.put(TroopMovesPreview.HIT + 2, "hurt");
        MOMENTS.put(TroopMovesPreview.CHEER + 12, "cheer");
        MOMENTS.put(TroopMovesPreview.CHEER + 22, "cheer");
    }

    private static int failed;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] a) {
        kits();
        timing();
        jolts();
        holds();
        shoves();
        tails();
        variety();
        repertoire();
        kinds();
        farOff();
        bodies(a.length > 0);
        cost();
        if (failed > 0) throw new AssertionError(failed + " troop move checks failed");
    }

    private static void kits() {
        Set<FightStyle> used = new HashSet<>();
        boolean all = true;
        for (Troop t : Troop.all()) {
            FightStyle.Kit k = FightStyle.of(t);
            all &= k.stance() != null && !k.strikes().isEmpty() && k.shots().isEmpty() == (t.role().range() == 0);
            used.addAll(k.strikes());
            used.addAll(k.shots());
        }
        used.add(FightStyle.BLADE); // for made weapons, and for arms a species has of its own
        check("every troop has a way to stand and to strike, and those that shoot a way to shoot", all);
        check("every way of fighting is somebody's: " + used.size(), used.size() == FightStyle.values().length);
    }

    private static RigAnimator.Combat now(Phase p, Kind k, int since, int length) {
        return new RigAnimator.Combat(k, p, length <= 0 || p == Phase.STRIKE ? 1 : Math.min(1, since / (double) length), length);
    }

    private static CreatureRig.Motion step(RigAnimator anim, CreatureRig rig, Genome g, FightStyle.Kit kit, RigAnimator.Combat c, boolean swung) {
        anim.fights(kit, true, swung, false).tick(rig.plan(), g.spineLength(), new RigAnimator.Move(0, 0, 0, true, 0, 1, false, false, false),
                new RigAnimator.Cues(0, dev.primordia.core.anim.Activity.NONE, false, false, 1, false, false, true, c));
        return anim.motion(1);
    }

    /** A blow is furthest forward in the tick it lands, however long it was told of, and a whirl goes round one way only. */
    private static void timing() {
        Genome g = RealParts.species(1, 0, 0);
        CreatureRig rig = new CreatureRig(g, PARTS);
        FightStyle.Kit horn = FightStyle.of(Troop.byId("ironhold").orElseThrow()), club = FightStyle.of(Troop.byId("great_maul").orElseThrow());
        boolean lands = true, before = true;
        for (int wind = 6; wind <= 30; wind += 4) {
            RigAnimator anim = new RigAnimator();
            anim.seed(0);
            for (int i = 0; i < 20; i++) step(anim, rig, g, horn, now(Phase.NONE, Kind.SNAP, 0, 0), false);
            List<Double> z = new ArrayList<>();
            for (int i = 0; i < wind; i++) z.add(front(rig, step(anim, rig, g, horn, now(Phase.TELL, Kind.SNAP, i, wind), false)));
            int hit = z.size();
            for (int i = 0; i < 14; i++) z.add(front(rig, step(anim, rig, g, horn, now(i < 4 ? Phase.STRIKE : Phase.NONE, Kind.SNAP, i, i < 4 ? 4 : 0), false)));
            int best = 0;
            for (int i = 0; i < z.size(); i++) if (z.get(i) > z.get(best) + 1e-9) best = i;
            lands &= best == hit;
            before &= z.get(hit / 2) < z.get(hit) - 0.1 * g.spineLength();
        }
        check("a blow is furthest out in the very tick it lands", lands);
        check("and is drawn back half way through its warning", before);
        // Whichever blows a club has, for many of them: each turns right round or not at all.
        double most = 0;
        int round = 0;
        boolean told = true, whole = true;
        for (int who = 0; who < 40; who++) {
            RigAnimator anim = new RigAnimator();
            anim.seed(who);
            double turned = 0, last = 0;
            for (int i = 0; i < 62; i++) {
                Phase p = i < 20 ? Phase.NONE : i < 32 ? Phase.TELL : i < 36 ? Phase.STRIKE : Phase.NONE;
                CreatureRig.Motion m = step(anim, rig, g, club, now(p, Kind.SNAP, i - 20, p == Phase.TELL ? 12 : p == Phase.STRIKE ? 4 : 0), false);
                double at0 = CreatureRig.spin(anim.motion(0)), at1 = CreatureRig.spin(m);
                // What is seen between two ticks goes on from where the tick before left off, give or take whole turns.
                double jump = at0 - last;
                told &= Math.abs(jump - 360 * Math.rint(jump / 360)) < 1e-6;
                most = Math.max(most, Math.abs(at1 - at0));
                turned += at1 - at0;
                last = at1;
            }
            whole &= Math.abs(turned - 360 * Math.rint(turned / 360)) < 60 && Math.abs(turned) < 420;
            if (Math.abs(turned) > 300) round++;
        }
        check("a whirl goes round once and doesn't unwind: " + round + " of 40 whirled", whole && round > 10);
        check("and is never seen to jump: " + Math.round(most) + " degrees in a tick", told && most < 90);
    }

    /** A blow that lands stops both for a moment, and never moves the moment a blow is seen to land. */
    private static void holds() {
        Genome g = RealParts.species(1, 0, 0);
        CreatureRig rig = new CreatureRig(g, PARTS);
        FightStyle.Kit horn = FightStyle.of(Troop.byId("ironhold").orElseThrow());
        RigAnimator anim = new RigAnimator(), free = new RigAnimator();
        for (int i = 0; i < 12; i++) for (RigAnimator a : List.of(anim, free)) step(a, rig, g, horn, now(Phase.TELL, Kind.SNAP, i, 12), false);
        anim.hold(3);
        int still = 0, stillFree = 0;
        for (int i = 0; i < 12; i++) {
            RigAnimator.Combat c = now(i < 4 ? Phase.STRIKE : Phase.NONE, Kind.SNAP, i, i < 4 ? 4 : 0);
            step(anim, rig, g, horn, c, false);
            step(free, rig, g, horn, c, false);
            if (far(anim.motion(0).life().fight().of(), anim.motion(1).life().fight().of()) < 1e-9) still++;
            if (far(free.motion(0).life().fight().of(), free.motion(1).life().fight().of()) < 1e-9) stillFree++;
        }
        check("whoever strikes holds the pose of the blow for as long as it is told: " + still + " ticks and " + stillFree, still == 3 && stillFree == 0);
        RigAnimator winds = new RigAnimator(), plain = new RigAnimator();
        boolean same = true;
        for (int i = 0; i < 13; i++) {
            if (i == 6) winds.hold(3);
            RigAnimator.Combat c = now(i < 12 ? Phase.TELL : Phase.STRIKE, Kind.SNAP, i, i < 12 ? 12 : 4);
            same &= near(step(winds, rig, g, horn, c, false).life().fight().of(), step(plain, rig, g, horn, c, false).life().fight().of());
        }
        check("one who is struck while it winds up strikes no later for it", same);
        for (int i = 0; i < 8; i++) step(plain, rig, g, horn, now(Phase.NONE, Kind.SNAP, 0, 0), false);
        plain.reel();
        double most = 0;
        for (int i = 0; i < 40; i++) {
            step(plain, rig, g, horn, now(Phase.NONE, Kind.SNAP, 0, 0), false);
            step(winds, rig, g, horn, now(Phase.NONE, Kind.SNAP, 0, 0), false);
            if (i < 15) most = Math.max(most, far(plain.motion(1).life().fight().of(), winds.motion(1).life().fight().of()));
        }
        check("one whose blow is turned aside reels", most > 0.3);
    }

    private static double far(double[] a, double[] b) {
        double most = 0;
        for (int i = 0; i < a.length; i++) most = Math.max(most, Math.abs(a[i] - b[i]));
        return most;
    }

    /** Thrown back as far as the blow says, after the pause, and home again; one who lies stays there. */
    private static void shoves() {
        Shove s = new Shove();
        s.kick(1, 0, 0.5, 2);
        double most = 0;
        int out = -1;
        for (int i = 0; i < 40; i++) {
            s.tick(false);
            if (out < 0 && s.x(1) > 0) out = i;
            most = Math.max(most, s.x(1));
        }
        check("a shove waits for the pause and goes as far as it should: " + most, out == 2 && most > 0.42 && most <= 0.5);
        check("and the line pulls it back into place", s.x(1) == 0 && s.z(1) == 0);
        s.kick(0, 1, 0.5, 0);
        for (int i = 0; i < 40; i++) s.tick(true);
        check("one knocked down lies where it was thrown", s.z(1) > 0.42);
        for (int i = 0; i < 20; i++) {
            s.kick(0, 1, 0.5, 0);
            s.tick(true);
        }
        check("many blows throw nobody out of its line", s.z(1) <= 0.6 + 1e-9);
    }

    /** Of 64 who are all the same troop, few do the same thing at the same time as the one beside them, or as they did last. */
    private static void variety() {
        for (String id : new String[]{"wallwarden", "great_maul", "ironhold", "venom_rain", "sand_levy"}) {
            List<double[]> last = null;
            int same = 0, again = 0, looked = 0;
            for (int i = 0; i < 64; i++) {
                TroopMovesPreview.Actor one = new TroopMovesPreview.Actor(RealParts.species(3, 2, 1), Troop.byId(id).orElseThrow(), 9000 + i);
                List<double[]> now = new ArrayList<>();
                for (int at : new int[]{20, TroopMovesPreview.BLOW + 7, TroopMovesPreview.GUARD + 10, TroopMovesPreview.SECOND + 7, TroopMovesPreview.HIT + 1, TroopMovesPreview.CHEER + 20}) {
                    while (one.tick < at) one.step();
                    now.add(one.anim.motion(1).life().fight().of());
                }
                if (last != null) for (int k = 0; k < now.size(); k++) {
                    looked++;
                    if (near(now.get(k), last.get(k))) same++;
                }
                if (near(now.get(1), now.get(3))) again++;
                last = now;
            }
            check(id + ": two side by side seldom look alike: " + same + " of " + looked + ", and one after another " + again + " of 64", same * 8 <= looked && again <= 6);
        }
    }

    /** One and the same troop, blow after blow: it uses all it knows, to both sides, and no two of them look the same. */
    private static void repertoire() {
        int fewest = 99;
        String who = "", alike = "";
        boolean all = true, twice = false;
        for (Troop t : Troop.all()) {
            FightStyle.Kit kit = FightStyle.of(t);
            List<String> knows = RigAnimator.blows(kit, false);
            if (knows.size() < fewest) {
                fewest = knows.size();
                who = t.id();
            }
            TroopMovesPreview.Actor one = new TroopMovesPreview.Actor(RealParts.species(3, 2, 1), t, 77);
            java.util.Map<String, double[]> coils = new java.util.HashMap<>(), hits = new java.util.HashMap<>();
            Set<String> made = new HashSet<>(), left = new HashSet<>(), right = new HashSet<>();
            String last = "";
            one.script = false;
            for (int n = 0; n < 9 * knows.size(); n++) {
                boolean told = n < knows.size();
                if (told) one.anim.nextBlow(knows.get(n), true);
                one.say(Phase.TELL, Kind.SNAP, 16);
                for (int i = 0; i < 8; i++) one.step();
                double[] coil = one.anim.motion(1).life().fight().of();
                for (int i = 0; i < 8; i++) one.step();
                one.say(Phase.STRIKE, Kind.SNAP, 4);
                one.step();
                double[] hit = one.anim.motion(1).life().fight().of();
                String blow = one.anim.blow();
                if (told) {
                    coils.put(blow, coil);
                    hits.put(blow, hit);
                } else {
                    twice |= blow.equals(last);
                    made.add(blow);
                    double way = coil[dev.primordia.core.anim.FightPose.Ch.YAW.ordinal()];
                    if (Math.abs(way) > 0.05) (way > 0 ? left : right).add(blow);
                }
                last = blow;
                for (int i = 0; i < 3; i++) one.step();
                one.say(Phase.NONE, Kind.SNAP, 0);
                for (int i = 0; i < 12; i++) one.step();
            }
            all &= coils.size() == knows.size() && made.size() == knows.size() && !java.util.Collections.disjoint(left, right);
            for (String a : knows) for (String b : knows) if (a.compareTo(b) < 0 && near(coils.get(a), coils.get(b)) && near(hits.get(a), hits.get(b))) alike += " " + t.id() + ":" + a + "=" + b;
        }
        check("every troop has at least six ways to attack: " + who + " " + fewest, fewest >= 6);
        check("one troop uses all of them, and the same one to either side", all);
        check("never the same twice running", !twice);
        check("and no two of its attacks look the same:" + alike, alike.isEmpty());
    }

    /** What a blow is seen to be is what it does, and whoever has hold of somebody keeps hold for as long as it lasts. */
    private static void kinds() {
        Genome g = RealParts.species(3, 2, 1);
        CreatureRig rig = new CreatureRig(g, PARTS);
        String wrong = "", lets = "";
        for (Troop t : Troop.all()) {
            FightStyle.Kit kit = FightStyle.of(t);
            RigAnimator anim = new RigAnimator();
            anim.seed(5);
            for (BlowKind k : kit.kinds()) for (int n = 0; n < 4; n++) {
                for (int i = 0; i < k.wind; i++) step(anim, rig, g, kit, new RigAnimator.Combat(Kind.SNAP, Phase.TELL, i / (double) k.wind, k.wind, k), false);
                String id = anim.blow();
                if (kit.kind(id) != k) wrong += " " + t.id() + ":" + k + "=" + id;
                double[] held = null;
                for (int i = 0; i < 20; i++) {
                    double[] is = step(anim, rig, g, kit, new RigAnimator.Combat(Kind.SNAP, Phase.STRIKE, 1, 4, k), false).life().fight().of();
                    if (i == 6) held = is;
                    if (i > 6 && k == BlowKind.HOLD && !near(held, is)) lets += " " + t.id() + ":" + id + "@" + i;
                }
                for (int i = 0; i < 14; i++) step(anim, rig, g, kit, now(Phase.NONE, Kind.SNAP, 0, 0), false);
            }
        }
        check("every blow looks like the kind it is:" + wrong, wrong.isEmpty());
        check("and a hold is held:" + lets, lets.isEmpty());
    }

    /** Whether two poses would be taken for the same one: no part of either is held much differently. */
    private static boolean near(double[] a, double[] b) {
        double most = 0;
        for (var c : dev.primordia.core.anim.FightPose.Ch.values()) {
            double d = Math.abs(a[c.ordinal()] - b[c.ordinal()]);
            most = Math.max(most, switch (c) {
                case SPIN, KEEL -> d / 20;
                case HEAD, YAW, ROLL, JAW, TAIL, CURL, FLARE, WORK, NECK, FEET, KICK, OVER, FOLD, LEVEL, ARMS, SWAY, ELBOW, WIDE, TOOL, AIM, GRIP, GRIP_LEFT, HAFT, HAFT_LEFT, PINCH, PINCH_LEFT, OWN, ARM, OUT, BEND, IN, ARM_LEFT, OUT_LEFT, BEND_LEFT, IN_LEFT -> d / 0.3;
                case LEAN, SINK, REACH, STEP, HOP, TWIST -> d / 0.08;
                case ON, PAW, BARE, ROUSED, LOOSE, BITE, BOB, FIDGET, WEIGHT, STOOP -> 0;
            });
        }
        return most < 1;
    }

    private static double front(CreatureRig rig, CreatureRig.Motion m) {
        CreatureRig.Pose p = rig.pose(m, CreatureRig.FLAT);
        return p.spine().stream().mapToDouble(Vec3::z).max().orElse(0);
    }

    private static void jolts() {
        Genome g = RealParts.species(1, 0, 0);
        CreatureRig rig = new CreatureRig(g, PARTS);
        FightStyle.Kit kit = FightStyle.of(Troop.byId("wallwarden").orElseThrow());
        RigAnimator anim = new RigAnimator();
        for (int i = 0; i < 20; i++) step(anim, rig, g, kit, now(Phase.GUARD, Kind.SNAP, i, 14), false);
        double held = front(rig, anim.motion(1));
        double[] z = new double[24];
        for (int i = 0; i < z.length; i++) z[i] = front(rig, step(anim, rig, g, kit, now(Phase.GUARD, Kind.SNAP, i, i < 12 ? 1 : 2), false));
        check("a blow on the guard knocks it back", z[0] < held - 0.02);
        check("once, and it comes back up", Math.abs(z[10] - held) < 0.02 && z[5] > z[0]);
        check("and the next blow knocks it back again", z[12] < held - 0.02 && Math.abs(z[23] - held) < 0.02);
    }

    /** A club's tail curls forward over the back however high it is held: past upright it used to turn round in one tick. */
    private static void tails() {
        double most = 0;
        String who = "";
        for (int row = 0; row < WildSheet.BIOMES.length; row++) for (String id : new String[]{"great_maul", "thorn_harrier"}) {
            TroopMovesPreview.Actor one = new TroopMovesPreview.Actor(RealParts.species(row == 0 ? 3 : 82, row == 0 ? 2 : row, 1), Troop.byId(id).orElseThrow());
            List<OrientedBox> last = null;
            while (one.tick < TroopMovesPreview.LENGTH) {
                one.step();
                CreatureRig.Motion m = one.anim.motion(1);
                CreatureLook.Mesh mesh = one.look.mesh(PARTS, one.rig, one.rig.pose(m, CreatureRig.FLAT), m, 0, FaceInput.NONE);
                List<OrientedBox> club = new ArrayList<>();
                for (int k = 0; k < mesh.boxes().size(); k++) {
                    int o = mesh.owners().get(k);
                    if (o >= 0 && one.of.genome().parts().get(o).partId().startsWith("primordia:troop_club")) club.add(mesh.boxes().get(k));
                }
                // Turning back to front is 180 degrees; the whip of the blow itself comes to about 110 at the very end.
                if (last != null) for (int k = 0; k < club.size(); k++) {
                    double turn = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, club.get(k).ay().dot(last.get(k).ay())))));
                    if (turn > most) {
                        most = turn;
                        who = id + " " + row + " at " + one.tick;
                    }
                }
                last = club;
            }
        }
        check("a club's tail never turns back to front: " + Math.round(most) + " degrees in a tick, " + who, most < 140);
    }

    /** Far off, a few shared poses stand for all there are, and they differ. */
    private static void farOff() {
        Genome g = RealParts.species(3, 2, 1);
        int most = 0;
        for (Troop t : Troop.all()) {
            TroopMovesPreview.Actor one = new TroopMovesPreview.Actor(g, t);
            Set<Integer> seen = new TreeSet<>();
            while (one.tick < TroopMovesPreview.LENGTH) {
                one.step();
                seen.add(MeshLod.fightframe(one.anim.motion(1)));
            }
            most = Math.max(most, seen.size());
        }
        check("far off no troop needs many poses: " + most, most > 4 && most <= 32);
    }

    /** Every tier-4-and-up line of each land on every kind of body. */
    private static void bodies(boolean print) {
        Map<String, int[]> bad = new TreeMap<>();
        List<String> worst = new ArrayList<>();
        Set<Integer> legs = new TreeSet<>();
        Set<String> mouths = new TreeSet<>();
        int looked = 0;
        for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            Genome g = RealParts.species(82, row, i);
            int n = 0;
            for (Troop t : Troop.all()) {
                // Each troop on every fourth body, a different one for each, and all bodies by many troops.
                if (t.tier() < 2 || (n++ + row * 4 + i) % 4 != 0) continue;
                TroopMovesPreview.Actor one = new TroopMovesPreview.Actor(g, t, 77L * row + 13 * i + t.index() * 31L);
                legs.add(one.rig.plan().legs().size());
                for (var p : g.parts()) if (PARTS.get(p.partId()).filter(d -> d.slot().is(PartSlot.MOUTH)).isPresent()) mouths.add(p.partId());
                Seen rest = see(one, one.anim.motion(1));
                double deep = Math.min(rest.low, any(one));
                for (var e : MOMENTS.entrySet()) {
                    while (one.tick < e.getKey()) one.step();
                    Seen s = see(one, one.anim.motion(1));
                    looked++;
                    int[] b = bad.computeIfAbsent(e.getValue(), k -> new int[4]);
                    b[0]++;
                    double high = one.rig.bodyHeight();
                    boolean blind = s.hidden > rest.hidden + 0.12, sunk = s.low < deep - 1.5 / 16, torn = s.loose > rest.loose;
                    if (blind) b[1]++;
                    if (sunk) b[2]++;
                    if (torn) b[3]++;
                    if (print && (blind || sunk || torn)) worst.add(String.format("%s %s 82:%d:%d legs %d hidden %.2f (%.2f) low %.2f (%.2f, by %s) loose %d (%d) high %.2f", e.getValue(), t.id(), row, i, one.rig.plan().legs().size(), s.hidden, rest.hidden, s.low, deep, s.lowest, s.loose, rest.loose, high));
                }
            }
        }
        if (print) worst.forEach(System.out::println);
        System.out.println("legs " + legs + ", " + mouths.size() + " mouths, " + looked + " poses");
        for (var e : bad.entrySet()) {
            int[] b = e.getValue();
            check(e.getKey() + ": no part comes before an eye that was clear: " + b[1] + " of " + b[0], b[1] * 50 <= b[0]);
            check(e.getKey() + ": nothing goes into the ground: " + b[2] + " of " + b[0], b[2] * 50 <= b[0]);
            check(e.getKey() + ": every part stays on the body: " + b[3] + " of " + b[0], b[3] * 50 <= b[0]);
        }
    }

    /** How much of its eyes is behind a troop's parts from ahead, how low it reaches and what does, and pieces that touch nothing. */
    private record Seen(double hidden, double low, String lowest, int loose) {}

    /** How low the same body goes as any creature: running, crouched to pounce, and hit. Thick legs fold a little into the ground. */
    private static double any(TroopMovesPreview.Actor one) {
        double low = 0;
        for (int way = 0; way < 3; way++) {
            boolean runs = way == 0, hit = way == 2;
            RigAnimator anim = new RigAnimator();
            for (int i = 0; i < 24; i++) {
                anim.tick(one.rig.plan(), one.of.genome().spineLength(), new RigAnimator.Move(0, runs ? 0.32 : 0, 0, true, 0, 1, false, false, false),
                        new RigAnimator.Cues(hit ? 10 : 0, dev.primordia.core.anim.Activity.NONE, false, false, 1, false, false, true, runs || hit ? RigAnimator.Combat.NONE : now(Phase.TELL, Kind.POUNCE, i, 12)));
                if (i % 3 == 2) low = Math.min(low, see(one, anim.motion(1)).low);
            }
        }
        return low;
    }

    private static Seen see(TroopMovesPreview.Actor one, CreatureRig.Motion m) {
        CreatureRig.Pose pose = one.rig.pose(m, CreatureRig.FLAT);
        Genome g = one.of.genome();
        CreatureLook.Mesh mesh = one.look.mesh(PARTS, one.rig, pose, m, 0, new FaceInput(0, 0, 1234, false, false));
        List<OrientedBox> eyes = new ArrayList<>(), worn = new ArrayList<>(), rest = new ArrayList<>();
        Map<String, List<OrientedBox>> by = new HashMap<>();
        double low = 0;
        String lowest = "";
        for (int k = 0; k < mesh.boxes().size(); k++) {
            OrientedBox b = mesh.boxes().get(k);
            int o = mesh.owners().get(k);
            String id = o < 0 ? "body" : g.parts().get(o).partId();
            boolean hair = Math.min(b.hx(), Math.min(b.hy(), b.hz())) < 0.005; // a mane painted on a plane may brush the ground
            for (int c = 0; c < 8 && !hair; c++) if (b.corner(c).y() < low) {
                low = b.corner(c).y();
                lowest = id;
            }
            if (TroopParts.is(id)) {
                worn.add(b);
                by.computeIfAbsent(id, x -> new ArrayList<>()).add(b);
            } else rest.add(b);
            if (o >= 0 && PARTS.get(id).filter(d -> d.slot().is(PartSlot.EYES)).isPresent()) eyes.add(b);
        }
        Vec3 f = mesh.head().z(), r = mesh.head().x(), mid = Vec3.ZERO;
        for (OrientedBox b : rest) mid = mid.add(b.center().scale(1.0 / rest.size()));
        if (mesh.head().o().sub(mid).dot(f) < 0) f = f.scale(-1);
        int all = 0, hid = 0;
        for (double yaw : new double[]{0, 45, -45}) {
            Vec3 v = f.scale(Math.cos(Math.toRadians(yaw))).add(r.scale(Math.sin(Math.toRadians(yaw))));
            for (OrientedBox e : eyes) {
                if (yaw != 0 && e.center().sub(mesh.head().o()).dot(r) * yaw < 0) continue;
                all++;
                for (OrientedBox b : worn) if (TroopSeats.hits(e.center(), v, b)) {
                    hid++;
                    break;
                }
            }
        }
        int loose = 0;
        for (List<OrientedBox> part : by.values()) {
            boolean on = false;
            for (OrientedBox x : part) {
                for (OrientedBox y : rest) if (TroopSeats.near(x, y)) {
                    on = true;
                    break;
                }
                if (on) break;
            }
            if (!on) loose++;
        }
        return new Seen(all == 0 ? 0 : hid / (double) all, low, lowest, loose);
    }

    /** What a troop costs to pose and mesh in a fight against the same body at peace. */
    private static void cost() {
        List<TroopMovesPreview.Actor> all = new ArrayList<>();
        for (String id : new String[]{"wallwarden", "great_maul", "ironhold", "venom_rain", "storm_circler", "avalanche", "linebreaker", "longspit"}) all.add(new TroopMovesPreview.Actor(RealParts.species(3, 2, 1), Troop.byId(id).orElseThrow()));
        for (var one : all) while (one.tick < TroopMovesPreview.BLOW + 9) one.step();
        double peace = Double.MAX_VALUE, war = Double.MAX_VALUE;
        for (int round = 0; round < 12; round++) for (int way = 0; way < 2; way++) {
            long from = System.nanoTime();
            for (int i = 0; i < 20; i++) for (var one : all) {
                CreatureRig.Motion m = way == 1 ? one.anim.motion(0.5f) : new CreatureRig.Motion(0, 1, 0, 0);
                one.look.mesh(PARTS, one.rig, one.rig.pose(m, CreatureRig.FLAT), m, 0, FaceInput.NONE);
            }
            double each = (System.nanoTime() - from) / 1e3 / 20 / all.size();
            if (way == 0) peace = Math.min(peace, each);
            else war = Math.min(war, each);
        }
        System.out.printf("a troop at peace %.0f us, in a fight %.0f us%n", peace, war);
        check("a troop in a fight costs little more to draw than one at peace", war < peace * 1.6 + 20);
    }

    private TroopMoveTests() {}
}
