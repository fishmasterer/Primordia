package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.PlanetMinerals.Mineral;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.travel.SignalPostBlock;
import dev.primordia.neoforge.civ.travel.SignalPosts;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.tribe.AlarmDrumBlock;
import dev.primordia.neoforge.tribe.TribeTools;
import dev.primordia.neoforge.vanilla.VanillaTies;
import dev.primordia.neoforge.voyage.Minerals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Minecraft's own systems reaching into Primordia's (feel audit, finding 4): tags, smelting, redstone, chests. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class VanillaTieGameTests {
    private VanillaTieGameTests() {}

    private static TagKey<Item> itemTag(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    /** Every seam smelts and blasts to its mineral, and both are in the shared c: tags other mods look for. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void seamsSmeltAndShareTags(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (Mineral m : Mineral.values()) {
            var set = Minerals.set(m);
            ItemStack seam = new ItemStack(set.seam().get());
            Item piece = set.piece().get();
            String name = m.name().toLowerCase(java.util.Locale.ROOT);
            for (RecipeType<?> type : java.util.List.of(RecipeType.SMELTING, RecipeType.BLASTING)) {
                @SuppressWarnings("unchecked")
                var found = level.getRecipeManager().getRecipeFor((RecipeType<net.minecraft.world.item.crafting.AbstractCookingRecipe>) type, new SingleRecipeInput(seam), level);
                helper.assertTrue(found.isPresent() && found.get().value().getResultItem(level.registryAccess()).is(piece), name + " seam cooks to " + name + " in " + type);
            }
            helper.assertTrue(new ItemStack(piece).is(itemTag("gems/" + name)) && new ItemStack(piece).is(itemTag("gems")), name + " is in c:gems");
            helper.assertTrue(seam.is(itemTag("ores/" + name)) && seam.is(itemTag("ores")), name + " seam is in c:ores");
            helper.assertTrue(set.seam().get().defaultBlockState().is(TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "ores"))), name + " seam block is in c:ores");
        }
        helper.succeed();
    }

    private static int signal(GameTestHelper helper, BlockPos at) {
        ServerLevel level = helper.getLevel();
        return level.getBlockState(at).getSignal(level, at, Direction.NORTH);
    }

    /** A blow on a drum with no raid on gives a one-second pulse, and the drum goes quiet after it. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void alarmDrumPulsesRedstone(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        helper.getLevel().setBlockAndUpdate(at, TribeTools.ALARM_DRUM.get().defaultBlockState());
        helper.assertTrue(signal(helper, at) == 0, "Quiet at first");
        AlarmDrumBlock.pulse(helper.getLevel(), at);
        helper.assertTrue(signal(helper, at) == 15, "A blow gives a full signal");
        helper.assertTrue(helper.getLevel().getBlockState(at).getSignal(helper.getLevel(), at, Direction.UP) == 0, "But none to the block under it, where it hears Charge");
        helper.startSequence().thenIdle(25).thenExecute(() -> helper.assertTrue(signal(helper, at) == 0, "Quiet again with no raid on")).thenSucceed();
    }

    /** A Signal Post pulses when rung or reached, then stops. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void signalPostPulsesRedstone(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        helper.getLevel().setBlockAndUpdate(at, SignalPosts.SIGNAL_POST.get().defaultBlockState());
        helper.assertTrue(signal(helper, at) == 0, "Quiet at first");
        SignalPostBlock.pulse(helper.getLevel(), at);
        helper.assertTrue(signal(helper, at) == 15, "A pulse at full strength");
        helper.assertTrue(helper.getLevel().hasNeighborSignal(at.east()), "Its neighbours feel it");
        helper.startSequence().thenIdle(35).thenExecute(() -> helper.assertTrue(signal(helper, at) == 0, "Quiet again")).thenSucceed();
    }

    /** What the wandering trader sells is only ever a part already found in chests, never one bought with DNA. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void vanillaSamplesAreFoundParts(GameTestHelper helper) {
        RandomSource r = RandomSource.create(7);
        for (int i = 0; i < 40; i++) {
            String part = VanillaTies.foundPart(r).orElseThrow();
            var def = PartDataLoader.INSTANCE.all().values().stream().filter(d -> d.id().equals(part)).findFirst().orElseThrow();
            helper.assertTrue(def.unlock().type() == UnlockRule.Type.LOOT, part + " is a found part");
        }
        helper.succeed();
    }

    /** A Waymark Rubbing, read, writes a story planet's Waymark relic on itself, and keeps it. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void aRubbingNamesAWaymark(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        try {
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VanillaTies.WAYMARK_RUBBING.get(), 2));
            VanillaTies.WAYMARK_RUBBING.get().use(helper.getLevel(), p, InteractionHand.MAIN_HAND);
            ItemStack read = java.util.stream.IntStream.range(0, p.getInventory().getContainerSize()).mapToObj(p.getInventory()::getItem)
                    .filter(s -> s.is(VanillaTies.WAYMARK_RUBBING.get()) && s.has(DataComponents.CUSTOM_DATA)).findFirst().orElse(ItemStack.EMPTY);
            helper.assertTrue(!read.isEmpty() && read.getCount() == 1, "One rubbing was read");
            String planet = read.get(DataComponents.CUSTOM_DATA).copyTag().getString("Planet");
            helper.assertTrue(!planet.isEmpty(), "It names a planet");
            helper.assertTrue(p.getMainHandItem().getCount() == 1 && !p.getMainHandItem().has(DataComponents.CUSTOM_DATA), "The other is still unread");
            helper.succeed();
        } finally {
            p.getInventory().clearContent();
        }
    }
}
