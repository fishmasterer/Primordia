package dev.primordia.core;

import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;

import java.util.Map;

/** Dependency-free checks for the Civilization stage's rules ({@code core.civ}). Run with {@code ./gradlew civTests}. */
public final class CivTests {
    private static int passed, failed;

    public static void main(String[] args) {
        townChestGoods();
        townGoalTracker();
        System.out.println("Civ tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void townChestGoods() {
        check("materials cap is 2 x citizens", TownGoods.dailyCap(Resource.MATERIALS, 20) == 40);
        check("materials cap never under 32, so the first house fits on day one",
                TownGoods.dailyCap(Resource.MATERIALS, 6) == 32 && TownGoods.dailyCap(Resource.MATERIALS, 14) == 32
                        && TownGoods.dailyCap(Resource.MATERIALS, 6) >= dev.primordia.core.civ.TownSteps.FIRST_HOUSE_MATERIALS);
        check("wealth cap is 1 per citizen", TownGoods.dailyCap(Resource.WEALTH, 14) == 14);
        check("the chest makes no food or fuel of its own", TownGoods.dailyCap(Resource.FOOD, 16) == 0 && TownGoods.dailyCap(Resource.FUEL, 16) == 0);
        check("co-op adds 25% per extra player", TownGoods.dailyCap(Resource.WEALTH, 16, 2) == 20 && TownGoods.dailyCap(Resource.WEALTH, 16, 3) == 24);
        check("co-op stops at double", TownGoods.dailyCap(Resource.WEALTH, 16, 5) == 32 && TownGoods.dailyCap(Resource.WEALTH, 16, 8) == 32);
        check("festival food is 120 in tribe food points", TownGoods.FESTIVAL_FOOD == 120);

        var log = new TownGoods.Value(Resource.MATERIALS, 4, 1);
        var emerald = new TownGoods.Value(Resource.WEALTH, 1, TownGoods.EMERALDS_PER_WEALTH);
        check("a stack of 10 logs with room 100 makes 40", TownGoods.convert(log, 10, 100).equals(new TownGoods.Converted(10, 40)));
        check("the last lot may overfill: room 26 takes 7 logs (28)", TownGoods.convert(log, 10, 26).equals(new TownGoods.Converted(7, 28)));
        check("4 emeralds make 1 wealth", TownGoods.convert(emerald, 9, 100).equals(new TownGoods.Converted(8, 2)));
        check("3 emeralds wait", TownGoods.convert(emerald, 3, 100).equals(TownGoods.Converted.NONE));
        check("no room, nothing used", TownGoods.convert(log, 64, 0).equals(TownGoods.Converted.NONE));
        boolean refused;
        try { new TownGoods.Value(Resource.FOOD, 1, 1); refused = false; } catch (IllegalArgumentException e) { refused = true; }
        check("food is not a chest good (it goes to the tribe's store)", refused);

        // 14 citizens, solo: 32 materials at full value (8 logs), then the 14 band at a quarter value: 4 logs make 4,
        // and the last lot overfills it to 16 (16 logs). Then logs wait.
        var in = TownGoods.intake(TownGoods.Ledger.EMPTY, log, 64, 14, 1, 3);
        check("a stack of logs fills the cap, then the quarter band", in.ledger().amount(Resource.MATERIALS) == 32 + 16 && in.itemsUsed() == 8 + 16);
        check("the quarter band is tracked apart from the cap", in.ledger().takenToday(Resource.MATERIALS, 3) == 32
                && in.ledger().overflowToday(Resource.MATERIALS, 3) == 16);
        var again = TownGoods.intake(in.ledger(), log, 64, 14, 1, 3);
        check("past both bands, items wait", again.itemsUsed() == 0);
        var tomorrow = TownGoods.intake(in.ledger(), log, 64, 14, 1, 4);
        check("a new day opens both bands again", tomorrow.ledger().amount(Resource.MATERIALS) == 2 * (32 + 16));
        var gems = TownGoods.intake(TownGoods.Ledger.EMPTY, emerald, 128, 14, 1, 3);
        check("emeralds: 14 wealth, then 14 more at 16 emeralds each is too many for a stack, so 4 more",
                gems.ledger().amount(Resource.WEALTH) == 14 + 4 && gems.itemsUsed() == 56 + 64);

        var l = TownGoods.Ledger.EMPTY.takeIn(Resource.MATERIALS, 30, 3);
        check("taking in counts toward today", l.amount(Resource.MATERIALS) == 30 && l.room(Resource.MATERIALS, 16, 3) == 2);
        check("wealth has its own cap", l.room(Resource.WEALTH, 16, 3) == 16);
        check("a new day resets the intake but keeps the goods", l.room(Resource.MATERIALS, 16, 4) == 32 && l.amount(Resource.MATERIALS) == 30);
        var full = new TownGoods.Ledger(Stockpile.EMPTY.withCap(40).add(Resource.MATERIALS, 38), 5, 0, 0);
        check("the store's cap limits the room too", full.room(Resource.MATERIALS, 100, 5) == 2);
        var spent = l.spend(Map.of(Resource.MATERIALS, 20L));
        check("spending takes all of a cost", spent.amount(Resource.MATERIALS) == 10);
        check("a cost that is short takes nothing", l.spend(Map.of(Resource.WEALTH, 99L)) == l);

        // A farm feeding the chest all day: the bands hold no matter how much arrives.
        var farm = TownGoods.Ledger.EMPTY;
        for (int i = 0; i < 1000; i++) farm = TownGoods.intake(farm, log, 64, 16, 1, 7).ledger();
        check("an automatic farm gives no more than one day's cap plus the quarter band", farm.amount(Resource.MATERIALS) <= 32 + 3 + 16);
    }

    static void townGoalTracker() {
        var fresh = dev.primordia.core.civ.TownSteps.goals(new dev.primordia.core.civ.TownSteps.State(false, 14, 0, 0, 28));
        check("a new town's goal is to fill the Town Chest", fresh.size() == 1 && fresh.get(0).need() == dev.primordia.core.civ.TownSteps.FIRST_HOUSE_MATERIALS);
        var hungry = dev.primordia.core.civ.TownSteps.goals(new dev.primordia.core.civ.TownSteps.State(true, 14, 0, 0, 28));
        check("hunger comes first, and only one goal shows", hungry.size() == 1 && hungry.get(0).text().startsWith("Feed"));
        var stocked = dev.primordia.core.civ.TownSteps.goals(new dev.primordia.core.civ.TownSteps.State(false, 14, 40, 10, 28));
        check("with the house paid for, fill today's intake", stocked.size() == 1 && stocked.get(0).have() == 10 && stocked.get(0).need() == 28);
        check("nothing to nag about once today's intake is full",
                dev.primordia.core.civ.TownSteps.goals(new dev.primordia.core.civ.TownSteps.State(false, 14, 40, 28, 28)).isEmpty());
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
