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
        check("materials cap is 2 x citizens", TownGoods.dailyCap(Resource.MATERIALS, 16) == 32);
        check("wealth cap is citizens / 2", TownGoods.dailyCap(Resource.WEALTH, 16) == 8 && TownGoods.dailyCap(Resource.WEALTH, 15) == 7);
        check("the chest makes no food or fuel of its own", TownGoods.dailyCap(Resource.FOOD, 16) == 0 && TownGoods.dailyCap(Resource.FUEL, 16) == 0);
        check("no citizens, no intake", TownGoods.dailyCap(Resource.MATERIALS, 0) == 0);

        var log = new TownGoods.Value(Resource.MATERIALS, 4, 1);
        var emerald = new TownGoods.Value(Resource.WEALTH, 1, TownGoods.EMERALDS_PER_WEALTH);
        check("a stack of 10 logs with room 100 makes 40", TownGoods.convert(log, 10, 100).equals(new TownGoods.Converted(10, 40)));
        check("logs stop at the room, in whole logs", TownGoods.convert(log, 10, 30).equals(new TownGoods.Converted(7, 28)));
        check("4 emeralds make 1 wealth", TownGoods.convert(emerald, 9, 100).equals(new TownGoods.Converted(8, 2)));
        check("3 emeralds wait", TownGoods.convert(emerald, 3, 100).equals(TownGoods.Converted.NONE));
        check("no room, nothing used", TownGoods.convert(log, 64, 0).equals(TownGoods.Converted.NONE));
        boolean refused;
        try { new TownGoods.Value(Resource.FOOD, 1, 1); refused = false; } catch (IllegalArgumentException e) { refused = true; }
        check("food is not a chest good (it goes to the tribe's store)", refused);

        var l = TownGoods.Ledger.EMPTY;
        check("a fresh ledger has the full day's room", l.room(Resource.MATERIALS, 16, 3) == 32 && l.room(Resource.WEALTH, 16, 3) == 8);
        l = l.takeIn(Resource.MATERIALS, 30, 3);
        check("taking in counts toward today", l.amount(Resource.MATERIALS) == 30 && l.room(Resource.MATERIALS, 16, 3) == 2);
        check("wealth has its own cap", l.room(Resource.WEALTH, 16, 3) == 8);
        check("a new day resets the intake but keeps the goods", l.room(Resource.MATERIALS, 16, 4) == 32 && l.amount(Resource.MATERIALS) == 30);
        l = l.takeIn(Resource.WEALTH, 2, 4);
        check("yesterday's materials don't count on a new day", l.takenToday(Resource.MATERIALS, 4) == 0 && l.takenToday(Resource.WEALTH, 4) == 2);
        var full = new TownGoods.Ledger(Stockpile.EMPTY.withCap(40).add(Resource.MATERIALS, 38), 5, 0, 0);
        check("the store's cap limits the room too", full.room(Resource.MATERIALS, 100, 5) == 2);
        var spent = l.spend(Map.of(Resource.MATERIALS, 20L));
        check("spending takes all of a cost", spent.amount(Resource.MATERIALS) == 10);
        check("a cost that is short takes nothing", l.spend(Map.of(Resource.WEALTH, 99L)) == l);

        // A farm feeding the chest all day: the cap holds no matter how much arrives.
        var farm = TownGoods.Ledger.EMPTY;
        for (int i = 0; i < 1000; i++) {
            var c = TownGoods.convert(log, 64, farm.room(Resource.MATERIALS, 16, 7));
            farm = farm.takeIn(Resource.MATERIALS, c.added(), 7);
        }
        check("an automatic farm gives no more than one day's cap", farm.amount(Resource.MATERIALS) <= 32 && farm.amount(Resource.MATERIALS) >= 29);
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
