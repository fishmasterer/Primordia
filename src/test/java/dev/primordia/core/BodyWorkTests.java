package dev.primordia.core;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.editor.BodyReading;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.Stats;
import dev.primordia.core.work.BodyWork;
import dev.primordia.core.work.BodyWork.Kind;
import dev.primordia.core.work.BodyWork.With;
import dev.primordia.core.work.Grazing;
import dev.primordia.core.work.WorkMoves;
import dev.primordia.core.work.WorkMoves.At;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import static dev.primordia.core.work.BodyWork.Kind.*;

/** What a body does to blocks with no tool in hand (docs/body-work.md), on the parts as the game has them. */
public final class BodyWorkTests {
    private BodyWorkTests() {}

    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    public static void main(String[] args) {
        speedByTier();
        bestPartCounts();
        neverSlowerThanBefore();
        aToolDoesItsOwnWork();
        whatItGets();
        whatItMovesWith();
        theParts();
        theEditorsSentences();
        howManyGo();
        ownPart();
        felling();
        cracking();
        sweeping();
        aTallBody();
        grazing();
        check("a block costs the body five times what it costs a tool", Math.abs((0.005f + BodyWork.EXHAUSTION) / 0.005f - 5) < 1e-4);
        System.out.println("Body work tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Genome body(String... parts) {
        return RealParts.species(1, 3, 1).withParts(Arrays.stream(parts).map(id -> new PartPlacement("primordia:" + id, 0.5, 90, Vec3.ZERO, 1, true)).toList());
    }

    private static Map<Kind, Integer> does(String... parts) { return BodyWork.of(body(parts), RealParts.PARTS); }

    private static double bare(Map<Kind, Integer> body, Kind... block) {
        return BodyWork.mineSpeed(true, false, 1, false, body, Set.of(block));
    }

    private static void speedByTier() {
        check("wood, stone and iron", BodyWork.speed(1) == 2 && BodyWork.speed(2) == 4 && BodyWork.speed(3) == 6);
        check("tier IV is no faster than tier III", BodyWork.speed(4) == 6 && does("arm_breaker_4").get(STONE) == 3);
        double[] want = {2, 4, 6, 6};
        for (int t = 1; t <= 4; t++) {
            check("breaker arms of tier " + t + " on stone", bare(does(PartTiers.id("arm_breaker", t)), STONE) == want[t - 1]);
            check("a crushing mouth of tier " + t + " on wood", bare(does(PartTiers.id("mouth_crusher", t)), WOOD) == want[t - 1]);
            check("scythe arms of tier " + t + " on plants", bare(does(PartTiers.id("arm_scythe", t)), PLANTS) == want[t - 1]);
            check("taloned legs of tier " + t + " on earth", bare(does(PartTiers.id("leg_talon", t)), EARTH) == want[t - 1]);
            check("claws that dig, of tier " + t, bare(does(PartTiers.id("arm_claw", t)), EARTH) == Math.max(4, want[t - 1]));
        }
        check("another block is as slow as ever", bare(does("arm_breaker_3"), WOOD) == 1 && bare(does("arm_breaker_3")) == 1);
        check("a body without the part too", bare(does("arm_grasper", "mouth_basic"), STONE) == 1);
    }

    private static void bestPartCounts() {
        check("the best part for the work", does("horns_ram", "arm_breaker_3", "detail_tail_club_2").equals(Map.of(STONE, 3)));
        check("each work by its own part", does("arm_claw", "mouth_fangs_2", "tail_blade_3").equals(Map.of(EARTH, 2, WOOD, 2, PLANTS, 3)));
        check("a grinding maw does two", does("lithic_maw").equals(Map.of(EARTH, 2, STONE, 1)));
        check("more parts are no faster", bare(does("horns_ram", "horn_single", "detail_horns"), STONE) == 2);
        check("a block for two kinds goes by the better", BodyWork.best(Map.of(WOOD, 1, PLANTS, 3), EnumSet.of(WOOD, PLANTS)).equals(Optional.of(PLANTS)));
        check("a part nobody knows does nothing", does("no_such_part").isEmpty());
    }

    /** Every part of the game, at every strength: the work never adds to jaws or claws, and never takes from them. */
    private static void neverSlowerThanBefore() {
        boolean never = true, sums = true;
        for (PartDefinition d : RealParts.ALL.values()) {
            var body = BodyWork.of(body(d.id().substring("primordia:".length())), RealParts.PARTS);
            boolean dig = d.abilities().contains(Abilities.DIG);
            for (Kind k : Kind.values()) for (double attack : new double[]{0, 1, 4, 9, 40}) {
                double was = CompanionRules.mineSpeed(true, false, attack, dig, k == EARTH), is = BodyWork.mineSpeed(true, false, attack, dig, body, Set.of(k));
                never &= is >= was;
                sums &= is == Math.max(was, body.containsKey(k) ? BodyWork.speed(body.get(k)) : 0);
            }
        }
        check("no body is slower than it was", never);
        check("and the two never add up", sums);
        check("strong jaws keep their own speed on what no part is for", BodyWork.mineSpeed(true, false, 9, false, Map.of(WOOD, 1), Set.of(STONE)) == CompanionRules.mineSpeed(true, false, 9));
        check("digging from a part that names no work still digs", BodyWork.mineSpeed(true, false, 1, true, Map.of(), Set.of(EARTH)) == CompanionRules.CLAW_DIG_SOFT);
    }

    private static void aToolDoesItsOwnWork() {
        var body = Map.of(EARTH, 3, WOOD, 3, PLANTS, 3, STONE, 3);
        for (Kind k : Kind.values()) {
            check("a tool is a tool on " + k, BodyWork.mineSpeed(true, true, 9, true, body, Set.of(k)) == 1.0);
            check("and slower without arms on " + k, BodyWork.mineSpeed(false, true, 9, true, body, Set.of(k)) == 0.7);
            check("and gets what the tool gets from " + k, !BodyWork.harvests(true, body, Set.of(k), false));
        }
    }

    private static void whatItGets() {
        for (int t = 1; t <= 4; t++) {
            var horns = does(PartTiers.id("horns_ram", t));
            check("stone gives to horns of tier " + t, BodyWork.harvests(false, horns, Set.of(STONE), false));
            check("gold and diamond never do, tier " + t, !BodyWork.harvests(false, horns, Set.of(STONE), true));
        }
        check("claws get snowballs", BodyWork.harvests(false, does("arm_claw"), Set.of(EARTH), false));
        check("blades get string from a cobweb", BodyWork.harvests(false, does("tail_blade"), Set.of(PLANTS), false));
        check("jaws get nothing from stone", !BodyWork.harvests(false, does("mouth_crusher_3"), Set.of(STONE), false));
        check("nor does a plain body", !BodyWork.harvests(false, does("arm_grasper", "mouth_basic"), Set.of(STONE), false));
        check("a block for no work is left to Minecraft", !BodyWork.harvests(false, does("horns_ram"), Set.of(), false));
    }

    private static void whatItMovesWith() {
        check("claws with the arms", BodyWork.with(body("arm_claw"), RealParts.PARTS, EARTH) == With.ARMS);
        check("jaws with the head", BodyWork.with(body("arm_claw", "mouth_fangs"), RealParts.PARTS, WOOD) == With.HEAD);
        check("horns with the head", BodyWork.with(body("horns_ram"), RealParts.PARTS, STONE) == With.HEAD);
        check("the better part does it", BodyWork.with(body("horns_ram_2", "arm_breaker"), RealParts.PARTS, STONE) == With.HEAD);
        check("arms when they are as good", BodyWork.with(body("horns_ram", "arm_breaker"), RealParts.PARTS, STONE) == With.ARMS);
        check("a tail or a foot has no movement", BodyWork.with(body("detail_tail_club"), RealParts.PARTS, STONE) == With.OTHER
                && BodyWork.with(body("leg_talon"), RealParts.PARTS, EARTH) == With.OTHER);
    }

    private static void theParts() {
        for (PartDefinition d : RealParts.ALL.values()) {
            if (d.abilities().contains(Abilities.DIG)) check(d.id() + " digs earth", d.work().contains(EARTH));
            if (d.abilities().contains(Abilities.BITE) && d.slot().is(PartSlot.MOUTH)) check(d.id() + " gnaws wood", d.work().contains(WOOD));
            if (!d.work().equals(RealParts.ALL.get(PartTiers.baseOf(d.id())).work())) check(d.id() + " does what its first tier does", false);
        }
        check("kinds are read by their names", Kind.parse(List.of("earth", "wood", "plants", "stone", "graze", "lava")).equals(EnumSet.allOf(Kind.class)));
        check("a part says nothing of it by itself", new PartDefinition("a:b", PartSlot.ARM, 1, 1, Stats.ZERO, new HashSet<>(), 1).work().isEmpty());
    }

    private static void theEditorsSentences() {
        var r = BodyReading.companion(new Stats(20, 0.22, 1, 0, 16, 0.42));
        check("a companion's reading says nothing of work", r.work().isEmpty());
        check("a player's does, and keeps it with a weapon on", r.withWork(does("arm_claw_3")).withBlow(5).work().equals(Map.of(EARTH, 3)));
    }

    // ---- moves on blocks ------------------------------------------------------------------------------------------------

    private static void howManyGo() {
        int[][] want = {{4, 8, 16, 16}, {2, 4, 6, 6}, {3, 5, 7, 7}};
        for (WorkMoves m : WorkMoves.values()) for (int t = 1; t <= 4; t++) check(m + " of tier " + t, m.many(t) == want[m.ordinal()][t - 1]);
        check("each by its work", WorkMoves.of(WOOD).equals(Optional.of(WorkMoves.FELL)) && WorkMoves.of(STONE).equals(Optional.of(WorkMoves.CRACK)) && WorkMoves.of(PLANTS).equals(Optional.of(WorkMoves.SWEEP)));
        check("no move is for earth or grazing", WorkMoves.of(EARTH).isEmpty() && WorkMoves.of(GRAZE).isEmpty());
    }

    private static int tier(String move, Kind kind, String... parts) { return WorkMoves.tier(body(parts), RealParts.PARTS, d -> d.moves().contains("primordia:" + move), kind); }

    private static void ownPart() {
        check("a move works by the part that gives it", tier("charge", STONE, "horns_ram_2", "arm_breaker_3") == 2 && tier("hammer", STONE, "horns_ram_2", "arm_breaker_3") == 3);
        check("its best one", tier("charge", STONE, "horns_ram", "horns_goat_4") == 3);
        check("and only at that part's work", tier("double_swipe", PLANTS, "arm_claw", "arm_scythe_2") == 2 && tier("double_swipe", PLANTS, "arm_claw") == 0 && tier("charge", WOOD, "horns_ram", "mouth_fangs") == 0);
        check("the same move, each tail by its own work", tier("tail_slam", STONE, "detail_tail_club") == 1 && tier("tail_slam", PLANTS, "tail_blade") == 1 && tier("tail_slam", STONE, "tail_blade") == 0);
        check("tusks crack and stag jaws fell with one sweep", tier("gore_sweep", STONE, "mouth_tusks") == 1 && tier("gore_sweep", WOOD, "mouth_stag_jaws") == 1);
        for (PartDefinition d : RealParts.ALL.values()) if (d.work().contains(WOOD) && d.abilities().contains(Abilities.BITE))
            check(d.id() + " fells with a Lunge", WorkMoves.tier(body(d.id().substring("primordia:".length())), RealParts.PARTS, x -> x.abilities().contains(Abilities.BITE), WOOD) == Math.min(3, PartTiers.tierOf(d.id())));
    }

    private static Predicate<At> trunk(int from, int to) { return a -> a.x() == 0 && a.z() == 0 && a.y() >= from && a.y() <= to; }

    private static Predicate<At> crown(int y) { return a -> Math.abs(a.x()) + Math.abs(a.z()) + Math.abs(a.y() - y) == 1; }

    private static final Predicate<At> NONE = a -> false;

    private static void felling() {
        for (int t = 1; t <= 3; t++) {
            int most = WorkMoves.FELL.many(t);
            var all = WorkMoves.fell(t, trunk(-3, 30), crown(30), NONE);
            check("a tall tree loses " + most + " logs at tier " + t, all.size() == most && all.get(0).equals(At.HIT) && all.stream().allMatch(a -> a.y() >= 0 && a.y() < most));
            check("a small one all from the hit up, and nothing below, at tier " + t, WorkMoves.fell(t, trunk(-3, 3), crown(3), NONE).size() == 4);
        }
        check("a column with no leaves is no tree", WorkMoves.fell(3, trunk(0, 8), NONE, NONE).equals(List.of(At.HIT)));
        check("nor one with leaves only half way up", WorkMoves.fell(3, trunk(0, 8), crown(3), NONE).equals(List.of(At.HIT)));
        check("nor one with a plank by it", WorkMoves.fell(3, trunk(0, 8), crown(8), a -> a.equals(new At(1, 2, 0))).equals(List.of(At.HIT)));
        check("what an earlier bite left hanging still falls", WorkMoves.fell(1, trunk(0, 2), crown(2), NONE).size() == 3);
        Predicate<At> branch = trunk(0, 5).or(a -> a.equals(new At(1, 4, 1))).or(a -> a.equals(new At(2, 5, 2)));
        check("a slanting branch belongs to the tree", WorkMoves.fell(3, branch, crown(5), NONE).size() == 8);
        check("a log lying away from it doesn't", WorkMoves.fell(3, trunk(0, 5).or(a -> a.equals(new At(3, 2, 0))), crown(5), NONE).size() == 6);
        var wide = WorkMoves.fell(2, a -> a.x() >= 0 && a.x() <= 1 && a.z() >= 0 && a.z() <= 1 && a.y() >= 0 && a.y() <= 20, crown(20), NONE);
        check("a thick trunk goes layer by layer", wide.size() == 8 && wide.stream().allMatch(a -> a.y() <= 2));
        check("a forest without end is looked at only so far", WorkMoves.fell(3, a -> true, a -> false, NONE).size() == 1);
    }

    private static void cracking() {
        for (int t = 1; t <= 3; t++) {
            var all = WorkMoves.crack(t, a -> true);
            check("stone cracks at tier " + t, all.size() == 1 + WorkMoves.CRACK.many(t) && all.get(0).equals(At.HIT) && new HashSet<>(all).size() == all.size()
                    && all.stream().skip(1).allMatch(a -> Math.abs(a.x()) + Math.abs(a.y()) + Math.abs(a.z()) == 1));
        }
        At ore = new At(0, 1, 0);
        check("another block beside it stays", !WorkMoves.crack(3, a -> !a.equals(ore)).contains(ore) && WorkMoves.crack(3, a -> !a.equals(ore)).size() == 6);
        check("an ore takes only its own", WorkMoves.crack(3, a -> a.equals(ore)).equals(List.of(At.HIT, ore)));
        check("a lone one goes alone", WorkMoves.crack(3, NONE).equals(List.of(At.HIT)));
    }

    private static void sweeping() {
        for (int t = 1; t <= 3; t++) {
            int half = WorkMoves.SWEEP.many(t) / 2;
            var all = WorkMoves.sweep(t, 0, -1, a -> true);
            check("a row of tier " + t + ", across", all.size() == 2 * half + 1 && all.get(0).equals(At.HIT) && all.stream().allMatch(a -> a.x() == 0 && a.y() == 0 && Math.abs(a.z()) <= half));
        }
        check("green ones are left, and those past them still go", WorkMoves.sweep(2, 1, 0, a -> a.x() != 1).equals(List.of(At.HIT, new At(-1, 0, 0), new At(-2, 0, 0), new At(2, 0, 0))));
    }

    private static void aTallBody() {
        check("two blocks is tall", BodyWork.TALL == 2.0 && BodyWork.takesAbove(2.0, 1.5f, 1.5f, true, true) && !BodyWork.takesAbove(1.99, 1.5f, 1.5f, true, true));
        check("never a harder block", BodyWork.takesAbove(2.5, 2, 1.5f, true, true) && !BodyWork.takesAbove(2.5, 1.5f, 2, true, true));
        check("nor of another work, or one it gets nothing from", !BodyWork.takesAbove(2.5, 1.5f, 1.5f, false, true) && !BodyWork.takesAbove(2.5, 3, 3, true, false));
        check("nor with what breaks at a touch, nor bedrock", !BodyWork.takesAbove(2.5, 0, 0, true, true) && !BodyWork.takesAbove(2.5, 1.5f, 0, true, true) && !BodyWork.takesAbove(2.5, 1.5f, -1, true, true));
    }

    private static void grazing() {
        check("a mouthful", Grazing.TICKS == 32 && Grazing.FOOD == 1 && Grazing.SATURATION == 0.1f && Math.abs(Grazing.FOOD * Grazing.MODIFIER * 2 - 0.1f) < 1e-6);
        check("a whole bar takes more than half a minute", 20.0 / Grazing.FOOD * Grazing.TICKS / 20 > 30);
        Grazing g = Grazing.click(null, 7, 100);
        for (long t = 104; t < 132; t += 4) {
            g = Grazing.click(g, 7, t);
            check("not yet at " + t, !g.done());
        }
        check("done after 32 ticks", Grazing.click(g, 7, 132).done());
        check("another block begins again", !Grazing.click(g, 8, 132).done());
        check("and so does letting go", Grazing.click(g, 7, 128 + Grazing.LET_GO).done() && !Grazing.click(g, 7, 128 + Grazing.LET_GO + 1).done());
        var eat = RealParts.ALL.values().stream().filter(d -> d.work().contains(GRAZE)).map(d -> PartTiers.baseOf(d.id())).collect(java.util.stream.Collectors.toSet());
        check("who grazes: " + eat, eat.equals(Set.of("primordia:mouth_grazer", "primordia:mouth_muzzle", "primordia:mouth_horn_beak", "primordia:mammoth_tusks")));
        check("grazing breaks nothing faster", bare(does("mouth_grazer"), PLANTS) == 1 && does("mouth_grazer_3").containsKey(GRAZE));
    }
}
