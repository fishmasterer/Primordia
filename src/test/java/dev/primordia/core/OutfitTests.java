package dev.primordia.core;

import dev.primordia.core.lineage.Path;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.OutfitRules;
import dev.primordia.core.tribe.OutfitRules.Stat;
import dev.primordia.core.tribe.RoleSkills;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Dependency-free checks for tribe outfits ({@link OutfitRules}). Run with {@code ./gradlew outfitTests}. */
public final class OutfitTests {
    private static int passed, failed;

    public static void main(String[] args) {
        gradesAndPoints();
        prowess();
        charisma();
        gathering();
        memberSkills();
        matchedOutfits();
        statsAndPaths();
        System.out.println("Outfit tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void gradesAndPoints() {
        check("a grade is its points", OutfitRules.points(1) == 1 && OutfitRules.points(3) == 3);
        check("grades are clamped", OutfitRules.points(0) == 1 && OutfitRules.points(9) == 3);
        check("a full grade III outfit is 12 points", OutfitRules.MAX_POINTS == 12);
        check("12 points is 30%", Math.abs(OutfitRules.bonus(12) - 0.30) < 1e-9);
        check("no points, no bonus", OutfitRules.bonus(0) == 0 && OutfitRules.bonus(-3) == 0);
    }

    static void prowess() {
        check("4 Prowess hits 10% harder", Math.abs(OutfitRules.damage(10, 4) - 11) < 1e-9);
        check("no Prowess, same hit", OutfitRules.damage(7, 0) == 7);
    }

    static void charisma() {
        check("Charisma warms a deed", OutfitRules.warmth(15, 12) == 20); // 15 * 1.3 = 19.5, rounded up
        check("any Charisma counts on a small deed", OutfitRules.warmth(4, 1) == 5);
        check("a whole result isn't rounded past", OutfitRules.warmth(10, 4) == 11);
        check("cooling is left as it is", OutfitRules.warmth(-25, 12) == -25);
        check("no Charisma, same warmth", OutfitRules.warmth(6, 0) == 6);
    }

    static void gathering() {
        check("always under the chance: one more each", OutfitRules.extraItems(3, 12, () -> 0.0) == 3);
        check("never under the chance: none", OutfitRules.extraItems(3, 12, () -> 0.99) == 0);
        check("just over 30%: none", OutfitRules.extraItems(5, 12, () -> 0.31) == 0);
        check("no Gathering rolls nothing", OutfitRules.extraItems(5, 0, () -> { throw new AssertionError(); }) == 0);
    }

    static void memberSkills() {
        check("hunters and guards use Prowess", OutfitRules.statFor(Roles.HUNTER).equals(Optional.of(Stat.PROWESS))
                && OutfitRules.statFor(Roles.GUARD).equals(Optional.of(Stat.PROWESS)));
        check("traders use Charisma", OutfitRules.statFor(Roles.TRADER).equals(Optional.of(Stat.CHARISMA)));
        check("gatherers, builders and miners use Gathering", OutfitRules.statFor(Roles.GATHERER).equals(Optional.of(Stat.GATHERING))
                && OutfitRules.statFor(Roles.BUILDER).equals(Optional.of(Stat.GATHERING))
                && OutfitRules.statFor(dev.primordia.core.job.JobCatalogue.MINER).equals(Optional.of(Stat.GATHERING)));
        check("healers have no stat", OutfitRules.statFor(dev.primordia.core.job.JobCatalogue.HEALER).isEmpty());
        check("4 points raise a skill by 0.1", Math.abs(OutfitRules.skill(1.0, 4) - 1.1) < 1e-9);
        check("a skill never passes the cap", OutfitRules.skill(1.45, 12) == RoleSkills.MAX);
    }

    static void matchedOutfits() {
        check("four of one bead match", OutfitRules.matched(List.of(Stat.PROWESS, Stat.PROWESS, Stat.PROWESS, Stat.PROWESS)).equals(Optional.of(Stat.PROWESS)));
        check("mixed beads don't", OutfitRules.matched(List.of(Stat.PROWESS, Stat.CHARISMA, Stat.PROWESS, Stat.PROWESS)).isEmpty());
        check("a bare piece doesn't", OutfitRules.matched(Arrays.asList(Stat.GATHERING, null, Stat.GATHERING, Stat.GATHERING)).isEmpty());
        check("three pieces don't", OutfitRules.matched(List.of(Stat.GATHERING, Stat.GATHERING, Stat.GATHERING)).isEmpty());
        check("the party gets half, rounded down", OutfitRules.partyPoints(12) == 6 && OutfitRules.partyPoints(5) == 2 && OutfitRules.partyPoints(1) == 0);
    }

    static void statsAndPaths() {
        check("each stat has its own path", Arrays.stream(Stat.values()).map(s -> s.path).distinct().count() == Stat.values().length
                && Arrays.stream(Stat.values()).allMatch(s -> (s.path == Path.NONE) == (s == Stat.HARDINESS)));
        check("fighting is the aggressive path", Stat.PROWESS.path == Path.AGGRESSIVE);
        for (Stat s : Stat.values()) {
            check(s.id + " parses back", Stat.parse(s.id).equals(Optional.of(s)));
            check(s.bead + " finds its stat", Stat.ofBead(s.bead).equals(Optional.of(s)));
        }
        check("junk doesn't parse", Stat.parse("luck").isEmpty());
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
