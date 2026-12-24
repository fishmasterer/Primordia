package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.progress.SpeciesCardItem;
import dev.primordia.neoforge.vanilla.CardDisplays;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Species Cards on display and copied (vanilla bridges audit, idea 2). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class CardDisplayGameTests {

    private static ItemStack recorded() {
        return SpeciesCardItem.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()), "Tester");
    }

    /** A recorded card and two blank ones make three recorded cards; two recorded cards, or a card and paper, make nothing. */
    @GameTest(template = "floor", batch = "card_displays")
    public static void cardsCopyLikeBooks(GameTestHelper helper) {
        var recipe = new CardDisplays.Copying(CraftingBookCategory.MISC);
        var reg = helper.getLevel().registryAccess();
        ItemStack card = recorded(), blank = new ItemStack(Primordia.SPECIES_CARD.get());
        ItemStack out = recipe.assemble(CraftingInput.of(3, 1, List.of(card, blank.copy(), blank.copy())), reg);
        helper.assertTrue(out.getCount() == 3 && CardDisplays.design(out) != null && CardDisplays.design(out).equals(CardDisplays.design(card)),
                "Three copies of the design, got " + out);
        helper.assertTrue(recipe.assemble(CraftingInput.of(2, 1, List.of(card, recorded())), reg).isEmpty(), "Two recorded cards copy nothing");
        helper.assertTrue(recipe.assemble(CraftingInput.of(2, 1, List.of(card, new ItemStack(Items.PAPER))), reg).isEmpty(), "Paper is not a blank card");
        helper.assertTrue(recipe.assemble(CraftingInput.of(1, 1, List.of(card)), reg).isEmpty(), "A card alone copies nothing");
        helper.succeed();
    }

    /** A recorded card used on an armour stand goes on its head; a blank card, or a stand already wearing a hat, takes none. */
    @GameTest(template = "floor", batch = "card_displays")
    public static void cardGoesOnAStand(GameTestHelper helper) {
        var player = TestPlayers.mock(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); // creative keeps what it uses
        var stand = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(2, 2, 2));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Primordia.SPECIES_CARD.get()));
        net.neoforged.neoforge.common.CommonHooks.onInteractEntityAt(player, stand, Vec3.ZERO, InteractionHand.MAIN_HAND);
        helper.assertTrue(stand.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "A blank card stays in the hand");
        ItemStack card = recorded();
        card.setCount(2);
        player.setItemInHand(InteractionHand.MAIN_HAND, card);
        net.neoforged.neoforge.common.CommonHooks.onInteractEntityAt(player, stand, Vec3.ZERO, InteractionHand.MAIN_HAND);
        helper.assertTrue(CardDisplays.design(stand.getItemBySlot(EquipmentSlot.HEAD)) != null, "The recorded card is on the stand");
        helper.assertTrue(stand.getItemBySlot(EquipmentSlot.HEAD).getCount() == 1 && player.getMainHandItem().getCount() == 1, "One card goes on, one stays");
        net.neoforged.neoforge.common.CommonHooks.onInteractEntityAt(player, stand, Vec3.ZERO, InteractionHand.MAIN_HAND);
        helper.assertTrue(player.getMainHandItem().getCount() == 1, "A stand already showing a card takes no second one");
        helper.succeed();
    }
}
