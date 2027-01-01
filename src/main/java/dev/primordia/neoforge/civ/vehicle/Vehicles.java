package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.api.event.VehicleEvent;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Civilization vehicles, server side (research 9.6 and 14.3; win-routes 4.3): the Vehicle Workshop, building,
 * the daily upkeep and the limit, the Banner mast's pull, and the siege reports of rams and catapults. The rules are in
 * {@code core.civ.vehicle}.
 *
 * <p>For other systems: {@link #cargoCapacity}, {@link VehicleEntity#hold()} and {@link VehicleEvent}.
 */
public final class Vehicles {
    private Vehicles() {}

    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Primordia.MODID);
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Primordia.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<VehicleEntity>> VEHICLE = ENTITIES.register("vehicle",
            () -> EntityType.Builder.<VehicleEntity>of(VehicleEntity::new, MobCategory.MISC)
                    .sized(1.6f, 1.1f).clientTrackingRange(10).build("vehicle"));
    /** Shows a {@link Wreck}; never saved. */
    public static final DeferredHolder<EntityType<?>, EntityType<WreckEntity>> WRECK = ENTITIES.register("vehicle_wreck",
            () -> EntityType.Builder.<WreckEntity>of(WreckEntity::new, MobCategory.MISC)
                    .sized(2.4f, 1.2f).clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).noSave().noSummon().fireImmune().build("vehicle_wreck"));
    public static final DeferredBlock<VehicleWorkshopBlock> WORKSHOP = BLOCKS.register("vehicle_workshop",
            () -> new VehicleWorkshopBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5f).sound(SoundType.WOOD)));
    public static final DeferredItem<BlockItem> WORKSHOP_ITEM = ITEMS.registerSimpleBlockItem("vehicle_workshop", WORKSHOP);
    /** The same for vehicles of a player's own, with no town. */
    public static final DeferredBlock<VehicleWorkshopBlock> FIELD_WORKSHOP = BLOCKS.register("field_workshop",
            () -> new VehicleWorkshopBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5f).sound(SoundType.WOOD)));
    public static final DeferredItem<BlockItem> FIELD_WORKSHOP_ITEM = ITEMS.registerSimpleBlockItem("field_workshop", FIELD_WORKSHOP);
    public static final DeferredBlock<LoadingPostBlock> LOADING_POST = BLOCKS.register("loading_post",
            () -> new LoadingPostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<BlockItem> LOADING_POST_ITEM = ITEMS.registerSimpleBlockItem("loading_post", LOADING_POST);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<VehicleWorkshopBlockEntity>> WORKSHOP_ENTITY =
            BLOCK_ENTITIES.register("vehicle_workshop", () -> BlockEntityType.Builder.of(VehicleWorkshopBlockEntity::new, WORKSHOP.get(), FIELD_WORKSHOP.get()).build(null));

    /** Ground wheels run full speed on: paths, gravel, stone and rails (data/primordia/tags/block/vehicle_roads.json). */
    public static final TagKey<Block> ROAD = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "vehicle_roads"));

    /** Players stand this close to a Workshop to use it. */
    static final double REACH = 8;

    /** Towns whose vehicle upkeep was short today: their Workshops won't start a build until the next day pays. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> unpaid = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: today's short upkeep, a restart forgives one day

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(VEHICLE.get(), VehicleEntity.createAttributes().build()));
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                e.accept(WORKSHOP_ITEM.get());
                e.accept(FIELD_WORKSHOP_ITEM.get());
                e.accept(LOADING_POST_ITEM.get());
            }
        });
        modBus.addListener(Vehicles::payloads);
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NewDay e) -> newDay(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> {
            unpaid.get().clear();
            Trials.endAll();
            BoltThrowers.clear();
            for (Flight f : flights.get()) f.stone().discard();
            flights.get().clear();
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> {
            tickFlights();
            BoltThrowers.tick();
            Preaching.tick(e.getServer());
            Errands.tick(e.getServer());
            Tows.tick(e.getServer());
            Wrecks.tick(e.getServer());
            Trials.tick(e.getServer());
            LoadingPosts.tick(e.getServer());
            Benches.tick(e.getServer());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) Trials.end(p); // whoever works at a pad is missed by its next tick
        });
        // A stone left over from a crash or a reload has no flight to finish: clear it.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.loadedFromDisk() && e.getEntity().getTags().contains("primordia_catapult_stone")) e.setCanceled(true);
        });
        // On a slope in a low tunnel a rail car's riders pass through the edge of the roof.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) -> {
            if (e.getSource().is(net.minecraft.world.damagesource.DamageTypes.IN_WALL) && e.getEntity().getVehicle() instanceof VehicleEntity v && v.railed()) e.setCanceled(true);
        });
        // Mobs strike a closed cabin and not who sits in it.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent.class, Aboard::struck);
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent.class, Aboard::sleepsOn);
        // Riders sit behind the plating too.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) -> {
            if (e.getEntity().getVehicle() instanceof VehicleEntity v && !(e.getSource().getEntity() != null && v.hasPassenger(e.getSource().getEntity())))
                e.setAmount((float) (e.getAmount() * v.armour(e.getSource())));
        });
    }

    private static void payloads(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(WorkshopPayloads.Open.TYPE, WorkshopPayloads.Open.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.VehicleClient.open(msg));
        r.playToClient(WorkshopPayloads.Bench.TYPE, WorkshopPayloads.Bench.STREAM_CODEC,
                (msg, ctx) -> dev.primordia.neoforge.client.VehicleClient.bench(msg));
        r.playToServer(Aboard.Asked.TYPE, Aboard.Asked.STREAM_CODEC, Aboard.Asked::handle);
        r.playToServer(WorkshopPayloads.Action.TYPE, WorkshopPayloads.Action.STREAM_CODEC, WorkshopPayloads.Action::handle);
    }

    // ---- for other systems ------------------------------------------------------------------------------------

    /** The item slots a vehicle's hold has (0 for no hold, or for anything that isn't a vehicle). */
    public static int cargoCapacity(net.minecraft.world.entity.Entity e) {
        return e instanceof VehicleEntity v ? v.holdSlots() : 0;
    }

    /** Whether a player may board, drive and open this vehicle: a member of its town, for a player's own whoever is with them ({@link Owners#uses}), and anyone for nobody's. */
    public static boolean mayUse(ServerPlayer p, VehicleEntity v) {
        if (v.sortie() != null || v.diggers() || v.trial()) return false;
        return v.keeper() == null || Owners.uses(p.server, p.getUUID(), v.keeper());
    }

    /** Whether a town has a finished Workshop building. */
    public static boolean hasWorkshop(MinecraftServer server, UUID town) {
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town)) if (b.kind() == TownBuilding.WORKSHOP && b.done()) return true;
        return false;
    }

    // ---- the Workshop -----------------------------------------------------------------------------------------

    static final String NO_TOWN = "Vehicles are built for a town. Found a town, or join one, first.";
    static final String NO_WORKSHOP = "Your town needs a finished Workshop building (place one with a Town Blueprint) before this can build.";

    /** Why this player can't use the Workshop, if they can't. */
    public static Optional<String> refusal(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) return Optional.of(NO_TOWN);
        if (!hasWorkshop(p.server, t.get().id())) return Optional.of(NO_WORKSHOP);
        return Optional.empty();
    }

    /** Whether a Field Workshop stands here, which builds a player's own vehicles and not a town's. */
    static boolean field(net.minecraft.world.level.Level level, BlockPos workshop) {
        return level.getBlockState(workshop).is(FIELD_WORKSHOP.get());
    }

    /** Whose vehicles a Workshop here builds and changes for this player: their town's, or at a Field Workshop their own. */
    static UUID keeper(ServerPlayer p, BlockPos workshop) {
        return field(p.level(), workshop) ? p.getUUID() : RivalCities.townOf(p.server, p.getUUID()).orElseThrow().id();
    }

    /** Why this player can't use the Workshop here, if they can't. */
    static Optional<String> refusal(ServerPlayer p, BlockPos workshop) {
        if (!field(p.level(), workshop)) return refusal(p);
        if (dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.PERSONAL_VEHICLES) == 0) return Optional.of(Notify.text("civ.vehicles.own.off").getString());
        boolean there = Stage.order(dev.primordia.neoforge.stage.Stages.holdings(p).furthest()) >= Stage.order(Stage.CIVILIZATION);
        return there || RivalCities.townOf(p.server, p.getUUID()).isPresent() ? Optional.empty() : Optional.of(Notify.text("civ.vehicles.own.stage").getString());
    }

    /** The town of a player whose builders work here: it is that town's land, and the player may build for it. */
    static Optional<Town> buildsHere(ServerPlayer p, ServerLevel level, BlockPos at) {
        return dev.primordia.neoforge.civ.Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD)
                .filter(t -> Claims.ownerAt(p.server, level.dimension(), at).filter(new Claimant(Claimant.SETTLEMENT, t.id())::equals).isPresent());
    }

    /** Whether a Workshop may be set down here with its pad before it; if not, the player is told what is in the way. */
    static boolean mayPlace(ServerPlayer p, ServerLevel level, BlockPos at, Direction facing) {
        dev.primordia.core.civ.vehicle.VehiclePad pad = Pads.of(at, facing);
        Pads.Survey lies = Pads.survey(level, pad);
        if (lies.clear() || buildsHere(p, level, at).filter(t -> Pads.clearable(level, pad, t)).isPresent()) return true;
        Notify.bar(p, Notify.Tone.HINT, "civ.vehicles.pad.no_room", Pads.says(level, lies).orElseThrow());
        return false;
    }

    public static void openWorkshop(ServerPlayer p, BlockPos pos) {
        Optional<String> no = refusal(p, pos);
        if (no.isPresent()) {
            p.displayClientMessage(Component.literal(no.get()).withStyle(ChatFormatting.RED), false);
            return;
        }
        PacketDistributor.sendToPlayer(p, view(p, pos));
    }

    /** The builders are done with a pad: a Workshop screen that is open at it hears so, and what is in the way still. None opens for it. */
    static void cleared(ServerLevel level, BlockPos pos) {
        String says = Pads.blocked(level, pos, null).orElseGet(() -> Notify.text("civ.vehicles.pad.cleared")).getString();
        for (ServerPlayer p : level.players())
            if ((p.distanceToSqr(pos.getCenter()) <= REACH * REACH || dev.primordia.neoforge.civ.Planner.reaches(p, pos)) && refusal(p, pos).isEmpty()) {
                WorkshopPayloads.Open news = view(p, pos, says);
                dev.primordia.neoforge.network.Net.send(p, news);
                if (forTestsCleared != null) forTestsCleared.accept(p, news);
            }
    }

    /** Hears what {@link #cleared} tells whom: a made-up player's game is sent nothing of the mod's. */
    @Nullable public static java.util.function.BiConsumer<ServerPlayer, WorkshopPayloads.Open> forTestsCleared;

    /** Whether a town builds what flies: only one that holds enough cities, its own counted, where the server lets anyone. */
    public static int air(MinecraftServer server, @Nullable UUID town) {
        if (!dev.primordia.neoforge.PrimordiaConfig.CIV_AIR.get()) return WorkshopPayloads.Open.AIR_OFF;
        return town != null && 1 + RivalCityData.get(server).held(town) >= dev.primordia.core.civ.vehicle.VehicleTuning.AIR_CITIES ? WorkshopPayloads.Open.AIR_OPEN : WorkshopPayloads.Open.AIR_LATER;
    }

    /** What the Workshop screen opens with. */
    public static WorkshopPayloads.Open view(ServerPlayer p, BlockPos pos) {
        return view(p, pos, "");
    }

    /** The same, with word of what was just done: a screen that is open takes it, and none opens for it. */
    private static WorkshopPayloads.Open view(ServerPlayer p, BlockPos pos, String says) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null); // a Field Workshop asks for none
        UUID keeper = keeper(p, pos), town = t == null ? null : t.id();
        boolean own = field(p.level(), pos);
        VehicleSavedData data = VehicleSavedData.get(p.server);
        ServerLevel level = (ServerLevel) p.level();
        VehicleEntity on = Pads.on(level, Pads.of(level, pos));
        VehicleDesign start = java.util.stream.Stream.concat(data.garage(p.getUUID()).stream(), data.shelf(town).stream())
                .flatMap(e -> e.design().stream()).findFirst().orElseGet(() -> VehicleDesign.starter(speciesLooks(p)));
        Map<UUID, Integer> built = data.built(keeper);
        boolean leads = t != null && dev.primordia.neoforge.civ.Roles.may(p.server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.LEAD);
        List<WorkshopPayloads.Lost> lost = data.lost(keeper).stream().map(l -> new WorkshopPayloads.Lost(l.id(), l.name(), l.code(), l.day(), l.where(p.server), l.carried(), l.plate().words(), Wrecks.daysLeft(p.server, keeper, l.id()))).toList();
        String building = "";
        int left = 0;
        WorkshopPayloads.Pad pad = new WorkshopPayloads.Pad(Optional.ofNullable(on).filter(v -> keeper.equals(v.keeper())).map(net.minecraft.world.entity.Entity::getUUID),
                Pads.blocked(level, pos, null).map(Component::getString).orElse(""), Pads.inChests(p, pos), Pads.stock(p, keeper), Benches.other(p, pos).orElse(""));
        if (p.level().getBlockEntity(pos) instanceof VehicleWorkshopBlockEntity be && be.building().isPresent()) {
            building = be.building().get().name();
            left = (int) Math.min(Integer.MAX_VALUE, be.remaining(p.level().getGameTime()));
        }
        String status = unpaidToday(p.server, keeper) ? "Vehicle upkeep was short today: no new builds until it is paid." : "";
        return new WorkshopPayloads.Open(pos, start.encode(), cards(data.garage(p.getUUID()), VehicleRules.GARAGE_SIZE, built, e -> true),
                cards(data.shelf(town), VehicleRules.SHELF_SIZE, built, e -> mayChange(p, t, e)), leads, lost, says, building, left, status, mine((ServerLevel) p.level(), pos, keeper), own ? ownFleet(p.server, keeper) : fleet(p.server, keeper), air(p.server, town), pad, own, !own && data.count(keeper, false) + data.count(keeper, true) == 0 && !dev.primordia.neoforge.civ.CivLessons.done(p, dev.primordia.core.civ.CivLesson.VEHICLE), own ? Money.balance(p) : Money.reach(p, keeper), crew(p, t));
    }

    /** The body of whoever takes the other seats: the Workers of the town's people. */
    private static Optional<dev.primordia.core.genome.Genome> crew(ServerPlayer p, Town t) {
        return dev.primordia.neoforge.form.Forms.genome(p).map(g -> t == null ? g : dev.primordia.neoforge.tribe.JobBodyData.of(p.server, t.id()).body(Optional.of(dev.primordia.core.tribe.JobBodies.Plan.WORKER), g));
    }

    private static List<WorkshopPayloads.Card> cards(List<DesignEntry> all, int most, Map<UUID, Integer> built, java.util.function.Predicate<DesignEntry> may) {
        return all.stream().limit(most).map(e -> new WorkshopPayloads.Card(e.id(), e.name(), e.code().length() > VehicleDesign.MAX_CODE ? "" : e.code(), e.author(), e.locked(), may.test(e), built.getOrDefault(e.id(), 0))).toList();
    }

    /** Whether a player may change or delete a design on their town's shelf: their own, or any for who builds for the town, once it isn't locked. */
    private static boolean mayChange(ServerPlayer p, Town t, DesignEntry e) {
        return !e.locked() && (e.by().filter(p.getUUID()::equals).isPresent() || dev.primordia.neoforge.civ.Roles.may(p.server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.BUILD));
    }

    /** What a town has, may have, and builds for less. */
    public static WorkshopPayloads.Fleet fleet(MinecraftServer server, UUID town) {
        VehicleSavedData data = VehicleSavedData.get(server);
        RivalCityData cities = RivalCityData.get(server);
        int held = 0, houses = (int) TownSavedData.get(server).buildings(town).stream().filter(b -> b.kind() == TownBuilding.HOUSE && b.done()).count();
        java.util.EnumSet<FrameStats.Purpose> best = java.util.EnumSet.noneOf(FrameStats.Purpose.class);
        for (UUID id : cities.citiesOf(town)) {
            if (!cities.existing(id, town).map(CityStanding::holds).orElse(false)) continue;
            held++;
            houses += cities.get(id).map(c -> (int) Math.round(Math.max(0, c.count(TownBuilding.HOUSE) + dev.primordia.neoforge.civ.rival.CityPlanning.homes(server, c)) * dev.primordia.neoforge.civ.rival.CityLooks.standing(server, c))).orElse(0);
            cities.get(id).flatMap(c -> FleetRules.speciality(c.trait())).ifPresent(best::add);
        }
        boolean limits = dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.VEHICLE_LIMITS);
        int camps = dev.primordia.neoforge.civ.war.Sieges.assembling(server, town);
        return new WorkshopPayloads.Fleet(data.count(town, VehiclePart.Domain.LAND) + camps, data.count(town, VehiclePart.Domain.SEA), data.count(town, VehiclePart.Domain.AIR), // camps build only what goes on land
                limits ? FleetRules.most(false, held, houses) : -1, limits ? dev.primordia.core.civ.vehicle.FleetTuning.now().most() : -1,
                data.count(town, true), limits ? FleetRules.most(true, held, houses) : -1, best.stream().map(Enum::ordinal).toList());
    }

    /**
     * How many vehicles a town has and may have on land, at sea and in the air, in that order, those that harvest left out; -1 for no limit. While
     * the town can't build what flies ({@link #air}) it may have none. {@link WorkshopPayloads.Fleet#most} is the most of all three together.
     */
    public static Map<VehiclePart.Domain, FleetRules.Limit> limits(MinecraftServer server, UUID town) {
        WorkshopPayloads.Fleet f = fleet(server, town);
        Map<VehiclePart.Domain, FleetRules.Limit> out = new java.util.EnumMap<>(VehiclePart.Domain.class);
        for (VehiclePart.Domain d : FleetRules.KINDS) out.put(d, f.limit(d));
        if (air(server, town) != WorkshopPayloads.Open.AIR_OPEN) out.put(VehiclePart.Domain.AIR, new FleetRules.Limit(f.air(), 0));
        return out;
    }

    /** What a player has of their own and may have: nothing is counted apart, and nothing is cheaper. */
    static WorkshopPayloads.Fleet ownFleet(MinecraftServer server, UUID player) {
        VehicleSavedData data = VehicleSavedData.get(server);
        int have = data.count(player, false) + data.count(player, true), most = dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.PERSONAL_VEHICLES);
        return new WorkshopPayloads.Fleet(have, 0, 0, -1, most, 0, -1, List.of());
    }

    /** Why the town can't have one more vehicle like this, if it can't. */
    public static Optional<net.minecraft.network.chat.MutableComponent> full(MinecraftServer server, UUID town, VehicleDesign d) {
        return fleet(server, town).full(d);
    }

    /** Whether the Workshop can change this vehicle of its town now, or what keeps it from that. */
    public static WorkshopPayloads.Can can(ServerLevel level, BlockPos workshop, VehicleEntity v) {
        if (VehicleSavedData.get(level.getServer()).tow(v.getUUID()).isPresent()) return WorkshopPayloads.Can.TOWED;
        if (v.level() != level || Pads.on(level, Pads.of(level, workshop)) != v) return WorkshopPayloads.Can.AWAY;
        if (v.refitting()) return WorkshopPayloads.Can.IN_WORK;
        if (v.knockedOut()) return WorkshopPayloads.Can.KNOCKED_OUT;
        if (v.aloft()) return WorkshopPayloads.Can.FLYING;
        return v.isVehicle() || v.sortie() != null || v.diggers() ? WorkshopPayloads.Can.ABOARD : WorkshopPayloads.Can.CHANGE;
    }

    /** One of a town's vehicles, or of a player's own, if it is loaded, wherever it is. */
    @Nullable
    static VehicleEntity find(MinecraftServer server, UUID keeper, UUID which) {
        for (ServerLevel l : server.getAllLevels())
            if (l.getEntity(which) instanceof VehicleEntity v && v.isAlive() && keeper.equals(v.keeper())) return v;
        return null;
    }

    /** Every vehicle the town has, for the Workshop's list: those it can change now first, and the nearest of them before the rest. */
    public static List<WorkshopPayloads.Mine> mine(ServerLevel level, BlockPos workshop, UUID town) {
        record Far(WorkshopPayloads.Mine mine, double away) {}
        List<Far> all = new ArrayList<>();
        VehicleSavedData.get(level.getServer()).fleet(town).forEach((id, name) -> {
            VehicleEntity v = find(level.getServer(), town, id);
            all.add(v == null ? new Far(new WorkshopPayloads.Mine(id, name, "", VehicleSavedData.get(level.getServer()).tow(id).isPresent() ? WorkshopPayloads.Can.TOWED : WorkshopPayloads.Can.AWAY, 0, ""), Double.MAX_VALUE)
                    : new Far(new WorkshopPayloads.Mine(id, v.design().name(), v.design().encode(), can(level, workshop, v), v.plate().built(), v.plate().words()), v.level() == level ? v.distanceToSqr(workshop.getCenter()) : Double.MAX_VALUE));
        });
        return all.stream().sorted(java.util.Comparator.comparing((Far f) -> f.mine().can()).thenComparingDouble(Far::away).thenComparing(f -> f.mine().name()))
                .limit(WorkshopPayloads.Mine.MOST).map(Far::mine).toList();
    }

    /** What to say of a vehicle the Workshop can't change now. */
    private static String cant(WorkshopPayloads.Can can) {
        return Notify.text("civ.vehicles.cant_change." + can.name().toLowerCase(java.util.Locale.ROOT)).getString();
    }

    @Nullable
    private static UUID townId(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID()).map(Town::id).orElse(null);
    }

    /** Refits one of the town's vehicles, or of a player's own, to a new design: pays the new parts, then it's off the road for half a build. */
    public static Optional<String> startRefit(ServerPlayer p, BlockPos workshop, UUID town, @Nullable UUID which, VehicleDesign to) {
        if (unpaidToday(p.server, town)) return Optional.of("Vehicle upkeep was short today. Your town needs money in its fund; refits resume tomorrow.");
        VehicleEntity v = which == null ? null : find(p.server, town, which);
        WorkshopPayloads.Can can = v == null ? WorkshopPayloads.Can.AWAY : can((ServerLevel) p.level(), workshop, v);
        if (can != WorkshopPayloads.Can.CHANGE) return Optional.of(cant(can));
        boolean own = field(p.level(), workshop);
        if (own && VehicleRules.armed(to)) return Optional.of(Notify.text("civ.vehicles.own.unarmed").getString());
        List<String> problems = VehicleRules.refitProblems(v.design(), to, air(p.server, own ? townId(p) : town) == WorkshopPayloads.Open.AIR_OPEN);
        if (!problems.isEmpty()) return Optional.of(problems.get(0));
        Optional<String> lacks = Pads.pay(p, workshop, town, VehicleRules.refitCost(v.design(), to));
        if (lacks.isPresent()) return lacks;
        v.setHome(workshop);
        v.startRefit(to, p.level().getGameTime() + VehicleRules.refitTicks(to));
        return Optional.empty();
    }

    /**
     * Sells one of the town's vehicles: it is taken apart, and whoever sold it is handed the difficulty's share of its
     * parts ({@link dev.primordia.neoforge.civ.SellBack}) and all it carried. {@code shown} is the design they were shown.
     */
    public static boolean sell(ServerPlayer p, BlockPos workshop, UUID town, @Nullable UUID which, VehicleDesign shown) {
        boolean own = field(p.level(), workshop);
        var t = own ? Optional.<Town>empty() : dev.primordia.neoforge.civ.TownSavedData.get(p.server).get(town);
        if (own ? !town.equals(p.getUUID()) : t.isEmpty() || !dev.primordia.neoforge.civ.Roles.check(p, t.get(), dev.primordia.core.civ.TownRoles.Act.BUILD)) return false;
        VehicleEntity v = which == null ? null : find(p.server, town, which);
        if (v == null || can((ServerLevel) p.level(), workshop, v) != WorkshopPayloads.Can.CHANGE || !v.design().encode().equals(shown.encode())) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.sell.no_vehicle");
            return false;
        }
        var parts = dev.primordia.neoforge.civ.SellBack.parts(v.design(), dev.primordia.neoforge.civ.SellBack.difficulty(p.server));
        parts.forEach((key, n) -> {
            Item item = representative(key);
            for (int left = n; item != Items.AIR && left > 0; left -= item.getDefaultMaxStackSize())
                net.neoforged.neoforge.items.ItemHandlerHelper.giveItemToPlayer(p, new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
        });
        for (int i = 0; i < v.hold().getContainerSize(); i++) {
            ItemStack s = v.hold().removeItemNoUpdate(i);
            if (!s.isEmpty()) net.neoforged.neoforge.items.ItemHandlerHelper.giveItemToPlayer(p, s);
        }
        for (ItemStack s : v.galley().empty()) net.neoforged.neoforge.items.ItemHandlerHelper.giveItemToPlayer(p, s);
        v.setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE, null);
        p.level().playSound(null, v.blockPosition(), PrimordiaSounds.VEHICLE_CREAK.get(), SoundSource.NEUTRAL, 1f, 0.7f);
        v.discard();
        Owners.tell(p.server, town, "civ.sell.sold_vehicle", p.getGameProfile().getName(), shown.name());
        return true;
    }

    /** The species' colours as a vehicle's starting paint. */
    public static VehicleLooks speciesLooks(Player p) {
        return Forms.genome(p).map(g -> new VehicleLooks(g.paint().base(), g.paint().accent(), true, VehicleLooks.Trim.NONE))
                .orElse(VehicleLooks.DEFAULT);
    }

    public static boolean unpaidToday(MinecraftServer server, UUID town) {
        Long day = unpaid.get().get(town);
        return day != null && day == dev.primordia.neoforge.clock.WorldClock.day(server);
    }

    /** A Workshop screen action. Everything is checked again here. */
    public static void action(ServerPlayer p, BlockPos pos, int action, String encoded, @Nullable UUID which) {
        if (p.distanceToSqr(pos.getCenter()) > REACH * REACH && !dev.primordia.neoforge.civ.Planner.reaches(p, pos)) return;
        if (!(p.level().getBlockEntity(pos) instanceof VehicleWorkshopBlockEntity be)) return;
        Optional<String> no = refusal(p, pos);
        if (no.isPresent()) {
            p.displayClientMessage(Component.literal(no.get()).withStyle(ChatFormatting.RED), false);
            return;
        }
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null); // a Field Workshop asks for none
        boolean own = field(p.level(), pos);
        UUID keeper = keeper(p, pos);
        if (t == null && (action == WorkshopPayloads.Action.LOCK || action == WorkshopPayloads.Action.SHARE)) return;
        if (action == WorkshopPayloads.Action.DELETE || action == WorkshopPayloads.Action.LOCK) {
            if (which != null) dev.primordia.neoforge.network.Net.send(p, view(p, pos, action == WorkshopPayloads.Action.LOCK ? lock(p, t, which) : delete(p, t, which)));
            return;
        }
        if (action == WorkshopPayloads.Action.FORGET) {
            boolean had = which != null && VehicleSavedData.get(p.server).found(keeper, which).isPresent();
            dev.primordia.neoforge.network.Net.send(p, view(p, pos, Notify.text(had ? "civ.vehicles.forgotten" : "civ.vehicles.design_gone").getString()));
            return;
        }
        if (action == WorkshopPayloads.Action.EDIT) {
            Benches.work(p, pos, encoded);
            return;
        }
        if (action == WorkshopPayloads.Action.LEAVE) {
            Benches.leave(p, pos);
            return;
        }
        Optional<String> worker = Benches.other(p, pos);
        if (worker.isPresent() && (action == WorkshopPayloads.Action.BUILD || action == WorkshopPayloads.Action.REFIT || action == WorkshopPayloads.Action.SELL || action == WorkshopPayloads.Action.TOW)) {
            Notify.bar(p, Notify.text("civ.vehicles.worker", worker.get()).withStyle(ChatFormatting.YELLOW));
            return;
        }
        if (action == WorkshopPayloads.Action.TOW) {
            dev.primordia.neoforge.network.Net.send(p, view(p, pos, Tows.call(p, pos, keeper, which).map(s -> Notify.text("civ.vehicles.tow.called", s / 60, String.format(java.util.Locale.ROOT, "%02d", s % 60)).getString(), why -> why)));
            return;
        }
        Optional<VehicleDesign> d = VehicleDesign.decode(encoded);
        if (d.isEmpty()) return;
        if (action == WorkshopPayloads.Action.SELL) {
            sell(p, pos, keeper, which, d.get());
            return;
        }
        List<String> problems = VehicleRules.problems(d.get(), air(p.server, townId(p)) == WorkshopPayloads.Open.AIR_OPEN);
        if (!problems.isEmpty()) {
            p.displayClientMessage(Component.literal(problems.get(0)).withStyle(ChatFormatting.RED), false);
            return;
        }
        if (action == WorkshopPayloads.Action.TRY) {
            Trials.start(p, pos, d.get()).ifPresentOrElse(why -> Notify.bar(p, why.withStyle(ChatFormatting.YELLOW)), () -> Notify.bar(p, Notify.Tone.NEWS, "civ.vehicles.trial.go", dev.primordia.core.civ.vehicle.VehiclePad.TRIAL_SECONDS));
            return;
        }
        VehicleSavedData data = VehicleSavedData.get(p.server);
        if (action == WorkshopPayloads.Action.SAVE) {
            dev.primordia.neoforge.network.Net.send(p, view(p, pos, data.keep(p.getUUID(), entry(p, d.get())).map(b -> Notify.text("civ.vehicles.saved", b.name()))
                    .orElseGet(() -> Notify.text("civ.vehicles.garage_full", VehicleRules.GARAGE_SIZE)).getString()));
            return;
        }
        if (action == WorkshopPayloads.Action.SHARE) {
            dev.primordia.neoforge.network.Net.send(p, view(p, pos, data.share(t.id(), entry(p, d.get())).map(b -> Notify.text("civ.vehicles.shared", b.name()))
                    .orElseGet(() -> Notify.text("civ.vehicles.shelf_full", VehicleRules.SHELF_SIZE)).getString()));
            return;
        }
        if (action == WorkshopPayloads.Action.REPLACE || action == WorkshopPayloads.Action.SWAP) {
            if (which != null) dev.primordia.neoforge.network.Net.send(p, view(p, pos, over(p, t, which, d.get(), action == WorkshopPayloads.Action.SWAP)));
            return;
        }
        if (action == WorkshopPayloads.Action.REFIT) {
            Optional<String> why = startRefit(p, pos, keeper, which, d.get());
            if (why.isPresent()) {
                p.displayClientMessage(Component.literal(why.get()).withStyle(ChatFormatting.RED), false);
                return;
            }
            UUID saved = keep(p, d.get());
            VehicleEntity v = which == null ? null : find(p.server, keeper, which);
            if (v != null) v.refitOf(saved);
            int seconds = Math.max(1, VehicleRules.refitTicks(d.get()) / 20);
            Notify.news(p, Notify.Tone.NEWS, "civ.vehicles.refitting_into_ready_in", d.get().name(), seconds);
            p.level().playSound(null, pos, PrimordiaSounds.WORKSHOP_DESIGN.get(), SoundSource.BLOCKS, 1f, 1f);
            return;
        }
        if (action != WorkshopPayloads.Action.BUILD) return;
        Optional<String> why = startBuild(p, be, keeper, d.get());
        if (why.isPresent()) {
            p.displayClientMessage(Component.literal(why.get()).withStyle(ChatFormatting.RED), false);
            return;
        }
        be.of(keep(p, d.get()), which);
        int seconds = VehicleRules.stats(d.get()).buildTicks() / 20;
        Notify.news(p, Notify.Tone.NEWS, "civ.vehicles.building_ready_in_seconds", d.get().name(), seconds);
        p.level().playSound(null, pos, PrimordiaSounds.WORKSHOP_DESIGN.get(), SoundSource.BLOCKS, 1f, 1f);
    }

    private static DesignEntry entry(ServerPlayer p, VehicleDesign d) {
        return VehicleSavedData.entry(d, p.getGameProfile().getName(), p.getUUID(), dev.primordia.neoforge.clock.WorldClock.day(p.server));
    }

    /**
     * Keeps what a player is having built in their garage, and says so where that isn't under its own name or there is no
     * room. Returns the saved design it is, if there is one.
     */
    @Nullable
    public static UUID keep(ServerPlayer p, VehicleDesign d) {
        VehicleSavedData data = VehicleSavedData.get(p.server);
        Optional<DesignEntry> as = data.keep(p.getUUID(), entry(p, d));
        if (as.isEmpty()) {
            Notify.news(p, Notify.Tone.NOTE, "civ.vehicles.garage_full", VehicleRules.GARAGE_SIZE);
            return RivalCities.townOf(p.server, p.getUUID()).map(t -> data.designOf(p.getUUID(), t.id(), d)).orElse(null);
        }
        if (!as.get().name().equalsIgnoreCase(d.name())) Notify.news(p, Notify.Tone.NEWS, "civ.vehicles.saved_as", d.name(), as.get().name());
        return as.get().id();
    }

    /** A saved design the player may change or delete, or why not. */
    private static com.mojang.datafixers.util.Either<VehicleSavedData.Found, String> open(ServerPlayer p, @Nullable Town t, UUID which) {
        Optional<VehicleSavedData.Found> f = VehicleSavedData.get(p.server).design(p.getUUID(), t == null ? null : t.id(), which);
        if (f.isEmpty()) return com.mojang.datafixers.util.Either.right(Notify.text("civ.vehicles.design_gone").getString());
        DesignEntry e = f.get().entry();
        if (f.get().onShelf() && !mayChange(p, t, e)) return com.mojang.datafixers.util.Either.right(Notify.text(e.locked() ? "civ.vehicles.design_locked" : "civ.vehicles.design_not_yours", e.name()).getString());
        return com.mojang.datafixers.util.Either.left(f.get());
    }

    private static String delete(ServerPlayer p, @Nullable Town t, UUID which) {
        return open(p, t, which).map(f -> {
            VehicleSavedData.get(p.server).delete(f.onShelf(), f.onShelf() ? t.id() : p.getUUID(), which);
            return Notify.text("civ.vehicles.deleted", f.entry().name()).getString();
        }, why -> why);
    }

    /** Puts a design in place of a saved one, or lets that one go to make room for it. */
    private static String over(ServerPlayer p, @Nullable Town t, UUID which, VehicleDesign d, boolean swap) {
        VehicleSavedData data = VehicleSavedData.get(p.server);
        return open(p, t, which).map(f -> {
            UUID owner = f.onShelf() ? t.id() : p.getUUID();
            Optional<DesignEntry> as = swap ? data.swap(f.onShelf(), owner, which, entry(p, d)) : data.replace(f.onShelf(), owner, which, d, dev.primordia.neoforge.clock.WorldClock.day(p.server));
            if (as.isEmpty()) return Notify.text(f.onShelf() ? "civ.vehicles.shelf_full" : "civ.vehicles.garage_full", f.onShelf() ? VehicleRules.SHELF_SIZE : VehicleRules.GARAGE_SIZE).getString();
            return Notify.text(f.onShelf() ? "civ.vehicles.shared" : "civ.vehicles.saved", as.get().name()).getString();
        }, why -> why);
    }

    /** The leader locks a design on the town's shelf, or opens it again. */
    private static String lock(ServerPlayer p, Town t, UUID which) {
        VehicleSavedData data = VehicleSavedData.get(p.server);
        DesignEntry e = data.shelf(t.id()).stream().filter(x -> x.id().equals(which)).findFirst().orElse(null);
        if (e == null) return Notify.text("civ.vehicles.design_gone").getString();
        if (!dev.primordia.neoforge.civ.Roles.may(p.server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.LEAD)) return Notify.text("civ.vehicles.lock_leader").getString();
        data.lock(t.id(), which, !e.locked());
        return Notify.text(e.locked() ? "civ.vehicles.unlocked" : "civ.vehicles.locked", e.name()).getString();
    }

    /** Takes the materials and starts the build, or says why not. At a Field Workshop {@code town} is the player whose own it will be. */
    public static Optional<String> startBuild(ServerPlayer p, VehicleWorkshopBlockEntity be, UUID town, VehicleDesign d) {
        if (be.building().isPresent()) return Optional.of("This Workshop is already building \"" + be.building().get().name() + "\".");
        if (unpaidToday(p.server, town)) return Optional.of("Vehicle upkeep was short today. Your town needs money in its fund; builds resume tomorrow.");
        boolean own = field(p.level(), be.getBlockPos());
        if (own && VehicleRules.armed(d)) return Optional.of(Notify.text("civ.vehicles.own.unarmed").getString());
        WorkshopPayloads.Fleet mine = own ? ownFleet(p.server, town) : null;
        Optional<net.minecraft.network.chat.MutableComponent> full = !own ? full(p.server, town, d) : mine.room() ? Optional.empty() : Optional.of(Notify.text("civ.vehicles.own.limit", mine.vehicles(), mine.most()));
        if (full.isPresent()) return Optional.of(full.get().getString());
        ServerLevel level = p.serverLevel();
        Optional<net.minecraft.network.chat.MutableComponent> blocked = Pads.blocked(level, be.getBlockPos(), null);
        if (blocked.isPresent()) return Optional.of(blocked.get().getString());
        boolean sea = d.layout().vehicle() && FrameStats.domain(d.layout()) == dev.primordia.core.civ.vehicle.VehiclePart.Domain.LAND && Pads.survey(level, Pads.of(level, be.getBlockPos())).water();
        if (sea) return Optional.of(Notify.text("civ.vehicles.pad.over_water").getString());
        int price = p.getAbilities().instabuild ? 0 : FleetRules.price(d, own ? Set.of() : fleet(p.server, town).purposes());
        boolean purse = own || Money.payer(p, town, price).equals(Optional.of(dev.primordia.core.money.Bank.Payer.PURSE));
        if (price > (own ? Money.balance(p) : Money.reach(p, town))) return Optional.of(Notify.text(own ? "civ.vehicles.no_money.own" : "civ.vehicles.no_money", Money.text(price)).getString());
        Optional<String> lacks = Pads.pay(p, be.getBlockPos(), town, FleetRules.cost(d, own ? Set.of() : fleet(p.server, town).purposes()));
        if (lacks.isPresent()) return lacks;
        if (price > 0 && !(own ? Money.pay(p, price, MoneyRules.VEHICLE) : Money.payForTown(p, town, price, MoneyRules.VEHICLE))) price = 0;
        be.start(d, town, p.getUUID(), p.level().getGameTime() + VehicleRules.stats(d).buildTicks());
        be.paid(price, purse ? p.getUUID() : null);
        if (own) VehicleSavedData.get(p.server).keepsOwn(town);
        VehicleSavedData.get(p.server).startBuild(town, net.minecraft.core.GlobalPos.of(p.level().dimension(), be.getBlockPos().immutable()), FleetRules.purpose(d) == FrameStats.Purpose.HARVESTER, FleetRules.domain(d));
        return Optional.empty();
    }

    /** How many items a player carries that match an id or {@code #tag}. */
    public static int count(Player p, String key) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (matches(s, key)) n += s.getCount();
        return n;
    }

    public static void take(Player p, String key, int n) {
        for (ItemStack s : p.getInventory().items) {
            if (n <= 0) return;
            if (!matches(s, key)) continue;
            int t = Math.min(n, s.getCount());
            s.shrink(t);
            n -= t;
        }
    }

    public static boolean matches(ItemStack s, String key) {
        if (s.isEmpty()) return false;
        if (key.startsWith("#")) return s.is(TagKey.create(Registries.ITEM, ResourceLocation.parse(key.substring(1))));
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(key);
    }

    /** "planks" for {@code #minecraft:planks}, "iron ingot" for {@code minecraft:iron_ingot}. */
    public static String itemWords(String key) {
        String id = key.startsWith("#") ? key.substring(1) : key;
        int c = id.indexOf(':');
        return (c >= 0 ? id.substring(c + 1) : id).replace('_', ' ');
    }

    /** So much of each material, by item or tag, as stacks. */
    static List<ItemStack> stacks(Map<String, Integer> materials) {
        List<ItemStack> out = new java.util.ArrayList<>();
        materials.forEach((key, n) -> {
            var item = representative(key);
            if (item == net.minecraft.world.item.Items.AIR) return;
            for (int left = n; left > 0; left -= item.getDefaultMaxStackSize()) out.add(new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
        });
        return out;
    }

    /** What a wreck drops for a cost line: the item, or a plain member of the tag. */
    public static Item representative(String key) {
        return switch (key) {
            case "#minecraft:planks" -> Items.OAK_PLANKS;
            case "#minecraft:logs" -> Items.OAK_LOG;
            case "#minecraft:wool" -> Items.WHITE_WOOL;
            case "#minecraft:banners" -> Items.WHITE_BANNER;
            default -> key.startsWith("#") ? Items.AIR : BuiltInRegistries.ITEM.get(ResourceLocation.parse(key));
        };
    }

    /** A finished build: the vehicle stands on the pad, or for one begun before there were pads ({@code pad} false) before the Workshop. */
    static void finish(ServerLevel level, BlockPos workshop, VehicleDesign d, @Nullable UUID keeper, @Nullable UUID builder, @Nullable UUID saved, @Nullable UUID again, boolean pad) {
        VehicleSavedData.get(level.getServer()).endBuild(net.minecraft.core.GlobalPos.of(level.dimension(), workshop.immutable()));
        boolean own = keeper != null && field(level, workshop);
        UUID town = own ? null : keeper;
        Direction facing = level.getBlockState(workshop).getOptionalValue(VehicleWorkshopBlock.FACING).orElse(Direction.NORTH);
        VehicleEntity v = spawn(level, before(level, workshop, facing), d, town, facing.toYRot());
        if (v == null) return;
        if (own) v.setOwner(keeper);
        if (pad) Pads.park(level, workshop, v);
        v.setHome(workshop);
        v.setPlate(VehiclePlate.made(dev.primordia.neoforge.clock.WorldClock.day(level.getServer())));
        if (keeper != null) {
            VehicleSavedData data = VehicleSavedData.get(level.getServer());
            if (own) data.keepsOwn(keeper);
            data.addVehicle(keeper, v.getUUID(), d.name(), saved);
            if (again != null) data.found(keeper, again).ifPresent(l -> v.setPlate(l.plate().again()));
            noteJob(level, v);
        }
        level.playSound(null, workshop, PrimordiaSounds.VEHICLE_BUILT.get(), SoundSource.BLOCKS, 0.7f, 1.2f);
        level.playSound(null, workshop, PrimordiaSounds.VEHICLE_CREAK.get(), SoundSource.BLOCKS, 0.8f, 1.0f);
        ServerPlayer p = builder == null ? null : level.getServer().getPlayerList().getPlayer(builder);
        if (town != null && v.flies() != null) // the first thing of theirs that leaves the ground: the road to a ship
            dev.primordia.neoforge.civ.TownSavedData.get(level.getServer()).get(town).ifPresent(t -> RivalCities.members(level.getServer(), t).forEach(m -> {
                ServerPlayer member = level.getServer().getPlayerList().getPlayer(m);
                if (member != null) dev.primordia.neoforge.stage.Transitions.award(member, "discover/air_vehicle");
            }));
        if (own && p != null && v.flies() != null) dev.primordia.neoforge.stage.Transitions.award(p, "discover/air_vehicle");
        if (p != null) Notify.toast(p, "civ.toast.vehicle_ready", Notify.text("civ.vehicles.ready_at_workshop", d.name()));
        NeoForge.EVENT_BUS.post(new VehicleEvent.Built(v, town));
    }

    /** Where a finished vehicle stands: 5 blocks out, for its length, or nearer where that has no room or is no longer level with the Workshop. */
    private static BlockPos before(ServerLevel level, BlockPos workshop, Direction facing) {
        BlockPos near = workshop.relative(facing, 3);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, near.getX(), near.getZ());
        for (int far = 5; far > 3; far--) {
            BlockPos at = workshop.relative(facing, far);
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) == y
                    && level.noCollision(new AABB(at.getX() - 1, y + 0.01, at.getZ() - 1, at.getX() + 2, y + 2.2, at.getZ() + 2))) return at;
        }
        return near;
    }

    /** Puts a vehicle on the ground (or the water) at a spot. */
    @Nullable
    public static VehicleEntity spawn(ServerLevel level, BlockPos near, VehicleDesign d, @Nullable UUID town, float yaw) {
        VehicleEntity v = VEHICLE.get().create(level);
        if (v == null) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, near.getX(), near.getZ());
        if (Math.abs(y - near.getY()) > 6) y = near.getY();
        v.setDesign(d, town, true);
        v.moveTo(near.getX() + 0.5, y, near.getZ() + 0.5, yaw, 0);
        v.setYBodyRot(yaw);
        v.setYHeadRot(yaw);
        level.addFreshEntity(v);
        return v;
    }

    /**
     * A vehicle is wrecked. A town's, or a player's own, stays where it was as a {@link Wreck} with its cargo and half of what it was made of, and they
     * remember it, to build it again. Of any other the same drops to the ground.
     */
    public static void wrecked(ServerLevel level, VehicleEntity v, net.minecraft.world.damagesource.DamageSource by) {
        VehicleSavedData data = VehicleSavedData.get(level.getServer());
        UUID keeper = v.keeper();
        boolean owned = keeper != null && data.fleet(keeper).containsKey(v.getUUID());
        if (owned) {
            if (v.known()) data.adopt(keeper, v.getUUID(), v.design());
            data.lose(keeper, new LostVehicle(v.getUUID(), data.designOf(keeper, v.getUUID()), v.line(), v.plate(), net.minecraft.core.GlobalPos.of(level.dimension(), v.blockPosition().immutable()),
                    by.getLocalizedDeathMessage(v).getString().replace(v.getDisplayName().getString(), v.design().name()), dev.primordia.neoforge.clock.WorldClock.day(level.getServer()), LostVehicle.cargo(v.hold())));
        }
        v.setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE, null);
        if (owned) Wrecks.leave(level, v, keeper);
        else for (ItemStack s : Wrecks.leaves(v)) v.spawnAtLocation(s);
        level.playSound(null, v.blockPosition(), PrimordiaSounds.VEHICLE_WRECK.get(), SoundSource.NEUTRAL, 1f, 0.9f);
        level.sendParticles(ParticleTypes.CLOUD, v.getX(), v.getY() + 0.5, v.getZ(), 20, 0.8, 0.4, 0.8, 0.02);
        NeoForge.EVENT_BUS.post(new VehicleEvent.Wrecked(v, v.town()));
    }

    // ---- once a second: arriving, the ram ---------------------------------------------------------------------

    public static void forTestsSecond(VehicleEntity v) {
        secondTick((ServerLevel) v.level(), v);
    }

    /** So many seconds of a vehicle standing on a town's land. */
    public static void forTestsStands(VehicleEntity v, UUID on, int seconds) {
        for (int i = 0; i < seconds; i++) Guard.inTheWay((ServerLevel) v.level(), v, Optional.of(new Claimant(Claimant.SETTLEMENT, on)));
    }

    /** Keeps the town's count of each kind of vehicle: a refit may change what one is for, and one from an older world shows what it goes on. */
    static void noteJob(ServerLevel level, VehicleEntity v) {
        if (v.keeper() == null) return;
        VehicleSavedData data = VehicleSavedData.get(level.getServer());
        if (v.owner() != null) data.keepsOwn(v.owner());
        if (v.known()) data.adopt(v.keeper(), v.getUUID(), v.design());
        data.see(v.keeper(), v.getUUID(), net.minecraft.core.GlobalPos.of(level.dimension(), v.blockPosition().immutable()));
        data.setHarvester(v.keeper(), v.getUUID(),
                v.design().frame() != null && v.design().frame().stats().purpose() == FrameStats.Purpose.HARVESTER);
        if (v.known()) data.setDomain(v.keeper(), v.getUUID(), FleetRules.domain(v.design()));
    }

    static void secondTick(ServerLevel level, VehicleEntity v) {
        // Left over from a night that the world closed on, or a party that was stopped.
        if (v.sortie() != null && !dev.primordia.neoforge.civ.war.Sieges.isSortie(v) && !dev.primordia.neoforge.voyage.people.PlanetRoads.owns(v)
                && !dev.primordia.neoforge.civ.rival.RivalRoads.owns(v)) {
            v.discard();
            return;
        }
        if (v.knockedOut()) {
            KnockOuts.lying(level, v);
            return;
        }
        if (v.diggers()) {
            if (!dev.primordia.neoforge.home.SpiceRoots.owns(level, v)) v.discard();
            return;
        }
        if (v.sortie() != null) return;
        Skies.second(level, v);
        if (v.aloft()) { // what it does, it does on the ground
            if (Flier.crewed(v)) Errands.step(level, v);
            return;
        }
        MinecraftServer server = level.getServer();
        Optional<Claimant> owner = Claims.ownerAt(server, level.dimension(), v.blockPosition());
        UUID city = owner.filter(o -> Claimant.CITY.equals(o.kind())).map(Claimant::id).orElse(null);
        if (city != null && !city.equals(v.onCity())) {
            Player driver = v.getControllingPassenger() instanceof Player p ? p : null;
            NeoForge.EVENT_BUS.post(new VehicleEvent.Arrived(v, v.town(), city, driver));
        }
        v.setOnCity(city);
        KnockOuts.mend(level, v, owner);
        Guard.inTheWay(level, v, owner);
        noteJob(level, v);
        WellspringHaul.step(level, v);
        Errands.step(level, v);
        Preaching.hear(level, v);
        GiantSongs.sing(level, v);
        ram(level, v);
    }

    /** For tests: whether the sky at a spot is shut to a town's vehicles. */
    public static boolean forTestsShut(ServerLevel level, UUID town, double x, double z) {
        return dev.primordia.core.civ.vehicle.AirRules.shut(Skies.near(level, town, x, z), x, z);
    }

    /** Placed rival cities in this level near a point (within their wall plus {@code margin}), not held by this town. */
    static List<RivalCity> citiesNear(ServerLevel level, double x, double z, int margin, @Nullable UUID town) {
        List<RivalCity> out = new ArrayList<>();
        String dim = level.dimension().location().toString();
        RivalCityData data = RivalCityData.get(level.getServer());
        for (RivalCity c : data.all()) {
            if (!c.placed() || !c.dim().equals(dim)) continue;
            if (c.beyond(x, z) > margin) continue;
            if (town != null && data.existing(c.id(), town).map(CityStanding::holds).orElse(false)) continue;
            out.add(c);
        }
        return out;
    }

    /**
     * The bone whistle on a vehicle. With no crew it calls your idle guards within range aboard (up to the seats) and they
     * drive after you; with one, it asks what they should do ({@link Errands}). With {@code vehicleOrders} off it goes
     * through follow, work (a catapult lobs, a ram rolls ahead into the gate) and climb down. A vehicle with you aboard
     * can't take a crew order.
     */
    public static void whistleCrew(ServerPlayer p, VehicleEntity v) {
        if (v.getPassengers().stream().anyMatch(e -> e instanceof Player)) {
            Notify.bar(p, Notify.Tone.NEWS, "civ.vehicles.get_off_first_crew");
            return;
        }
        if (v.aloft() && (!Flier.crewed(v) || !Errands.enabled())) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.land_first");
            return;
        }
        if (v.crewMode() != dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && Errands.enabled()) {
            Errands.open(p, v);
            return;
        }
        if (v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && Errands.enabled()) {
            if (!Drivers.ask(p, v)) Notify.bar(p, Notify.Tone.NEWS, "civ.drivers.nobody", (int) Drivers.RANGE);
            return;
        }
        order(p, v, v.crewMode().next());
    }

    /** Gives a crew one of the plain orders: board and follow, park and work, climb down. */
    static void order(ServerPlayer p, VehicleEntity v, dev.primordia.core.civ.vehicle.CrewOrders.Mode next) {
        if (next == dev.primordia.core.civ.vehicle.CrewOrders.Mode.FOLLOW) {
            if (boardGuards(p, v) == 0) {
                Notify.bar(p, Notify.Tone.NEWS, "civ.vehicles.no_guard_yours_within", (int) dev.primordia.core.civ.vehicle.CrewOrders.CALL_RANGE);
                return;
            }
            if (v.getPassengers().isEmpty()) { // they are on their way, and it follows once one is in
                Notify.bar(p, Notify.Tone.NEWS, "civ.drivers.coming.guards", v.design().name());
                return;
            }
        }
        if (next == dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && v.aloft()) { // nobody climbs down up there
            Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.land_first");
            return;
        }
        if (next == dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE) {
            List<net.minecraft.world.entity.Entity> crew = List.copyOf(v.getPassengers());
            Drivers.callOff(v);
            v.ejectPassengers();
            v.setCrew(next, null);
            crew.forEach(Drivers::recheck);
        }
        v.setCrew(next, next == dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE ? null : p.getUUID());
        String note = "";
        if (next != dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && v.driver() != null && !VehicleRules.canDrive(v.design(), dev.primordia.neoforge.form.Movement.drawnHeight(v.driver())))
            note = " (too heavy for them to pull: it stays put)";
        Notify.bar(p, Notify.Tone.NEWS, "civ.vehicles.named_line", v.design().name(), next.describe(), note);
        p.serverLevel().playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.CREW_ORDER.get(), SoundSource.PLAYERS, 0.8f,
                0.8f + next.ordinal() * 0.2f);
    }

    /** Sends your nearest idle guards aboard, up to the free seats. Returns how many are aboard or on their way. */
    public static int boardGuards(ServerPlayer p, VehicleEntity v) {
        double r = dev.primordia.core.civ.vehicle.CrewOrders.CALL_RANGE;
        List<dev.primordia.neoforge.entity.CreatureEntity> guards = p.serverLevel().getEntitiesOfClass(
                dev.primordia.neoforge.entity.CreatureEntity.class, v.getBoundingBox().inflate(r),
                c -> c.isOwnedBy(p) && !c.isDowned() && !c.isPassenger() && c.work.job() == dev.primordia.core.work.Job.GUARD);
        guards.sort(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(v)));
        for (var g : guards) {
            if (v.getPassengers().size() + Drivers.coming(v) >= v.stats().seats()) break;
            Drivers.aboard(g, v, p);
        }
        return v.getPassengers().size() + Drivers.coming(v);
    }

    /** A crewed ram's report, once a second. Returns whether it was against a gate. */
    public static boolean ram(ServerLevel level, VehicleEntity v) {
        if (!v.stats().ram() || v.knockedOut() || v.getPassengers().isEmpty()) return false;
        AABB box = v.getBoundingBox();
        for (RivalCity c : citiesNear(level, v.getX(), v.getZ(), dev.primordia.core.civ.war.HarbourRules.REACH + dev.primordia.core.civ.war.HarbourRules.CHAIN_OUT + 4, v.town())) {
            CitySize size = c.size();
            int[] gate = SiegeHooks.gateTouched(size, box.minX - c.x(), box.minZ - c.z(), box.maxX - c.x(), box.maxZ - c.z());
            Optional<BlockPos> chain = gate != null ? Optional.empty() : dev.primordia.neoforge.civ.war.Harbours.chainTouched(level, c, box);
            if (gate == null && chain.isEmpty()) continue;
            RivalCityLayout.Wall wall = dev.primordia.neoforge.civ.rival.RivalCityWorld.wall(level.getServer(), c);
            if (!dev.primordia.neoforge.civ.war.Sieges.inParty(level, v)) return false;
            BlockPos at = chain.isPresent() ? v.blockPosition().relative(v.getDirection()) : new BlockPos(c.x() + gate[0], (int) Math.floor(v.getY()), c.z() + gate[1]);
            level.playSound(null, at, PrimordiaSounds.RAM_HIT.get(), SoundSource.NEUTRAL, 1f, 0.8f);
            level.broadcastEntityEvent(v, VehicleEntity.EVENT_RAM);
            level.sendParticles(ParticleTypes.CRIT, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 8, 0.4, 0.5, 0.4, 0.1);
            NeoForge.EVENT_BUS.post(new VehicleEvent.RamAtGate(v, v.town(), c.id(), chain.orElse(at), wall.name(),
                    SiegeHooks.gateFillPerSecond(wall, true)));
            return true;
        }
        return false;
    }

    /** A crewed ram on the move runs into the chief making its last stand: that shakes it, and takes no health. */
    public static boolean ramChampion(ServerLevel level, VehicleEntity v) {
        if (v.knockedOut() || v.town() == null || !(v.getFirstPassenger() instanceof net.minecraft.world.entity.LivingEntity by)
                || Math.hypot(v.getX() - v.xo, v.getZ() - v.zo) < dev.primordia.core.companion.ChampionRules.RAM_SPEED) return false;
        for (RivalCity c : citiesNear(level, v.getX(), v.getZ(), 0, v.town())) {
            var chief = dev.primordia.neoforge.civ.war.Sieges.captainFor(level, v.town(), c.id())
                    .filter(e -> e.getBoundingBox().intersects(v.getBoundingBox().inflate(SiegeHooks.RAM_REACH, 0, SiegeHooks.RAM_REACH)));
            if (chief.isEmpty() || !dev.primordia.neoforge.civ.war.Sieges.inParty(level, v) || !chief.get().champion().rammed(by)) continue;
            level.playSound(null, chief.get().blockPosition(), PrimordiaSounds.RAM_HIT.get(), SoundSource.NEUTRAL, 1f, 0.8f);
            level.broadcastEntityEvent(v, VehicleEntity.EVENT_RAM);
            return true;
        }
        return false;
    }

    /** A crewed, parked catapult lobs at the nearest wall post in range. Returns whether it threw. */
    public static boolean throwCatapult(ServerLevel level, VehicleEntity v) {
        for (RivalCity c : citiesNear(level, v.getX(), v.getZ(), SiegeHooks.CATAPULT_RANGE, v.town())) {
            // In a siege the city's engines come first, then its watchers.
            int[] post = dev.primordia.neoforge.civ.war.Sieges.catapultAim(level.getServer(), c.id(), v.getX() - c.x(), v.getZ() - c.z())
                    .orElseGet(() -> SiegeHooks.catapultTarget(c.size(), v.getX() - c.x(), v.getZ() - c.z()));
            if (post == null) continue;
            if (!dev.primordia.neoforge.civ.war.Sieges.inParty(level, v)) return false;
            int px = c.x() + post[0], pz = c.z() + post[1];
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px, pz);
            BlockPos at = new BlockPos(px, top, pz);
            level.broadcastEntityEvent(v, VehicleEntity.EVENT_THROW);
            level.playSound(null, v.blockPosition(), PrimordiaSounds.VEHICLE_CREAK.get(), SoundSource.NEUTRAL, 1.0f, 0.8f);
            level.playSound(null, v.blockPosition(), PrimordiaSounds.LAUNCHER_FIRE.get(), SoundSource.NEUTRAL, 1.2f, 0.5f);
            // A stone you can watch fly, then a puff on the post. No block is changed.
            launchStone(level, new net.minecraft.world.phys.Vec3(v.getX(), v.getY() + 2.2 * v.size(), v.getZ()),
                    new net.minecraft.world.phys.Vec3(px + 0.5, top + 0.5, pz + 0.5));
            NeoForge.EVENT_BUS.post(new VehicleEvent.CatapultHit(v, v.town(), c.id(), at, SiegeHooks.CATAPULT_SUPPRESS_TICKS));
            return true;
        }
        return false;
    }

    // ---- the catapult's stone -----------------------------------------------------------------------------------

    /** A stone in the air: a small cobblestone block display moved along its arc each tick, gone when it lands. */
    record Flight(net.minecraft.world.entity.Display.BlockDisplay stone, net.minecraft.world.phys.Vec3 from,
                  net.minecraft.world.phys.Vec3 to, int ticks, int[] age) {}

    static final dev.primordia.neoforge.util.ServerScoped<List<Flight>> flights = dev.primordia.neoforge.util.ServerScoped.of(() -> new ArrayList<>()); // memory-only: stones in flight for a few ticks
    /** Ticks a stone is in the air. */
    public static final int STONE_FLIGHT_TICKS = 16;

    /** Throws a stone from {@code from} to {@code to}; it lands with a puff and a thud. */
    public static void launchStone(ServerLevel level, net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to) {
        var stone = missile(level, from, net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), new net.minecraft.world.phys.Vec3(0.4, 0.4, 0.4), null);
        if (stone != null) flights.get().add(new Flight(stone, from, to, STONE_FLIGHT_TICKS, new int[]{0}));
    }

    /** A block shown in flight, {@code scale} big, its length turned along {@code way} if given. Whoever throws it moves it and takes it away. */
    @Nullable
    public static net.minecraft.world.entity.Display.BlockDisplay missile(ServerLevel level, net.minecraft.world.phys.Vec3 from,
            net.minecraft.world.level.block.state.BlockState block, net.minecraft.world.phys.Vec3 scale, @Nullable net.minecraft.world.phys.Vec3 way) {
        var stone = EntityType.BLOCK_DISPLAY.create(level);
        if (stone == null) return null;
        var turn = new org.joml.Quaternionf();
        if (way != null && way.lengthSqr() > 1e-6) turn.rotationYXZ((float) Math.atan2(way.x, way.z), (float) -Math.atan2(way.y, Math.hypot(way.x, way.z)), 0); // its width stays level
        var mid = turn.transform(new org.joml.Vector3f((float) scale.x / -2, (float) scale.y / -2, (float) scale.z / -2));
        net.minecraft.nbt.CompoundTag tag = stone.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        tag.put("block_state", net.minecraft.nbt.NbtUtils.writeBlockState(block));
        tag.putInt("teleport_duration", 1);
        net.minecraft.nbt.CompoundTag tr = new net.minecraft.nbt.CompoundTag();
        tr.put("translation", floats(mid.x, mid.y, mid.z));
        tr.put("scale", floats((float) scale.x, (float) scale.y, (float) scale.z));
        tr.put("left_rotation", floats(turn.x, turn.y, turn.z, turn.w));
        tr.put("right_rotation", floats(0, 0, 0, 1));
        tag.put("transformation", tr);
        tag.putFloat("shadow_radius", 0.2f);
        stone.load(tag);
        stone.moveTo(from.x, from.y, from.z);
        stone.addTag("primordia_catapult_stone");
        level.addFreshEntity(stone);
        return stone;
    }

    /** The catapult stones in the air now. */
    public static List<net.minecraft.world.entity.Display.BlockDisplay> stonesInFlight() {
        List<net.minecraft.world.entity.Display.BlockDisplay> out = new ArrayList<>();
        for (Flight f : flights.get()) out.add(f.stone());
        return out;
    }

    public static net.minecraft.nbt.ListTag floats(float... fs) {
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        for (float f : fs) l.add(net.minecraft.nbt.FloatTag.valueOf(f));
        return l;
    }

    /** Moves every stone along its arc, three blocks high at the top, and lands the ones that are done. */
    static void tickFlights() {
        if (flights.get().isEmpty()) return;
        var it = flights.get().iterator();
        while (it.hasNext()) {
            Flight f = it.next();
            int age = ++f.age()[0];
            var stone = f.stone();
            if (stone.isRemoved()) {
                it.remove();
                continue;
            }
            double t = Math.min(1.0, (double) age / f.ticks());
            var p = f.from().lerp(f.to(), t).add(0, 4 * t * (1 - t) * 3, 0);
            stone.teleportTo(p.x, p.y, p.z);
            if (t >= 1.0) {
                ServerLevel level = (ServerLevel) stone.level();
                level.sendParticles(ParticleTypes.EXPLOSION, p.x, p.y, p.z, 1, 0, 0, 0, 0);
                level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
                        net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState()), p.x, p.y, p.z, 16, 0.3, 0.3, 0.3, 0.1);
                level.playSound(null, BlockPos.containing(p), PrimordiaSounds.LAUNCHER_HIT.get(), SoundSource.NEUTRAL, 0.6f, 1.4f);
                stone.discard();
                it.remove();
            }
        }
    }

    // ---- each day: upkeep and the Banner mast -----------------------------------------------------------------

    static void newDay(MinecraftServer server) {
        long day = dev.primordia.neoforge.clock.WorldClock.day(server);
        VehicleSavedData data = VehicleSavedData.get(server);
        TownSavedData towns = TownSavedData.get(server);
        for (Town t : towns.all()) payUpkeep(server, t, data, towns, day);
        bannerMasts(server);
    }

    /** One day's upkeep for a town's vehicles. Returns whether it was paid. */
    public static boolean payUpkeep(MinecraftServer server, Town t, VehicleSavedData data, TownSavedData towns, long day) {
        int n = data.fleet(t.id()).size();
        if (n == 0) return true;
        int upkeep = CivTuning.money(n * VehicleRules.UPKEEP_MONEY);
        if (!Money.charge(server, t.id(), upkeep, MoneyRules.UPKEEP)) {
            unpaid.get().put(t.id(), day);
            ServerPlayer leader = server.getPlayerList().getPlayer(t.leader());
            if (leader != null) Notify.news(leader, Notify.Tone.NOTE, "civ.vehicles.vehicle_upkeep_unpaid_today", Money.text(upkeep), n);
            return false;
        }
        unpaid.get().remove(t.id());
        return true;
    }

    /**
     * Each town's parked Banner masts: loyalty a day to each city within 64 blocks, once per town and city. Horns and stages
     * preach instead ({@link Preaching}).
     */
    public static void bannerMasts(MinecraftServer server) {
        Set<String> done = new HashSet<>();
        for (ServerLevel level : server.getAllLevels()) {
            List<VehicleEntity> all = new ArrayList<>(level.getEntities(VEHICLE.get(), e -> e.stats().bannerMast()));
            for (VehicleEntity v : all) bannerMast(level, v, done);
        }
    }

    /** Which of a town's posts have one of its tap rigs parked by them now. */
    public static java.util.function.Predicate<dev.primordia.core.civ.ClaimNodes.Post> tapped(MinecraftServer server, UUID town,
                                                                                               java.util.Collection<dev.primordia.core.civ.ClaimNodes.Post> posts) {
        if (posts.isEmpty() || VehicleSavedData.get(server).fleet(town).isEmpty()) return p -> false;
        Map<String, List<VehicleEntity>> rigs = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            List<VehicleEntity> some = new ArrayList<>(level.getEntities(VEHICLE.get(), v -> town.equals(v.town()) && !v.knockedOut() && !v.refitting() && v.getControllingPassenger() == null
                    && v.design().frame() != null && dev.primordia.core.civ.vehicle.FrameStats.taps(v.design().frame().layout())));
            if (!some.isEmpty()) rigs.put(level.dimension().location().toString(), some);
        }
        // A rig works the one post it is nearest.
        Set<UUID> on = new HashSet<>();
        rigs.forEach((dim, some) -> some.forEach(v -> posts.stream().filter(p -> p.dim().equals(dim)
                        && v.distanceToSqr(p.x() + 0.5, p.y(), p.z() + 0.5) <= dev.primordia.core.civ.ClaimNodes.RIG_RANGE * dev.primordia.core.civ.ClaimNodes.RIG_RANGE)
                .min(java.util.Comparator.comparingDouble(p -> v.distanceToSqr(p.x() + 0.5, p.y(), p.z() + 0.5))).ifPresent(p -> on.add(p.id()))));
        return p -> on.contains(p.id());
    }

    /** Whether a vehicle stands somewhere, so that what sways does. */
    public static boolean bannerParked(VehicleEntity v) {
        return !v.aloft() && !v.knockedOut() && v.town() != null && v.getControllingPassenger() == null;
    }

    /** One parked vehicle's day of loyalty. Returns the loyalty it added. {@code done} holds the town and city pairs already paid. */
    public static int bannerMast(ServerLevel level, VehicleEntity v, Set<String> done) {
        if (!v.stats().bannerMast() || !bannerParked(v)) return 0;
        int added = 0;
        for (RivalCity c : citiesNear(level, v.getX(), v.getZ(), BANNER_RANGE, v.town())) {
            if (c.beyond(v.getX(), v.getZ()) > BANNER_RANGE || !done.add(v.town() + "/" + c.id())) continue;
            added += RivalCities.addLoyalty(level.getServer(), c.id(), v.town(), BANNER_LOYALTY, LoyaltySource.BANNER_MAST);
        }
        return added;
    }

    /** Banner mast: loyalty a day, and how far from a city's edge it reaches (research 9.6). */
    public static final int BANNER_LOYALTY = 3, BANNER_RANGE = 64;
}
