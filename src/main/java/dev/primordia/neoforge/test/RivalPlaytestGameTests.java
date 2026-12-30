package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.Belonging;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.LookQueryPayload;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Where;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Set;
import java.util.UUID;

/** Tribe playtest, 22 Dec 2026: rival camp coordinates, whose creatures read as whose, and Nests on rival land. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RivalPlaytestGameTests {
    private RivalPlaytestGameTests() {}

    private static Tribe tribe(GameTestHelper helper, UUID chief) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        Tribe t = Tribe.found(UUID.randomUUID(), chief, "Test Tribe",
                new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    /** A rival of {@code t} with its camp built at {@code camp} in the test area, its Totem standing. */
    private static RivalTribe camp(GameTestHelper helper, Tribe t, BlockPos camp) {
        var server = helper.getLevel().getServer();
        BlockPos abs = helper.absolutePos(camp);
        RivalTribe r = new RivalTribe(UUID.randomUUID(), t.id(), 0, "Test Rivals", 1L, UUID.randomUUID(), Diet.OMNIVORE, 0xAA7744,
                new Tribe.Totem(t.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), 4, 4, 20, true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        helper.setBlock(camp, Primordia.RIVAL_TOTEM.get());
        return r;
    }

    private static void cleanUp(GameTestHelper helper, Tribe t) {
        var server = helper.getLevel().getServer();
        Rivals.forget(server, t.id());
        TribeSavedData.get(server).remove(t.id());
    }

    @GameTest(template = "floor", batch = "rival_playtest")
    public static void anUnbuiltCampShowsNoRawHeight(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        String dim = helper.getLevel().dimension().location().toString();
        String shown = Where.describe(p, dim, 500, RivalTribe.UNPLACED, -300);
        helper.assertTrue(!shown.contains("2147483648") && shown.startsWith("(500, -300)"), "camp coordinates: " + shown);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rival_playtest")
    public static void noNestOnARivalsLand(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        Tribe t = tribe(helper, UUID.randomUUID()); // someone else's tribe: its rival's land is closed to everyone
        RivalTribe r = camp(helper, t, new BlockPos(3, 1, 3));
        String here = NestLedger.placeRefusal(p, helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)));
        helper.assertTrue(here.equals("entity.nest_block.rival_land"), "a Nest beside a rival's Totem is refused: " + here);
        BlockPos far = helper.absolutePos(new BlockPos(3, 1, 3)).offset(80, 0, 0);
        String away = NestLedger.placeRefusal(p, helper.getLevel(), far);
        helper.assertTrue(!away.equals("entity.nest_block.rival_land"), "five chunks off is not its land: " + away);
        // Once the rival is won, its camp is no longer closed land.
        RivalSavedData.get(helper.getLevel().getServer()).put(new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(),
                r.diet(), r.colour(), r.camp(), r.members(), r.size(), r.food(), true, 0, 0, null, null, null,
                java.util.Optional.of(RivalTribe.Route.TRIALS)));
        String won = NestLedger.placeRefusal(p, helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)));
        helper.assertTrue(!won.equals("entity.nest_block.rival_land"), "a won rival's land is open: " + won);
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rival_playtest")
    public static void rivalsAndKinReadAsWhoseTheyAre(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
        Tribe t = tribe(helper, p.getUUID());
        RivalTribe r = camp(helper, t, new BlockPos(3, 1, 3));
        CreatureEntity rival = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        rival.setGroupOwner(Owner.settlement(r.id()));
        rival.getPersistentData().putUUID(RivalCamps.TAG_RIVAL, r.id());
        rival.refreshBelonging();
        helper.assertTrue(rival.belonging() == Belonging.RIVAL, "a rival's member is the rival's, not wild: " + rival.belonging());
        var look = LookQueryPayload.answer(p, rival.getId()).orElseThrow();
        helper.assertTrue(!look.rival().isEmpty() && look.tribe().equals(r.name()), "the look card names the rival: " + look);
        CreatureEntity kin = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 2));
        Ownership.assign(kin, Owner.settlement(t.id()));
        kin.refreshBelonging();
        helper.assertTrue(kin.belonging() == Belonging.KIN, "a tribe's member is kin: " + kin.belonging());
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 1));
        wild.refreshBelonging();
        helper.assertTrue(wild.belonging() == Belonging.NONE, "a wild creature is neither");
        cleanUp(helper, t);
        helper.succeed();
    }
}
