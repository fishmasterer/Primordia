package dev.primordia.core;

import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.crown.Crown;
import dev.primordia.core.crown.Crown.Land;
import dev.primordia.core.crown.Crown.State;
import dev.primordia.core.crown.Crown.Step;
import dev.primordia.core.progress.StageGoals.Style;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Tests of the crowns, without Minecraft (docs/crowns.md). */
public final class CrownTests {
    private static int passed, failed;

    public static void main(String[] args) {
        tally();
        kinds();
        arenas();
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
        check(Step.HOME.skulls() == 1 && Step.DEEP.skulls() == 4, "one to four skulls");
    }

    private static void arenas() {
        check(ArenaRules.slot(0, 0) == 0 && ArenaRules.slot(ArenaRules.middle(3) - 88, 87) == 3 && ArenaRules.slot(-ArenaRules.APART, 0) == -1, "every arena has its slot");
        check(ArenaRules.pack(1) == 3 && ArenaRules.pack(2) == 2 && ArenaRules.pack(4) == 1, "a larger group brings fewer each");
        check(ArenaRules.things(8, 0, 100) == 8 && ArenaRules.things(8, 25, 100) == 5 && ArenaRules.things(8, 30, 100) == 0, "the arena's things stop at their share");
        check(ArenaRules.health(1) == 1 && ArenaRules.health(2) == 1.55 && ArenaRules.health(9) == ArenaRules.health(4), "an apex has more health for more of them");
        check(ArenaRules.shared(13, 100, 2) && !ArenaRules.shared(12, 100, 2) && !ArenaRules.shared(0, 0, 1), "a real part is a quarter of an even share");
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
