package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.voyage.Deals;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Standing;
import dev.primordia.neoforge.voyage.Talks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The comm screen's deals in the world (brief H): gifts of credits, an alliance rolled, a star and a peace bought, a pact cap. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class DealGameTests {
    private DealGameTests() {}

    private static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        Stages.completeCurrent(p);
        p.getInventory().clearContent();
        return town;
    }

    private static EmpireGen.Realm realm(GameTestHelper helper, int skip) {
        return EmpireRealms.realms(helper.getLevel().getServer()).values().stream()
                .filter(r -> r.id().startsWith(EmpireGen.ID) && !r.empire().temperament().fights()).skip(skip).findFirst().orElseThrow();
    }

    private static void stand(ServerPlayer p, Town town, String empire, int meter, Stance stance) {
        Relations.restore(p.server, Side.town(town.id()), Empire.side(empire), new Relation(meter, stance, 0, 0, 0));
        dev.primordia.neoforge.voyage.EmpireHails.forTestsDealt(p.server, town.id(), empire); // today's hello is had
    }

    private static Stance stance(ServerPlayer p, Town town, String empire) {
        return Empires.relation(p.server, town.id(), empire).stance();
    }

    private static void purse(ServerPlayer p, int n) {
        Money.pay(p, Money.balance(p), "test");
        Money.earn(p, n, "test");
    }

    private static void forget(ServerPlayer p, Town town, String... empires) {
        p.getInventory().clearContent();
        Empires.forTestsAllyRoll(null);
        for (String empire : empires) EmpireRealms.forTestsForget(p.server, town.id(), p.getUUID(), empire);
        Empires.forTestsForget(p.server, town.id(), p.getUUID());
    }

    /** A gift of credits in three sizes, paid from the purse, and the screen says how much room is left. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void aGiftOfCreditsIsTakenToHeart(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Givewell");
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), home = EmpireLand.STAR + realm.home();
        try {
            stand(p, town, id, 0, Stance.NEUTRAL);
            var screen = Empires.screen(p, home);
            int[] sums = screen.getIntArray("GiftMoney");
            helper.assertTrue(sums.length == 3 && sums[0] < sums[1] && sums[1] < sums[2], "Three sizes of gift");
            purse(p, sums[2] - 1);
            helper.assertTrue(!Empires.act(p, home, "giftmoney", "2", false), "Not without the money");
            purse(p, sums[2]);
            int left = screen.getIntArray("GiftLeft")[2];
            helper.assertTrue(Empires.act(p, home, "giftmoney", "2", false) && Money.balance(p) == 0, "A generous gift is paid for");
            helper.assertTrue(Standing.forTestsMemories(p.server, town.id(), id).containsKey(EmpireDeeds.GIFT), "And remembered");
            helper.assertTrue(Empires.screen(p, home).getIntArray("GiftLeft")[2] < Math.max(1, left), "With less room after it");
            stand(p, town, id, -60, Stance.WAR);
            purse(p, sums[0]);
            helper.assertTrue(!Empires.act(p, home, "giftmoney", "0", false) && Money.balance(p) == sums[0], "No gifts in a war");
        } finally {
            forget(p, town, id);
        }
        helper.succeed();
    }

    /** An alliance is asked for: never in the cold, one roll a day, and a yes makes it below the old line. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void anAllianceIsRefusedThenMade(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Askwell");
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), home = EmpireLand.STAR + realm.home();
        try {
            stand(p, town, id, Deals.ALLY_FLOOR - 1, Stance.NEUTRAL);
            Empires.forTestsAllyRoll(true);
            helper.assertTrue(!Empires.act(p, home, "ally", "", false) && stance(p, town, id) == Stance.NEUTRAL, "Never below the floor, whatever the roll");
            stand(p, town, id, 50, Stance.NEUTRAL);
            helper.assertTrue(Empires.screen(p, home).getString("AllyChance").equals(Deals.allyWord(Deals.allyChance(50))), "The screen says the chance in a word");
            Empires.forTestsAllyRoll(false);
            helper.assertTrue(Empires.act(p, home, "ally", "", false) && stance(p, town, id) == Stance.NEUTRAL, "They answer no");
            Empires.forTestsAllyRoll(true);
            helper.assertTrue(!Empires.act(p, home, "ally", "", false) && Empires.screen(p, home).getBoolean("AllyAsked"), "And can't be asked again today");
            Empires.forTestsNewDay(p.server, town.id(), id);
            helper.assertTrue(Empires.act(p, home, "ally", "", false) && stance(p, town, id) == Stance.ALLIED, "Another day, a yes, at 50");
            Empires.forTestsAllyRoll(null);
        } finally {
            forget(p, town, id);
        }
        helper.succeed();
    }

    /** A star bought by offer: an insult sets the bar back and is remembered; the top offer always buys it. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void aStarIsBoughtByAGenerousOffer(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Offerwell");
        var server = p.server;
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id();
        int star = EmpireRealms.forTestsBorderStar(server, id);
        String place = EmpireLand.STAR + star;
        try {
            stand(p, town, id, 40, Stance.NEUTRAL);
            helper.assertTrue(Empires.act(p, place, "pact", "", false), "A pact");
            Empires.forTestsPactBar(server, town.id(), id, 100);
            int[] offers = Empires.screen(p, place).getIntArray("StarOffers");
            helper.assertTrue(offers.length == 5 && offers[0] < offers[4], "Five offers");
            purse(p, offers[4]);
            helper.assertTrue(Empires.act(p, place, "star", "0", false), "Half its worth is answered");
            helper.assertTrue(Money.balance(p) == offers[4] && !(EmpireLand.TOWN + town.id()).equals(EmpireRealms.forTestsLand(server).get(star)), "Refused, and nothing is paid");
            helper.assertTrue(Empires.screen(p, place).getInt("Pact") == 0, "The bar starts again");
            helper.assertTrue(Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.BAD_OFFER), "And the insult is remembered");
            Empires.forTestsPactBar(server, town.id(), id, 100);
            helper.assertTrue(Empires.act(p, place, "star", "4", false), "The top offer");
            helper.assertTrue((EmpireLand.TOWN + town.id()).equals(EmpireRealms.forTestsLand(server).get(star)) && Money.balance(p) == 0, "Buys the star, for " + offers[4]);
            helper.assertTrue(Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.GOOD_OFFER), "Gladly");
        } finally {
            forget(p, town, id);
        }
        helper.succeed();
    }

    /** Peace offered for a sum (paid either way), and peace an empire sues for with a sum of its own. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void peaceIsBoughtAndPaidFor(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Truceford");
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), home = EmpireLand.STAR + realm.home();
        try {
            stand(p, town, id, -60, Stance.WAR);
            int[] offers = Empires.screen(p, home).getIntArray("PeaceOffers");
            helper.assertTrue(offers.length == 5 && offers[0] == 0 && offers[4] > offers[1], "Just stop, and four sums");
            helper.assertTrue(Empires.act(p, home, "peace", "0", false) && stance(p, town, id) == Stance.WAR, "In the cold, just stopping is refused");
            purse(p, offers[1] + offers[4]);
            helper.assertTrue(Empires.act(p, home, "peace", "1", false) && stance(p, town, id) == Stance.WAR && Money.balance(p) == offers[4], "A low offer is kept and refused");
            helper.assertTrue(Empires.act(p, home, "peace", "4", false) && stance(p, town, id) == Stance.NEUTRAL && Money.balance(p) == 0, "The top offer is always taken");
            var kept = Standing.forTestsMemories(p.server, town.id(), id);
            helper.assertTrue(kept.containsKey(EmpireDeeds.WAS_AT_WAR) && kept.containsKey(EmpireDeeds.GOOD_OFFER) && !kept.containsKey(EmpireDeeds.BAD_OFFER),
                    "The slate is wiped; the war and a generous peace are left: " + kept.keySet());

            // They sue: a call with their sum, answered once.
            stand(p, town, id, -60, Stance.WAR);
            Empires.forTestsSue(p.server, town.id(), id, home);
            var call = Talks.forTestsCalls(p).stream().filter(c -> c.kind() == Calls.Kind.SUE).findFirst();
            helper.assertTrue(call.isPresent(), "They call to sue for peace");
            int sum = Integer.parseInt(call.get().arg().split("\\|")[0]);
            helper.assertTrue(Empires.screen(p, Talks.CALL + id).getCompound("Talk").getInt("Sue") == sum, "The screen shows their sum");
            helper.assertTrue(Empires.act(p, Talks.CALL + id, "sue_yes", "", true) && stance(p, town, id) == Stance.NEUTRAL && Money.balance(p) == sum, "Taken, the war ends and they pay " + sum);
            helper.assertTrue(!Empires.act(p, Talks.CALL + id, "sue_yes", "", true), "Once");
        } finally {
            forget(p, town, id);
        }
        helper.succeed();
    }

    /** A town holds as many pacts as its rank allows; a pact needs them to like you. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void aTownHoldsAsManyPactsAsItsRank(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Pactwell");
        String a = realm(helper, 0).id(), b = realm(helper, 1).id();
        String homeA = EmpireLand.STAR + realm(helper, 0).home(), homeB = EmpireLand.STAR + realm(helper, 1).home();
        try {
            stand(p, town, a, 10, Stance.NEUTRAL);
            helper.assertTrue(!Empires.act(p, homeA, "pact", "", false), "Not liked enough");
            stand(p, town, a, 40, Stance.NEUTRAL);
            stand(p, town, b, 40, Stance.NEUTRAL);
            helper.assertTrue(Empires.screen(p, homeA).getInt("PactCap") == Deals.pactCap(dev.primordia.neoforge.voyage.Deeds.rank(p)), "The screen says the cap");
            helper.assertTrue(Empires.act(p, homeA, "pact", "", false), "One pact at rank 1");
            helper.assertTrue(!Empires.act(p, homeB, "pact", "", false) && Empires.screen(p, homeB).getCompound("No").getString("pact").equals("pacts_full"), "And no second");
        } finally {
            forget(p, town, a, b);
        }
        helper.succeed();
    }

    /** What speaks for the town needs the right: a citizen's ask, offer or peace changes nothing. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void aMemberWithoutTheRightChangesNothing(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), b = TestPlayers.mock(helper), c = TestPlayers.mock(helper);
        Town town = town(helper, p, "Rightwell");
        for (ServerPlayer x : java.util.List.of(b, c)) { // three members, so the third is a plain citizen
            dev.primordia.neoforge.team.Teams.offer(p, x);
            dev.primordia.neoforge.team.Teams.offer(x, p);
        }
        var server = p.server;
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), home = EmpireLand.STAR + realm.home();
        int star = EmpireRealms.forTestsBorderStar(server, id);
        String place = EmpireLand.STAR + star;
        try {
            helper.assertTrue(dev.primordia.neoforge.civ.Roles.acting(server, town, c.getUUID()) == dev.primordia.core.civ.TownRoles.Rank.CITIZEN, "A citizen of the town");
            stand(p, town, id, 50, Stance.NEUTRAL);
            dev.primordia.neoforge.voyage.EmpireHails.forTestsDealt(server, town.id(), id);
            Empires.forTestsAllyRoll(true);
            helper.assertTrue(!Empires.act(c, home, "ally", "", false) && stance(p, town, id) == Stance.NEUTRAL, "A citizen can't ask for an alliance");
            helper.assertTrue(!Empires.screen(p, home).getBoolean("AllyAsked"), "Nor use up the town's ask");

            stand(p, town, id, 40, Stance.NEUTRAL);
            helper.assertTrue(Empires.act(p, place, "pact", "", false), "The leader makes a pact");
            Empires.forTestsPactBar(server, town.id(), id, 100);
            purse(c, 1000);
            helper.assertTrue(!Empires.act(c, place, "star", "0", false), "A citizen can't make an offer for a star");
            helper.assertTrue(Empires.screen(p, place).getInt("Pact") == 100, "So the bar stays full: " + Empires.screen(p, place).getInt("Pact"));

            stand(p, town, id, -60, Stance.WAR);
            int[] offers = Empires.screen(c, home).getIntArray("PeaceOffers");
            purse(c, offers[1]);
            helper.assertTrue(!Empires.act(c, home, "peace", "1", false) && Money.balance(c) == offers[1] && stance(p, town, id) == Stance.WAR, "Nor offer peace for the town");
            helper.assertTrue(!Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.BAD_OFFER), "So nothing is remembered against it");
        } finally {
            forget(p, town, id);
        }
        helper.succeed();
    }

    /** A demand for tribute: paid, refused, and let run out on days someone of the town was on. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void aDemandForTributeIsPaidRefusedOrLetRunOut(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Tithebury");
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), call = Talks.CALL + id;
        var server = p.server;
        try {
            stand(p, town, id, -20, Stance.NEUTRAL);
            Empires.forTestsDemand(server, town.id(), id);
            helper.assertTrue(Talks.forTestsCalls(p).stream().anyMatch(c -> c.kind() == Calls.Kind.DEMAND), "They call with a demand");
            var talk = Empires.screen(p, call).getCompound("Talk");
            int sum = talk.getInt("Tribute");
            helper.assertTrue(sum > 0 && talk.getInt("TributeDays") == Deals.TRIBUTE_DAYS, "The screen shows the sum and the days: " + talk);
            purse(p, sum);
            helper.assertTrue(Empires.act(p, call, "tribute_pay", "", true) && Money.balance(p) == 0, "Paid from the purse");
            helper.assertTrue(Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.TRIBUTE_PAID), "And remembered");
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Tribute") && Talks.forTestsCalls(p).stream().noneMatch(c -> c.kind() == Calls.Kind.DEMAND), "The demand is closed");

            Empires.forTestsDemand(server, town.id(), id);
            helper.assertTrue(Empires.act(p, call, "tribute_no", "", true), "Withheld");
            helper.assertTrue(Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.TRIBUTE_WITHHELD), "And remembered against the town");

            stand(p, town, id, -20, Stance.NEUTRAL);
            Standing.forTestsForgetMemories(server, town.id(), id);
            Empires.forTestsDemand(server, town.id(), id);
            for (int day = 1; day < Deals.TRIBUTE_DAYS; day++) Empires.forTestsDemandsDawn(server, false);
            helper.assertTrue(Empires.screen(p, call).getCompound("Talk").getInt("TributeDays") == 1, "A day goes for each dawn with someone on");
            Empires.forTestsDemandsDawn(server, false);
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Tribute") && Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.TRIBUTE_WITHHELD),
                    "Run out, it is tribute withheld");
        } finally {
            forget(p, town, id);
        }
        helper.succeed();
    }

    /** An ally is paid to strike a post: by the leader, from the town fund, one a day, never a post already struck. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void anAllyIsPaidToStrike(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Strikemoor");
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), home = EmpireLand.STAR + realm.home();
        var server = p.server;
        int raids = EmpireRealms.forTestsRaids(server);
        try {
            stand(p, town, id, 80, Stance.NEUTRAL);
            helper.assertTrue(!Empires.screen(p, home).getCompound("Talk").contains("Strikes"), "Only an ally is asked to strike");
            stand(p, town, id, 80, Stance.ALLIED);
            var strikes = Empires.screen(p, home).getCompound("Talk").getList("Strikes", net.minecraft.nbt.Tag.TAG_COMPOUND);
            helper.assertTrue(strikes.size() >= 2 && strikes.size() <= Deals.STRIKE_TARGETS, "Up to four posts to strike: " + strikes.size());
            int price = strikes.getCompound(0).getInt("Price");
            purse(p, 0);
            Money.earnFund(server, town.id(), 3 * price, "test");
            int fund = Money.fund(server, town.id());
            helper.assertTrue(Empires.act(p, home, "strike", "0", false) && Money.fund(server, town.id()) == fund - price && Money.balance(p) == 0, "The leader pays " + price + " from the fund");
            helper.assertTrue(EmpireRealms.forTestsRaids(server) == raids + 1, "The ally raids it");
            helper.assertTrue(!Empires.act(p, home, "strike", "1", false) && Money.fund(server, town.id()) == fund - price, "One a day");
            Empires.forTestsNewDay(server, town.id(), id);
            var again = Empires.screen(p, home).getCompound("Talk").getList("Strikes", net.minecraft.nbt.Tag.TAG_COMPOUND);
            int busy = -1;
            for (int i = 0; i < again.size(); i++) if (again.getCompound(i).getBoolean("Busy")) busy = i;
            helper.assertTrue(busy >= 0, "The struck post says it is under attack");
            helper.assertTrue(!Empires.act(p, home, "strike", String.valueOf(busy), false) && Money.fund(server, town.id()) == fund - price && EmpireRealms.forTestsRaids(server) == raids + 1,
                    "And is refused before anything is paid");
        } finally {
            EmpireRealms.forTestsDropRaids(server, raids);
            forget(p, town, id);
        }
        helper.succeed();
    }

    /** A friendly empire offers the town money out of its treasury: the leader takes it into the fund, and it is remembered kindly. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void anEmpireOffersMoney(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Pursewick");
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), call = Talks.CALL + id;
        var server = p.server;
        long was = Empires.forTestsTreasury(server, id, 1000);
        try {
            stand(p, town, id, 30, Stance.NEUTRAL);
            Empires.forTestsDemandsDawn(server, true);
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Purse"), "Not while they only half like the town");
            stand(p, town, id, 80, Stance.NEUTRAL);
            Empires.forTestsDemandsDawn(server, true);
            int sum = Empires.screen(p, call).getCompound("Talk").getInt("Purse");
            helper.assertTrue(sum > 0 && Talks.forTestsCalls(p).stream().anyMatch(c -> c.kind() == Calls.Kind.PURSE), "They call with a gift of " + sum);
            helper.assertTrue(Empires.forTestsTreasury(server, id, 1000 - sum) == 1000 - sum, "Set aside from their treasury");
            int fund = Money.fund(server, town.id());
            helper.assertTrue(Empires.act(p, call, "purse_yes", "", true) && Money.fund(server, town.id()) == fund + sum, "Taken into the town fund");
            helper.assertTrue(Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.GIFT_ACCEPTED), "And remembered");
            Empires.forTestsDemandsDawn(server, true);
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Purse"), "Not again so soon");

            // Left unanswered, it runs out after its days played and goes back; so it does at war, or when the town is gone.
            Empires.forTestsTreasury(server, id, 500);
            Empires.forTestsPurse(server, town.id(), id, 50);
            for (int day = 0; day < Deals.PURSE_WAITS; day++) Empires.forTestsDemandsDawn(server, false);
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Purse") && Empires.forTestsTreasury(server, id, 500) == 500, "Run out, it goes back to their treasury");
            Empires.forTestsPurse(server, town.id(), id, 50);
            stand(p, town, id, -60, Stance.WAR);
            Empires.forTestsDemandsDawn(server, false);
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Purse") && Empires.forTestsTreasury(server, id, 500) == 500, "At war, it goes back");
            Empires.forTestsPurse(server, java.util.UUID.randomUUID(), id, 50);
            Empires.forTestsDemandsDawn(server, false);
            helper.assertTrue(Empires.forTestsTreasury(server, id, 500) == 500, "A town that is gone gives it back");
        } finally {
            Empires.forTestsTreasury(server, id, was);
            forget(p, town, id);
        }
        helper.succeed();
    }
}
