package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.core.voyage.talk.Mood;
import dev.primordia.core.voyage.talk.TalkRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.EmpireHails;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Standing;
import dev.primordia.neoforge.voyage.Talks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Talking with empires in the world: what their speaker says and remembers, what it tells, and the calls it makes. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TalkGameTests {
    private TalkGameTests() {}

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
    }

    private static int meter(ServerPlayer p, Town town, String empire) {
        return Empires.relation(p.server, town.id(), empire).meter();
    }

    private static void forget(ServerPlayer p, Town town, String... empires) {
        p.getInventory().clearContent();
        for (String empire : empires) EmpireRealms.forTestsForget(p.server, town.id(), p.getUUID(), empire);
        Empires.forTestsForget(p.server, town.id(), p.getUUID());
    }

    private static CompoundTag talk(ServerPlayer p, String place) {
        return Empires.screen(p, place).getCompound("Talk");
    }

    /**
     * A call from first words to a gift: the speaker has a line and a mood for each thing done, the town chooses its
     * first words once, what is done is remembered, questions are answered truly, and all of it outlives a restart.
     */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void aTalkHasAVoiceAMoodAndAMemory(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Talkwell");
        var server = p.server;
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), place = EmpireLand.STAR + EmpireRealms.forTestsBorderStar(server, id);
        Empire e = realm.empire();
        try {
            stand(p, town, id, 0, Stance.NEUTRAL);
            // A question is an act like any other: it meets them, and the speaker answers it.
            helper.assertTrue(Empires.act(p, place, "ask", "self", false), "They tell of themselves");
            CompoundTag t = talk(p, place);
            helper.assertTrue(t.getString("Say").equals("ask_self") && !t.getString("Line").isEmpty() && t.getCompound("Told").getString("Kind").equals("self"), "With words and an answer: " + t);
            helper.assertTrue(Arrays.stream(Mood.values()).anyMatch(m -> m.id.equals(t.getString("Mood"))) && t.getBoolean("First") && !t.getBoolean("Remote"), "In a mood, to a town that hasn't chosen its first words");
            helper.assertTrue(talk(p, place).getString("Say").equals("greet_first") && !talk(p, place).contains("Told"), "Opened again, they greet a stranger");
            helper.assertTrue(!Empires.act(p, place, "ask", "the weather", false), "A question there is none for is not answered");

            // First words, once, felt as the temperament feels them.
            int before = meter(p, town, id);
            helper.assertTrue(Empires.act(p, place, "tone_warm", "", false), "The town greets them warmly");
            CompoundTag toned = talk(p, place);
            helper.assertTrue(meter(p, town, id) == before + (int) Math.round(dev.primordia.core.faction.DeedKind.feels(EmpireDeeds.GREET_WARM, e.trait())), "Which moves them as their temperament says: " + before + " to " + meter(p, town, id));
            helper.assertTrue(toned.getString("Say").equals("opening_warm") && !toned.getBoolean("First") && toned.getInt("Delta") == meter(p, town, id) - before, "And is answered: " + toned);
            helper.assertTrue(!Empires.act(p, place, "tone_proud", "", false) && meter(p, town, id) == before + (int) Math.round(dev.primordia.core.faction.DeedKind.feels(EmpireDeeds.GREET_WARM, e.trait())), "First words are said once");

            // A gift pleases, and is remembered with what it moved.
            stand(p, town, id, 5, Stance.NEUTRAL);
            Spice spice = e.craved().orElse(Spice.EMBERPEPPER);
            TestCargo.load(p, Empires.item(spice), SpiceRules.LOT); // gifts are given out of the hold, as trade is
            helper.assertTrue(Empires.act(p, place, "gift", spice.id, false), "A lot is given");
            CompoundTag gift = talk(p, place);
            int rose = meter(p, town, id) - 5;
            helper.assertTrue(rose > 0 && gift.getInt("Delta") == rose && gift.getString("Mood").equals(Mood.PLEASED.id) && gift.getString("Say").startsWith("gift"), "They are pleased, and say so: " + gift);
            var remembered = Standing.forTestsMemories(server, town.id(), id);
            helper.assertTrue(remembered.containsKey(EmpireDeeds.GIFT) && remembered.get(EmpireDeeds.GIFT).value() > 0 && remembered.get(EmpireDeeds.GIFT).day() == WorldClock.day(server),
                    "It is remembered: " + remembered);
            helper.assertTrue(gift.getList("Memories", 10).size() >= 1 && gift.getList("Next", 10).getCompound(0).getString("Id").equals("pact")
                    && gift.getList("Next", 10).getCompound(0).getInt("Away") == 20 - meter(p, town, id), "The screen shows it, and how far a pact is: " + gift);

            // A refusal is said as one.
            helper.assertTrue(!Empires.act(p, place, "ally", "", false) && talk(p, place).getString("Say").equals("refused"), "No alliance yet, and they say so");

            // Asked where their stars are, they put them on the town's map.
            helper.assertTrue(Galaxies.known(p).getOrDefault(realm.home(), Charting.State.UNKNOWN) == Charting.State.UNKNOWN, "Their home is off the map");
            helper.assertTrue(Empires.act(p, place, "ask", "stars", false), "They say where their stars are");
            CompoundTag stars = talk(p, place).getCompound("Told");
            helper.assertTrue(stars.getList("Rows", 10).size() >= 1 && stars.getInt("Stars") >= 1, "By name: " + stars);
            helper.assertTrue(Galaxies.known(p).get(realm.home()) == Charting.State.SEEN, "And their home is on the map, as a star not yet flown to");
            helper.assertTrue(Empires.act(p, place, "ask", "neighbours", false) && Empires.act(p, place, "ask", "wars", false), "They tell of their neighbours and their wars");
            helper.assertTrue(Empires.act(p, place, "ask", "craves", false) == e.craved().isPresent(), "And of what they crave, if anything");

            String kept = EmpireRealms.Data.get(server).forTestsTalks();
            helper.assertTrue(EmpireRealms.Data.forTestsReload(server).forTestsTalks().equals(kept) && kept.contains("gift") && kept.contains("tone|"), "All of it outlives a restart: " + kept);
            helper.succeed();
        } finally {
            forget(p, town, id);
        }
    }

    /** No war without a warning: the empire calls first, declares no sooner than the day after, and a town that mends things is warned afresh. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void anEmpireWarnsBeforeItDeclaresWar(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Warnwell");
        var server = p.server;
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id(), call = Talks.CALL + id;
        int declares = realm.empire().temperament().declaresAt();
        try {
            stand(p, town, id, declares, Stance.NEUTRAL);
            helper.assertTrue(!Talks.forTestsDeclares(server, town.id(), id), "At the meter for war, they warn instead");
            List<Calls.Call> calls = Talks.forTestsCalls(p);
            helper.assertTrue(calls.size() == 1 && calls.get(0).kind() == Calls.Kind.WARNING && calls.get(0).empire().equals(id), "With a call that waits: " + calls);
            helper.assertTrue(!Talks.forTestsDeclares(server, town.id(), id) && Talks.forTestsCalls(p).size() == 1, "The same day they still hold off, and call once");

            // The call is answered from anywhere, and is only talk.
            helper.assertTrue(Empires.act(p, call, "answer", "", true), "The call is answered");
            helper.assertTrue(Talks.forTestsCalls(p).isEmpty() && EmpireRealms.Data.get(server).contact(town.id(), id).isPresent(), "It no longer waits, and they have met");
            CompoundTag far = Empires.screen(p, call);
            helper.assertTrue(far.getCompound("Talk").getBoolean("Remote") && !far.getBoolean("Trades") && !far.getBoolean("Gifts") && far.contains("Body"), "From afar there is a speaker and no trade");
            helper.assertTrue(!Empires.act(p, call, "war", "", true) && !Empires.act(p, call, "pact", "", true) && Empires.relation(server, town.id(), id).stance() == Stance.NEUTRAL, "Nothing is agreed from afar");
            helper.assertTrue(!Empires.act(p, call, "answer", "", true), "And only they can open that channel");
            helper.assertTrue(Empires.act(p, call, "ask", "self", true), "But questions are answered there");

            stand(p, town, id, declares, Stance.NEUTRAL); // a visit may have warmed them a little
            Talks.forTestsAgeWarning(server, town.id(), id, 1);
            helper.assertTrue(Talks.forTestsDeclares(server, town.id(), id), "A day after the warning, they declare");

            // Mended, then soured again: a new warning comes first.
            stand(p, town, id, 0, Stance.NEUTRAL);
            helper.assertTrue(!Talks.forTestsDeclares(server, town.id(), id), "A town that mends things is in no danger");
            stand(p, town, id, declares, Stance.NEUTRAL);
            helper.assertTrue(!Talks.forTestsDeclares(server, town.id(), id) && Talks.forTestsCalls(p).stream().anyMatch(c -> c.kind() == Calls.Kind.WARNING), "And is warned afresh the next time");
            helper.succeed();
        } finally {
            forget(p, town, id);
        }
    }

    /** An empire another has declared war on asks its friends to stand with it: once, with a real cost and a real gain. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void anAttackedEmpireAsksItsFriendsToStandWithIt(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Pleawell");
        var server = p.server;
        String friend = realm(helper, 0).id(), foe = realm(helper, 1).id(), stranger = realm(helper, 2).id(), call = Talks.CALL + friend;
        try {
            stand(p, town, friend, 30, Stance.NEUTRAL);
            stand(p, town, foe, 0, Stance.NEUTRAL);
            stand(p, town, stranger, 0, Stance.NEUTRAL);
            dev.primordia.neoforge.voyage.EmpireHails.forTestsDealt(server, town.id(), friend); // today's hello is had
            long day = WorldClock.day(server);
            Talks.forTestsDawn(server, List.of(new EmpirePolitics.Event(EmpirePolitics.Kind.WAR, foe, friend, "", day), new EmpirePolitics.Event(EmpirePolitics.Kind.WAR, foe, stranger, "", day)));
            List<Calls.Call> calls = Talks.forTestsCalls(p);
            helper.assertTrue(calls.size() == 1 && calls.get(0).equals(new Calls.Call(friend, Calls.Kind.PLEA, day, foe, 0)), "The friend asks, the stranger doesn't: " + calls);
            helper.assertTrue(Empires.act(p, call, "answer", "", true) && Talks.forTestsCalls(p).size() == 1, "Answered, the plea still waits for the town's word");
            helper.assertTrue(Empires.screen(p, call).getCompound("Talk").getString("Plea").equals(Empires.get(foe).orElseThrow().name()), "The screen names who attacks them");
            helper.assertTrue(Empires.act(p, call, "plea_yes", "", true), "The town stands with them");
            helper.assertTrue(meter(p, town, friend) == 30 + TalkRules.SIDED && meter(p, town, foe) == TalkRules.SIDED_AGAINST, "Which the one side likes and the other doesn't: "
                    + meter(p, town, friend) + ", " + meter(p, town, foe));
            helper.assertTrue(Talks.forTestsCalls(p).isEmpty() && !Empires.act(p, call, "plea_yes", "", true) && meter(p, town, friend) == 30 + TalkRules.SIDED, "And is answered once");
            helper.assertTrue(Standing.forTestsMemories(server, town.id(), friend).get(EmpireDeeds.SIDED).value() == TalkRules.SIDED
                    && Standing.forTestsMemories(server, town.id(), foe).containsKey(EmpireDeeds.SIDED_AGAINST), "Both remember it");
            helper.succeed();
        } finally {
            forget(p, town, friend, foe, stranger);
        }
    }

    /** A deed an empire hears of and minds brings a call about it, and is remembered; one at war with the town does not call. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void aDeedAnEmpireMindsBringsACall(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Deedwell");
        var server = p.server;
        // Any empire that minds some deed enough to call about it.
        EmpireGen.Realm realm = null;
        Map.Entry<String, Integer> deed = null;
        for (EmpireGen.Realm r : EmpireRealms.realms(server).values()) {
            String trait = r.empire().trait();
            var minded = EmpireDeeds.LIST.stream().filter(k -> !EmpireDeeds.QUIET.contains(k) && dev.primordia.core.faction.DeedKind.of(k).byTemperament().containsKey(trait))
                    .map(k -> Map.entry(k, (int) Math.round(dev.primordia.core.faction.DeedKind.feels(k, trait)))).filter(x -> Calls.worthACall(x.getValue())).findFirst();
            if (r.id().startsWith(EmpireGen.ID) && minded.isPresent()) { realm = r; deed = minded.get(); break; }
        }
        helper.assertTrue(realm != null, "Some empire minds some deed");
        String id = realm.id();
        try {
            stand(p, town, id, 10, Stance.NEUTRAL);
            EmpireHails.deed(server, town.id(), deed.getKey());
            int moved = meter(p, town, id) - 10;
            List<Calls.Call> calls = Talks.forTestsCalls(p);
            helper.assertTrue(moved == deed.getValue() && calls.size() == 1 && calls.get(0).equals(new Calls.Call(id, moved > 0 ? Calls.Kind.THANKS : Calls.Kind.ANGER, WorldClock.day(server), deed.getKey(), moved)),
                    "They call about it: " + calls + " for " + deed);
            helper.assertTrue(Math.round(Standing.forTestsMemories(server, town.id(), id).get(deed.getKey()).value()) == moved, "And remember it");
            helper.assertTrue(Empires.act(p, Talks.CALL + id, "answer", "", true), "The call is answered");
            String say = Empires.screen(p, Talks.CALL + id).getCompound("Talk").getString("Say");
            helper.assertTrue(Talks.forTestsCalls(p).isEmpty() && say.startsWith("greet"), "Then it is over, and they greet as usual: " + say);
            helper.succeed();
        } finally {
            forget(p, town, id);
        }
    }

    /** A gift to an empire whose memory of gifts is at its limit moves nothing, and the speaker and the screen say so. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void aGiftAtItsLimitHasNoEffect(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Capwell");
        var server = p.server;
        EmpireGen.Realm realm = realm(helper, 0);
        Empire e = realm.empire();
        String id = realm.id(), place = EmpireLand.STAR + EmpireRealms.forTestsBorderStar(server, id);
        try {
            stand(p, town, id, 0, Stance.NEUTRAL);
            helper.assertTrue(Empires.act(p, place, "ask", "self", false), "They meet");
            Standing.forTestsFeel(server, town.id(), id, EmpireDeeds.GIFT, 10_000);
            var full = Standing.forTestsMemories(server, town.id(), id).get(EmpireDeeds.GIFT);
            helper.assertTrue(full != null && full.value() == dev.primordia.core.faction.DeedKind.row(EmpireDeeds.GIFT, e.trait()).max(), "Gifts are at their limit: " + full);
            int before = meter(p, town, id);
            Spice spice = e.craved().orElse(Spice.EMBERPEPPER);
            TestCargo.load(p, Empires.item(spice), SpiceRules.LOT); // gifts are given out of the hold, as trade is
            helper.assertTrue(Empires.act(p, place, "gift", spice.id, false), "The lot is still given");
            CompoundTag t = talk(p, place);
            helper.assertTrue(meter(p, town, id) == before && TestCargo.held(p, Empires.item(spice)) == 0, "It moves nothing, and is gone");
            helper.assertTrue(t.getString("Say").equals("gift_shrug") && t.getBoolean("NoEffect") && t.getInt("Delta") == 0, "They say it does nothing more: " + t);
            helper.assertTrue(t.getList("Memories", 10).stream().map(x -> (CompoundTag) x).anyMatch(x -> x.getString("What").equals(EmpireDeeds.GIFT) && x.getBoolean("Capped")),
                    "And the screen shows gifts at their limit");
            helper.succeed();
        } finally {
            forget(p, town, id);
        }
    }

    /** A call of theirs left until it lapses costs standing; a greeting left so costs nothing. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void anIgnoredCallCostsStanding(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Hushwell");
        var server = p.server;
        String id = realm(helper, 0).id(), other = realm(helper, 1).id();
        try {
            stand(p, town, id, 20, Stance.NEUTRAL);
            stand(p, town, other, 20, Stance.NEUTRAL);
            Talks.forTestsCall(p, id, Calls.Kind.WARNING, Calls.DAYS + 1);
            Talks.forTestsCall(p, other, Calls.Kind.GREET, Calls.DAYS + 1);
            Talks.forTestsSecond(p);
            helper.assertTrue(Talks.forTestsCalls(p).isEmpty(), "Both calls lapse");
            helper.assertTrue(meter(p, town, id) < 20 && Standing.forTestsMemories(server, town.id(), id).containsKey(EmpireDeeds.IGNORED_HAIL),
                    "The one left unanswered is remembered: " + Standing.forTestsMemories(server, town.id(), id));
            helper.assertTrue(meter(p, town, other) == 20 && !Standing.forTestsMemories(server, town.id(), other).containsKey(EmpireDeeds.IGNORED_HAIL), "A greeting is not");
            helper.succeed();
        } finally {
            forget(p, town, id, other);
        }
    }

    /**
     * A town nobody of which is on keeps its good memories, so its alliance never drops by fading; its grudges still
     * fade. One of which someone is on forgets a little each dawn.
     */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void anOfflineTownKeepsItsAlliance(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town on = town(helper, p, "Wakewell");
        var server = p.server;
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        Town off = new Town(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "Sleepwell", on.hall(), on.style(), 1, 0);
        towns.put(off);
        String id = realm(helper, 0).id();
        try {
            for (Town t : List.of(on, off)) {
                stand(p, t, id, 0, Stance.NEUTRAL);
                Standing.forTestsFeel(server, t.id(), id, EmpireDeeds.SIDED, 1);
                Standing.forTestsFeel(server, t.id(), id, EmpireDeeds.INSULT, 1);
                dev.primordia.neoforge.faction.Relations.restore(server, Side.town(t.id()), Empire.side(id),
                        new Relation(Empires.relation(server, t.id(), id).meter(), Stance.ALLIED, 1, 0, 0));
            }
            double good = Standing.forTestsMemories(server, off.id(), id).get(EmpireDeeds.SIDED).value();
            double grudge = Standing.forTestsMemories(server, off.id(), id).get(EmpireDeeds.INSULT).value();
            for (int d = 0; d < 5; d++) Standing.forTestsDawn(server);
            var kept = Standing.forTestsMemories(server, off.id(), id);
            helper.assertTrue(kept.get(EmpireDeeds.SIDED).value() == good, "Away, its good memories keep: " + kept);
            helper.assertTrue(!kept.containsKey(EmpireDeeds.INSULT) || kept.get(EmpireDeeds.INSULT).value() > grudge, "And its grudges fade: " + kept);
            helper.assertTrue(Empires.relation(server, off.id(), id).stance() == Stance.ALLIED, "Its alliance holds");
            helper.assertTrue(Standing.forTestsMemories(server, on.id(), id).get(EmpireDeeds.SIDED).value() < good, "A town that is on forgets a little");
            helper.assertTrue(Standing.forTestsTotal(server, off.id(), id) == Empires.relation(server, off.id(), id).meter()
                    && Standing.forTestsTotal(server, on.id(), id) == Empires.relation(server, on.id(), id).meter(), "And the memories are always the meter");
            helper.succeed();
        } finally {
            forget(p, on, id);
            EmpireRealms.forTestsForget(server, off.id(), p.getUUID(), id);
            dev.primordia.neoforge.faction.Relations.forget(server, Side.town(off.id()));
            towns.remove(off.id());
        }
    }

    /** Peace wipes the slate: every memory goes, and the war stays as one grudge. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void peaceWipesTheSlate(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Slatewell");
        var server = p.server;
        String id = realm(helper, 0).id();
        try {
            stand(p, town, id, 0, Stance.NEUTRAL);
            Standing.forTestsFeel(server, town.id(), id, EmpireDeeds.INSULT, 1);
            Standing.forTestsFeel(server, town.id(), id, EmpireDeeds.TOOK_STAR, 1);
            Standing.forTestsPeace(server, town.id(), id);
            var left = Standing.forTestsMemories(server, town.id(), id);
            helper.assertTrue(left.keySet().equals(java.util.Set.of(EmpireDeeds.WAS_AT_WAR)), "Only the war is remembered: " + left);
            helper.assertTrue(Standing.forTestsTotal(server, town.id(), id) == meter(p, town, id), "And the meter is what it makes");
            helper.succeed();
        } finally {
            forget(p, town, id);
        }
    }

    /** A town and empire from before memories bring their whole meter in as one slowly fading memory: nothing changes on the day. */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void anOldMeterBecomesAMemory(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Oldwell");
        var server = p.server;
        EmpireGen.Realm realm = realm(helper, 0);
        String id = realm.id();
        try {
            for (int meter : new int[]{37, -41}) {
                EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), id);
                stand(p, town, id, meter, Stance.NEUTRAL);
                var m = Standing.forTestsMemories(server, town.id(), id);
                String kind = meter - realm.empire().temperament().start() > 0 ? EmpireDeeds.OLD_STANDING : EmpireDeeds.OLD_GRUDGE;
                helper.assertTrue(m.containsKey(kind) && Standing.forTestsTotal(server, town.id(), id) == meter && meter(p, town, id) == meter,
                        "The old meter " + meter + " is kept to the point: " + m);
            }
            helper.succeed();
        } finally {
            forget(p, town, id);
        }
    }
}
