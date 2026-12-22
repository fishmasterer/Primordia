package dev.primordia.neoforge.test;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.EmpireShips;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Jobs;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The galaxy's empires in the world: they are met, hailed, worked for, bought from and beaten. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class EmpireGameTests {
    private EmpireGameTests() {}

    private static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        Stages.completeCurrent(p);
        p.getInventory().clearContent();
        return town;
    }

    /** A generated empire that isn't at the throat of whoever it meets. */
    private static EmpireGen.Realm realm(GameTestHelper helper, int skip) {
        return EmpireRealms.realms(helper.getLevel().getServer()).values().stream()
                .filter(r -> r.id().startsWith(EmpireGen.ID) && !r.empire().temperament().fights()).skip(skip).findFirst().orElseThrow();
    }

    private static void give(ServerPlayer p, Item item, int n) {
        for (; n > 0; n -= 64) p.getInventory().add(new ItemStack(item, Math.min(64, n)));
    }

    /** Sets how a town and an empire stand, with nothing changed today. */
    private static void stand(ServerPlayer p, Town town, String empire, int meter, Stance stance) {
        Relations.restore(p.server, Side.town(town.id()), Empire.side(empire), new Relation(meter, stance, 0, 0, 0));
    }

    private static int meter(ServerPlayer p, Town town, String empire) {
        return Empires.relation(p.server, town.id(), empire).meter();
    }

    /** One empire for every twelve stars, each with a home, and each a people that can walk. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void theGalaxyIsFullOfEmpires(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var realms = EmpireRealms.realms(server);
        helper.assertTrue(realms.size() >= 20 && realms.keySet().containsAll(Empires.all().keySet().stream().filter(id -> !Empires.get(id).orElseThrow().core()).toList()),
                "About twenty-five empires, the written four among them: " + realms.size());
        var land = EmpireRealms.forTestsLand(server);
        for (var r : realms.values()) {
            helper.assertTrue(r.id().equals(land.get(r.home())), r.id() + " holds its home");
            var body = EmpireRealms.body(helper.getLevel(), r.id());
            helper.assertTrue(!body.parts().isEmpty() && StatCalculator.profile(body, PartDataLoader.INSTANCE).canMove(), r.id() + "'s people are a body that walks");
        }
        helper.succeed();
    }

    /**
     * First contact, then everything that can be asked of an empire: a trade pact, an embassy, a demand, a star
     * bought along the pact, an alliance and its ship, war and peace.
     */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void anEmpireIsHailedAndEveryOptionAnswers(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Farhail");
        var server = p.server;
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id();
        Empire e = realm.empire();
        int star = EmpireRealms.forTestsBorderStar(server, id);
        String place = EmpireLand.STAR + star, home = EmpireLand.STAR + realm.home();
        List<String> deeds = new ArrayList<>();
        Consumer<DeedEvent> hear = ev -> { if (ev.getServerPlayer() == p) deeds.add(ev.getDeed()); };
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false, DeedEvent.class, hear);
        try {
            // First contact is written down with who made it, once.
            helper.assertTrue(EmpireRealms.Data.get(server).contact(town.id(), id).isEmpty(), "They haven't met");
            helper.assertTrue(!Empires.act(p, place, "pact", "", true), "Nobody hails a star from the ground of another");
            helper.assertTrue(EmpireRealms.Data.get(server).contact(town.id(), id).isEmpty(), "And that is no contact");
            stand(p, town, id, 0, Stance.NEUTRAL);
            helper.assertTrue(!Empires.act(p, place, "pact", "", false), "No pact with strangers");
            var met = EmpireRealms.Data.get(server).contact(town.id(), id).orElseThrow();
            helper.assertTrue(met.player().equals(p.getGameProfile().getName()) && met.day() == WorldClock.day(server), "First contact is written down: " + met);
            helper.assertTrue(EmpireRealms.Data.get(server).firstContact(id).isPresent(), "And the first of anyone's");

            // A pact, and a tenth more for every lot.
            stand(p, town, id, 40, Stance.NEUTRAL);
            Spice sold = Empires.wants(server, place).iterator().next(); // each post buys three spices
            int before = Empires.pays(server, town.id(), place, sold);
            helper.assertTrue(Empires.act(p, place, "pact", "", false) && !Empires.act(p, place, "pact", "", false), "One trade pact at 40");
            helper.assertTrue(Empires.pays(server, town.id(), place, sold) >= before, "A pact pays no less: " + before);
            helper.assertTrue(!Empires.act(p, place, "star", "", false), "No star until enough is sold");

            // An embassy is paid for and warms them each dawn.
            helper.assertTrue(!Empires.act(p, place, "embassy", "", false), "No embassy for nothing");
            Money.earn(p, EmpireRules.EMBASSY_PRICE, "test");
            helper.assertTrue(Empires.act(p, place, "embassy", "", false) && Money.balance(p) == 0, "An embassy is paid for");
            int m = meter(p, town, id);
            Empires.dawn(server, WorldClock.day(server) + 1);
            helper.assertTrue(meter(p, town, id) == m + EmpireRules.EMBASSY_A_DAY, "And warms them each dawn: " + m + " to " + meter(p, town, id));

            // Selling along the pact until they will part with a star.
            give(p, Empires.item(sold), EmpireRules.LOTS_FOR_STAR * SpiceRules.LOT);
            helper.assertTrue(Empires.act(p, place, "sellall", sold.id, false), "Thirty lots are sold");
            helper.assertTrue(Empires.screen(p, place).getInt("Pact") == EmpireRules.LOTS_FOR_STAR, "And counted: " + Empires.screen(p, place).getInt("Pact"));
            helper.assertTrue(Money.balance(p) > 0 && Money.pay(p, Money.balance(p), "test"), "And paid for");
            helper.assertTrue(!Empires.act(p, place, "star", "", false), "A star isn't given away");
            Money.earn(p, 640, "test");
            helper.assertTrue(!Empires.act(p, home, "star", "", false), "Nor is a home star ever sold");
            var screen = Empires.screen(p, place);
            int price = screen.getInt("StarPrice"), had = Money.balance(p);
            helper.assertTrue(price > 0 && screen.contains("Body") && screen.getCompound("About").getString("Name").equals(e.name()) && screen.getList("Jobs", 10).size() == EmpireJob.OPEN,
                    "The hail screen has the envoy, the price and three jobs");
            helper.assertTrue(Empires.act(p, place, "star", "", false), "The star is bought");
            helper.assertTrue((EmpireLand.TOWN + town.id()).equals(EmpireRealms.forTestsLand(server).get(star)) && Money.balance(p) == had - price, "It is the town's, for " + price);
            helper.assertTrue(Empires.postEmpire(server, place).isEmpty(), "Nobody else is hailed there now");
            p.getInventory().clearContent();

            // A demand they laugh at, and not again this week.
            stand(p, town, id, 40, Stance.NEUTRAL);
            helper.assertTrue(Empires.act(p, home, "demand", "", false) && meter(p, town, id) < 40, "A demand costs standing");
            helper.assertTrue(!Empires.act(p, home, "demand", "", false), "One demand a week");

            // An ally lends a ship. It flies beside its pilot, fights monsters, and goes home when told.
            helper.assertTrue(!Empires.act(p, home, "ship", "", false), "No ship but from an ally");
            stand(p, town, id, 80, Stance.NEUTRAL);
            helper.assertTrue(Empires.act(p, home, "ally", "", false), "At 80 they ally");
            helper.assertTrue(Empires.act(p, home, "ship", "", false) && Empires.screen(p, home).getBoolean("Ship"), "And lend a ship");
            var ship = EmpireShips.forTestsJoin(p, id).orElseThrow();
            var foe = EntityType.HUSK.create(helper.getLevel());
            foe.moveTo(p.getX() + 3, p.getY() + 1, p.getZ(), 0, 0);
            foe.setNoAi(true);
            helper.getLevel().addFreshEntity(foe);
            boolean fights = EmpireShips.forTestsFights(ship, foe);
            foe.discard();
            helper.assertTrue(fights, "It fights what comes for its pilot");
            helper.assertTrue(EmpireShips.forTestsFlying(p, id).isPresent() && !ship.hurt(p.damageSources().playerAttack(p), 5), "Its pilot can't harm it");
            helper.assertTrue(Empires.act(p, home, "ship", "", false) && EmpireShips.forTestsFlying(p, id).isEmpty() && ship.isRemoved(), "Sent home, it goes");

            // A new pilot's fleet has room for one: a second ally's ship waits until the first goes home.
            EmpireGen.Realm second = realm(helper, 2);
            String there = EmpireLand.STAR + second.home();
            stand(p, town, id, 80, Stance.ALLIED);
            stand(p, town, second.id(), 80, Stance.ALLIED);
            helper.assertTrue(dev.primordia.neoforge.voyage.Deeds.fleet(p) == 1 && Empires.act(p, home, "ship", "", false), "One ship at rank 1");
            helper.assertTrue(!Empires.act(p, there, "ship", "", false), "And no second");
            helper.assertTrue(Empires.act(p, home, "ship", "", false) && Empires.act(p, there, "ship", "", false) && Empires.act(p, there, "ship", "", false), "Until the first goes home");

            // War ends what was agreed, and peace doesn't bring it back.
            stand(p, town, id, 40, Stance.NEUTRAL);
            helper.assertTrue(Empires.act(p, home, "war", "", false), "War is declared");
            screen = Empires.screen(p, home);
            helper.assertTrue(!screen.contains("Pact") && !screen.getBoolean("Embassy"), "The pact and the embassy are gone");
            helper.assertTrue(!Empires.act(p, home, "job", "0", false) && !Empires.act(p, home, "pact", "", false), "No work and no pact for an enemy");
            stand(p, town, id, 0, Stance.WAR);
            helper.assertTrue(Empires.act(p, home, "peace", "", false) && Empires.relation(server, town.id(), id).stance() == Stance.NEUTRAL, "Peace is made");

            for (String deed : List.of(DeedEvent.EMPIRE_MET, DeedEvent.SPICE_SOLD, DeedEvent.ALLIANCE, DeedEvent.PEACE_MADE))
                helper.assertTrue(deeds.contains(deed), "The badges heard of " + deed + ": " + deeds);

            // The screen for anyone else, and a restart.
            var again = EmpireRealms.Data.forTestsReload(server);
            helper.assertTrue(again.contact(town.id(), id).equals(EmpireRealms.Data.get(server).contact(town.id(), id)), "Contacts are saved");
            helper.assertTrue(again.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()).equals(EmpireRealms.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess())), "All of it is");
            helper.succeed();
        } finally {
            NeoForge.EVENT_BUS.unregister(hear);
            forget(p, town, id);
        }
    }

    /** Three war parties beaten at a star and the empire gives it up. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void anEmpireBeatenAtAStarCedesIt(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Starfell");
        var server = p.server;
        String id = realm(helper, 1).id();
        int star = EmpireRealms.forTestsBorderStar(server, id);
        BlockPos anchor = helper.absolutePos(new BlockPos(3, 2, 3));
        try {
            stand(p, town, id, 0, Stance.NEUTRAL);
            helper.assertTrue(Empires.act(p, EmpireLand.STAR + star, "war", "", false), "War is declared");
            for (int i = 0; i < EmpireRules.PARTIES_TO_PEACE; i++) {
                helper.assertTrue(id.equals(EmpireRealms.forTestsLand(server).get(star)), "They hold it still");
                var party = Empires.forTestsMuster(p, helper.getLevel(), id, EmpireLand.STAR + star, false, anchor).orElseThrow();
                List.copyOf(Empires.forTestsMembers(party)).forEach(Entity::discard);
                Empires.forTestsStep(server);
            }
            helper.assertTrue((EmpireLand.TOWN + town.id()).equals(EmpireRealms.forTestsLand(server).get(star)), "The star is the town's");
            helper.assertTrue(Empires.relation(server, town.id(), id).stance() == Stance.NEUTRAL, "And the war is over");
            helper.succeed();
        } finally {
            forget(p, town, id);
        }
    }

    /** Written favours come first and one at a time, then three jobs that stay until they are done; a home town has work too. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void jobsAreHandedInPaidAndReplaced(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Errandale");
        var server = p.server;
        String id = "primordia:vashti";
        String place = EmpireLand.STAR + EmpireRealms.realms(server).get(id).home();
        List<EmpireJob> favours = Empires.get(id).orElseThrow().favours();
        try {
            stand(p, town, id, 0, Stance.NEUTRAL);
            for (EmpireJob f : favours) {
                var open = Jobs.forTestsOpen(server, town.id(), id);
                helper.assertTrue(open.size() == 1 && open.get(0).same(f), "One favour at a time, in order: " + open);
                p.getInventory().clearContent();
                helper.assertTrue(!Empires.act(p, place, "job", "0", false), "It isn't done yet: " + f.kind());
                if (f.kind() == EmpireJob.Kind.CONTACT) Empires.act(p, EmpireLand.STAR + EmpireRealms.realms(server).get(f.target()).home(), "gift", "", false);
                else give(p, Empires.item(Spice.byId(f.target()).orElseThrow()), f.need());
                int m = meter(p, town, id), had = Money.balance(p);
                helper.assertTrue(Empires.act(p, place, "job", "0", false), "Handed in: " + f);
                helper.assertTrue(Money.balance(p) == had + f.pay() && p.getInventory().countItem(Items.EMERALD) == 0 && meter(p, town, id) == m + f.standing(), "Paid " + f.pay() + " and thought better of");
                if (f.kind() == EmpireJob.Kind.DELIVER) helper.assertTrue(p.getInventory().countItem(Empires.item(Spice.byId(f.target()).orElseThrow())) == 0, "The spice is handed over");
            }
            var open = Jobs.forTestsOpen(server, town.id(), id);
            helper.assertTrue(open.size() == EmpireJob.OPEN && open.stream().allMatch(j -> j.kind().live), "Then three jobs, none of a kind that can't be done yet: " + open);
            Empires.dawn(server, WorldClock.day(server) + 1);
            helper.assertTrue(Jobs.forTestsOpen(server, town.id(), id).equals(open), "They wait as long as you like");

            // Your own town: finish what can be finished here and see only that one replaced.
            boolean corsairs = false, delivered = false;
            for (int i = 0; i < 40 && !(corsairs && delivered); i++) {
                var mine = Jobs.forTestsOpen(server, town.id(), Jobs.TOWN);
                helper.assertTrue(mine.size() == EmpireJob.OPEN, "A town has three jobs: " + mine);
                int at = -1;
                for (int k = 0; k < mine.size(); k++) if (mine.get(k).kind() == EmpireJob.Kind.CORSAIRS || mine.get(k).kind() == EmpireJob.Kind.DELIVER) at = k;
                if (at < 0) break;
                EmpireJob j = mine.get(at);
                p.getInventory().clearContent();
                if (j.kind() == EmpireJob.Kind.CORSAIRS) {
                    for (int k = 0; k < j.need(); k++) {
                        helper.assertTrue(!Empires.act(p, Jobs.TOWN, "job", String.valueOf(at), false), "Not before the last Corsair is down");
                        Jobs.forTestsCorsairDown(p, j.target());
                    }
                    corsairs = true;
                } else {
                    give(p, Empires.item(Spice.byId(j.target()).orElseThrow()), j.need());
                    delivered = true;
                }
                helper.assertTrue(Empires.act(p, Jobs.TOWN, "job", String.valueOf(at), false), "Handed in at home: " + j);
                var after = Jobs.forTestsOpen(server, town.id(), Jobs.TOWN);
                var stay = new ArrayList<>(mine);
                stay.remove(at);
                helper.assertTrue(after.size() == EmpireJob.OPEN && after.stream().filter(a -> stay.stream().anyMatch(a::same)).count() == 2, "Only the finished one is replaced: " + after);
            }
            helper.assertTrue(delivered || corsairs, "Something here could be done");
            helper.succeed();
        } finally {
            forget(p, town, id);
        }
    }

    private static void forget(ServerPlayer p, Town town, String empire) {
        p.getInventory().clearContent();
        EmpireRealms.forTestsForget(p.server, town.id(), p.getUUID(), empire);
        Empires.forTestsForget(p.server, town.id(), p.getUUID());
    }
}
