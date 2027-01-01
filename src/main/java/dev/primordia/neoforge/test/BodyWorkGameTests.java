package dev.primordia.neoforge.test;

import com.mojang.serialization.JsonOps;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.work.BodyWork;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.BareWork;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Breaking blocks with the body, no tool in hand (docs/body-work.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class BodyWorkGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    /** A player in Survival beside {@link #AT}, with a plain body and these parts on it. */
    private static ServerPlayer player(GameTestHelper helper, String... parts) {
        ServerPlayer p = TestPlayers.survival(helper);
        Genome g = Presets.ALL.get("starter").apply(p.getUUID());
        // Only what the test names may do work.
        g = g.withParts(g.parts().stream().filter(x -> PartDataLoader.INSTANCE.get(x.partId()).orElseThrow().work().isEmpty()).toList());
        for (String part : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        Forms.set(p, Optional.of(g));
        TestPlayers.ready(p);
        BlockPos at = helper.absolutePos(AT);
        p.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 0.5, 90, 0);
        p.setOnGround(true);
        return p;
    }

    private static void hold(ServerPlayer p, net.minecraft.world.item.Item item) { p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item)); }

    /** Digs a block the way a player's own game asks for it, for as long as it takes, and says what it dropped. */
    private static String dig(GameTestHelper helper, ServerPlayer p, Block block) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(AT);
        level.setBlockAndUpdate(at, block.defaultBlockState());
        float each = level.getBlockState(at).getDestroyProgress(p, level, at);
        p.gameMode.handleBlockBreakAction(at, Action.START_DESTROY_BLOCK, Direction.UP, level.getMaxBuildHeight(), 0);
        for (int i = 0; i < Math.ceil(1 / each); i++) p.gameMode.tick();
        p.gameMode.handleBlockBreakAction(at, Action.STOP_DESTROY_BLOCK, Direction.UP, level.getMaxBuildHeight(), 0);
        helper.assertTrue(level.getBlockState(at).isAir(), block + " is broken");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(1.5));
        String said = drops.stream().map(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i.getItem().getItem()).getPath()).distinct().sorted().collect(Collectors.joining(" "));
        drops.forEach(ItemEntity::discard);
        return said;
    }

    private static void drops(GameTestHelper helper, ServerPlayer p, Block block, String want) {
        String got = dig(helper, p, block);
        helper.assertTrue(got.equals(want), block + " drops [" + got + "], not [" + want + "]");
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void hornsGetWhatAStonePickaxeWould(GameTestHelper helper) {
        for (String part : new String[]{"horns_ram", "horns_ram_3"}) {
            ServerPlayer p = player(helper, part);
            drops(helper, p, Blocks.STONE, "cobblestone");
            drops(helper, p, Blocks.COAL_ORE, "coal");
            drops(helper, p, Blocks.IRON_ORE, "raw_iron");
            drops(helper, p, Blocks.GOLD_ORE, "");
            drops(helper, p, Blocks.REDSTONE_ORE, "");
            drops(helper, p, Blocks.DIAMOND_ORE, "");
            hold(p, Items.APPLE);
            drops(helper, p, Blocks.STONE, "cobblestone"); // an apple is no tool
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void aBodyWithoutThePartGetsNothingFromStone(GameTestHelper helper) {
        ServerPlayer p = player(helper, "arm_claw", "mouth_fangs", "arm_scythe");
        drops(helper, p, Blocks.STONE, "");
        drops(helper, p, Blocks.IRON_ORE, "");
        drops(helper, p, Blocks.DIRT, "dirt");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void clawsGetSnowballsAndBladesString(GameTestHelper helper) {
        ServerPlayer claws = player(helper, "arm_claw"), blade = player(helper, "tail_blade"), plain = player(helper);
        drops(helper, claws, Blocks.SNOW_BLOCK, "snowball");
        drops(helper, claws, Blocks.COBWEB, "");
        drops(helper, blade, Blocks.COBWEB, "string");
        drops(helper, blade, Blocks.SNOW_BLOCK, "");
        drops(helper, plain, Blocks.SNOW_BLOCK, "");
        drops(helper, plain, Blocks.COBWEB, "");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void aToolInHandDoesTheWorkAsBefore(GameTestHelper helper) {
        ServerPlayer p = player(helper, "horns_ram_3", "arm_claw");
        hold(p, Items.WOODEN_PICKAXE);
        drops(helper, p, Blocks.STONE, "cobblestone");
        drops(helper, p, Blocks.IRON_ORE, "");
        speed(helper, p, Blocks.STONE, 2);
        speed(helper, p, Blocks.DIRT, 1);
        hold(p, Items.WOODEN_SHOVEL);
        drops(helper, p, Blocks.STONE, "");
        helper.succeed();
    }

    private static void speed(GameTestHelper helper, ServerPlayer p, Block block, double want) {
        float is = p.getDigSpeed(block.defaultBlockState(), helper.absolutePos(AT));
        helper.assertTrue(Math.abs(is - want) < 0.01, block + " at speed " + is + ", not " + want);
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void aBetterTierWorksFaster(GameTestHelper helper) {
        speed(helper, player(helper, "horns_goat"), Blocks.STONE, 2);
        speed(helper, player(helper, "horns_goat_2"), Blocks.STONE, 4);
        speed(helper, player(helper, "horns_goat_3"), Blocks.STONE, 6);
        speed(helper, player(helper, "horns_goat_4"), Blocks.STONE, 6);
        ServerPlayer p = player(helper, "leg_talon_2", "tail_blade_3", "arm_raptor");
        speed(helper, p, Blocks.DIRT, 4);
        for (Block b : new Block[]{Blocks.OAK_LEAVES, Blocks.COBWEB, Blocks.WHEAT, Blocks.VINE, Blocks.HAY_BLOCK, Blocks.WHITE_WOOL}) speed(helper, p, b, 6);
        speed(helper, player(helper, "arm_claw"), Blocks.DIRT, 4); // as before there were kinds of work
        helper.succeed();
    }

    private static float hunger(ServerPlayer p, Runnable work) {
        p.getFoodData().setExhaustion(0);
        work.run();
        return p.getFoodData().getExhaustionLevel();
    }

    private static void costs(GameTestHelper helper, float is, float want, String what) {
        helper.assertTrue(Math.abs(is - want) < 1e-4, what + " costs " + want + ", not " + is);
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void workingWithTheBodyMakesHungry(GameTestHelper helper) {
        ServerPlayer p = player(helper, "horns_ram");
        float block = 0.005f;
        costs(helper, hunger(p, () -> dig(helper, p, Blocks.STONE)), block + BodyWork.EXHAUSTION, "Stone broken with horns");
        costs(helper, hunger(p, () -> dig(helper, p, Blocks.DIRT)), block, "Dirt, which horns are not for,");
        hold(p, Items.WOODEN_PICKAXE);
        costs(helper, hunger(p, () -> dig(helper, p, Blocks.STONE)), block, "Stone broken with a pickaxe");
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        // Moves that take many blocks ask in the same way whether each may go. That is no digging.
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(AT);
        level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        costs(helper, hunger(p, () -> NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, at, level.getBlockState(at), p))), 0, "Asking about a block");

        // A claim stops a break with this same event.
        Consumer<BlockEvent.BreakEvent> guard = e -> { if (e.getPlayer() == p) e.setCanceled(true); };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, guard);
        try {
            costs(helper, hunger(p, () -> {
                p.gameMode.handleBlockBreakAction(at, Action.START_DESTROY_BLOCK, Direction.UP, level.getMaxBuildHeight(), 0);
                for (int i = 0; i < 60; i++) p.gameMode.tick();
                p.gameMode.handleBlockBreakAction(at, Action.STOP_DESTROY_BLOCK, Direction.UP, level.getMaxBuildHeight(), 0);
            }), 0, "A block that may not be broken");
        } finally {
            NeoForge.EVENT_BUS.unregister(guard);
        }
        helper.assertTrue(level.getBlockState(at).is(Blocks.STONE), "It still stands");

        p.setGameMode(GameType.CREATIVE);
        costs(helper, hunger(p, () -> p.gameMode.handleBlockBreakAction(at, Action.START_DESTROY_BLOCK, Direction.UP, level.getMaxBuildHeight(), 0)), 0, "A block in Creative");
        helper.assertTrue(level.getBlockState(at).isAir(), "It is gone at once in Creative");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void aPlayerWithNoBodyWorksAsInMinecraft(GameTestHelper helper) {
        ServerPlayer p = player(helper, "horns_ram");
        Forms.set(p, Optional.empty());
        helper.assertTrue(BareWork.of(p).isEmpty(), "No body, no work");
        drops(helper, p, Blocks.STONE, "");
        speed(helper, p, Blocks.STONE, 1);
        helper.succeed();
    }

    /** What the server sends a client of a part is written and read by the same codec as its file. */
    @GameTest(template = "floor", batch = "body_work")
    public static void aPartsWorkReachesTheClient(GameTestHelper helper) {
        for (String id : new String[]{"lithic_maw", "spark_gland", "horns_ram"}) {
            var part = PartDataLoader.INSTANCE.renderData("primordia:" + id).orElseThrow();
            var back = GenomeCodecs.PART_JSON.parse(JsonOps.INSTANCE, GenomeCodecs.PART_JSON.encodeStart(JsonOps.INSTANCE, part).getOrThrow()).getOrThrow();
            helper.assertTrue(back.equals(part), id + " comes back as it was sent");
        }
        helper.assertTrue(PartDataLoader.INSTANCE.renderData("primordia:lithic_maw").orElseThrow().work().size() == 2
                && !PartDataLoader.INSTANCE.renderData("primordia:spark_gland").orElseThrow().chores().isEmpty(), "Both lists are read");
        helper.assertTrue(PartDataLoader.INSTANCE.get("primordia:horns_ram_2").orElseThrow().work().equals(java.util.Set.of(BodyWork.Kind.STONE)), "A better tier does the same work");
        helper.succeed();
    }
}
