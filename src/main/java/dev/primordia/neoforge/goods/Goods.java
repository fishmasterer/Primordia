package dev.primordia.neoforge.goods;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.UUID;

/**
 * Things players make for each other (0.17): the Gift Bundle, the Barter Stump and the Feast Cake. They are how
 * two players, or two players' tribes, deal with each other without fighting: gifts and trades raise the
 * relations meter between them, and a shared feast heals everyone's pack. Kept in its own package with its own
 * registrations; {@code Primordia} calls {@link #register} once.
 */
public final class Goods {
    private Goods() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Primordia.MODID);
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Primordia.MODID);

    /** Who wrapped a Gift Bundle: shown on it and announced when it is opened. */
    public record GiftFrom(UUID id, String name) {
        public static final com.mojang.serialization.Codec<GiftFrom> CODEC =
                com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                        UUIDUtil.CODEC.fieldOf("id").forGetter(GiftFrom::id),
                        com.mojang.serialization.Codec.STRING.fieldOf("name").forGetter(GiftFrom::name)).apply(i, GiftFrom::new));
        public static final StreamCodec<io.netty.buffer.ByteBuf, GiftFrom> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, GiftFrom::id, ByteBufCodecs.STRING_UTF8, GiftFrom::name, GiftFrom::new);
    }

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GiftFrom>> GIFT_FROM =
            COMPONENTS.registerComponentType("gift_from", b -> b.persistent(GiftFrom.CODEC).networkSynchronized(GiftFrom.STREAM_CODEC));

    public static final DeferredItem<GiftBundleItem> GIFT_BUNDLE = ITEMS.registerItem("gift_bundle", GiftBundleItem::new,
            new Item.Properties().stacksTo(1).component(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY));

    public static final DeferredBlock<BarterStumpBlock> BARTER_STUMP = BLOCKS.register("barter_stump",
            () -> new BarterStumpBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f, 1200.0f)
                    .sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<BlockItem> BARTER_STUMP_ITEM = ITEMS.registerSimpleBlockItem("barter_stump", BARTER_STUMP);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BarterStumpBlockEntity>> BARTER_STUMP_ENTITY =
            BLOCK_ENTITIES.register("barter_stump", () -> BlockEntityType.Builder.of(BarterStumpBlockEntity::new, BARTER_STUMP.get()).build(null));

    public static final DeferredBlock<FeastCakeBlock> FEAST_CAKE = BLOCKS.register("feast_cake",
            () -> new FeastCakeBlock(BlockBehaviour.Properties.of().forceSolidOn().strength(0.5f).sound(SoundType.WOOL)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    public static final DeferredItem<BlockItem> FEAST_CAKE_ITEM = ITEMS.registerItem("feast_cake",
            p -> new BlockItem(FEAST_CAKE.get(), p), new Item.Properties().stacksTo(1));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        COMPONENTS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(BARTER_STUMP_ITEM.get());
            else if (e.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) e.accept(FEAST_CAKE_ITEM.get());
            else if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(GIFT_BUNDLE.get());
        });
    }
}
