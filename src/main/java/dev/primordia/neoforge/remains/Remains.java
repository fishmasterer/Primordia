package dev.primordia.neoforge.remains;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Creature loot's registrations: the Keepsake and what it remembers. The Remains entity is in {@link Primordia}. */
public final class Remains {
    private Remains() {}

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Primordia.MODID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<KeepsakeItem.Data>> KEEPSAKE_DATA =
            COMPONENTS.registerComponentType("keepsake", b -> b.persistent(KeepsakeItem.Data.CODEC).networkSynchronized(KeepsakeItem.Data.STREAM));

    public static final DeferredItem<KeepsakeItem> KEEPSAKE = ITEMS.registerItem("keepsake", KeepsakeItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
    }
}
