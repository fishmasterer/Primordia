package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.Makers;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.Yards;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.Hulks;
import dev.primordia.neoforge.voyage.ShipPlans;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Empire Shipyards and salvage (Shipyard step 4). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class MakerGameTests {
    private MakerGameTests() {}

    private static final ShipLayout DART = ShipLayout.starter(Hull.DART);

    private static Map.Entry<String, EmpireGen.Realm> empire(ServerPlayer p, String maker) {
        return EmpireRealms.realms(p.server).entrySet().stream().filter(e -> Makers.of(e.getValue().empire().trait()).equals(maker)).findFirst().orElseThrow();
    }

    private static void standing(ServerPlayer p, Town t, String empire, int to) {
        Relations.change(p.server, Side.town(t.id()), Empire.side(empire), to - Empires.relation(p.server, t.id(), empire).meter());
    }

    /** An empty pack, and this much money. */
    private static void money(ServerPlayer p, int n) {
        p.getInventory().clearContent();
        Money.pay(p, Money.balance(p), "test");
        Money.earn(p, n, "test");
    }

    /** Scholars and Builders sell Monoliths at any standing short of war, and nobody else does. */
    @GameTest(template = "floor", batch = "makers_yard", timeoutTicks = 100, skyAccess = true)
    public static void someEmpiresSellMonoliths(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            int price = dev.primordia.core.voyage.EmpireRules.MONOLITH_PRICE;
            for (var e : EmpireRealms.realms(p.server).entrySet()) {
                String place = EmpireLand.STAR + e.getValue().home();
                boolean sells = dev.primordia.core.voyage.EmpireRules.sellsMonoliths(e.getValue().empire().trait());
                helper.assertTrue(Empires.screen(p, place).getCompound("Yard").contains("Monolith") == sells, "Offered by " + e.getValue().empire().trait() + ": " + sells);
            }
            var scholar = EmpireRealms.realms(p.server).entrySet().stream().filter(e -> e.getValue().empire().trait().equals("scholar")).findFirst().orElseThrow();
            var trader = EmpireRealms.realms(p.server).entrySet().stream().filter(e -> e.getValue().empire().trait().equals("trader")).findFirst().orElseThrow();
            String place = EmpireLand.STAR + scholar.getValue().home();
            money(p, price - 1);
            helper.assertTrue(!Empires.act(p, place, "monolith", "", false), "Not for less");
            money(p, price + 10);
            helper.assertTrue(!Empires.act(p, EmpireLand.STAR + trader.getValue().home(), "monolith", "", false), "Traders have none");
            helper.assertTrue(Empires.act(p, place, "monolith", "", false) && Money.balance(p) == 10 && p.getInventory().countItem(Voyage.MONOLITH_ITEM.get()) == 1, "Sold");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "makers_yard", timeoutTicks = 100, skyAccess = true)
    public static void anEmpiresYardSellsLicencesAndShips(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            var d = Voyage.Data.get(p.server);
            var choir = empire(p, "choir");
            String id = choir.getKey(), place = EmpireLand.STAR + choir.getValue().home();
            standing(p, y.town, id, 10);
            money(p, 400);
            helper.assertTrue(!Empires.act(p, place, "licence", "choir_tank", false) && Money.balance(p) == 400, "No licence at a standing of 10");
            ShipLayout to = DART;
            Placed tank = DART.of(ModuleKind.CELL).stream().filter(m -> m.id().equals("tank")).findFirst().orElseThrow();
            to = to.place(new Placed("choir_tank", tank.x(), tank.y(), tank.z()));
            y.pay(to);
            helper.assertTrue(!y.refit(to), "And without it the module can't be built");
            money(p, 400);
            standing(p, y.town, id, 25);
            helper.assertTrue(!Empires.act(p, place, "licence", "exchange_hold", false) && !Empires.act(p, place, "licence", "gloam_tank", false)
                    && !Empires.act(p, place, "licence", "tank", false), "Only what they make");
            helper.assertTrue(Empires.act(p, place, "licence", "choir_tank", false) && Money.balance(p) == 400 - Yards.LICENCE, "Sold at 25");
            helper.assertTrue(!Empires.act(p, place, "licence", "choir_tank", false) && Money.balance(p) == 400 - Yards.LICENCE, "Once");
            helper.assertTrue(d.drives(p.getUUID()).contains("maker:choir:tank"), "It is a find like any other");
            helper.assertTrue(Empires.screen(p, place).getCompound("Yard").getList("Modules", 10).size() == 5, "The hail screen lists the line");
            p.getInventory().clearContent();
            TownGameTests.give(p, ShipCost.refit(DART, to).pay());
            helper.assertTrue(y.refit(to), "Then it is built for its items");

            money(p, 400);
            var offers = Yards.offers(p.server.overworld().getSeed(), id, "choir", choir.getValue().empire().colour());
            helper.assertTrue(!Empires.act(p, place, "buyship", "2", false), "No class B ship at rank 1");
            helper.assertTrue(!Empires.act(p, place, "buyship", "7", false) && !Empires.act(p, place, "buyship", "x", false), "Nor one they don't have");
            helper.assertTrue(Empires.act(p, place, "buyship", "0", false) && Money.balance(p) == 400 - Yards.SHIP, "A ship is bought");
            helper.assertTrue(Hangars.forTestsAway(p.server, p.getUUID()).equals(List.of(offers.get(0))), "It waits in the hangar");
            helper.assertTrue(p.getInventory().items.stream().anyMatch(s -> ShipPlans.read(s).equals(java.util.Optional.of(offers.get(0)))), "With its plan");
            helper.assertTrue(d.drives(p.getUUID()).containsAll(Yards.licences(offers.get(0))), "And its licences");
            helper.assertTrue(Empires.act(p, place, "buyship", "1", false) && !Empires.act(p, place, "buyship", "0", false), "Until the hangar is full");
            p.getInventory().clearContent();
            int at = Hangars.forTestsAway(p.server, p.getUUID()).indexOf(offers.get(0));
            helper.assertTrue(Hangars.swap(p, y.pad, at, offers.get(0).encode()), "It comes out");
            var r = d.ship(p.getUUID()).orElseThrow();
            helper.assertTrue(r.owed().equals(ShipCost.of(offers.get(0))) && r.energy() == r.stats().tank(), "Full, and owing all of it");
            Placed fin = offers.get(0).modules().stream().filter(m -> m.id().equals("fin")).findFirst().orElseThrow();
            helper.assertTrue(y.refit(offers.get(0).remove(fin)) && p.getInventory().isEmpty(), "What comes off pays what it owes");
            helper.assertTrue(Hangars.swap(p, y.pad, Hangars.forTestsAway(p.server, p.getUUID()).indexOf(to), to.encode()), "Away again");
            int row = Hangars.forTestsAway(p.server, p.getUUID()).indexOf(offers.get(0).remove(fin));
            helper.assertTrue(Hangars.scrap(p, y.pad, row, offers.get(0).remove(fin).encode()) && p.getInventory().isEmpty(), "And scrapped it pays nothing");

            var gloam = Empires.core().orElseThrow();
            helper.assertTrue(Empires.screen(p, place).getCompound("Yard").getList("Ships", 10).size() == 3 && Makers.of(gloam.getValue().trait()).equals("gloam"), "The Gloam's line is theirs");
            for (String m : Makers.line("gloam")) for (String e : EmpireRealms.realms(p.server).keySet())
                helper.assertTrue(!Empires.act(p, EmpireLand.STAR + EmpireRealms.realms(p.server).get(e).home(), "licence", m, false), "Which nobody sells");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** A Builder or Warden empire licenses the climate tools below the rank that opens them, to a town it likes. */
    @GameTest(template = "floor", batch = "makers_tools", timeoutTicks = 100, skyAccess = true)
    public static void aWardenOrBuilderEmpireSellsClimateToolsSooner(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            var realms = EmpireRealms.realms(p.server);
            var seller = realms.entrySet().stream().filter(e -> !Yards.tools(e.getValue().empire().trait()).isEmpty()).findFirst().orElseThrow();
            var other = empire(p, "choir");
            String id = seller.getKey(), place = EmpireLand.STAR + seller.getValue().home(), tool = ShipPart.CLOUD_SEEDER.id;
            ShipLayout to = DART.with(ShipPart.CLOUD_SEEDER);
            y.pay(to);
            helper.assertTrue(!y.refit(to), "At rank 1 the tool can't be fitted");
            money(p, 100);
            dev.primordia.neoforge.voyage.EmpireHails.forTestsDealt(p.server, y.town.id(), id); // today's hello is had
            standing(p, y.town, id, Yards.TOOL_STANDING - 1);
            helper.assertTrue(!Empires.act(p, place, "licence", tool, false) && Money.balance(p) == 100, "They want to know you first");
            standing(p, y.town, id, Yards.TOOL_STANDING);
            standing(p, y.town, other.getKey(), 60);
            helper.assertTrue(!Empires.act(p, EmpireLand.STAR + other.getValue().home(), "licence", tool, false), "Other empires don't sell it");
            helper.assertTrue(!Empires.act(p, place, "licence", ShipPart.SEEKER.id, false), "Nor do these sell a weapon");
            helper.assertTrue(Empires.screen(p, place).getCompound("Yard").getList("Tools", 10).size() == Yards.TOOLS.size(), "The hail screen lists them all");
            helper.assertTrue(Empires.act(p, place, "licence", tool, false) && Money.balance(p) == 100 - Yards.TOOL_LICENCE, "Sold");
            helper.assertTrue(!Empires.act(p, place, "licence", tool, false) && Money.balance(p) == 100 - Yards.TOOL_LICENCE, "Once");
            y.pay(to);
            helper.assertTrue(y.refit(to), "And now it is fitted, for its items");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** An AI ship is a real ship with a mind (B1 step 2): a raised shield that refills, knocked engines slow it, it runs when beaten. */
    @GameTest(template = "floor", batch = "makers_hulk", timeoutTicks = 100, skyAccess = true)
    public static void aCorsairFightsLikeAShip(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            var spot = y.pad.above(8);
            Voids.CorsairEntity c = Voids.forTestsCorsair(y.level, spot);
            helper.assertTrue(c.wardUp() && c.shieldPool() == c.shieldMax() && c.shieldMax() > 0, "Its Ward is up and full");
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(p), dev.primordia.core.voyage.ShipPart.BEAM), 10);
            helper.assertTrue(c.shieldPool() < c.shieldMax() && c.getHealth() == c.getMaxHealth(), "A beam takes its pool first");
            float pool = c.shieldPool();
            Voids.forTestsThink(c, 3);
            helper.assertTrue(c.shieldPool() == pool, "No refill while the fight is hot");
            Voids.forTestsThink(c, 8);
            helper.assertTrue(c.shieldPool() > pool, "It refills once quiet");
            for (int i = 0; i < 3; i++) c.knock(dev.primordia.core.voyage.ship.PowerSystem.ENGINES);
            helper.assertTrue(c.powered().speed() < 1 || c.knocked(dev.primordia.core.voyage.ship.PowerSystem.ENGINES) > 0, "Its engines can be knocked out");
            // Beaten, with a friend near so it doesn't strike, it runs; spooled up, it jumps away.
            Voids.CorsairEntity friend = Voids.forTestsCorsair(y.level, spot.east(4));
            c.setHealth(c.getMaxHealth() * 0.2f);
            p.teleportTo(spot.getX() + 6, spot.getY(), spot.getZ());
            Voids.forTestsThink(c, dev.primordia.core.voyage.fight.ShipMind.THINK_SECONDS);
            helper.assertTrue(c.isRemoved() || c.stance() == dev.primordia.core.voyage.fight.ShipMind.Stance.RUN, "At 20% hull a fighter runs: " + c.stance());
            Voids.forTestsThink(c, dev.primordia.core.voyage.fight.ShipMind.SPOOL_SECONDS + 2);
            helper.assertTrue(c.isRemoved(), "Spooled up, it jumps away");
            friend.discard();
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Aimed fire (B1 step 3): marked and aimed at a system, a hit that gets through takes a pip from it and does half to the hull. */
    @GameTest(template = "floor", batch = "makers_hulk", timeoutTicks = 100, skyAccess = true)
    public static void aimedFireStopsAShip(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            helper.assertTrue(p.startRiding(y.ship, true), "Aboard");
            var spot = y.pad.above(10);
            Voids.CorsairEntity c = Voids.forTestsCorsair(y.level, spot);
            c.setWard(false);
            var shot = new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(p), dev.primordia.core.voyage.ShipPart.PULSE_CANNON);
            float was = c.getHealth();
            c.hurt(shot, 7);
            float plain = was - c.getHealth();
            helper.assertTrue(plain > 7, "Unaimed, a pulse does its full hull damage: " + plain);
            c.invulnerableTime = 0;
            dev.primordia.neoforge.voyage.Marks.forTestsSet(y.ship, c, dev.primordia.core.voyage.fight.AimRules.Aim.ENGINES);
            was = c.getHealth();
            int knocked = c.knocked(dev.primordia.core.voyage.ship.PowerSystem.ENGINES);
            c.hurt(shot, 7);
            float aimed = was - c.getHealth();
            helper.assertTrue(Math.abs(aimed - plain / 2) < 0.01, "Aimed at a system, half: " + aimed + " of " + plain);
            helper.assertTrue(c.knocked(dev.primordia.core.voyage.ship.PowerSystem.ENGINES) == knocked + 1, "And always a pip from the engines");
            c.invulnerableTime = 0;
            dev.primordia.neoforge.voyage.Marks.forTestsSet(y.ship, c, dev.primordia.core.voyage.fight.AimRules.Aim.WEAPONS);
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(p), dev.primordia.core.voyage.ShipPart.STATIC_LANCE), 1);
            helper.assertTrue(c.knocked(dev.primordia.core.voyage.ship.PowerSystem.WEAPONS) == 1, "The lance takes a pip from what it is aimed at");
            // A player's ship can be marked, never aimed at in its systems.
            dev.primordia.neoforge.voyage.ShipEntity other = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(TestPlayers.mock(helper), y.level, y.pad.above(20).east(8), ShipLayout.starter(Hull.DART));
            dev.primordia.neoforge.voyage.Marks.forTestsSet(y.ship, other, dev.primordia.core.voyage.fight.AimRules.Aim.ENGINES);
            helper.assertTrue(dev.primordia.neoforge.voyage.Marks.of(y.ship).orElseThrow().aim() == dev.primordia.core.voyage.fight.AimRules.Aim.HULL
                    && dev.primordia.neoforge.voyage.Marks.aimOf(p, other) == dev.primordia.core.voyage.fight.AimRules.Aim.HULL, "A player's ship is only marked");
            other.discard();
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /**
     * Adrift and terms (B1 step 4): engines out with the shield up, it limps; with the shield down too, it is adrift. The
     * team that stopped it holds the claim, a player's ship is never adrift, terms pay once and the ship leaves
     * unhittable, and an adrift ship left alone mends and goes after 3 minutes.
     */
    @GameTest(template = "floor", batch = "makers_adrift", timeoutTicks = 100, skyAccess = true)
    public static void aStoppedShipGoesAdriftForTerms(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            var E = dev.primordia.core.voyage.ship.PowerSystem.ENGINES;
            var lance = new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(p), dev.primordia.core.voyage.ShipPart.STATIC_LANCE);
            Voids.CorsairEntity c = Voids.forTestsCorsair(y.level, y.pad.above(8));
            for (int i = 0; i < 6 && c.knocked(E) < Math.max(1, c.powerWanted().of(E)); i++) c.hurt(lance, 1);
            helper.assertTrue(c.wardUp() && c.shieldPool() > 0 && !c.adrift() && !c.gaveUp(), "Engines out with its shield up: it limps, not adrift");
            Voids.forTestsEmptyShield(c);
            c.hurt(lance, 1);
            helper.assertTrue(c.adrift() && !c.gaveUp(), "Shield down too: adrift, its cargo kept for terms");
            helper.assertTrue(c.claimHolder().isPresent(), "The team that stopped it holds the claim");

            // Another team can't take terms while the claim is held.
            ServerPlayer other = TestPlayers.mock(helper);
            other.teleportTo(p.getX(), p.getY(), p.getZ());
            int otherWas = Money.balance(other);
            helper.assertTrue(!c.takeTerms(other) && Money.balance(other) == otherWas, "Another team is refused");

            // Terms pay once, and it leaves where nothing can hit it.
            int was = Money.balance(p);
            helper.assertTrue(c.takeTerms(p) && Money.balance(p) > was, "Cargo for passage pays the strongbox: " + (Money.balance(p) - was));
            var cases = y.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(4));
            helper.assertTrue(!cases.isEmpty(), "And half its cargo drops in cases");
            cases.forEach(net.minecraft.world.entity.Entity::discard);
            int paid = Money.balance(p);
            helper.assertTrue(!c.takeTerms(p) && Money.balance(p) == paid, "Terms pay once");
            float hull = c.getHealth();
            c.invulnerableTime = 0;
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(p), dev.primordia.core.voyage.ShipPart.PULSE_CANNON), 20);
            helper.assertTrue(c.leaving() && !c.adrift() && c.getHealth() == hull, "Leaving, it can't be hit");
            Voids.forTestsThink(c, dev.primordia.core.voyage.fight.AdriftRules.PASSAGE_SECONDS);
            helper.assertTrue(c.isRemoved(), "And it is gone once its passage is over");

            // Left alone, an adrift ship mends and goes after 3 minutes.
            Voids.CorsairEntity d = Voids.forTestsCorsair(y.level, y.pad.above(8).east(6));
            for (int i = 0; i < 6 && d.knocked(E) < Math.max(1, d.powerWanted().of(E)); i++) d.hurt(lance, 1);
            Voids.forTestsEmptyShield(d);
            Voids.forTestsSecond(d);
            helper.assertTrue(d.adrift(), "Adrift on its next second");
            Voids.forTestsThink(d, dev.primordia.core.voyage.fight.AdriftRules.ADRIFT_SECONDS - 2);
            helper.assertTrue(d.adrift() && !d.isRemoved() && d.knocked(E) > 0, "Still adrift, its engines still out");
            Voids.forTestsThink(d, 2);
            helper.assertTrue(d.isRemoved(), "Then it mends and goes");

            // A player's ship is never adrift, even with its engines out and its shield empty.
            dev.primordia.neoforge.voyage.ShipEntity mine = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(TestPlayers.mock(helper), y.level, y.pad.above(20).east(8), ShipLayout.starter(Hull.DART));
            for (int i = 0; i < 6; i++) mine.knock(E);
            Voids.forTestsEmptyShield(mine);
            mine.hurt(lance, 1);
            helper.assertTrue(!mine.adrift(), "A player's ship is never adrift");
            mine.discard();
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Two players' shots in the same moment both land on an AI ship; one player's second shot within 10 ticks doesn't. */
    @GameTest(template = "floor", batch = "makers_coop", timeoutTicks = 100, skyAccess = true)
    public static void twoPlayersShotsBothLand(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        try {
            ServerPlayer a = y.p, b = TestPlayers.mock(helper);
            Voids.CorsairEntity c = Voids.forTestsCorsair(y.level, y.pad.above(8));
            Voids.forTestsEmptyShield(c);
            var P = dev.primordia.core.voyage.ShipPart.PULSE_CANNON;
            float was = c.getHealth();
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(a), P), 5);
            float one = was - c.getHealth();
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(b), P), 5);
            float two = was - c.getHealth();
            helper.assertTrue(one > 0 && Math.abs(two - 2 * one) < 0.01, "Both players' hits land: " + one + " then " + two);
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(a), P), 5);
            helper.assertTrue(Math.abs(was - c.getHealth() - two) < 0.01, "One player's second hit at once doesn't");
            c.discard();
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Terms split the strongbox evenly between the claiming town's players near the ship (design 4.9), whoever clicks. */
    @GameTest(template = "floor", batch = "makers_adrift_town", timeoutTicks = 100, skyAccess = true)
    public static void termsSplitTheStrongboxInATown(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        ServerPlayer mate = TestPlayers.mock(helper);
        mate.teleportTo(p.getX(), p.getY(), p.getZ());
        var town = y.town;
        try {
            dev.primordia.neoforge.team.Teams.offer(p, mate);
            dev.primordia.neoforge.team.Teams.offer(mate, p);
            helper.assertTrue(dev.primordia.neoforge.civ.Towns.teamTown(mate).map(t -> t.id().equals(town.id())).orElse(false), "Both of one town");
            var E = dev.primordia.core.voyage.ship.PowerSystem.ENGINES;
            var lance = new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(p), dev.primordia.core.voyage.ShipPart.STATIC_LANCE);
            Voids.CorsairEntity c = Voids.forTestsCorsair(y.level, y.pad.above(8));
            for (int i = 0; i < 6 && c.knocked(E) < Math.max(1, c.powerWanted().of(E)); i++) c.hurt(lance, 1);
            Voids.forTestsEmptyShield(c);
            c.hurt(lance, 1);
            helper.assertTrue(c.adrift() && c.claimHolder().orElse("").equals(town.id().toString()), "Adrift, the town holds the claim");
            int a = Money.balance(p), b = Money.balance(mate);
            helper.assertTrue(c.takeTerms(mate), "A townmate who didn't stop it may take its terms");
            int ga = Money.balance(p) - a, gb = Money.balance(mate) - b;
            helper.assertTrue(ga > 0 && gb > 0 && Math.abs(ga - gb) <= 1, "The strongbox is split evenly: " + ga + " and " + gb);
            c.discard();
        } finally {
            dev.primordia.neoforge.team.Teams.leave(mate);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Spore's money drop: a downed Corsair sometimes pays its killer a little, by its kind's chance. */
    @GameTest(template = "floor", batch = "makers_hulk", timeoutTicks = 100, skyAccess = true)
    public static void aDownedShipMayDropMoney(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            var spot = y.pad.above(6);
            int was = Money.balance(p);
            Voids.forTestsDropChance = 0.0;
            Voids.forTestsCorsair(y.level, spot).hurt(y.level.damageSources().playerAttack(p), 1000);
            helper.assertTrue(Money.balance(p) == was, "Most times nothing");
            Voids.forTestsDropChance = 1.0;
            Voids.CorsairEntity c = Voids.forTestsCorsair(y.level, spot);
            helper.assertTrue(c.kind() == dev.primordia.core.voyage.fight.ShipKind.FIGHTER, "Corsairs are fighters");
            c.hurt(y.level.damageSources().playerAttack(p), 1000);
            int got = Money.balance(p) - was;
            helper.assertTrue(got >= dev.primordia.core.voyage.fight.DropRules.least(c.kind(), 0)
                    && got <= dev.primordia.core.voyage.fight.DropRules.most(c.kind(), dev.primordia.core.voyage.fight.DropRules.MAX_STEP), "A little money, to the killer: " + got);
            int before = Money.balance(p);
            Voids.forTestsCorsair(y.level, spot).hurt(y.level.damageSources().generic(), 1000);
            helper.assertTrue(Money.balance(p) == before, "Nobody's kill pays nobody");
        } finally {
            Voids.forTestsDropChance = 0.0;
            y.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "makers_hulk", timeoutTicks = 100, skyAccess = true)
    public static void aHulkIsClaimedOrStripped(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p, stranger = TestPlayers.mock(helper);
        try {
            var d = Voyage.Data.get(p.server);
            var spot = y.pad.above(6);
            Voids.CorsairEntity c = Voids.forTestsCorsair(y.level, spot);
            c.hurt(y.level.damageSources().playerAttack(p), 1000);
            helper.assertTrue(hulks(y).isEmpty(), "Most break up");
            Hulks.forTestsChance = 1.0;
            c = Voids.forTestsCorsair(y.level, spot);
            c.hurt(y.level.damageSources().playerAttack(p), 1000);
            helper.assertTrue(hulks(y).size() == 1, "Some are left adrift");
            Hulks.HulkEntity h = hulks(y).get(0);
            ShipLayout l = h.design();
            helper.assertTrue(l.equals(c.design()) && !Yards.licences(l).isEmpty(), "As they were");
            helper.assertTrue(!h.hurt(y.level.damageSources().playerAttack(p), 50) && !p.startRiding(h), "Nothing harms it and nobody flies it");
            stranger.teleportTo(h.getX(), h.getY(), h.getZ() + 3);
            helper.assertTrue(!Hulks.decide(stranger, h.getId(), true) && h.isAlive(), "Only whoever beat it decides");
            p.teleportTo(h.getX() + 60, h.getY(), h.getZ());
            helper.assertTrue(!Hulks.decide(p, h.getId(), true), "From close by");
            p.teleportTo(h.getX(), h.getY(), h.getZ() + 3);
            helper.assertTrue(Hulks.decide(p, h.getId(), true) && h.isRemoved() && !Hulks.decide(p, h.getId(), false), "Claimed, once");
            helper.assertTrue(Hangars.forTestsAway(p.server, p.getUUID()).equals(List.of(l)), "It is in the hangar");
            p.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5);
            p.getInventory().clearContent();
            helper.assertTrue(Hangars.swap(p, y.pad, 0, l.encode()) && Voyage.forTestsBody(p).orElseThrow().crippled(), "Out on the pad, crippled");
            helper.assertTrue(d.ship(p.getUUID()).orElseThrow().owed().equals(ShipCost.of(l)), "Nobody paid for it, so it owes all it is made of");
            Voyage.forTestsSecond(y.level, Voyage.forTestsBody(p).orElseThrow());
            helper.assertTrue(Voyage.forTestsBody(p).orElseThrow().getHealth() > 1.5, "And the pad mends it");

            // With the hangar full it can only be stripped.
            while (Hangars.forTestsAway(p.server, p.getUUID()).size() < 2) {
                TownGameTests.give(p, ShipCost.of(DART));
                helper.assertTrue(Voyage.build(p, y.pad, p.getUUID(), DART.encode(), true), "Another ship");
            }
            c = Voids.forTestsCorsair(y.level, spot);
            c.hurt(y.level.damageSources().playerAttack(p), 1000);
            h = hulks(y).get(0);
            p.teleportTo(h.getX(), h.getY(), h.getZ() + 3);
            helper.assertTrue(!Hulks.decide(p, h.getId(), true) && h.isAlive(), "No room for it");
            var had = new HashSet<>(d.drives(p.getUUID()));
            String teaches = Yards.teaches(h.design(), Voyage.found(p)).orElseThrow();
            helper.assertTrue(Hulks.decide(p, h.getId(), false) && h.isRemoved(), "Stripped");
            had.add(Modules.get(teaches).orElseThrow().unlock());
            helper.assertTrue(had.equals(d.drives(p.getUUID())), "It taught one module");

            // The first Gloam ship is always left.
            Hulks.forTestsChance = 0.0;
            p.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5);
            helper.assertTrue(Voids.forTestsGloam(p, 2) == 2, "Two Gloam ships");
            for (var g : y.level.getEntitiesOfClass(Voids.CorsairEntity.class, new AABB(y.pad).inflate(60))) g.hurt(y.level.damageSources().playerAttack(p), 1000);
            var left = y.level.getEntitiesOfClass(Hulks.HulkEntity.class, new AABB(y.pad).inflate(60));
            helper.assertTrue(left.size() == 1 && left.get(0).design().modules().stream().anyMatch(m -> m.id().startsWith("gloam_")), "The first of them, and only that");
            p.teleportTo(left.get(0).getX(), left.get(0).getY(), left.get(0).getZ() + 3);
            helper.assertTrue(Hulks.decide(p, left.get(0).getId(), false) && d.drives(p.getUUID()).stream().anyMatch(f -> f.startsWith("maker:gloam:")), "It teaches what nobody sells");
        } finally {
            Hulks.forTestsChance = 0.0;
            y.level.getEntitiesOfClass(Hulks.HulkEntity.class, new AABB(y.pad).inflate(80)).forEach(net.minecraft.world.entity.Entity::discard);
            y.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(y.pad).inflate(80)).forEach(net.minecraft.world.entity.Entity::discard);
            y.cleanUp();
        }
        helper.succeed();
    }

    private static List<Hulks.HulkEntity> hulks(ShipyardGameTests.Yard y) {
        return y.level.getEntitiesOfClass(Hulks.HulkEntity.class, new AABB(y.pad).inflate(30), h -> !h.isRemoved());
    }
}
