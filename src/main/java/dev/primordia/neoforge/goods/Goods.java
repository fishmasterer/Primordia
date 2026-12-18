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
 * Things players make for each other (0.17): the Gift Bundle, the Barter Stump and the Feast Cake, plus
 * co-op pack keeping: the Feeding Trough, the Scent Post and the Call Horn, and tribal identity: the Hide Drum
 * and the Species Banner. They are how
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

    public static final DeferredBlock<FeedingTroughBlock> FEEDING_TROUGH = BLOCKS.register("feeding_trough",
            () -> new FeedingTroughBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f, 1200.0f)
                    .sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<BlockItem> FEEDING_TROUGH_ITEM = ITEMS.registerSimpleBlockItem("feeding_trough", FEEDING_TROUGH);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FeedingTroughBlockEntity>> FEEDING_TROUGH_ENTITY =
            BLOCK_ENTITIES.register("feeding_trough", () -> BlockEntityType.Builder.of(FeedingTroughBlockEntity::new, FEEDING_TROUGH.get()).build(null));

    public static final DeferredBlock<ScentPostBlock> SCENT_POST = BLOCKS.register("scent_post",
            () -> new ScentPostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5f, 1200.0f)
                    .sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<BlockItem> SCENT_POST_ITEM = ITEMS.registerSimpleBlockItem("scent_post", SCENT_POST);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ScentPostBlockEntity>> SCENT_POST_ENTITY =
            BLOCK_ENTITIES.register("scent_post", () -> BlockEntityType.Builder.of(ScentPostBlockEntity::new, SCENT_POST.get()).build(null));

    public static final DeferredItem<CallHornItem> CALL_HORN = ITEMS.registerItem("call_horn", CallHornItem::new,
            new Item.Properties().stacksTo(1));

    public static final DeferredItem<HideDrumItem> HIDE_DRUM = ITEMS.registerItem("hide_drum", HideDrumItem::new,
            new Item.Properties().stacksTo(1));

    /** The other two instruments rival tribes call for (the Hide Drum is the first). */
    public static final DeferredItem<InstrumentItem> REED_FLUTE = ITEMS.registerItem("reed_flute",
            props -> new InstrumentItem(dev.primordia.core.tribe.MusicRules.Instrument.FLUTE, props), new Item.Properties().stacksTo(1));
    public static final DeferredItem<InstrumentItem> TUSK_HORN = ITEMS.registerItem("tusk_horn",
            props -> new InstrumentItem(dev.primordia.core.tribe.MusicRules.Instrument.HORN, props), new Item.Properties().stacksTo(1));

    public static final DeferredBlock<SpeciesBannerBlock> SPECIES_BANNER = BLOCKS.register("species_banner",
            () -> new SpeciesBannerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.0f, 1200.0f)
                    .sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<BlockItem> SPECIES_BANNER_ITEM = ITEMS.registerSimpleBlockItem("species_banner", SPECIES_BANNER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpeciesBannerBlockEntity>> SPECIES_BANNER_ENTITY =
            BLOCK_ENTITIES.register("species_banner", () -> BlockEntityType.Builder.of(SpeciesBannerBlockEntity::new, SPECIES_BANNER.get()).build(null));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        COMPONENTS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                e.accept(BARTER_STUMP_ITEM.get());
                e.accept(FEEDING_TROUGH_ITEM.get());
                e.accept(SCENT_POST_ITEM.get());
                e.accept(SPECIES_BANNER_ITEM.get());
            }
            else if (e.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) e.accept(FEAST_CAKE_ITEM.get());
            else if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                e.accept(GIFT_BUNDLE.get());
                e.accept(HIDE_DRUM.get());
                e.accept(REED_FLUTE.get());
                e.accept(TUSK_HORN.get());
            }
        });
    }
}
