package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.CrownMesh;
import dev.primordia.core.crown.ArenaBody;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.crown.Crown;
import dev.primordia.core.crown.Crown.Land;
import dev.primordia.core.crown.Crown.State;
import dev.primordia.core.crown.Crown.Step;
import dev.primordia.core.crown.TrialRules;
import dev.primordia.core.social.Display;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.progress.StageGoals.Style;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Tests of the crowns, without Minecraft (docs/crowns.md). */
public final class CrownTests {
    private static int passed, failed;

    public static void main(String[] args) throws java.io.IOException {
        tally();
        kinds();
        arenas();
        crests();
        bodies();
        steps();
        check(Step.HOME.allies(4) == 1 && Step.HARD.allies(4) == 2 && Step.HARD.allies(1) == 1 && Step.DEEP.allies(4) == 4 && Step.FAR.allies(0) == 1, "More friends for a harder land");
        System.out.println("Crown tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void tally() {
        Set<String> dealt = new HashSet<>();
        for (Land l : Land.values()) {
            check(!Crown.complete(dealt), "no crown before the last land, at " + l);
            dealt.add(l.name());
        }
        check(Crown.complete(dealt) && Crown.done(dealt) == 12, "twelve lands make a king");
        dealt.remove(Land.REEF.name());
        dealt.add("CRIMSON");
        check(!Crown.complete(dealt), "an apex of another world doesn't stand in for a land");
        check(Crown.state(Land.REEF, Set.of("REEF"), Set.of(), Set.of("REEF")) == State.BEFRIENDED, "befriended shows as that");
        check(Crown.state(Land.REEF, Set.of(), Set.of("REEF"), Set.of("REEF")) == State.DEFEATED, "defeated shows as that");
        check(Crown.state(Land.REEF, Set.of(), Set.of(), Set.of("REEF")) == State.DEALT, "an old save's land counts");
        check(Crown.state(Land.REEF, Set.of(), Set.of(), Set.of()) == State.WAITING, "a land left waits");
    }

    private static void kinds() {
        check(Crown.route(12, 0) == Style.KINDRED && Crown.route(0, 12) == Style.HUNTER && Crown.route(6, 6) == Style.ADAPTIVE, "the mix of ways picks the crown");
        for (Step s : Step.values()) check(Arrays.stream(Land.values()).anyMatch(l -> l.step == s), "a land of step " + s);
        trials();
        check(Step.HOME.skulls() == 1 && Step.DEEP.skulls() == 4, "one to four skulls");
    }

    private static void arenas() {
        check(ArenaRules.slot(0, 0) == 0 && ArenaRules.slot(ArenaRules.middle(3) - 88, 87) == 3 && ArenaRules.slot(-ArenaRules.APART, 0) == -1, "every arena has its slot");
        check(ArenaRules.pack(1) == 3 && ArenaRules.pack(2) == 2 && ArenaRules.pack(4) == 1, "a larger group brings fewer each");
        check(ArenaRules.things(8, 0, 100) == 8 && ArenaRules.things(8, 25, 100) == 5 && ArenaRules.things(8, 30, 100) == 0, "the arena's things stop at their share");
        check(ArenaRules.health(1) == 1 && ArenaRules.health(2) == 1.55 && ArenaRules.health(9) == ArenaRules.health(4), "an apex has more health for more of them");
        check(ArenaRules.shared(13, 100, 2) && !ArenaRules.shared(12, 100, 2) && !ArenaRules.shared(0, 0, 1), "a real part is a quarter of an even share");
    }

    /** A harder land's apex is harder for the body the arenas are set for, one with no gear and three companions. */
    private static void steps() throws java.io.IOException {
        double[] heavy = {.33, .42, .54, .66}, before = new double[2];
        double was = -1, rests = 9;
        for (Step s : Step.values()) {
            check(s.temper.comesOn() > was && s.temper.rest() < rests, s + " comes on faster and rests less than the step before");
            was = s.temper.comesOn();
            rests = s.temper.rest();
        }
        check(Step.HOME.temper.comesOn() == 0, "a home land's apex stands where it is, so a step back clears it");
        check(Step.FAR.temper.comesOn() < dev.primordia.core.companion.BossPhases.WALK && Step.FAR.temper.comesOn() > 0.9 * dev.primordia.core.companion.BossPhases.WALK,
                "a far land's apex all but keeps up with a walk backwards");
        check(Step.DEEP.temper.comesOn() > dev.primordia.core.companion.BossPhases.WALK && Step.DEEP.temper.comesOn() < dev.primordia.core.companion.BossPhases.SPRINT,
                "a deep land's apex out-walks anyone, and never out-runs a sprint");
        var rake = dev.primordia.core.companion.MoveRules.Kind.RAKE;
        check(dev.primordia.core.companion.BossPhases.comesOn(Step.DEEP.temper, rake, 3) == Step.DEEP.temper.comesOn()
                && Math.abs(dev.primordia.core.companion.BossPhases.comesOn(Step.DEEP.temper, rake, dev.primordia.core.companion.BossPhases.COMES_NEAR + 0.1) - 0.1) < 1e-9
                && dev.primordia.core.companion.BossPhases.comesOn(Step.DEEP.temper, rake, 0.2) == 0, "it stops short of whoever it comes after");
        check(dev.primordia.core.companion.BossPhases.comesOn(Step.DEEP.temper, dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM, 3) == 0
                && dev.primordia.core.companion.BossPhases.comesOn(Step.DEEP.temper, dev.primordia.core.companion.MoveRules.Kind.STOMP, 3) == 0, "only with a close blow in front of it");
        // Whoever walks straight back from a blow that reaches 1.8 blocks, begun with a block between them:
        for (Step s : Step.values()) {
            double gap = 1;
            for (int i = 0; i < 24; i++) gap += dev.primordia.core.companion.BossPhases.WALK - dev.primordia.core.companion.BossPhases.comesOn(s.temper, rake, gap);
            check(gap > 1.8 == (s.ordinal() < Step.FAR.ordinal()), s + ": walking back leaves " + gap + " blocks");
        }
        var pack = new dev.primordia.core.companion.PackPlaces.Place[] {dev.primordia.core.companion.PackPlaces.Place.FRONT, dev.primordia.core.companion.PackPlaces.Place.FLANK,
                dev.primordia.core.companion.PackPlaces.Place.FLANK};
        for (Step s : Step.values()) {
            double takes = dev.primordia.core.progress.StageGoals.afterArmour(1.5 * s.attack, FightModel.BARE_DEFENCE, 0) / FightModel.BARE_HEALTH;
            check(Math.abs(takes - heavy[s.ordinal()]) < 0.03, s + ": a heavy blow takes " + takes);
            double sum = 0;
            int n = 0;
            for (Land l : Land.values()) if (l.step == s) {
                var b = FightModel.apex(l.name().toLowerCase(java.util.Locale.ROOT)).in(s);
                var r = FightModel.fight(b, java.util.List.of(FightModel.bare(pack)));
                double alone = FightModel.fight(b, java.util.List.of(FightModel.bare())).seconds();
                check(r.seconds() > 55 && r.seconds() < 200 && alone < 330, l + " takes " + r.seconds() + " s with a pack and " + alone + " alone");
                check(r.stamina() > 25 && r.open() > .25, l + ": there is stamina to answer it, and openings: " + r.stamina() + ", " + r.open());
                sum += r.seconds();
                n++;
            }
            check(sum / n > before[0], s + " takes longer than the step before: " + sum / n);
            before[0] = sum / n;
        }
    }

    /** What a friend from a later stage gave is worth no more than a creature's own in an arena. */
    private static void bodies() {
        Genome g = LookPreview.starter(dev.primordia.core.genome.Paint.DEFAULT);
        check(ArenaBody.of(g) == g, "A creature's own body is as it is");
        var first = g.parts().getFirst();
        Genome city = g.withParts(java.util.List.of(new dev.primordia.core.genome.PartPlacement(PartTiers.id(PartTiers.baseOf(first.partId()), 4), first.seg(), first.angleDeg(), first.offset(),
                first.scale(), first.mirror(), first.shape())));
        check(PartTiers.tierOf(ArenaBody.of(city).parts().getFirst().partId()) == 3, "A city's part counts as the best one found");
        var s = new dev.primordia.core.part.Stats(40, 0.3, 10, 5, 16, 0.5);
        check(ArenaBody.of(s, 110, 110).equals(s) && Math.abs(ArenaBody.of(s, 140, 105).attack() - 7.5) < 1e-9 && ArenaBody.of(s, 140, 105).speed() == 0.3, "A body over its cap is cut to it");
    }

    /** Every crest sits on top of the head, of any size of body, with or without parts. */
    private static void crests() {
        Genome g = LookPreview.starter(dev.primordia.core.genome.Paint.DEFAULT);
        Genome small = GenomeEdits.reshape(g, GenomeEdits.MIN_LENGTH, GenomeEdits.MIN_RADIUS), large = GenomeEdits.reshape(g, GenomeEdits.MAX_LENGTH, GenomeEdits.MAX_RADIUS);
        for (Genome body : java.util.List.of(small, large, small.withParts(java.util.List.of()), large.withParts(java.util.List.of()))) {
            CreatureRig rig = new CreatureRig(body, CoreTests.PARTS);
            var pose = rig.pose(0, CreatureRig.FLAT);
            var head = pose.spine().get(pose.spine().size() - 1);
            for (Style s : java.util.Arrays.asList(Style.KINDRED, Style.ADAPTIVE, Style.HUNTER, null)) {
                var made = s == null ? CrownMesh.world(rig, pose, java.util.List.of(), 0) : CrownMesh.boxes(s, rig, pose, java.util.List.of(), 0);
                check(made.size() >= 12 && made.stream().allMatch(p -> p.box().hx() > 0 && p.box().hy() > 0 && p.box().hz() > 0 && p.box().center().y() > head.y()
                        && p.box().center().distanceTo(head) < 0.6 + 4 * body.maxRadius()), s + " sits on the head of a body " + body.spineLength() + " long");
            }
        }
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    /** What it takes to befriend an apex rises with its land, and a bad day costs less than a good one brings. */
    private static void trials() {
        double before = 0;
        for (Step s : Step.values()) {
            var t = s.trial;
            // A bout, turning round, the answers and the pauses, all without a slip.
            double least = t.rows() * (t.attacks() * 3 + 2 + t.moods() * 1.5);
            check(least > before, "A trial in " + s + " is longer than in an easier land: " + least);
            before = least;
            check(t.seconds() * 20 > 40 && t.ticks() == (int) (t.seconds() * 20), "There is time to answer in " + s);
            check(t.goal(1) == t.rows() && t.goal(4) > t.goal(2) && t.goal(2) > t.goal(1), "More for a larger group in " + s);
        }
        check(TrialRules.quality(1, 6) == TrialRules.WORST && TrialRules.quality(6, 1) == TrialRules.BEST && TrialRules.quality(3, 3) == 1, "Better displays win it sooner, within bounds");
        check(TrialRules.row(3, 3, 4, 4) == 1 && TrialRules.row(3, 3, 0, 4) == TrialRules.UNTESTED && TrialRules.row(3, 3, 9, 4) == 1, "Hiding through a bout wins little");
        check(!TrialRules.over(99999, 0, 4) && !TrialRules.over(100, 3, 4) && TrialRules.over(TrialRules.BOUT_MOST, 1, 4) && TrialRules.over(1, 4, 4), "A bout waits for whoever hides from all of it");
        var rng = new java.util.SplittableRandom(3);
        var can = java.util.Map.of(Display.CALL, 1, Display.GLOW, 2, Display.DANCE, 0);
        Display last = null;
        for (int i = 0; i < 40; i++) {
            Display d = TrialRules.asks(can, last, rng);
            check(d != last && can.getOrDefault(d, 0) > 0, "It asks for what the body can do, and not twice running: " + d);
            last = d;
        }
        check(TrialRules.asks(java.util.Map.of(Display.CALL, 1), Display.CALL, rng) == Display.CALL, "A body with one voice is asked for that");
    }
}
