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
import dev.primordia.core.voyage.StarBars;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.GloamPeace;
import dev.primordia.neoforge.voyage.Standing;
import dev.primordia.neoforge.voyage.StarFollow;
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
            helper.assertTrue(Empires.act(p, place, "star", "0", false), "An offer far under its worth is answered");
            helper.assertTrue(Money.balance(p) == offers[4] && !(EmpireLand.TOWN + town.id()).equals(EmpireRealms.forTestsLand(server).get(star)), "Refused, and nothing is paid");
            helper.assertTrue(Empires.screen(p, place).getInt("Pact") == dev.primordia.core.voyage.StarBars.AFTER_REFUSAL, "The bar drops to half");
            helper.assertTrue(Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.BAD_OFFER), "And the insult is remembered");
            Empires.forTestsPactBar(server, town.id(), id, 100);
            helper.assertTrue(Empires.act(p, place, "star", "4", false), "The top offer");
            helper.assertTrue((EmpireLand.TOWN + town.id()).equals(EmpireRealms.forTestsLand(server).get(star)) && Money.balance(p) == 0, "Buys the star, for " + offers[4]);
            var told = dev.primordia.neoforge.voyage.VoyageMoments.forTestsSent(p);
            helper.assertTrue(told.size() == 1 && told.get(0).what() == dev.primordia.core.moment.VoyageBeats.Kind.STAR && told.get(0).level() == dev.primordia.core.moment.LightRing.Light.TRADE.ordinal(), "Its scene is sent, once: " + told.size());
            helper.assertTrue(!told.get(0).takesView() && !dev.primordia.neoforge.civ.rival.CityMoments.forTestsOffered(p), "Only its card to somebody at home, who may be fighting");
            var bytes = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            dev.primordia.neoforge.network.VoyageMomentPayload.STREAM_CODEC.encode(bytes, told.get(0));
            helper.assertTrue(bytes.readableBytes() < 64_000 && dev.primordia.neoforge.network.VoyageMomentPayload.STREAM_CODEC.decode(bytes).equals(told.get(0)), "It arrives as it was sent, and is small");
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
            // As ill a feeling as makes their price lie between the second offer and the top one, whatever they hold in this galaxy.
            // The price falls with each day of war, and a war with no start is as old as the world: in a world other tests have aged, that made
            // the second offer enough. So this war is a day old, or as old as a world younger than that, and the price is worked out for those days.
            long now = dev.primordia.neoforge.clock.WorldClock.now(p.server), day = dev.primordia.core.faction.RelationRules.STANCE_COOLDOWN_TICKS;
            long since = now > day ? now - day : 0, days = (now - since) / 24000;
            int theirs = EmpireLand.of(EmpireRealms.forTestsLand(p.server), id).size(), meter = 0;
            while (meter > -100 && Deals.peacePrice(days, 0, theirs, 0, meter, 1) < (Deals.PEACE_OFFERS[1] + Deals.PEACE_OFFERS[4]) / 2 - 3) meter--;
            Relations.restore(p.server, Side.town(town.id()), Empire.side(id), new Relation(meter, Stance.WAR, since, 0, 0));
            dev.primordia.neoforge.voyage.EmpireHails.forTestsDealt(p.server, town.id(), id);
            int[] offers = Empires.screen(p, home).getIntArray("PeaceOffers");
            helper.assertTrue(offers.length == 5 && offers[0] > 0 && offers[4] > offers[1], "Five sums, none of them free");
            purse(p, offers[1] + offers[4]);
            helper.assertTrue(Empires.act(p, home, "peace", "1", false) && stance(p, town, id) == Stance.WAR && Money.balance(p) == offers[4], "A low offer is kept and refused");
            helper.assertTrue(Standing.forTestsMemories(p.server, town.id(), id).containsKey(EmpireDeeds.BAD_OFFER), "And remembered as a poor one");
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
            purse(c, Deals.STAR_OFFERS[0]);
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

    /** A friendly empire offers the town money: the leader takes it into the fund, and it is remembered kindly. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void anEmpireOffersMoney(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Pursewick");
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), call = Talks.CALL + id;
        var server = p.server;
        try {
            stand(p, town, id, 30, Stance.NEUTRAL);
            Empires.forTestsDemandsDawn(server, true);
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Purse"), "Not while they only half like the town");
            stand(p, town, id, 80, Stance.NEUTRAL);
            Empires.forTestsDemandsDawn(server, true);
            int sum = Empires.screen(p, call).getCompound("Talk").getInt("Purse");
            helper.assertTrue(sum > 0 && Talks.forTestsCalls(p).stream().anyMatch(c -> c.kind() == Calls.Kind.PURSE), "They call with a gift of " + sum);
            int fund = Money.fund(server, town.id());
            helper.assertTrue(Empires.act(p, call, "purse_yes", "", true) && Money.fund(server, town.id()) == fund + sum, "Taken into the town fund");
            helper.assertTrue(Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.GIFT_ACCEPTED), "And remembered");
            Empires.forTestsDemandsDawn(server, true);
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Purse"), "Not again so soon");

            // Left unanswered, it runs out after its days played; so it does at war, or when the town is gone.
            Empires.forTestsPurse(server, town.id(), id, 50);
            for (int day = 0; day < Deals.PURSE_WAITS; day++) Empires.forTestsDemandsDawn(server, false);
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Purse"), "It runs out");
            Empires.forTestsPurse(server, town.id(), id, 50);
            stand(p, town, id, -60, Stance.WAR);
            Empires.forTestsDemandsDawn(server, false);
            helper.assertTrue(!Empires.screen(p, call).getCompound("Talk").contains("Purse"), "At war, it is taken back");
            java.util.UUID gone = java.util.UUID.randomUUID();
            Empires.forTestsPurse(server, gone, id, 50);
            Empires.forTestsDemandsDawn(server, false);
            helper.assertTrue(Empires.forTestsPurseOpen(server, gone, id) == 0, "A town that is gone is offered nothing");
        } finally {
            forget(p, town, id);
        }
        helper.succeed();
    }

    /** The Trade bar: lots sold by hand count ten a day, a mission counts too, and a route from nearby beats none. Without a pact nothing counts. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void tradeFillsAStarsBar(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Barwell");
        var server = p.server;
        // An empire with a Trade Post on a planet.
        var post = java.util.Map.copyOf(Empires.owners(server)).entrySet().stream().findFirst().orElseThrow();
        String id = post.getValue(), place = post.getKey(), other = realm(helper, 0).id();
        String star = EmpireLand.STAR + EmpireRealms.forTestsBorderStar(server, other);
        try {
            stand(p, town, id, 40, Stance.NEUTRAL);
            Empires.forTestsMission(server, town.id(), id);
            helper.assertTrue(Empires.forTestsPactBar(server, town.id(), id) == 0, "Nothing without a pact");
            Empires.forTestsPactBar(server, town.id(), id, 0);
            Empires.forTestsMission(server, town.id(), id);
            int mission = Empires.forTestsPactBar(server, town.id(), id);
            helper.assertTrue(mission == (int) StarBars.mission(40, 0), "A mission fills it: " + mission);

            Empires.forTestsPactBar(server, town.id(), id, 0);
            Empires.forTestsTradeDawn(server);
            int without = Empires.forTestsPactBar(server, town.id(), id);
            Empires.forTestsPactBar(server, town.id(), id, 0);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.primordia.api.event.SpiceRouteEvent(server, town.id(), place, place, "moonsalt", 1, 1));
            Empires.forTestsTradeDawn(server);
            int with = Empires.forTestsPactBar(server, town.id(), id);
            helper.assertTrue(with > without && with == (int) Deals.barRate(0), "A route from close by fills it faster: " + without + " and " + with);

            // Eleven lots by hand in a day, over the comm at a border star: ten count.
            Empires.forTestsPactBar(server, town.id(), other, 0);
            var spice = java.util.Arrays.stream(dev.primordia.core.voyage.Spice.values())
                    .filter(s -> !s.id.equals(Empires.get(other).orElseThrow().craves()) && Empires.pays(server, town.id(), star, s) > 0).findFirst().orElseThrow();
            for (int i = 0; i < 11; i++) {
                TestCargo.load(p, Empires.item(spice), dev.primordia.core.voyage.SpiceRules.LOT);
                stand(p, town, other, 40, Stance.NEUTRAL);
                helper.assertTrue(Empires.act(p, star, "sellall", spice.id, false), "Lot " + i + " of " + spice.id + " is sold");
            }
            int bar = Empires.forTestsPactBar(server, town.id(), other);
            helper.assertTrue(Math.abs(bar - StarBars.LOTS_A_DAY * StarBars.lot(false, 40, 0)) <= 1, "Ten lots of the day count: " + bar);

            // A star it could win has the light on the map until the town picks a way on its card.
            int address = Integer.parseInt(star.substring(1));
            helper.assertTrue(!Empires.act(p, star, "follow", "trade", true), "Not a star the town hasn't charted");
            dev.primordia.neoforge.voyage.Galaxies.forTestsReveal(p, address);
            helper.assertTrue(Empires.chart(p).getInt("Light") == address && Empires.chart(p).getInt("Follow") == -1, "The light is on it: " + Empires.chart(p).getInt("Light"));
            stand(p, town, other, -60, Stance.WAR);
            helper.assertTrue(Empires.chart(p).getInt("Light") != address, "Not while every way but war is shut");
            helper.assertTrue(!Empires.act(p, star, "follow", "nothing", true) && Empires.act(p, star, "follow", "trade", true), "From anywhere, and only by a way there is");
            helper.assertTrue(StarFollow.of(server, town.id()).equals(java.util.Optional.of(new StarFollow.Aim(address, StarFollow.Way.TRADE))) && Empires.chart(p).getInt("Light") == -1, "It is followed, and the light is out");
            stand(p, town, other, 40, Stance.NEUTRAL);
            var line = StarFollow.line(server, town.id()).orElseThrow();
            helper.assertTrue(line.have() == bar && line.need() == StarBars.FULL && line.text().contains("by Trade"), "The tracker follows its bar: " + line);
        } finally {
            Empires.forTestsClearGlut(server, star);
            dev.primordia.neoforge.voyage.Galaxies.forTestsForget(server, java.util.List.of(town.id(), p.getUUID()), Integer.parseInt(star.substring(1)));
            forget(p, town, id, other);
        }
        helper.succeed();
    }

    /** The Influence bar: days as allies fill it and it wins one border star; an ally told no twice keeps its ship until a mission. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void anAllysHelpWinsAStar(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Aidwell");
        var server = p.server;
        String id = realm(helper, 0).id(), home = EmpireLand.STAR + realm(helper, 0).home(), call = Talks.CALL + id;
        var before = java.util.Map.copyOf(EmpireRealms.forTestsLand(server));
        try {
            stand(p, town, id, 60, Stance.NEUTRAL);
            Empires.forTestsMission(server, town.id(), id);
            helper.assertTrue(Empires.forTestsInfluence(server, town.id(), id) == 0, "Shut until they are allies");
            stand(p, town, id, 60, Stance.ALLIED);
            Empires.forTestsAllyDawn(server, town.id(), id);
            Empires.forTestsAllyDawn(server, town.id(), id);
            double days = Empires.forTestsInfluence(server, town.id(), id);
            Empires.forTestsMission(server, town.id(), id);
            helper.assertTrue(days >= StarBars.ALLIED_DAY && Empires.forTestsInfluence(server, town.id(), id) == days + StarBars.MISSION, "A day as allies, then a mission: " + days);

            // The galaxy map shows both ways, and what one plain ship counts.
            var map = Empires.chart(p);
            var row = map.getCompound("Empires").getCompound(id);
            helper.assertTrue(row.getInt("Trade") == -1 && row.getInt("Influence") == (int) (days + StarBars.MISSION) && !row.getBoolean("Gave") && row.contains("Home"),
                    "The map has no pact and the Influence bar: " + row);
            helper.assertTrue(!row.getBoolean("Route") && row.getInt("TradeDay") > 0 && row.getInt("InfluenceDay") >= StarBars.ALLIED_DAY && row.getList("Fleet", net.minecraft.nbt.Tag.TAG_STRING).size() == 2 && map.contains("Stars"),
                    "The star's card has what a day adds, their ships and the town's stars: " + row);
            helper.assertTrue(map.contains("Ships") && map.getCompound("Force").isEmpty() && map.getCompound("People").getAllKeys().isEmpty(), "Nothing of anyone else's doing: " + map.getCompound("Force") + map.getCompound("People"));

            // Two calls for help, both told no.
            dev.primordia.neoforge.voyage.EmpireShips.forTestsSecond(p);
            helper.assertTrue(Empires.screen(p, home).getBoolean("Ship"), "The ally's ship flies along");
            for (int i = 0; i < StarBars.SNUBS; i++) {
                Talks.forTestsPlea(p, id, realm(helper, 1).id());
                helper.assertTrue(Empires.act(p, call, "plea_no", "", true), "No, for the " + (i + 1) + ". time");
            }
            dev.primordia.neoforge.voyage.EmpireShips.forTestsSecond(p);
            helper.assertTrue(!Empires.screen(p, home).getBoolean("Ship") && Empires.screen(p, home).getCompound("No").getString("ship").equals("snubbed"), "The ship went home and none is lent");
            Empires.forTestsMission(server, town.id(), id);
            dev.primordia.neoforge.voyage.EmpireShips.forTestsSecond(p);
            helper.assertTrue(Empires.screen(p, home).getBoolean("Ship"), "A mission brings it back");
            double had = Empires.forTestsInfluence(server, town.id(), id);
            Talks.forTestsPlea(p, id, realm(helper, 1).id());
            helper.assertTrue(Empires.act(p, call, "plea_yes", "", true) && Empires.forTestsInfluence(server, town.id(), id) == Math.min(100, had + StarBars.STOOD_WITH), "Standing with them fills it");

            // An alliance that ends takes its bar with it.
            Relations.restore(server, Side.town(town.id()), Empire.side(id), new Relation(60, Stance.ALLIED, dev.primordia.neoforge.clock.WorldClock.now(server), 0, 0));
            helper.assertTrue(Empires.forTestsInfluence(server, town.id(), id) == 0, "A new alliance starts afresh: " + Empires.forTestsInfluence(server, town.id(), id));

            // Full, it wins one star, and never another. An ally keeps its last two, so this one has more.
            var g = dev.primordia.neoforge.voyage.Galaxies.galaxy(server);
            g.stars().stream().filter(s -> EmpireGen.holdable(g, s) && !before.containsKey(s.address())).limit(3).forEach(s -> EmpireRealms.forTestsLand(server).put(s.address(), id));
            Empires.forTestsInfluence(server, town.id(), id, 95);
            Empires.forTestsAllyDawn(server, town.id(), id);
            helper.assertTrue(stars(p, town) == 1, "The ally gives a star");
            Empires.forTestsAllyDawn(server, town.id(), id);
            helper.assertTrue(stars(p, town) == 1 && Empires.forTestsInfluence(server, town.id(), id) == 100, "Once");
        } finally {
            forget(p, town, id);
            EmpireRealms.forTestsLand(server).keySet().retainAll(before.keySet());
        }
        helper.succeed();
    }

    /** A colony on a made planet counts at that planet's own star, a second one there too, and between two towns the better built has it. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void twoTownsColoniesAtOneStar(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        Town one = town(helper, p, "Firstford"), two = town(helper, q, "Nextford");
        var server = p.server;
        var d = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
        var g = dev.primordia.neoforge.voyage.Galaxies.galaxy(server);
        var held = EmpireRealms.forTestsLand(server);
        var star = g.stars().stream().filter(s -> s.role() == dev.primordia.core.galaxy.Star.Role.NONE && !g.gloam(s) && !held.containsKey(s.address()) && !s.planets().isEmpty()).findFirst().orElseThrow();
        String planet = dev.primordia.core.galaxy.StarPlanets.id(star.address(), 0).dimension();
        java.util.function.BiFunction<Town, Long, dev.primordia.core.voyage.Outpost> colony = (t, day) -> dev.primordia.core.voyage.Outpost.found(t.id(), planet, planet, 0, 64, 0, day);
        try {
            d.putOutpost(colony.apply(two, 7L));
            helper.assertTrue(two.id().equals(EmpireRealms.townStars(server).get(star.address())), "Its own star, from " + planet);
            d.putOutpost(colony.apply(one, 5L));
            helper.assertTrue(one.id().equals(EmpireRealms.townStars(server).get(star.address())), "Level on the rest, whoever founded first has it");
            var house = new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, null, java.util.UUID.randomUUID(), true, false, false);
            d.putOutpost(colony.apply(two, 9L).withNumber(2).add(house));
            helper.assertTrue(two.id().equals(EmpireRealms.townStars(server).get(star.address())), "The second colony's building counts");
        } finally {
            for (Town t : java.util.List.of(one, two)) for (String key : java.util.List.copyOf(d.outposts(t.id()).keySet())) d.forTestsRemoveOutpost(t.id(), key);
        }
        helper.succeed();
    }

    /** The Gloam have one price for peace: spice given first brings it down, the town fund may pay it, and a new war starts it afresh. */
    @GameTest(template = "floor", batch = "voyage_deals", timeoutTicks = 100)
    public static void peaceWithTheGloamIsCheaperForSpiceGiven(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Gloamford");
        var server = p.server;
        var g = dev.primordia.neoforge.voyage.Galaxies.galaxy(server);
        String id = Empires.core().orElseThrow().getKey(), home = EmpireLand.STAR + g.stars().stream().filter(g::gloam).findFirst().orElseThrow().address();
        var spice = dev.primordia.core.voyage.Spice.EMBERPEPPER;
        try {
            stand(p, town, id, -40, Stance.WAR);
            helper.assertTrue(GloamPeace.forTestsPrice(server, town.id()) == Deals.GLOAM_PEACE, "One price, whole at first");
            for (int i = 0; i < 2; i++) {
                TestCargo.load(p, Empires.item(spice), dev.primordia.core.voyage.SpiceRules.LOT);
                helper.assertTrue(Empires.act(p, home, "gift", spice.id, false), "They take spice in a war");
            }
            int price = Deals.GLOAM_PEACE - 2 * Deals.GLOAM_LOT;
            helper.assertTrue(GloamPeace.forTestsPrice(server, town.id()) == price && !Empires.screen(p, home).contains("PeaceOffers"), "Two lots less");
            purse(p, price - 1);
            helper.assertTrue(!Empires.act(p, home, "peace", "0", false) && stance(p, town, id) == Stance.WAR && Money.balance(p) == price - 1, "Not for less, and nothing is kept");
            Money.earnFund(server, town.id(), price, "test");
            int fund = Money.fund(server, town.id());
            helper.assertTrue(Empires.act(p, home, "peace", "0", false) && stance(p, town, id) == Stance.NEUTRAL, "Peace is bought");
            helper.assertTrue(Money.fund(server, town.id()) == fund - price && Money.balance(p) >= price - 1, "By the town fund: " + Money.fund(server, town.id()) + " of " + fund + ", purse " + Money.balance(p) + " of " + (price - 1));
            stand(p, town, id, -40, Stance.WAR);
            helper.assertTrue(GloamPeace.forTestsPrice(server, town.id()) == Deals.GLOAM_PEACE, "The next war starts afresh");
        } finally {
            forget(p, town, id);
        }
        helper.succeed();
    }

    private static long stars(ServerPlayer p, Town town) {
        return EmpireRealms.forTestsLand(p.server).values().stream().filter((EmpireLand.TOWN + town.id())::equals).count();
    }
}
