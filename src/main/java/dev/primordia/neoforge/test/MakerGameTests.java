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
import dev.primordia.core.voyage.fight.CrewPlan;
import dev.primordia.neoforge.voyage.PrizeCrew;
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

    /** Captain's gear (Spore parity F2) from an empire: a tier at a time, for money and standing, and never the third. */
    @GameTest(template = "floor", batch = "makers_gear", timeoutTicks = 100, skyAccess = true)
    public static void empiresSellCaptainsGear(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            var seller = EmpireRealms.realms(p.server).entrySet().stream().filter(e -> dev.primordia.core.voyage.GearRules.soldBy(e.getValue().empire().trait()).isPresent()).findFirst().orElseThrow();
            String id = seller.getKey(), place = EmpireLand.STAR + seller.getValue().home();
            var kind = dev.primordia.core.voyage.GearRules.soldBy(seller.getValue().empire().trait()).orElseThrow();
            dev.primordia.neoforge.voyage.EmpireHails.forTestsDealt(p.server, y.town.id(), id);
            int one = dev.primordia.core.voyage.GearRules.price(1), two = dev.primordia.core.voyage.GearRules.price(2);
            money(p, one + two);
            p.getInventory().clearContent();
            standing(p, y.town, id, dev.primordia.core.voyage.GearRules.standing(1) - 1);
            helper.assertTrue(!Empires.act(p, place, "licence", "gear:", false) && Money.balance(p) == one + two, "They want to know you first");
            standing(p, y.town, id, dev.primordia.core.voyage.GearRules.standing(2));
            helper.assertTrue(Empires.screen(p, place).getCompound("Yard").getList("Gear", 10).size() == 1, "One kind each");
            helper.assertTrue(Empires.act(p, place, "licence", "gear:", false) && Money.balance(p) == two, "Sold");
            helper.assertTrue(Empires.act(p, place, "licence", "gear:", false) && Money.balance(p) == 0, "Then the next tier");
            var held = p.getInventory().items.stream().flatMap(s -> dev.primordia.neoforge.voyage.CaptainGear.piece(s).stream()).toList();
            helper.assertTrue(held.size() == 1 && held.getFirst().kind() == kind && held.getFirst().tier() == 2, "The one they had is the better one now: " + held);
            Money.earn(p, 500, "test");
            helper.assertTrue(!Empires.act(p, place, "licence", "gear:", false) && Money.balance(p) == 500, "The third is only earned");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Scholars and Builders sell Monoliths at any standing short of war, and nobody else does. */
    @GameTest(template = "floor", batch = "makers_yard", timeoutTicks = 100, skyAccess = true)
    public static void someEmpiresSellMonoliths(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            int price = dev.primordia.core.voyage.EmpireRules.MONOLITH_PRICE;
            // All the core's, and a few past it: a galaxy of full size has thousands, and each makes its yard's ships here.
            for (var e : EmpireRealms.realms(p.server).entrySet().stream().limit(40).toList()) {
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
            money(p, 20_000);
            helper.assertTrue(!Empires.act(p, place, "licence", "choir_tank", false) && Money.balance(p) == 20_000, "No licence at a standing of 10");
            ShipLayout to = DART;
            Placed tank = DART.of(ModuleKind.CELL).stream().filter(m -> m.id().equals("tank")).findFirst().orElseThrow();
            to = to.place(new Placed("choir_tank", tank.x(), tank.y(), tank.z()));
            y.pay(to);
            helper.assertTrue(!y.refit(to), "And without it the module can't be built");
            money(p, 20_000);
            standing(p, y.town, id, 25);
            helper.assertTrue(!Empires.act(p, place, "licence", "exchange_hold", false) && !Empires.act(p, place, "licence", "gloam_tank", false)
                    && !Empires.act(p, place, "licence", "tank", false), "Only what they make");
            helper.assertTrue(Empires.act(p, place, "licence", "choir_tank", false) && Money.balance(p) == 20_000 - Yards.LICENCE, "Sold at 25");
            helper.assertTrue(!Empires.act(p, place, "licence", "choir_tank", false) && Money.balance(p) == 20_000 - Yards.LICENCE, "Once");
            helper.assertTrue(d.drives(p.getUUID()).contains("maker:choir:tank"), "It is a find like any other");
            helper.assertTrue(Empires.screen(p, place).getCompound("Yard").getList("Modules", 10).size() == 5, "The hail screen lists the line");
            p.getInventory().clearContent();
            TownGameTests.give(p, ShipCost.refit(DART, to).pay());
            helper.assertTrue(y.refit(to), "Then it is built for its items");

            money(p, 50_000);
            var offers = Yards.offers(p.server.overworld().getSeed(), id, "choir", choir.getValue().empire().colour());
            helper.assertTrue(!Empires.act(p, place, "buyship", "2", false), "No class B ship at rank 1");
            helper.assertTrue(!Empires.act(p, place, "buyship", "7", false) && !Empires.act(p, place, "buyship", "x", false), "Nor one they don't have");
            helper.assertTrue(Empires.act(p, place, "buyship", "0", false) && Money.balance(p) == 50_000 - Yards.SHIP, "A ship is bought");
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
            for (String m : Makers.line("gloam")) for (String e : EmpireRealms.realms(p.server).keySet().stream().limit(40).toList())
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
            money(p, 5_000);
            dev.primordia.neoforge.voyage.EmpireHails.forTestsDealt(p.server, y.town.id(), id); // today's hello is had
            standing(p, y.town, id, Yards.TOOL_STANDING - 1);
            helper.assertTrue(!Empires.act(p, place, "licence", tool, false) && Money.balance(p) == 5_000, "They want to know you first");
            standing(p, y.town, id, Yards.TOOL_STANDING);
            standing(p, y.town, other.getKey(), 60);
            helper.assertTrue(!Empires.act(p, EmpireLand.STAR + other.getValue().home(), "licence", tool, false), "Other empires don't sell it");
            helper.assertTrue(!Empires.act(p, place, "licence", ShipPart.SEEKER.id, false), "Nor do these sell a weapon");
            helper.assertTrue(Empires.screen(p, place).getCompound("Yard").getList("Tools", 10).size() == Yards.TOOLS.size() + 2, "The hail screen lists them all, and the two drives");
            helper.assertTrue(Empires.act(p, place, "licence", tool, false) && Money.balance(p) == 5_000 - Yards.TOOL_LICENCE, "Sold");
            helper.assertTrue(!Empires.act(p, place, "licence", tool, false) && Money.balance(p) == 5_000 - Yards.TOOL_LICENCE, "Once");
            y.pay(to);
            helper.assertTrue(y.refit(to), "And now it is fitted, for its items");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /**
     * The way to the heart of the galaxy (DriveLicences), as in Spore: a badge puts the drive on sale at any empire's yard,
     * then it is bought; allies give it; and a team that had opened the Kiln with marks is given it at login.
     */
    @GameTest(template = "floor", batch = "makers_drives", timeoutTicks = 100, skyAccess = true)
    public static void aBadgePutsTheRiftDriveOnSaleAndAnAllyGivesIt(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            var rift = dev.primordia.core.voyage.DriveLicences.RIFT;
            var seller = EmpireRealms.realms(p.server).entrySet().stream().filter(e -> Yards.tools(e.getValue().empire().trait()).isEmpty()).findFirst().orElseThrow();
            String id = seller.getKey(), place = EmpireLand.STAR + seller.getValue().home(), drive = rift.drive().id;
            dev.primordia.neoforge.voyage.EmpireHails.forTestsDealt(p.server, y.town.id(), id);
            ShipLayout to = DART.with(rift.drive());
            y.pay(to);
            helper.assertTrue(!y.refit(to), "Not theirs to fit yet");
            money(p, rift.price() + 5);
            standing(p, y.town, id, 0);
            helper.assertTrue(!Empires.act(p, place, "licence", drive, false) && Money.balance(p) == rift.price() + 5, "Not on sale to a pilot who has charted little");
            dev.primordia.neoforge.voyage.Deeds.forTestsBadge(p, "star_charted", rift.sale());
            helper.assertTrue(Empires.act(p, place, "licence", drive, false) && Money.balance(p) == 5, "The badge, and any empire sells it at no more than peace");
            helper.assertTrue(Voyage.found(p).contains("ring4") && !Voyage.found(p).contains("ring5"), "The licence is theirs");
            y.pay(to);
            helper.assertTrue(y.refit(to) && dev.primordia.neoforge.voyage.Jumps.drive(p) == 4, "Fitted, on a first ship with its own small tank");
            dev.primordia.neoforge.voyage.Deeds.forTestsBadge(p, "alliance", 3);
            helper.assertTrue(Voyage.found(p).contains("ring5"), "Eight allies give the best one for nothing");
            dev.primordia.neoforge.voyage.Kiln.forTestsHand(p);
            helper.assertTrue(y.ship.design().belt().contains(ShipPart.KINDLING) && Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().design().belt().contains(ShipPart.KINDLING),
                    "The forge's gift is put on the ship that stands by");
            var rec = Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow();
            helper.assertTrue(dev.primordia.core.voyage.ship.ShipCost.refit(rec.design(), to, rec.owed()).back().isEmpty(), "And gives nothing back when it is taken off");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** A save from when marks opened the Kiln: whoever's team had opened it has the drive's licence, and nobody else. */
    @GameTest(template = "floor", batch = "save")
    public static void oldMarksBecomeTheRiftDrivesLicence(GameTestHelper helper) {
        java.util.UUID five = new java.util.UUID(9, 5), four = new java.util.UUID(9, 4), lit = new java.util.UUID(9, 1);
        var old = new net.minecraft.nbt.CompoundTag();
        var firsts = new net.minecraft.nbt.ListTag();
        List<String> marked = List.of("primordia:hush", "primordia:selke", "primordia:scald", "primordia:brumal", "primordia:loft");
        for (String planet : marked) {
            firsts.add(first(five, planet));
            if (!planet.equals("primordia:loft")) firsts.add(first(four, planet));
        }
        firsts.add(first(lit, "primordia:kiln"));
        old.put("Firsts", firsts);
        var now = dev.primordia.neoforge.save.SaveFormats.VOYAGE.upgrade(12, old).getCompound("Drives");
        java.util.function.Function<java.util.UUID, java.util.Set<String>> finds = who -> {
            java.util.Set<String> out = new HashSet<>();
            now.getList(who.toString(), net.minecraft.nbt.Tag.TAG_STRING).forEach(t -> out.add(t.getAsString()));
            return out;
        };
        helper.assertTrue(dev.primordia.core.voyage.DriveLicences.hadOpened(finds.apply(five), "primordia:kiln", 7), "Five marks: " + finds.apply(five));
        helper.assertTrue(!dev.primordia.core.voyage.DriveLicences.hadOpened(finds.apply(four), "primordia:kiln", 7), "Four: " + finds.apply(four));
        helper.assertTrue(dev.primordia.core.voyage.DriveLicences.hadOpened(finds.apply(lit), "primordia:kiln", 7), "The Kiln itself: " + finds.apply(lit));
        ServerPlayer p = TestPlayers.mock(helper);
        for (String planet : marked) Voyage.Data.get(p.server).addDrive(p.getUUID(), dev.primordia.core.voyage.DriveLicences.OLD_MARK + planet);
        dev.primordia.neoforge.voyage.Deeds.forTestsOldMarks(p);
        helper.assertTrue(Voyage.found(p).contains("ring4"), "Given at login");
        Voyage.forTestsForget(p.server, null, List.of(p.getUUID()));
        helper.succeed();
    }

    private static net.minecraft.nbt.CompoundTag first(java.util.UUID who, String planet) {
        var e = new net.minecraft.nbt.CompoundTag();
        e.putUUID("Player", who);
        e.putString("Planet", planet);
        var l = new net.minecraft.nbt.ListTag();
        for (String f : List.of(dev.primordia.core.voyage.SurveyRules.LANDED, dev.primordia.core.voyage.SurveyRules.WAYMARK)) l.add(net.minecraft.nbt.StringTag.valueOf(f));
        e.put("Firsts", l);
        return e;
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
            // As in Spore a ship is eight times as tough at the top level, and no limit of the game's cuts a heavy one short.
            var top = dev.primordia.core.voyage.fight.DropRules.MAX_STEP;
            Voids.CorsairEntity big = Voids.forTestsCorsair(y.level, spot.west(12));
            for (var k : dev.primordia.core.voyage.fight.ShipKind.values()) {
                Voids.forTestsKind(big, k, 0);
                float hull = big.getMaxHealth(), ward = big.shieldMax();
                Voids.forTestsKind(big, k, top);
                helper.assertTrue(big.getMaxHealth() == 8 * hull && big.getHealth() == 8 * hull && big.shieldMax() == 8 * ward, k.id + " at the top: " + big.getHealth() + " hull");
            }
            big.discard();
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
            helper.assertTrue(c.knocked(dev.primordia.core.voyage.ship.PowerSystem.ENGINES) == knocked && Voids.forTestsStrain(c) > 0, "And it wears the engines, which take many: " + Voids.forTestsStrain(c));
            for (int i = 0; i < 40 && !c.adrift() && c.isAlive(); i++) {
                c.invulnerableTime = 0;
                c.hurt(shot, 7);
            }
            helper.assertTrue(c.adrift() && c.isAlive() && c.knocked(dev.primordia.core.voyage.ship.PowerSystem.ENGINES) == 2, "Aimed fire stops it at two pips, with hull left: " + c.getHealth());
            c.discard();
            c = Voids.forTestsCorsair(y.level, spot);
            c.setWard(false);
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
            c.hurt(lance, 1);
            helper.assertTrue(c.knocked(E) == 0 && Voids.forTestsStrain(c) == 0, "A raised shield stops the lance");
            Voids.forTestsWearEngines(c);
            Voids.forTestsSecond(c);
            helper.assertTrue(c.wardUp() && c.shieldPool() > 0 && !c.adrift() && !c.gaveUp(), "Engines out with its shield up: it limps, not adrift");
            c.forTestsMendKnocks();
            Voids.forTestsEmptyShield(c);
            c.hurt(lance, 1);
            helper.assertTrue(!c.adrift() && Voids.forTestsStrain(c) > 0, "One bolt only wears the engines");
            for (int i = 0; i < 40 && !c.adrift(); i++) c.hurt(lance, 1);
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
            Voids.forTestsWearEngines(d);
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

    /** Hits on a shield are each shooter's own too: two players', a turret's beside its crew's, and two ships' on a player's. */
    @GameTest(template = "floor", batch = "makers_coop", timeoutTicks = 100, skyAccess = true)
    public static void everyShootersHitLandsOnAShield(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        try {
            ServerPlayer a = y.p, b = TestPlayers.mock(helper);
            var P = dev.primordia.core.voyage.ShipPart.PULSE_CANNON;
            Voids.CorsairEntity c = Voids.forTestsCorsair(y.level, y.pad.above(8));
            float full = c.shieldPool();
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(a), P), 5);
            float one = full - c.shieldPool();
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(b), P), 5);
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(a), P, true), 5);
            helper.assertTrue(one > 0 && Math.abs(full - c.shieldPool() - 3 * one) < 0.01, "Three shooters, three hits: " + (full - c.shieldPool()) + " of " + one + " each");
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(a), P), 5);
            helper.assertTrue(Math.abs(full - c.shieldPool() - 3 * one) < 0.01, "But no shooter lands two at once");
            helper.assertTrue(c.invulnerableTime > 10, "A hit that landed holds off what isn't a ship's");
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(TestPlayers.mock(helper)), dev.primordia.core.voyage.ShipPart.STATIC_LANCE), 1);
            helper.assertTrue(c.invulnerableTime > 10, "And a lance bolt its shield stops leaves it so");

            Voids.CorsairEntity d = Voids.forTestsCorsair(y.level, y.pad.above(8).east(12));
            dev.primordia.neoforge.voyage.ShipEntity mine = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(TestPlayers.mock(helper), y.level, y.pad.above(20).east(8), ShipLayout.starter(Hull.DART));
            float hull = mine.getHealth();
            mine.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().mobAttack(c), P), 3);
            one = hull - mine.getHealth();
            mine.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().mobAttack(d), P), 3);
            helper.assertTrue(one > 0 && Math.abs(hull - mine.getHealth() - 2 * one) < 0.01, "Two Corsairs both hit a player's ship: " + (hull - mine.getHealth()));
            mine.discard();
            c.discard();
            d.discard();
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Escorts first: a stopped ship isn't adrift while another of its party fights near it, and its engines start again; with that one gone it is. */
    @GameTest(template = "floor", batch = "makers_escort", timeoutTicks = 100, skyAccess = true)
    public static void aStoppedShipIsCoveredByItsParty(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            var E = dev.primordia.core.voyage.ship.PowerSystem.ENGINES;
            helper.assertTrue(p.startRiding(y.ship, true), "Aboard");
            Voids.spawnCorsairs(p, 2);
            var pack = y.level.getEntitiesOfClass(Voids.CorsairEntity.class, y.ship.getBoundingBox().inflate(60));
            Voids.CorsairEntity c = pack.get(0), mate = pack.get(1);
            mate.setPos(c.position().add(20, 0, 0)); // they come from both sides of the pilot, farther apart than escorts cover
            helper.assertTrue(Voids.forTestsTarget(mate) != null, "Its mate has someone to fight");
            Voids.forTestsEmptyShield(c);
            c.forTestsHit(); // under fire, its shield stays down
            Voids.forTestsWearEngines(c);
            Voids.forTestsSecond(c);
            helper.assertTrue(!c.adrift() && Voids.forTestsCovered(c), "Stopped, but covered");
            for (int i = 0; i < dev.primordia.core.voyage.fight.AdriftRules.RESTART_SECONDS; i++) {
                c.forTestsHit();
                Voids.forTestsSecond(c);
            }
            helper.assertTrue(c.knocked(E) == 0 && !Voids.forTestsCovered(c), "Its engines start again");
            c.forTestsHit();
            Voids.forTestsWearEngines(c);
            Voids.forTestsSecond(c);
            helper.assertTrue(!c.adrift(), "Covered once more");
            mate.discard();
            Voids.forTestsEmptyShield(c);
            Voids.forTestsSecond(c);
            helper.assertTrue(c.adrift(), "With its mate gone, adrift");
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
            Voids.forTestsEmptyShield(c);
            for (int i = 0; i < 40 && !c.adrift(); i++) c.hurt(lance, 1);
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

    /** Stops a Corsair for tests: its engines out and its shield empty, so it is adrift. */
    private static Voids.CorsairEntity adriftShip(ShipyardGameTests.Yard y, ServerPlayer by, net.minecraft.core.BlockPos at) {
        var lance = new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(by), dev.primordia.core.voyage.ShipPart.STATIC_LANCE);
        return adrift(Voids.forTestsCorsair(y.level, at), lance);
    }

    private static Voids.CorsairEntity adrift(Voids.CorsairEntity c, net.minecraft.world.damagesource.DamageSource lance) {
        Voids.forTestsEmptyShield(c);
        for (int i = 0; i < 400 && !c.adrift(); i++) c.hurt(lance, 1);
        return c;
    }

    /**
     * Boarding (B2 step 1), the rules that never bend first: a player's ship, crippled or not, is never boarded or made
     * hostile. Then an adrift ship: only the claiming team opens it, its rooms are drawn in a hostile plot, nothing can hit
     * it and its clock waits, another team can't come in, the party has a limit, nothing is placed or broken, players
     * can't hurt players, a fall throws a boarder out at half health once, and when it ends the plot is gone.
     */
    @GameTest(template = "floor", batch = "makers_boarding", timeoutTicks = 200, skyAccess = true)
    public static void anAdriftShipIsBoardedAndAPlayersNever(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        var server = y.level.getServer();
        java.util.List<ServerPlayer> mates = new java.util.ArrayList<>();
        boolean later = false;
        try {
            // A player's ship: never boardable, never hostile, crippled or not.
            int own = y.ship.forTestsPlot();
            helper.assertTrue(!dev.primordia.neoforge.voyage.Boarding.boardable(y.ship) && !dev.primordia.neoforge.voyage.Boarding.hostile(own), "A player's ship is never boarded");
            dev.primordia.neoforge.voyage.ShipEntity other = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(TestPlayers.mock(helper), y.level, y.pad.above(20).east(8), ShipLayout.starter(Hull.DART));
            other.hurt(y.level.damageSources().playerAttack(p), 100000);
            helper.assertTrue(other.crippled() && !dev.primordia.neoforge.voyage.Boarding.boardable(other), "Nor a crippled one");
            other.discard();

            Voids.CorsairEntity flying = Voids.forTestsCorsair(y.level, y.pad.above(12).west(8));
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsEnterRefusal(p, flying).orElse("").equals("voyage.board.not_adrift"), "Not while it can fly");
            flying.discard();

            Voids.CorsairEntity c = adriftShip(y, p, y.pad.above(8));
            helper.assertTrue(c.adrift(), "Adrift");
            ServerPlayer stranger = TestPlayers.mock(helper);
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsEnterRefusal(stranger, c).orElse("").equals("voyage.board.claimed"), "Another team can't open it while we hold the claim");

            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsOpen(p, c) != null, "The claiming team forces it open");
            int plot = dev.primordia.neoforge.voyage.Boarding.forTestsPlot(c);
            helper.assertTrue(dev.primordia.core.voyage.fight.BoardRules.hostilePlot(plot) && dev.primordia.neoforge.voyage.Boarding.hostile(plot)
                    && dev.primordia.neoforge.voyage.Interiors.plotOf(p) == plot, "Its rooms are drawn in a hostile plot, and we are in them");
            helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.forTestsAnyBlock(server, plot), "Its rooms stand");
            helper.assertTrue(!Voyage.Data.get(server).forTestsPlots().contains(plot), "Nothing of it is in the saved plots");

            float hull = c.getHealth();
            c.invulnerableTime = 0;
            c.hurt(new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(stranger), dev.primordia.core.voyage.ShipPart.PULSE_CANNON), 20);
            helper.assertTrue(c.getHealth() == hull, "Nobody can hit a ship people are inside");
            Voids.forTestsThink(c, dev.primordia.core.voyage.fight.AdriftRules.ADRIFT_SECONDS + 10);
            helper.assertTrue(!c.isRemoved() && c.adrift(), "Its adrift clock waits");

            helper.assertTrue(!dev.primordia.neoforge.voyage.Boarding.forTestsEnter(stranger, c), "Another team can't come in");

            // Nothing placed or broken, and players don't hurt players.
            net.minecraft.core.BlockPos under = p.blockPosition().below();
            var deck = y.level.getServer().getLevel(dev.primordia.neoforge.voyage.Interiors.KEY);
            var was = deck.getBlockState(under);
            helper.assertTrue(!p.gameMode.destroyBlock(under) && deck.getBlockState(under) == was, "Nothing is broken");
            var stone = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stone);
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(under).add(0, 0.5, 0), net.minecraft.core.Direction.UP, under, false);
            stone.useOn(new net.minecraft.world.item.context.UseOnContext(p, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
            helper.assertTrue(deck.getBlockState(under.above()).isAir(), "Nothing is placed");
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);

            // The party: 4 in a class A ship.
            for (int i = 0; i < 4; i++) {
                ServerPlayer m = TestPlayers.mock(helper);
                m.teleportTo(y.level, p.getX(), p.getY(), p.getZ(), 0, 0);
                dev.primordia.neoforge.team.Teams.offer(p, m);
                dev.primordia.neoforge.team.Teams.offer(m, p);
                mates.add(m);
            }
            for (int i = 0; i < 3; i++) {
                mates.get(i).teleportTo(y.level, c.getX() + 2, c.getY(), c.getZ(), 0, 0);
                helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsEnter(mates.get(i), c), "A townmate comes in: " + (i + 2) + " of 4");
            }
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsEnterRefusal(mates.get(3), c).orElse("").equals("voyage.board.party_full"), "A fifth is refused");
            // A player who just came through a door can't be hurt for 3 seconds: wait that out.
            later = true;
            Voids.CorsairEntity prize = c;
            helper.runAfterDelay(65, () -> {
                try {
                    afterTheDoor(helper, y, p, prize, plot, mates);
                } finally {
                    dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);
                    for (ServerPlayer m : mates) dev.primordia.neoforge.team.Teams.leave(m);
                    y.cleanUp();
                }
                helper.succeed();
            });
        } finally {
            if (!later) {
                dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);
                for (ServerPlayer m : mates) dev.primordia.neoforge.team.Teams.leave(m);
                y.cleanUp();
            }
        }
    }

    private static void afterTheDoor(GameTestHelper helper, ShipyardGameTests.Yard y, ServerPlayer p, Voids.CorsairEntity c, int plot, java.util.List<ServerPlayer> mates) {
        var server = y.level.getServer();
        for (ServerPlayer m : mates) TestPlayers.ready(m);
        float mateHealth = mates.get(0).getHealth();
            mates.get(0).hurt(y.level.damageSources().playerAttack(p), 6);
            helper.assertTrue(mates.get(0).getHealth() == mateHealth, "Players don't hurt players aboard");
            mates.get(0).hurt(y.level.damageSources().generic(), 2);
            helper.assertTrue(mates.get(0).getHealth() < mateHealth, "Though other harm reaches them, so that test means something");

            // A fall: out at half health, with what they carry, and back once.
            mates.get(1).getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
            mates.get(1).hurt(y.level.damageSources().genericKill(), 1000);
            helper.assertTrue(mates.get(1).isAlive() && Math.abs(mates.get(1).getHealth() - mates.get(1).getMaxHealth() / 2) < 0.01
                    && dev.primordia.neoforge.voyage.Interiors.plotOf(mates.get(1)) != plot && mates.get(1).getInventory().contains(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND)),
                    "A fall throws them out at half health with all they carry: alive " + mates.get(1).isAlive() + ", " + mates.get(1).getHealth() + ", plot "
                            + dev.primordia.neoforge.voyage.Interiors.plotOf(mates.get(1)) + ", diamond " + mates.get(1).getInventory().contains(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND)));
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsEnter(mates.get(1), c), "They may go back once");
            TestPlayers.ready(mates.get(1));
            mates.get(1).hurt(y.level.damageSources().genericKill(), 1000);
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsEnterRefusal(mates.get(1), c).orElse("").equals("voyage.board.fell_twice"), "Not twice");

            // Repelled: everyone is put out, the ship mends and goes, and its plot is cleared.
            dev.primordia.neoforge.voyage.Boarding.forTestsRepel(server, c);
            helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.plotOf(p) != plot && c.isRemoved(), "Everyone is out and the ship got away");
            dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Boarding.hostile(plot) && !dev.primordia.neoforge.voyage.Interiors.forTestsAnyBlock(server, plot), "And its plot is gone");
    }

    /**
     * The crew of a prize (boarding design 5.4 and 5.5): four aboard a Corsair, who come at whoever boards; one that is
     * beaten yields and isn't hurt again; a shut door is forced by holding use; the captain can't be hurt from off its
     * bridge, fights as a champion on it, and the ship is a hulk to claim or strip once it yields.
     */
    @GameTest(template = "floor", batch = "makers_boarding_crew", timeoutTicks = 400, skyAccess = true)
    public static void aPrizesCrewFightAndItsCaptainGivesItUp(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        var server = y.level.getServer();
        ServerPlayer p = TestPlayers.survival(helper);
        Runnable end = () -> {
            dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);
            y.level.getEntitiesOfClass(dev.primordia.neoforge.voyage.Hulks.HulkEntity.class, new net.minecraft.world.phys.AABB(y.pad).inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
            y.cleanUp();
        };
        boarded(helper, end, () -> {
            p.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 8, y.pad.getZ() + 0.5);
            Voids.CorsairEntity c = adriftShip(y, p, y.pad.above(8));
            helper.assertTrue(c.adrift() && dev.primordia.neoforge.voyage.Boarding.forTestsOpen(p, c) != null, "It is boarded");
            int plot = dev.primordia.neoforge.voyage.Boarding.forTestsPlot(c);
            TestPlayers.ready(p);
            var crew = PrizeCrew.forTestsCrew(plot, null);
            helper.assertTrue(crew.size() == 4, "A Corsair's crew are three and a captain: " + crew.size());
            for (var m : crew) helper.assertTrue(m.getBbWidth() <= 2 && m.getBbHeight() <= 3 && m.level().noCollision(m) && !m.isTame(), "Each fits where it stands: " + m.getName().getString() + " " + m.getBbWidth() + "x" + m.getBbHeight());
            var captain = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.CAPTAIN).getFirst();
            var hand = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.DECKHAND).getFirst();
            float whole = captain.getHealth();
            captain.hurt(p.damageSources().playerAttack(p), 50);
            helper.assertTrue(captain.getHealth() == whole && !captain.champion().on(), "The captain can't be hurt from off its bridge");
            PrizeCrew.forTestsShut(plot, 0);
            var door = PrizeCrew.forTestsPlace(plot, PrizeCrew.forTestsPlan(plot).doorways().getFirst().spots().getFirst());
            helper.assertTrue(!p.level().getBlockState(door).isAir(), "A door is shut");
            for (int i = 0; i <= 26; i++) helper.runAfterDelay(1 + i * 4, () -> {
                if (!p.level().getBlockState(door).isAir()) PrizeCrew.forTestsForce(p, door);
            });
            boolean[] after = {false};
            StringBuilder seen = new StringBuilder(); // said if none comes, which has happened once and not again
            for (int i = 10; i <= 100; i += 10) {
                int now = i;
                helper.runAfterDelay(i, () -> {
                if (hand.getTarget() == p) after[0] = true;
                seen.append("\n").append(now).append(": ").append(hand.position()).append(hand.isRemoved() ? " gone" : "").append(hand.hasYielded() ? " yielded" : "").append(hand.isDowned() ? " downed" : "").append(" health ").append(hand.getHealth())
                        .append(", target ").append(hand.getTarget()).append(", sees ").append(hand.hasLineOfSight(p)).append(", may ").append(hand.canAttack(p)).append(", boarder ").append(p.position()).append(" ").append(p.gameMode.getGameModeForPlayer()).append(p.isAlive() ? "" : " dead");
                if (now >= 90) hand.setNoAi(true); // so it isn't in the middle of a dodge when it is struck
                p.setHealth(p.getMaxHealth()); // two deckhands would throw them out
                });
            }
            helper.runAfterDelay(110, () -> boarded(helper, end, () -> {
                helper.assertTrue(p.level().getBlockState(door).isAir(), "Held for five seconds it opens");
                helper.assertTrue(after[0], "A deckhand comes at the boarder" + seen);
                p.setHealth(p.getMaxHealth());
                hand.hurt(p.damageSources().playerAttack(p), 1000);
                float left = hand.getHealth();
                helper.assertTrue(hand.isAlive() && hand.hasYielded() && hand.getTarget() == null, "Beaten, it yields: " + left);
                hand.invulnerableTime = 0;
                hand.hurt(p.damageSources().playerAttack(p), 1000);
                helper.assertTrue(hand.isAlive() && hand.getHealth() == left && !captain.canAttack(hand), "And nobody hurts it then");
                var helm = PrizeCrew.forTestsPlace(plot, PrizeCrew.forTestsPlan(plot).helm());
                p.teleportTo(helm.getX() + 1.5, helm.getY(), helm.getZ() - 0.5);
                captain.invulnerableTime = 0;
                captain.hurt(p.damageSources().playerAttack(p), 40);
                helper.assertTrue(captain.getHealth() < captain.getMaxHealth() && captain.champion().kind() == dev.primordia.core.companion.ChampionRules.Kind.CAPTAIN, "On it, the captain fights as a champion: " + captain.champion().kind());
                captain.invulnerableTime = 0;
                captain.hurt(p.damageSources().playerAttack(p), 5000);
                helper.assertTrue(captain.isAlive() && captain.hasYielded() && Math.abs(captain.getHealth() - captain.getMaxHealth() / 4) < 1 && PrizeCrew.forTestsCrew(plot, null).stream().allMatch(m -> m.hasYielded()), "It yields at a quarter, and all with it: " + captain.getHealth());
                helper.runAfterDelay(80, () -> boarded(helper, end, () -> {
                    helper.assertTrue(c.isRemoved() && dev.primordia.neoforge.voyage.Interiors.plotOf(p) != plot && p.isAlive(), "The ship is taken and its boarders are out");
                    helper.assertTrue(!y.level.getEntitiesOfClass(dev.primordia.neoforge.voyage.Hulks.HulkEntity.class, new net.minecraft.world.phys.AABB(y.pad).inflate(24)).isEmpty(), "It lies there to claim or strip");
                    end.run();
                    helper.succeed();
                }));
            }));
        });
    }

    /**
     * The rest of the crew's ways, aboard a class B ship: whoever is shot from afar goes for the shooter; fire and poison
     * count only after a boarder's blow; a body that was put away comes back where it was, as hurt as it was, and none
     * loads from disk; no door shuts on anyone; steam bursts once; a marksman aims and shoots; the captain's call brings
     * them to the helm; its fight reaches past the bridge once it is on; and a ship that was won stays won.
     */
    @GameTest(template = "floor", batch = "makers_boarding_ways", timeoutTicks = 100, skyAccess = true)
    public static void aPrizesCrewAnswerWhoeverFightsThem(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        var server = y.level.getServer();
        ServerPlayer p = TestPlayers.survival(helper);
        dev.primordia.neoforge.stage.Stages.markCompleted(p, dev.primordia.core.stage.Stage.CIVILIZATION);
        Runnable end = () -> {
            dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);
            y.level.getEntitiesOfClass(dev.primordia.neoforge.voyage.Hulks.HulkEntity.class, new net.minecraft.world.phys.AABB(y.pad).inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
            y.cleanUp();
        };
        boarded(helper, end, () -> {
            p.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 8, y.pad.getZ() + 0.5);
            var lance = new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(p), dev.primordia.core.voyage.ShipPart.STATIC_LANCE);
            Voids.CorsairEntity c = adrift(Voids.forTestsShip(y.level, y.pad.above(8), dev.primordia.core.voyage.fight.ShipKind.GUNSHIP), lance);
            dev.primordia.neoforge.voyage.Boarding.forTestsSecond(server);
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.found(p).contains("board:met"), "Beside their first adrift ship they are told how to board it");
            helper.assertTrue(c.adrift() && !PrizeCrew.close(p) && dev.primordia.neoforge.voyage.Boarding.forTestsOpen(p, c) != null, "It is boarded");
            int plot = dev.primordia.neoforge.voyage.Boarding.forTestsPlot(c);
            TestPlayers.ready(p);
            var plan = PrizeCrew.forTestsPlan(plot);
            helper.assertTrue(PrizeCrew.close(p) && PrizeCrew.forTestsCrew(plot, null).size() == 6, "Close quarters hold in its rooms, and six are aboard");
            var hit = p.damageSources().playerAttack(p);
            var poison = p.damageSources().magic();

            stand(p, plot, plan.engines());
            p.setHealth(p.getMaxHealth());
            PrizeCrew.forTestsTicks(plot, 5);
            stand(p, plot, plan.steam().getFirst());
            PrizeCrew.forTestsTicks(plot, CrewPlan.STEAM_WARNS_TICKS - 10);
            helper.assertTrue(p.getHealth() == p.getMaxHealth(), "The steam warns first");
            p.invulnerableTime = 0;
            PrizeCrew.forTestsTicks(plot, 15);
            float scalded = p.getHealth();
            helper.assertTrue(scalded < p.getMaxHealth() && scalded >= p.getMaxHealth() - CrewPlan.STEAM_HURTS, "Then it bursts: " + scalded + " of " + p.getMaxHealth());

            var bulwark = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.BULWARK).getFirst();
            var post = PrizeCrew.forTestsPosts(plot, CrewPlan.Job.BULWARK).getFirst();
            float whole = bulwark.getHealth();
            bulwark.hurt(poison, 10);
            helper.assertTrue(bulwark.getHealth() == whole, "Poison nobody of the party gave it does nothing");
            stand(p, plot, plan.steps().keySet().stream().filter(s -> plan.walks(post, s) && away(s, post) > 5).min(java.util.Comparator.comparingDouble(s -> away(s, post))).orElseThrow());
            bulwark.invulnerableTime = 0;
            bulwark.hurt(hit, 20);
            PrizeCrew.forTestsTicks(plot, 5);
            helper.assertTrue(bulwark.getHealth() < whole && bulwark.getTarget() == p, "Shot from out of its reach, a bulwark goes for the shooter");
            float left = bulwark.getHealth();
            bulwark.invulnerableTime = 0;
            bulwark.hurt(poison, 10);
            helper.assertTrue(bulwark.getHealth() < left, "And now poison counts");
            PrizeCrew.forTestsTicks(plot, CrewPlan.ANSWERS_TICKS + 5);
            helper.assertTrue(bulwark.getTarget() == null, "Left alone, it goes back to its doorway");

            // Put away and brought back.
            var engineer = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.ENGINEER).getFirst();
            var elsewhere = plan.back(PrizeCrew.forTestsPosts(plot, CrewPlan.Job.ENGINEER).getFirst(), java.util.List.of(plan.engines()));
            stand(engineer, plot, elsewhere);
            PrizeCrew.forTestsTicks(plot, 5);
            float share = bulwark.getHealth() / bulwark.getMaxHealth();
            bulwark.discard();
            engineer.discard();
            PrizeCrew.forTestsTicks(plot, 5);
            var again = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.BULWARK).getFirst();
            helper.assertTrue(again != bulwark && Math.abs(again.getHealth() / again.getMaxHealth() - share) < 0.02, "It comes back as hurt as it was");
            var back = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.ENGINEER).getFirst();
            helper.assertTrue(back != engineer && away(PrizeCrew.forTestsSpot(plot, back), elsewhere) < 2, "And where it was, not at the engines");
            var loaded = net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.EntityJoinLevelEvent(back, back.level(), true));
            helper.assertTrue(loaded.isCanceled(), "None is let in from disk");

            // One the engineer hasn't shut on its way.
            int door = java.util.stream.IntStream.range(0, plan.doorways().size()).filter(i -> p.level().getBlockState(PrizeCrew.forTestsPlace(plot, plan.doorways().get(i).floor().getFirst())).isAir()).findFirst().orElseThrow();
            var doorway = plan.doorways().get(door).floor().getFirst();
            for (var m : PrizeCrew.forTestsCrew(plot, null)) if (away(PrizeCrew.forTestsSpot(plot, m), doorway) < 3) m.teleportTo(m.getX(), m.getY() + 40, m.getZ());
            stand(p, plot, doorway);
            helper.assertTrue(!PrizeCrew.forTestsShut(plot, door) && p.level().getBlockState(p.blockPosition()).isAir(), "No door shuts on anyone");
            stand(p, plot, plan.engines());
            helper.assertTrue(PrizeCrew.forTestsShut(plot, door), "With nobody in it, it does");

            var marksman = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.MARKSMAN).getFirst();
            var from = PrizeCrew.forTestsPosts(plot, CrewPlan.Job.MARKSMAN).getFirst();
            stand(marksman, plot, from);
            boolean seen = plan.steps().keySet().stream().filter(s -> plan.walks(from, s) && away(s, from) > CrewPlan.GIVES_WAY + 1 && away(s, from) < 11).sorted(java.util.Comparator.comparingDouble(s -> away(s, from))).anyMatch(s -> {
                stand(p, plot, s);
                return marksman.hasLineOfSight(p);
            });
            if (seen) {
                PrizeCrew.forTestsTicks(plot, 60 + CrewPlan.SHOT_AIM_TICKS);
                helper.assertTrue(!p.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.form.SpitGlob.class, p.getBoundingBox().inflate(48)).isEmpty(), "A marksman who sees someone shoots");
            }

            var captain = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.CAPTAIN).getFirst();
            var helm = plan.helm();
            var off = plan.steps().keySet().stream().filter(s -> plan.walks(helm, s) && away(s, helm) > CrewPlan.BRIDGE + 1 && away(s, helm) < CrewPlan.BRIDGE + 5).findFirst();
            off.ifPresent(s -> {
                stand(p, plot, s);
                captain.invulnerableTime = 0;
                captain.hurt(hit, 20);
                helper.assertTrue(captain.getHealth() == captain.getMaxHealth(), "From off the bridge nobody starts on the captain");
            });
            stand(p, plot, plan.around(helm, 1).getFirst());
            captain.invulnerableTime = 0;
            captain.hurt(hit, 20);
            float fought = captain.getHealth();
            helper.assertTrue(fought < captain.getMaxHealth() && captain.champion().on(), "On the bridge the fight is on");
            off.ifPresent(s -> {
                stand(p, plot, s);
                captain.invulnerableTime = 0;
                captain.hurt(hit, 20);
                helper.assertTrue(captain.getHealth() < fought, "And goes on a little way past it, as every champion's does");
            });
            PrizeCrew.rally(captain);
            for (CrewPlan.Job j : java.util.List.of(CrewPlan.Job.DECKHAND, CrewPlan.Job.MARKSMAN)) {
                var was = plan.posts().stream().filter(x -> x.job() == j).map(CrewPlan.Post::at).toList();
                var now = PrizeCrew.forTestsPosts(plot, j);
                for (int i = 0; i < now.size(); i++) helper.assertTrue(away(now.get(i), helm) <= CrewPlan.BRIDGE || now.get(i).equals(was.get(i)), "Called, the " + j + " goes to the helm: " + now.get(i));
            }
            helper.assertTrue(java.util.Arrays.stream(CrewPlan.Job.values()).filter(j -> j.fights() && j != CrewPlan.Job.CAPTAIN).flatMap(j -> PrizeCrew.forTestsPosts(plot, j).stream()).anyMatch(s -> away(s, helm) <= CrewPlan.BRIDGE), "Somebody comes");

            // Won, and everyone gone: it is theirs all the same.
            int purse = dev.primordia.neoforge.money.Money.balance(p);
            captain.invulnerableTime = 0;
            stand(p, plot, plan.around(helm, 1).getFirst());
            captain.hurt(hit, 9000);
            helper.assertTrue(captain.hasYielded(), "The captain yields");
            dev.primordia.neoforge.voyage.Boarding.forTestsLeave(p);
            for (int i = 0; i < 3; i++) dev.primordia.neoforge.voyage.Boarding.forTestsSecond(server);
            PrizeCrew.forTestsTicks(plot, 80);
            helper.assertTrue(!y.level.getEntitiesOfClass(dev.primordia.neoforge.voyage.Hulks.HulkEntity.class, new net.minecraft.world.phys.AABB(y.pad).inflate(24)).isEmpty(), "A ship that was won stays won");
            int opened = dev.primordia.neoforge.money.Money.balance(p);
            helper.assertTrue(opened >= purse + 3 * dev.primordia.core.voyage.fight.DropRules.least(0), "Its strongbox is theirs: " + (opened - purse));
            var hulk = y.level.getEntitiesOfClass(dev.primordia.neoforge.voyage.Hulks.HulkEntity.class, new net.minecraft.world.phys.AABB(y.pad).inflate(24)).getFirst();
            p.teleportTo(y.level, hulk.getX(), hulk.getY() + 2, hulk.getZ(), 0, 0);
            helper.assertTrue(dev.primordia.neoforge.voyage.Hulks.decide(p, hulk.getId(), dev.primordia.neoforge.voyage.Hulks.Choice.SELL) && hulk.isRemoved(), "It sells");
            int paid = dev.primordia.neoforge.money.Money.balance(p) - opened;
            helper.assertTrue(paid > 0 && paid < dev.primordia.core.voyage.ship.Yards.SHIP, "For something, and far less than a new one: " + paid);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Hulks.decide(p, hulk.getId(), dev.primordia.neoforge.voyage.Hulks.Choice.SELL) && dev.primordia.neoforge.money.Money.balance(p) == opened + paid, "Once");
            end.run();
            helper.succeed();
        });
    }

    private static double away(dev.primordia.core.voyage.ship.Rooms.Spot a, dev.primordia.core.voyage.ship.Rooms.Spot b) {
        return Math.abs(a.y() - b.y()) > 2 ? 99 : Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    private static void stand(net.minecraft.world.entity.LivingEntity e, int plot, dev.primordia.core.voyage.ship.Rooms.Spot s) {
        var at = PrizeCrew.forTestsPlace(plot, s);
        e.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    /** Runs part of a test, and cleans up if it fails. */
    private static void boarded(GameTestHelper helper, Runnable end, Runnable part) {
        boolean fine = false;
        try {
            part.run();
            fine = true;
        } finally {
            if (!fine) end.run();
        }
    }

    /** The engineer has the engines back in a minute if nobody stops it; a boarder who stands by them alone holds them. */
    @GameTest(template = "floor", batch = "makers_boarding_engines", timeoutTicks = 200, skyAccess = true)
    public static void thePrizesEngineerGetsItAwayUnlessItsEnginesAreHeld(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        var server = y.level.getServer();
        ServerPlayer p = TestPlayers.survival(helper);
        Runnable end = () -> {
            dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);
            y.level.getEntitiesOfClass(dev.primordia.neoforge.voyage.Hulks.HulkEntity.class, new net.minecraft.world.phys.AABB(y.pad).inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
            y.cleanUp();
        };
        boarded(helper, end, () -> {
            p.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 8, y.pad.getZ() + 0.5);
            Voids.CorsairEntity held = adriftShip(y, p, y.pad.above(8));
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsOpen(p, held) != null, "It is boarded");
            int plot = dev.primordia.neoforge.voyage.Boarding.forTestsPlot(held);
            TestPlayers.ready(p);
            for (var m : PrizeCrew.forTestsCrew(plot, CrewPlan.Job.DECKHAND)) m.hurt(p.damageSources().playerAttack(p), 1000);
            var engineer = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.ENGINEER).getFirst();
            var engines = PrizeCrew.forTestsPlace(plot, PrizeCrew.forTestsPlan(plot).engines());
            PrizeCrew.forTestsTicks(plot, 100);
            helper.assertTrue(PrizeCrew.forTestsState(plot).contains("engine 100"), "The engineer is at work: " + PrizeCrew.forTestsState(plot));
            // It is somewhere else, and we stand by its engines.
            engineer.teleportTo(p.getX(), p.getY(), p.getZ());
            p.teleportTo(engines.getX() + 0.5, engines.getY(), engines.getZ() + 0.5);
            PrizeCrew.forTestsTicks(plot, 110);
            helper.assertTrue(PrizeCrew.forTestsState(plot).startsWith("engines core"), "Five seconds by them alone holds them: " + PrizeCrew.forTestsState(plot));
            dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);

            Voids.CorsairEntity lost = adriftShip(y, p, y.pad.above(8));
            p.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 8, y.pad.getZ() + 0.5, 0, 0);
            TestPlayers.ready(p);
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsOpen(p, lost) != null, "Another is boarded");
            int second = dev.primordia.neoforge.voyage.Boarding.forTestsPlot(lost);
            PrizeCrew.forTestsTicks(second, 60 * 20 - 20);
            helper.assertTrue(lost.isAlive() && dev.primordia.neoforge.voyage.Interiors.plotOf(p) == second, "Not quite a minute");
            PrizeCrew.forTestsTicks(second, 40);
            helper.assertTrue(lost.isRemoved() && dev.primordia.neoforge.voyage.Interiors.plotOf(p) != second, "In a minute the engines are back: we are out and the ship is gone");
            end.run();
            helper.succeed();
        });
    }

    /**
     * Boarding by collar: a ship with a collar joined to an adrift prize lets its crew cross by its own hatch and come back
     * the same way, and the collar breaks if the ship goes. The Gloam's ships can be disabled too, and boarding plots a
     * stop left drawn are cleared as the server starts.
     */
    @GameTest(template = "floor", batch = "makers_boarding_collar", timeoutTicks = 200, skyAccess = true)
    public static void aCollarBoardsAPrizeAndLeftPlotsAreCleared(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        var server = y.level.getServer();
        dev.primordia.neoforge.voyage.ShipEntity mine = null;
        try {
            mine = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(3).west(10),
                    ShipLayout.starter(Hull.DART).place(new ShipLayout.Placed("docking_collar", 3, 2, 3)).withName("Heron"));
            Voids.CorsairEntity c = adriftShip(y, p, y.pad.above(8));
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsCollar(p, mine, c) != null, "The collar joins");
            int plot = dev.primordia.neoforge.voyage.Boarding.forTestsPlot(c);
            dev.primordia.neoforge.voyage.Boarding.forTestsSecond(server);
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsPlot(c) == plot, "Nobody has crossed yet, and it waits for them");
            helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.enter(p, mine), "Inside our own ship");
            int own = dev.primordia.neoforge.voyage.Interiors.plotOf(p);
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsThroughHatch(p, own) && dev.primordia.neoforge.voyage.Interiors.plotOf(p) == plot,
                    "Our hatch leads into the prize");
            dev.primordia.neoforge.voyage.Boarding.forTestsLeave(p);
            helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.plotOf(p) == own, "And its door back into our own ship");
            // Drawn in, the two hatches are one doorway, walked through both ways.
            dev.primordia.neoforge.voyage.Docking.forTestsArrive(server);
            helper.assertTrue(mine.docked() == c.getId(), "Joined, our ship holds still");
            dev.primordia.neoforge.voyage.Interiors.toHatchForTests(p, own);
            InteriorGameTests.walk(helper, p, "into the prize");
            helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.plotOf(p) == plot, "In the prize");
            InteriorGameTests.walk(helper, p, "home");
            helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.plotOf(p) == own, "And home");
            InteriorGameTests.walk(helper, p, "into the prize again");
            dev.primordia.neoforge.voyage.Boarding.forTestsLetGo(mine);
            helper.assertTrue(mine.docked() == 0 && dev.primordia.neoforge.voyage.Interiors.plotOf(p) == own, "Let go, with everyone back aboard first");
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsRejoin(p, mine, c), "The same boarding is joined again");
            dev.primordia.neoforge.voyage.Docking.apart(mine);
            helper.assertTrue(mine.docked() == 0 && !dev.primordia.neoforge.voyage.Boarding.forTestsThroughHatch(p, own), "Called elsewhere, a ship comes off its prize");
            mine.teleportTo(mine.getX() + 60, mine.getY(), mine.getZ());
            dev.primordia.neoforge.voyage.Boarding.forTestsSecond(server);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Boarding.forTestsThroughHatch(p, own), "Fly off and the collar breaks");
            dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);

            // Companions cross with their boarder: two of theirs at most, never one too big for a doorway, and none is
            // left behind to be cleared away.
            Voids.CorsairEntity d = adriftShip(y, p, y.pad.above(8).north(6));
            p.teleportTo(y.level, d.getX() + 2, y.pad.getY() + 1, d.getZ(), 0, 0);
            var pets = new java.util.ArrayList<dev.primordia.neoforge.entity.CreatureEntity>();
            for (int i = 0; i < 3; i++) pets.add(PackFightGameTests.companion(helper, p, 2 + i, 2));
            for (var pet : pets) pet.teleportTo(p.getX() + 1, p.getY(), p.getZ());
            dev.primordia.neoforge.voyage.Boarding.forTestsOpen(p, d);
            helper.assertTrue(dev.primordia.neoforge.voyage.Boarding.forTestsCompanionsAboard(server, d) == 2, "Two companions cross: "
                    + dev.primordia.neoforge.voyage.Boarding.forTestsCompanionsAboard(server, d));
            dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);
            // A creature that changes worlds comes back as a new body: count them in both worlds. They went with their
            // owner (here into our own ship's rooms, which are near) and none is left in the prize's plot.
            var aboardWorld = server.getLevel(dev.primordia.neoforge.voyage.Interiors.KEY);
            var everywhere = new net.minecraft.world.phys.AABB(-3e7, -100, -3e7, 3e7, 400, 3e7);
            var mineNow = new java.util.ArrayList<dev.primordia.neoforge.entity.CreatureEntity>();
            mineNow.addAll(y.level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, everywhere, pet -> p.getUUID().equals(pet.getOwnerUUID())));
            mineNow.addAll(aboardWorld.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, everywhere, pet -> p.getUUID().equals(pet.getOwnerUUID())));
            helper.assertTrue(mineNow.size() == 3 && mineNow.stream().noneMatch(pet -> dev.primordia.core.voyage.fight.BoardRules.hostilePlot(dev.primordia.neoforge.voyage.Interiors.plotOf(pet))),
                    "And all come back out when it ends: " + mineNow.size());
            mineNow.forEach(net.minecraft.world.entity.Entity::discard);
            pets.forEach(net.minecraft.world.entity.Entity::discard);

            // A companion that turns up in a prize's plot no boarding holds (a crash left it there) is sent out to its owner.
            var stray = PackFightGameTests.companion(helper, p, 2, 6);
            var corner = dev.primordia.core.voyage.ship.Rooms.corner(plot); // its boarding is over and cleared, the chunks still loaded
            stray.teleportTo(aboardWorld, corner.x() + 4.5, corner.y() + 1, corner.z() + 4.5, java.util.Set.of(), 0, 0);
            dev.primordia.neoforge.voyage.Boarding.forTestsSecond(server);
            var strayNow = y.level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, everywhere, pet -> p.getUUID().equals(pet.getOwnerUUID()));
            strayNow.addAll(aboardWorld.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, everywhere, pet -> p.getUUID().equals(pet.getOwnerUUID())));
            helper.assertTrue(strayNow.size() == 1 && !dev.primordia.core.voyage.fight.BoardRules.hostilePlot(dev.primordia.neoforge.voyage.Interiors.plotOf(strayNow.get(0))),
                    "A stray companion in an empty prize plot is sent out: " + strayNow.size());
            strayNow.forEach(net.minecraft.world.entity.Entity::discard);

            // The Gloam's ships go adrift like any other (design 4.9).
            Voids.CorsairEntity g = Voids.forTestsGloam(y.level, y.pad.above(8).east(6));
            var lance = new dev.primordia.neoforge.voyage.ShipShot(y.level.damageSources().playerAttack(p), dev.primordia.core.voyage.ShipPart.STATIC_LANCE);
            Voids.forTestsEmptyShield(g);
            for (int i = 0; i < 40 && !g.adrift(); i++) g.hurt(lance, 1);
            helper.assertTrue(g.canDisable() && g.adrift() && !g.gaveUp(), "A Gloam ship is adrift, not giving up");
            g.discard();

            // A stop the server didn't live through left a prize drawn: it is cleared as the server starts.
            int left = dev.primordia.core.voyage.fight.BoardRules.plot(7);
            dev.primordia.neoforge.voyage.Interiors.forTestsDrawLeft(server, left, Voids.forTestsCorsairDesign(y.level));
            helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.forTestsAnyBlock(server, left), "Left drawn");
            dev.primordia.neoforge.voyage.Interiors.clearLeftBoardings(server, true);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Interiors.forTestsAnyBlock(server, left), "Cleared as the server starts");
        } finally {
            dev.primordia.neoforge.voyage.Boarding.forTestsEndAll(server);
            if (mine != null) mine.discard();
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
            helper.assertTrue(got >= dev.primordia.core.voyage.fight.DropRules.least(0)
                    && got <= dev.primordia.core.voyage.fight.DropRules.most(dev.primordia.core.voyage.fight.DropRules.MAX_STEP), "A little money, to the killer: " + got);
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
