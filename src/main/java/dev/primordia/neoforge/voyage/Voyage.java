package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.civ.Town;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.VoyageRules;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Skyfall;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Voyage, step 1 (space-stage-plan.md section 12): the Launch Pad, entering the stage, the ship record and its body.
 * Rules are in {@code core.voyage}.
 *
 * <p>The way in: the Star Core from Skyfall finishes Civilization; crafted into a Launch Pad and placed on your
 * town's land, it starts Voyage. Using the pad makes your ship (one per player, a Dart for now) or calls the one you
 * have back to it. The galaxy map and jumps are in {@link Jumps} and {@link Galaxies}.
 */
public final class Voyage {
    private Voyage() {}

    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Primordia.MODID);
    static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, Primordia.MODID);
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<ShipEntity>> SHIP = ENTITIES.register("ship",
            () -> EntityType.Builder.<ShipEntity>of(ShipEntity::new, MobCategory.MISC)
                    .sized(1.7f, 1.2f).clientTrackingRange(16).updateInterval(1).build("ship"));
    public static final DeferredBlock<LaunchPadBlock> LAUNCH_PAD = BLOCKS.register("launch_pad",
            () -> new LaunchPadBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5f, 1200f)
                    .sound(SoundType.METAL).lightLevel(s -> 10).noOcclusion()));
    public static final DeferredBlock<Planets.LandingBeaconBlock> LANDING_BEACON = BLOCKS.register("landing_beacon",
            () -> new Planets.LandingBeaconBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).lightLevel(s -> 14).noOcclusion().noLootTable()));
    public static final DeferredItem<BlockItem> LAUNCH_PAD_ITEM = ITEMS.register("launch_pad",
            () -> new BlockItem(LAUNCH_PAD.get(), new Item.Properties().stacksTo(1).fireResistant()));

    /** The Survey Lens: records a planet's life in the journal ({@link PlanetLife}). */
    public static final DeferredItem<PlanetLife.SurveyLensItem> SURVEY_LENS = ITEMS.register("survey_lens",
            () -> new PlanetLife.SurveyLensItem(new Item.Properties().stacksTo(1)));
    /** A planet's Waymark: built where its apex lives, never broken, never held. */
    public static final DeferredBlock<PlanetLife.WaymarkBlock> WAYMARK = BLOCKS.register("waymark",
            () -> new PlanetLife.WaymarkBlock(BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).strength(-1f, 3600000f)
                    .sound(SoundType.AMETHYST).lightLevel(s -> 12).noOcclusion().noLootTable()));
    /** The block a find that does something is worked by ({@link Finds}): never broken in survival, never held. */
    public static final DeferredBlock<Finds.FindBlock> FIND = BLOCKS.register("find",
            () -> new Finds.FindBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(-1f, 3600000f)
                    .sound(SoundType.STONE).lightLevel(s -> 6).noLootTable()));
    /** A small find ({@link Underfoot}), lying on a planet's ground. Broken like a plant once its finder has had what is in it; never held. */
    public static final DeferredBlock<Underfoot.SmallFindBlock> SMALL_FIND = BLOCKS.register("small_find",
            () -> new Underfoot.SmallFindBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(0.4f)
                    .sound(SoundType.STONE).lightLevel(Underfoot.SmallFindBlock::light).noOcclusion().noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    /** The Kiln's fire: it burns on the forge's pillars once the Kiln is rekindled, and the one who lit it carries one home. */
    public static final DeferredBlock<Block> KILN_FIRE = BLOCKS.register("kiln_fire",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(1.5f, 1200f)
                    .sound(SoundType.AMETHYST).lightLevel(s -> 15)));
    public static final DeferredItem<BlockItem> KILN_FIRE_ITEM = ITEMS.register("kiln_fire",
            () -> new BlockItem(KILN_FIRE.get(), new Item.Properties().fireResistant()));
    /** The Starseed, Voyage's reward: used on water, it hatches the next generation there, on any world. Never used up. */
    public static final DeferredItem<PlanetLife.StarseedItem> STARSEED = ITEMS.register("starseed",
            () -> new PlanetLife.StarseedItem(new Item.Properties().stacksTo(1).fireResistant()));
    /** A relic from the planets ({@link RelicHunt}): which one is on the stack. */
    public static final DeferredItem<RelicHunt.RelicItem> RELIC = ITEMS.register("relic",
            () -> new RelicHunt.RelicItem(new Item.Properties().stacksTo(16).fireResistant().rarity(net.minecraft.world.item.Rarity.RARE)));
    /** A Relic Case: shows one relic, in a town or a ship's room. */
    public static final DeferredBlock<RelicCaseBlock> RELIC_CASE = BLOCKS.register("relic_case",
            () -> new RelicCaseBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6f).sound(SoundType.GLASS).noOcclusion().lightLevel(s -> 4)));
    public static final DeferredItem<BlockItem> RELIC_CASE_ITEM = ITEMS.register("relic_case", () -> new BlockItem(RELIC_CASE.get(), new Item.Properties()));
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<RelicCaseBlock.Entity>> RELIC_CASE_ENTITY =
            BLOCK_ENTITIES.register("relic_case", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(RelicCaseBlock.Entity::new, RELIC_CASE.get()).build(null));
    /** The Monolith ({@link dev.primordia.neoforge.voyage.people.Monoliths}): set down by a planet's people, it carries them to space. */
    public static final DeferredBlock<dev.primordia.neoforge.voyage.people.MonolithBlock> MONOLITH = BLOCKS.register("monolith",
            () -> new dev.primordia.neoforge.voyage.people.MonolithBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(20f, 3600000f)
                    .sound(SoundType.NETHERITE_BLOCK).noOcclusion().noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).lightLevel(s -> 6)));
    public static final DeferredItem<dev.primordia.neoforge.voyage.people.MonolithBlock.Item> MONOLITH_ITEM = ITEMS.register("monolith",
            () -> new dev.primordia.neoforge.voyage.people.MonolithBlock.Item(MONOLITH.get(), new Item.Properties().stacksTo(1).fireResistant().rarity(net.minecraft.world.item.Rarity.EPIC)));
    static final ResourceLocation LENS_RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "survey_lens");

    /** The recipe a player learns when they take the Star Core. */
    static final ResourceLocation PAD_RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "launch_pad");
    /** The stage moment's advancement. */
    static final String LAUNCHED = "stages/launch";
    /** Players stand this close to a pad to use it. */
    static final double REACH = 6;

    public static void register(IEventBus modBus) {
        Decks.register();
        DockPanel.register();
        UberTurrets.register();
        Embassies.register();
        Voids.register(modBus);
        Hulks.register(modBus);
        Hunts.register(modBus);
        Interiors.register(modBus);
        ShipTools.register();
        Walks.register();
        Empires.register(modBus);
        VisitorShips.register(modBus);
        ENTITIES.register(modBus);
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ITEMS.register(modBus);
        Planets.register();
        Outposts.register(modBus);
        Terraform.register();
        Climates.register();
        ClimateTools.register();
        Kiln.register();
        Tinting.register();
        Sanctuaries.register();
        TerraChunks.register(modBus);
        ColonyThreats.register();
        Sicknesses.register();
        Escorts.register();
        Ferries.register();
        SickBays.register();
        WakeAboard.register();
        Berths.register();
        AboardBodies.register();
        modBus.addListener(Voyage::payloads);
        Jumps.register();
        DryDock.register();
        ShipPlans.register(modBus);
        Galaxies.register();
        dev.primordia.neoforge.voyage.space.Deep.register(modBus);
        Landings.register();
        PlanetLife.register();
        dev.primordia.neoforge.voyage.people.PlanetPeoples.register();
        PlanetGiants.register();
        CreatureTools.register();
        WorldBreaker.register();
        StoryFlights.register();
        Finds.register();
        Pins.register();
        FindWork.register();
        Underfoot.register();
        Minerals.register(modBus);
        PlanetCompass.register();
        Deeds.register(modBus);
        Catalogues.register(modBus);
        CaptainGear.register(modBus);
        Adventures.register();
        dev.primordia.neoforge.money.Money.register(modBus);
        // Whoever is in a seat has the ship's air, wherever it is.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingBreatheEvent e) -> {
            if (e.getEntity().getVehicle() instanceof ShipEntity) e.setCanBreathe(true);
        });
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(SHIP.get(), ShipEntity.createAttributes().build()));
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                e.accept(LAUNCH_PAD_ITEM.get());
                e.accept(Decks.PLATE_ITEM.get());
                e.accept(DockPanel.ITEM.get());
                e.accept(UberTurrets.ITEM.get());
                e.accept(Embassies.ITEM.get());
                e.accept(Outposts.KIT.get());
                for (var d : java.util.List.of(Terraform.AIR_PUMP_ITEM, Terraform.AIR_VENT_ITEM, Terraform.HEATER_ITEM, Terraform.COOLER_ITEM,
                        Terraform.WATER_PUMP_ITEM, Terraform.DRAIN_ITEM)) e.accept(d.get());
            }
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                e.accept(SURVEY_LENS.get());
                e.accept(STARSEED.get());
                e.accept(ShipPlans.PLAN.get());
            }
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                e.accept(KILN_FIRE_ITEM.get());
                e.accept(RELIC_CASE_ITEM.get());
                e.accept(MONOLITH_ITEM.get());
                e.accept(WorldBreaker.CHARGE.get());
                e.accept(Lockers.LOCKER_ITEM.get());
                for (var a : dev.primordia.core.voyage.ship.AddOn.values()) e.accept(AddOns.ITEMS.get(a).get());
            }
        });
        // A ship body from an older generation (remade since) is a stale copy: it leaves its cargo and goes.
        // The crew of a long ship sit well ahead of the box it moves as: its nose in a hill doesn't smother them.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) -> {
            if (e.getSource().is(net.minecraft.world.damagesource.DamageTypes.IN_WALL) && e.getEntity().getVehicle() instanceof ShipEntity) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof ShipEntity s && e.getLevel() instanceof ServerLevel sl && stale(sl.getServer(), s)) {
                s.spillBay();
                e.setCanceled(true);
            }
        });
        // Players who took the Star Core before Voyage shipped finish Civilization on their next login.
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) Hangars.leftServer(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) finishCivilizationIfStarFell(p);
        });
    }

    private static void payloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) {
        var r = e.registrar("3");
        Doorways.payloads(r);
        r.playToClient(VoyagePayloads.Chart.TYPE, VoyagePayloads.Chart.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.openChart(msg)));
        r.playToClient(VoyagePayloads.Scan.TYPE, VoyagePayloads.Scan.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.scan(msg)));
        r.playToClient(dev.primordia.neoforge.worldgen.PlanetAir.TYPE, dev.primordia.neoforge.worldgen.PlanetAir.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.PlanetSkies.arrive(msg)));
        r.playToClient(VoyagePayloads.Exposure.TYPE, VoyagePayloads.Exposure.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.HazardHud.exposure(msg)));
        r.playToClient(VoyagePayloads.KilnScene.TYPE, VoyagePayloads.KilnScene.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.kilnScene(msg)));
        r.playToClient(VoyagePayloads.WardHit.TYPE, VoyagePayloads.WardHit.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player().level().getEntity(msg.ship()) instanceof ShipEntity s) s.wear.warded(s.fromWay(new net.minecraft.world.phys.Vec3(msg.x(), msg.y(), msg.z()))); }));
        r.playToClient(VoyagePayloads.PlanetPages.TYPE, VoyagePayloads.PlanetPages.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.planetPages(msg)));
        r.playToClient(VoyagePayloads.ShipEditor.TYPE, VoyagePayloads.ShipEditor.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.openEditor(msg)));
        r.playToClient(dev.primordia.neoforge.worldgen.PlanetListed.TYPE, dev.primordia.neoforge.worldgen.PlanetListed.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.planetListed(msg)));
        ShipTools.payloads(r);
        Walks.payloads(r);
        r.playToServer(VoyagePayloads.Refit.TYPE, VoyagePayloads.Refit.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) build(p, msg.pos(), msg.owner(), msg.design(), msg.fresh()); }));
        r.playToServer(VoyagePayloads.Yard.TYPE, VoyagePayloads.Yard.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Hangars.act(p, msg); }));
        r.playToClient(VoyagePayloads.Shipmates.TYPE, VoyagePayloads.Shipmates.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.shipmates(msg)));
        r.playToClient(VoyagePayloads.Kitchen.TYPE, VoyagePayloads.Kitchen.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.kitchen(msg)));
        r.playToServer(VoyagePayloads.CookMeal.TYPE, VoyagePayloads.CookMeal.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Galleys.cook(p, msg.meal()); }));
        r.playToClient(VoyagePayloads.ShipStatus.TYPE, VoyagePayloads.ShipStatus.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.status(msg)));
        r.playToClient(VoyagePayloads.Study.TYPE, VoyagePayloads.Study.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.study(msg)));
        r.playToServer(VoyagePayloads.StudyIt.TYPE, VoyagePayloads.StudyIt.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Labs.begin(p, msg.species()); }));
        r.playToClient(VoyagePayloads.Grow.TYPE, VoyagePayloads.Grow.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.grow(msg)));
        r.playToServer(VoyagePayloads.GrowIt.TYPE, VoyagePayloads.GrowIt.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Beds.act(p, msg.bed(), msg.kind()); }));
        r.playToServer(VoyagePayloads.MateAct.TYPE, VoyagePayloads.MateAct.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Berths.act(p, msg); }));
        r.playToClient(VoyagePayloads.Dock.TYPE, VoyagePayloads.Dock.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.dock(msg)));
        r.playToClient(VoyagePayloads.DeckView.TYPE, VoyagePayloads.DeckView.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DeckPreview.show(msg)));
        r.playToClient(VoyagePayloads.DeckNow.TYPE, VoyagePayloads.DeckNow.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.deck(msg)));
        r.playToClient(VoyagePayloads.Hulk.TYPE, VoyagePayloads.Hulk.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.hulk(msg)));
        r.playToServer(VoyagePayloads.Salvage.TYPE, VoyagePayloads.Salvage.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Hulks.decide(p, msg.hulk(), msg.claim()); }));
        r.playToServer(VoyagePayloads.Board.TYPE, VoyagePayloads.Board.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) board(p, msg.pos()); }));
        r.playToServer(VoyagePayloads.AskChart.TYPE, VoyagePayloads.AskChart.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Jumps.openChart(p); }));
        r.playToServer(VoyagePayloads.Jump.TYPE, VoyagePayloads.Jump.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.voyage.space.Warps.choose(p, msg.target()); }));
        ColonyDesk.payloads(r);
    }

    // ---- who may do what --------------------------------------------------------------------------------------

    /** The town a player belongs to, if any. */
    public static Optional<Town> town(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID());
    }

    /** Whether this player's town's star has fallen (the Unity Spire's last banner was raised and it landed). */
    static boolean starFell(MinecraftServer server, UUID town) {
        return Skyfall.Data.get(server).core(town).isPresent();
    }

    /** What the player holds, with the Voyage layer: Civilization finished, and a Launch Pad their town owns. */
    public static StageRules.Holdings holdings(ServerPlayer p) {
        StageRules.Holdings h = Stages.holdings(p);
        boolean civDone = Stages.progress(p).completed().contains(Stage.CIVILIZATION)
                || Stage.order(h.furthest()) > Stage.order(Stage.CIVILIZATION);
        boolean pad = town(p).map(t -> Data.get(p.server).pad(t.id()).isPresent()).orElse(false);
        return new StageRules.Holdings(h.furthest(), h.spawnling(), h.leadsTribe(), h.creatureDone(), civDone, pad);
    }

    /**
     * Whether the player may take the helm of a ship. The ship is there already, so this doesn't ask for a Launch Pad:
     * a pad broken behind a pilot must not take the helm from them. Clients are told by the ship ({@link ShipEntity#able}).
     */
    public static boolean mayPilot(ServerPlayer p) {
        return StageRules.allows(holdings(p), StageRules.Feature.VOYAGE_TOOLS);
    }

    /** Whether the player may have ships made: {@link #mayPilot}, and their town has a Launch Pad. */
    static boolean mayBuild(ServerPlayer p) {
        return StageRules.allows(holdings(p), StageRules.Feature.VOYAGE_PILOT);
    }

    /** Why a player can't board this ship, as a message key, or empty if they can. */
    static Optional<String> boardRefusal(ServerPlayer p, ShipEntity ship) {
        Optional<String> no = strangerRefusal(p, ship);
        return no.isEmpty() && ship.getPassengers().size() >= ship.stats().seats() ? Optional.of("voyage.ship.full") : no;
    }

    /** Why a player may not come aboard this ship at all, whether or not it has a seat free. */
    static Optional<String> strangerRefusal(ServerPlayer p, ShipEntity ship) {
        if (Stages.isSpawnling(p)) return Optional.of("voyage.ship.spawnling");
        UUID owner = ship.owner();
        if (DryDock.busy(ship)) return Optional.of("voyage.ship.being_built");
        if (ship instanceof Hulks.HulkEntity) return Optional.of("voyage.hulk.dead");
        boolean friend = owner == null || Hangars.named(p, ship) || owner.equals(p.getUUID()) || Teams.allied(p.server, owner, p.getUUID())
                || town(p).map(t -> RivalCities.members(p.server, t).contains(owner)).orElse(false);
        return friend ? Optional.empty() : Optional.of("voyage.ship.not_yours");
    }

    // ---- entering the stage -----------------------------------------------------------------------------------

    /** The Star Core is taken: Civilization is done for this player, if they are in it. */
    public static void starCoreTaken(ServerPlayer p) {
        if (Stage.CIVILIZATION.equals(Stages.current(p))) Stages.completeCurrent(p);
        p.awardRecipesByKey(java.util.List.of(PAD_RECIPE, LENS_RECIPE));
    }

    /** For players who took the Star Core before this release: their town's star fell, so Civilization is done. */
    static void finishCivilizationIfStarFell(ServerPlayer p) {
        if (!Stage.CIVILIZATION.equals(Stages.current(p))) return;
        if (town(p).map(t -> starFell(p.server, t.id())).orElse(false)) starCoreTaken(p);
    }

    /**
     * A town member moves on with their town: Civilization is done once its star fell, and Voyage starts once its pad
     * stands, whoever took the Star Core and placed it ({@link dev.primordia.neoforge.stage.TeamStages}).
     */
    public static void followTown(ServerPlayer p) {
        if (!Stage.CIVILIZATION.equals(Stages.current(p))) return;
        if (!Stages.readyToEnter(p)) finishCivilizationIfStarFell(p);
        if (Stages.readyToEnter(p) && town(p).flatMap(t -> Data.get(p.server).pad(t.id())).isPresent()) Stages.enter(p, Stage.VOYAGE);
    }

    /** Whether a town's Launch Pad stands, which makes it a town of space. */
    public static boolean hasPad(MinecraftServer server, UUID town) { return Data.get(server).pad(town).isPresent(); }

    /** Why this player can't place a pad here, as a refusal, or empty. */
    static Optional<VoyageRules.PadRefusal> padRefusal(ServerPlayer p, Level level, BlockPos pos) {
        Optional<Town> t = town(p);
        boolean land = t.map(town -> Claims.ownerAt(p.server, level.dimension(), pos)
                .map(c -> c.id().equals(town.id())).orElse(false)).orElse(false);
        boolean other = t.map(town -> Data.get(p.server).pad(town.id())
                .map(s -> !(s.dim().equals(dim(level)) && s.pos().equals(pos))).orElse(false)).orElse(false);
        return VoyageRules.padRefusal(t.isPresent(), t.map(town -> starFell(p.server, town.id())).orElse(false), land, other);
    }

    static String refusalKey(VoyageRules.PadRefusal r) {
        return switch (r) {
            case NO_TOWN -> "voyage.pad.no_town";
            case NO_STAR -> "voyage.pad.no_star";
            case NOT_TOWN_LAND -> "voyage.pad.not_town_land";
            case HAS_PAD -> "voyage.pad.has_pad";
        };
    }

    /** The pad is down: it is the town's, and placing it is the act that starts Voyage. */
    static void padPlaced(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Town t = town(p).orElseThrow();
        dev.primordia.neoforge.civ.rival.ConquestTowns.padPlaced(p.server, t);
        Data.get(p.server).setPad(t.id(), new Site(dim(level), pos));
        dev.primordia.neoforge.civ.war.TownWars.padPlaced(p.server, t.id());
        finishCivilizationIfStarFell(p);
        boolean entered = Stages.enter(p, Stage.VOYAGE);
        level.playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.BLOCKS, 1.0f, 0.8f);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 40, 1.5, 0.6, 1.5, 0.05);
        if (!entered) Notify.bar(p, Notify.Tone.NEWS, "voyage.pad.placed", t.name());
        Decks.gift(p, level, pos);
        DockPanel.gift(p, level, pos);
    }

    /** The pad was broken: the town has none until one is placed again. Ships stay. */
    static void padRemoved(MinecraftServer server, Level level, BlockPos pos) {
        Data d = Data.get(server);
        if (level instanceof ServerLevel sl) DryDock.padGone(sl, pos);
        d.townOfPad(dim(level), pos).ifPresent(d::clearPad);
    }

    /** Called by {@code Transitions} when a player enters Voyage: the title, the sky, the server hears of it. */
    public static void entered(ServerPlayer p) {
        String town = town(p).map(Town::name).orElse(p.getName().getString());
        Notify.title(p, Notify.text("voyage.moment.title").withStyle(net.minecraft.ChatFormatting.GOLD), Notify.text("voyage.moment.subtitle"));
        p.server.getPlayerList().broadcastSystemMessage(Notify.text("voyage.moment.broadcast", p.getName().getString(), town)
                .withStyle(net.minecraft.ChatFormatting.GOLD), false);
        p.serverLevel().sendParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + 2, p.getZ(), 60, 1.5, 2, 1.5, 0.1);
        Notify.chat(p, Notify.Tone.HINT, "voyage.moment.goal");
        dev.primordia.neoforge.stage.Transitions.award(p, LAUNCHED);
        Deeds.settle(p);
    }

    /** What a pilot at the helm, or a surveyor on a planet, is doing, for the prompts that help one who is stuck. */
    public static Optional<dev.primordia.core.journal.SpacePrompts.Moment> promptMoment(ServerPlayer p) {
        ShipEntity ship = Jumps.piloting(p).filter(s -> s.docked() == 0).orElse(null);
        if (ship == null) {
            boolean waymark = !(p.getVehicle() instanceof ShipEntity) && Planets.at(p.level()).filter(x -> x.life().hasWaymark()).isPresent()
                    && p.getInventory().contains(s -> s.is(SURVEY_LENS.get())) && PlanetLife.waymarks(p) == 0;
            return waymark ? Optional.of(new dev.primordia.core.journal.SpacePrompts.Moment(false, false, false, false, false, false, false, false, true)) : Optional.empty();
        }
        boolean space = dev.primordia.neoforge.voyage.space.Deep.is(p.level());
        boolean school = StoryFlights.of(p).flatMap(dev.primordia.core.voyage.FirstFlights.State::at)
                .filter(s -> s.ordinal() < dev.primordia.core.voyage.FirstFlights.Step.WRECK.ordinal()).isPresent();
        return Optional.of(new dev.primordia.core.journal.SpacePrompts.Moment(true, ship.onGround(), dev.primordia.neoforge.voyage.space.Deep.leaves(p.level()), space,
                dev.primordia.neoforge.voyage.space.Deep.courseOf(p).isPresent(), school, Jumps.drive(p) >= 2, Deeds.count(p, dev.primordia.api.event.DeedEvent.STAR_CHARTED) > 0, false));
    }

    /** The goal tracker in Voyage, and for a town member who has finished Civilization and not yet placed the pad. */
    /** What the Voyage guide needs to know about a player and their team. */
    public static dev.primordia.core.voyage.VoyageGuide.State guideState(ServerPlayer p) {
        boolean pad = town(p).map(t -> Data.get(p.server).pad(t.id()).isPresent()).orElse(false);
        boolean ship = Data.get(p.server).ship(p.getUUID()).map(r -> r.body() != null).orElse(false);
        boolean done = dev.primordia.neoforge.data.Evolution.get(p).stages().completed().contains(Stage.VOYAGE);
        return new dev.primordia.core.voyage.VoyageGuide.State(pad, ship,
                p.getInventory().contains(s -> s.is(SURVEY_LENS.get())), Jumps.drive(p),
                Deeds.teamCount(p, dev.primordia.api.event.DeedEvent.PLANET_LANDED),
                Deeds.teamCount(p, dev.primordia.api.event.DeedEvent.SPECIES_SURVEYED),
                Deeds.teamCount(p, dev.primordia.api.event.DeedEvent.COLONY_FOUNDED),
                Deeds.teamCount(p, dev.primordia.api.event.DeedEvent.EMPIRE_MET),
                Deeds.teamCount(p, dev.primordia.api.event.DeedEvent.SPICE_SOLD),
                Deeds.teamCount(p, dev.primordia.api.event.DeedEvent.JOB_DONE),
                Deeds.teamCount(p, dev.primordia.api.event.DeedEvent.STAR_CHARTED),
                Deeds.count(p, dev.primordia.api.event.DeedEvent.STAR_CHARTED), rift(p), Kiln.left(p), Deeds.rank(p), done);
    }

    /** How far a pilot is toward the drive the heart of the galaxy opens to. */
    private static dev.primordia.core.voyage.VoyageGuide.Rift rift(ServerPlayer p) {
        var rift = dev.primordia.core.voyage.DriveLicences.RIFT;
        return Jumps.drive(p) >= rift.drive().ring ? dev.primordia.core.voyage.VoyageGuide.Rift.FITTED
                : ShipRules.available(rift.drive(), found(p)) ? dev.primordia.core.voyage.VoyageGuide.Rift.LICENSED
                : !rift.onSale(driveTiers(p.server, p.getUUID())) ? dev.primordia.core.voyage.VoyageGuide.Rift.FAR
                : EmpireYards.anySeller(p) ? dev.primordia.core.voyage.VoyageGuide.Rift.ON_SALE : dev.primordia.core.voyage.VoyageGuide.Rift.AT_WAR;
    }

    /** Someone's badge tiers, as the furthest drives' licences read them. */
    static java.util.function.ToIntFunction<String> driveTiers(MinecraftServer server, UUID who) {
        return dev.primordia.core.voyage.DriveLicences.tiers(b -> Deeds.tier(server, who, b), Deeds.count(server, who, dev.primordia.api.event.DeedEvent.STAR_CHARTED),
                dev.primordia.core.voyage.DriveLicences.lastStars(Galaxies.galaxy(server).size()));
    }

    /** The Voyage stage's pinned line: the Kiln. */
    public static Optional<dev.primordia.core.progress.CreatureGoals.Goal> stageGoal(ServerPlayer p) {
        return dev.primordia.core.voyage.VoyageGuide.stageGoal(guideState(p));
    }

    public static java.util.List<dev.primordia.core.progress.CreatureGoals.Goal> goals(ServerPlayer p) {
        // Off a planet with life: the stage's road (VoyageGuide), counted for the whole team.
        java.util.List<dev.primordia.core.progress.CreatureGoals.Goal> out = new java.util.ArrayList<>(
                dev.primordia.core.voyage.VoyageGuide.steps(guideState(p)));
        // On a planet with life, the tracker walks through its firsts: survey, the apex, the Waymark.
        Planets.entryAt(p.level()).filter(e -> !e.getValue().life().isNone()).ifPresent(e -> {
            out.clear();
            var firsts = Data.get(p.server).firsts(p.getUUID(), e.getKey());
            if (e.getValue().ring() == 0) { // the Kiln: the Keeper, then the hearth
                out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Defeat the Keeper, or calm it with Glow, Dance, Flare and Call",
                        firsts.contains(dev.primordia.core.voyage.SurveyRules.APEX) ? 1 : 0, 1));
                out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Use the hearth to rekindle the Kiln",
                        firsts.contains(dev.primordia.core.voyage.SurveyRules.WAYMARK) ? 1 : 0, 1));
                return;
            }
            var ids = PlanetLife.speciesIds(p.serverLevel(), e.getValue());
            String name = e.getValue().name();
            out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Survey " + name + "'s species with a Survey Lens",
                    dev.primordia.core.voyage.SurveyRules.surveyed(firsts, ids), ids.size()));
            if (e.getValue().life().hasWaymark() && !e.getValue().life().hasApex()) { // a dead world: no species, no apex
                out.clear();
                out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Found an outpost on " + name + " and raise the planet to Living",
                        firsts.contains(dev.primordia.core.voyage.SurveyRules.LIVING) ? 1 : 0, 1));
                out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Take the mark from " + name + "'s Waymark",
                        firsts.contains(dev.primordia.core.voyage.SurveyRules.WAYMARK) ? 1 : 0, 1));
            } else if (e.getValue().life().hasWaymark()) {
                out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Defeat or calm the apex of " + name,
                        firsts.contains(dev.primordia.core.voyage.SurveyRules.APEX) ? 1 : 0, 1));
                out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Take the mark from " + name + "'s Waymark",
                        firsts.contains(dev.primordia.core.voyage.SurveyRules.WAYMARK) ? 1 : 0, 1));
            }
        });
        // A new pilot's first flights come first, but for a sick planet.
        StoryFlights.goal(p).ifPresent(g -> out.add(0, g));
        // A sick planet the town may cure comes first, wherever the pilot is.
        Sicknesses.forTown(p).ifPresent(s -> out.add(0, dev.primordia.core.voyage.VoyageGuide.sickStep(s)));
        return out;
    }

    // ---- the ship ---------------------------------------------------------------------------------------------

    /**
     * Using the pad: starts the player's ship if they have none, or calls the one they have back.
     * With the ship on the pad it opens the Shipyard, and while the dry dock is at work, how far it has got.
     * A recall is free; a first ship, a Dart, costs its modules ({@link ShipCost#of}).
     */
    static void usePad(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Optional<Town> t = town(p);
        Optional<UUID> owner = Data.get(p.server).townOfPad(dim(level), pos);
        if (t.isEmpty() || owner.isEmpty() || !owner.get().equals(t.get().id())) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.pad.not_your_town");
            return;
        }
        if (!mayBuild(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.pad.finish_civilization");
            return;
        }
        Data d = Data.get(p.server);
        Decks.gift(p, level, pos);
        DockPanel.gift(p, level, pos);
        Outposts.unloadDepot(level, t.get().id(), pos, p);
        if (DryDock.open(p, p.getUUID())) return;
        Optional<ShipRecord> rec = d.ship(p.getUUID());
        Optional<ShipEntity> body = rec.flatMap(r -> findBody(p.server, r));
        if (body.isPresent()) {
            // The ship is on the pad already: this is the Shipyard. From anywhere else, the pad calls it back first.
            boolean parked = parkedAt(body.get(), level, pos) && !body.get().besideButFits(pos);
            if (!parked) {
                if (Hangars.inUse(p, body.get())) return;
                recall(body.get(), level, pos);
                recalled(p);
                return;
            }
            recharge(p);
            openEditor(p, pos);
            return;
        }
        if (dev.primordia.neoforge.voyage.space.Deep.fetch(p, level, pos)) return;
        if (rec.isPresent()) { // it has no body, or lost it: another, for nothing
            Hangars.body(d, level, pos, rec.get(), p.getYRot());
            if (rec.get().crippled()) Notify.bar(p, Notify.Tone.NOTE, "voyage.hangar.out_crippled", rec.get().design().name());
            return;
        }
        if (Decks.refused(p, pos, dev.primordia.core.voyage.ship.ShipClass.A)) return;
        DryDock.start(p, level, pos, p.getUUID(), dev.primordia.core.voyage.ship.ShipJob.fresh(ShipLayout.starter(Hull.DART), p.getUUID()));
    }

    /** A ship has come back to a pad: the pad charges it and says so. */
    public static void recalled(ServerPlayer p) {
        recharge(p);
        ShipRecord now = Data.get(p.server).ship(p.getUUID()).orElseThrow();
        Notify.bar(p, Notify.Tone.NEWS, "voyage.pad.recalled", now.design().name(), now.energy(), now.stats().tank());
        Notify.chat(p, Notify.Tone.NOTE, "voyage.pad.editor_hint");
    }

    // ---- the Shipyard ----------------------------------------------------------------------------------------

    /** A ship counts as on a pad (the home Launch Pad or an outpost) this close to it. */
    static final double PARK = dev.primordia.core.voyage.ColonyRules.PAD;

    static boolean parkedAt(ShipEntity ship, Level level, BlockPos pos) {
        if (ship.level() != level) return false;
        if (pos.equals(ship.beside())) return true;
        double dx = ship.getX() - pos.getX() - 0.5, dy = ship.getY() - pos.getY() - 1, dz = ship.getZ() - pos.getZ() - 0.5;
        // One that was lifted over what is on the pad still counts.
        if (dy > 0 && dy <= ShipEntity.LIFT + 1 && ship.getControllingPassenger() == null) dy = 0;
        return dx * dx + dy * dy + dz * dz <= PARK * PARK;
    }

    /**
     * What this pilot has found so far: the unlocks modules and tools ask for ({@link FlightCheck#available}). Finds are
     * kept per player; a town that has founded an outpost gives all its members the Hauler's cab.
     */
    public static java.util.Set<String> found(ServerPlayer p) {
        return found(p.server, p.getUUID());
    }

    /** As above, for someone who may not be here: a friend may be building their ship. */
    static java.util.Set<String> found(MinecraftServer server, UUID who) {
        java.util.Set<String> out = new java.util.HashSet<>(Data.get(server).drives(who));
        if (Kiln.holds(server, who)) out.add(dev.primordia.core.voyage.Kindling.FIND); // the Kiln's gift goes with its charges
        if (RivalCities.townOf(server, who).map(t -> !Data.get(server).outposts(t.id()).isEmpty()).orElse(false)) out.add(ShipRules.OUTPOST_FIND);
        // What a rank opens is asked for here, when it is fitted; a gunner of any rank may then fire the tools.
        int rank = dev.primordia.neoforge.voyage.Deeds.rank(server, who);
        for (int r = rank; r > 0; r--) out.add("rank" + r);
        for (ShipPart t : ShipPart.of(ShipPart.Slot.BELT))
            if (t.unlock.startsWith("rank") && dev.primordia.core.voyage.Ranks.allowsTool(rank, t.id)) out.add(t.unlock);
        java.util.function.ToIntFunction<String> tier = badge -> dev.primordia.neoforge.voyage.Deeds.tier(server, who, badge);
        out.addAll(dev.primordia.core.voyage.DriveLicences.given(driveTiers(server, who)));
        for (ShipPart t : ShipPart.of(ShipPart.Slot.BELT))
            if (t.unlock.startsWith(dev.primordia.core.voyage.ToolBadges.UNLOCK) && dev.primordia.core.voyage.ToolBadges.open(t.id, tier)) out.add(t.unlock);
        return out;
    }

    /** Opens the Shipyard for the player's own ship at a pad. */
    /** What {@link ShipLessons} holds for a player, as the Shipyard is told it. */
    public static net.minecraft.nbt.CompoundTag forTestsLearnt(ServerPlayer p) {
        ShipLessons.announce(p);
        return ShipLessons.write(p);
    }

    public static void forTestsLearn(ServerPlayer p, String what) {
        ShipLessons.act(p, what);
    }

    static void openEditor(ServerPlayer p, BlockPos pos) {
        openEditor(p, pos, p.getUUID(), "");
    }

    /**
     * Opens the Shipyard at a pad on a ship: its design, what its owner has found, its energy, who and what is aboard, and
     * for its owner the hangar and the crew. With no ship yet it opens on a new one.
     *
     * @param plan a layout to start with in place of the ship's own, or ""
     */
    static void openEditor(ServerPlayer p, BlockPos pos, UUID owner, String plan) {
        openEditor(p, pos, owner, plan, !plan.isEmpty());
    }

    /** @param straight past the dock, which shows the ships, to the Shipyard itself */
    static void openEditor(ServerPlayer p, BlockPos pos, UUID owner, String plan, boolean straight) {
        Data d = Data.get(p.server);
        Optional<ShipRecord> rec = d.ship(owner);
        boolean mine = owner.equals(p.getUUID());
        if (rec.isEmpty() && !mine) return;
        rec.ifPresent(r -> Interiors.ready(p.server, r.plot()));
        FlightCheck.Aboard aboard = rec.flatMap(r -> findBody(p.server, r)).map(Voyage::aboard).orElse(FlightCheck.Aboard.NOTHING);
        net.minecraft.nbt.CompoundTag yard = new net.minecraft.nbt.CompoundTag();
        yard.putUUID("Owner", owner);
        yard.putBoolean("Mine", mine);
        yard.putBoolean("Straight", straight);
        yard.putBoolean("None", rec.isEmpty());
        yard.putBoolean("Crippled", rec.map(ShipRecord::crippled).orElse(false));
        // A plan kept from Walk mode is what the Overview opens on.
        yard.putString("Plan", plan.isEmpty() && rec.isPresent() ? d.plan(owner).map(ShipLayout::encode).orElse("") : plan);
        // For the Overview to keep up with others who build the ship in first person meanwhile (Walks).
        yard.putInt("Body", rec.flatMap(r -> findBody(p.server, r)).map(ShipEntity::getId).orElse(-1));
        yard.putInt("PlanRev", Walks.rev(owner));
        yard.put("Deck", Decks.write(p, pos));
        yard.put("Chests", DryDock.near(p.serverLevel(), pos)); // so that the cost can say what there is
        if (mine) {
            ShipLessons.announce(p);
            yard.put("Learn", ShipLessons.write(p));
            yard.put("Hangar", Hangars.list(d, owner));
            yard.putInt("Slots", Hangars.slots(p));
            rec.ifPresent(r -> yard.put("Crew", Hangars.write(r.crew())));
        }
        net.minecraft.nbt.CompoundTag owed = new net.minecraft.nbt.CompoundTag();
        rec.ifPresent(r -> r.owed().forEach(owed::putInt));
        yard.put("Owed", owed);
        dev.primordia.neoforge.network.Net.send(p, new VoyagePayloads.ShipEditor(pos, rec.map(r -> r.design().encode()).orElse(""),
                java.util.List.copyOf(found(p.server, owner)), rec.map(ShipRecord::energy).orElse(0), new VoyagePayloads.Aboard(aboard.crew(), aboard.stacks(), aboard.creatures()), yard));
    }

    /** Who and what a refit must keep room for. */
    static FlightCheck.Aboard aboard(ShipEntity ship) {
        return new FlightCheck.Aboard(ship.getPassengers().size(), Specimens.stacks(ship), Specimens.used(ship));
    }

    /** Whether a spot is somewhere this player may refit: their town's Launch Pad, or its outpost with a Workshop. */
    static boolean refitSpot(ServerPlayer p, BlockPos pos) {
        Optional<Town> t = town(p);
        if (t.isEmpty()) return false;
        if (Data.get(p.server).townOfPad(dim(p.level()), pos).filter(t.get().id()::equals).isPresent()) return true;
        return Outposts.at(p.server, dim(p.level()), pos)
                .filter(o -> o.town().equals(t.get().id()) && o.has(dev.primordia.core.civ.TownBuilding.WORKSHOP)).isPresent();
    }

    /** Whether a player stands near enough to a pad of theirs to use its Shipyard. */
    static boolean atPad(ServerPlayer p, BlockPos pos) {
        return refitSpot(p, pos) && p.distanceToSqr(pos.getCenter()) <= (PARK + REACH) * (PARK + REACH);
    }

    /** The Shipyard's Board: takes the pilot up to their ship on this pad, however high it was lifted ({@link ShipEntity#settle}). */
    public static void board(ServerPlayer p, BlockPos pos) {
        if (!atPad(p, pos) || p.isPassenger() || p.isDeadOrDying()) return;
        Data.get(p.server).ship(p.getUUID()).flatMap(r -> findBody(p.server, r)).filter(s -> parkedAt(s, p.level(), pos))
                .ifPresentOrElse(s -> s.board(p), () -> Notify.bar(p, Notify.Tone.NOTE, "voyage.editor.not_parked"));
    }

    /** The pad a ship stands on that this player may refit at, if it stands on one: their town's Launch Pad, or an outpost's. */
    static Optional<BlockPos> padUnder(ServerPlayer p, ShipEntity ship) {
        Optional<Town> t = town(p);
        if (t.isEmpty()) return Optional.empty();
        java.util.List<BlockPos> pads = new java.util.ArrayList<>();
        Data.get(p.server).pad(t.get().id()).filter(s -> s.dim().equals(dim(ship.level()))).ifPresent(s -> pads.add(s.pos()));
        for (var o : Data.get(p.server).outposts(t.get().id()).values()) if (o.dim().equals(dim(ship.level()))) pads.add(Outposts.pos(o));
        return pads.stream().filter(pos -> atPad(p, pos) && parkedAt(ship, ship.level(), pos)).findFirst();
    }

    /** Builds the player's own ship to this design ({@link #build}). */
    public static boolean refit(ServerPlayer p, BlockPos pos, String code) {
        return build(p, pos, p.getUUID(), code, false);
    }

    /**
     * The Shipyard's Build, checked again here: the ship must be on the pad, the layout must pass the flight check with what
     * its owner has found, and everyone and everything aboard must still fit. What it costs or gives back is worked out from
     * the saved layout ({@link ShipCost#refit}). Then the dry dock builds it ({@link DryDock}).
     *
     * @param fresh a new ship, which takes the pad from the one that is out; that one goes to the hangar
     * @return whether the ship changed, or the dry dock has started on it
     */
    public static boolean build(ServerPlayer p, BlockPos pos, UUID owner, String code, boolean fresh) {
        Data d = Data.get(p.server);
        Optional<ShipRecord> rec = d.ship(owner);
        Optional<ShipLayout> wanted = ShipLayout.decode(code);
        boolean mine = owner.equals(p.getUUID());
        if (code.length() > ShipLayout.MAX_CODE) Notify.bar(p, Notify.Tone.DANGER, "voyage.editor.too_much");
        if (wanted.isEmpty() || !atPad(p, pos) || !mine && (fresh || !Hangars.mayRebuild(p, owner))) return false;
        if (d.jobs.containsKey(owner)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.ship.being_built");
            return false;
        }
        ShipLayout to = wanted.get();
        if (fresh || rec.isEmpty()) return mine && buildNew(p, pos, to);
        Optional<ShipEntity> body = findBody(p.server, rec.get());
        if (body.isEmpty() || !parkedAt(body.get(), p.level(), pos)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.editor.not_parked");
            return false;
        }
        ShipLayout from = rec.get().design();
        if (to.equals(from) || Walks.behind(p, owner, to)) return false;
        if (body.get().docked() != 0) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.dock.undock_first");
            return false;
        }
        FlightCheck.Aboard aboard = aboard(body.get());
        if (refused(p, FlightCheck.of(to, found(p.server, owner), from, aboard))) return false;
        ShipStats stats = ShipStats.of(to);
        if (!aboard.fits(stats)) {
            boolean creatures = !new FlightCheck.Aboard(0, 0, aboard.creatures()).fits(stats);
            Notify.bar(p, Notify.Tone.DANGER, creatures ? "voyage.editor.creatures_aboard" : "voyage.editor.cargo_aboard");
            return false;
        }
        if (aboard.crew() > stats.seats()) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.editor.riders_aboard", stats.seats());
            return false;
        }
        boolean crated = Interiors.crated(p.server, rec.get().plot(), to);
        if (Decks.refused(p, pos, to)) return false;
        if (pos.equals(body.get().beside())) recall(body.get(), p.serverLevel(), pos); // there is room on the deck now
        if (!DryDock.start(p, p.serverLevel(), pos, owner, dev.primordia.core.voyage.ship.ShipJob.refit(from, to, p.getUUID()))) return false;
        if (crated) Notify.chat(p, Notify.Tone.HINT, "voyage.inside.crated");
        Walks.built(p.server, owner); // a plan from Walk mode is done with
        return true;
    }

    private static boolean refused(ServerPlayer p, java.util.List<FlightCheck.Issue> issues) {
        Optional<FlightCheck.Issue> problem = FlightCheck.error(issues);
        problem.ifPresent(i -> Notify.bar(p, Notify.Tone.DANGER, "voyage.editor.refused", i.text()));
        return problem.isPresent();
    }

    /** One more ship for a player: there must be room in their hangar, and the one that is out must be on this pad. */
    private static boolean buildNew(ServerPlayer p, BlockPos pos, ShipLayout to) {
        Data d = Data.get(p.server);
        if (!mayBuild(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.pad.finish_civilization");
            return false;
        }
        int have = (d.ship(p.getUUID()).isPresent() ? 1 : 0) + d.away.getOrDefault(p.getUUID(), java.util.List.of()).size();
        if (have >= Hangars.slots(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hangar.full", Hangars.slots(p));
            return false;
        }
        Optional<String> stuck = Hangars.stuck(p, pos);
        if (stuck.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, stuck.get());
            return false;
        }
        if (refused(p, FlightCheck.of(to, found(p), ShipLayout.empty(to.name()), FlightCheck.Aboard.NOTHING))) return false;
        if (Decks.refused(p, pos, to)) return false;
        return DryDock.start(p, p.serverLevel(), pos, p.getUUID(), dev.primordia.core.voyage.ship.ShipJob.fresh(to, p.getUUID()));
    }

    /** Fills the tank at a pad or a colony with a Workshop, for free. */
    static void recharge(ServerPlayer p) {
        recharge(p.server, p.getUUID());
    }

    static void recharge(MinecraftServer server, UUID owner) {
        Data d = Data.get(server);
        d.ship(owner).ifPresent(r -> {
            ShipRecord full = r.withHundredths(r.full());
            d.putShip(full);
            findBody(server, full).ifPresent(b -> b.syncEnergy(full.hundredths()));
        });
    }

    /** The record of the ship a player is at the helm of, whoever's it is, else of their own that is out. */
    public static Optional<ShipRecord> flown(ServerPlayer p) {
        Optional<ShipRecord> now = Jumps.piloting(p).flatMap(ShipTools::record);
        return now.isPresent() ? now : Data.get(p.server).ship(p.getUUID());
    }

    /** The live body of a record, if it is loaded anywhere. */
    static Optional<ShipEntity> findBody(MinecraftServer server, ShipRecord r) {
        if (r.body() == null) return Optional.empty();
        for (ServerLevel l : server.getAllLevels())
            if (l.getEntity(r.body()) instanceof ShipEntity s && s.isAlive()) return Optional.of(s);
        return Optional.empty();
    }

    /** Brings a body to a pad. Riders get off first; a body in another dimension is remade at the pad with its cargo. */
    public static void recall(ShipEntity ship, ServerLevel level, BlockPos pos) {
        Docking.apart(ship);
        ship.ejectPassengers();
        if (ship.level() == level) {
            ship.teleportTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
            ship.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            ship.settleAt(pos);
            return;
        }
        Data d = Data.get(level.getServer());
        ShipEntity fresh = SHIP.get().create(level);
        if (fresh == null || ship.owner() == null) return;
        ShipRecord r = d.ship(ship.owner()).orElseThrow().withBody(fresh.getUUID());
        fresh.setUp(r.design(), ship.owner(), r.generation());
        fresh.hurtLike(ship);
        fresh.sharePower(ship.power());
        for (int i = 0; i < ship.bay().getContainerSize(); i++) fresh.bay().setItem(i, ship.bay().removeItemNoUpdate(i));
        fresh.moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, ship.getYRot(), 0);
        ship.discard();
        d.putShip(r);
        level.addFreshEntity(fresh);
        fresh.settleAt(pos);
    }

    static boolean stale(MinecraftServer server, ShipEntity s) {
        if (s.owner() == null) return false;
        return Data.get(server).ship(s.owner()).map(r -> !r.current(s.generation(), s.getUUID())).orElse(true);
    }

    /** Once a second, server side: a pilot who may no longer fly is set down, and a stale copy goes. */
    static void secondTick(ServerLevel level, ShipEntity ship) {
        if (stale(level.getServer(), ship)) {
            ship.ejectPassengers();
            ship.spillBay();
            ship.discard();
            return;
        }
        DryDock.Job job = ship.owner() == null ? null : Data.get(level.getServer()).jobs.get(ship.owner());
        ship.showWork(job == null ? null : job.job);
        ShipTools.record(ship).filter(r -> r.crippled() != ship.crippled()).ifPresent(r -> Data.get(level.getServer()).putShip(r.withCrippled(ship.crippled())));
        if (job != null) return;
        if (ship.getControllingPassenger() instanceof ServerPlayer p && !Hangars.mayFly(p, ship)) ship.reseat();
        Jumps.shipSecond(ship);
        ShipTools.second(level, ship);
        ship.syncLoad(Specimens.used(ship));
        fittings(level, ship);
        Outposts.shipSecond(level, ship);
        if (ship.getHealth() < ship.getMaxHealth() && ShipTools.atDock(level, ship)) mend(ship);
        Crews.second(level, ship);
        Tows.second(level, ship);
    }

    /** A dock mends a ship, a second's worth, and says so at the start and at the end. */
    private static void mend(ShipEntity ship) {
        boolean first = !ship.mending;
        ship.mending = true;
        ship.heal((float) (ship.getMaxHealth() * ShipRules.DOCK_MENDS));
        if (ship.crippled() && !ShipRules.stillCrippled(ship.getHealth() / ship.getMaxHealth())) {
            ship.fit();
            tellAboard(ship, Notify.Tone.NEWS, "voyage.ship.fit", ship.design().name());
        }
        boolean whole = ship.getHealth() >= ship.getMaxHealth();
        if (whole) {
            ship.mending = false;
            ship.paidMending(false);
        }
        if ((first || whole) && ship.getServer().getPlayerList().getPlayer(ship.owner()) instanceof ServerPlayer p && p.level() == ship.level() && p.distanceToSqr(ship) < 48 * 48)
            Notify.bar(p, Notify.Tone.NEWS, whole ? "voyage.ship.mended" : "voyage.ship.mending", ship.design().name());
    }

    /** What the two mounts do, once a second. */
    static void fittings(ServerLevel level, ShipEntity ship) {
        ShipLayout d = ship.design();
        if (d.has(ShipPart.FLOODLIGHT))
            for (Entity e : ship.getPassengers())
                if (e instanceof LivingEntity l) l.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.NIGHT_VISION, 320, 0, true, false, false));
        if (d.has(ShipPart.CARGO_MAGNET) && ship.stats().rows() > 0)
            for (net.minecraft.world.entity.item.ItemEntity it : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    ship.getBoundingBox().inflate(ShipRules.MAGNET_REACH), e -> e.isAlive() && !e.hasPickUpDelay())) {
                ItemStack left = ship.stow(it.getItem());
                if (left.isEmpty()) it.discard();
                else it.setItem(left);
            }
        if (d.has(ShipPart.FUEL_SCOOP) && ship.owner() != null && ship.getControllingPassenger() != null && (ship.getY() >= ShipRules.SCOOP_ALTITUDE || dev.primordia.neoforge.voyage.space.Deep.is(level))) {
            Data data = Data.get(level.getServer());
            Optional<ShipRecord> r = data.ship(ship.owner());
            // An ion storm charges the scoop: it fills twice as fast.
            if (Voids.active(level, dev.primordia.core.voyage.VoidRules.Event.ION_STORM)) ship.scooped++;
            if (r.isPresent() && r.get().energy() < r.get().stats().tank() && ++ship.scooped >= ShipRules.SCOOP_SECONDS) {
                ship.scooped = 0;
                data.putShip(r.get().withEnergy(r.get().energy() + 1));
                if (ship.getControllingPassenger() instanceof ServerPlayer pilot)
                    Notify.bar(pilot, Notify.Tone.NEWS, "voyage.ship.scooped", r.get().energy() + 1, r.get().stats().tank());
            }
        }
    }

    /** Says something to everyone in a ship's seats and rooms, and to its owner wherever they are. */
    static void tellAboard(ShipEntity ship, Notify.Tone tone, String key, Object... args) {
        java.util.Set<ServerPlayer> all = new java.util.LinkedHashSet<>(Rides.inside(ship));
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer p) all.add(p);
        if (ship.owner() != null && ship.getServer().getPlayerList().getPlayer(ship.owner()) instanceof ServerPlayer owner) all.add(owner);
        for (ServerPlayer p : all) Notify.chat(p, tone, key, args);
    }

    /**
     * A ship's hull is gone: it is crippled where it is, with everyone and everything aboard, until a dock mends it. Whoever
     * did it is told so.
     */
    static void crippled(ServerLevel level, ShipEntity ship, net.minecraft.world.damagesource.DamageSource by) {
        ship.cripple(1);
        ShipTools.letGoAll(ship);
        ShipTools.record(ship).ifPresent(r -> Data.get(level.getServer()).putShip(r.withCrippled(true)));
        level.sendParticles(ParticleTypes.EXPLOSION, ship.getX(), ship.getY() + 0.5, ship.getZ(), 4, 0.8, 0.4, 0.8, 0);
        level.playSound(null, ship.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.VEHICLE_WRECK.get(), SoundSource.PLAYERS, 1, 0.8f);
        tellAboard(ship, Notify.Tone.DANGER, "voyage.ship.crippled", ship.design().name());
        if (by.getEntity() instanceof ServerPlayer p && !p.getUUID().equals(ship.owner())) Notify.chat(p, Notify.Tone.NEWS, "voyage.ship.crippled_by_you", ship.design().name());
    }

    // ---- words ------------------------------------------------------------------------------------------------

    static String describe(Map<String, Integer> cost) {
        StringBuilder b = new StringBuilder();
        for (var e : cost.entrySet()) {
            if (b.length() > 0) b.append(", ");
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey()));
            b.append(e.getValue()).append(' ').append(new ItemStack(item).getHoverName().getString());
        }
        return b.toString();
    }

    static String dim(Level level) {
        return level.dimension().location().toString();
    }

    // ---- the Launch Pad block ---------------------------------------------------------------------------------

    /**
     * The Launch Pad: crafted from the Star Core, placed on your town's land. A low plate; the ship rests on top.
     */
    public static class LaunchPadBlock extends Block {
        public static final MapCodec<LaunchPadBlock> CODEC = simpleCodec(LaunchPadBlock::new);
        static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);

        public LaunchPadBlock(Properties props) {
            super(props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Nullable
        @Override
        public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            if (ctx.getPlayer() instanceof ServerPlayer p && ctx.getLevel() instanceof ServerLevel) {
                var no = padRefusal(p, ctx.getLevel(), ctx.getClickedPos());
                if (no.isPresent()) {
                    Notify.bar(p, Notify.Tone.DANGER, refusalKey(no.get()));
                    return null;
                }
                Town t = town(p).orElseThrow();
                if (!dev.primordia.neoforge.civ.Roles.check(p, t, dev.primordia.core.civ.TownRoles.Act.LEAD)) return null; // it is for the whole town
                var war = dev.primordia.neoforge.civ.war.TownWars.padWarning(p, t);
                if (war.isPresent()) {
                    Notify.alert(p, war.get());
                    return null;
                }
                var conquest = dev.primordia.neoforge.civ.rival.ConquestTowns.padRefusal(p, t);
                if (conquest.isPresent()) {
                    Notify.alert(p, conquest.get());
                    return null;
                }
            }
            return super.getStateForPlacement(ctx);
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
            super.setPlacedBy(level, pos, state, by, stack);
            if (by instanceof ServerPlayer p && level instanceof ServerLevel sl) padPlaced(p, sl, pos);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            if (!state.is(next.getBlock()) && level instanceof ServerLevel sl) padRemoved(sl.getServer(), level, pos);
            super.onRemove(state, level, pos, next, moved);
        }

        @Override
        protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                                      net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
            if (!stack.is(ShipPlans.PLAN.get())) return super.useItemOn(stack, state, level, pos, player, hand, hit);
            if (player instanceof ServerPlayer p) ShipPlans.usedOnPad(p, pos, stack);
            return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl && p.distanceToSqr(pos.getCenter()) <= REACH * REACH)
                usePad(p, sl, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Places a Launch Pad as a player would: the refusal if any, else the block and the act. */
    public static Optional<VoyageRules.PadRefusal> forTestsPlacePad(ServerPlayer p, ServerLevel level, BlockPos pos) {
        var no = padRefusal(p, level, pos);
        if (no.isPresent()) return no;
        level.setBlockAndUpdate(pos, LAUNCH_PAD.get().defaultBlockState());
        p.teleportTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 2.5); // whoever places it stands by it
        padPlaced(p, level, pos);
        return Optional.empty();
    }

    /** A ship of this design in the air: this player's, with its record, or nobody's (null). */
    public static ShipEntity forTestsShip(ServerLevel level, @Nullable ServerPlayer owner, ShipLayout design, BlockPos at) {
        ShipEntity s = SHIP.get().create(level);
        if (owner != null) {
            ShipRecord r = ShipRecord.fresh(owner.getUUID(), design).withBody(s.getUUID());
            Data.get(level.getServer()).putShip(r);
            s.setUp(design, r.owner(), r.generation());
        } else s.setUp(design, null, 0);
        s.setNoGravity(true);
        s.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(s);
        return s;
    }

    public static void forTestsSecond(ServerLevel level, ShipEntity ship) {
        secondTick(level, ship);
    }

    public static void forTestsUsePad(ServerPlayer p, ServerLevel level, BlockPos pos) {
        usePad(p, level, pos);
    }

    /** The current body, made again in place if a test world dropped it (mock players don't hold chunks loaded). */
    public static ShipEntity forTestsBodyOrRemake(ServerPlayer p, ServerLevel level, BlockPos at) {
        Optional<ShipEntity> found = forTestsBody(p);
        if (found.isPresent()) return found.get();
        ShipRecord r = Data.get(p.server).ship(p.getUUID()).orElseThrow();
        ShipEntity s = SHIP.get().create(level);
        s.setUUID(r.body());
        s.setUp(r.design(), p.getUUID(), r.generation());
        s.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        level.addFreshEntity(s);
        return s;
    }

    public static Optional<ShipEntity> forTestsBody(ServerPlayer p) {
        return Data.get(p.server).ship(p.getUUID()).flatMap(r -> findBody(p.server, r));
    }

    public static Optional<String> forTestsBoardRefusal(ServerPlayer p, ShipEntity ship) {
        return boardRefusal(p, ship);
    }

    /** Clears a town's pad and the players' ship records, so tests start clean. */
    /** Records a town's pad without placing the block. */
    public static void forTestsSetPad(ServerLevel level, UUID town, BlockPos at) {
        Data.get(level.getServer()).setPad(town, new Site(dim(level), at));
    }

    public static void forTestsForget(MinecraftServer server, UUID town, java.util.Collection<UUID> players) {
        Data d = Data.get(server);
        d.clearPad(town);
        for (UUID u : players) if (d.ships.remove(u) != null | d.specimens.remove(u) != null | d.away.remove(u) != null | d.jobs.remove(u) != null) d.setDirty();
    }

    /** Brings the player's ship to a spot in any world, as a pad's recall does, and returns the body there. */
    public static ShipEntity forTestsRecall(ServerPlayer p, ServerLevel level, BlockPos pos) {
        recall(forTestsBody(p).orElseThrow(), level, pos);
        return forTestsBody(p).orElseThrow();
    }

    /** Whether the dry dock has a job on this owner's ship. */
    public static boolean forTestsJob(MinecraftServer server, UUID owner) {
        return Data.get(server).jobs.containsKey(owner);
    }

    /** The saved data written out and read back, as a server restart would. */
    public static Data forTestsReload(MinecraftServer server) {
        return Data.load(Data.get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
    }

    public static ShipEntity forTestsStaleCopy(ServerLevel level, ShipEntity of) {
        ShipEntity copy = SHIP.get().create(level);
        copy.setUp(of.design(), of.owner(), of.generation() - 1);
        copy.moveTo(of.getX(), of.getY(), of.getZ());
        return copy;
    }

    // ---- saved state ------------------------------------------------------------------------------------------

    /** Where a pad stands. */
    public record Site(String dim, BlockPos pos) {}

    /** World data {@code primordia_voyage}: each town's Launch Pad, and each player's ship record. */
    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Site> pads = new LinkedHashMap<>();
        /** The ship each player has out. The rest of their ships are in {@link #away}. */
        final Map<UUID, ShipRecord> ships = new HashMap<>();
        /** Each player's ships in the hangar, in their order. */
        final Map<UUID, java.util.List<Hangars.Stowed>> away = new HashMap<>();
        /** What the dry docks are building, by the owner of the ship. */
        final Map<UUID, DryDock.Job> jobs = new LinkedHashMap<>();
        /** Each player's Landing Beacon on each planet. */
        final Map<UUID, Map<String, BlockPos>> beacons = new HashMap<>();
        /** Every plot with a ship's inside: whose ship it is, and where that ship was last seen. */
        final Map<Integer, Interiors.Plot> plots = new java.util.TreeMap<>();
        /** What each plot's rooms keep beside their blocks: lockers, the larder, the log of changes (RoomStore). */
        final Map<Integer, RoomStore> rooms = new java.util.TreeMap<>();

        /** What came back from a locker its player could no longer open, waiting for them to be online (Lockers.handBack). */
        final Map<UUID, java.util.List<ItemStack>> returns = new LinkedHashMap<>();

        /** Each player's Ledger (Ledgers): what posts and colonies held when they were last there. */
        final Map<UUID, dev.primordia.core.voyage.Ledger> ledgers = new LinkedHashMap<>();

        /** What waits for a player whose locker was taken back while they were away. */
        public java.util.List<ItemStack> returns(UUID who) {
            return returns.getOrDefault(who, new java.util.ArrayList<>());
        }

        /** A plot's room store, made the first time it is asked for. */
        public RoomStore rooms(int plot) {
            return rooms.computeIfAbsent(plot, k -> new RoomStore());
        }
        /** The last plot given out. They are never used again. */
        int lastPlot;
        /** The Kiln once it is lit, and each team's Kindling (Spore parity C1). */
        final Kiln.Record kiln = new Kiln.Record();
        /** Each team's relics (Spore parity C2). */
        final RelicHunt.Record relics = new RelicHunt.Record();
        /** Broken planets, and what keeps one from being broken. */
        final WorldBreaker.Record breaker = new WorldBreaker.Record();
        /** Where each pilot stands with their first flights ({@link StoryFlights}); none for one who began before there were any. */
        final Map<UUID, dev.primordia.core.voyage.FirstFlights.State> flights = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_voyage");
        }

        public Optional<Site> pad(UUID town) {
            return Optional.ofNullable(pads.get(town));
        }

        public void setPad(UUID town, Site s) {
            pads.put(town, s);
            setDirty();
        }

        void clearPad(UUID town) {
            if (pads.remove(town) != null) setDirty();
        }

        Optional<UUID> townOfPad(String dim, BlockPos pos) {
            for (var e : pads.entrySet()) if (e.getValue().dim().equals(dim) && e.getValue().pos().equals(pos)) return Optional.of(e.getKey());
            return Optional.empty();
        }

        /** The ship a player has out. */
        public Optional<dev.primordia.core.voyage.FirstFlights.State> forTestsFlight(UUID player) {
            return Optional.ofNullable(flights.get(player));
        }

        /** The plots of players' ships, for tests. */
        public java.util.Set<Integer> forTestsPlots() {
            return java.util.Set.copyOf(plots.keySet());
        }

        public Optional<ShipRecord> ship(UUID player) {
            return Optional.ofNullable(ships.get(player));
        }

        public void putShip(ShipRecord r) {
            ships.put(r.owner(), r);
            setDirty();
        }

        /** The creatures aboard each player's ship, in the order they were lifted. */
        final Map<UUID, java.util.List<Specimens.Specimen>> specimens = new HashMap<>();

        public java.util.List<Specimens.Specimen> specimens(UUID player) {
            return java.util.List.copyOf(specimens.getOrDefault(player, java.util.List.of()));
        }

        void addSpecimen(UUID player, Specimens.Specimen s) {
            specimens.computeIfAbsent(player, k -> new java.util.ArrayList<>()).add(s);
            setDirty();
        }

        void takeSpecimen(UUID player, UUID creature) {
            var list = specimens.get(player);
            if (list != null && list.removeIf(s -> s.id().equals(creature))) setDirty();
        }

        public Optional<BlockPos> beacon(UUID player, String dim) {
            return Optional.ofNullable(beacons.getOrDefault(player, Map.of()).get(dim));
        }

        void setBeacon(UUID player, String dim, BlockPos pos) {
            beacons.computeIfAbsent(player, k -> new HashMap<>()).put(dim, pos);
            setDirty();
        }

        /** The last ships each player brought down, the newest last ({@link dev.primordia.core.voyage.ship.Trophies}). A save from before there were plates has none. */
        final Map<UUID, java.util.List<dev.primordia.core.voyage.ship.Trophies.Thing>> beaten = new HashMap<>();

        public java.util.List<dev.primordia.core.voyage.ship.Trophies.Thing> beaten(UUID player) {
            return java.util.List.copyOf(beaten.getOrDefault(player, java.util.List.of()));
        }

        void addBeaten(UUID player, dev.primordia.core.voyage.ship.Trophies.Thing plate) {
            var all = beaten.computeIfAbsent(player, k -> new java.util.ArrayList<>());
            all.add(plate);
            while (all.size() > dev.primordia.core.voyage.ship.Trophies.PLATES) all.removeFirst();
            setDirty();
        }

        /** The drive parts a player has found ("ring2" to "ring5"). */
        final Map<UUID, java.util.Set<String>> drives = new HashMap<>();
        /** Every planet's climate, by planet id. */
        final Map<String, Climates.World> climates = new LinkedHashMap<>();
        /** Each town's outposts, by {@link dev.primordia.core.voyage.Outpost#key}: the planet's id for the first there. */
        final Map<UUID, Map<String, dev.primordia.core.voyage.Outpost>> outposts = new LinkedHashMap<>();
        /** Where each colony's Uber Turret stands, by the colony's key in {@link Climates#landKey}. */
        final Map<String, BlockPos> turrets = new java.util.TreeMap<>();
        /** Each colony's cargo link, by town and colony like {@link #turrets}. A colony with none isn't here. */
        private final Map<String, dev.primordia.core.voyage.CargoLink> cargo = new java.util.TreeMap<>();
        /** The giant an Enlarger last made on each world, by dimension. */
        final Map<String, CreatureTools.Enlarged> enlarged = new java.util.TreeMap<>();
        /** Which towns have set a planet's own species down there again, by planet|species: no other town ends it. */
        final Map<String, java.util.Set<UUID>> setDown = new java.util.TreeMap<>();
        /** Cheers and fireworks each people has had of each town today, by town|people|tool, and that day. */
        final Map<String, Integer> cheers = new java.util.TreeMap<>();
        long cheersDay;

        public void forTestsNewDay() {
            cheers.clear();
        }

        void setDown(@Nullable String planet, String species, UUID town) {
            if (planet != null && !planet.isEmpty() && setDown.computeIfAbsent(planet + "|" + species, k -> new java.util.LinkedHashSet<>()).add(town)) setDirty();
        }

        /** Counts one more cheer today, unless there have been that many. */
        public boolean cheer(String who, long day, int most) {
            if (day != cheersDay) cheers.clear();
            cheersDay = day;
            if (cheers.getOrDefault(who, 0) >= most) return false;
            cheers.merge(who, 1, Integer::sum);
            setDirty();
            return true;
        }

        /** Deck plates each town has had for nothing ({@link Decks}). */
        final Map<UUID, Integer> plates = new HashMap<>();
        /** What the colony routes have brought each town and its pad hasn't yet put in a chest, by item id. */
        final Map<UUID, Map<String, Integer>> depots = new HashMap<>();

        public Map<String, dev.primordia.core.voyage.Outpost> outposts(UUID town) {
            return java.util.Collections.unmodifiableMap(outposts.getOrDefault(town, Map.of()));
        }

        public java.util.List<dev.primordia.core.voyage.Outpost> allOutposts() {
            java.util.List<dev.primordia.core.voyage.Outpost> out = new java.util.ArrayList<>();
            for (var m : outposts.values()) out.addAll(m.values());
            return out;
        }

        public void putOutpost(dev.primordia.core.voyage.Outpost o) {
            outposts.computeIfAbsent(o.town(), k -> new LinkedHashMap<>()).put(o.key(), o);
            setDirty();
        }

        public void forTestsRemoveOutpost(UUID town, String planet) {
            removeOutpost(town, planet);
        }

        public dev.primordia.core.voyage.CargoLink cargo(UUID town, String colony) {
            return cargo.getOrDefault(town + "|" + colony, dev.primordia.core.voyage.CargoLink.NONE);
        }

        void putCargo(UUID town, String colony, dev.primordia.core.voyage.CargoLink link) {
            if (link.empty()) cargo.remove(town + "|" + colony);
            else cargo.put(town + "|" + colony, link);
            setDirty();
        }

        void removeOutpost(UUID town, String planet) {
            CargoLinks.gone(this, town, planet);
            Map<String, dev.primordia.core.voyage.Outpost> m = outposts.get(town);
            if (m != null && m.remove(planet) != null) setDirty();
            turrets.remove(town + "|" + planet);
        }

        public Map<String, Integer> depot(UUID town) {
            return java.util.Collections.unmodifiableMap(depots.getOrDefault(town, Map.of()));
        }

        void addDepot(UUID town, String item, int n) {
            Map<String, Integer> m = depots.computeIfAbsent(town, k -> new LinkedHashMap<>());
            int next = m.getOrDefault(item, 0) + n;
            if (next <= 0) m.remove(item);
            else m.put(item, next);
            setDirty();
        }

        public java.util.Set<String> drives(UUID player) {
            return java.util.Set.copyOf(drives.getOrDefault(player, java.util.Set.of()));
        }

        /**
         * The plans being built in Walk mode, or kept from it, by the owner of the ship (the one that is out), as share codes
         * ({@link Walks}), and for each the ship as built that it was planned on ({@link #planFor}). A plan belongs to that ship
         * as it stands: once another ship is out, or this one was rebuilt some other way, the plan is gone. Kept over a restart:
         * an older save has none.
         */
        final Map<UUID, String> plans = new HashMap<>();
        final Map<UUID, String> planFor = new HashMap<>();

        Optional<ShipLayout> plan(UUID owner) {
            String code = plans.get(owner);
            if (code == null) return Optional.empty();
            String built = ship(owner).map(r -> r.design().encode()).orElse(null);
            Optional<ShipLayout> plan = built != null && built.equals(planFor.get(owner)) ? ShipLayout.decode(code) : Optional.empty();
            if (plan.isEmpty()) { // planned on a ship that is no longer the one out, or no longer as it was
                plans.remove(owner);
                planFor.remove(owner);
                setDirty();
            }
            return plan;
        }

        /** @return whether the plan changed */
        boolean plan(UUID owner, Optional<ShipLayout> plan) {
            String built = ship(owner).map(r -> r.design().encode()).orElse(null);
            String now = built == null ? null : plan.map(ShipLayout::encode).orElse(null);
            if (java.util.Objects.equals(now, plans.get(owner)) && (now == null || built.equals(planFor.get(owner)))) return false;
            if (now == null) {
                plans.remove(owner);
                planFor.remove(owner);
            } else {
                plans.put(owner, now);
                planFor.put(owner, built);
            }
            setDirty();
            return true;
        }

        /** What each player has learnt of the Shipyard ({@link ShipLessons}). */
        final Map<UUID, java.util.Set<String>> learnt = new HashMap<>();

        java.util.Set<String> learnt(UUID player) {
            return java.util.Set.copyOf(learnt.getOrDefault(player, java.util.Set.of()));
        }

        void learnt(UUID player, java.util.Set<String> now) {
            if (now.equals(learnt.put(player, java.util.Set.copyOf(now)))) return;
            setDirty();
        }

        public void forTestsForgetDrives(UUID player) {
            if (drives.remove(player) != null) setDirty();
        }

        public void addDrive(UUID player, String drive) {
            if (drives.computeIfAbsent(player, k -> new java.util.HashSet<>()).add(drive)) setDirty();
        }

        /** Each player's firsts on each planet ({@link dev.primordia.core.voyage.SurveyRules}), by planet id. */
        final Map<UUID, Map<String, java.util.Set<String>>> firsts = new HashMap<>();
        /** Where each planet's Waymark was built, by planet id. */
        final Map<String, Site> waymarks = new LinkedHashMap<>();

        public java.util.Set<String> firsts(UUID player, String planet) {
            return java.util.Set.copyOf(firsts.getOrDefault(player, Map.of()).getOrDefault(planet, java.util.Set.of()));
        }

        /** The planets a player has any first on, in the order they were reached. */
        public java.util.List<String> planetsOf(UUID player) {
            return java.util.List.copyOf(firsts.getOrDefault(player, Map.of()).keySet());
        }

        /** Records a first. True if it is new. */
        boolean addFirst(UUID player, String planet, String first) {
            boolean added = firsts.computeIfAbsent(player, k -> new LinkedHashMap<>()).computeIfAbsent(planet, k -> new java.util.LinkedHashSet<>()).add(first);
            if (added) setDirty();
            return added;
        }

        /**
         * What each team has done with each planet's finds ({@link dev.primordia.core.voyage.FindRules}), by team id
         * (a town's, or a player's with none) and planet id. A save from before there were any has none.
         */
        final Map<UUID, Map<String, java.util.Set<String>>> teamFinds = new HashMap<>();
        /** Until when each team's beacon on each planet is lit, in game ticks. */
        final Map<UUID, Map<String, Long>> findsLit = new HashMap<>();

        /** All a team has done at finds, by planet. */
        Map<String, java.util.Set<String>> teamFinds(UUID team) {
            return java.util.Collections.unmodifiableMap(teamFinds.getOrDefault(team, Map.of()));
        }

        public java.util.Set<String> teamFinds(UUID team, String planet) {
            return java.util.Set.copyOf(teamFinds.getOrDefault(team, Map.of()).getOrDefault(planet, java.util.Set.of()));
        }

        /** Records what a team did with a find. True if it is new. */
        boolean addTeamFind(UUID team, String planet, String what) {
            boolean added = teamFinds.computeIfAbsent(team, k -> new LinkedHashMap<>()).computeIfAbsent(planet, k -> new java.util.LinkedHashSet<>()).add(what);
            if (added) setDirty();
            return added;
        }

        public long litUntil(UUID team, String planet) {
            return findsLit.getOrDefault(team, Map.of()).getOrDefault(planet, 0L);
        }

        void light(UUID team, String planet, long until) {
            findsLit.computeIfAbsent(team, k -> new HashMap<>()).put(planet, until);
            setDirty();
        }

        /** The chunks whose small find each player has taken ({@link Underfoot}), by planet id: one lies in a chunk at most. A save from before there were any has none. */
        final Map<UUID, Map<String, it.unimi.dsi.fastutil.longs.LongSet>> smallTaken = new HashMap<>();

        it.unimi.dsi.fastutil.longs.LongSet smallTaken(UUID player, String planet) {
            return smallTaken.getOrDefault(player, Map.of()).getOrDefault(planet, it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET);
        }

        /** Records a small find as a player's. True if it is new. */
        boolean takeSmall(UUID player, String planet, long chunk) {
            boolean added = smallTaken.computeIfAbsent(player, k -> new HashMap<>()).computeIfAbsent(planet, k -> new it.unimi.dsi.fastutil.longs.LongOpenHashSet()).add(chunk);
            if (added) setDirty();
            return added;
        }

        /** The world day the roaming giant of a planet last fell, by planet id ({@link PlanetGiants}). A save from before they roamed has none. */
        final Map<String, Long> giantsFell = new HashMap<>();

        /** The day a planet's giant last fell, or -1. */
        public long giantFellOn(String planet) {
            return giantsFell.getOrDefault(planet, -1L);
        }

        /** @param day the world day, or below zero to forget that it fell */
        void giantFell(String planet, long day) {
            if (day < 0) giantsFell.remove(planet);
            else giantsFell.put(planet, day);
            setDirty();
        }

        public Optional<Site> waymark(String planet) {
            return Optional.ofNullable(waymarks.get(planet));
        }

        void setWaymark(String planet, Site s) {
            waymarks.put(planet, s);
            setDirty();
        }

        Optional<String> planetOfWaymark(String dim, BlockPos pos) {
            for (var e : waymarks.entrySet()) if (e.getValue().dim().equals(dim) && e.getValue().pos().equals(pos)) return Optional.of(e.getKey());
            return Optional.empty();
        }

        Optional<UUID> beaconOwner(String dim, BlockPos pos) {
            for (var e : beacons.entrySet()) if (pos.equals(e.getValue().get(dim))) return Optional.of(e.getKey());
            return Optional.empty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag bl = new ListTag();
            beacons.forEach((player, m) -> m.forEach((dim, pos) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Player", player);
                e.putString("Dim", dim);
                e.putLong("Pos", pos.asLong());
                bl.add(e);
            }));
            tag.put("Beacons", bl);
            ListTag fl = new ListTag();
            firsts.forEach((player, m) -> m.forEach((planet, set) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Player", player);
                e.putString("Planet", planet);
                ListTag l = new ListTag();
                for (String x : set) l.add(net.minecraft.nbt.StringTag.valueOf(x));
                e.put("Firsts", l);
                fl.add(e);
            }));
            tag.put("Firsts", fl);
            ListTag tf = new ListTag();
            teamFinds.forEach((team, m) -> m.forEach((planet, set) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Team", team);
                e.putString("Planet", planet);
                ListTag l = new ListTag();
                for (String x : set) l.add(net.minecraft.nbt.StringTag.valueOf(x));
                e.put("Done", l);
                tf.add(e);
            }));
            tag.put("TeamFinds", tf);
            ListTag small = new ListTag();
            smallTaken.forEach((player, m) -> m.forEach((planet, set) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Player", player);
                e.putString("Planet", planet);
                e.putLongArray("Chunks", set.toLongArray());
                small.add(e);
            }));
            tag.put("SmallTaken", small);
            ListTag lit = new ListTag();
            findsLit.forEach((team, m) -> m.forEach((planet, until) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Team", team);
                e.putString("Planet", planet);
                e.putLong("Until", until);
                lit.add(e);
            }));
            tag.put("FindsLit", lit);
            CompoundTag gf = new CompoundTag();
            giantsFell.forEach(gf::putLong);
            tag.put("GiantsFell", gf);
            CompoundTag wm = new CompoundTag();
            waymarks.forEach((planet, site) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Dim", site.dim());
                e.putLong("Pos", site.pos().asLong());
                wm.put(planet, e);
            });
            tag.put("Waymarks", wm);
            CompoundTag dr = new CompoundTag();
            drives.forEach((player, set) -> {
                ListTag l = new ListTag();
                for (String x : set) l.add(net.minecraft.nbt.StringTag.valueOf(x));
                dr.put(player.toString(), l);
            });
            tag.put("Drives", dr);
            CompoundTag won = new CompoundTag();
            beaten.forEach((player, all) -> {
                ListTag l = new ListTag();
                for (var b : all) {
                    CompoundTag e = new CompoundTag();
                    e.putString("Name", b.name());
                    e.putInt("Colour", b.colour());
                    e.putInt("Day", b.day());
                    l.add(e);
                }
                won.put(player.toString(), l);
            });
            tag.put("Beaten", won);
            CompoundTag known = new CompoundTag();
            learnt.forEach((player, set) -> {
                ListTag l = new ListTag();
                set.stream().sorted().forEach(x -> l.add(net.minecraft.nbt.StringTag.valueOf(x)));
                known.put(player.toString(), l);
            });
            tag.put("Learnt", known);
            CompoundTag p = new CompoundTag();
            pads.forEach((town, s) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Dim", s.dim());
                e.putLong("Pos", s.pos().asLong());
                p.put(town.toString(), e);
            });
            tag.put("Pads", p);
            ListTag list = new ListTag();
            java.util.Set<UUID> owners = new java.util.LinkedHashSet<>(ships.keySet());
            owners.addAll(away.keySet());
            for (UUID owner : owners) {
                CompoundTag e = new CompoundTag();
                ListTag hangar = new ListTag();
                e.putUUID("Owner", owner);
                e.putInt("Out", ships.containsKey(owner) ? 0 : -1); // the ship that is out is written first
                ship(owner).ifPresent(r -> hangar.add(Hangars.write(r, specimens(owner))));
                for (Hangars.Stowed s : away.getOrDefault(owner, java.util.List.of())) hangar.add(Hangars.write(s, reg));
                e.put("Hangar", hangar);
                DryDock.Job job = jobs.get(owner);
                if (job != null) e.put("Job", job.write());
                list.add(e);
            }
            tag.put("Ships", list);
            ListTag ol = new ListTag();
            for (dev.primordia.core.voyage.Outpost o : allOutposts()) ol.add(Outposts.write(o));
            tag.put("Outposts", ol);
            CompoundTag ut = new CompoundTag();
            turrets.forEach((k, at) -> ut.putLong(k, at.asLong()));
            tag.put("UberTurrets", ut);
            if (!breaker.isEmpty()) tag.put("Breaker", breaker.write());
            if (!flights.isEmpty()) {
                CompoundTag fs = new CompoundTag();
                flights.forEach((who, s) -> {
                    CompoundTag x = new CompoundTag();
                    x.putInt("Step", s.step());
                    x.putInt("Done", s.done());
                    x.putString("Place", s.place());
                    x.putInt("Star", s.star());
                    fs.put(who.toString(), x);
                });
                tag.put("Flights", fs);
            }
            if (!enlarged.isEmpty()) {
                CompoundTag en = new CompoundTag();
                enlarged.forEach((k, e) -> {
                    CompoundTag x = new CompoundTag();
                    x.putUUID("Id", e.giant());
                    x.putLong("Day", e.day());
                    x.putBoolean("Dead", e.dead());
                    en.put(k, x);
                });
                tag.put("Enlarged", en);
            }
            if (!setDown.isEmpty()) {
                CompoundTag sd = new CompoundTag();
                setDown.forEach((k, towns) -> {
                    ListTag l = new ListTag();
                    towns.forEach(t -> l.add(net.minecraft.nbt.NbtUtils.createUUID(t)));
                    sd.put(k, l);
                });
                tag.put("SetDown", sd);
            }
            if (!cheers.isEmpty()) {
                CompoundTag ch = new CompoundTag();
                cheers.forEach(ch::putInt);
                tag.put("Cheers", ch);
                tag.putLong("CheersDay", cheersDay);
            }
            tag.put("Climates", Climates.write(climates));
            CompoundTag dp = new CompoundTag();
            depots.forEach((town, m) -> {
                CompoundTag e = new CompoundTag();
                m.forEach(e::putInt);
                if (!m.isEmpty()) dp.put(town.toString(), e);
            });
            tag.put("Depots", dp);
            if (!cargo.isEmpty()) tag.put("CargoLinks", CargoLinks.write(cargo));
            CompoundTag free = new CompoundTag();
            plates.forEach((town, n) -> free.putInt(town.toString(), n));
            tag.put("Plates", free);
            CompoundTag walkPlans = new CompoundTag();
            plans.forEach((owner, code) -> {
                CompoundTag one = new CompoundTag();
                one.putString("Plan", code);
                one.putString("For", planFor.getOrDefault(owner, ""));
                walkPlans.put(owner.toString(), one);
            });
            tag.put("WalkPlans", walkPlans);
            tag.putInt("LastPlot", lastPlot);
            ListTag pl = new ListTag();
            plots.forEach((n, x) -> pl.add(x.write(n)));
            tag.put("Plots", pl);
            ListTag rs = new ListTag();
            rooms.forEach((n, x) -> {
                if (!x.empty()) rs.add(x.write(n, reg));
            });
            tag.put("Rooms", rs);
            ListTag back = new ListTag();
            returns.forEach((who, items) -> {
                ListTag is = new ListTag();
                for (ItemStack st : items) if (!st.isEmpty()) is.add(st.save(reg));
                if (is.isEmpty()) return;
                CompoundTag e = new CompoundTag();
                e.putUUID("Who", who);
                e.put("Items", is);
                back.add(e);
            });
            tag.put("Returns", back);
            ListTag led = new ListTag();
            ledgers.forEach((who, l) -> {
                if (l.lines().isEmpty()) return;
                CompoundTag e = Ledgers.write(l);
                e.putUUID("Who", who);
                led.add(e);
            });
            tag.put("Ledger", led);
            tag.put("Kiln", kiln.write());
            tag.put("Relics", relics.write());
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.VOYAGE);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.VOYAGE);
            Data d = new Data();
            CompoundTag p = tag.getCompound("Pads");
            for (String k : p.getAllKeys()) {
                CompoundTag e = p.getCompound(k);
                d.pads.put(UUID.fromString(k), new Site(e.getString("Dim"), BlockPos.of(e.getLong("Pos"))));
            }
            for (Tag t : tag.getList("Ships", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                UUID owner = e.getUUID("Owner");
                ListTag hangar = e.getList("Hangar", Tag.TAG_COMPOUND);
                for (int i = 0; i < hangar.size(); i++) {
                    if (i != e.getInt("Out")) {
                        d.away.computeIfAbsent(owner, k -> new java.util.ArrayList<>()).add(Hangars.readStowed(owner, hangar.getCompound(i), reg));
                        continue;
                    }
                    d.ships.put(owner, Hangars.readShip(owner, hangar.getCompound(i)));
                    var creatures = Hangars.readCreatures(hangar.getCompound(i));
                    if (!creatures.isEmpty()) d.specimens.put(owner, new java.util.ArrayList<>(creatures));
                }
                if (e.contains("Job")) DryDock.Job.read(e.getCompound("Job")).ifPresent(j -> d.jobs.put(owner, j));
            }
            for (Tag t : tag.getList("Outposts", Tag.TAG_COMPOUND)) Outposts.read((CompoundTag) t).ifPresent(o ->
                    d.outposts.computeIfAbsent(o.town(), k -> new LinkedHashMap<>()).put(o.key(), o));
            CompoundTag ut = tag.getCompound("UberTurrets");
            for (String k : ut.getAllKeys()) d.turrets.put(k, BlockPos.of(ut.getLong(k)));
            d.breaker.read(tag.getCompound("Breaker"));
            CompoundTag fs = tag.getCompound("Flights");
            for (String k : fs.getAllKeys()) {
                CompoundTag x = fs.getCompound(k);
                d.flights.put(UUID.fromString(k), new dev.primordia.core.voyage.FirstFlights.State(x.getInt("Step"), x.getInt("Done"), x.getString("Place"), x.getInt("Star")));
            }
            CompoundTag en = tag.getCompound("Enlarged");
            for (String k : en.getAllKeys())
                if (en.getCompound(k).hasUUID("Id")) d.enlarged.put(k, new CreatureTools.Enlarged(en.getCompound(k).getUUID("Id"), en.getCompound(k).getLong("Day"), en.getCompound(k).getBoolean("Dead")));
            CompoundTag sd = tag.getCompound("SetDown");
            for (String k : sd.getAllKeys())
                for (Tag t : sd.getList(k, Tag.TAG_INT_ARRAY)) d.setDown.computeIfAbsent(k, x -> new java.util.LinkedHashSet<>()).add(net.minecraft.nbt.NbtUtils.loadUUID(t));
            CompoundTag ch = tag.getCompound("Cheers");
            for (String k : ch.getAllKeys()) d.cheers.put(k, ch.getInt(k));
            d.cheersDay = tag.getLong("CheersDay");
            Climates.read(tag.getList("Climates", Tag.TAG_COMPOUND), d.climates);
            CompoundTag dp = tag.getCompound("Depots");
            for (String k : dp.getAllKeys()) {
                Map<String, Integer> m = new LinkedHashMap<>();
                for (String item : dp.getCompound(k).getAllKeys()) m.put(item, dp.getCompound(k).getInt(item));
                d.depots.put(UUID.fromString(k), m);
            }
            CargoLinks.read(tag.getCompound("CargoLinks"), d.cargo);
            CompoundTag walkPlans = tag.getCompound("WalkPlans");
            for (String k : walkPlans.getAllKeys()) {
                try {
                    UUID who = UUID.fromString(k);
                    CompoundTag one = walkPlans.getCompound(k);
                    ShipLayout.decode(one.getString("Plan")).filter(l -> !one.getString("For").isEmpty()).ifPresent(l -> {
                        d.plans.put(who, l.encode());
                        d.planFor.put(who, one.getString("For"));
                    });
                } catch (IllegalArgumentException e) {
                    // Not a player's id: a plan isn't worth losing the rest of the save over.
                }
            }
            CompoundTag free = tag.getCompound("Plates");
            for (String k : free.getAllKeys()) d.plates.put(UUID.fromString(k), free.getInt(k));
            for (Tag t : tag.getList("Plots", Tag.TAG_COMPOUND)) d.plots.put(((CompoundTag) t).getInt("Plot"), Interiors.Plot.read((CompoundTag) t));
            for (Tag t : tag.getList("Rooms", Tag.TAG_COMPOUND)) d.rooms.put(((CompoundTag) t).getInt("Plot"), RoomStore.read((CompoundTag) t, reg));
            for (Tag t : tag.getList("Returns", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                if (!e.hasUUID("Who")) continue;
                java.util.List<ItemStack> items = new java.util.ArrayList<>();
                for (Tag x : e.getList("Items", Tag.TAG_COMPOUND)) ItemStack.parse(reg, x).ifPresent(items::add);
                if (!items.isEmpty()) d.returns.put(e.getUUID("Who"), items);
            }
            for (Tag t : tag.getList("Ledger", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                if (e.hasUUID("Who")) d.ledgers.put(e.getUUID("Who"), Ledgers.read(e));
            }
            d.lastPlot = Math.max(tag.getInt("LastPlot"), d.plots.isEmpty() ? 0 : ((java.util.TreeMap<Integer, Interiors.Plot>) d.plots).lastKey());
            CompoundTag known = tag.getCompound("Learnt");
            for (String k : known.getAllKeys()) {
                java.util.Set<String> all = new java.util.HashSet<>();
                for (Tag x : known.getList(k, Tag.TAG_STRING)) all.add(x.getAsString());
                try {
                    d.learnt.put(UUID.fromString(k), java.util.Set.copyOf(all));
                } catch (IllegalArgumentException e) {
                    // Not a player's id: a lesson isn't worth losing the rest of the save over.
                }
            }
            CompoundTag won = tag.getCompound("Beaten");
            for (String k : won.getAllKeys())
                for (Tag x : won.getList(k, Tag.TAG_COMPOUND)) {
                    CompoundTag e = (CompoundTag) x;
                    d.beaten.computeIfAbsent(UUID.fromString(k), q -> new java.util.ArrayList<>()).add(new dev.primordia.core.voyage.ship.Trophies.Thing(false, e.getString("Name"), e.getInt("Colour"), e.getInt("Day")));
                }
            CompoundTag dr = tag.getCompound("Drives");
            for (String k : dr.getAllKeys())
                for (Tag x : dr.getList(k, Tag.TAG_STRING)) d.drives.computeIfAbsent(UUID.fromString(k), q -> new java.util.HashSet<>()).add(x.getAsString());
            for (Tag t : tag.getList("Firsts", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                var set = d.firsts.computeIfAbsent(e.getUUID("Player"), k -> new LinkedHashMap<>())
                        .computeIfAbsent(e.getString("Planet"), k -> new java.util.LinkedHashSet<>());
                for (Tag x : e.getList("Firsts", Tag.TAG_STRING)) set.add(x.getAsString());
            }
            for (Tag t : tag.getList("TeamFinds", Tag.TAG_COMPOUND)) { // none in saves from before finds did anything
                CompoundTag e = (CompoundTag) t;
                var set = d.teamFinds.computeIfAbsent(e.getUUID("Team"), k -> new LinkedHashMap<>())
                        .computeIfAbsent(e.getString("Planet"), k -> new java.util.LinkedHashSet<>());
                for (Tag x : e.getList("Done", Tag.TAG_STRING)) set.add(x.getAsString());
            }
            for (Tag t : tag.getList("FindsLit", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.findsLit.computeIfAbsent(e.getUUID("Team"), k -> new HashMap<>()).put(e.getString("Planet"), e.getLong("Until"));
            }
            for (Tag t : tag.getList("SmallTaken", Tag.TAG_COMPOUND)) { // none in saves from before there were small finds
                CompoundTag e = (CompoundTag) t;
                d.smallTaken.computeIfAbsent(e.getUUID("Player"), k -> new HashMap<>()).put(e.getString("Planet"), new it.unimi.dsi.fastutil.longs.LongOpenHashSet(e.getLongArray("Chunks")));
            }
            CompoundTag gf = tag.getCompound("GiantsFell");
            for (String k : gf.getAllKeys()) d.giantsFell.put(k, gf.getLong(k));
            CompoundTag wm = tag.getCompound("Waymarks");
            for (String k : wm.getAllKeys()) d.waymarks.put(k, new Site(wm.getCompound(k).getString("Dim"), BlockPos.of(wm.getCompound(k).getLong("Pos"))));
            for (Tag t : tag.getList("Beacons", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.beacons.computeIfAbsent(e.getUUID("Player"), k -> new HashMap<>()).put(e.getString("Dim"), BlockPos.of(e.getLong("Pos")));
            }
            d.kiln.read(tag.getCompound("Kiln"));
            d.relics.read(tag.getCompound("Relics"));
            return d;
        }
    }
}
