package dev.primordia.neoforge;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.network.OpenEditorPayload;
import dev.primordia.neoforge.network.SaveGenomePayload;
import dev.primordia.neoforge.network.SyncEvolutionPayload;
import dev.primordia.neoforge.progress.BoneWhistleItem;
import dev.primordia.neoforge.progress.FossilBlock;
import dev.primordia.neoforge.progress.GeneticSampleItem;
import dev.primordia.neoforge.progress.PartSampleLootModifier;
import dev.primordia.neoforge.progress.Progression;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.phys.AABB;
import java.util.Comparator;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

@Mod(Primordia.MODID)
public final class Primordia {
    public static final String MODID = "primordia";

    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<CreatureEntity>> CREATURE = ENTITIES.register("creature",
            // MISC, not CREATURE: wild creatures come from Primordia's own spawner (wild.spawn.WildSpawner), so they
            // must not count against, or crowd out, the vanilla cap for cows and sheep.
            () -> EntityType.Builder.of(CreatureEntity::new, MobCategory.MISC).sized(1.0f, 1.0f)
                    .clientTrackingRange(10).build("creature"));

    /** Tide Pool wildlife (see tidepool.MicroSwimmer): only ever around Spawnlings, never saved. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.tidepool.MicroSwimmer>> MICRO_SWIMMER = ENTITIES.register("micro_swimmer",
            () -> EntityType.Builder.<dev.primordia.neoforge.tidepool.MicroSwimmer>of(dev.primordia.neoforge.tidepool.MicroSwimmer::new, MobCategory.MISC)
                    .sized(1.0f, 1.0f).clientTrackingRange(6).build("micro_swimmer"));

    /** A Spitfry's spine (see tidepool.SwimSpine): slow, straight, and stopped by kelp. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.tidepool.SwimSpine>> SWIM_SPINE = ENTITIES.register("swim_spine",
            () -> EntityType.Builder.<dev.primordia.neoforge.tidepool.SwimSpine>of(dev.primordia.neoforge.tidepool.SwimSpine::new, MobCategory.MISC)
                    .sized(0.08f, 0.08f).clientTrackingRange(4).updateInterval(2).build("swim_spine"));

    /** Drift Food for Spawnlings (see tidepool.DriftMorsel). Tiny, so it reads as a crumb at Spawnling size. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.tidepool.DriftMorsel>> DRIFT_MORSEL = ENTITIES.register("drift_morsel",
            () -> EntityType.Builder.<dev.primordia.neoforge.tidepool.DriftMorsel>of(dev.primordia.neoforge.tidepool.DriftMorsel::new, MobCategory.MISC)
                    .sized(0.06f, 0.06f).clientTrackingRange(4).updateInterval(4).build("drift_morsel"));

    /** A lump of food, eggs or ice in the Tide Pool, to be opened (see tidepool.PoolFind). */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.tidepool.PoolFind>> POOL_FIND = ENTITIES.register("pool_find",
            () -> EntityType.Builder.<dev.primordia.neoforge.tidepool.PoolFind>of(dev.primordia.neoforge.tidepool.PoolFind::new, MobCategory.MISC)
                    .sized(0.42f, 0.42f).clientTrackingRange(4).updateInterval(3).build("pool_find"));

    /** A wild creature's body after a hunt: take a part, or feed from it (see remains.RemainsEntity). */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.remains.RemainsEntity>> REMAINS = ENTITIES.register("remains",
            () -> EntityType.Builder.<dev.primordia.neoforge.remains.RemainsEntity>of(dev.primordia.neoforge.remains.RemainsEntity::new, MobCategory.MISC)
                    .sized(1.0f, 0.5f).clientTrackingRange(8).updateInterval(20).build("remains"));

    /** A player's old bones, with what they carried when they died (see remains.OldBones). */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.remains.BonesEntity>> OLD_BONES_ENTITY = ENTITIES.register("old_bones",
            () -> EntityType.Builder.<dev.primordia.neoforge.remains.BonesEntity>of(dev.primordia.neoforge.remains.BonesEntity::new, MobCategory.MISC)
                    .sized(1.5f, 0.7f).fireImmune().clientTrackingRange(8).updateInterval(20).build("old_bones"));

    /** The Spit ability's glob (see form.SpitGlob). Sized and tracked like vanilla llama spit. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.form.SpitGlob>> SPIT = ENTITIES.register("spit",
            () -> EntityType.Builder.<dev.primordia.neoforge.form.SpitGlob>of(dev.primordia.neoforge.form.SpitGlob::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).clientTrackingRange(4).updateInterval(10).build("spit"));

    /** The other two shots, drawn and flown differently but the same rules (core.companion.Shot). */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.form.SpitGlob>> QUILL = ENTITIES.register("quill",
            () -> EntityType.Builder.<dev.primordia.neoforge.form.SpitGlob>of(dev.primordia.neoforge.form.SpitGlob::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).clientTrackingRange(4).updateInterval(10).build("quill"));
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.form.SpitGlob>> ACID = ENTITIES.register("acid",
            () -> EntityType.Builder.<dev.primordia.neoforge.form.SpitGlob>of(dev.primordia.neoforge.form.SpitGlob::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f).clientTrackingRange(4).updateInterval(10).build("acid"));

    /** A Space weapon part's bolt; which one it is, it says itself. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.form.SpitGlob>> BOLT = ENTITIES.register("bolt",
            () -> EntityType.Builder.<dev.primordia.neoforge.form.SpitGlob>of(dev.primordia.neoforge.form.SpitGlob::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).clientTrackingRange(7).updateInterval(2).build("bolt"));

    /** The earth a worn-down giant throws (core.companion.BossPhases). */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.form.EarthClod>> EARTH_CLOD = ENTITIES.register("earth_clod",
            () -> EntityType.Builder.<dev.primordia.neoforge.form.EarthClod>of(dev.primordia.neoforge.form.EarthClod::new, MobCategory.MISC)
                    .sized(0.8f, 0.8f).clientTrackingRange(4).updateInterval(10).build("earth_clod"));

    /** One blaze rod of a player's ring on its way (mobpower.RodRing). */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.mobpower.ThrownRod>> THROWN_ROD = ENTITIES.register("thrown_rod",
            () -> EntityType.Builder.<dev.primordia.neoforge.mobpower.ThrownRod>of(dev.primordia.neoforge.mobpower.ThrownRod::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).noSave().noSummon().fireImmune().clientTrackingRange(4).updateInterval(10).build("thrown_rod"));

    /** The fleece a player shed, standing in their shape (mobpower.Shed). */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.primordia.neoforge.mobpower.Decoy>> DECOY = ENTITIES.register("decoy",
            () -> EntityType.Builder.<dev.primordia.neoforge.mobpower.Decoy>of(dev.primordia.neoforge.mobpower.Decoy::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f).noSave().noSummon().clientTrackingRange(8).build("decoy"));

    public static final DeferredBlock<NestBlock> NEST = BLOCKS.register("nest",
            () -> new NestBlock(BlockBehaviour.Properties.of().strength(0.8f, 1200.0f).sound(SoundType.GRASS).noOcclusion()));
    public static final DeferredItem<BlockItem> NEST_ITEM = ITEMS.registerSimpleBlockItem("nest", NEST);
    /** A nest woven for one night round a Totem (no item: it unravels by day). */
    public static final DeferredBlock<dev.primordia.neoforge.tribe.SleepingNestBlock> SLEEPING_NEST = BLOCKS.register("sleeping_nest",
            () -> new dev.primordia.neoforge.tribe.SleepingNestBlock(BlockBehaviour.Properties.of().strength(0.2f).sound(SoundType.GRASS).noOcclusion().noLootTable()));
    /** What a Snow Ramp and a Vine are made of (no items: they are gone after a while). */
    public static final DeferredBlock<dev.primordia.neoforge.apexmove.MeltingSnowBlock> MELTING_SNOW = BLOCKS.register("melting_snow",
            () -> new dev.primordia.neoforge.apexmove.MeltingSnowBlock(BlockBehaviour.Properties.of().strength(0.3f).sound(SoundType.SNOW).noOcclusion().noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    public static final DeferredBlock<dev.primordia.neoforge.apexmove.ClimbingVineBlock> CLIMBING_VINE = BLOCKS.register("climbing_vine",
            () -> new dev.primordia.neoforge.apexmove.ClimbingVineBlock(BlockBehaviour.Properties.of().strength(0.2f).sound(SoundType.VINE).noOcclusion().noCollission().noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);
    static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);
    /** The Totem's stores: a chest's three rows with the tribe's own screen. */
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<net.minecraft.world.inventory.ChestMenu>> TOTEM_STORES_MENU =
            MENUS.register("totem_stores", () -> new net.minecraft.world.inventory.MenuType<>((id, inv) -> new net.minecraft.world.inventory.ChestMenu(
                    Primordia.TOTEM_STORES_MENU.get(), id, inv, new net.minecraft.world.SimpleContainer(27), 3), net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS));
    /** The Town Chest: three rows that take only what the town can use, and a panel of what that is. */
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<dev.primordia.neoforge.civ.TownChestMenu>> TOWN_CHEST_MENU =
            MENUS.register("town_chest", () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(dev.primordia.neoforge.civ.TownChestMenu::new));
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<dev.primordia.neoforge.civ.war.PartyGoodsMenu>> PARTY_GOODS_MENU =
            MENUS.register("party_goods", () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create((id, inv, buf) -> new dev.primordia.neoforge.civ.war.PartyGoodsMenu(id, inv)));
    /** The Fitter's Bench of a ship's Workshop: a crafting table that knows what is in the hold. */
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<net.minecraft.world.inventory.CraftingMenu>> BENCH_MENU =
            MENUS.register("ship_bench", () -> new net.minecraft.world.inventory.MenuType<>(dev.primordia.neoforge.voyage.BenchMenu::new, net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS));
    /** A ship's hold, from its own block, a locker or outside. */
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<dev.primordia.neoforge.voyage.HoldMenu>> HOLD_MENU =
            MENUS.register("ship_hold", () -> new net.minecraft.world.inventory.MenuType<>(dev.primordia.neoforge.voyage.HoldMenu::new, net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS));
    /** The Nest's Stores tab. */
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<dev.primordia.neoforge.nest.NestStoresMenu>> NEST_STORES_MENU =
            MENUS.register("nest_stores", () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(dev.primordia.neoforge.nest.NestStoresMenu::new));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<dev.primordia.neoforge.entity.NestBlockEntity>> NEST_ENTITY =
            BLOCK_ENTITIES.register("nest", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(dev.primordia.neoforge.entity.NestBlockEntity::new, NEST.get()).build(null));

    static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MODID);
    static final DeferredRegister<com.mojang.serialization.MapCodec<? extends net.neoforged.neoforge.common.loot.IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, MODID);

    /** What a Nest that was picked up keeps. */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<dev.primordia.neoforge.entity.MovedNest>> MOVED_NEST =
            COMPONENTS.registerComponentType("moved_nest", b -> b.persistent(dev.primordia.neoforge.entity.MovedNest.CODEC)
                    .networkSynchronized(dev.primordia.neoforge.entity.MovedNest.STREAM));

    /** Which part a Genetic Sample holds. */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<String>> SAMPLE_PART =
            COMPONENTS.registerComponentType("sample_part", b -> b.persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    public static final DeferredBlock<FossilBlock> FOSSIL = BLOCKS.register("fossil",
            () -> new FossilBlock(BlockBehaviour.Properties.of().mapColor(net.minecraft.world.level.material.MapColor.STONE)
                    .strength(3.0f, 3.0f).requiresCorrectToolForDrops().sound(SoundType.BONE_BLOCK)));
    public static final DeferredItem<BlockItem> FOSSIL_ITEM = ITEMS.registerSimpleBlockItem("fossil", FOSSIL);
    /** A fossil set in netherrack, soul soil or basalt: the same block in Nether stone (Nether integration). */
    public static final DeferredBlock<FossilBlock> NETHER_FOSSIL = BLOCKS.register("nether_fossil",
            () -> new FossilBlock(BlockBehaviour.Properties.of().mapColor(net.minecraft.world.level.material.MapColor.NETHER)
                    .strength(2.0f, 3.0f).requiresCorrectToolForDrops().sound(SoundType.BONE_BLOCK)));
    public static final DeferredItem<BlockItem> NETHER_FOSSIL_ITEM = ITEMS.registerSimpleBlockItem("nether_fossil", NETHER_FOSSIL);

    public static final DeferredItem<GeneticSampleItem> GENETIC_SAMPLE = ITEMS.registerItem("genetic_sample",
            GeneticSampleItem::new, new net.minecraft.world.item.Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON));

    /** Which land's lair a map leads to, by {@code ApexDesigns.Lair} name (progress/LairMaps). */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<String>> LAIR_MAP =
            COMPONENTS.registerComponentType("lair_map", b -> b.persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    /** The design recorded on a Species Card, and who designed it. */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<dev.primordia.core.genome.Genome>> CARD_GENOME =
            COMPONENTS.registerComponentType("card_genome", b -> b.persistent(dev.primordia.neoforge.data.GenomeCodecs.GENOME)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME)));
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<String>> CARD_DESIGNER =
            COMPONENTS.registerComponentType("card_designer", b -> b.persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    public static final DeferredItem<dev.primordia.neoforge.progress.SpeciesCardItem> SPECIES_CARD = ITEMS.registerItem("species_card",
            dev.primordia.neoforge.progress.SpeciesCardItem::new, new net.minecraft.world.item.Item.Properties().stacksTo(16));

    public static final DeferredItem<dev.primordia.neoforge.progress.JournalItem> JOURNAL_ITEM = ITEMS.registerItem("journal",
            dev.primordia.neoforge.progress.JournalItem::new, new net.minecraft.world.item.Item.Properties().stacksTo(1));

    public static final DeferredItem<dev.primordia.neoforge.progress.GoalScentItem> GOAL_SCENT = ITEMS.registerItem("goal_scent",
            dev.primordia.neoforge.progress.GoalScentItem::new, new net.minecraft.world.item.Item.Properties().stacksTo(1));

    public static final DeferredItem<BoneWhistleItem> BONE_WHISTLE = ITEMS.registerItem("bone_whistle",
            BoneWhistleItem::new, new net.minecraft.world.item.Item.Properties().stacksTo(1));
    public static final DeferredItem<dev.primordia.neoforge.vanilla.SeamPickItem> SEAM_PICK = ITEMS.registerItem("seam_pick",
            dev.primordia.neoforge.vanilla.SeamPickItem::new, new net.minecraft.world.item.Item.Properties());

    /** What Drift Food looks like (the morsel entity draws these). Not obtainable as items. */
    public static final DeferredItem<net.minecraft.world.item.Item> DRIFT_PLANT = ITEMS.registerSimpleItem("drift_plant");
    public static final DeferredItem<net.minecraft.world.item.Item> DRIFT_MEAT = ITEMS.registerSimpleItem("drift_meat");

    /** What the Impress wish bubble shows for a wished display (Call, Dance, Flare, Glow). Not obtainable as items. */
    public static final DeferredItem<net.minecraft.world.item.Item> WISH_CALL = ITEMS.registerSimpleItem("wish_call");
    public static final DeferredItem<net.minecraft.world.item.Item> WISH_DANCE = ITEMS.registerSimpleItem("wish_dance");
    public static final DeferredItem<net.minecraft.world.item.Item> WISH_FLARE = ITEMS.registerSimpleItem("wish_flare");
    public static final DeferredItem<net.minecraft.world.item.Item> WISH_GLOW = ITEMS.registerSimpleItem("wish_glow");

    /** The Migration Scent pouch: it leads to a site for a new Nest, like a compass (see {@code Migrations}). */
    public static final DeferredItem<net.minecraft.world.item.Item> MIGRATION_SCENT = ITEMS.registerSimpleItem("migration_scent",
            new net.minecraft.world.item.Item.Properties().stacksTo(1));

    /** What a creature egg will hatch into. */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<dev.primordia.neoforge.breeding.EggData>> EGG_DATA =
            COMPONENTS.registerComponentType("egg", b -> b.persistent(dev.primordia.neoforge.breeding.EggData.CODEC)
                    .networkSynchronized(dev.primordia.neoforge.breeding.EggData.STREAM));
    public static final DeferredBlock<dev.primordia.neoforge.breeding.EggBlock> CREATURE_EGG = BLOCKS.register("creature_egg",
            () -> new dev.primordia.neoforge.breeding.EggBlock(BlockBehaviour.Properties.of().forceSolidOn()
                    .mapColor(net.minecraft.world.level.material.MapColor.SAND).strength(0.5f).sound(SoundType.METAL)
                    .noOcclusion()));
    public static final DeferredItem<dev.primordia.neoforge.breeding.CreatureEggItem> CREATURE_EGG_ITEM = ITEMS.registerItem("creature_egg",
            dev.primordia.neoforge.breeding.CreatureEggItem::new, new net.minecraft.world.item.Item.Properties().stacksTo(1));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<dev.primordia.neoforge.breeding.EggBlockEntity>> EGG_ENTITY =
            BLOCK_ENTITIES.register("creature_egg", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(dev.primordia.neoforge.breeding.EggBlockEntity::new, CREATURE_EGG.get()).build(null));

    /** The tribe's Totem (Tribe stage): 1x1x2, placed uncarved, carved when the tribe is founded. */
    public static final DeferredBlock<dev.primordia.neoforge.tribe.TotemBlock> TOTEM = BLOCKS.register("totem",
            () -> new dev.primordia.neoforge.tribe.TotemBlock(BlockBehaviour.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.WOOD).strength(2.0f, 6.0f).sound(SoundType.WOOD)
                    .noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion()));
    public static final DeferredItem<net.minecraft.world.item.DoubleHighBlockItem> TOTEM_ITEM = ITEMS.register("totem",
            () -> new net.minecraft.world.item.DoubleHighBlockItem(TOTEM.get(), new net.minecraft.world.item.Item.Properties().stacksTo(1)));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<dev.primordia.neoforge.tribe.TotemBlockEntity>> TOTEM_ENTITY =
            BLOCK_ENTITIES.register("totem", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(dev.primordia.neoforge.tribe.TotemBlockEntity::new, TOTEM.get()).build(null));

    /** The Town Hall (Civilization stage entry): placed unfounded on tribe land, founded from its screen. */
    public static final DeferredBlock<dev.primordia.neoforge.civ.TownHallBlock> TOWN_HALL = BLOCKS.register("town_hall",
            () -> new dev.primordia.neoforge.civ.TownHallBlock(BlockBehaviour.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.STONE).strength(3.5f, 6.0f).sound(SoundType.STONE)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion()));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> TOWN_HALL_ITEM = ITEMS.register("town_hall",
            () -> new net.minecraft.world.item.BlockItem(TOWN_HALL.get(), new net.minecraft.world.item.Item.Properties().stacksTo(1)));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<dev.primordia.neoforge.civ.TownHallBlockEntity>> TOWN_HALL_ENTITY =
            BLOCK_ENTITIES.register("town_hall", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(dev.primordia.neoforge.civ.TownHallBlockEntity::new, TOWN_HALL.get()).build(null));

    /** The Town Chest: turns vanilla items into a town's goods, up to the daily intake cap (civilization research 9.4). */
    public static final DeferredBlock<dev.primordia.neoforge.civ.TownChestBlock> TOWN_CHEST = BLOCKS.register("town_chest",
            () -> new dev.primordia.neoforge.civ.TownChestBlock(BlockBehaviour.Properties.of()
                    // Its model is a shaped strongbox, not a full cube, so the blocks beside it keep their faces.
                    .mapColor(net.minecraft.world.level.material.MapColor.WOOD).strength(2.5f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> TOWN_CHEST_ITEM = ITEMS.register("town_chest",
            () -> new net.minecraft.world.item.BlockItem(TOWN_CHEST.get(), new net.minecraft.world.item.Item.Properties()));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<dev.primordia.neoforge.civ.TownChestBlockEntity>> TOWN_CHEST_ENTITY =
            BLOCK_ENTITIES.register("town_chest", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(dev.primordia.neoforge.civ.TownChestBlockEntity::new, TOWN_CHEST.get()).build(null));

    /** A rival tribe's two-block camp Totem. Only camps place it. */
    public static final DeferredBlock<dev.primordia.neoforge.tribe.RivalTotemBlock> RIVAL_TOTEM = BLOCKS.register("rival_totem",
            () -> new dev.primordia.neoforge.tribe.RivalTotemBlock(BlockBehaviour.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.WOOD).strength(4.0f, 1200.0f).sound(SoundType.WOOD)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion()));

    /** The carved stone in the middle of a ring of Meeting Stones. Only the tribes of the sea and the caves place it. */
    public static final DeferredBlock<dev.primordia.neoforge.tribe.MeetingStones.Stone> MEETING_STONE = BLOCKS.register("meeting_stone",
            () -> new dev.primordia.neoforge.tribe.MeetingStones.Stone(BlockBehaviour.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.STONE).strength(-1.0f, 3600000.0f).sound(SoundType.STONE).noLootTable()
                    .lightLevel(s -> 7).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));

    public static final DeferredHolder<com.mojang.serialization.MapCodec<? extends net.neoforged.neoforge.common.loot.IGlobalLootModifier>,
            com.mojang.serialization.MapCodec<PartSampleLootModifier>> PART_SAMPLES =
            LOOT_MODIFIERS.register("part_samples", () -> PartSampleLootModifier.CODEC);

    /** The player's own creature body (empty until they hatch at a Nest). */
    public static final Supplier<AttachmentType<dev.primordia.neoforge.form.PlayerForm>> FORM = ATTACHMENTS.register("form",
            () -> AttachmentType.builder(() -> dev.primordia.neoforge.form.PlayerForm.HUMAN)
                    .serialize(dev.primordia.neoforge.form.PlayerForm.CODEC).copyOnDeath().build());

    /** How dried out a body with no lungs is, and whether a swimmer from before gills was given them. */
    public static final Supplier<AttachmentType<dev.primordia.neoforge.dwell.ElementsData>> ELEMENTS = ATTACHMENTS.register("elements",
            () -> AttachmentType.builder(() -> dev.primordia.neoforge.dwell.ElementsData.FRESH)
                    .serialize(dev.primordia.neoforge.dwell.ElementsData.CODEC).copyOnDeath().build());

    /** Tide Pool progress: growth, food eaten and the water spot a Spawnling lives in. */
    public static final Supplier<AttachmentType<dev.primordia.neoforge.tidepool.SpawnlingData>> TIDE_POOL = ATTACHMENTS.register("tide_pool",
            () -> AttachmentType.builder(() -> dev.primordia.neoforge.tidepool.SpawnlingData.NONE)
                    .serialize(dev.primordia.neoforge.tidepool.SpawnlingData.CODEC).copyOnDeath().build());

    /** The meal a player ate in a ship's Galley. It isn't kept through death. */
    public static final Supplier<AttachmentType<dev.primordia.neoforge.voyage.Galleys.Eaten>> EATEN = ATTACHMENTS.register("eaten",
            () -> AttachmentType.builder(() -> dev.primordia.neoforge.voyage.Galleys.Eaten.NOTHING).serialize(dev.primordia.neoforge.voyage.Galleys.EATEN).build());

    /** What waits in the Nest for a player the ship took ({@code neoforge.moment.LeftThings}). */
    public static final Supplier<AttachmentType<dev.primordia.neoforge.moment.LeftThings>> LEFT_THINGS = ATTACHMENTS.register("left_things",
            () -> AttachmentType.builder(() -> dev.primordia.neoforge.moment.LeftThings.NONE)
                    .serialize(dev.primordia.neoforge.moment.LeftThings.CODEC).copyOnDeath().build());

    /** The chest a player carries with the Dunesting Tyrant's Clamp ({@code neoforge.apexmove.Clamped}). */
    public static final Supplier<AttachmentType<dev.primordia.neoforge.apexmove.Clamped.Chest>> CLAMPED = ATTACHMENTS.register("clamped",
            () -> AttachmentType.builder(() -> dev.primordia.neoforge.apexmove.Clamped.Chest.NONE)
                    .serialize(dev.primordia.neoforge.apexmove.Clamped.CODEC, c -> !c.none()).copyOnDeath().build());

    /** The mob's power a player has ready, and how long they all rest ({@code neoforge.mobpower.MobPowers}). */
    public static final Supplier<AttachmentType<dev.primordia.neoforge.mobpower.MobPowers.Kept>> MOB_POWERS = ATTACHMENTS.register("mob_powers",
            () -> AttachmentType.builder(() -> dev.primordia.neoforge.mobpower.MobPowers.Kept.NONE)
                    .serialize(dev.primordia.neoforge.mobpower.MobPowers.Kept.CODEC, k -> !k.none()).copyOnDeath().build());

    /** Which of a player's moves is on which of their keys ({@code neoforge.moves.PlayerMoves}). */
    public static final Supplier<AttachmentType<dev.primordia.core.companion.MoveKeys>> MOVE_KEYS = ATTACHMENTS.register("move_keys",
            () -> AttachmentType.builder(() -> dev.primordia.core.companion.MoveKeys.NONE)
                    .serialize(dev.primordia.neoforge.moves.PlayerMoves.CODEC, k -> !k.equals(dev.primordia.core.companion.MoveKeys.NONE)).copyOnDeath().build());

    /** What lies in a player's old bones, and where ({@code neoforge.remains.OldBones}). */
    public static final Supplier<AttachmentType<java.util.List<dev.primordia.neoforge.remains.OldBones.Bones>>> OLD_BONES = ATTACHMENTS.register("old_bones",
            () -> AttachmentType.<java.util.List<dev.primordia.neoforge.remains.OldBones.Bones>>builder(() -> java.util.List.of())
                    .serialize(dev.primordia.neoforge.remains.OldBones.CODEC, l -> !l.isEmpty()).copyOnDeath().build());

    /** What a player's party carries (docs/party-goods.md). */
    public static final Supplier<AttachmentType<dev.primordia.neoforge.civ.war.GoodsStore>> PARTY_GOODS = ATTACHMENTS.register("party_goods",
            () -> AttachmentType.builder(() -> new dev.primordia.neoforge.civ.war.GoodsStore())
                    .serialize(dev.primordia.neoforge.civ.war.GoodsStore.CODEC, s -> !s.isEmpty()).copyOnDeath().build());

    /** The player's home Nest (empty if none), as a list so the attachment always has a value. */
    public static final Supplier<AttachmentType<java.util.List<net.minecraft.core.GlobalPos>>> HOME = ATTACHMENTS.register("home",
            () -> AttachmentType.<java.util.List<net.minecraft.core.GlobalPos>>builder(() -> java.util.List.of())
                    .serialize(net.minecraft.core.GlobalPos.CODEC.listOf()).copyOnDeath().build());
    public static final Supplier<AttachmentType<EvolutionData>> EVOLUTION = ATTACHMENTS.register("evolution",
            () -> AttachmentType.builder(EvolutionData::forNewPlayer).serialize(EvolutionData.CODEC).copyOnDeath().build());
    /** The creature journal: species met, befriended and hunted, parts found and DNA by source. */
    public static final Supplier<AttachmentType<dev.primordia.core.journal.Journal>> JOURNAL = ATTACHMENTS.register("journal",
            () -> AttachmentType.builder(() -> dev.primordia.core.journal.Journal.EMPTY)
                    .serialize(dev.primordia.neoforge.data.JournalCodecs.JOURNAL).copyOnDeath().build());

    public Primordia(IEventBus modBus, ModContainer container) {
        ENTITIES.register(modBus);
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        // The Kinship Charm was removed in favour of a handshake (Teams). Charms in old saves turn into the gold nugget they cost.
        ITEMS.addAlias(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MODID, "kinship_charm"),
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("gold_nugget"));
        ITEMS.register(modBus);
        ATTACHMENTS.register(modBus);
        COMPONENTS.register(modBus);
        LOOT_MODIFIERS.register(modBus);
        dev.primordia.neoforge.sound.PrimordiaSounds.register(modBus);
        dev.primordia.neoforge.vanilla.CardDisplays.registerMod(modBus);
        dev.primordia.neoforge.vanilla.VanillaDispensers.registerMod(modBus);
        dev.primordia.neoforge.vanilla.Paleontology.registerMod(modBus);
        dev.primordia.neoforge.vanilla.PackRations.registerMod(modBus);
        dev.primordia.neoforge.form.Shaken.register(modBus);
        dev.primordia.neoforge.voyage.Rested.register(modBus);
        dev.primordia.neoforge.voyage.headquarters.CapitalBlocks.register(modBus);
        Motes.TYPES.register(modBus);
        dev.primordia.neoforge.worldgen.PlanetWorldgen.register(modBus);
        dev.primordia.neoforge.civ.field.FieldGuard.register(modBus);
        dev.primordia.neoforge.arena.ArenaGuard.register();
        dev.primordia.neoforge.entity.Wading.register();
        dev.primordia.neoforge.arena.Arenas.handledBy(land -> new dev.primordia.neoforge.arena.ArenaThings());
        dev.primordia.neoforge.worldgen.PlanetChanges.register(modBus);
        modBus.addListener(Primordia::creativeTab);
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, PrimordiaConfig.SPEC);
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT, PrimordiaClientConfig.SPEC);
        modBus.addListener(Primordia::spawnPlacements);
        dev.primordia.neoforge.util.ServerScoped.register();
        dev.primordia.neoforge.progress.Crowns.register();
        dev.primordia.neoforge.util.Notices.register();
        dev.primordia.neoforge.clock.WorldClock.register();
        dev.primordia.neoforge.test.SaveCorpusWriter.registerIfAsked(); // development only: -PwriteSaveCorpus
        dev.primordia.neoforge.test.PlanetSampler.registerIfAsked(); // development only: -PplanetSamples
        dev.primordia.neoforge.test.FieldSampler.registerIfAsked(); // development only: -PfieldSamples
        dev.primordia.neoforge.test.CityLandSampler.registerIfAsked(); // development only: -PcitySamples
        dev.primordia.neoforge.test.ValleySampler.registerIfAsked(); // development only: -PvalleySamples
        dev.primordia.neoforge.test.PlanetProbe.registerIfAsked(); // development only: -PplanetProbe
        dev.primordia.neoforge.civ.rival.RealmBench.registerIfAsked(); // development only: -PrealmBench
        dev.primordia.neoforge.test.FieldBench.registerIfAsked(); // development only: -PfieldBench
        dev.primordia.neoforge.test.WarBench.registerIfAsked(); // development only: -PwarBench
        dev.primordia.neoforge.test.PartyBench.registerIfAsked(); // development only: -PpartyBench
        dev.primordia.neoforge.phone.SharedWorld.registerIfAsked(); // the world several phones share
        dev.primordia.neoforge.phone.Resting.register();
        dev.primordia.neoforge.phone.FingerLook.register();
        dev.primordia.neoforge.claim.Claims.register();
        Progression.register();
        dev.primordia.neoforge.progress.BodyGrowthEvents.register();
        dev.primordia.neoforge.form.EditorSafety.register();
        dev.primordia.neoforge.team.PlayerProperty.register();
        dev.primordia.neoforge.social.Social.register();
        dev.primordia.neoforge.progress.Prompts.register();
        dev.primordia.neoforge.wild.FirstNeighbours.register();
        dev.primordia.neoforge.voice.Voices.register();
        dev.primordia.neoforge.form.Forms.register();
        dev.primordia.neoforge.form.OffHand.register();
        dev.primordia.neoforge.remains.OldBones.register(modBus);
        dev.primordia.neoforge.death.Deaths.register(modBus);
        dev.primordia.neoforge.dwell.PlayerElements.register();
        dev.primordia.neoforge.entity.Handling.register();
        dev.primordia.neoforge.stage.Stages.register();
        dev.primordia.neoforge.tidepool.TidePool.register();
        dev.primordia.neoforge.moment.Openings.register();
        dev.primordia.neoforge.moment.Watching.register();
        dev.primordia.neoforge.form.ActiveAbilities.register();
        dev.primordia.neoforge.skill.Skills.register();
        dev.primordia.neoforge.weapon.Weapons.register();
        dev.primordia.neoforge.weapon.GiantBones.register(modBus);
        dev.primordia.neoforge.contest.Championships.register();
        dev.primordia.neoforge.contest.ColosseumFights.register();
        dev.primordia.neoforge.form.PlayerHeavy.register();
        dev.primordia.neoforge.apexmove.ApexPowers.register();
        dev.primordia.neoforge.mobpower.MobPowers.register();
        dev.primordia.neoforge.moves.PlayerMoves.register();
        dev.primordia.neoforge.form.Evade.register();
        dev.primordia.neoforge.form.OwnHands.register();
        dev.primordia.neoforge.form.PlayerShots.register();
        dev.primordia.neoforge.entity.Stuns.register();
        dev.primordia.neoforge.entity.BattleBodies.register();
        dev.primordia.neoforge.form.AcidPools.register();
        dev.primordia.neoforge.entity.CompanionRecall.register();
        dev.primordia.neoforge.entity.LostCompanions.register();
        dev.primordia.neoforge.nether.NetherLife.register(modBus);
        dev.primordia.neoforge.form.Stealth.register();
        dev.primordia.neoforge.team.Teams.register();
        dev.primordia.neoforge.faction.Relations.register();
        dev.primordia.neoforge.hud.HudSync.register();
        dev.primordia.neoforge.hud.PartyHud.register();
        dev.primordia.neoforge.hud.DownedAllies.register();
        dev.primordia.neoforge.content.BuiltinContent.register();
        dev.primordia.neoforge.wild.spawn.WildSpawning.register();
        dev.primordia.neoforge.dwell.DwellSearch.register();
        dev.primordia.neoforge.ownership.Ownership.register();
        dev.primordia.neoforge.tribe.Tribes.register();
        dev.primordia.neoforge.tribe.Rivals.register();
        dev.primordia.neoforge.tribe.TribeRoles.register();
        dev.primordia.neoforge.tribe.CrewOrders.register();
        dev.primordia.neoforge.tribe.TownPeople.register();
        dev.primordia.neoforge.tribe.TribeGoals.register();
        dev.primordia.neoforge.progress.StageDeeds.register();
        dev.primordia.neoforge.progress.PlayerStats.register();
        dev.primordia.neoforge.progress.FoundingSteps.register();
        dev.primordia.neoforge.civ.CivHints.register();
        dev.primordia.neoforge.civ.CivLessons.register();
        dev.primordia.neoforge.civ.Towns.register();
        dev.primordia.neoforge.civ.rival.RivalCities.register();
        dev.primordia.neoforge.civ.influence.Influence.register();
        dev.primordia.neoforge.civ.TownGoodsMap.register(modBus);
        dev.primordia.neoforge.civ.TownBuildings.register(modBus);
        dev.primordia.neoforge.civ.ClaimPosts.register(modBus);
        dev.primordia.neoforge.civ.rival.RivalCityWorld.register(modBus);
        dev.primordia.neoforge.civ.rival.CityCrowd.register();
        dev.primordia.neoforge.civ.rival.Atlas.register(modBus);
        dev.primordia.neoforge.civ.vehicle.Vehicles.register(modBus);
        dev.primordia.neoforge.civ.war.GuardPosts.register(modBus);
        dev.primordia.neoforge.civ.war.Sieges.register(modBus);
        dev.primordia.neoforge.civ.war.HeldTowns.register();
        dev.primordia.neoforge.civ.war.TownRaids.register();
        dev.primordia.neoforge.civ.war.WhistleOrders.register();
        dev.primordia.neoforge.civ.war.Armies.register();
        dev.primordia.neoforge.civ.war.Payroll.register();
        dev.primordia.neoforge.civ.hero.Heroes.register();
        dev.primordia.neoforge.progress.WildLooks.register();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> dev.primordia.neoforge.civ.war.OldSquads.convert(e.getServer()));
        dev.primordia.neoforge.civ.war.RivalArmies.register();
        dev.primordia.neoforge.civ.war.Roamers.register();
        dev.primordia.neoforge.civ.war.Hideouts.register();
        dev.primordia.neoforge.civ.war.LordCamps.register();
        dev.primordia.neoforge.entity.PackPlan.register();
        dev.primordia.neoforge.entity.PackStalk.register();
        dev.primordia.neoforge.entity.PackSenses.register();
        dev.primordia.neoforge.civ.travel.SignalPosts.register(modBus);
        dev.primordia.neoforge.vanilla.VanillaTies.register(modBus);
        dev.primordia.neoforge.civ.road.CrewWork.register(modBus);
        dev.primordia.neoforge.civ.Anthems.register(modBus);
        dev.primordia.neoforge.civ.SceneStands.register(modBus);
        dev.primordia.neoforge.civ.Charters.register(modBus);
        dev.primordia.neoforge.civ.Spire.register(modBus);
        dev.primordia.neoforge.civ.rival.WorldKing.registerBlocks(modBus);
        dev.primordia.neoforge.civ.Union.register();
        dev.primordia.neoforge.civ.act.GrandActs.register();
        dev.primordia.neoforge.civ.Skyfall.register(modBus);
        dev.primordia.neoforge.wild.events.WildEventDirector.register(modBus);
        dev.primordia.neoforge.breeding.LandGifts.register();
        dev.primordia.neoforge.voyage.Voyage.register(modBus);
        dev.primordia.neoforge.civ.JobBoards.register(modBus);
        dev.primordia.neoforge.civ.HallDesk.register(modBus);
        dev.primordia.neoforge.civ.Cheer.register(modBus);
        dev.primordia.neoforge.civ.Moods.register();
        dev.primordia.neoforge.civ.TownStores.register(NeoForge.EVENT_BUS);
        dev.primordia.neoforge.civ.travel.Waystations.register(modBus);
        dev.primordia.neoforge.civ.road.RoadBlocks.register(modBus);
        dev.primordia.neoforge.civ.rival.Robbery.register();
        dev.primordia.neoforge.civ.rival.CityGang.register();
        dev.primordia.neoforge.civ.rival.HallCourt.register();
        dev.primordia.neoforge.civ.rival.WellspringWorld.register();
        dev.primordia.neoforge.civ.rival.RivalRoads.register();
        dev.primordia.neoforge.civ.rival.TribeContracts.register(); // after the roads: it follows where their carts are
        dev.primordia.neoforge.civ.vehicle.GiantSongs.register();
        dev.primordia.neoforge.tribe.TribeOffers.register();
        dev.primordia.neoforge.ownership.OwnershipCommands.register();
        dev.primordia.neoforge.sim.GroupSim.register();
        dev.primordia.neoforge.debug.DebugTools.register();
        dev.primordia.neoforge.work.Work.register(modBus);
        dev.primordia.neoforge.tribe.TribeHuts.register(modBus);
        dev.primordia.neoforge.tribe.TribePaint.register(modBus);
        dev.primordia.neoforge.tribe.CampBlocks.register(modBus);
        dev.primordia.neoforge.tribe.Outfits.register(modBus);
        dev.primordia.neoforge.nest.NestFeatures.register(modBus, container);
        dev.primordia.neoforge.wild.HerdNests.register(modBus);
        dev.primordia.neoforge.wild.SeaMeals.register(modBus);
        dev.primordia.neoforge.wild.CaveMeals.register(modBus);
        dev.primordia.neoforge.wild.ReefLife.register(modBus);
        dev.primordia.neoforge.dwell.LowGear.register(modBus);
        dev.primordia.neoforge.tribe.MeetingStones.register();
        dev.primordia.neoforge.dwell.Burrowing.register(modBus);
        dev.primordia.neoforge.worldgen.CaveGardensFeature.register(modBus);
        dev.primordia.neoforge.entity.Nests.register();
        dev.primordia.neoforge.home.HomeFindsSetup.register(modBus);
        dev.primordia.neoforge.start.StartSetup.register(modBus);
        MapMarkers.register(modBus);
        dev.primordia.neoforge.goods.Goods.register(modBus);
        dev.primordia.neoforge.tribe.Pens.register(modBus);
        dev.primordia.neoforge.tribe.TribeTools.register(modBus);
        dev.primordia.neoforge.tribe.KinTools.register();
        dev.primordia.neoforge.tribe.GiantArms.register();
        dev.primordia.neoforge.civ.TownTokens.register();
        dev.primordia.neoforge.remains.RetiredKeepsakes.register(modBus);

        modBus.addListener(Primordia::attributes);
        modBus.addListener(Primordia::payloads);
        NeoForge.EVENT_BUS.addListener(Primordia::reloadListeners);
        NeoForge.EVENT_BUS.addListener(Primordia::commands);
        NeoForge.EVENT_BUS.addListener(Primordia::datapackSync);
        NeoForge.EVENT_BUS.addListener(Primordia::loggedIn);
    }

    /** Sends all data-driven content (slots, abilities, parts, ...) to joining players, and to everyone after /reload. */
    private static void datapackSync(OnDatapackSyncEvent e) {
        var payload = dev.primordia.neoforge.content.ContentPipeline.INSTANCE.syncPayload();
        var tuning = dev.primordia.neoforge.civ.CivTuningFile.payload();
        var moves = dev.primordia.neoforge.form.MoveTuningFile.payload();
        e.getRelevantPlayers().forEach(p -> {
            dev.primordia.neoforge.network.Net.send(p, payload);
            dev.primordia.neoforge.network.Net.send(p, tuning);
            dev.primordia.neoforge.network.Net.send(p, moves);
        });
    }

    private static void loggedIn(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) Evolution.sync(p);
    }

    /** Opens the editor for the player's own body. Returns false if they haven't hatched yet. */
    public static boolean openSelfEditor(ServerPlayer player) {
        if (!dev.primordia.neoforge.stage.Stages.allows(player, dev.primordia.core.stage.StageRules.Feature.LAND_EDITOR)) return false;
        Evolution.sync(player);
        dev.primordia.neoforge.form.Forms.sync(player);
        dev.primordia.neoforge.form.EditorSafety.opened(player);
        dev.primordia.neoforge.network.Net.send(player, new OpenEditorPayload(player.getId(), java.util.Optional.empty(), dev.primordia.neoforge.tribe.Tribes.ledBy(player).isPresent()));
        return true;
    }

    /** Opens the editor for the player's nearest creature within 16 blocks. Returns false if there is none. */
    public static boolean openEditorForNearest(ServerPlayer player) {
        var nearest = player.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(player.blockPosition()).inflate(16),
                        c -> c.isOwnedBy(player) && c.genome().isPresent())
                .stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(player)));
        if (nearest.isEmpty()) return false;
        Evolution.sync(player);
        dev.primordia.neoforge.network.Net.send(player, new OpenEditorPayload(nearest.get().getId()));
        return true;
    }

    /** Puts the Nest, Fossil and one sample of each loot part in the Natural Blocks / Ingredients tabs. */
    private static void creativeTab(net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.NATURAL_BLOCKS) {
            e.accept(NEST_ITEM.get());
            e.accept(TOTEM_ITEM.get());
            e.accept(TOWN_HALL_ITEM.get());
            e.accept(TOWN_CHEST_ITEM.get());
            e.accept(FOSSIL_ITEM.get());
            e.accept(NETHER_FOSSIL_ITEM.get());
        } else if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.INGREDIENTS) {
            e.accept(GENETIC_SAMPLE.get());
        } else if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES) {
            e.accept(BONE_WHISTLE.get());
            e.accept(SEAM_PICK.get());
            e.accept(dev.primordia.neoforge.vanilla.PackRations.MASH.get());
            e.accept(dev.primordia.neoforge.vanilla.PackRations.RATION.get());
            e.accept(dev.primordia.neoforge.vanilla.Paleontology.FOSSIL_BENCH_ITEM.get());
            e.accept(dev.primordia.neoforge.vanilla.Paleontology.LAIR_RUMOUR.get());
            e.accept(JOURNAL_ITEM.get());
            e.accept(GOAL_SCENT.get());
            e.accept(SPECIES_CARD.get());
        }
    }

    /** Spawn rules for spawn eggs and the like; natural wild spawns come from wild.spawn.WildSpawner and the habitat files. */
    private static void spawnPlacements(net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent e) {
        e.register(CREATURE.get(), net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, CreatureEntity::checkSpawnRules,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private static void attributes(EntityAttributeCreationEvent e) {
        e.put(CREATURE.get(), CreatureEntity.createAttributes().build());
        e.put(DECOY.get(), dev.primordia.neoforge.mobpower.Decoy.attributes().build());
        e.put(MICRO_SWIMMER.get(), CreatureEntity.createAttributes().build());
    }

    private static void payloads(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("19");
        r.playToServer(dev.primordia.neoforge.network.EditorClosedPayload.TYPE, dev.primordia.neoforge.network.EditorClosedPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.EditorClosedPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.EditorStatusPayload.TYPE, dev.primordia.neoforge.network.EditorStatusPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.EditingPlayers.status(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.FieldOrderPayload.TYPE, dev.primordia.neoforge.network.FieldOrderPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.FieldOrderPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.FieldMapPayload.TYPE, dev.primordia.neoforge.network.FieldMapPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.fieldMap(msg)));
        r.playToClient(dev.primordia.neoforge.network.FieldSidesPayload.TYPE, dev.primordia.neoforge.network.FieldSidesPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.fieldSides(msg)));
        r.playToClient(dev.primordia.neoforge.network.FieldDefencesPayload.TYPE, dev.primordia.neoforge.network.FieldDefencesPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.fieldDefences(msg)));
        r.playToClient(dev.primordia.neoforge.network.FieldBlowPayload.TYPE, dev.primordia.neoforge.network.FieldBlowPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.fieldBlow(msg)));
        r.playToClient(dev.primordia.neoforge.network.FieldNewsPayload.TYPE, dev.primordia.neoforge.network.FieldNewsPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.fieldNews(msg)));
        r.playToClient(dev.primordia.neoforge.network.FieldFeedPayload.TYPE, dev.primordia.neoforge.network.FieldFeedPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.fieldFeed(msg)));
        r.playToClient(dev.primordia.neoforge.network.PartyHudPayload.TYPE, dev.primordia.neoforge.network.PartyHudPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.partyHud(msg)));
        r.playToServer(dev.primordia.neoforge.network.ShortcutPayload.TYPE, dev.primordia.neoforge.network.ShortcutPayload.STREAM_CODEC, dev.primordia.neoforge.network.ShortcutPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.FieldTallyPayload.TYPE, dev.primordia.neoforge.network.FieldTallyPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.fieldTally(msg)));
        r.playToClient(dev.primordia.neoforge.network.FieldFallPayload.TYPE, dev.primordia.neoforge.network.FieldFallPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(dev.primordia.neoforge.client.ClientPayloadHandlers::fieldFall));
        r.playToClient(dev.primordia.neoforge.network.FieldGroupsPayload.TYPE, dev.primordia.neoforge.network.FieldGroupsPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.fieldGroups(msg)));
        r.playToClient(dev.primordia.neoforge.network.FarHerdsPayload.TYPE, dev.primordia.neoforge.network.FarHerdsPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ClientPayloadHandlers.farHerds(msg)));
        r.playToServer(dev.primordia.neoforge.network.SetStancePayload.TYPE, dev.primordia.neoforge.network.SetStancePayload.STREAM_CODEC,
                dev.primordia.neoforge.network.SetStancePayload::handle);
        r.playToClient(dev.primordia.neoforge.network.StanceSyncPayload.TYPE, dev.primordia.neoforge.network.StanceSyncPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.stance(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.TownChestPanelPayload.TYPE, dev.primordia.neoforge.network.TownChestPanelPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.townChestPanel(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.RecapPayload.TYPE, dev.primordia.neoforge.network.RecapPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RecapCard.show(msg.mark(), msg.detail())));
        r.playToClient(dev.primordia.neoforge.network.DebugOverlayPayload.TYPE, dev.primordia.neoforge.network.DebugOverlayPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DebugOverlay.set(msg.lines())));
        r.playToClient(dev.primordia.neoforge.network.TestMenuPayload.TYPE, dev.primordia.neoforge.network.TestMenuPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.TestMenuScreen.show(msg)));
        r.playToClient(dev.primordia.neoforge.network.LookInfoPayload.TYPE, dev.primordia.neoforge.network.LookInfoPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.LookCard.info(msg)));
        r.playToClient(dev.primordia.neoforge.network.LookNest.Answer.TYPE, dev.primordia.neoforge.network.LookNest.Answer.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.LookCard.nest(msg)));
        r.playToServer(dev.primordia.neoforge.network.LookNest.Ask.TYPE, dev.primordia.neoforge.network.LookNest.Ask.STREAM_CODEC,
                dev.primordia.neoforge.network.LookNest.Ask::handle);
        r.playToServer(dev.primordia.neoforge.network.LookQueryPayload.TYPE, dev.primordia.neoforge.network.LookQueryPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.LookQueryPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.JobWheelPayload.TYPE, dev.primordia.neoforge.network.JobWheelPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.JobWheelScreen.open(msg)));
        r.playToServer(dev.primordia.neoforge.network.WeaponActPayload.TYPE, dev.primordia.neoforge.network.WeaponActPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.WeaponActPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.JobPickPayload.TYPE, dev.primordia.neoforge.network.JobPickPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.JobPickPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.NotifyToastPayload.TYPE, dev.primordia.neoforge.network.NotifyToastPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.toast(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.NotifyNewsPayload.TYPE, dev.primordia.neoforge.network.NotifyNewsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.news(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.SiegeGroundPayload.TYPE, dev.primordia.neoforge.network.SiegeGroundPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.form.Movement.localSiegeGround = msg.on()));
        r.playToClient(dev.primordia.neoforge.network.ShapeSitePayload.TYPE, dev.primordia.neoforge.network.ShapeSitePayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.SculptGhost.site(msg)));
        r.playToClient(dev.primordia.neoforge.network.CityTalkPayload.TYPE, dev.primordia.neoforge.network.CityTalkPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.cityTalk(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.MarketPayload.TYPE, dev.primordia.neoforge.network.MarketPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.MarketScreen.open(msg)));
        r.playToClient(dev.primordia.neoforge.network.TribeTradePayload.TYPE, dev.primordia.neoforge.network.TribeTradePayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.TribeTradeScreen.open(msg)));
        r.playToServer(dev.primordia.neoforge.network.TribeSwapPayload.TYPE, dev.primordia.neoforge.network.TribeSwapPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.TribeSwapPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.BargainPayload.TYPE, dev.primordia.neoforge.network.BargainPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.BargainScreen.open(msg)));
        r.playToClient(dev.primordia.neoforge.network.CityOfferPayload.TYPE, dev.primordia.neoforge.network.CityOfferPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.CityOfferScreen.open(msg)));
        r.playToClient(dev.primordia.neoforge.network.BargainNoPayload.TYPE, dev.primordia.neoforge.network.BargainNoPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.BargainScreen.refused(msg.why())));
        r.playToServer(dev.primordia.neoforge.network.BargainOfferPayload.TYPE, dev.primordia.neoforge.network.BargainOfferPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.BargainOfferPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.MarketTradePayload.TYPE, dev.primordia.neoforge.network.MarketTradePayload.STREAM_CODEC,
                dev.primordia.neoforge.network.MarketTradePayload::handle);
        r.playToServer(dev.primordia.neoforge.network.WarMapPayload.TYPE, dev.primordia.neoforge.network.WarMapPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.WarMapPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.CityTalkActionPayload.TYPE, dev.primordia.neoforge.network.CityTalkActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.CityTalkActionPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.ReadoutPayload.TYPE, dev.primordia.neoforge.network.ReadoutPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.readout(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.InstinctPromptPayload.TYPE, dev.primordia.neoforge.network.InstinctPromptPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.instinctPrompt(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.UseDisplayPayload.TYPE, dev.primordia.neoforge.network.UseDisplayPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.UseDisplayPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.PutMovePayload.TYPE, dev.primordia.neoforge.network.PutMovePayload.STREAM_CODEC, dev.primordia.neoforge.network.PutMovePayload::handle);
        r.playToClient(dev.primordia.neoforge.network.MoveKeysPayload.TYPE, dev.primordia.neoforge.network.MoveKeysPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.Moves.told(msg)));
        r.playToServer(dev.primordia.neoforge.network.MobPowerAskPayload.TYPE, dev.primordia.neoforge.network.MobPowerAskPayload.STREAM_CODEC, dev.primordia.neoforge.network.MobPowerAskPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.MobPowersPayload.TYPE, dev.primordia.neoforge.network.MobPowersPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.MobPowerClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.MobPowerLookPayload.TYPE, dev.primordia.neoforge.network.MobPowerLookPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.MobPowerClient.seen(msg)));
        r.playToServer(dev.primordia.neoforge.network.ApexMoveAskPayload.TYPE, dev.primordia.neoforge.network.ApexMoveAskPayload.STREAM_CODEC, dev.primordia.neoforge.network.ApexMoveAskPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.ApexMovesPayload.TYPE, dev.primordia.neoforge.network.ApexMovesPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ApexMoveClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.ApexMovePosePayload.TYPE, dev.primordia.neoforge.network.ApexMovePosePayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ApexMoveClient.poses(msg)));
        r.playToClient(dev.primordia.neoforge.network.GrantPayload.TYPE, dev.primordia.neoforge.network.GrantPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.GrantMoment.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.ArenaWonPayload.TYPE, dev.primordia.neoforge.network.ArenaWonPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.VictoryMusic.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.FoundingPayload.TYPE, dev.primordia.neoforge.network.FoundingPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.FoundingMoment.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.SquarePayload.TYPE, dev.primordia.neoforge.network.SquarePayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.SquareScene.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.DawnPayPayload.TYPE, dev.primordia.neoforge.network.DawnPayPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DawnPay.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.RingPayload.TYPE, dev.primordia.neoforge.network.RingPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.RingLight.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.LessonPayload.TYPE, dev.primordia.neoforge.network.LessonPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.WayMark.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.CityMomentPayload.TYPE, dev.primordia.neoforge.network.CityMomentPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.CityMoment.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.ActPayload.TYPE, dev.primordia.neoforge.network.ActPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.ActMoment.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.EndingPayload.TYPE, dev.primordia.neoforge.network.EndingPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.EndingMoment.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.FallingStarPayload.TYPE, dev.primordia.neoforge.network.FallingStarPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.FallingStar.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.SpireLightPayload.TYPE, dev.primordia.neoforge.network.SpireLightPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.SpireLight.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.EndingChoicePayload.TYPE, dev.primordia.neoforge.network.EndingChoicePayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.EndingsScreen.told(msg)));
        r.playToServer(dev.primordia.neoforge.network.EndingChoicePayload.Press.TYPE, dev.primordia.neoforge.network.EndingChoicePayload.Press.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof net.minecraft.server.level.ServerPlayer p) dev.primordia.neoforge.civ.EndingChoice.press(p, msg.what()); }));
        r.playToClient(dev.primordia.neoforge.network.GatePayload.TYPE, dev.primordia.neoforge.network.GatePayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.GateScenes.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.RivalShowPayload.TYPE, dev.primordia.neoforge.network.RivalShowPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.RivalScenes.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.VoyageMomentPayload.TYPE, dev.primordia.neoforge.network.VoyageMomentPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.VoyageMoment.told(msg)));
        r.playToServer(dev.primordia.neoforge.network.CityMomentPayload.Watch.TYPE, dev.primordia.neoforge.network.CityMomentPayload.Watch.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof net.minecraft.server.level.ServerPlayer p) dev.primordia.neoforge.civ.rival.CityMoments.watches(p, msg.on()); }));
        r.playToServer(dev.primordia.neoforge.network.UseStyleAbilityPayload.TYPE, dev.primordia.neoforge.network.UseStyleAbilityPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.UseStyleAbilityPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.OpenJournalPayload.TYPE, dev.primordia.neoforge.network.OpenJournalPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.OpenJournalPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.JournalMarkPayload.TYPE, dev.primordia.neoforge.network.JournalMarkPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.JournalMarkPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.TrackSpeciesPayload.TYPE, dev.primordia.neoforge.network.TrackSpeciesPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.TrackSpeciesPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.GatheringPayload.TYPE, dev.primordia.neoforge.network.GatheringPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.GateClient.receive(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.GatheringAnswerPayload.TYPE, dev.primordia.neoforge.network.GatheringAnswerPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.GatheringAnswerPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.LeaveArenaPayload.TYPE, dev.primordia.neoforge.network.LeaveArenaPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.LeaveArenaPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.CrestPayload.TYPE, dev.primordia.neoforge.network.CrestPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.CrestClient.receive(msg)));
        r.playToClient(dev.primordia.neoforge.network.SyncCrownPayload.TYPE, dev.primordia.neoforge.network.SyncCrownPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientJournal.receiveCrown(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.CrownAskPayload.TYPE, dev.primordia.neoforge.network.CrownAskPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.CrownAskPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.SyncHomePayload.TYPE, dev.primordia.neoforge.network.SyncHomePayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientJournal.receiveHome(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.SyncStatsPayload.TYPE, dev.primordia.neoforge.network.SyncStatsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientJournal.receiveStats(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.SyncRulersPayload.TYPE, dev.primordia.neoforge.network.SyncRulersPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientJournal.receiveRulers(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.SyncJournalPayload.TYPE, dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientJournal.receive(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.TeamActionPayload.TYPE, dev.primordia.neoforge.network.TeamActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.TeamActionPayload::handle);
        r.playToServer(SaveGenomePayload.TYPE, SaveGenomePayload.STREAM_CODEC, SaveGenomePayload::handle);
        r.playToServer(dev.primordia.neoforge.network.ShotTriggerPayload.TYPE, dev.primordia.neoforge.network.ShotTriggerPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.ShotTriggerPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.StrainPayload.TYPE, dev.primordia.neoforge.network.StrainPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.strain(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.ShotFeedbackPayload.TYPE, dev.primordia.neoforge.network.ShotFeedbackPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.shotFeedback(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.UseAbilityPayload.TYPE, dev.primordia.neoforge.network.UseAbilityPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.UseAbilityPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.GiveUpPayload.TYPE, dev.primordia.neoforge.network.GiveUpPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.GiveUpPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.TracksPayload.TYPE, dev.primordia.neoforge.network.TracksPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.tracks(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.SkillsPayload.TYPE, dev.primordia.neoforge.network.SkillsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.skills(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.WeaponBookPayload.TYPE, dev.primordia.neoforge.network.WeaponBookPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.weaponBook(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.ColosseumPayload.TYPE, dev.primordia.neoforge.network.ColosseumPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.colosseum(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.RacePayload.TYPE, dev.primordia.neoforge.network.RacePayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.TrialClient.told(msg)));
        r.playToServer(dev.primordia.neoforge.network.ColosseumActionPayload.TYPE, dev.primordia.neoforge.network.ColosseumActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.ColosseumActionPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.ContestPayload.TYPE, dev.primordia.neoforge.network.ContestPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.contest(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.SyncFormPayload.TYPE, dev.primordia.neoforge.network.SyncFormPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.syncForm(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.ElementsPayload.TYPE, dev.primordia.neoforge.network.ElementsPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ElementsClient.receive(msg)));
        r.playToClient(dev.primordia.neoforge.network.GenomeDefPayload.TYPE, dev.primordia.neoforge.network.GenomeDefPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.genomeDef(msg, ctx));
        // Client handlers sit behind lambdas so a dedicated server never loads the client class.
        r.playToClient(dev.primordia.neoforge.network.BattleBodiesPayload.TYPE, dev.primordia.neoforge.network.BattleBodiesPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.battleBodies(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.BlowPayload.TYPE, dev.primordia.neoforge.network.BlowPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.blow(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.CivTuningPayload.TYPE, dev.primordia.neoforge.network.CivTuningPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.civ.CivTuningFile.use(msg.json())));
        r.playToClient(dev.primordia.neoforge.network.MoveTuningPayload.TYPE, dev.primordia.neoforge.network.MoveTuningPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.form.MoveTuningFile.use(msg.json())));
        r.playToClient(dev.primordia.neoforge.network.SyncContentPayload.TYPE, dev.primordia.neoforge.network.SyncContentPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.syncContent(msg, ctx));
        r.playToClient(SyncEvolutionPayload.TYPE, SyncEvolutionPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.syncEvolution(msg, ctx));
        r.playToClient(OpenEditorPayload.TYPE, OpenEditorPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openEditor(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.JobBodyPayload.Open.TYPE, dev.primordia.neoforge.network.JobBodyPayload.Open.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openJobBody(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.TeamInfoPayload.TYPE, dev.primordia.neoforge.network.TeamInfoPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.teamInfo(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.TribeViewPayload.TYPE, dev.primordia.neoforge.network.TribeViewPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.tribeView(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.TribeHudPayload.TYPE, dev.primordia.neoforge.network.TribeHudPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.tribeHud(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.TotemActionPayload.TYPE, dev.primordia.neoforge.network.TotemActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.TotemActionPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.TownCrewsPayload.TYPE, dev.primordia.neoforge.network.TownCrewsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.townCrews(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.SkillPagePayload.TYPE, dev.primordia.neoforge.network.SkillPagePayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.skillPage(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.HeroPayload.TYPE, dev.primordia.neoforge.network.HeroPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.hero(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.HeroPickPayload.TYPE, dev.primordia.neoforge.network.HeroPickPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.heroPick(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.ActRowPayload.TYPE, dev.primordia.neoforge.network.ActRowPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.actRow(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.KinPagePayload.TYPE, dev.primordia.neoforge.network.KinPagePayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.kinPage(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.KinActionPayload.TYPE, dev.primordia.neoforge.network.KinActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.KinActionPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.HeroActionPayload.TYPE, dev.primordia.neoforge.network.HeroActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.HeroActionPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.AfterBattlePayload.TYPE, dev.primordia.neoforge.network.AfterBattlePayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.afterBattle(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.AfterBattleTakePayload.TYPE, dev.primordia.neoforge.network.AfterBattleTakePayload.STREAM_CODEC,
                dev.primordia.neoforge.network.AfterBattleTakePayload::handle);
        r.playToClient(dev.primordia.neoforge.network.PartyPayload.TYPE, dev.primordia.neoforge.network.PartyPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.party(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.PartyActionPayload.TYPE, dev.primordia.neoforge.network.PartyActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.PartyActionPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.PartyGoodsPayload.TYPE, dev.primordia.neoforge.network.PartyGoodsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.partyGoods(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.PartyGoodsActionPayload.TYPE, dev.primordia.neoforge.network.PartyGoodsActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.PartyGoodsActionPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.RecruitsPayload.TYPE, dev.primordia.neoforge.network.RecruitsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.recruits(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.CityTakenPayload.TYPE, dev.primordia.neoforge.network.CityTakenPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.cityTaken(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.CityTakenActionPayload.TYPE, dev.primordia.neoforge.network.CityTakenActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.CityTakenActionPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.RecruitsActionPayload.TYPE, dev.primordia.neoforge.network.RecruitsActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.RecruitsActionPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.TownPeoplePayload.TYPE, dev.primordia.neoforge.network.TownPeoplePayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.townPeople(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.CampScenePayload.TYPE, dev.primordia.neoforge.network.CampScenePayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.campScene(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.TotemTabsPayload.TYPE, dev.primordia.neoforge.network.TotemTabsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.totemTabs(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.RerollInstinctPayload.TYPE, dev.primordia.neoforge.network.RerollInstinctPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.RerollInstinctPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.PlansPickPayload.TYPE, dev.primordia.neoforge.network.PlansPickPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.PlansPickPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.TownBlueprintPickPayload.TYPE, dev.primordia.neoforge.network.TownBlueprintPickPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.TownBlueprintPickPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.WhistleOrderPayload.TYPE, dev.primordia.neoforge.network.WhistleOrderPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.WhistleOrderPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.OpenOffersPayload.TYPE, dev.primordia.neoforge.network.OpenOffersPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openOffers(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.OpenTownsPayload.TYPE, dev.primordia.neoforge.network.OpenTownsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openTowns(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.TownsActionPayload.TYPE, dev.primordia.neoforge.network.TownsActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.TownsActionPayload::handle);
        dev.primordia.neoforge.civ.Planner.payloads(r);
        dev.primordia.neoforge.civ.TownSheets.payloads(r);
        dev.primordia.neoforge.civ.OwnPlans.payloads(r);
        r.playToServer(dev.primordia.neoforge.network.TownHallActionPayload.TYPE, dev.primordia.neoforge.network.TownHallActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.TownHallActionPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.AnthemPayloads.Play.TYPE, dev.primordia.neoforge.network.AnthemPayloads.Play.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.AnthemPlayer.hear(msg)));
        r.playToClient(dev.primordia.neoforge.network.AnthemPayloads.Open.TYPE, dev.primordia.neoforge.network.AnthemPayloads.Open.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.AnthemScreen.open(msg)));
        r.playToServer(dev.primordia.neoforge.network.AnthemPayloads.Write.TYPE, dev.primordia.neoforge.network.AnthemPayloads.Write.STREAM_CODEC,
                dev.primordia.neoforge.network.AnthemPayloads.Write::handle);
        r.playToClient(dev.primordia.neoforge.network.OpenTownHallPayload.TYPE, dev.primordia.neoforge.network.OpenTownHallPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openTownHall(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.OpenAtlasPayload.TYPE, dev.primordia.neoforge.network.OpenAtlasPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openAtlas(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.AtlasPlacePayload.TYPE, dev.primordia.neoforge.network.AtlasPlacePayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.AtlasScreen.place(msg)));
        r.playToClient(dev.primordia.neoforge.network.AtlasNationPayload.TYPE, dev.primordia.neoforge.network.AtlasNationPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.AtlasScreen.nation(msg)));
        r.playToServer(dev.primordia.neoforge.network.AtlasNationPayload.Ask.TYPE, dev.primordia.neoforge.network.AtlasNationPayload.Ask.STREAM_CODEC,
                dev.primordia.neoforge.network.AtlasNationPayload.Ask::handle);
        r.playToClient(dev.primordia.neoforge.network.TownViewPayload.TYPE, dev.primordia.neoforge.network.TownViewPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.TownTabs.view(msg.hall(), msg.page())));
        r.playToClient(dev.primordia.neoforge.network.OpenTotemPayload.TYPE, dev.primordia.neoforge.network.OpenTotemPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openTotem(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.NestActionPayload.TYPE, dev.primordia.neoforge.network.NestActionPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.NestActionPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.GrowPartPayload.TYPE, dev.primordia.neoforge.network.GrowPartPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.GrowPartPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.GrowPartPayload.Offer.TYPE, dev.primordia.neoforge.network.GrowPartPayload.Offer.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.growPart(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.JobBodyPayload.TYPE, dev.primordia.neoforge.network.JobBodyPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.JobBodyPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.WhoRestsPayload.TYPE, dev.primordia.neoforge.network.WhoRestsPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.WhoRestsPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.WhoRestsPayload.Ask.TYPE, dev.primordia.neoforge.network.WhoRestsPayload.Ask.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.whoRests(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.CreatureMovePayload.TYPE, dev.primordia.neoforge.network.CreatureMovePayload.STREAM_CODEC,
                dev.primordia.neoforge.network.CreatureMovePayload::handle);
        r.playToClient(dev.primordia.neoforge.network.OpenCreaturesPayload.TYPE, dev.primordia.neoforge.network.OpenCreaturesPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openCreatures(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.OpenNestsPayload.TYPE, dev.primordia.neoforge.network.OpenNestsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openNests(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.OpenWorkPayload.TYPE, dev.primordia.neoforge.network.OpenWorkPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openWork(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.NestWorkPayload.TYPE, dev.primordia.neoforge.network.NestWorkPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.NestWorkPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.ChooseHomePayload.TYPE, dev.primordia.neoforge.network.ChooseHomePayload.STREAM_CODEC,
                dev.primordia.neoforge.network.ChooseHomePayload::handle);
        r.playToServer(dev.primordia.neoforge.network.NestTravelPayload.TYPE, dev.primordia.neoforge.network.NestTravelPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.NestTravelPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.BodyTalkPayload.TYPE, dev.primordia.neoforge.network.BodyTalkPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.bodyTalk(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.BefriendPayload.TYPE, dev.primordia.neoforge.network.BefriendPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.befriend(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.NameFriendPayload.TYPE, dev.primordia.neoforge.network.NameFriendPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.NameFriendPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.PostcardPayload.TYPE, dev.primordia.neoforge.network.PostcardPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.PostcardPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.CurlUpPayload.TYPE, dev.primordia.neoforge.network.CurlUpPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.curlUp(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.OpenNestPayload.TYPE, dev.primordia.neoforge.network.OpenNestPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openNest(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.HudStatePayload.TYPE, dev.primordia.neoforge.network.HudStatePayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.hudState(msg, ctx));
        r.playToClient(dev.primordia.neoforge.voyage.PlanetCompass.Payload.TYPE, dev.primordia.neoforge.voyage.PlanetCompass.Payload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.CompassHud.set(msg)));
        r.playToClient(dev.primordia.neoforge.voyage.Finds.MarkersPayload.TYPE, dev.primordia.neoforge.voyage.Finds.MarkersPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.FindMarkers.set(msg)));
        r.playToClient(dev.primordia.neoforge.network.DownedAlliesPayload.TYPE, dev.primordia.neoforge.network.DownedAlliesPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.downedAllies(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.RivalMoodsPayload.TYPE, dev.primordia.neoforge.network.RivalMoodsPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.rivalMoods(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.TeammatesPayload.TYPE, dev.primordia.neoforge.network.TeammatesPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.teammates(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.SyncSpawnlingPayload.TYPE, dev.primordia.neoforge.network.SyncSpawnlingPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.syncSpawnling(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.SpawnlingJoyPayload.TYPE, dev.primordia.neoforge.network.SpawnlingJoyPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.spawnlingJoy(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.CallMatePayload.TYPE, dev.primordia.neoforge.network.CallMatePayload.STREAM_CODEC,
                dev.primordia.neoforge.network.CallMatePayload::handle);
        r.playToServer(dev.primordia.neoforge.network.OpenSwimEditorPayload.TYPE, dev.primordia.neoforge.network.OpenSwimEditorPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.OpenSwimEditorPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.HatchChoicePayload.TYPE, dev.primordia.neoforge.network.HatchChoicePayload.STREAM_CODEC,
                dev.primordia.neoforge.network.HatchChoicePayload::handle);
        r.playToServer(dev.primordia.neoforge.network.SkipOpeningPayload.TYPE, dev.primordia.neoforge.network.SkipOpeningPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.SkipOpeningPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.PhoneAwayPayload.TYPE, dev.primordia.neoforge.network.PhoneAwayPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.PhoneAwayPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.PhoneHerePayload.TYPE, dev.primordia.neoforge.network.PhoneHerePayload.STREAM_CODEC,
                dev.primordia.neoforge.network.PhoneHerePayload::handle);
        r.playToServer(dev.primordia.neoforge.network.PushShellPayload.TYPE, dev.primordia.neoforge.network.PushShellPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.PushShellPayload::handle);
        r.playToServer(dev.primordia.neoforge.network.CaughtWallPayload.TYPE, dev.primordia.neoforge.network.CaughtWallPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.CaughtWallPayload::handle);
        r.playToClient(dev.primordia.neoforge.network.SleepPayload.TYPE, dev.primordia.neoforge.network.SleepPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.SleepClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.WatchPayload.TYPE, dev.primordia.neoforge.network.WatchPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.WatchClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.OpeningPayload.TYPE, dev.primordia.neoforge.network.OpeningPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.moment.OpeningClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.OpenHatchChoicePayload.TYPE, dev.primordia.neoforge.network.OpenHatchChoicePayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.openHatchChoice(msg, ctx));
        r.playToServer(dev.primordia.neoforge.form.Wings.Act.TYPE, dev.primordia.neoforge.form.Wings.Act.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof net.minecraft.server.level.ServerPlayer p) dev.primordia.neoforge.form.Wings.act(p, msg.what()); }));
        r.playToClient(dev.primordia.neoforge.form.Wings.Shown.TYPE, dev.primordia.neoforge.form.Wings.Shown.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.WingsClient.told(msg)));
        r.playToServer(dev.primordia.neoforge.form.Lookouts.Held.TYPE, dev.primordia.neoforge.form.Lookouts.Held.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof net.minecraft.server.level.ServerPlayer p) dev.primordia.neoforge.form.Lookouts.hold(p, msg.held()); }));
        r.playToClient(dev.primordia.neoforge.form.Lookouts.Shown.TYPE, dev.primordia.neoforge.form.Lookouts.Shown.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.LookoutClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.vanilla.LoweredCrossbow.Shown.TYPE, dev.primordia.neoforge.vanilla.LoweredCrossbow.Shown.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.vanilla.LoweredCrossbow.told(ctx.player().level(), msg)));
        r.playToServer(dev.primordia.neoforge.network.EvadePayload.TYPE, dev.primordia.neoforge.network.EvadePayload.STREAM_CODEC,
                dev.primordia.neoforge.network.EvadePayload::handle);
        r.playToServer(dev.primordia.neoforge.network.HandsPayloads.Does.TYPE, dev.primordia.neoforge.network.HandsPayloads.Does.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof net.minecraft.server.level.ServerPlayer p) dev.primordia.neoforge.form.OwnHands.handle(p, msg); }));
        r.playToClient(dev.primordia.neoforge.network.HandsPayloads.On.TYPE, dev.primordia.neoforge.network.HandsPayloads.On.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.HandsClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.HandsPayloads.Shown.TYPE, dev.primordia.neoforge.network.HandsPayloads.Shown.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.HandsClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.HandsPayloads.Comes.TYPE, dev.primordia.neoforge.network.HandsPayloads.Comes.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.HandsClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.EvadeStatePayload.TYPE, dev.primordia.neoforge.network.EvadeStatePayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.evadeState(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.PackFightPayload.TYPE, dev.primordia.neoforge.network.PackFightPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.packFight(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.ApexFxPayload.TYPE, dev.primordia.neoforge.network.ApexFxPayload.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ground.ApexFxClient.told(msg)));
        r.playToClient(dev.primordia.neoforge.network.CombatFeedbackPayload.TYPE, dev.primordia.neoforge.network.CombatFeedbackPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.combatFeedback(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.HeavyOnBlockPayload.TYPE, dev.primordia.neoforge.network.HeavyOnBlockPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.heavyOnBlock(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.RhythmCallPayload.TYPE, dev.primordia.neoforge.network.RhythmCallPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.rhythmCall(msg, ctx));
        r.playToClient(dev.primordia.neoforge.network.RhythmEndPayload.TYPE, dev.primordia.neoforge.network.RhythmEndPayload.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.ClientPayloadHandlers.rhythmEnd(msg, ctx));
        r.playToServer(dev.primordia.neoforge.network.RhythmResultPayload.TYPE, dev.primordia.neoforge.network.RhythmResultPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.RhythmResultPayload::handle);
        dev.primordia.neoforge.network.SongPayloads.register(r);
        r.playToServer(dev.primordia.neoforge.network.PlaySetPayload.TYPE, dev.primordia.neoforge.network.PlaySetPayload.STREAM_CODEC,
                dev.primordia.neoforge.network.PlaySetPayload::handle);
    }

    private static void reloadListeners(AddReloadListenerEvent e) {
        e.addListener(dev.primordia.neoforge.content.ContentPipeline.INSTANCE);
        e.addListener(new dev.primordia.neoforge.civ.CivTuningFile());
        e.addListener(new dev.primordia.neoforge.form.MoveTuningFile());
    }

    /** Dev commands for M1: /primordia spawn <preset>, /primordia dna add <n>, /primordia parts. */
    private static int lowTribe(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, dev.primordia.core.dwell.Dwelling home) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var r = dev.primordia.neoforge.tribe.LowTribes.visit(c.getSource().getPlayerOrException(), home);
        if (r == null) {
            c.getSource().sendFailure(Component.literal("There is no room for them near here. They need deep sea or wide caves"));
            return 0;
        }
        dev.primordia.neoforge.tribe.MeetingStones.place(c.getSource().getServer());
        c.getSource().sendSuccess(() -> Component.literal("You are at the gate of the " + r.name()), false);
        return 1;
    }

    private static void commands(RegisterCommandsEvent e) {
        dev.primordia.neoforge.progress.DailyInstincts.registerCommand(e);
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("spawn").then(Commands.argument("preset", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Presets.ALL.keySet(), b))
                        .executes(c -> {
                            ServerPlayer player = c.getSource().getPlayerOrException();
                            var preset = Presets.ALL.get(StringArgumentType.getString(c, "preset"));
                            if (preset == null) {
                                c.getSource().sendFailure(Component.literal("Unknown preset"));
                                return 0;
                            }
                            CreatureEntity creature = CREATURE.get().create(player.serverLevel());
                            if (creature == null) return 0;
                            creature.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
                            creature.tame(player);
                            creature.setGenome(preset.apply(player.getUUID()));
                            player.serverLevel().addFreshEntity(creature);
                            return 1;
                        })))
                .then(Commands.literal("dna").executes(c -> {
                            ServerPlayer player = c.getSource().getPlayerOrException();
                            EvolutionData d = Evolution.get(player);
                            c.getSource().sendSuccess(() -> Component.literal("DNA: " + d.dna() + ", parts unlocked: "
                                    + d.unlockedParts().size() + ", biomes found: " + d.visitedBiomes().size()), false);
                            return 1;
                        })
                        .then(Commands.literal("add")
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1)).executes(c -> {
                            ServerPlayer player = c.getSource().getPlayerOrException();
                            EvolutionData d = Evolution.get(player);
                            Evolution.set(player, d.withDna(dev.primordia.core.progress.DnaBalance.add(d.dna(), IntegerArgumentType.getInteger(c, "amount"))));
                            c.getSource().sendSuccess(() -> Component.literal("DNA: " + Evolution.get(player).dna()), false);
                            return 1;
                        }))))
                .then(Commands.literal("unlock")
                        .then(Commands.literal("all").executes(c -> {
                            ServerPlayer player = c.getSource().getPlayerOrException();
                            EvolutionData d = Evolution.get(player);
                            for (String id : PartDataLoader.INSTANCE.all().keySet()) d = d.unlock(id);
                            Evolution.set(player, d);
                            c.getSource().sendSuccess(() -> Component.literal("Unlocked all " + PartDataLoader.INSTANCE.all().size() + " parts"), false);
                            return 1;
                        }))
                        .then(Commands.argument("part", StringArgumentType.greedyString())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(PartDataLoader.INSTANCE.all().keySet(), b))
                                .executes(c -> {
                                    ServerPlayer player = c.getSource().getPlayerOrException();
                                    String id = StringArgumentType.getString(c, "part");
                                    if (PartDataLoader.INSTANCE.get(id).isEmpty()) {
                                        c.getSource().sendFailure(Component.literal("Unknown part " + id));
                                        return 0;
                                    }
                                    Evolution.set(player, Evolution.get(player).unlock(id));
                                    c.getSource().sendSuccess(() -> Component.literal("Unlocked " + id), false);
                                    return 1;
                                })))
                .then(Commands.literal("edit").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    if (!openSelfEditor(player)) {
                        c.getSource().sendFailure(Component.literal("Hatch at a Nest first (or /primordia hatch)"));
                        return 0;
                    }
                    return 1;
                }))
                .then(Commands.literal("hatch").executes(c -> {
                    NestBlock.hatch(c.getSource().getPlayerOrException());
                    return 1;
                }))
                // Debug: /primordia skip <tide_pool|creature|tribe|civilization> sets the stage up ready to play;
                // /primordia skip ready_tribe only readies founding and hands over a Totem and Nest.
                .then(Commands.literal("skip")
                        .then(Commands.literal("ready_tribe").executes(c ->
                                dev.primordia.neoforge.stage.SkipToTribe.run(c.getSource().getPlayerOrException())))
                        .then(Commands.argument("stage", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(dev.primordia.neoforge.stage.StageSkip.TARGETS, b))
                                .executes(c -> dev.primordia.neoforge.stage.StageSkip.run(c.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(c, "stage")))))
                // Test shortcut: every rival tribe settles now (a datapack may hold the later ones back by tribe size).
                .then(Commands.literal("rivals").then(Commands.literal("appear").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    var led = dev.primordia.neoforge.tribe.Tribes.ledBy(player);
                    if (led.isEmpty()) {
                        c.getSource().sendFailure(Component.literal("You lead no tribe"));
                        return 0;
                    }
                    int n = dev.primordia.neoforge.tribe.Rivals.appearAll(player.server, led.get()).size();
                    c.getSource().sendSuccess(() -> Component.literal(n + " rival tribes have settled"), false);
                    return n;
                })))
                // Test shortcuts: a free tribe's camp just ahead of you, and where the world's free tribes are.
                .then(Commands.literal("early").then(Commands.literal("tribe").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    var ahead = player.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot()).scale(40));
                    var r = dev.primordia.neoforge.tribe.EarlyPeoples.forTests(player.serverLevel(), net.minecraft.core.BlockPos.containing(ahead), 5);
                    c.getSource().sendSuccess(() -> Component.literal("The " + r.name() + " settle about 40 blocks ahead. Give them a few seconds to build"), false);
                    return 1;
                })).then(Commands.literal("cart").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    var from = dev.primordia.neoforge.civ.rival.EarlyCities.forTestsCart(player.serverLevel(), player.blockPosition());
                    c.getSource().sendSuccess(() -> Component.literal("A cart from " + from.name() + " is rolling past you, eastward"), false);
                    return 1;
                })).then(Commands.literal("hunters").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    var server = c.getSource().getServer();
                    for (var v : dev.primordia.neoforge.civ.rival.EarlyCities.all(server))
                        if (dev.primordia.neoforge.civ.rival.RivalRoads.huntersFor(server, v.id(), player)) return 1;
                    for (var r : dev.primordia.neoforge.tribe.RivalSavedData.get(server).free()) {
                        var at = new net.minecraft.world.phys.Vec3(r.camp().x(), r.camp().y(), r.camp().z());
                        if (r.placed() && player.position().distanceTo(at) <= 48 && dev.primordia.neoforge.tribe.EarlyHunters.come(player.serverLevel(), r, at, player)) return 1;
                    }
                    c.getSource().sendFailure(Component.literal("No cart or free camp near you"));
                    return 0;
                })).then(Commands.literal("sea_tribe").executes(c -> lowTribe(c, dev.primordia.core.dwell.Dwelling.WATER)))
                .then(Commands.literal("own_sea_tribe").executes(c -> {
                    String no = dev.primordia.neoforge.tribe.SeaCamp.foundFor(c.getSource().getPlayerOrException());
                    if (!no.isEmpty()) {
                        c.getSource().sendFailure(Component.literal(no));
                        return 0;
                    }
                    c.getSource().sendSuccess(() -> Component.literal("Your tribe stands on the sea floor"), false);
                    return 1;
                }))
                .then(Commands.literal("cave_tribe").executes(c -> lowTribe(c, dev.primordia.core.dwell.Dwelling.UNDERGROUND)))
                .then(Commands.literal("stones").executes(c -> {
                    var at = dev.primordia.neoforge.tribe.MeetingStones.visit(c.getSource().getPlayerOrException());
                    if (at.isEmpty()) {
                        c.getSource().sendFailure(Component.literal("No tribe of the sea or the caves has Meeting Stones in this world. Make one first with early sea_tribe or early cave_tribe"));
                        return 0;
                    }
                    c.getSource().sendSuccess(() -> Component.literal("You are at the Meeting Stones of the " + at.get().name()), false);
                    return 1;
                }))
                .then(Commands.literal("village").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    var ahead = player.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot()).scale(90));
                    var v = dev.primordia.neoforge.civ.rival.EarlyCities.forTests(player.serverLevel(), net.minecraft.core.BlockPos.containing(ahead));
                    c.getSource().sendSuccess(() -> Component.literal(v.get(0).name() + " is about 90 blocks ahead and " + v.get(1).name() + " at "
                            + dev.primordia.core.text.Coords.of(v.get(1).x(), 0, v.get(1).z()) + ". Each is built once its ground has loaded"), false);
                    return 1;
                })).then(Commands.literal("citytribe").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    String dim = player.level().dimension().location().toString();
                    var city = dev.primordia.neoforge.civ.rival.RivalCityData.get(player.server).all().stream().filter(x -> x.dim().equals(dim))
                            .min(java.util.Comparator.comparingDouble(x -> x.distanceTo(player.getBlockX(), player.getBlockZ())));
                    if (city.isEmpty()) {
                        c.getSource().sendFailure(Component.literal("There is no rival city in this world"));
                        return 0;
                    }
                    var ahead = player.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot()).scale(40));
                    var r = dev.primordia.neoforge.tribe.Villages.forTests(player.serverLevel(), city.get(), net.minecraft.core.BlockPos.containing(ahead));
                    c.getSource().sendSuccess(() -> Component.literal("The " + r.name() + " of " + city.get().name() + " settle about 40 blocks ahead. Give them a few seconds to build"), false);
                    return 1;
                })).then(Commands.literal("list").executes(c -> {
                    var villages = dev.primordia.neoforge.civ.rival.EarlyCities.all(c.getSource().getServer());
                    for (var v : villages) c.getSource().sendSuccess(() -> Component.literal(v.name() + ", a village"
                            + (dev.primordia.neoforge.civ.rival.EarlyCities.asleep(c.getSource().getServer(), v.id()) ? " asleep" : " on an Atlas") + ", at "
                            + dev.primordia.core.text.Coords.of(v.x(), v.placed() ? v.y() : 0, v.z())), false);
                    var free = dev.primordia.neoforge.tribe.RivalSavedData.get(c.getSource().getServer()).free();
                    for (var r : free) c.getSource().sendSuccess(() -> Component.literal(r.name() + dev.primordia.neoforge.tribe.Villages.city(c.getSource().getServer(), r.id()).map(x -> " of " + x.name()).orElse("") + ", " + r.members() + " members, at "
                            + dev.primordia.core.text.Coords.of(r.camp().x(), r.camp().y(), r.camp().z())), false);
                    for (String line : dev.primordia.neoforge.tribe.MeetingStones.list(c.getSource().getServer())) c.getSource().sendSuccess(() -> Component.literal(line), false);
                    if (free.isEmpty() && villages.isEmpty()) c.getSource().sendFailure(Component.literal("No early peoples in this world"));
                    return free.size() + villages.size();
                })))
                // Test shortcut: a city's messenger comes to your Totem with this contract, and the work is close by.
                .then(Commands.literal("contract").then(Commands.argument("work", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.Arrays.stream(dev.primordia.core.tribe.Contracts.Work.values()).map(w -> w.id()), b))
                        .executes(c -> {
                    var work = dev.primordia.core.tribe.Contracts.Work.byId(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "work"));
                    var no = work.map(w -> {
                        try {
                            return dev.primordia.neoforge.civ.rival.TribeContracts.forTests(c.getSource().getPlayerOrException(), w);
                        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException x) {
                            return java.util.Optional.of("Only a player can be hired");
                        }
                    }).orElse(java.util.Optional.of("Choose escort, lair, waystation or raid"));
                    if (no.isPresent()) c.getSource().sendFailure(Component.literal(no.get()));
                    else c.getSource().sendSuccess(() -> Component.literal("A messenger is walking to your Totem. Use it to take the contract"), false);
                    return no.isPresent() ? 0 : 1;
                })))
                .then(Commands.literal("devolve").executes(c -> {
                    dev.primordia.neoforge.form.Forms.set(c.getSource().getPlayerOrException(), java.util.Optional.empty());
                    c.getSource().sendSuccess(() -> Component.literal("You're a normal player again"), false);
                    return 1;
                }))
                .then(Commands.literal("sample").then(Commands.argument("part", StringArgumentType.greedyString())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(PartDataLoader.INSTANCE.all().keySet(), b))
                        .executes(c -> {
                            ServerPlayer player = c.getSource().getPlayerOrException();
                            String id = StringArgumentType.getString(c, "part");
                            if (PartDataLoader.INSTANCE.get(id).isEmpty()) {
                                c.getSource().sendFailure(Component.literal("Unknown part " + id));
                                return 0;
                            }
                            player.getInventory().placeItemBackInInventory(GeneticSampleItem.of(id));
                            return 1;
                        })))
                .then(Commands.literal("grow").then(Commands.argument("part", StringArgumentType.greedyString())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(PartDataLoader.INSTANCE.all().keySet(), b))
                        .executes(c -> {
                            // Testing shortcut: adds a part to your body without the editor, DNA or a Nest.
                            ServerPlayer player = c.getSource().getPlayerOrException();
                            String id = StringArgumentType.getString(c, "part");
                            var def = PartDataLoader.INSTANCE.get(id).orElse(null);
                            var body = dev.primordia.neoforge.form.Forms.genome(player);
                            if (def == null || body.isEmpty()) {
                                c.getSource().sendFailure(Component.literal(def == null ? "Unknown part " + id : "Hatch first"));
                                return 0;
                            }
                            dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(
                                    dev.primordia.core.genome.GenomeEdits.addPart(body.get(), def)));
                            c.getSource().sendSuccess(() -> Component.literal("Grew " + id), false);
                            return 1;
                        })))
                .then(Commands.literal("parts").executes(c -> {
                    c.getSource().sendSuccess(() -> Component.literal(
                            "Loaded parts: " + String.join(", ", PartDataLoader.INSTANCE.all().keySet())), false);
                    return 1;
                })));
    }
}
