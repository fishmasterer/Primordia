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
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, Primordia.MODID);

    /** The Trophy Rack (step 3): three Keepsakes beside the Totem, a small bonus each for the tribe. */
    public static final net.neoforged.neoforge.registries.DeferredBlock<TrophyRackBlock> TROPHY_RACK = BLOCKS.register("trophy_rack",
            () -> new TrophyRackBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.WOOD).strength(1.5f, 6.0f)
                    .sound(net.minecraft.world.level.block.SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> TROPHY_RACK_ITEM = ITEMS.registerSimpleBlockItem("trophy_rack", TROPHY_RACK);
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<TrophyRackBlockEntity>> TROPHY_RACK_ENTITY =
            BLOCK_ENTITIES.register("trophy_rack", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(TrophyRackBlockEntity::new, TROPHY_RACK.get()).build(null));
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Primordia.MODID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<KeepsakeItem.Data>> KEEPSAKE_DATA =
            COMPONENTS.registerComponentType("keepsake", b -> b.persistent(KeepsakeItem.Data.CODEC).networkSynchronized(KeepsakeItem.Data.STREAM));

    /** The Keepsake a tool or piece of gear is tipped with (step 3). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<KeepsakeTips.Tip>> TIP =
            COMPONENTS.registerComponentType("keepsake_tip", b -> b.persistent(KeepsakeTips.Tip.CODEC).networkSynchronized(KeepsakeTips.Tip.STREAM));

    static final DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(net.minecraft.core.registries.Registries.RECIPE_SERIALIZER, Primordia.MODID);
    public static final DeferredHolder<net.minecraft.world.item.crafting.RecipeSerializer<?>, net.minecraft.world.item.crafting.RecipeSerializer<KeepsakeTips.Recipe>> TIP_RECIPE =
            SERIALIZERS.register("keepsake_tip", () -> KeepsakeTips.SERIALIZER);

    public static final DeferredItem<KeepsakeItem> KEEPSAKE = ITEMS.registerItem("keepsake", KeepsakeItem::new,
            new Item.Properties().stacksTo(dev.primordia.core.remains.Keepsakes.STACK).rarity(Rarity.UNCOMMON));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        COMPONENTS.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(TROPHY_RACK_ITEM.get());
        });
        SERIALIZERS.register(modBus);
        KeepsakeTips.register();
    }
}
