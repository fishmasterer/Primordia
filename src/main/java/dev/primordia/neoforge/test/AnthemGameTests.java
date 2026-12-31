package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Anthem;
import dev.primordia.core.civ.CivDifficulty;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Anthems;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NoteBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** A town's anthem in the world (docs/anthem.md), and selling a building. The rules themselves are in {@code AnthemTests}. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class AnthemGameTests {
    private AnthemGameTests() {}

    private static final BlockPos STAND = new BlockPos(5, 1, 5);

    private static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        return Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
    }

    /** Written by those who may ring the bell, it lifts the mood and plays once in five minutes. */
    @GameTest(template = "floor", batch = "anthem_write")
    public static void theLeaderWritesTheTownsAnthem(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), stranger = TestPlayers.mock(helper);
        Town t = town(helper, p, "Tunehold");
        var server = p.server;
        Anthems.forTestsQuiet();
        BlockPos stand = helper.absolutePos(STAND);
        helper.getLevel().setBlockAndUpdate(stand, Anthems.ANTHEM_STAND.get().defaultBlockState());
        p.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() - 1);
        stranger.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() - 1);
        int[] before = {0};
        String tune = "abcdefgh--------|quick|bell|march|wind", shorter = "abcdefg---------|quick|bell|march|wind";
        helper.assertTrue(!Anthems.play(server, t.id()), "A town with no tune plays none");
        helper.assertTrue(!Anthems.write(stranger, stand, tune) && Anthems.of(server, t.id()).isEmpty(), "Someone from elsewhere can't write it");
        helper.assertTrue(!Anthems.write(p, stand, shorter) && Anthems.of(server, t.id()).isEmpty(), "Seven notes are too few");
        helper.assertTrue((before[0] = row(server, t)) <= 0, "No tune, no mood");
        helper.assertTrue(Anthems.write(p, stand, tune) && Anthems.of(server, t.id()).orElseThrow().encode().equals(tune), "The leader writes it");
        helper.assertTrue(Anthems.writer(server, t.id()).orElseThrow().equals(p.getGameProfile().getName()), "It names who wrote it");
        helper.assertTrue(row(server, t) == before[0] + MoodValue.ANTHEM.whole() && MoodValue.ANTHEM.whole() == 2, "It lifts the mood by 2");
        helper.assertTrue(Anthems.play(server, t.id()), "It plays");
        helper.assertTrue(!Anthems.play(server, t.id()), "and not again within five minutes");
        helper.succeed();
    }

    private static int row(net.minecraft.server.MinecraftServer server, Town t) {
        return Moods.rows(server, t).stream().filter(r -> r.source() == TownMood.Source.LEISURE).mapToInt(TownMood.Row::value).sum();
    }

    /** Note blocks struck near a listening stand are written down; those further off are not. */
    @GameTest(template = "floor", batch = "anthem_play_in", timeoutTicks = 400)
    public static void noteBlocksByTheStandAreWrittenDown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, "Notehold");
        ServerLevel level = helper.getLevel();
        BlockPos stand = helper.absolutePos(STAND), near = stand.offset(0, 4, 0), far = stand.offset(0, 0, 12);
        level.setBlockAndUpdate(stand, Anthems.ANTHEM_STAND.get().defaultBlockState());
        p.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() - 1);
        helper.assertTrue(Anthems.listen(p, stand), "The stand listens to the leader");
        for (int i = 0; i < 8; i++) {
            int note = i * 3;
            helper.runAfterDelay(1 + i * 10L, () -> {
                strike(level, near, p, note);
                strike(level, far, p, 24);
            });
        }
        helper.succeedWhen(() -> {
            var a = Anthems.of(level.getServer(), t.id());
            helper.assertTrue(a.isPresent(), "Not written yet");
            helper.assertTrue(a.get().steps().subList(0, 8).equals(List.of(0, 3, 6, 9, 12, 15, 18, 21)) && a.get().notes() == 8, "The notes as struck: " + a.get().encode());
            helper.assertTrue(a.get().tempo() == Anthem.Tempo.STEADY, "and how fast: " + a.get().tempo());
            level.removeBlock(far, false);
        });
    }

    private static void strike(ServerLevel level, BlockPos at, ServerPlayer p, int note) {
        level.setBlockAndUpdate(at, Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.NOTE, note));
        level.getBlockState(at).attack(level, at, p);
    }

    /** A packed-up building is sold at the Hall, asked twice, for the difficulty's share. */
    @GameTest(template = "floor", batch = "sell_building")
    public static void aPackedBuildingIsSoldAtTheHall(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, "Sellhold");
        var data = TownSavedData.get(p.server);
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        ItemStack blueprint = new ItemStack(TownBuildings.TOWN_BLUEPRINT.get());
        helper.assertTrue(!SellBack.building(p, hall, blueprint), "Nothing is packed, so there is nothing to sell");
        blueprint.set(TownBuildings.PACKED.get(), TownBuilding.HOUSE.id);
        long before = data.ledger(t.id()).amount(Resource.MATERIALS);
        helper.assertTrue(SellBack.building(p, hall, blueprint) && data.ledger(t.id()).amount(Resource.MATERIALS) == before, "The first click asks");
        SellBack.building(p, hall, blueprint);
        CivDifficulty d = SellBack.difficulty(p.server);
        long got = data.ledger(t.id()).amount(Resource.MATERIALS) - before;
        helper.assertTrue(got == d.back(TownBuilding.HOUSE.materials) && got > 0, "The second pays the share on " + d + ": " + got);
        helper.assertTrue(blueprint.get(TownBuildings.PACKED.get()) == null, "and the blueprint carries nothing");
        helper.succeed();
    }
}
