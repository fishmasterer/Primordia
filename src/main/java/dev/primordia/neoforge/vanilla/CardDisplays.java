package dev.primordia.neoforge.vanilla;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;

/**
 * Species Cards on display and shared (vanilla bridges audit, idea 2, after Supplementaries' statues): a recorded card
 * used on an armour stand goes on it and the stand shows the creature (drawn by {@code client/SpeciesCardDisplays});
 * a card in an item frame shows a small figure; and a card is copied with blank cards, as a written book is. Looks
 * only: no stats, no AI, no orders, and loading a copied design at a Nest still costs DNA and unlocked parts.
 */
public final class CardDisplays {
    private CardDisplays() {}

    private static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Primordia.MODID);
    static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<Copying>> COPYING =
            RECIPES.register("species_card_copying", () -> new SimpleCraftingRecipeSerializer<>(Copying::new));

    public static void registerMod(IEventBus modBus) {
        RECIPES.register(modBus);
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(CardDisplays::onStand);
    }

    /** The design recorded on a card, or null for anything else (a blank card included). */
    @Nullable
    public static Genome design(ItemStack s) {
        return s.is(Primordia.SPECIES_CARD.get()) ? s.get(Primordia.CARD_GENOME.get()) : null;
    }

    /**
     * A recorded card used on an armour stand with nothing on its head goes on its head, so the stand shows the
     * creature. Vanilla's own handling takes it back off (an empty hand at the stand's head) and drops it when the
     * stand is broken.
     */
    private static void onStand(PlayerInteractEvent.EntityInteractSpecific e) {
        if (!(e.getTarget() instanceof ArmorStand stand) || design(e.getItemStack()) == null) return;
        if (!stand.getItemBySlot(EquipmentSlot.HEAD).isEmpty() || stand.isMarker()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        if (e.getLevel().isClientSide) return;
        if (!e.getEntity().mayBuild()) {
            e.setCancellationResult(InteractionResult.FAIL);
            return;
        }
        ItemStack hand = e.getItemStack();
        stand.setItemSlot(EquipmentSlot.HEAD, hand.copyWithCount(1));
        hand.consume(1, e.getEntity());
        stand.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 1, 1);
        e.getEntity().displayClientMessage(Notify.text("vanilla.card_displays.on_stand"), true);
    }

    /** One recorded card and any blank cards make that many copies more, as written books are copied. */
    public static class Copying extends CustomRecipe {
        public Copying(CraftingBookCategory category) {
            super(category);
        }

        @Override
        public boolean matches(CraftingInput in, Level level) {
            return !assemble(in, level.registryAccess()).isEmpty();
        }

        @Override
        public ItemStack assemble(CraftingInput in, HolderLookup.Provider reg) {
            ItemStack card = ItemStack.EMPTY;
            int blanks = 0;
            for (int i = 0; i < in.size(); i++) {
                ItemStack s = in.getItem(i);
                if (s.isEmpty()) continue;
                if (!s.is(Primordia.SPECIES_CARD.get())) return ItemStack.EMPTY;
                if (design(s) == null) blanks++;
                else if (card.isEmpty()) card = s;
                else return ItemStack.EMPTY;
            }
            return card.isEmpty() || blanks == 0 ? ItemStack.EMPTY : card.copyWithCount(blanks + 1);
        }

        @Override
        public boolean canCraftInDimensions(int w, int h) {
            return w * h >= 2;
        }

        @Override
        public RecipeSerializer<?> getSerializer() {
            return COPYING.get();
        }
    }
}
