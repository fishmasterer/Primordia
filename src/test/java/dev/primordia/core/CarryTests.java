package dev.primordia.core;

import dev.primordia.core.civ.war.CarryRules;
import dev.primordia.core.civ.war.CarryRules.Carriers;
import dev.primordia.core.civ.war.Fare;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;

/** What a party can carry ({@link CarryRules}), against Bannerlord's own sums. */
final class CarryTests {
    private CarryTests() {}

    private static void check(String name, boolean ok) {
        CivTests.check("carry: " + name, ok);
    }

    private static boolean about(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    static void run() {
        long s = CarryRules.STACK, cap = CarryRules.capacity(new Carriers(38, 2, 1, 0, 2), 0);
        check("38 troops, a player, a hero, a Hauler and two donkeys carry 55 stacks", cap == 55 * s);
        check("a talent adds only to what Haulers and pack animals carry", CarryRules.capacity(new Carriers(38, 2, 1, 0, 2), 0.2) == 58 * s);
        check("a stack weighs a stack, whatever its size",
                CarryRules.weight(64, 64) == s && CarryRules.weight(16, 16) == s && CarryRules.weight(1, 1) == s && CarryRules.weight(99, 99) == s);
        check("an odd size of stack never makes anything free", CarryRules.weight(1, 7) * 7 >= s && CarryRules.weight(1, 1_000_000) > 0);
        check("a full load takes 2 in 100", about(CarryRules.pace(cap, cap, 0), 0.98) && about(CarryRules.pace(0, cap, 0), 1));
        check("twice of it takes 40 more, and 32 with the talent", about(CarryRules.pace(2 * cap, cap, 0), 0.58) && about(CarryRules.pace(2 * cap, cap, 0.2), 0.66));
        check("whoever lost their troops still moves", CarryRules.pace(cap, s, 0) == CarryRules.SLOWEST && CarryRules.pace(s, 0, 0) == CarryRules.SLOWEST);
        check("nothing more fits at twice the load", CarryRules.room(2 * cap, cap, 64) == 0 && CarryRules.room(3 * cap, cap, 64) == 0);
        check("up to there it does", CarryRules.room(cap, cap, 64) == 55 * 64 && CarryRules.room(2 * cap - s, cap, 1) == 1 && CarryRules.room(2 * cap - s + 1, cap, 1) == 0);
        check("an animal for each troop costs nothing, twice as many 30 in 100", CarryRules.herd(10, 10) == 1 && about(CarryRules.herd(20, 10), 0.7));
        check("and never more than 80", about(CarryRules.herd(100, 1), 0.2));
        check("each kind of food lifts morale, but nobody cheers while hungry", Fare.morale(0, 0) == 0 && Fare.morale(5, 0) == 10 && Fare.morale(5, 1) == 0);
        Roster some = Roster.NONE.with(Squad.levies(new java.util.UUID(9, 1), 12, new java.util.UUID(9, 2), new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, new java.util.UUID(9, 3))));
        check("and it is a reason of its own", RosterRules.reasons(some, 30, 0, 0, 0, 3).contains(new RosterRules.Reason("fare", 6)) && RosterRules.reasons(some, 30, 0, 0).size() == 1);
        check("three kinds teach a little, five more", Fare.lesson(2, 30, true) == 0 && Fare.lesson(3, 30, true) == Fare.LESSON && Fare.lesson(5, 30, true) == 3 * Fare.LESSON);
        check("but not at home, nor with a handful", Fare.lesson(5, 30, false) == 0 && Fare.lesson(5, 7, true) == 0 && Fare.lesson(5, 8, true) > 0);
        check("one item for each squad or part of one", Fare.helping(3) == 1 && Fare.helping(8) == 1 && Fare.helping(9) == 2 && Fare.helping(100) == 13);
        check("part of a stack is shown as one", CarryRules.stacks(1) == 1 && CarryRules.stacks(s) == 1 && CarryRules.stacks(0) == 0);
    }
}
