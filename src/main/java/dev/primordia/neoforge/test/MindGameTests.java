package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.mind.EmpireMind;
import dev.primordia.core.voyage.mind.EmpireTurns;
import dev.primordia.core.voyage.mind.TowardTown;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.core.galaxy.Star;
import dev.primordia.neoforge.voyage.ColonyThreats;
import dev.primordia.neoforge.voyage.StarWars;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.Talks;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.core.voyage.mind.Means;
import dev.primordia.core.voyage.mind.Quirk;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.EmpireMinds;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Standing;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Empires with minds in the world (brief I): who wakes, turns at dawn, raids, quirks, and what is saved. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MindGameTests {
    private MindGameTests() {}

    private static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        Stages.completeCurrent(p);
        p.getInventory().clearContent();
        return town;
    }

    /** A world an empire has raised is found raised by whoever lands first, and stays so when a town gets the star. */
    @GameTest(template = "floor", batch = "voyage_minds", timeoutTicks = 200)
    public static void anEmpiresWorldIsRaised(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        var realm = EmpireRealms.realms(server).values().stream().filter(r -> r.people() > 0 && EmpireRealms.forTestsRaised(server, r.home()).isPresent()).findFirst().orElseThrow();
        String planet = EmpireRealms.forTestsRaised(server, realm.home()).orElseThrow();
        var id = dev.primordia.core.galaxy.PlanetId.ofDimension(planet).orElseThrow();
        var opened = dev.primordia.neoforge.voyage.Landings.open(p, realm.home(), id.index());
        try {
            helper.assertTrue(opened.level() != null, "It opens: " + opened);
            var c = dev.primordia.neoforge.voyage.Climates.climate(server, planet);
            helper.assertTrue(c.air() == 50 && c.heat() == 65, "Raised to Spore's air and heat: " + c);
            helper.assertTrue(dev.primordia.neoforge.voyage.Climates.stage(server, planet) == dev.primordia.core.voyage.TerraRules.Stage.SETTLED, "Which is Settled");
        } finally {
            dev.primordia.neoforge.worldgen.RuntimePlanets.drop(server, id);
        }
        helper.succeed();
    }

    /**
     * A dawn wakes only the empires near where a player is and queues the turns of those whose day it is; each turn is
     * one act, its news is told, and what the turns move outlives a restart.
     */
    @GameTest(template = "floor", batch = "voyage_minds", timeoutTicks = 100)
    public static void empiresNearAPlayerTakeTurnsAtDawn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Set<String> awake = EmpireMinds.forTestsAwake(server);
        Map<String, EmpireGen.Realm> realms = EmpireRealms.realms(server);
        helper.assertTrue(!awake.isEmpty() && awake.size() < realms.size(), "Only the empires near a player are awake: " + awake.size() + " of " + realms.size());
        long day = WorldClock.day(server);
        Map<Integer, String> before = new java.util.TreeMap<>(EmpireRealms.forTestsLand(server));
        List<EmpirePolitics.Event> news = new java.util.ArrayList<>();
        // A fortnight of dawns, each with its turns taken at once.
        EmpireMinds.forTestsQueue(server); // whatever an earlier dawn left
        Set<String> ever = new java.util.TreeSet<>(awake), acted = new java.util.TreeSet<>();
        for (long d = day + 1; d <= day + 14; d++) {
            news.addAll(Empires.dawn(server, d));
            Set<String> now = EmpireMinds.forTestsAwake(server); // other tests' players and colonies wake their neighbours too
            ever.addAll(now);
            for (String id : EmpireMinds.forTestsQueue(server)) {
                acted.add(id);
                helper.assertTrue(now.contains(id), "Only an awake empire takes a turn: " + id);
                news.addAll(EmpireMinds.forTestsTurn(server, id).events());
            }
        }
        EmpireTurns.World w = EmpireMinds.forTestsWorld(server);
        helper.assertTrue(!acted.isEmpty() && acted.stream().allMatch(id -> w.means(id) != null && w.means.containsKey(id)), "An empire that takes turns has its means, made when first asked for");
        boolean farStill = true;
        for (var e : before.entrySet()) if (!ever.contains(e.getValue()) && !e.getValue().equals(EmpireRealms.forTestsLand(server).get(e.getKey()))) farStill = false;
        helper.assertTrue(farStill, "Nothing far from the player changes hands");
        String saved = EmpireRealms.Data.get(server).forTestsMinds();
        helper.assertTrue(EmpireRealms.Data.forTestsReload(server).forTestsMinds().equals(saved), "And it outlives a restart: " + saved);
        helper.succeed();
    }

    /** A raid nobody sees is settled at the next dawn by strength; it declared war and left the victim a grudge. */
    @GameTest(template = "floor", batch = "voyage_minds", timeoutTicks = 100)
    public static void aRaidNobodySawIsSettledByStrengthAtDawn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        String a = "primordia:vashti", b = "primordia:tessellate";
        Side sa = Empire.side(a), sb = Empire.side(b);
        Relation was = Relations.get(server, sa, sb);
        EmpireTurns.World w = EmpireMinds.forTestsWorld(server);
        int star = EmpireRealms.forTestsBorderStar(server, b);
        long day = WorldClock.day(server);
        try {
            EmpireTurns.raid(w, a, b, star, day);
            helper.assertTrue(Relations.get(server, sa, sb).stance() == Stance.WAR, "A raid declares war");
            helper.assertTrue(EmpireTurns.bond(w, b, a).memories.get(EmpireDeeds.RAIDED).value() == -20, "And the victim remembers it");
            List<EmpirePolitics.Event> out = Empires.dawn(server, day + 1);
            helper.assertTrue(EmpireMinds.forTestsWorld(server).raids.isEmpty(), "The next dawn settles it");
            helper.assertTrue(out.stream().anyMatch(e -> (e.kind() == EmpirePolitics.Kind.RAID_WON || e.kind() == EmpirePolitics.Kind.RAID_HELD) && e.a().equals(a)),
                    "By strength, with news of it: " + out);
        } finally {
            Relations.restore(server, sa, sb, was);
            EmpireMinds.forTestsWorld(server).minds.keySet().removeIf(k -> k.contains(a) && k.contains(b));
        }
        helper.succeed();
    }

    /** A stingy empire takes a gift to heart less and pays less for a job than a generous one; the map and the Ask topic tell which it is. */
    @GameTest(template = "floor", batch = "voyage_minds", timeoutTicks = 100)
    public static void aQuirkIsFeltAndTold(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Quirkham");
        var server = p.server;
        String id = "primordia:lumen";
        EmpireTurns.World w = EmpireMinds.forTestsWorld(server);
        Means was = EmpireMinds.means(server, id);
        try {
            double[] felt = new double[2];
            int[] pay = new int[2];
            Quirk[] two = {Quirk.STINGY, Quirk.GENEROUS};
            for (int i = 0; i < 2; i++) {
                w.means.put(id, new Means(two[i], was.arms(), was.fighters(), was.bombers(), was.turretDamage(), was.turretHealth(), was.travel(), was.sueSum(), was.sueChance()));
                EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), id);
                Relations.restore(server, Side.town(town.id()), Empire.side(id), new Relation(0, Stance.NEUTRAL, 0, 0, 0));
                felt[i] = Standing.forTestsFeel(server, town.id(), id, EmpireDeeds.GIFT, 1).added().added();
                Relations.restore(server, Side.town(town.id()), Empire.side(id), new Relation(0, Stance.NEUTRAL, 0, 0, 0));
                List<EmpireJob> open = Jobs.forTestsOpen(server, town.id(), id);
                pay[i] = open.isEmpty() ? 0 : open.get(0).pay();
            }
            helper.assertTrue(felt[0] < felt[1], "A gift counts for less with a stingy empire: " + felt[0] + " against " + felt[1]);
            helper.assertTrue(pay[0] < pay[1], "And its jobs pay less: " + pay[0] + " against " + pay[1]);
            String place = EmpireLand.STAR + EmpireRealms.realms(server).get(id).home();
            helper.assertTrue(Empires.act(p, place, "ask", "self", false), "Asked about themselves");
            CompoundTag mind = Empires.screen(p, place).getCompound("Talk").getCompound("Told").getCompound("Mind");
            helper.assertTrue(mind.getString("Quirk").equals("generous") && mind.getInt("Arms") == was.arms() && mind.getInt("Strength") > 0,
                    "They tell their quirk, arms and strength: " + mind);
            CompoundTag card = Empires.chart(p).getCompound("Empires").getCompound(id);
            helper.assertTrue(card.getString("Quirk").equals("generous"), "And the map's card shows the quirk once met: " + card);
        } finally {
            w.means.put(id, was);
            EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), id);
        }
        helper.succeed();
    }

    // ---- toward towns (I2) ------------------------------------------------------------------------------------

    private static void stand(MinecraftServer server, UUID town, String id, int meter, Stance stance) {
        Relations.restore(server, Side.town(town), Empire.side(id), new Relation(meter, stance, 0, 0, 0));
    }

    private static int starOf(MinecraftServer server, String planet) {
        return Galaxies.galaxy(server).role(Planets.get(planet).orElseThrow().starRole()).address();
    }

    /** A town with no colony outside its home system is shielded: never demanded of, whatever an empire thinks of it. Once it has one, it is. */
    @GameTest(template = "floor", batch = "voyage_minds", timeoutTicks = 100)
    public static void aShieldedTownIsNeverDemandedOf(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Shieldby");
        MinecraftServer server = p.server;
        String id = "primordia:korrund";
        int line = Empires.get(id).orElseThrow().temperament().declaresAt();
        String far = "primordia:fallow";
        try {
            stand(server, town.id(), id, line + 5, Stance.NEUTRAL);
            helper.assertTrue(!EmpireMinds.forTestsOpen(server, id, town.id()), "With no colony out, the town is shielded");
            long day = WorldClock.day(server);
            for (long d = day + 1; d <= day + 30; d++) {
                Empires.dawn(server, d);
                for (String e : EmpireMinds.forTestsQueue(server)) EmpireMinds.forTestsTurn(server, e);
            }
            helper.assertTrue(!EmpireMinds.forTestsDemanded(server, town.id(), id)
                    && Talks.forTestsCalls(p).stream().noneMatch(c -> c.kind() == Calls.Kind.DEMAND), "A month of turns, and no tribute is demanded");
            Voyage.Data.get(server).putOutpost(Outpost.found(town.id(), far, far, 0, 100, 0, day));
            helper.assertTrue(EmpireMinds.forTestsOpen(server, id, town.id()), "A colony in another system opens it");
            helper.assertTrue(EmpireMinds.forTestsTowardTown(server, id, EmpireMind.Act.WAR, starOf(server, far), town.id()) == TowardTown.Step.DEMAND
                    && Talks.forTestsCalls(p).stream().anyMatch(c -> c.empire().equals(id) && c.kind() == Calls.Kind.DEMAND),
                    "Then a war-minded empire above its war line demands tribute, with a call: " + Talks.forTestsCalls(p));
            helper.assertTrue(EmpireMinds.forTestsTowardTown(server, id, EmpireMind.Act.WAR, starOf(server, far), town.id()) == TowardTown.Step.NOTHING, "Once");
        } finally {
            Outposts.forTestsForget(server, town.id());
            EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), id);
        }
        helper.succeed();
    }

    /** The first welcome comes from whoever would like the town best, says how it won Civilization, and is remembered once. */
    @GameTest(template = "floor", batch = "voyage_minds", timeoutTicks = 100)
    public static void aFirstMeetingRemembersHowTheTownWon(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Firstholm");
        MinecraftServer server = p.server;
        String asked = "primordia:korrund";
        String caller = asked;
        try {
            dev.primordia.neoforge.voyage.Deeds.forTestsSettle(p, java.util.Collections.nCopies(4, dev.primordia.core.lineage.Path.MIDDLE));
            helper.assertTrue(EmpireMinds.forTestsTowardTown(server, asked, EmpireMind.Act.ALLY, 0, town.id()) == TowardTown.Step.WELCOME, "A first welcome");
            var calls = Talks.forTestsCalls(p).stream().filter(c -> c.kind() == Calls.Kind.WELCOME).toList();
            helper.assertTrue(calls.size() == 1, "From one empire: " + calls);
            caller = calls.get(0).empire();
            String trait = Empires.get(caller).orElseThrow().trait();
            helper.assertTrue(trait.equals("trader"), "A town that won by trade is called by a trader, not by the one whose turn it was: " + caller + ", " + trait);
            helper.assertTrue(Empires.act(p, Talks.CALL + caller, "answer", "", true), "Answered");
            var m = dev.primordia.neoforge.voyage.Standing.forTestsMemories(server, town.id(), caller);
            helper.assertTrue(m.containsKey("won_trade") && m.get("won_trade").value() == 12, "It has heard how: " + m);
            var greet = dev.primordia.neoforge.voyage.VoyageMoments.forTestsSent(p).stream().filter(x -> x.what() == dev.primordia.core.moment.VoyageBeats.Kind.GREET).toList();
            helper.assertTrue(greet.size() == 1 && greet.get(0).level() == dev.primordia.core.moment.GreetBeats.Heard.TRADE.ordinal()
                    && greet.get(0).extra().getInt("Stand") == dev.primordia.core.moment.GreetBeats.Stand.FULL.ordinal() && !greet.get(0).extra().getString("Theirs").isEmpty(), "And its ships greet the town, once, as a friend of traders: " + greet.size());
            helper.assertTrue(Empires.screen(p, Talks.CALL + caller).getCompound("Talk").getString("Say").equals("first_won_trade"), "And says so first");
            Empires.act(p, Talks.CALL + caller, "tone_plain", "", true);
            helper.assertTrue(Empires.screen(p, Talks.CALL + caller).getCompound("Talk").getString("Say").equals("greet"), "Once");
        } finally {
            EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), caller);
            stand(server, town.id(), caller, 0, Stance.NEUTRAL);
        }
        helper.succeed();
    }

    /** An empire that likes a town well enough offers an alliance on a call; answered yes, it is made, with no roll and short of the usual standing. */
    @GameTest(template = "floor", batch = "voyage_minds", timeoutTicks = 100)
    public static void anOfferedAllianceIsMadeOnTheCall(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Offerton");
        MinecraftServer server = p.server;
        String id = "primordia:vashti", call = Talks.CALL + id, stranger = "primordia:lumen";
        try {
            // Not met yet: a welcome, once, and no more until they meet.
            // The very first is from whoever likes the town best (aFirstMeetingRemembersHowTheTownWon); after it, from whoever's turn it is.
            helper.assertTrue(EmpireMinds.forTestsTowardTown(server, stranger, EmpireMind.Act.ALLY, 0, town.id()) == TowardTown.Step.WELCOME
                    && Talks.forTestsCalls(p).stream().filter(c -> c.kind() == Calls.Kind.WELCOME).count() == 1, "A stranger's first word is a welcome");
            EmpireMinds.forTestsTowardTown(server, stranger, EmpireMind.Act.ALLY, 0, town.id());
            helper.assertTrue(Talks.forTestsCalls(p).stream().anyMatch(c -> c.empire().equals(stranger) && c.kind() == Calls.Kind.WELCOME), "The next is its own");
            helper.assertTrue(EmpireMinds.forTestsTowardTown(server, stranger, EmpireMind.Act.ALLY, 0, town.id()) == TowardTown.Step.NOTHING, "Given once");
            stand(server, town.id(), id, 20, Stance.NEUTRAL);
            helper.assertTrue(EmpireMinds.forTestsTowardTown(server, id, EmpireMind.Act.ALLY, 0, town.id()) == TowardTown.Step.FRIENDLY, "Liked a little: a friendly call");
            stand(server, town.id(), id, 40, Stance.NEUTRAL);
            helper.assertTrue(EmpireMinds.forTestsTowardTown(server, id, EmpireMind.Act.ALLY, 0, town.id()) == TowardTown.Step.OFFER
                    && Talks.forTestsCalls(p).stream().anyMatch(c -> c.kind() == Calls.Kind.ALLIANCE), "Liked well: an offer of alliance: " + Talks.forTestsCalls(p));
            helper.assertTrue(Empires.act(p, call, "answer", "", true) && Empires.screen(p, call).getCompound("Talk").getBoolean("Offer"), "Answered, the offer stands on the screen");
            stand(server, town.id(), id, 10, Stance.NEUTRAL);
            helper.assertTrue(!Empires.act(p, call, "offer_yes", "", true) && Empires.relation(server, town.id(), id).stance() == Stance.NEUTRAL, "An offer the town has since soured is not kept");
            stand(server, town.id(), id, 40, Stance.NEUTRAL);
            EmpireMinds.forTestsTowardTown(server, id, EmpireMind.Act.ALLY, 0, town.id());
            helper.assertTrue(Empires.act(p, call, "offer_yes", "", true), "Offered again, the town accepts");
            helper.assertTrue(Empires.relation(server, town.id(), id).stance() == Stance.ALLIED && Talks.forTestsCalls(p).stream().noneMatch(c -> c.kind() == Calls.Kind.ALLIANCE), "And they are allies, at a standing short of what asking needs");
        } finally {
            Empires.ask(server, town.id(), id, dev.primordia.core.voyage.EmpireRules.Ask.END_ALLIANCE);
            EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), id);
            stand(server, town.id(), id, 0, Stance.NEUTRAL);
            stand(server, town.id(), stranger, 0, Stance.NEUTRAL);
        }
        helper.succeed();
    }

    /** An empire's raid on a colony is a real raid: a fight if one of the town gets there, the turrets' affair if not, and nothing at all while the town is away. */
    @GameTest(template = "floor", batch = "voyage_minds", timeoutTicks = 100)
    public static void aWatchedRaidOnAColonyIsAFight(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Raidmoor");
        MinecraftServer server = p.server;
        String id = "primordia:korrund", near = "primordia:hush", far = "primordia:fallow";
        long day = WorldClock.day(server);
        UUID away = UUID.randomUUID();
        var difficulty = server.getWorldData().getDifficulty();
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true); // raids are off on Peaceful
        try {
            Voyage.Data.get(server).putOutpost(Outpost.found(town.id(), near, near, 0, 100, 0, day - 30).struck(day - 1));
            Voyage.Data.get(server).putOutpost(Outpost.found(town.id(), far, far, 0, 100, 0, day - 30).struck(day - 1));
            Voyage.Data.get(server).putOutpost(Outpost.found(away, far, far, 0, 100, 0, day - 30).struck(day - 1));
            helper.assertTrue(EmpireMinds.forTestsRaidColony(server, id, town.id(), starOf(server, near)), "A raid on the colony in the player's own system");
            Outpost watched = Voyage.Data.get(server).outposts(town.id()).get(near);
            helper.assertTrue(ColonyThreats.forTestsWaiting(watched), "Waits for a fight, with one of the town there to answer it");
            Empires.forTestsAgeStore(server, town.id(), far, 100);
            int full = Empires.stored(server, town.id(), far);
            helper.assertTrue(EmpireMinds.forTestsRaidColony(server, id, town.id(), starOf(server, far)), "A raid on a colony nobody is near");
            Outpost unseen = Voyage.Data.get(server).outposts(town.id()).get(far);
            helper.assertTrue(ColonyThreats.forTestsWaiting(unseen), "Waits too: one of the town has a ship to come in from another star");
            var alarms = dev.primordia.neoforge.voyage.Jumps.forTestsChart(p).getList("Alarms", net.minecraft.nbt.Tag.TAG_COMPOUND);
            helper.assertTrue(alarms.size() == 2 && alarms.getCompound(1).getString("Planet").equals(far) && alarms.getCompound(1).getInt("Star") == starOf(server, far), "Both are on their star map: " + alarms);
            ColonyThreats.forTestsLate(server, unseen);
            int now = Empires.stored(server, town.id(), far);
            helper.assertTrue(!ColonyThreats.forTestsWaiting(unseen) && now >= full - full / 4, "Nobody came: settled by its turrets, a quarter at most lost: " + full + " to " + now);
            helper.assertTrue(!EmpireMinds.forTestsRaidColony(server, id, town.id(), starOf(server, far)), "And not twice in a day");
            // A town with nobody on: 30 dawns of a hostile neighbour at war, and nothing is taken.
            stand(server, away, id, -90, Stance.WAR);
            Empires.forTestsAgeStore(server, away, far, 100);
            int had = Empires.stored(server, away, far);
            for (int i = 0; i < 30; i++) {
                helper.assertTrue(!EmpireMinds.forTestsRaidColony(server, id, away, starOf(server, far))
                        && EmpireMinds.forTestsTowardTown(server, id, EmpireMind.Act.RAID, starOf(server, far), away) == TowardTown.Step.NOTHING, "Dawn " + i + ": no raid on a town with nobody on");
                Empires.dawn(server, day + 1 + i);
            }
            helper.assertTrue(Empires.stored(server, away, far) >= had && Voyage.Data.get(server).outposts(away).get(far).threat() < day, "The offline town lost nothing");
        } finally {
            server.setDifficulty(difficulty, true);
            Outposts.forTestsForget(server, town.id());
            Outposts.forTestsForget(server, away);
            Relations.restore(server, Side.town(away), Empire.side(id), new Relation(0, Stance.NEUTRAL, 0, 0, 0));
            EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), id);
        }
        helper.succeed();
    }

    /**
     * Allies take your side: an empire friendly with a town and one that hates it think the worse of each other
     * (Spore's shared enemies), it raids your enemy, and if one of the town saw it win, it is glad of you.
     */
    @GameTest(template = "floor", batch = "voyage_minds", timeoutTicks = 100)
    public static void anAllyRaidsYourEnemy(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Sidewell");
        MinecraftServer server = p.server;
        String ally = "primordia:vashti", enemy = "primordia:tessellate";
        Side sa = Empire.side(ally), sb = Empire.side(enemy);
        Relation was = Relations.get(server, sa, sb);
        try {
            int apart = EmpireTurns.fixed(EmpireMinds.forTestsWorld(server), ally, enemy);
            stand(server, town.id(), ally, 90, Stance.ALLIED);
            stand(server, town.id(), enemy, -90, Stance.WAR);
            int shared = EmpireTurns.fixed(EmpireMinds.forTestsWorld(server), ally, enemy);
            helper.assertTrue(shared == apart + EmpireTurns.SHARED_ENEMY, "Your friend and your enemy share you as a grudge: " + apart + " to " + shared);
            int star = EmpireRealms.forTestsBorderStar(server, enemy);
            EmpireMinds.forTestsWorld(server).raw.remove(star); // raids are only at developed worlds
            helper.assertTrue(EmpireMinds.raid(server, ally, star), "Your ally strikes at your enemy");
            helper.assertTrue(EmpireMinds.forTestsWorld(server).raids.stream().anyMatch(r -> r.raider().equals(ally) && r.victim().equals(enemy)), "A raid under way");
            // Won where one of the town saw it: the ally is glad of a friend who shares its enemy.
            int home = Galaxies.at(p).address();
            int before = Empires.relation(server, town.id(), ally).meter();
            stand(server, town.id(), ally, 40, Stance.ALLIED);
            EmpireMinds.forTestsHappened(server, List.of(new EmpirePolitics.Event(EmpirePolitics.Kind.RAID_WON, ally, enemy, EmpireLand.STAR + home, WorldClock.day(server))));
            helper.assertTrue(Empires.relation(server, town.id(), ally).meter() > 40, "Seen, the win is felt as a shared enemy: " + Empires.relation(server, town.id(), ally).meter() + " (was " + before + ")");
        } finally {
            Relations.restore(server, sa, sb, was);
            EmpireMinds.forTestsWorld(server).raids.removeIf(r -> r.raider().equals(ally));
            EmpireMinds.forTestsWorld(server).minds.keySet().removeIf(k -> k.contains(ally) && k.contains(enemy));
            EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), ally);
            stand(server, town.id(), ally, 0, Stance.NEUTRAL);
            stand(server, town.id(), enemy, 0, Stance.NEUTRAL);
        }
        helper.succeed();
    }

    /** An empire that lost a star by war raids a colony there once, within three dawns, and not after peace. */
    @GameTest(template = "floor", batch = "minds_back", timeoutTicks = 100)
    public static void theLoserOfAStarComesBackOnce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town town = town(helper, p, "Lastmoor");
        MinecraftServer server = p.server;
        String id = "primordia:korrund", at = "primordia:fallow";
        long day = WorldClock.day(server);
        int star = starOf(server, at);
        var d = Voyage.Data.get(server);
        var difficulty = server.getWorldData().getDifficulty();
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        java.util.function.LongConsumer dawn = today -> ColonyThreats.forTestsDawn(server, d.outposts(town.id()).get(at), today);
        java.util.function.BooleanSupplier vowed = () -> StarWars.forTestsVowed(server, town.id(), star, id);
        var land = EmpireRealms.forTestsLand(server);
        int kept = EmpireRealms.forTestsBorderStar(server, id);
        try {
            helper.assertTrue(id.equals(land.get(kept)), "It has a star left");
            // Founded as late as the last dawn here, so that no ordinary threat, which the town's own id decides, comes instead.
            Outpost fresh = Outpost.found(town.id(), at, at, 0, 100, 0, day + 4).struck(day - 5);
            d.putOutpost(fresh);
            stand(server, town.id(), id, -90, Stance.WAR);
            StarWars.forTestsVow(server, town.id(), star, id, day);
            dawn.accept(day);
            helper.assertTrue(vowed.getAsBoolean() && !ColonyThreats.forTestsWaiting(fresh), "Not on the day itself");
            dawn.accept(day + 1);
            helper.assertTrue(!vowed.getAsBoolean() && ColonyThreats.forTestsWaiting(fresh), "At the next dawn it comes, for a new colony too");
            ColonyThreats.forTestsLate(server, fresh);

            d.putOutpost(fresh);
            dawn.accept(day + 2);
            helper.assertTrue(!ColonyThreats.forTestsWaiting(fresh), "And only once");

            StarWars.forTestsVow(server, town.id(), star, id, day);
            dawn.accept(day + 4);
            helper.assertTrue(!vowed.getAsBoolean() && !ColonyThreats.forTestsWaiting(fresh), "After three days it has given up");

            StarWars.forTestsVow(server, town.id(), star, id, day);
            stand(server, town.id(), id, 0, Stance.NEUTRAL);
            dawn.accept(day + 1);
            helper.assertTrue(!vowed.getAsBoolean() && !ColonyThreats.forTestsWaiting(fresh), "Nor does it come in peace");
        } finally {
            d.forTestsRemoveOutpost(town.id(), at);
            EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), id);
            server.setDifficulty(difficulty, true);
        }
        helper.succeed();
    }
}
