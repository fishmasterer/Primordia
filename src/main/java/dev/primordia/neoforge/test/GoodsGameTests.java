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

    // ---- co-op pack keeping (Feeding Trough, Scent Post, Call Horn) ---------------------------------------

    private static void clear(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
    }

    private static dev.primordia.neoforge.entity.CreatureEntity petOf(GameTestHelper helper, ServerPlayer owner) {
        var c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        c.tame(owner);
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(owner.getUUID()));
        return c;
    }

    /** A hurt pack creature eats from its keeper's trough and heals; a stranger's creature doesn't. */
    @GameTest(template = "floor", batch = "goods")
    public static void feedingTroughFeedsTheKeepersPack(GameTestHelper helper) {
        clear(helper);
        ServerPlayer keeper = player(helper), stranger = player(helper);
        helper.setBlock(AT, Goods.FEEDING_TROUGH.get());
        var trough = (dev.primordia.neoforge.goods.FeedingTroughBlockEntity) helper.getBlockEntity(AT);
        trough.keepers().set(keeper);
        trough.setItem(0, new ItemStack(Items.BREAD, 4));
        trough.setItem(1, new ItemStack(Items.COOKED_BEEF, 4));
        var mine = petOf(helper, keeper);
        var theirs = petOf(helper, stranger);
        mine.setHealth(mine.getMaxHealth() / 2);
        theirs.setHealth(theirs.getMaxHealth() / 2);
        float before = mine.getHealth();
        int ate = trough.feed();
        helper.assertTrue(ate == 1 && mine.getHealth() > before, "The keeper's creature ate and healed (ate " + ate + ")");
        helper.assertTrue(theirs.getHealth() == theirs.getMaxHealth() / 2, "A stranger's creature didn't eat");
        helper.assertTrue(trough.countItem(Items.BREAD) + trough.countItem(Items.COOKED_BEEF) == 7, "One item was eaten");
        helper.assertTrue(!trough.stillValid(stranger), "A stranger can't open it");
        helper.assertTrue(!trough.canTakeItemThroughFace(0, trough.getItem(0), Direction.DOWN)
                && trough.canPlaceItemThroughFace(2, new ItemStack(Items.APPLE), Direction.UP)
                && !trough.canPlaceItemThroughFace(2, new ItemStack(Items.STONE), Direction.UP), "Hoppers add food only, never take");
        helper.succeed();
    }

    /** Strangers inside the radius are told whose ground it is, once a minute; the keeper's side isn't. */
    @GameTest(template = "floor", batch = "goods")
    public static void scentPostWarnsStrangers(GameTestHelper helper) {
        clear(helper);
        ServerPlayer keeper = player(helper), stranger = player(helper);
        keeper.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
        stranger.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 4)));
        helper.setBlock(AT, Goods.SCENT_POST.get());
        var post = (dev.primordia.neoforge.goods.ScentPostBlockEntity) helper.getBlockEntity(AT);
        post.mark(keeper);
        helper.assertTrue(post.check(helper.getLevel()) >= 1, "The stranger is warned (other test players nearby may be too)");
        helper.assertTrue(post.check(helper.getLevel()) == 0, "Not again right away");
        helper.assertTrue(post.friendly(keeper) && !post.friendly(stranger), "Only the keeper's side is at home");
        var state = helper.getBlockState(AT);
        helper.assertTrue(state.getDestroyProgress(stranger, helper.getLevel(), helper.absolutePos(AT)) == 0.0f, "A stranger can't break it");
        helper.succeed();
    }

    /** The horn brings the pack to follow and names the right direction. */
    @GameTest(template = "floor", batch = "goods")
    public static void callHornRalliesThePack(GameTestHelper helper) {
        clear(helper);
        ServerPlayer p = player(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
        var pet = petOf(helper, p);
        pet.setOrder(dev.primordia.core.companion.Order.STAY);
        int n = dev.primordia.neoforge.goods.CallHornItem.call(p);
        helper.assertTrue(n == 1 && pet.order() == dev.primordia.core.companion.Order.FOLLOW, "The pack answers and follows");
        helper.assertTrue(p.hasEffect(MobEffects.GLOWING), "The caller glows so teammates can find them");
        helper.assertTrue(dev.primordia.neoforge.goods.CallHornItem.compass(new net.minecraft.world.phys.Vec3(10, 0, -10)).equals("north-east")
                && dev.primordia.neoforge.goods.CallHornItem.compass(new net.minecraft.world.phys.Vec3(0, 0, 5)).equals("south"), "Compass words");
        helper.succeed();
    }

    // ---- tribal identity (Hide Drum, Species Banner) ------------------------------------------------------

    /** The banner takes its placer's creature colours, and only their side can take it down. */
    @GameTest(template = "floor", batch = "goods")
    public static void speciesBannerFliesTheSpeciesColours(GameTestHelper helper) {
        clear(helper);
        ServerPlayer p = player(helper), stranger = player(helper);
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(body));
        helper.setBlock(AT, Goods.SPECIES_BANNER.get());
        var banner = (dev.primordia.neoforge.goods.SpeciesBannerBlockEntity) helper.getBlockEntity(AT);
        banner.raise(p);
        helper.assertTrue(banner.base() == (body.paint().base() & 0xFFFFFF) && banner.accent() == (body.paint().accent() & 0xFFFFFF),
                "The cloth takes the creature's body and accent colours");
        helper.assertTrue(helper.getBlockState(AT).getDestroyProgress(stranger, helper.getLevel(), helper.absolutePos(AT)) == 0.0f,
                "A stranger can't take it down");
        helper.succeed();
    }

    /** Cohesion step 8: a raised banner keeps the ground and takes over the keeper's own Scent Posts nearby. */
    @GameTest(template = "floor", batch = "goods")
    public static void speciesBannerReplacesScentPosts(GameTestHelper helper) {
        clear(helper);
        ServerPlayer p = player(helper), stranger = player(helper);
        net.minecraft.core.BlockPos postAt = AT.east(3), otherAt = AT.west(3);
        helper.setBlock(postAt, Goods.SCENT_POST.get());
        ((dev.primordia.neoforge.goods.ScentPostBlockEntity) helper.getBlockEntity(postAt)).mark(p);
        helper.setBlock(otherAt, Goods.SCENT_POST.get());
        ((dev.primordia.neoforge.goods.ScentPostBlockEntity) helper.getBlockEntity(otherAt)).mark(stranger);
        helper.setBlock(AT, Goods.SPECIES_BANNER.get());
        var banner = (dev.primordia.neoforge.goods.SpeciesBannerBlockEntity) helper.getBlockEntity(AT);
        banner.raise(p);
        helper.assertTrue(banner.replacePosts(helper.getLevel()) == 1, "Only the keeper's own post comes down");
        helper.assertTrue(!helper.getBlockState(postAt).is(Goods.SCENT_POST.get()) && helper.getBlockState(otherAt).is(Goods.SCENT_POST.get()),
                "The stranger's post stays");
        stranger.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 4)));
        helper.assertTrue(dev.primordia.neoforge.goods.ScentPostBlockEntity.guard(helper.getLevel(), helper.absolutePos(AT), banner.keepers(),
                new java.util.HashMap<>()) >= 1, "The banner warns strangers as the post did");
        helper.succeed();
    }

    /** Cohesion step 8: the Call Horn's rally is the whistle's Call your team, with the horn's wait. */
    @GameTest(template = "floor", batch = "goods")
    public static void whistleCallsTheTeam(GameTestHelper helper) {
        clear(helper);
        ServerPlayer p = player(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
        var pet = petOf(helper, p);
        pet.setOrder(dev.primordia.core.companion.Order.STAY);
        helper.assertTrue(dev.primordia.neoforge.progress.BoneWhistleItem.callTeam(p) && pet.order() == dev.primordia.core.companion.Order.FOLLOW,
                "The pack answers the call");
        helper.assertFalse(dev.primordia.neoforge.progress.BoneWhistleItem.callTeam(p), "The call rests before it can be made again");
        helper.succeed();
    }

    /** Cohesion step 8: the Building Plans pick from a card, as the Town Blueprint does. */
    @GameTest(template = "floor", batch = "goods")
    public static void buildingPlansPickFromTheCard(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        var ids = dev.primordia.neoforge.work.Blueprints.ids();
        helper.assertTrue(!ids.isEmpty(), "Blueprints are loaded");
        String last = ids.get(ids.size() - 1);
        helper.assertFalse(dev.primordia.neoforge.network.PlansPickPayload.pick(p, last), "No plans in hand, nothing set");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.work.Work.BUILDING_PLANS.get()));
        helper.assertTrue(dev.primordia.neoforge.network.PlansPickPayload.pick(p, last)
                && dev.primordia.neoforge.work.BuildingPlansItem.blueprintOf(p.getMainHandItem()).equals(last), "The card's pick is set");
        helper.assertFalse(dev.primordia.neoforge.network.PlansPickPayload.pick(p, "primordia:nope"), "An unknown blueprint is refused");
        helper.succeed();
    }

    /** A rival hears one drum performance a day from each player. */
    @GameTest(template = "floor", batch = "goods")
    public static void hideDrumPerformsOnceADay(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        java.util.UUID rival = java.util.UUID.randomUUID();
        helper.assertTrue(dev.primordia.neoforge.goods.HideDrumItem.perform(p, rival), "The first performance counts");
        helper.assertTrue(!dev.primordia.neoforge.goods.HideDrumItem.perform(p, rival), "A second one the same day doesn't");
        helper.assertTrue(dev.primordia.neoforge.goods.HideDrumItem.perform(p, java.util.UUID.randomUUID()), "Another rival can still hear it");
        helper.succeed();
    }
}
