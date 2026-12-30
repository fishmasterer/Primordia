package dev.primordia.neoforge.test;

import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.civ.war.MarchEvent;
import dev.primordia.core.civ.war.MarchLog;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.rival.TownNames;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.MarchTalk;
import dev.primordia.neoforge.money.Money;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

/** What comes up in a party on the road (docs/march-events.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MarchGameTests {
    private MarchGameTests() {}

    /** Troops ask, their player answers for a price, and what nobody answers they settle themselves. */
    @GameTest(template = "floor", batch = "march_events", timeoutTicks = 200)
    public static void troopsAskAndAreAnswered(GameTestHelper helper) {
        var at = PartyGoodsGameTests.out(helper, "Askford", 20);
        ServerPlayer p = at.p();
        Party x = Armies.of(p).orElseThrow();
        Armies.forTestsPut(p.server, x.withFood(1000, 0).withSpirit(0));
        MarchTalk.forTestsLook(p);
        helper.assertTrue(MarchTalk.log(p.server, p.getUUID()).asks().isEmpty(), "At their own gate nobody asks anything");
        Armies.forTestsTick(p.server);
        var bearer = Armies.bearer(x.id()).orElse(null);
        helper.assertTrue(bearer != null, "The bearer stands by");
        bearer.moveTo(p.getX() + 2, p.getY(), p.getZ());

        // The dead of a beaten foe: burying them is told of, and nobody answers twice.
        ask(helper, p, MarchEvent.FALLEN);
        int mercy = TownNames.of(p.server, at.town().id()).points(TownName.Side.MERCY);
        CityTalk.act(p, bearer.getId(), "march:share:0!");
        helper.assertTrue(MarchTalk.log(p.server, p.getUUID()).asks().isPresent(), "That was no answer to this");
        CityTalk.act(p, bearer.getId(), "march:fallen:0!");
        CityTalk.act(p, bearer.getId(), "march:fallen:0!");
        helper.assertTrue(MarchTalk.log(p.server, p.getUUID()).asks().isEmpty() && spirit(p) == -2, "They are tired of it, once: " + spirit(p));
        helper.assertTrue(TownNames.of(p.server, at.town().id()).points(TownName.Side.MERCY) > mercy, "People speak well of it");

        // A share of the loot costs a day's pay, and can't be promised without it.
        Money.pay(p, Money.balance(p), MoneyRules.DEBUG);
        ask(helper, p, MarchEvent.SHARE);
        CityTalk.act(p, bearer.getId(), "march:share:0!");
        helper.assertTrue(MarchTalk.log(p.server, p.getUUID()).asks().isPresent() && spirit(p) == -2, "There is no money for it");
        Money.earn(p, 100_000, MoneyRules.DEBUG);
        CityTalk.act(p, bearer.getId(), "march:share:0!");
        helper.assertTrue(Money.balance(p) < 100_000 && spirit(p) == 5, "They are paid and cheer: " + Money.balance(p) + ", " + spirit(p));

        // One who goes home is gone, and old food is thrown away.
        ask(helper, p, MarchEvent.VETERAN);
        CityTalk.act(p, bearer.getId(), "march:veteran:1!");
        helper.assertTrue(Armies.of(p).orElseThrow().roster().size() == 19, "One went home");
        ask(helper, p, MarchEvent.SPOILT);
        int food = Armies.of(p).orElseThrow().food();
        CityTalk.act(p, bearer.getId(), "march:spoilt:0!");
        helper.assertTrue(Armies.of(p).orElseThrow().food() < food, "A day's food is gone");

        // Nobody answers this one. After their day they settle it, and it is not the town's deed.
        ask(helper, p, MarchEvent.SHARE);
        helper.assertTrue(MarchTalk.forTestsReadsBack(p.server), "It is saved while it waits");
        MarchLog log = MarchTalk.log(p.server, p.getUUID());
        double was = spirit(p);
        MarchTalk.forTestsLook(p);
        helper.assertTrue(MarchTalk.log(p.server, p.getUUID()).equals(log), "They wait");
        for (int i = 0; i <= MarchEvent.WAITS; i++) dev.primordia.neoforge.civ.TownSavedData.get(p.server).tickOnlineDay(at.town().id());
        double before = spirit(p);
        MarchTalk.forTestsLook(p);
        helper.assertTrue(MarchTalk.log(p.server, p.getUUID()).asks().isEmpty() && spirit(p) == before - 4, "Then they settle it: " + was + ", " + before + ", " + spirit(p));
        // Its walkers follow the player about, and to a Healer in the next test they are raiders close by.
        java.util.UUID party = Armies.of(p).orElseThrow().id();
        Armies.forTestsPut(p.server, Armies.of(p).orElseThrow().with(dev.primordia.core.civ.war.Roster.NONE));
        Armies.putAway(party);
        helper.succeed();
    }

    private static void ask(GameTestHelper helper, ServerPlayer p, MarchEvent e) {
        helper.assertTrue(MarchTalk.forTestsAsk(p, Optional.of(e)) && MarchTalk.log(p.server, p.getUUID()).asks().equals(Optional.of(e)), "They ask about " + e.id());
    }

    private static double spirit(ServerPlayer p) {
        return Armies.of(p).orElseThrow().spirit();
    }
}
