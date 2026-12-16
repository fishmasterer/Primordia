package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.goods.BarterStumpBlockEntity;
import dev.primordia.neoforge.goods.FeastCakeBlock;
import dev.primordia.neoforge.goods.GiftBundleItem;
import dev.primordia.neoforge.goods.Goods;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** In-game checks for the Gift Bundle, Barter Stump and Feast Cake. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class GoodsGameTests {
    private GoodsGameTests() {}

    private static final BlockPos AT = new BlockPos(2, 1, 2);

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    private static ItemStack bundleOf(ItemStack... items) {
        ItemStack b = new ItemStack(Goods.GIFT_BUNDLE.get());
        b.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(items)));
        return b;
    }

    /** A wrapped bundle reaches the other player with the giver's name, raises their meter, and opens into items. */
    @GameTest(template = "floor", batch = "goods")
    public static void giftBundleGoesToAnotherPlayer(GameTestHelper helper) {
        ServerPlayer from = player(helper), to = player(helper);
        from.setItemInHand(InteractionHand.MAIN_HAND, bundleOf(new ItemStack(Items.BREAD, 3), new ItemStack(Items.IRON_INGOT, 2)));
        int before = Relations.get(helper.getLevel().getServer(), Side.player(from.getUUID()), Side.player(to.getUUID())).meter();
        Goods.GIFT_BUNDLE.get().interactLivingEntity(from.getMainHandItem(), from, to, InteractionHand.MAIN_HAND);
        helper.assertTrue(from.getMainHandItem().isEmpty(), "The giver no longer holds the bundle");
        ItemStack got = ItemStack.EMPTY;
        for (ItemStack s : to.getInventory().items) if (s.is(Goods.GIFT_BUNDLE.get())) got = s;
        helper.assertTrue(!got.isEmpty() && GiftBundleItem.count(got) == 5, "The receiver holds the whole bundle");
        var tag = got.get(Goods.GIFT_FROM.get());
        helper.assertTrue(tag != null && tag.id().equals(from.getUUID()), "It is marked with the giver");
        int after = Relations.get(helper.getLevel().getServer(), Side.player(from.getUUID()), Side.player(to.getUUID())).meter();
        helper.assertTrue(after > before, "A gift raises the meter between the two players (" + before + " -> " + after + ")");
        // Opening it.
        to.getInventory().clearContent();
        to.setItemInHand(InteractionHand.MAIN_HAND, got);
        Goods.GIFT_BUNDLE.get().use(helper.getLevel(), to, InteractionHand.MAIN_HAND);
        helper.assertTrue(to.getInventory().countItem(Items.BREAD) == 3 && to.getInventory().countItem(Items.IRON_INGOT) == 2,
                "Opening it puts the contents in the inventory");
        helper.assertTrue(GiftBundleItem.isEmpty(to.getMainHandItem()) && !to.getMainHandItem().has(Goods.GIFT_FROM.get()),
                "The empty bundle can be wrapped again");
        helper.succeed();
    }

    /** Only food leaves a bundle given to a rival or a herd, and only up to the limit. */
    @GameTest(template = "floor", batch = "goods")
    public static void bundleFoodIsTakenUpToALimit(GameTestHelper helper) {
        ItemStack b = bundleOf(new ItemStack(Items.APPLE, 6), new ItemStack(Items.STICK, 2));
        int n = GiftBundleItem.takeFood(b, GiftBundleItem.MAX_RIVAL_FOOD);
        helper.assertTrue(n == GiftBundleItem.MAX_RIVAL_FOOD, "Takes up to the limit, got " + n);
        helper.assertTrue(GiftBundleItem.count(b) == 6 - n + 2, "Leaves the rest, and every non-food item");
        helper.succeed();
    }

    private static BarterStumpBlockEntity stump(GameTestHelper helper, ServerPlayer owner) {
        helper.setBlock(AT, Goods.BARTER_STUMP.get());
        BarterStumpBlockEntity be = (BarterStumpBlockEntity) helper.getBlockEntity(AT);
        be.setOwner(owner);
        return be;
    }

    /** A buyer holding the price gets the lot, the owner gets paid, and the lot refills from stock. */
    @GameTest(template = "floor", batch = "goods")
    public static void barterStumpTrades(GameTestHelper helper) {
        ServerPlayer owner = player(helper), buyer = player(helper);
        BarterStumpBlockEntity be = stump(helper, owner);
        be.setItem(BarterStumpBlockEntity.LOT, new ItemStack(Items.COOKED_BEEF, 4));
        be.setItem(BarterStumpBlockEntity.PRICE, new ItemStack(Items.IRON_INGOT, 1));
        be.setItem(BarterStumpBlockEntity.STOCK, new ItemStack(Items.COOKED_BEEF, 4));
        ItemStack held = new ItemStack(Items.IRON_INGOT, 3);
        helper.assertTrue(be.buy(buyer, new ItemStack(Items.DIRT, 5)) == BarterStumpBlockEntity.Sale.WRONG_ITEM, "The wrong item buys nothing");
        helper.assertTrue(be.buy(buyer, held) == BarterStumpBlockEntity.Sale.DONE, "The price buys the lot");
        helper.assertTrue(held.getCount() == 2 && buyer.getInventory().countItem(Items.COOKED_BEEF) == 4, "Paid one ingot, got four beef");
        helper.assertTrue(be.getItem(BarterStumpBlockEntity.TAKINGS_FIRST).is(Items.IRON_INGOT), "The takings hold the payment");
        helper.assertTrue(be.lot().getCount() == 4 && be.getItem(BarterStumpBlockEntity.STOCK).isEmpty(), "The lot refilled from stock");
        helper.assertTrue(be.buy(buyer, held) == BarterStumpBlockEntity.Sale.DONE, "A second trade works");
        helper.assertTrue(be.buy(buyer, held) == BarterStumpBlockEntity.Sale.NOTHING_FOR_SALE, "Sold out after the stock runs out");
        helper.assertTrue(Relations.get(helper.getLevel().getServer(), Side.player(buyer.getUUID()), Side.player(owner.getUUID())).meter() > 0,
                "Trading raises the meter between buyer and seller");
        helper.succeed();
    }

    /** Strangers can't break it or open it, and hoppers can't reach its slots. */
    @GameTest(template = "floor", batch = "goods")
    public static void barterStumpIsTheOwnersOnly(GameTestHelper helper) {
        ServerPlayer owner = player(helper), stranger = player(helper);
        BarterStumpBlockEntity be = stump(helper, owner);
        var state = helper.getBlockState(AT);
        BlockPos abs = helper.absolutePos(AT);
        helper.assertTrue(state.getDestroyProgress(stranger, helper.getLevel(), abs) == 0.0f, "A stranger can't break it");
        helper.assertTrue(state.getDestroyProgress(owner, helper.getLevel(), abs) > 0.0f, "The owner can");
        helper.assertTrue(!be.stillValid(stranger) && be.isOwner(owner), "Only the owner opens it");
        for (Direction d : Direction.values()) helper.assertTrue(be.getSlotsForFace(d).length == 0, "No slots from " + d);
        helper.succeed();
    }

    /** A slice feeds even a full player, gives Regeneration, and is used up a slice at a time. */
    @GameTest(template = "floor", batch = "goods")
    public static void feastCakeFeedsAndHeals(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        helper.setBlock(AT, Goods.FEAST_CAKE.get());
        BlockPos abs = helper.absolutePos(AT);
        FeastCakeBlock.slice(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), p);
        helper.assertTrue(p.hasEffect(MobEffects.REGENERATION), "A slice gives Regeneration");
        helper.assertTrue(helper.getBlockState(AT).getValue(CakeBlock.BITES) == 1, "One slice gone");
        for (int i = 0; i < CakeBlock.MAX_BITES; i++) FeastCakeBlock.slice(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), p);
        helper.assertBlockPresent(Blocks.AIR, AT);
        helper.succeed();
    }
}
