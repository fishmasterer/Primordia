package dev.primordia.neoforge.test;

import com.mojang.serialization.JsonOps;
import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.work.BodyWork;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.ActiveAbilities;
import dev.primordia.neoforge.form.BareWork;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerHeavy;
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
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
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

    // ---- moves on blocks ------------------------------------------------------------------------------------------------

    private static BlockPos put(GameTestHelper helper, int x, int y, int z, BlockState s) {
        BlockPos at = helper.absolutePos(AT.offset(x, y, z));
        helper.getLevel().setBlock(at, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return at;
    }

    private static boolean is(GameTestHelper helper, int x, int y, int z, Block b) { return helper.getLevel().getBlockState(helper.absolutePos(AT.offset(x, y, z))).is(b); }

    /** Stands two blocks from {@link #AT} to the side and looks at a block on that line. */
    private static void look(GameTestHelper helper, ServerPlayer p, int up) {
        BlockPos at = helper.absolutePos(AT);
        // Whoever worked here before is out of the way, or the move would be aimed at them.
        for (ServerPlayer o : helper.getLevel().getEntitiesOfClass(ServerPlayer.class, new AABB(at).inflate(4))) if (o != p) o.moveTo(o.getX(), o.getY() + 30, o.getZ());
        p.moveTo(at.getX() + 2.2, at.getY(), at.getZ() + 0.5, 90, 0);
        p.setOnGround(true);
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at.above(up).getCenter());
    }

    private static void heavy(GameTestHelper helper, ServerPlayer p, int up) {
        PlayerHeavy.resetForTest(p);
        look(helper, p, up);
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(PlayerHeavy.use(p), "The Heavy move started");
        PlayerHeavy.tick(p, now + HeavyMoves.WINDUP_TICKS);
        PlayerHeavy.resetForTest(p);
    }

    /** The move the HUD names for the Heavy key as this player looks at the block. */
    private static dev.primordia.core.companion.MoveRules.Kind names(GameTestHelper helper, ServerPlayer p) {
        look(helper, p, 1);
        return PlayerHeavy.atBlock(p);
    }

    private static boolean lunge(GameTestHelper helper, ServerPlayer p, int up) {
        ActiveAbilities.resetForTest(p);
        look(helper, p, up);
        helper.assertTrue(ActiveAbilities.use(p, 0), "The Lunge started");
        return ActiveAbilities.isLunging(p);
    }

    /** What lies about, as "item count", and takes it away. */
    private static String lies(GameTestHelper helper) {
        var all = new java.util.TreeMap<String, Integer>();
        for (ItemEntity i : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(5, 12, 5))) {
            all.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i.getItem().getItem()).getPath(), i.getItem().getCount(), Integer::sum);
            i.discard();
        }
        return all.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", "));
    }

    /** An oak of so many logs, with a crown of leaves that grew there, or that a player put up. */
    private static void tree(GameTestHelper helper, int logs, boolean grown) {
        for (int y = 0; y < logs; y++) put(helper, 0, y, 0, Blocks.OAK_LOG.defaultBlockState());
        BlockState leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1).setValue(LeavesBlock.PERSISTENT, !grown);
        put(helper, 0, logs, 0, leaf);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) put(helper, d[0], logs - 1, d[1], leaf);
    }

    private static int logs(GameTestHelper helper) {
        int n = 0;
        for (int y = 0; y < 20; y++) if (is(helper, 0, y, 0, Blocks.OAK_LOG)) n++;
        return n;
    }

    /** Away with what a test left standing above the floor. */
    private static void clear(GameTestHelper helper) {
        for (int y = 0; y < 20; y++) for (int x = -1; x <= 1; x++) for (int z = -3; z <= 3; z++) put(helper, x, y, z, Blocks.AIR.defaultBlockState());
        lies(helper);
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void aLungeFellsATree(GameTestHelper helper) {
        ServerPlayer p = player(helper, "mouth_fangs");
        tree(helper, 4, true);
        float was = p.getFoodData().getExhaustionLevel();
        helper.assertFalse(lunge(helper, p, 0), "The leap ends at the tree");
        helper.assertTrue(logs(helper) == 0, "A small tree is down: " + logs(helper) + " logs stand");
        String got = lies(helper);
        helper.assertTrue(got.equals("oak_log 4"), "Its logs lie there: " + got);
        costs(helper, p.getFoodData().getExhaustionLevel() - was, 4 * (0.005f + BodyWork.EXHAUSTION), "Felling four logs");
        helper.assertTrue(ActiveAbilities.cooldownLeft(p, dev.primordia.core.companion.ActiveAbility.LUNGE) > 40, "The wait is the whole one");

        clear(helper);
        tree(helper, 10, true);
        lunge(helper, p, 1);
        helper.assertTrue(is(helper, 0, 0, 0, Blocks.OAK_LOG) && is(helper, 0, 5, 0, Blocks.OAK_LOG) && logs(helper) == 6, "Four logs from the one that is hit: " + logs(helper) + " are left of ten");
        clear(helper);
        ServerPlayer strong = player(helper, "mouth_fangs_2");
        tree(helper, 10, true);
        lunge(helper, strong, 0);
        helper.assertTrue(logs(helper) == 2, "Eight logs at tier II: " + logs(helper) + " are left of ten");
        clear(helper);
        ServerPlayer stag = player(helper, "mouth_stag_jaws_3");
        tree(helper, 18, true);
        heavy(helper, stag, 0);
        helper.assertTrue(logs(helper) == 2, "Stag jaws fell sixteen with their Heavy move: " + logs(helper) + " are left of eighteen");
        clear(helper);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void whatWasBuiltIsNoTree(GameTestHelper helper) {
        ServerPlayer p = player(helper, "mouth_fangs_3");
        for (int y = 0; y < 5; y++) put(helper, 0, y, 0, Blocks.OAK_LOG.defaultBlockState());
        lunge(helper, p, 0);
        helper.assertTrue(logs(helper) == 4 && is(helper, 0, 1, 0, Blocks.OAK_LOG), "Only the one log of a bare column");
        clear(helper);
        tree(helper, 5, false);
        lunge(helper, p, 0);
        helper.assertTrue(logs(helper) == 4, "Only the one log under leaves a player put there");
        clear(helper);
        tree(helper, 5, true);
        put(helper, 0, 2, 1, Blocks.OAK_PLANKS.defaultBlockState());
        lunge(helper, p, 0);
        helper.assertTrue(logs(helper) == 4, "Only the one log of a house under a tree");
        clear(helper);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void aHeavyBlowCracksOnlyTheSameStone(GameTestHelper helper) {
        int tier = 0;
        for (String part : new String[]{"horns_ram", "arm_breaker_2", "detail_tail_club_3"}) {
            tier++;
            ServerPlayer p = player(helper, part);
            for (int y = 0; y < 3; y++) for (int z = -1; z <= 1; z++) for (int x = -1; x <= 0; x++) put(helper, x, y, z, Blocks.STONE.defaultBlockState());
            put(helper, 0, 0, 0, Blocks.IRON_ORE.defaultBlockState());
            heavy(helper, p, 1);
            int want = tier == 1 ? 3 : 5; // at tier III too: one of the six beside it is ore and one is air
            String got = lies(helper);
            helper.assertTrue(got.equals("cobblestone " + want), part + " cracks " + want + " stones, not [" + got + "]");
            helper.assertTrue(is(helper, 0, 0, 0, Blocks.IRON_ORE) && is(helper, 0, 1, 0, Blocks.AIR), "The ore stays");
            clear(helper);
        }
        ServerPlayer p = player(helper, "horns_ram_3");
        for (int y = 0; y < 3; y++) for (int z = -1; z <= 1; z++) put(helper, 0, y, z, Blocks.STONE.defaultBlockState());
        put(helper, 0, 1, 0, Blocks.IRON_ORE.defaultBlockState());
        put(helper, 0, 2, 0, Blocks.IRON_ORE.defaultBlockState());
        heavy(helper, p, 1);
        String got = lies(helper);
        helper.assertTrue(got.equals("raw_iron 2"), "An ore takes the same ore and no stone: " + got);
        put(helper, 0, 1, 0, Blocks.GOLD_ORE.defaultBlockState());
        heavy(helper, p, 1);
        helper.assertTrue(is(helper, 0, 1, 0, Blocks.GOLD_ORE) && lies(helper).isEmpty(), "Gold is too hard");
        put(helper, 0, 1, 0, Blocks.FURNACE.defaultBlockState());
        heavy(helper, p, 1);
        helper.assertTrue(is(helper, 0, 1, 0, Blocks.FURNACE), "A furnace is no stone to crack");
        put(helper, 0, 1, 0, Blocks.OAK_LOG.defaultBlockState());
        heavy(helper, p, 1);
        helper.assertTrue(is(helper, 0, 1, 0, Blocks.OAK_LOG), "Horns are not for wood");
        clear(helper);

        // Blades come first in a fight, but a body does to stone what its horns can.
        ServerPlayer both = player(helper, "arm_scythe", "horns_ram");
        helper.assertTrue(PlayerHeavy.moveFor(both) == dev.primordia.core.companion.MoveRules.Kind.DOUBLE_SWIPE, "Its usual Heavy move is the blades'");
        helper.assertTrue(names(helper, both) == null, "With no block for it, the HUD names the usual move");
        for (int z = -1; z <= 1; z++) for (int y = 0; y < 3; y++) put(helper, 0, y, z, Blocks.STONE.defaultBlockState());
        helper.assertTrue(names(helper, both) == dev.primordia.core.companion.MoveRules.Kind.CHARGE, "The HUD names the charge that cracks the stone: " + names(helper, both));
        hold(both, Items.WOODEN_PICKAXE);
        helper.assertTrue(names(helper, both) == null, "And not with a tool in hand");
        both.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        heavy(helper, both, 1);
        got = lies(helper);
        helper.assertTrue(got.equals("cobblestone 3"), "The horns crack the stone: " + got);
        clear(helper);
        helper.succeed();
    }

    private static BlockState wheat(int age) { return Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, age); }

    private static int age(GameTestHelper helper, int z) {
        BlockState s = helper.getLevel().getBlockState(helper.absolutePos(AT.offset(0, 0, z)));
        return s.is(Blocks.WHEAT) ? s.getValue(CropBlock.AGE) : -1;
    }

    private static void field(GameTestHelper helper) {
        for (int z = -3; z <= 3; z++) {
            put(helper, 0, -1, z, Blocks.FARMLAND.defaultBlockState());
            put(helper, 0, 0, z, wheat(z == 1 ? 4 : 7));
        }
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void bladesReapARowAndPlantItAgain(GameTestHelper helper) {
        int tier = 0;
        for (String part : new String[]{"arm_scythe", "arm_edge_2", "tail_blade_3"}) {
            int half = ++tier;
            ServerPlayer p = player(helper, part);
            field(helper);
            float was = p.getFoodData().getExhaustionLevel();
            heavy(helper, p, 0);
            for (int z = -3; z <= 3; z++) {
                int want = z == 1 ? 4 : Math.abs(z) <= half ? 0 : 7;
                helper.assertTrue(age(helper, z) == want, part + ": the wheat at " + z + " is of age " + age(helper, z) + ", not " + want);
            }
            costs(helper, p.getFoodData().getExhaustionLevel() - was, 2 * half * (0.005f + BodyWork.EXHAUSTION), "Reaping " + 2 * half);
            String got = lies(helper);
            helper.assertTrue(got.startsWith("wheat " + 2 * half) || got.contains(", wheat " + 2 * half), "One wheat from each: " + got);
            clear(helper);
        }
        ServerPlayer p = player(helper, "arm_scythe");
        field(helper);
        put(helper, 0, 0, 0, wheat(5));
        heavy(helper, p, 0);
        helper.assertTrue(age(helper, 0) == 5 && age(helper, -1) == 7 && lies(helper).isEmpty(), "A blow at a green one takes nothing");
        clear(helper);
        helper.succeed();
    }

    /** With a tool in hand, in Creative or where a claim says no, a move does to blocks what it always did: nothing. */
    @GameTest(template = "floor", batch = "body_work")
    public static void movesWorkOnlyBareAndWhereTheyMay(GameTestHelper helper) {
        ServerPlayer p = player(helper, "mouth_fangs", "horns_ram"), mower = player(helper, "arm_scythe");
        Runnable nothing = () -> {
            tree(helper, 4, true);
            lunge(helper, p, 0);
            helper.assertTrue(logs(helper) == 4, "The tree stands");
            clear(helper);
            for (int y = 0; y < 3; y++) put(helper, 0, y, 0, Blocks.STONE.defaultBlockState());
            heavy(helper, p, 1);
            helper.assertTrue(is(helper, 0, 0, 0, Blocks.STONE) && is(helper, 0, 1, 0, Blocks.STONE) && is(helper, 0, 2, 0, Blocks.STONE), "The stone stands");
            clear(helper);
            field(helper);
            heavy(helper, mower, 0);
            helper.assertTrue(age(helper, 0) == 7, "The wheat stands");
            clear(helper);
        };
        hold(p, Items.WOODEN_PICKAXE);
        hold(mower, Items.WOODEN_HOE);
        nothing.run();
        for (ServerPlayer one : new ServerPlayer[]{p, mower}) one.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Consumer<BlockEvent.BreakEvent> guard = e -> { if (e.getPlayer() == p || e.getPlayer() == mower) e.setCanceled(true); };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, guard);
        try {
            nothing.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(guard);
        }
        for (ServerPlayer one : new ServerPlayer[]{p, mower}) one.setGameMode(GameType.CREATIVE);
        nothing.run();
        helper.succeed();
    }

    // ---- a tall body ----------------------------------------------------------------------------------------------------

    /** A body 2.5 blocks tall, or the small one it began as, with horns. */
    private static ServerPlayer horned(GameTestHelper helper, boolean tall) {
        ServerPlayer p = player(helper);
        Genome g = Presets.ALL.get("starter").apply(p.getUUID());
        g = tall ? GenomeEdits.reshape(g, 2.6, 0.6).withParts(java.util.List.of(new dev.primordia.core.genome.PartPlacement("primordia:leg_fast", 0.5, 90, dev.primordia.core.anim.Vec3.ZERO, 3, true)))
                : g.withParts(java.util.List.of());
        Forms.set(p, Optional.of(GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:horns_ram").orElseThrow())));
        helper.assertTrue(Forms.fit(Forms.genome(p).orElseThrow()).height() >= BodyWork.TALL == tall, "As tall as it should be");
        return p;
    }

    /** Each body digs at a place of its own, and what is above is looked at once the tick is over. */
    @GameTest(template = "floor", batch = "body_work")
    public static void aTallBodyTakesTheBlockAbove(GameTestHelper helper) {
        record Dig(boolean tall, Block first, Block above, boolean goes, boolean tool) {}
        var digs = java.util.List.of(new Dig(true, Blocks.STONE, Blocks.STONE, true, false), new Dig(true, Blocks.IRON_ORE, Blocks.STONE, true, false),
                new Dig(true, Blocks.STONE, Blocks.IRON_ORE, false, false), new Dig(true, Blocks.GOLD_ORE, Blocks.GOLD_ORE, false, false),
                new Dig(true, Blocks.STONE, Blocks.DIRT, false, false), new Dig(true, Blocks.STONE, Blocks.STONE, false, true), new Dig(false, Blocks.STONE, Blocks.STONE, false, false));
        var level = helper.getLevel();
        var after = new java.util.ArrayList<Runnable>();
        for (int i = 0; i < digs.size(); i++) {
            Dig d = digs.get(i);
            ServerPlayer p = horned(helper, d.tall);
            if (d.tool) hold(p, Items.WOODEN_PICKAXE);
            int z = i - 2;
            BlockPos at = put(helper, 0, 0, z, d.first.defaultBlockState());
            put(helper, 0, 1, z, d.above.defaultBlockState());
            put(helper, 0, 2, z, Blocks.STONE.defaultBlockState());
            p.moveTo(at.getX() + 2, at.getY(), at.getZ() + 0.5, 90, 0);
            p.setOnGround(true);
            p.getFoodData().setExhaustion(0);
            float each = level.getBlockState(at).getDestroyProgress(p, level, at);
            p.gameMode.handleBlockBreakAction(at, Action.START_DESTROY_BLOCK, Direction.UP, level.getMaxBuildHeight(), 0);
            for (int t = 0; t < Math.ceil(1 / each); t++) p.gameMode.tick();
            p.gameMode.handleBlockBreakAction(at, Action.STOP_DESTROY_BLOCK, Direction.UP, level.getMaxBuildHeight(), 0);
            helper.assertTrue(level.getBlockState(at).isAir(), d + ": the first is broken");
            float spent = p.getFoodData().getExhaustionLevel();
            after.add(() -> {
                helper.assertTrue(level.getBlockState(at.above()).isAir() == d.goes, d + ": above is " + level.getBlockState(at.above()));
                helper.assertTrue(level.getBlockState(at.above(2)).is(Blocks.STONE), d + ": and never a third");
                if (d.goes) helper.assertTrue(spent >= 0.0249f, d + ": the first costs as before, " + spent);
            });
        }
        helper.runAfterDelay(2, () -> {
            after.forEach(Runnable::run);
            helper.succeed();
        });
    }

    // ---- grazing --------------------------------------------------------------------------------------------------------

    /** Holds the use button on a block for so many ticks, as the game sends it: a click every four. */
    private static void holdUse(GameTestHelper helper, ServerPlayer p, BlockPos at, int from, int ticks, Runnable then) {
        for (int t = 0; t <= ticks; t += 4) {
            boolean last = t + 4 > ticks;
            helper.runAfterDelay(from + t, () -> {
                p.gameMode.useItemOn(p, helper.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                        new net.minecraft.world.phys.BlockHitResult(at.getCenter().add(0, 0.5, 0), Direction.UP, at, false));
                if (last) then.run();
            });
        }
    }

    private static ServerPlayer hungry(GameTestHelper helper, int food, String... parts) {
        ServerPlayer p = player(helper, parts);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); // they come with something in it
        p.getFoodData().setFoodLevel(food);
        p.getFoodData().setSaturation(0);
        return p;
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void aGrazerEatsTheLand(GameTestHelper helper) {
        var level = helper.getLevel();
        Block[] food = {Blocks.GRASS_BLOCK, Blocks.SHORT_GRASS, Blocks.FERN, Blocks.OAK_LEAVES, Blocks.TALL_GRASS};
        int[] left = {food.length};
        for (int i = 0; i < food.length; i++) {
            Block b = food[i];
            ServerPlayer p = hungry(helper, 10, i % 2 == 0 ? "mouth_grazer" : "mouth_horn_beak");
            long dna = dev.primordia.neoforge.data.Evolution.get(p).dna();
            put(helper, 0, -1, i - 2, Blocks.DIRT.defaultBlockState());
            BlockPos at = put(helper, 0, 0, i - 2, b.defaultBlockState());
            if (b == Blocks.TALL_GRASS) put(helper, 0, 1, i - 2, b.defaultBlockState().setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
            holdUse(helper, p, at, 1, 28, () -> helper.assertTrue(level.getBlockState(at).is(b) && p.getFoodData().getFoodLevel() == 10, b + " takes a moment"));
            holdUse(helper, p, at, 33, 0, () -> {
                helper.assertTrue(level.getBlockState(at).is(b == Blocks.GRASS_BLOCK ? Blocks.DIRT : Blocks.AIR) && level.getBlockState(at.above()).isAir(), b + " is eaten: " + level.getBlockState(at));
                helper.assertTrue(p.getFoodData().getFoodLevel() == 11 && Math.abs(p.getFoodData().getSaturationLevel() - 0.1f) < 1e-4, "One point of food and hardly any saturation: " + p.getFoodData().getFoodLevel() + ", " + p.getFoodData().getSaturationLevel());
                helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).dna() == dna, "And no DNA");
                if (--left[0] == 0) {
                    String got = lies(helper);
                    helper.assertTrue(got.isEmpty(), "Nothing drops: " + got);
                    helper.succeed();
                }
            });
        }
    }

    @GameTest(template = "floor", batch = "body_work")
    public static void whoDoesntGraze(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer full = hungry(helper, 20, "mouth_grazer"), other = hungry(helper, 10, "mouth_fangs"), holds = hungry(helper, 10, "mouth_grazer"),
                barred = hungry(helper, 10, "mouth_grazer"), lets = hungry(helper, 10, "mouth_grazer");
        hold(holds, Items.WOODEN_PICKAXE);
        Consumer<BlockEvent.BreakEvent> guard = e -> { if (e.getPlayer() == barred) e.setCanceled(true); };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, guard);
        var all = java.util.List.of(full, other, holds, barred, lets);
        for (int i = 0; i < all.size(); i++) {
            ServerPlayer p = all.get(i);
            BlockPos at = put(helper, 0, 0, i - 2, Blocks.GRASS_BLOCK.defaultBlockState());
            if (p == lets) {
                holdUse(helper, p, at, 1, 20, () -> {});
                holdUse(helper, p, at, 37, 20, () -> {});
            } else holdUse(helper, p, at, 1, 56, () -> {});
        }
        helper.runAfterDelay(60, () -> {
            NeoForge.EVENT_BUS.unregister(guard);
            for (int i = 0; i < all.size(); i++) {
                helper.assertTrue(level.getBlockState(helper.absolutePos(AT.offset(0, 0, i - 2))).is(Blocks.GRASS_BLOCK), "Grass " + i + " is not eaten");
                helper.assertTrue(all.get(i).getFoodData().getFoodLevel() == (i == 0 ? 20 : 10), "And nobody is fed: " + i);
            }
            helper.succeed();
        });
    }
}
