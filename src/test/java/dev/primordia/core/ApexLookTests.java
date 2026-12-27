package dev.primordia.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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

    static void run() throws IOException {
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
            check(name + "'s body is drawn, in more boxes than the plain one", mesh.boxes().size() > mesh(plain, art).boxes().size());
            // Where two faces lie in one place the game draws now one and now the other: the Dunesting Tyrant's tail did.
            var shared = ApexFlush.shared(g, art);
            check(name + " has no two faces in one place (run ApexFlush): " + shared, shared.isEmpty());
        }
        check("every apex is sculpted", sculpted == designs);
        moves();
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
