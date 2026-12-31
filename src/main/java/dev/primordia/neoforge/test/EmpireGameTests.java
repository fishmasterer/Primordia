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

    /** Who holds the Reach's stars is saved as what changed since the world was made, and comes back the same. */
    @GameTest(template = "floor", batch = "save")
    public static void theReachIsSavedByWhatChanged(GameTestHelper helper) {
        var reg = helper.getLevel().registryAccess();
        java.util.Map<Integer, String> start = java.util.Map.of(1300, "primordia:realm_r1300", 1301, "primordia:realm_r1300", 1302, "primordia:realm_r1302", 1303, "primordia:realm_r1302");
        var d = EmpireRealms.Data.forTestsReach(java.util.Map.of(5, "primordia:vashti"), start);
        helper.assertTrue(d.forTestsLand().size() == 5, "Everyone has the stars they began with: " + d.forTestsLand());
        helper.assertTrue(d.save(new net.minecraft.nbt.CompoundTag(), reg).getCompound("Land").size() == 1, "And none of it is saved");
        d.forTestsLand().put(1301, "primordia:realm_r1302"); // taken
        d.forTestsLand().remove(1303); // given up
        d.forTestsLand().put(1400, "primordia:realm_r1300"); // settled
        var now = java.util.Map.copyOf(d.forTestsLand());
        var tag = d.save(new net.minecraft.nbt.CompoundTag(), reg);
        helper.assertTrue(tag.getCompound("Land").size() == 3 && java.util.Arrays.equals(tag.getIntArray("Freed"), new int[]{1303}), "Only what changed is saved: " + tag.get("Land") + tag.get("Freed"));
        // Saved again before anybody asks who holds what, it loses nothing.
        var back = d.forTestsAgain(reg).forTestsAgain(reg);
        back.forTestsFill(start);
        helper.assertTrue(back.forTestsLand().equals(now), "It survives a restart: " + back.forTestsLand());
        // More shells later bring their own empires, and give back nothing.
        var more = new java.util.HashMap<>(start);
        more.put(2000, "primordia:realm_r2000");
        back.forTestsFill(more);
        helper.assertTrue(back.forTestsLand().size() == now.size() + 1 && !back.forTestsLand().containsKey(1303), "More stars change none of it: " + back.forTestsLand());
        back.forTestsLand().put(1303, "primordia:vashti");
        helper.assertTrue(!back.save(new net.minecraft.nbt.CompoundTag(), reg).contains("Freed"), "A star held again isn't free");
        helper.succeed();
    }

    /** Spice, loaded into the hold of the player's ship: it trades from there, as in Spore. */
    private static void give(ServerPlayer p, Item item, int n) {
        TestCargo.load(p, item, n);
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
        for (var e : Empires.all().entrySet()) {
            var here = Empires.get(e.getKey()).orElseThrow();
            if (e.getValue().core()) {
                helper.assertTrue(here.equals(e.getValue()), "The Gloam are the same in every world");
                continue;
            }
            helper.assertTrue(e.getValue().names().contains(here.name()) && here.body().isEmpty(), "A name from its list and no set design: " + here);
            var body = EmpireRealms.body(helper.getLevel(), e.getKey());
            helper.assertTrue(body.paint().base() == here.colour() && !body.id().equals(dev.primordia.neoforge.progress.ApexDesigns.idOf(net.minecraft.resources.ResourceLocation.parse(e.getValue().body()))),
                    e.getKey() + "'s people are this world's own, in its colour");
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
            helper.assertTrue(!Empires.act(p, place, "star", "4", false), "No star until the pact's bar is full");

            // An embassy is paid for and warms them each dawn.
            helper.assertTrue(!Empires.act(p, place, "embassy", "", false), "No embassy for nothing");
            Money.earn(p, EmpireRules.EMBASSY_PRICE, "test");
            helper.assertTrue(!Empires.act(p, place, "embassy", "", false), "Nor before a first alliance");
            dev.primordia.neoforge.voyage.Deeds.forTestsBadge(p, "alliance", 1);
            helper.assertTrue(Empires.act(p, place, "embassy", "", false) && Money.balance(p) == 0, "An embassy is paid for");
            helper.assertTrue(p.getInventory().countItem(dev.primordia.neoforge.voyage.Embassies.ITEM.get()) == 1 && !dev.primordia.neoforge.voyage.Embassies.forTestsOpen(server, town.id(), id), "It is a building to stand by them");
            dev.primordia.neoforge.voyage.Embassies.forTestsOld(server, town.id(), id);
            int m = meter(p, town, id);
            Empires.dawn(server, WorldClock.day(server) + 1);
            // The embassy's day, and the pact's day of trade, which they remember too.
            helper.assertTrue(meter(p, town, id) >= m + EmpireRules.EMBASSY_A_DAY, "And warms them each dawn: " + m + " to " + meter(p, town, id));
            helper.assertTrue(Empires.screen(p, place).getInt("Pact") > 0, "A day of trade fills the pact's bar: " + Empires.screen(p, place).getInt("Pact"));

            // Spice sold along the pact (it pays, but the bar fills by days, not lots).
            give(p, Empires.item(sold), SpiceRules.LOT);
            helper.assertTrue(Empires.act(p, place, "sellall", sold.id, false), "A lot is sold");

            // A full bar, and an offer they can't refuse.
            Empires.forTestsPactBar(server, town.id(), id, 100);
            helper.assertTrue(Money.pay(p, Money.balance(p), "test") || Money.balance(p) == 0, "An empty purse");
            helper.assertTrue(!Empires.act(p, place, "star", "4", false), "A star isn't given away");
            Money.earn(p, dev.primordia.core.voyage.Deals.STAR_OFFERS[4], "test");
            helper.assertTrue(!Empires.act(p, home, "star", "4", false), "Nor is a home star ever sold");
            var screen = Empires.screen(p, place);
            int price = screen.getIntArray("StarOffers")[4], had = Money.balance(p);
            helper.assertTrue(price > 0 && screen.contains("Body") && screen.getCompound("About").getString("Name").equals(e.name()) && screen.getList("Jobs", 10).size() == EmpireJob.OPEN,
                    "The hail screen has the envoy, the offers and three jobs");
            helper.assertTrue(Empires.act(p, place, "star", "4", false), "The top offer buys the star");
            helper.assertTrue((EmpireLand.TOWN + town.id()).equals(EmpireRealms.forTestsLand(server).get(star)) && Money.balance(p) == had - price, "It is the town's, for " + price);
            helper.assertTrue(Empires.postEmpire(server, place).isEmpty(), "Nobody else is hailed there now");
            p.getInventory().clearContent();

            // A demand they laugh at, and not again this week.
            stand(p, town, id, 40, Stance.NEUTRAL);
            helper.assertTrue(Empires.act(p, home, "demand", "", false) && meter(p, town, id) < 40, "A demand costs standing");
            helper.assertTrue(!Empires.act(p, home, "demand", "", false), "One demand a week");

            // An ally sends a ship. It flies beside its pilot, fights monsters, and goes home when told.
            helper.assertTrue(!Empires.act(p, home, "ship", "", false), "No ship but from an ally");
            stand(p, town, id, 80, Stance.NEUTRAL);
            Empires.forTestsAllyRoll(true);
            helper.assertTrue(Empires.act(p, home, "ally", "", false), "At 80, when the roll comes up, they ally");
            Empires.forTestsAllyRoll(null);
            EmpireShips.forTestsSecond(p);
            helper.assertTrue(Empires.screen(p, home).getBoolean("Ship"), "And send a ship by themselves");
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

            // A new pilot's fleet has room for one: a second ally's ship takes the first one's place.
            EmpireGen.Realm second = realm(helper, 2);
            String there = EmpireLand.STAR + second.home();
            stand(p, town, id, 80, Stance.ALLIED);
            stand(p, town, second.id(), 80, Stance.ALLIED);
            helper.assertTrue(dev.primordia.neoforge.voyage.Deeds.fleet(p) == 1 && Empires.act(p, home, "ship", "", false), "Room for one ship to begin with");
            helper.assertTrue(EmpireShips.forTestsFleet(p).equals(List.of(id)), "The first ally's");
            EmpireShips.forTestsSecond(p);
            helper.assertTrue(EmpireShips.forTestsFleet(p).equals(List.of(second.id())), "A new ally's takes its place: " + EmpireShips.forTestsFleet(p));
            EmpireShips.forTestsSecond(p);
            helper.assertTrue(EmpireShips.forTestsFleet(p).equals(List.of(second.id())), "And neither sends another unasked");
            var lost = EmpireShips.forTestsJoin(p, second.id()).orElseThrow();
            lost.die(lost.damageSources().generic());
            helper.assertTrue(EmpireShips.forTestsFleet(p).isEmpty() && !Empires.act(p, there, "ship", "", false), "Shot down, it is gone, and they send no other today");

            // War ends what was agreed, and peace doesn't bring it back.
            stand(p, town, id, 40, Stance.NEUTRAL);
            helper.assertTrue(Empires.act(p, home, "war", "", false), "War is declared");
            screen = Empires.screen(p, home);
            helper.assertTrue(!screen.contains("Pact") && !screen.getBoolean("Embassy"), "The pact and the embassy are gone");
            helper.assertTrue(!Empires.act(p, home, "job", "0", false) && !Empires.act(p, home, "pact", "", false), "No work and no pact for an enemy");
            stand(p, town, id, 0, Stance.WAR);
            Money.earn(p, Empires.screen(p, home).getIntArray("PeaceOffers")[4], "test");
            helper.assertTrue(Empires.act(p, home, "peace", "4", false) && Empires.relation(server, town.id(), id).stance() == Stance.NEUTRAL, "Peace is made");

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
            // From the third beaten party they may sue; by the fifth they do. Taking their peace cedes the star.
            for (int i = 0; i < EmpireRules.PARTIES_TO_PEACE + 2 && dev.primordia.neoforge.voyage.Talks.forTestsCalls(p).stream()
                    .noneMatch(c -> c.kind() == dev.primordia.core.voyage.talk.Calls.Kind.SUE); i++) {
                helper.assertTrue(id.equals(EmpireRealms.forTestsLand(server).get(star)), "They hold it still");
                var party = Empires.forTestsMuster(p, helper.getLevel(), id, EmpireLand.STAR + star, false, anchor).orElseThrow();
                List.copyOf(Empires.forTestsMembers(party)).forEach(Entity::discard);
                Empires.forTestsStep(server);
            }
            helper.assertTrue(id.equals(EmpireRealms.forTestsLand(server).get(star)), "Nothing is ceded until the town takes their peace");
            helper.assertTrue(Empires.act(p, dev.primordia.neoforge.voyage.Talks.CALL + id, "sue_yes", "", true), "The town takes it");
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
                int pay = open.get(0).pay(); // as the empire's quirk scales it (empires with minds)
                p.getInventory().clearContent();
                helper.assertTrue(!Empires.act(p, place, "job", "0", false), "It isn't done yet: " + f.kind());
                if (f.kind() == EmpireJob.Kind.CONTACT) Empires.act(p, EmpireLand.STAR + EmpireRealms.realms(server).get(f.target()).home(), "gift", "", false);
                else give(p, Empires.item(Spice.byId(f.target()).orElseThrow()), f.need());
                int m = meter(p, town, id), had = Money.balance(p);
                helper.assertTrue(Empires.act(p, place, "job", "0", false), "Handed in: " + f);
                helper.assertTrue(Money.balance(p) == had + pay && p.getInventory().countItem(Items.EMERALD) == 0 && meter(p, town, id) == m + f.standing(), "Paid " + pay + " and thought better of");
                if (f.kind() == EmpireJob.Kind.DELIVER) helper.assertTrue(TestCargo.held(p, Empires.item(Spice.byId(f.target()).orElseThrow())) == 0, "The spice is handed over");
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

    /** A team that has charted the stars nearest home, so there is somewhere for a hunt to lead. */
    private static java.util.Set<Integer> travel(ServerPlayer p, int n) {
        var g = dev.primordia.neoforge.voyage.Galaxies.galaxy(p.server);
        java.util.Set<Integer> out = new java.util.HashSet<>();
        g.stars().stream().sorted(java.util.Comparator.comparingDouble(g.home()::distance)).limit(n).forEach(s -> {
            dev.primordia.neoforge.voyage.Galaxies.forTestsReveal(p, s.address());
            out.add(s.address());
        });
        return out;
    }

    /**
     * A FETCH hunt from offer to hand-in: an empire tells where by clues that lead to one star among a few on the map
     * and one planet there; the case opens for the town that hunts it and nobody else; what is in it is handed in for
     * pay and standing; the job saves and loads with its clues.
     */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 200)
    public static void aHuntIsFoundByCluesAndHandedIn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), rival = TestPlayers.mock(helper);
        Town town = town(helper, p, "Seekham");
        var server = p.server;
        String id = "primordia:vashti"; // a Trader: offers both kinds
        try {
            stand(p, town, id, 0, Stance.NEUTRAL);
            travel(p, 14);
            EmpireJob fetch = null, seek = null;
            for (int serial = 0; serial < 12 && (fetch == null || seek == null); serial++)
                for (EmpireJob j : dev.primordia.neoforge.voyage.Hunts.forTestsChoices(server, town.id(), id, serial)) {
                    if (j.kind() == EmpireJob.Kind.FETCH && fetch == null) fetch = j;
                    if (j.kind() == EmpireJob.Kind.SEEK && seek == null) seek = j;
                }
            helper.assertTrue(fetch != null && seek != null, "A Trader offers both a FETCH and a SEEK hunt once there is somewhere to go");
            var g = dev.primordia.neoforge.voyage.Galaxies.galaxy(server);
            int star = dev.primordia.core.galaxy.StarPlanets.star(dev.primordia.core.galaxy.PlanetId.ofDimension(fetch.target()).orElseThrow()).orElseThrow();
            var known = dev.primordia.core.galaxy.Charting.known(g, dev.primordia.neoforge.voyage.Galaxies.Data.get(server).charted(town.id()), dev.primordia.core.galaxy.Charting.sight(2));
            var left = dev.primordia.core.galaxy.Clues.candidates(g, fetch.clues(), known.keySet());
            helper.assertTrue(left.contains(star) && left.size() >= 3 && left.size() <= 8, "Its clues leave a few stars, the right one among them: " + left);
            helper.assertTrue(fetch.clues().stream().anyMatch(c -> c.type().planet()), "And say which planet");

            Jobs.forTestsPut(server, town.id(), id, List.of(fetch));
            String key = dev.primordia.neoforge.voyage.Hunts.key(town.id(), id, fetch);
            String place = EmpireLand.STAR + EmpireRealms.realms(server).get(id).home();
            helper.assertTrue(!Empires.act(p, place, "job", "0", false), "Not handed in before it is found");
            var hail = Jobs.forTestsRows(p, town.id(), id).getCompound(0);
            var map = dev.primordia.neoforge.voyage.Hunts.forTestsChart(p).getCompound(0);
            helper.assertTrue(!hail.contains("Target") && !map.contains("Target") && map.getList("Clues", 8).size() == fetch.clues().size(),
                    "The screens get the clues and never the place: " + hail + " " + map);

            BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
            Entity box = dev.primordia.neoforge.voyage.Hunts.forTestsPutOut(helper.getLevel(), at, key);
            dev.primordia.neoforge.voyage.Hunts.forTestsOpen(rival, box);
            helper.assertTrue(rival.getInventory().items.stream().noneMatch(st -> st.is(dev.primordia.neoforge.voyage.Hunts.LOST_CARGO.get())), "The case stays sealed to anyone else");
            dev.primordia.neoforge.voyage.Hunts.forTestsOpen(p, box);
            dev.primordia.neoforge.voyage.Hunts.forTestsOpen(p, box);
            helper.assertTrue(p.getInventory().countItem(dev.primordia.neoforge.voyage.Hunts.LOST_CARGO.get()) == 1, "The town's member takes what is in it, once");
            helper.assertTrue(Jobs.forTestsProgress(p, town.id(), id).get(0) == 1, "Which is all the job asks");
            helper.assertTrue(Jobs.read(Jobs.write(fetch)).orElseThrow().equals(fetch), "A hunt saves and loads with its clues");

            int m = meter(p, town, id), had = Money.balance(p);
            helper.assertTrue(Empires.act(p, place, "job", "0", false), "Handed in");
            helper.assertTrue(Money.balance(p) == had + fetch.pay() && meter(p, town, id) == m + fetch.standing(), "Paid, and thought better of");
            helper.assertTrue(p.getInventory().countItem(dev.primordia.neoforge.voyage.Hunts.LOST_CARGO.get()) == 0, "What was found is handed over");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Hunts.forTestsHunts(server, town.id()).containsKey(key), "And the hunt is over");
            dev.primordia.neoforge.voyage.Hunts.forTestsCases(helper.getLevel(), at, key).forEach(Entity::discard);
            helper.succeed();
        } finally {
            forget(p, town, id);
            dev.primordia.neoforge.voyage.Galaxies.forTestsForget(server, List.of(town.id(), p.getUUID()), -1);
        }
    }

    /** A SEEK hunt's ship adrift gives its log to the hunting town's member who comes alongside, once no Corsair guards it. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 200)
    public static void aDriftingShipGivesItsLogOnceItsGuardsAreDown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Driftwick");
        var server = p.server;
        String id = "primordia:vashti";
        EmpireJob seek = new EmpireJob(EmpireJob.Kind.SEEK, "120", 1, 40, 6).withClues(List.of(dev.primordia.core.galaxy.Clues.Clue.kind(dev.primordia.core.galaxy.Star.Kind.BLUE)));
        Jobs.forTestsPut(server, town.id(), id, List.of(seek));
        String key = dev.primordia.neoforge.voyage.Hunts.key(town.id(), id, seek);
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        var guard = dev.primordia.neoforge.voyage.Voids.forTestsCorsair(helper.getLevel(), at.above(6));
        var drifter = dev.primordia.neoforge.voyage.Hunts.forTestsDrifter(helper.getLevel(), net.minecraft.world.phys.Vec3.atCenterOf(at.east(3)), key);
        helper.runAfterDelay(45, () -> {
            helper.assertTrue(p.getInventory().countItem(dev.primordia.neoforge.voyage.Hunts.SHIP_LOG.get()) == 0, "Not while a Corsair is near");
            guard.discard();
        });
        helper.runAfterDelay(90, () -> {
            try {
                helper.assertTrue(p.getInventory().countItem(dev.primordia.neoforge.voyage.Hunts.SHIP_LOG.get()) == 1, "The log, once the guard is gone");
                helper.assertTrue(Jobs.forTestsProgress(p, town.id(), id).get(0) == 1, "Which is all the job asks");
                helper.succeed();
            } finally {
                drifter.discard();
                forget(p, town, id);
            }
        });
    }

    /** The galaxy map brings the Crossing board, which follows the town's peace, allies and colonies, and looking makes nobody meet the Gloam. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 200)
    public static void theCrossingBoardSaysWhatTheTripWouldBeLike(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Crossford");
        var server = p.server;
        String gloam = Empires.core().orElseThrow().getKey(), ally = "primordia:vashti";
        Entity ship = null;
        try {
            var body = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, helper.getLevel(), helper.absolutePos(new BlockPos(3, 5, 3)),
                    dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).with(dev.primordia.core.voyage.ShipPart.PULSE_CANNON));
            ship = body;
            var board = crossing(p, body);
            helper.assertTrue(says(board).size() == 4 && board.getInt("Warps") > 3 && !board.getBoolean("Open"), "Four lines, a long way, and no drive for it: " + board);
            helper.assertTrue(says(board).get(1).equals("fleet.none") && says(board).get(3).startsWith("gloam.war"), "Alone, at war: " + board);
            helper.assertTrue(!Relations.ledger(server).known(Side.town(town.id()), Empire.side(gloam)), "Looking at the board meets nobody");

            // The map's part about the town's own nation: nothing yet, then a star by its colony on a Sheltered world.
            String world = "primordia:scald";
            var nation = dev.primordia.neoforge.voyage.Jumps.chart(p, body).getCompound("Nation");
            helper.assertTrue(nation.getInt("Need") == 4 && nation.getIntArray("Counts").length == 0 && nation.getString("Town").endsWith(town.id().toString()), "No star yet: " + nation);
            dev.primordia.neoforge.voyage.Climates.forTestsLevel(server, world, 1);
            dev.primordia.neoforge.voyage.Voyage.Data.get(server).putOutpost(dev.primordia.core.voyage.Outpost.found(town.id(), world, world, 0, 64, 0, 1));
            nation = dev.primordia.neoforge.voyage.Jumps.chart(p, body).getCompound("Nation");
            int[] counts = nation.getIntArray("Counts");
            helper.assertTrue(counts.length == 1 && nation.getCompound("Worlds").getString("" + counts[0]).equals("sheltered"), "One star, by its Sheltered world: " + nation);

            // The post that pays best for what the colony has gathered, at its price of today; none while there is nothing to sell.
            helper.assertTrue(!nation.contains("Best"), "Nothing to sell yet: " + nation);
            Empires.forTestsStored(server, dev.primordia.neoforge.voyage.Voyage.Data.get(server).outposts(town.id()).values().iterator().next(), 2 * dev.primordia.core.voyage.SpiceRules.LOT);
            var best = dev.primordia.neoforge.voyage.Jumps.chart(p, body).getCompound("Nation").getCompound("Best");
            helper.assertTrue(best.getString("Spice").equals("emberpepper") && !best.getBoolean("Held") && best.getInt("Pays") > 0, "The best post for its spice: " + best);
            int most = Empires.owners(server).keySet().stream().mapToInt(post -> Empires.pays(server, town.id(), post, dev.primordia.core.voyage.Spice.EMBERPEPPER)).max().orElse(0);
            helper.assertTrue(best.getInt("Pays") <= most && Empires.pays(server, town.id(), best.getString("Planet"), dev.primordia.core.voyage.Spice.EMBERPEPPER) == best.getInt("Pays"), "It is today's price there: " + best + ", most " + most);
            helper.assertTrue(!Relations.ledger(server).known(Side.town(town.id()), Empire.side(gloam)), "Asking prices meets nobody");

            // With the Kindling the board lists the Gloam's worlds instead.
            helper.assertTrue(!crossing(p, body).contains("Woken"), "Not before the Kiln is lit");
            dev.primordia.neoforge.voyage.Kiln.forTestsLight(p);
            board = crossing(p, body);
            helper.assertTrue(board.contains("Woken") && board.getList("Woken", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty() && board.getInt("Left") == dev.primordia.core.voyage.Kindling.CHARGES, "None woken, every use left: " + board);
            dev.primordia.neoforge.voyage.Kiln.forTestsForget(server);

            stand(p, town, ally, 80, Stance.ALLIED);
            board = crossing(p, body);
            helper.assertTrue(says(board).get(1).equals("fleet.one") && says(board).get(3).startsWith("gloam.war"), "A friend, and war: " + board);
            stand(p, town, gloam, 0, Stance.NEUTRAL);
            board = crossing(p, body);
            helper.assertTrue(says(board).get(1).equals("fleet.home") && says(board).get(3).equals("gloam.peace") && board.getString("Odds").equals("calm"), "At peace the friend stays at home: " + board);
            helper.succeed();
        } finally {
            dev.primordia.neoforge.voyage.Kiln.forTestsForget(server);
            dev.primordia.neoforge.voyage.Voyage.Data.get(server).forTestsRemoveOutpost(town.id(), "primordia:scald");
            dev.primordia.neoforge.voyage.Climates.forTestsForget(server, "primordia:scald");
            if (ship != null) ship.discard();
            forget(p, town, ally);
        }
    }

    private static net.minecraft.nbt.CompoundTag crossing(ServerPlayer p, dev.primordia.neoforge.voyage.ShipEntity ship) {
        return dev.primordia.neoforge.voyage.Jumps.chart(p, ship).getCompound("Crossing");
    }

    private static List<String> says(net.minecraft.nbt.CompoundTag board) {
        return board.getList("Lines", net.minecraft.nbt.Tag.TAG_COMPOUND).stream().map(t -> ((net.minecraft.nbt.CompoundTag) t).getString("Says")).toList();
    }

    private static void forget(ServerPlayer p, Town town, String empire) {
        p.getInventory().clearContent();
        EmpireRealms.forTestsForget(p.server, town.id(), p.getUUID(), empire);
        Empires.forTestsForget(p.server, town.id(), p.getUUID());
    }
}
