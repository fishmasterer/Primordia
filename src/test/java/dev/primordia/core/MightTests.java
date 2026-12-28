package dev.primordia.core;

import dev.primordia.core.companion.Might;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.GiantRules;
import dev.primordia.core.progress.StageGoals;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Might, the one number for how strong a creature is: run with {@code ./gradlew mightTests}. */
public final class MightTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    private static PartPlacement p(String id, double seg, boolean mirror) {
        return new PartPlacement("primordia:" + id, seg, mirror ? 90 : 0, dev.primordia.core.anim.Vec3.ZERO, 1, mirror);
    }

    private static Genome body(PartPlacement... parts) {
        return new Genome(Genome.CURRENT_FORMAT, new UUID(0, 1), "Body", new UUID(0, 2), List.of(new SpineSegment(0, 0.25, 0), new SpineSegment(0.5, 0.4, -5), new SpineSegment(1, 0.25, 10)),
                1.2, List.of(parts), Paint.DEFAULT, 1, 0);
    }

    public static void main(String[] args) throws java.io.IOException {
        PartLookup parts = LookPreview.PARTS;
        Genome starter = body(p("leg_stout", 0.25, true), p("leg_stout", 0.75, true), p("mouth_basic", 1, false), p("eyes_basic", 0.95, true));
        double ten = Might.of(starter, parts, 0);
        check("the starter body is 10: " + ten, Might.shown(ten) == 10 && Math.abs(ten - 10) < 0.2);
        check("bond and level count in full", Math.abs(Might.of(starter, parts, 0.6) - ten * 1.6) < 1e-6);
        check("60% at level 5, nothing at level 1", Might.ownerBonus(1) == 0 && Math.abs(Might.ownerBonus(5) - 0.6) < 1e-9);

        Genome biter = body(p("leg_stout", 0.25, true), p("leg_stout", 0.75, true), p("mouth_crusher", 1, false), p("horns", 0.95, true));
        check("a crusher jaw and horns make it stronger", Might.of(biter, parts, 0) > ten * 1.2);
        check("and are named: " + Might.topParts(biter, parts, 2), Might.topParts(biter, parts, 2).contains("primordia:mouth_crusher") || Might.topParts(biter, parts, 2).contains("primordia:horns"));

        List<Double> wild = new ArrayList<>();
        Map<Might.Word, Integer> words = new EnumMap<>(Might.Word.class);
        for (long world : new long[] {20261216L, 7L, 99L}) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (Genome g : WildSheet.species(world, row, 4)) {
            wild.add(Might.of(g, parts, 0));
            words.merge(Might.word(StatCalculator.profile(g, parts)), 1, Integer::sum);
        }
        wild.sort(null);
        if (args.length > 0) System.out.printf("wild Might 0%% %.1f, 10%% %.1f, 50%% %.1f, 90%% %.1f, 100%% %.1f, words %s%n", wild.get(0), wild.get(wild.size() / 10), wild.get(wild.size() / 2),
                wild.get(wild.size() * 9 / 10), wild.get(wild.size() - 1), words);
        check("wild creatures differ enough to choose between", wild.get(wild.size() * 9 / 10) > wild.get(wild.size() / 10) * 1.6);
        // These part files are read without their abilities, so Fliers and Swimmers don't show here.
        check("no fighting word fits most of them: " + words, words.size() == 3 && words.values().stream().allMatch(n -> n <= wild.size() * 3 / 5));

        // The fights the bosses are set for (StageGoals, GiantRules): Even.
        double strong = wild.get(wild.size() * 9 / 10);
        double apex = Might.hidden(Might.of(StageGoals.APEX_HEALTH, StageGoals.APEX_ATTACK, StageGoals.APEX_ARMOUR, StageGoals.APEX_TOUGHNESS, 0.25, 1, Set.of()));
        double giant = Might.hidden(Might.of(GiantRules.HEALTH, GiantRules.ATTACK, GiantRules.ARMOUR, GiantRules.TOUGHNESS, 0.25, 1, Set.of()));
        double diamond = Might.of(30, FightModel.grown().hit(), 20, 8, 0.2, 1 / FightModel.grown().interval(), Set.of()) + 3 * strong * (1 + Might.ownerBonus(4));
        double iron = Might.of(24, FightModel.young().hit(), 15, 0, 0.2, 1 / FightModel.young().interval(), Set.of()) + 2 * strong * (1 + Might.ownerBonus(3));
        if (args.length > 0) System.out.printf("apex %.0f against %.0f, giant %.0f against %.0f%n", apex, diamond, giant, iron);
        check("the apex is even for diamond, level 4 and three good companions: " + diamond / apex, Might.odds(diamond, apex) == Might.Odds.EVEN);
        check("a giant for iron, level 3 and two: " + iron / giant, Might.odds(iron, giant) == Might.Odds.EVEN);
        check("too much for a new body alone", Might.odds(20, giant) == Might.Odds.OUTMATCHED && Might.odds(20, apex) == Might.Odds.OUTMATCHED);
        check("the apex is mightier than a giant", apex > giant);
        System.out.println("Might tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
