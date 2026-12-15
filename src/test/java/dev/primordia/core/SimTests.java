package dev.primordia.core;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Economy;
import dev.primordia.core.sim.GroupBook;
import dev.primordia.core.sim.IncomeRule;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.sim.SimGroup;
import dev.primordia.core.sim.SimMember;
import dev.primordia.core.sim.Simulation;
import dev.primordia.core.sim.Stockpile;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Dependency-free checks for off-screen groups and the resource ledger. Run with {@code ./gradlew simTests}. */
public final class SimTests {
    private static int passed, failed;
    static final UUID SPECIES = new UUID(1, 1);

    public static void main(String[] args) {
        stockpileClampsAndSpendsAllOrNothing();
        incomeFollowsRoles();
        surplusHatchesAndHungerDrivesOff();
        tiersNeedPeopleGrowthAndMaterials();
        catchUpIsCappedAndDeterministic();
        advanceHasABudget();
        strongRivalsAbsorbWeakOnes();
        System.out.println("Sim tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static SimGroup tribe(int members, boolean rival, int x) {
        return SimGroup.found(UUID.randomUUID(), "T", Owner.species(SPECIES), SPECIES, "minecraft:overworld", x, 64, 0,
                members, 0, rival, new Random(7));
    }

    static void stockpileClampsAndSpendsAllOrNothing() {
        Stockpile s = Stockpile.EMPTY.add(Resource.FOOD, 5).add(Resource.MATERIALS, 2_000);
        check("adds", s.amount(Resource.FOOD) == 5);
        check("clamps to the cap", s.amount(Resource.MATERIALS) == Stockpile.DEFAULT_CAP);
        check("never below zero", s.add(Resource.FOOD, -50).amount(Resource.FOOD) == 0);
        check("short cost spends nothing", s.take(Map.of(Resource.FOOD, 6L, Resource.MATERIALS, 1L)).isEmpty());
        Stockpile paid = s.take(Map.of(Resource.FOOD, 5L, Resource.MATERIALS, 1L)).orElseThrow();
        check("full cost spends all of it", paid.amount(Resource.FOOD) == 0 && paid.amount(Resource.MATERIALS) == 999);
        check("lower cap clamps", s.withCap(3).amount(Resource.FOOD) == 3);
        check("plus adds stores", s.plus(s).amount(Resource.FOOD) == 10);
        check("round trips through a map", Stockpile.of(s.asMap(), s.cap()).equals(s));
    }

    static void incomeFollowsRoles() {
        SimGroup g = tribe(0, true, 0).withMembers(List.of(
                new SimMember(UUID.randomUUID(), SPECIES, Roles.GATHERER, 1, 0),
                new SimMember(UUID.randomUUID(), SPECIES, Roles.HUNTER, 1, 0),
                new SimMember(UUID.randomUUID(), SPECIES, Roles.BUILDER, 1, 0),
                new SimMember(UUID.randomUUID(), SPECIES, Roles.TRADER, 1, 0)));
        var d = Economy.TRIBE.daily(g);
        check("food: land 2 + gatherer 2 + hunter 3 - 4 eaten", d.get(Resource.FOOD) == 3);
        check("materials: 1 + builder 2", d.get(Resource.MATERIALS) == 3);
        check("wealth from traders", d.get(Resource.WEALTH) == 1);
        check("no fuel at tribe stage", d.get(Resource.FUEL) == 0);
        var custom = new Economy(List.of(new IncomeRule(Resource.FUEL, Roles.TRADER, 0.5, 0, 0)));
        check("fractions round toward zero", custom.daily(g).get(Resource.FUEL) == 0);
    }

    static void surplusHatchesAndHungerDrivesOff() {
        SimGroup fed = tribe(2, true, 0).withStock(Stockpile.EMPTY.add(Resource.FOOD, 100));
        var s = Simulation.day(fed, Economy.TRIBE, new Random(1));
        check("a surplus hatches one member", s.group().population() == 3 && s.report().hatched() == 1);
        check("hatching costs food", s.group().stock().amount(Resource.FOOD) < 100);
        SimGroup starving = tribe(0, true, 0).withMembers(List.of(
                new SimMember(UUID.randomUUID(), SPECIES, Roles.IDLE, 1, 0),
                new SimMember(UUID.randomUUID(), SPECIES, Roles.IDLE, 1, 0),
                new SimMember(UUID.randomUUID(), SPECIES, Roles.IDLE, 1, 0),
                new SimMember(UUID.randomUUID(), SPECIES, Roles.IDLE, 0.2f, 0))).withStock(Stockpile.EMPTY);
        var h = Simulation.day(starving, Economy.TRIBE, new Random(1));
        check("hunger drives one off", h.group().population() == 3 && h.report().lost() == 1);
        check("the weakest one leaves", h.group().members().stream().noneMatch(m -> m.ageDays() == 1 && m.health() < 0.5f));
    }

    static void tiersNeedPeopleGrowthAndMaterials() {
        SimGroup g = tribe(6, true, 0).withTier(0, 25).withStock(Stockpile.EMPTY.add(Resource.FOOD, 500));
        check("no materials, no village", Simulation.day(g, Economy.TRIBE, new Random(1)).group().tier() == 0);
        SimGroup rich = g.withStock(g.stock().add(Resource.MATERIALS, 100));
        var s = Simulation.day(rich, Economy.TRIBE, new Random(1));
        check("camp becomes a village", s.group().tier() == 1 && s.report().tierUps() == 1);
        check("materials are spent", s.group().stock().amount(Resource.MATERIALS) < 100 - 50);
        check("growth resets", s.group().growth() == 0);
    }

    static void catchUpIsCappedAndDeterministic() {
        SimGroup g = tribe(4, true, 0);
        var a = Simulation.catchUp(g, 1_000, Economy.TRIBE, new Random(3));
        var b = Simulation.catchUp(g, 1_000, Economy.TRIBE, new Random(3));
        check("simulates at most the cap", a.report().days() == Simulation.MAX_CATCH_UP_DAYS);
        check("skips the rest", a.report().skipped() == 1_000 - Simulation.MAX_CATCH_UP_DAYS);
        check("ends up current", a.group().lastDay() == 1_000);
        check("same seed, same result", a.group().equals(b.group()));
        check("nothing to do when current", Simulation.catchUp(a.group(), 1_000, Economy.TRIBE, new Random(3)).report().days() == 0);
        check("a group grows over a month", a.group().population() > 4);
    }

    static void advanceHasABudget() {
        GroupBook book = new GroupBook();
        for (int i = 0; i < 50; i++) book.put(tribe(3, true, i * 10_000));
        check("advances only the budget", book.advance(5, 8, Economy.TRIBE, new Random(1)) == 8);
        int current = 0;
        for (SimGroup g : book.all()) if (g.lastDay() == 5) current++;
        check("those 8 are current", current == 8);
        for (int i = 0; i < 10; i++) book.advance(5, 8, Economy.TRIBE, new Random(1));
        boolean all = book.all().stream().allMatch(g -> g.lastDay() == 5);
        check("round-robin reaches every group", all);
        check("nothing left to do", book.advance(5, 8, Economy.TRIBE, new Random(1)) == 0);
    }

    static void strongRivalsAbsorbWeakOnes() {
        GroupBook book = new GroupBook();
        SimGroup big = tribe(6, true, 0).withStock(Stockpile.EMPTY.add(Resource.FOOD, 40));
        SimGroup small = tribe(2, true, 100).withStock(Stockpile.EMPTY.add(Resource.FOOD, 30));
        SimGroup far = tribe(1, true, 5_000);
        SimGroup player = tribe(1, false, 50);
        book.put(big); book.put(small); book.put(far); book.put(player);
        List<UUID> gone = book.absorbRivals(g -> false);
        check("the near weak rival is absorbed", gone.equals(List.of(small.id())));
        SimGroup after = book.find(big.id()).orElseThrow();
        check("its members join", after.population() == 8);
        check("its stores join", after.stock().amount(Resource.FOOD) == 70);
        check("far rivals and player groups stay", book.find(far.id()).isPresent() && book.find(player.id()).isPresent());
        GroupBook shown = new GroupBook();
        shown.put(big); shown.put(small);
        check("a group a player is looking at isn't absorbed", shown.absorbRivals(g -> g.id().equals(small.id())).isEmpty());
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
