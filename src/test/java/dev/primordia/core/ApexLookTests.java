package dev.primordia.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.core.anim.DeathMotion;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.GaitPlanner;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.ApexLook;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.BossBarLook;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.wild.ApexDesign;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static dev.primordia.core.CoreTests.check;

/** Every apex's design file, and the sculpted bodies some of them name. Run by {@link CoreTests}. */
final class ApexLookTests {
    private ApexLookTests() {}

    /** Every apex has a health bar of its own, with a picture of the size the game takes it for. */
    private static void bars() throws IOException {
        for (Path f : Files.list(Path.of("src/main/resources/data/primordia/apex")).sorted().toList()) {
            String body = JsonParser.parseString(Files.readString(f)).getAsJsonObject().get("body").getAsString();
            BossBarLook look = BossBarLook.of(body);
            check(body + " has its own bar", look != null && look.edge().length == BossBarLook.ROWS);
            Path art = Path.of("src/main/resources/assets/primordia/textures/gui/boss/" + body + ".png");
            check(body + " has its bar's picture", Files.exists(art));
            var in = java.nio.ByteBuffer.wrap(Files.readAllBytes(art));
            check(body + "'s bar is as large as it should be", in.getInt(16) == BossBarLook.WIDE && in.getInt(20) == BossBarLook.HIGH + BossBarLook.ROWS);
        }
        int none = BossBarLook.PAD + BossBarLook.IN;
        check("an empty bar is empty and a full one full", BossBarLook.fill(0) == none && BossBarLook.fill(1) == BossBarLook.PAD + BossBarLook.LONG - BossBarLook.IN);
        check("the last bit of health shows", BossBarLook.fill(0.0001) > none);
        UUID bar = new UUID(3, 4);
        String mark = BossBarLook.stagger(bar, true);
        check("a stagger bar finds its health bar and no other", BossBarLook.staggers(mark, bar) && !BossBarLook.staggers(mark, new UUID(3, 5)) && BossBarLook.down(mark)
                && !BossBarLook.down(BossBarLook.stagger(bar, false)) && BossBarLook.body(mark) == null);
        check("a health bar names its body", "mire".equals(BossBarLook.body(BossBarLook.health("mire"))) && BossBarLook.body(null) == null && BossBarLook.of("nobody") == null);
        check("dots cover whole pixels where they can", BossBarLook.dot(4) == 2 && BossBarLook.dot(5) == 2 && BossBarLook.dot(3) == 1.5 && BossBarLook.dot(2) == 1 && BossBarLook.dot(1) == 1);
    }

    static void run() throws IOException {
        bars();
        var art = RealParts.art();
        int sculpted = 0, designs = 0;
        for (Path f : Files.list(Path.of("src/main/resources/data/primordia/apex")).sorted().toList()) {
            JsonObject json = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
            String name = json.get("name").getAsString();
            designs++;
            Genome g = ApexDesign.read(json, new UUID(1, 2), RealParts.PARTS);
            if (!json.has("body")) {
                check(name + " has no sculpted body", ApexLook.of(g) == null);
                continue;
            }
            sculpted++;
            String body = json.get("body").getAsString();
            check(name + " wears its body", body.equals(ApexLook.of(g)));
            check(name + "'s body is no part anyone could find", !RealParts.ALL.containsKey(ApexLook.body(body)));
            check(name + "'s body has art", art.get(ApexLook.body(body)).isPresent());
            for (PartPlacement p : g.parts()) {
                var def = RealParts.PARTS.get(p.partId()).orElse(null);
                if (def != null && def.slot().is(PartSlot.LEG)) check(name + " has art for its " + p.partId(), art.get(ApexLook.limb(body, def)).isPresent());
            }
            Genome bare = ApexLook.bare(g);
            check(name + "'s body changes nothing in a fight", StatCalculator.profile(g, RealParts.PARTS).equals(StatCalculator.profile(bare, RealParts.PARTS)));
            // Horns, plates and teeth of its own: the parts it lists aren't drawn over them.
            var mesh = mesh(g, art);
            boolean over = false;
            for (int owner : mesh.owners()) over |= owner >= 0 && RealParts.PARTS.get(g.parts().get(owner).partId()).filter(ApexLook::covers).isPresent();
            check(name + "'s listed parts aren't drawn over it", !over);
            Genome plain = bare.withParts(bare.parts().stream().filter(p -> !RealParts.PARTS.get(p.partId()).filter(ApexLook::covers).isPresent()).toList());
            check(name + "'s body is drawn, in more boxes than the plain one", bodyBoxes(plain, art) < bodyBoxes(g, art));
            leaps(name, new CreatureRig(g, RealParts.PARTS), g.spineLength());
            check(name + " dies in its own way", DeathMotion.own(body));
            // Where two faces lie in one place the game draws now one and now the other: the Dunesting Tyrant's tail did.
            var shared = ApexFlush.shared(g, art);
            check(name + " has no two faces in one place (run ApexFlush): " + shared, shared.isEmpty());
        }
        check("every apex is sculpted", sculpted == designs);
        moves();
    }

    /** How many boxes a creature is drawn in, legs aside: any foot with toes to move has a dozen of its own. */
    private static long bodyBoxes(Genome g, ArtLookup art) {
        var m = mesh(g, art);
        return m.boxes().size() - m.owners().stream().filter(o -> o >= 0 && RealParts.PARTS.get(g.parts().get(o).partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent()).count();
    }

    /** Which legs are front ones, as the rig has it. */
    private static final double FRONT = 0.6;

    /** A leap is done with the legs: they push it off, are drawn up over the top and reach for the ground. And it fights and dies as well off the ground as on it. */
    private static void leaps(String name, CreatureRig rig, double length) {
        RigAnimator a = new RigAnimator();
        int air = 16;
        double high = 2.6, y = 0, behind = 9, ahead = -9, up = -9;
        for (int t = -4; t <= air; t++) {
            double u = Math.max(0, (double) t / air), was = y;
            y = 4 * high * u * (1 - u);
            a.tick(rig.plan(), length, new RigAnimator.Move(0, t > 0 ? 0.35 : 0, y - was, t <= 0 || t == air, 0, 1, false, false, false));
            if (t <= 0 || t == air) continue;
            for (var l : rig.pose(a.motion(1), CreatureRig.FLAT).legs()) {
                if (l.leg().seg() > FRONT) continue;
                double z = (l.foot().z() - l.hip().z()) / l.leg().reach(), down = (l.foot().y() - l.hip().y()) / l.leg().reach();
                if (t < air / 2) behind = Math.min(behind, z);
                else if (t > air / 2 + 2) ahead = Math.max(ahead, z);
                if (Math.abs(t - air / 2) <= 3) up = Math.max(up, down);
            }
        }
        boolean legs = rig.plan().legs().stream().anyMatch(l -> l.leg().seg() <= FRONT);
        check(name + " leaps with its legs: back " + behind + ", up " + up + ", ahead " + ahead, !legs || behind < -0.35 && up > -0.6 && ahead > 0.2);
        for (boolean swims : new boolean[]{false, true}) {
            double[] rears = new double[2];
            for (int i = 0; i < 2; i++) {
                RigAnimator b = new RigAnimator().apex("hart"); // whose death has it rear up
                for (int t = 0; t < 20; t++) {
                    b.dies(i == 0 ? -1 : 22, true);
                    b.tick(rig.plan(), length, new RigAnimator.Move(0, 0, 0.1, false, 0, 1, swims, false, false));
                }
                var spine = rig.pose(b.motion(1), CreatureRig.FLAT).spine();
                rears[i] = spine.getLast().y() - spine.getFirst().y();
            }
            check(name + " keeps its pose " + (swims ? "in the water" : "in the air") + ": " + (rears[1] - rears[0]), rears[1] - rears[0] > 0.1);
        }
    }

    /** One of its own moves from end to end: the blow's pose comes with the blow, and it never jumps or spins back. */
    private static void moves() {
        for (Kind k : List.of(Kind.WHIRL, Kind.FURROW, Kind.DUST_KICK, Kind.CHARGE, Kind.GORE_SWEEP, Kind.TAIL_SLAM)) {
            RigAnimator a = new RigAnimator().apex("ravager");
            double was = 0, turned = 0, most = 0;
            for (int t = 0; t < 80; t++) {
                Phase p = t < 5 ? Phase.NONE : t < 25 ? Phase.TELL : t < 27 ? Phase.STRIKE : t < 50 ? Phase.RECOVERY : Phase.NONE;
                tick(a, new RigAnimator.Combat(k, p, p == Phase.TELL ? (t - 5) / 20.0 : 1, 20));
                for (float pt : new float[]{0, 0.5f}) {
                    double spin = a.life(pt).fight(FightPose.Ch.SPIN), step = spin - was - 360 * Math.rint((spin - was) / 360);
                    if (t > 25) turned = Math.min(turned, step);
                    most = Math.max(most, Math.abs(step));
                    was = spin;
                }
                if (t == 24) check(k + ": the shared wind-up stays out of it", a.life(0).windup() < 0.01);
                if (t == 25) check(k + ": it fights", a.life(0).fight(FightPose.Ch.ON) > 0.9);
            }
            check(k + ": it never spins back (" + turned + ") or jumps round (" + most + ")", turned > -6 && most < 45);
            check(k + ": it is over", a.life(0).fight(FightPose.Ch.ON) == 0);
        }
        RigAnimator plain = new RigAnimator();
        for (int t = 0; t < 10; t++) tick(plain, new RigAnimator.Combat(Kind.WHIRL, Phase.TELL, t / 20.0, 20));
        check("any other body winds up as before", plain.life(0).windup() > 0.3 && plain.life(0).fight(FightPose.Ch.ON) == 0);
    }

    private static void tick(RigAnimator a, RigAnimator.Combat c) {
        a.tick(GaitPlanner.plan(List.of()), 2, new RigAnimator.Move(0, 0, 0, true, 0, 1, false, false, false),
                new RigAnimator.Cues(0, dev.primordia.core.anim.Activity.NONE, false, false, 1, false, false, true, c));
    }

    private static CreatureLook.Mesh mesh(Genome g, ArtLookup art) {
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        var still = new CreatureRig.Motion(0, 0, 0, 0, 1, 0, 0, 0, 0, 0);
        return CreatureLook.build(g, RealParts.PARTS, rig, art).mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, new FaceInput(0, 0, 0, false, false));
    }
}
