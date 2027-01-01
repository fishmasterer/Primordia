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

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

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
        check("kinds are read by their names", Kind.parse(List.of("earth", "wood", "plants", "stone", "lava")).equals(EnumSet.allOf(Kind.class)));
        check("a part says nothing of it by itself", new PartDefinition("a:b", PartSlot.ARM, 1, 1, Stats.ZERO, new HashSet<>(), 1).work().isEmpty());
    }

    private static void theEditorsSentences() {
        var r = BodyReading.companion(new Stats(20, 0.22, 1, 0, 16, 0.42));
        check("a companion's reading says nothing of work", r.work().isEmpty());
        check("a player's does, and keeps it with a weapon on", r.withWork(does("arm_claw_3")).withBlow(5).work().equals(Map.of(EARTH, 3)));
    }
}
