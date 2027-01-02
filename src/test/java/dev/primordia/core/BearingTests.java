package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.FightPose.Ch;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.UseMarks;
import dev.primordia.core.skill.Bearing;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Talent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static dev.primordia.core.CivTests.check;

/** How practice shows on a body (docs/skills.md, "Practice shows"). Run by {@link TechniqueTests}. */
final class BearingTests {
    private BearingTests() {}

    static void run() {
        stages();
        packed();
        moves();
        marks();
    }

    private static void stages() {
        check("a beginner is clumsy", Bearing.of(0) == Bearing.CLUMSY && Bearing.of(49.9) == Bearing.CLUMSY);
        check("steady with the first technique", Bearing.of(50) == Bearing.STEADY && Bearing.of(149.9) == Bearing.STEADY);
        check("practised with the third", Bearing.of(150) == Bearing.PRACTISED && Bearing.of(299.9) == Bearing.PRACTISED);
        check("mastered at the top", Bearing.of(Skill.TOP) == Bearing.MASTERED && Bearing.of(1000) == Bearing.MASTERED);
        check("each begins where a technique is chosen", Arrays.stream(Bearing.values()).skip(1).allMatch(b -> Talent.LEVELS.contains(b.from)));
        check("the skills of the body show and no others", Set.copyOf(Bearing.SHOWN).equals(Set.copyOf(Arrays.stream(Skill.values()).filter(Talent::techniques).toList())));
    }

    private static void packed() {
        check("a body with no open skill is 0", Bearing.pack(s -> Optional.empty()) == 0);
        Set<Integer> seen = new HashSet<>();
        boolean back = true, small = true;
        int n = Bearing.values().length + 1, all = (int) Math.pow(n, Bearing.SHOWN.size());
        for (int i = 0; i < all; i++) {
            List<Optional<Bearing>> of = new java.util.ArrayList<>();
            for (int k = 0, left = i; k < Bearing.SHOWN.size(); k++, left /= n) of.add(left % n == 0 ? Optional.empty() : Optional.of(Bearing.values()[left % n - 1]));
            int is = Bearing.pack(s -> of.get(Bearing.SHOWN.indexOf(s)));
            seen.add(is);
            small &= is >= 0 && is < 1 << 15;
            for (int k = 0; k < of.size(); k++) back &= Bearing.in(is, Bearing.SHOWN.get(k)).equals(of.get(k));
        }
        check("every mix of stages comes back as it was", back && seen.size() == all);
        check("in fifteen bits", small);
        check("a skill that doesn't show has no stage", Bearing.in(-1, Skill.TRADING).isEmpty());
        check("nor has a number nobody sends", Bearing.in(-1, Skill.TAIL).isEmpty());
    }

    private static int all(Bearing b) { return Bearing.pack(s -> Optional.of(b)); }

    private static int only(Skill of, Bearing b) { return Bearing.pack(s -> s == of ? Optional.of(b) : Optional.empty()); }

    private static Genome body() {
        Genome g = LookPreview.starter(Paint.DEFAULT);
        for (String part : new String[]{"detail_tail_club", "arm_claw"}) g = GenomeEdits.addPart(g, RealParts.PARTS.get("primordia:" + part).orElseThrow());
        return g;
    }

    private static RigAnimator running(CreatureRig rig, Genome g, int bearing) {
        RigAnimator a = new RigAnimator();
        a.bears(bearing);
        for (int i = 0; i < 60; i++) a.tick(rig.plan(), g.spineLength(), new RigAnimator.Move(0, i < 30 ? 0 : 0.28, 0, true, i < 30 ? 0 : 6, 1, false, false, false), RigAnimator.Cues.NONE);
        return a;
    }

    private static void moves() {
        Genome g = body();
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        var plain = running(rig, g, 0).motion(0.5f);
        check("a steady body moves as every body does", running(rig, g, all(Bearing.STEADY)).motion(0.5f).equals(plain)
                || Arrays.equals(running(rig, g, all(Bearing.STEADY)).motion(0.5f).life().fight().of(), plain.life().fight().of()));
        for (Bearing b : Bearing.values()) {
            var m = running(rig, g, all(b)).motion(0.5f);
            check(b + " steps, turns and lands at the same moments", m.cyclePhase() == plain.cyclePhase() && m.stride() == plain.stride() && m.moving() == plain.moving() && m.bend() == plain.bend() && m.land() == plain.land()
                    && m.flow().equals(plain.flow()));
            FightPose p = m.life().fight();
            check(b + " is a small thing", Arrays.stream(Ch.values()).filter(c -> c.compareTo(Ch.LOOSE) < 0).allMatch(c -> Math.abs(p.get(c)) <= 0.2)
                    && Arrays.stream(Ch.values()).filter(c -> c.compareTo(Ch.LOOSE) >= 0).allMatch(c -> Math.abs(p.get(c)) <= 0.8) && p.get(Ch.ON) == 0);
        }
        double[] tail = new double[4], loose = new double[4], bob = new double[4], fidget = new double[4], head = new double[4], weight = new double[4];
        for (Bearing b : Bearing.values()) {
            int i = b.ordinal();
            tail[i] = pose(rig, g, Skill.TAIL, b).get(Ch.TAIL);
            loose[i] = -pose(rig, g, Skill.TAIL, b).get(Ch.LOOSE);
            bob[i] = -pose(rig, g, Skill.RUNNING, b).get(Ch.BOB);
            fidget[i] = -pose(rig, g, Skill.SHOOTING, b).get(Ch.FIDGET);
            head[i] = pose(rig, g, Skill.CLAWS, b).get(Ch.HEAD);
            weight[i] = -pose(rig, g, Skill.EVADING, b).get(Ch.WEIGHT);
        }
        for (double[] v : new double[][]{tail, loose, bob, fidget, head, weight}) check("each stage shows more than the one before it: " + Arrays.toString(v), v[0] < v[1] && v[1] == 0 && v[1] < v[2] && v[2] < v[3]);
        check("one skill shows in its own way only", pose(rig, g, Skill.RUNNING, Bearing.MASTERED).get(Ch.TAIL) == 0 && pose(rig, g, Skill.TAIL, Bearing.MASTERED).get(Ch.BOB) == 0);
    }

    private static FightPose pose(CreatureRig rig, Genome g, Skill s, Bearing b) { return running(rig, g, only(s, b)).motion(0.5f).life().fight(); }

    private static void marks() {
        check("no mark on a body nobody learns with, nor on a beginner's", UseMarks.of(0) == 0 && UseMarks.of(all(Bearing.CLUMSY)) == 0);
        check("running and shooting leave none", UseMarks.of(only(Skill.RUNNING, Bearing.MASTERED) | only(Skill.SHOOTING, Bearing.MASTERED)) == 0);
        check("a tail club is worn by Tail and horns", RealParts.PARTS.get("primordia:detail_tail_club").flatMap(UseMarks::wornBy).equals(Optional.of(Skill.TAIL)));
        check("tusks too", RealParts.PARTS.get("primordia:mouth_tusks").flatMap(UseMarks::wornBy).equals(Optional.of(Skill.TAIL)));
        check("claws and plain jaws by Claws and jaws", List.of("arm_claw", "mouth_fangs").stream().allMatch(p -> RealParts.PARTS.get("primordia:" + p).flatMap(UseMarks::wornBy).equals(Optional.of(Skill.CLAWS))));
        check("and a leg by neither", RealParts.PARTS.get("primordia:leg_stout").flatMap(UseMarks::wornBy).isEmpty());
        Genome g = body();
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art());
        CreatureRig.Motion still = new CreatureRig.Motion(0, 0, 0, 0);
        CreatureLook.Mesh rest = look.mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT, look.lift()), still, 0, FaceInput.NONE);
        int[] before = look.atlas().argb().clone();
        for (Skill s : List.of(Skill.TAIL, Skill.CLAWS, Skill.EVADING)) {
            int[] n = new int[4];
            for (Bearing b : Bearing.values()) {
                Img on = UseMarks.on(look, look.atlas(), rest, RealParts.PARTS, UseMarks.of(only(s, b)));
                boolean clear = true;
                for (int i = 0; i < before.length; i++) {
                    if (on.argb()[i] != before[i]) n[b.ordinal()]++;
                    clear &= on.argb()[i] >>> 24 == before[i] >>> 24;
                }
                check(s + " " + b + " cuts nothing out of it", clear);
                check(s + " " + b + " looks the same every time", Arrays.equals(on.argb(), UseMarks.on(look, look.atlas(), rest, RealParts.PARTS, UseMarks.of(only(s, b))).argb()));
            }
            check(s + " leaves marks from steady on, and no fewer with practice: " + Arrays.toString(n), n[0] == 0 && n[1] > 0 && n[2] >= n[1] && n[3] >= n[2]);
        }
        check("the plain skin is left as it was", Arrays.equals(before, look.atlas().argb()));
    }
}
