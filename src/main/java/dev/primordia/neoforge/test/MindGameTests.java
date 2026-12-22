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
import dev.primordia.core.voyage.mind.EmpireTurns;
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
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;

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
        for (long d = day + 1; d <= day + 14; d++) {
            news.addAll(Empires.dawn(server, d));
            for (String id : EmpireMinds.forTestsQueue(server)) {
                helper.assertTrue(awake.contains(id), "Only an awake empire takes a turn: " + id);
                news.addAll(EmpireMinds.forTestsTurn(server, id).events());
            }
        }
        EmpireTurns.World w = EmpireMinds.forTestsWorld(server);
        helper.assertTrue(awake.stream().allMatch(id -> w.treasury.containsKey(id) && w.means.containsKey(id)), "The awake empires have treasuries and means");
        boolean farStill = true;
        for (var e : before.entrySet()) if (!awake.contains(e.getValue()) && !e.getValue().equals(EmpireRealms.forTestsLand(server).get(e.getKey()))) farStill = false;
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
            helper.assertTrue(mind.getString("Quirk").equals("generous") && mind.getInt("Arms") == was.arms() && mind.getInt("Strength") > 0 && !mind.getString("Wealth").isEmpty(),
                    "They tell their quirk, arms, strength and wealth: " + mind);
            CompoundTag card = Empires.chart(p).getCompound("Empires").getCompound(id);
            helper.assertTrue(card.getString("Quirk").equals("generous"), "And the map's card shows the quirk once met: " + card);
        } finally {
            w.means.put(id, was);
            EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), id);
        }
        helper.succeed();
    }
}
