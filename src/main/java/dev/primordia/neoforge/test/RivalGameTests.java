package dev.primordia.neoforge.test;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Rival tribes in the world: appearing as the tribe grows, saving, and the rival Totem. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RivalGameTests {
    private RivalGameTests() {}

    private static Tribe tribe(GameTestHelper helper, int members) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        Tribe t = Tribe.found(UUID.randomUUID(), UUID.randomUUID(), "Test Tribe",
                new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        List<TribeMember> list = new java.util.ArrayList<>();
        for (int i = 0; i < members; i++) list.add(new TribeMember(UUID.randomUUID(), TribeMember.Kind.KIN, "idle", i));
        // Two Dens' worth of room, so a test tribe can reach the 8 that releases the later rivals.
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), list, 2, 0, 0, t.freeHatched(),
                t.nextFreeHatch(), 0, t.foundedDay(), members);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void rivalsAppearAsTheTribeGrows(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe small = tribe(helper, 3);
        List<RivalTribe> first = Rivals.appear(server, small);
        helper.assertTrue(first.size() == 1 && first.get(0).members() == 6 && !first.get(0).placed(), "one rival of 6 at founding, camp not built yet");
        Tribe big = tribe(helper, 8);
        List<RivalTribe> all = Rivals.appear(server, big);
        helper.assertTrue(all.size() == 3 && all.get(2).size() == 10, "three rivals at 8 members, the last of 10");
        helper.assertTrue(Rivals.appear(server, big).size() == 3, "no extra rivals on a second check");
        double d = Math.hypot(all.get(1).camp().x() - big.totem().x(), all.get(1).camp().z() - big.totem().z());
        helper.assertTrue(d >= 150 && d <= 400, "camp 150 to 400 blocks away, was " + d);
        helper.assertTrue(Rivals.board(server, big.id()).total() == 3 && Rivals.board(server, big.id()).won() == 0, "board 0 of 3");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void rivalSavesAndLoads(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RivalTribe r = Rivals.appear(server, tribe(helper, 1)).get(0).deliver(3).rival().gift().rival();
        CompoundTag tag = new RivalSavedData().save(new CompoundTag(), server.registryAccess());
        RivalSavedData d = new RivalSavedData();
        d.put(r);
        CompoundTag saved = d.save(new CompoundTag(), server.registryAccess());
        RivalSavedData back = RivalSavedData.load(saved, server.registryAccess());
        helper.assertTrue(back.get(r.id()).orElseThrow().equals(r), "rival round-trips through NBT");
        helper.assertTrue(tag.getList("Rivals", 10).isEmpty(), "empty data saves empty");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void breakingTheTotemAndDefeatingTheChiefConquers(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        BlockPos camp = new BlockPos(3, 1, 3);
        BlockPos abs = helper.absolutePos(camp);
        RivalTribe r = Rivals.appear(server, t).get(0);
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(t.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        helper.setBlock(camp, Primordia.RIVAL_TOTEM.get());
        Rivals.totemBroken(helper.getLevel(), abs, null);
        helper.setBlock(camp, Blocks.AIR);
        UUID id = r.id();
        helper.assertTrue(!RivalSavedData.get(server).get(id).orElseThrow().totemStanding(), "Totem down");
        helper.assertFalse(RivalSavedData.get(server).get(id).orElseThrow().won(), "not won with the chief home");
        Rivals.chiefDefeated(server, id);
        RivalTribe won = RivalSavedData.get(server).get(id).orElseThrow();
        helper.assertTrue(won.wonBy().orElseThrow() == RivalTribe.Route.RAID, "conquered by raid");
        helper.assertTrue(RivalSavedData.get(server).takeOwed(t.chief()) == 150, "offline chief is owed 150 DNA");
        helper.succeed();
    }
}
