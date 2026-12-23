package dev.primordia.neoforge.remains;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Keepsakes, Trophy Racks and Keepsake tool tips were removed at Sky's request. This only keeps old saves safe: a
 * Keepsake loads as a bone, a rack item as a stick and a placed rack as air. The two item components stay registered
 * with no effect, because a stack carrying an unknown component fails to load, and a tipped sword would be lost with it.
 */
public final class RetiredKeepsakes {
    private RetiredKeepsakes() {}

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Primordia.MODID);

    /** What an old Keepsake remembered. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CompoundTag>> KEEPSAKE = leftover("keepsake");
    /** What an old tool was tipped with. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CompoundTag>> TIP = leftover("keepsake_tip");

    private static DeferredHolder<DataComponentType<?>, DataComponentType<CompoundTag>> leftover(String id) {
        return COMPONENTS.registerComponentType(id, b -> b.persistent(CompoundTag.CODEC).networkSynchronized(ByteBufCodecs.TRUSTED_COMPOUND_TAG));
    }

    public static void register(IEventBus modBus) {
        ITEMS.addAlias(ours("keepsake"), ResourceLocation.withDefaultNamespace("bone"));
        ITEMS.addAlias(ours("trophy_rack"), ResourceLocation.withDefaultNamespace("stick"));
        BLOCKS.addAlias(ours("trophy_rack"), ResourceLocation.withDefaultNamespace("air"));
        ITEMS.register(modBus);
        BLOCKS.register(modBus);
        COMPONENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            Player p = e.getEntity();
            clean(p.getInventory());
            clean(p.getEnderChestInventory());
        });
    }

    private static ResourceLocation ours(String id) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, id);
    }

    private static void clean(Container c) {
        for (int i = 0; i < c.getContainerSize(); i++) clean(c.getItem(i));
    }

    /** Takes the leftovers off a stack, so old Keepsakes stack as plain bones and tipped tools lose their glint. */
    public static void clean(ItemStack s) {
        s.remove(KEEPSAKE.get());
        if (s.remove(TIP.get()) != null) s.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
    }
}
