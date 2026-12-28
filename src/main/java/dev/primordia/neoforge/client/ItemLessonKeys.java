package dev.primordia.neoforge.client;

import java.util.Locale;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.EquipmentSlot;
import dev.primordia.neoforge.weapon.WeaponBooks;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.journal.ItemLessons;
import dev.primordia.neoforge.Primordia;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.Optional;

/**
 * Item to How-to page (feature-discovery plan, step 2): every Primordia item with a page says so in its tooltip, and
 * pressing the journal key over it in any inventory opens the journal on that page, like Create's Ponder key.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ItemLessonKeys {
    private ItemLessonKeys() {}

    static Optional<String> page(ItemStack stack) {
        if (stack.isEmpty()) return Optional.empty();
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!Primordia.MODID.equals(id.getNamespace())) return Optional.empty();
        return ItemLessons.pageFor(id.getPath());
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent e) {
        onWeapons(e);
        if (page(e.getItemStack()).isEmpty()) return;
        e.getToolTip().add(Component.translatable("primordia.ui.journal.item_lesson",
                PlayerFormClient.JOURNAL.getTranslatedKeyMessage()).withStyle(ChatFormatting.DARK_GRAY));
    }

    /** What a sword is worth in a creature's hand, and which books go onto its weapons. */
    private static void onWeapons(ItemTooltipEvent e) {
        if (e.getEntity() == null || ClientForms.self().filter(f -> f.genome != null).isEmpty()) return;
        ItemStack s = e.getItemStack();
        double[] attack = {0};
        s.forEachModifier(EquipmentSlot.MAINHAND, (a, m) -> { if (a.is(Attributes.ATTACK_DAMAGE) && m.operation() == AttributeModifier.Operation.ADD_VALUE) attack[0] += m.amount(); });
        if (attack[0] > 0) {
            double adds = CombatRules.held(attack[0], ClientWeapons.book().wornBy(e.getEntity().getUUID(), Piece.Way.BLOW).isPresent());
            e.getToolTip().add((adds > 0 ? Component.translatable("primordia.ui.held.adds", String.format(Locale.ROOT, "%.1f", adds)) : Component.translatable("primordia.ui.held.made")).withStyle(ChatFormatting.GRAY));
        }
        if (s.is(Items.ENCHANTED_BOOK) && !WeaponBooks.in(s).isEmpty()) e.getToolTip().add(Component.translatable("primordia.ui.held.book").withStyle(ChatFormatting.GRAY));
    }

    @SubscribeEvent
    public static void key(ScreenEvent.KeyPressed.Pre e) {
        if (!(e.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        // Typing in a search box (the creative tab's search, a recipe book): the key is a letter there.
        for (var child : screen.children()) if (child instanceof EditBox box && box.isFocused() && box.isVisible()) return;
        if (!PlayerFormClient.JOURNAL.matches(e.getKeyCode(), e.getScanCode())) return;
        var slot = screen.getSlotUnderMouse();
        if (slot == null) return;
        Optional<String> page = page(slot.getItem());
        if (page.isEmpty()) return;
        JournalScreen.requestLesson(page.get());
        e.setCanceled(true);
    }
}
