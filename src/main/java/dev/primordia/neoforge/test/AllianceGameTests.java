package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.RivalBonds;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.tribe.AllianceSavedData;
import dev.primordia.neoforge.tribe.Alliances;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Rival feuds and living alliances (docs/rival-relations.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class AllianceGameTests {
    private AllianceGameTests() {}

    private static Tribe tribe(GameTestHelper helper, UUID chief, int members) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        Tribe t = Tribe.found(UUID.randomUUID(), chief, "Test Tribe",
                new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        List<TribeMember> list = new ArrayList<>();
        for (int i = 0; i < members; i++) list.add(new TribeMember(UUID.randomUUID(), TribeMember.Kind.KIN, "idle", i));
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), list, 2, 0, 0, t.freeHatched(),
                t.nextFreeHatch(), 0, t.foundedDay(), members);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    /** {@code r} with its camp at {@code camp} in the test area and placed. */
    private static RivalTribe at(GameTestHelper helper, RivalTribe r, BlockPos camp, RivalTribe.Trade trade) {
        BlockPos abs = helper.absolutePos(camp);
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(r.camp().dim(), abs.getX(), abs.getY(), abs.getZ()), r.members(), r.size(), r.food(),
                true, 0, 0, null, trade, null, null);
        RivalSavedData.get(helper.getLevel().getServer()).put(r);
        helper.setBlock(camp, Primordia.RIVAL_TOTEM.get());
        return r;
    }

    private static int meter(MinecraftServer server, UUID rival) {
        return Rivals.meter(server, RivalSavedData.get(server).get(rival).orElseThrow());
    }

    private static RivalTribe ally(GameTestHelper helper, Tribe t) {
        var server = helper.getLevel().getServer();
        RivalTribe r = at(helper, Rivals.appear(server, t).get(0), new BlockPos(3, 1, 3), null);
        dev.primordia.neoforge.faction.Relations.change(server, dev.primordia.core.faction.Side.tribe(t.id()), dev.primordia.core.faction.Side.tribe(r.id()),
                dev.primordia.core.tribe.RivalWants.JOIN - meter(server, r.id()));
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMeetings.forTestsAccept(server, r.id()), "It joins at 90");
        return RivalSavedData.get(server).get(r.id()).orElseThrow();
    }

    @GameTest(template = "floor", batch = "alliances")
    public static void helpingOneRivalCoolsItsEnemy(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, UUID.randomUUID(), 8);
        List<RivalTribe> rivals = Rivals.appear(server, t);
        Alliances.dealPairs(server, t.id());
        List<RivalTribe> placed = new ArrayList<>();
        for (RivalTribe r : rivals) {
            RivalTribe p = r.placedAt(64);
            RivalSavedData.get(server).put(p);
            placed.add(p);
        }
        int feuds = 0, friends = 0;
        RivalTribe a = null, b = null;
        for (int i = 0; i < 3; i++)
            for (int j = i + 1; j < 3; j++) {
                var bond = Alliances.bond(server, placed.get(i), placed.get(j));
                if (bond == RivalBonds.Bond.FEUD) { feuds++; a = placed.get(i); b = placed.get(j); }
                if (bond == RivalBonds.Bond.FRIENDS) friends++;
            }
        helper.assertTrue(feuds == 1 && friends == 1, "one feud and one friendship among three rivals: " + feuds + ", " + friends);
        int aBefore = meter(server, a.id()), bBefore = meter(server, b.id());
        Rivals.giveGift(server, a, RivalRules.METER_GIFT);
        int delta = meter(server, a.id()) - aBefore;
        int expected = RivalBonds.ripple(Alliances.pairMeter(server, a, b), delta);
        helper.assertTrue(delta > 0 && expected < 0 && meter(server, b.id()) - bBefore == expected,
                "a gift of +" + delta + " to one rival moves its enemy by " + expected + ", saw " + (meter(server, b.id()) - bBefore));
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "alliances", timeoutTicks = 200)
    public static void aFriendlyWinMakesALiveAlly(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, UUID.randomUUID(), 1);
        RivalTribe r = ally(helper, t);
        helper.assertTrue(r.wonBy().orElseThrow() == RivalTribe.Route.TRIALS, "won as a friend");
        helper.assertTrue(Alliances.isAlly(server, r), "the ally stance is set");
        helper.assertTrue(meter(server, r.id()) >= 70, "meter raised to the alliance line");
        helper.assertTrue(Alliances.cardNote(server, r).contains("Ally, arms 0 of 3"), "card shows the alliance: " + Alliances.cardNote(server, r));
        var p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
        helper.succeedWhen(() -> {
            var near = helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class,
                    new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(3, 1, 3))).inflate(8),
                    c -> dev.primordia.neoforge.tribe.RivalCamps.rivalOf(c).filter(r.id()::equals).isPresent());
            helper.assertTrue(!near.isEmpty(), "an ally's camp stays populated after the win");
            helper.assertTrue(near.stream().allMatch(c -> c.isCalm()), "ally members never turn on the chief by themselves");
        });
    }

    @GameTest(template = "floor", batch = "alliances")
    public static void callHornAtAnAllyGivesAWarParty(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        Tribe t = tribe(helper, p.getUUID(), 1);
        RivalTribe r = ally(helper, t);
        Relations.change(server, Side.tribe(t.id()), Side.tribe(r.id()), 100); // close allies
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 1, 5)));
        int before = meter(server, r.id());
        helper.assertTrue(Alliances.horn(p), "the horn reaches the ally at its Totem");
        int size = Alliances.partyOf(r.id()).map(List::size).orElse(0);
        helper.assertTrue(size == Math.min(RivalBonds.WAR_PARTY, r.members()), "a war party of " + size);
        helper.assertTrue(meter(server, r.id()) == before - RivalBonds.WAR_PARTY_COST, "the favour costs 10");
        Alliances.horn(p);
        helper.assertTrue(meter(server, r.id()) == before - RivalBonds.WAR_PARTY_COST, "one war party a day");
        Alliances.reset();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "alliances")
    public static void anIgnoredCallForHelpCostsTheAlliance(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, UUID.randomUUID(), 1);
        RivalTribe r = ally(helper, t);
        AllianceSavedData data = AllianceSavedData.get(server);
        data.put(r.id(), data.get(r.id()).called(dev.primordia.neoforge.clock.WorldClock.day(server), Optional.empty()));
        helper.assertTrue(Alliances.cardNote(server, r).contains("Calls for help"), "card shows the call");
        int before = meter(server, r.id()), members = r.members();
        Alliances.dusk(server);
        RivalTribe after = RivalSavedData.get(server).get(r.id()).orElseThrow();
        helper.assertTrue(!data.get(r.id()).callOpen(), "the call closes at dusk");
        helper.assertTrue(after.members() == members - 1, "the ally lost one member");
        helper.assertTrue(meter(server, r.id()) == before + RivalBonds.IGNORED_METER, "and thinks less of you");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "alliances")
    public static void armingAnAllyAndSaving(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        Tribe t = tribe(helper, p.getUUID(), 1);
        RivalTribe r = ally(helper, t);
        for (int i = 0; i < RivalBonds.WEAPONS_PER_LEVEL; i++) {
            var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_SWORD);
            Rivals.use(p, helper.absolutePos(new BlockPos(3, 1, 3)), sword);
            helper.assertTrue(sword.isEmpty(), "the ally takes the sword");
        }
        helper.assertTrue(Alliances.armsLevel(server, r) == 1, "four weapons make arms level 1");
        helper.assertTrue(Relations.get(server, Side.tribe(t.id()), Side.tribe(r.id())).stance() == Stance.ALLIED, "still allied");
        CompoundTag saved = AllianceSavedData.get(server).save(new CompoundTag(), server.registryAccess());
        var back = AllianceSavedData.load(saved, server.registryAccess());
        helper.assertTrue(back.get(r.id()).equals(AllianceSavedData.get(server).get(r.id())), "alliance state round-trips through NBT");
        helper.succeed();
    }
}
