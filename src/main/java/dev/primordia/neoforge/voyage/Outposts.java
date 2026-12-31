package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.voyage.ColonyIncome;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.HomeStar;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.Job;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownTrade;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Colonies (plan section 7; rules in {@link ColonyRules}; the planets they stand on in {@link Climates}). An Outpost Kit, used on a planet's ground, founds your
 * town's outpost there: the Outpost block, and two kin who step out of the kit. From then on the planet is a small
 * town of yours. The Town Blueprint places Houses, a Market, a Granary and a Workshop on the plots round the Outpost
 * block, paid from your town's stockpile at home, and the kin raise them as they raise a town. Every dawn the outpost
 * makes lots of the planet's product and its route carries them to the chests by your Launch Pad; your ship, parked
 * at either end, works the route too. Ships refuel there for free, jumps to the planet land there, and it is never
 * lost: the Outpost block can't be broken in survival and nothing is taken while you are away. If it goes anyway (creative,
 * commands), the colony goes with it, so its place on the planet is free for a new Outpost Kit ({@link #blockGone}).
 */
public final class Outposts {
    private Outposts() {}

    public static final DeferredBlock<OutpostBlock> OUTPOST = Voyage.BLOCKS.register("outpost",
            () -> new OutpostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).lightLevel(s -> 14).noOcclusion().noLootTable()));
    public static final DeferredItem<KitItem> KIT = Voyage.ITEMS.registerItem("outpost_kit", KitItem::new, new Item.Properties().stacksTo(1));

    /** The recipe a pilot learns on their first landing on any planet. */
    static final ResourceLocation KIT_RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "outpost_kit");
    /** A colonist carries its outpost here, so its death can be noted and another step out. */
    static final String TAG = "PrimordiaOutpost";
    /** The most the pad's depot holds, in items, before the colonies rest. */
    static final int DEPOT_CAP = 64 * ColonyRules.LOT;

    static void register(IEventBus modBus) {
        WorldClock.every(100, Outposts::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> ColonyMoods.keepOld(e.getServer()));
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && c.getPersistentData().contains(TAG) && c.getServer() != null) colonistDied(c);
        });
    }

    /** The town a colonist belongs to, or empty for a creature that is none. */
    public static Optional<UUID> townOfColonist(CreatureEntity c) {
        String tag = c.getPersistentData().getString(TAG);
        int at = tag.indexOf('|');
        if (at < 0) return Optional.empty();
        try {
            return Optional.of(UUID.fromString(tag.substring(0, at)));
        } catch (IllegalArgumentException e) {
            return Optional.empty(); // not a town id: not one of ours
        }
    }

    /** The colonists of a town's colonies that are loaded now. */
    public static List<CreatureEntity> loadedColonists(MinecraftServer server, UUID town) {
        List<CreatureEntity> out = new ArrayList<>();
        for (Outpost o : Voyage.Data.get(server).outposts(town).values()) {
            ServerLevel level = level(server, o.dim());
            if (level != null) for (UUID id : o.colonists()) if (level.getEntity(id) instanceof CreatureEntity c) out.add(c);
        }
        return out;
    }

    // ---- finding them -----------------------------------------------------------------------------------------

    /** Its Outpost block, the centre of its plan. */
    public static BlockPos pos(Outpost o) {
        return new BlockPos(o.x(), o.y(), o.z());
    }

    /** The outpost whose block stands here. */
    public static Optional<Outpost> at(MinecraftServer server, String dim, BlockPos pos) {
        for (Outpost o : Voyage.Data.get(server).allOutposts())
            if (o.dim().equals(dim) && o.x() == pos.getX() && o.y() == pos.getY() && o.z() == pos.getZ()) return Optional.of(o);
        return Optional.empty();
    }

    /** The outpost a player's town has in this dimension; the nearest to them if it has more than one. */
    public static Optional<Outpost> here(ServerPlayer p, Level level) {
        String dim = Voyage.dim(level);
        return Voyage.town(p).flatMap(t -> Voyage.Data.get(p.server).outposts(t.id()).values().stream().filter(o -> o.dim().equals(dim))
                .min(java.util.Comparator.comparingDouble(o -> o.distanceSq(p.getX(), p.getZ()))));
    }

    /** Where a jump to this world sets a pilot down: their town's outpost, if it has one. */
    static Optional<BlockPos> padOf(ServerPlayer p, ServerLevel to) {
        return here(p, to).map(Outposts::pos);
    }

    static boolean friend(ServerPlayer p, Outpost o) {
        return Voyage.town(p).map(t -> t.id().equals(o.town())).orElse(false);
    }

    static Optional<Town> town(MinecraftServer server, Outpost o) {
        return TownSavedData.get(server).all().stream().filter(t -> t.id().equals(o.town())).findFirst();
    }

    static ServerLevel level(MinecraftServer server, String dim) {
        ResourceLocation id = ResourceLocation.tryParse(dim);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    // ---- founding ---------------------------------------------------------------------------------------------

    static Optional<ColonyRules.Refusal> refusal(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Optional<Town> t = Voyage.town(p);
        // A planet's people's camps keep their ground and the land round it (P5).
        if (t.isPresent() && dev.primordia.neoforge.voyage.people.PlanetPeoples.near(level, pos, dev.primordia.core.galaxy.people.PeopleRules.NO_COLONY))
            return Optional.of(ColonyRules.Refusal.PEOPLE);
        String dim = Voyage.dim(level);
        var planet = Planets.entryAt(level);
        double nearest = -1;
        int here = 0;
        for (Outpost o : Voyage.Data.get(p.server).allOutposts()) {
            if (!o.dim().equals(dim)) continue;
            here++;
            double d = o.distanceSq(pos.getX(), pos.getZ());
            if (nearest < 0 || d < nearest) nearest = d;
        }
        boolean tools = StageRules.allows(Voyage.holdings(p), StageRules.Feature.VOYAGE_TOOLS);
        if (planet.isPresent() && Climates.homeStar(planet.get().getKey())) // each town has room of its own here
            return ColonyRules.refusal(t.isPresent(), tools, true, false, -1).or(() -> HomeStar.refusal(Climates.colonies(p.server, planet.get().getKey()), t.orElseThrow().id(),
                    Climates.stageAt(level), pos.getX(), pos.getZ(), planet.get().getValue().edge()));
        return ColonyRules.refusal(t.isPresent(), tools, planet.isPresent(), here >= Climates.stageAt(level).colonies, nearest);
    }

    /**
     * Founds a colony of the player's town with its block at {@code pos}. Returns the refusal, or empty when it stands.
     * This is the one way in: the Outpost Kit calls it, used on the ground or on a Nest ({@link PlanetNests}).
     */
    public static Optional<ColonyRules.Refusal> found(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Optional<ColonyRules.Refusal> no = refusal(p, level, pos);
        if (no.isPresent()) return no;
        Town t = Voyage.town(p).orElseThrow();
        var planet = Planets.entryAt(level).orElseThrow();
        Voyage.Data d = Voyage.Data.get(p.server);
        boolean first = d.outposts(t.id()).isEmpty();
        level.setBlockAndUpdate(pos, OUTPOST.get().defaultBlockState());
        Outpost o = Outpost.found(t.id(), planet.getKey(), Voyage.dim(level), pos.getX(), pos.getY(), pos.getZ(), WorldClock.day(p.server));
        int number = 1;
        while (d.outposts(t.id()).containsKey(Outpost.key(o.planet(), number))) number++;
        o = o.withNumber(number);
        d.putOutpost(o);
        Climates.settle(p.server, Climates.world(p.server, o.planet()));
        Empires.setStored(p.server, o, spiceADawn(p.server, o) > 0 ? dev.primordia.core.voyage.SpiceRules.FIRST : 0);
        homeIn(p, level, pos);
        o = PlanetNests.firstColonists(level, o);
        colonists(level, o, p);
        Notify.chatAll(p.server, RivalCities.members(p.server, t), Notify.Tone.NEWS, "voyage.outpost.founded", p.getName().getString(),
                t.name(), planet.getValue().name(), words(sends(p.server, o)));
        p.awardRecipesByKey(Terraform.RECIPES); // a colony teaches the climate devices
        if (Deeds.holds(p, dev.primordia.core.voyage.StagePower.COLONY_CRAZE)) { // Spore's Colony Craze: the kit for less, as iron back
            p.getInventory().placeItemBackInInventory(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, dev.primordia.core.voyage.StagePower.CRAZE_IRON));
            Notify.bar(p, Notify.Tone.NEWS, "voyage.power.colony_craze", dev.primordia.core.voyage.StagePower.CRAZE_IRON);
        }
        int[] vent = dev.primordia.core.voyage.Vents.nearest(Climates.vents(p.server, o.planet()), pos.getX(), pos.getZ());
        if (vent != null && ColonyIncome.onVent(o, List.<int[]>of(vent))) Notify.chat(p, Notify.Tone.NEWS, "voyage.outpost.on_vent");
        else if (vent != null) Notify.chat(p, Notify.Tone.NOTE, "voyage.outpost.vent", vent[0], vent[1], dev.primordia.core.voyage.Vents.REACH);
        for (UUID u : RivalCities.members(p.server, t))
            if (p.server.getPlayerList().getPlayer(u) instanceof ServerPlayer q)
                NeoForge.EVENT_BUS.post(new dev.primordia.api.event.DeedEvent(q, dev.primordia.api.event.DeedEvent.COLONY_FOUNDED, o.planet()));
        if (first) Notify.chatAll(p.server, RivalCities.members(p.server, t), Notify.Tone.NEWS, "voyage.outpost.hauler");
        Notify.bar(p, Notify.Tone.NOTE, "voyage.outpost.founded_sub");
        VoyageMoments.founded(p, t, o, planet.getValue().name(), first);
        if (!first) ColonyLessons.show(p, ColonyLessons.Lesson.GOODS, ColonyRules.HOME_CHESTS);
        return Optional.empty();
    }

    /**
     * The Outpost block at {@code pos} is gone (broken in creative, or replaced by a command): the colony goes with it,
     * so it no longer counts against the planet's colonies and a new Outpost Kit can be used there. Its kin leave too.
     */
    static void blockGone(ServerLevel level, BlockPos pos) {
        Optional<Outpost> o = at(level.getServer(), Voyage.dim(level), pos);
        if (o.isEmpty()) return;
        forget(level.getServer(), o.get());
        Optional<Town> t = town(level.getServer(), o.get());
        String planet = Planets.entryAt(level).map(e -> e.getValue().name()).orElse(o.get().planet());
        t.ifPresent(town -> Notify.chatAll(level.getServer(), RivalCities.members(level.getServer(), town), Notify.Tone.DANGER,
                "voyage.outpost.gone", town.name(), planet));
    }

    /** Drops one colony's record, its kin and its census; the block is the caller's business. */
    static void forget(MinecraftServer server, Outpost o) {
        Voyage.Data d = Voyage.Data.get(server);
        ServerLevel level = level(server, o.dim());
        if (level != null) for (UUID c : o.colonists()) if (level.getEntity(c) != null) level.getEntity(c).discard();
        d.removeOutpost(o.town(), o.key());
        dev.primordia.neoforge.civ.war.ColonyPosts.colonyGone(server, o);
        dev.primordia.neoforge.civ.vehicle.ColonyVehicles.colonyGone(server, o, level);
        ColonyMoods.forget(server, o);
        Depots.forget(server, o);
        dev.primordia.neoforge.civ.hero.Heroes.colonyGone(server, ColonyGovernors.place(o), o.dim(), o.x(), o.z());
        Climates.World w = d.climates.get(o.planet());
        if (w != null) w.lands.remove(Climates.landKey(o));
        d.setDirty();
    }

    static String refusalKey(ColonyRules.Refusal r) {
        return "voyage.outpost.no." + r.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The home star's planets but this one, by name: where to go when it has no ground left. */
    static String otherHomePlanets(ServerLevel level) {
        String here = Planets.entryAt(level).map(Map.Entry::getKey).orElse("");
        return Climates.homePlanets().stream().filter(id -> !id.equals(here)).map(Climates::name).collect(java.util.stream.Collectors.joining(", "));
    }

    /** The outpost is this pilot's way back in: they wake there, and any Landing Beacon of theirs here is taken up. */
    static void homeIn(ServerPlayer p, ServerLevel level, BlockPos outpost) {
        Voyage.Data d = Voyage.Data.get(p.server);
        String dim = Voyage.dim(level);
        d.beacon(p.getUUID(), dim).filter(old -> !old.equals(outpost)).ifPresent(old -> {
            if (level.isLoaded(old) && level.getBlockState(old).is(Voyage.LANDING_BEACON.get()))
                level.setBlockAndUpdate(old, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        });
        d.setBeacon(p.getUUID(), dim, outpost);
    }

    /** What a colony sends home: its planet's goods, and a galaxy planet's own mineral. */
    static List<String> sends(MinecraftServer server, Outpost o) {
        List<String> out = new ArrayList<>(ColonyRules.products(o.planet()));
        Minerals.dug(server, o.dim()).ifPresent(m -> out.add(Minerals.set(m).piece().getId().toString()));
        return out;
    }

    static String words(List<String> items) {
        List<String> out = new ArrayList<>();
        for (String id : items) out.add(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))).getHoverName().getString());
        return String.join(", ", out);
    }

    // ---- colonists --------------------------------------------------------------------------------------------

    /**
     * Brings the outpost up to the kin it should have: each steps out beside the Outpost block with the body of the
     * teammate who is there, belongs to the town, and builds. Called only while a teammate is near.
     */
    static void colonists(ServerLevel level, Outpost o, ServerPlayer by) {
        var genome = Forms.genome(by);
        if (genome.isEmpty()) return;
        List<UUID> list = new ArrayList<>(o.colonists());
        BlockPos at = pos(o);
        while (list.size() < ColonyRules.colonists(o, dev.primordia.neoforge.voyage.people.PlanetPeoples.friends(level.getServer(), o.dim(), o.town()))) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) break;
            c.setGenome(genome.get());
            boolean placed = false;
            for (int tries = 0; tries < 24 && !placed; tries++) {
                int r = 2 + tries / 8;
                c.moveTo(at.getX() + 0.5 + level.random.nextInt(2 * r + 1) - r, at.getY(), at.getZ() + 0.5 + level.random.nextInt(2 * r + 1) - r,
                        level.random.nextFloat() * 360, 0);
                placed = level.noCollision(c) && !level.getBlockState(c.blockPosition()).liquid();
            }
            if (!placed) break;
            c.getPersistentData().putString(TAG, o.town() + "|" + o.key());
            level.addFreshEntity(c); // its training goes on as it joins (TribeUpgradeData.onJoin)
            c.setHealth(c.getMaxHealth());
            Ownership.assign(c, Owner.settlement(o.town()));
            c.work.set(c, Job.BUILDER, at);
            list.add(c.getUUID());
        }
        if (list.size() != o.colonists().size()) Voyage.Data.get(level.getServer()).putOutpost(current(level.getServer(), o).withColonists(list));
    }

    public static void colonistDied(CreatureEntity c) {
        String[] key = c.getPersistentData().getString(TAG).split("\\|", 2);
        if (key.length != 2) return;
        try {
            Voyage.Data d = Voyage.Data.get(c.getServer());
            Outpost o = d.outposts(UUID.fromString(key[0])).get(key[1]);
            if (o == null || !o.colonists().contains(c.getUUID())) return;
            List<UUID> left = new ArrayList<>(o.colonists());
            left.remove(c.getUUID());
            d.putOutpost(o.withColonists(left));
        } catch (IllegalArgumentException ignored) {
            // not a town id: not one of ours
        }
    }

    /** The outpost as saved now (it may have changed since a caller read it). */
    static Outpost current(MinecraftServer server, Outpost o) {
        return Voyage.Data.get(server).outposts(o.town()).getOrDefault(o.key(), o);
    }

    // ---- building, with the Town Blueprint --------------------------------------------------------------------

    /** The plan the Town Blueprint's ghost snaps to while its holder stands on a world with their town's outpost. */
    public static Optional<TownBuildings.Plan> planOf(ServerPlayer p) {
        Optional<Outpost> o = here(p, p.level());
        if (o.isEmpty() || Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD).isEmpty()) return Optional.empty();
        List<Long> taken = o.get().buildings().stream().map(b -> TownBuildings.key(b.plot())).toList();
        List<String> kinds = o.get().buildings().stream().map(b -> b.kind().id).toList();
        return Optional.of(new TownBuildings.Plan(pos(o.get()), ColonyRules.RINGS, taken, kinds, List.of(), palette(p.server, o.get(), p.level())));
    }

    /** An outpost is built in its home town's look, in the wood of the town's own biome: your architecture, out there. */
    static String palette(MinecraftServer server, Outpost o, Level here) {
        Optional<Town> t = town(server, o);
        ServerLevel home = t.map(town -> level(server, town.hall().dim())).orElse(null);
        if (t.isEmpty() || home == null) return TownBuildings.wood(here, pos(o));
        return TownBuildings.palette(server, t.get(), home, new BlockPos(t.get().hall().x(), t.get().hall().y(), t.get().hall().z()));
    }

    /**
     * The Town Blueprint used on an outpost's plot: the same checks, payment and work order as a town building
     * ({@code TownBuildings.place}), on the outpost's plan, for the buildings that mean something there.
     */
    public static Optional<WorkOrder> place(ServerPlayer p, ServerLevel level, Outpost o, TownBuilding kind, BlockPos ground) {
        return place(p, level, o, kind, ground, 0);
    }

    /** As above, turned {@code extra} quarter turns by the leader. The town's own plan for the kind is used if it has one for a single plot. */
    public static Optional<WorkOrder> place(ServerPlayer p, ServerLevel level, Outpost o, TownBuilding kind, BlockPos ground, int extra) {
        Optional<Town> led = Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD);
        if (led.isEmpty() || !led.get().id().equals(o.town())) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.outpost.build.not_leader");
            return Optional.empty();
        }
        if (ColonyRules.effect(kind).isEmpty()) return refuse(p, ColonyRules.BuildRefusal.NO_USE, kind);
        BlockPos core = pos(o);
        Optional<CityPlan.Plot> plot = TownBuildings.plotAt(core, ground, ColonyRules.RINGS);
        if (plot.isEmpty()) return refuse(p, ColonyRules.BuildRefusal.NO_PLOT, kind);
        if (o.buildings().stream().anyMatch(b -> b.plots().contains(plot.get()))) return refuse(p, ColonyRules.BuildRefusal.TAKEN, kind);
        if (!mayAdd(p, o, kind, kind.materials)) return Optional.empty();
        TownBuildings.Site site = TownBuildings.site(core, plot.get(), kind, palette(p.server, o, level), ColonyRules.RINGS, q -> true, ground.getY(), extra,
                dev.primordia.neoforge.civ.OwnPlans.of(p.server, o.town()));
        Optional<Blueprint> bp = Blueprints.get(site.blueprint());
        if (bp.isEmpty()) return refuse(p, ColonyRules.BuildRefusal.NO_PLOT, kind);
        for (BlockPos c : dev.primordia.neoforge.tribe.TribeHuts.footprint(bp.get(), site.origin(), site.turns()))
            // Nobody has built on a planet but colonies: only a container or another outpost's block is in the way.
            if (level.getBlockEntity(c) != null || level.getBlockState(c).is(OUTPOST.get())) return refuse(p, ColonyRules.BuildRefusal.BLOCKED, kind);
        WorkOrder order = new WorkOrder(UUID.randomUUID(), Owner.settlement(o.town()), site.blueprint(), o.dim(),
                site.origin().getX(), site.origin().getY(), site.origin().getZ(), site.turns(), true);
        // The colony's builders are its own, so its plans are counted apart from the town's at home: three at a time.
        var board = WorkData.get(p.server).board();
        if (board.open(order.owner()).stream().filter(w -> w.dimension().equals(o.dim())).count() >= ColonyRules.PLANS)
            return refuse(p, ColonyRules.BuildRefusal.BUSY, kind);
        board.restore(order);
        WorkData.get(p.server).setDirty();
        dev.primordia.neoforge.civ.TownStores.spend(p, o.town(), kind.materials, kind.money(), dev.primordia.core.money.MoneyRules.BUILDING);
        add(p.server, o, new TownBuilding.Placed(kind, plot.get(), order.id(), false));
        level.playSound(null, site.origin(), PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, "voyage.outpost.build.planned", kind.displayName, ColonyRules.effect(kind).orElse(""));
        ColonyLessons.planned(p, current(p.server, o), kind);
        return Optional.of(order);
    }

    /**
     * Turns one Works of an old colony into a House for nothing, as its town was promised when the new income came: the Works comes down and the
     * colonists raise the House on its plot. {@code plot} is its corner, as "x,z" from the Outpost block.
     */
    static boolean swap(ServerPlayer p, Outpost o, String plot) {
        ServerLevel level = p.serverLevel();
        if (Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD).filter(t -> t.id().equals(o.town())).isEmpty()) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.outpost.build.not_leader");
            return false;
        }
        TownBuilding house = TownBuilding.HOUSE;
        TownBuilding.Placed works = o.buildings().stream().filter(b -> b.kind() == TownBuilding.WORKSHOP && b.done() && (b.plot().minX() + "," + b.plot().minZ()).equals(plot)).findFirst().orElse(null);
        if (works == null || ColonyMoods.swaps(p.server, o) <= 0) return false;
        var board = WorkData.get(p.server).board();
        Owner owner = Owner.settlement(o.town());
        if (board.open(owner).stream().filter(w -> w.dimension().equals(o.dim())).count() >= ColonyRules.PLANS) return refuse(p, ColonyRules.BuildRefusal.BUSY, house).isPresent();
        WorkOrder was = board.get(works.order()).orElse(null);
        Blueprint old = was == null ? null : Blueprints.get(was.blueprint()).orElse(null);
        if (old == null) return refuse(p, ColonyRules.BuildRefusal.BLOCKED, house).isPresent();
        java.util.Set<BlockPos> stood = new java.util.HashSet<>(dev.primordia.neoforge.tribe.TribeHuts.footprint(old, new BlockPos(was.x(), was.y(), was.z()), was.turns()));
        TownBuildings.Site site = TownBuildings.site(pos(o), works.plot(), house, palette(p.server, o, level), ColonyRules.RINGS, q -> true, was.y(), 0,
                dev.primordia.neoforge.civ.OwnPlans.of(p.server, o.town()));
        Optional<Blueprint> bp = Blueprints.get(site.blueprint());
        if (bp.isEmpty() || !stood.stream().allMatch(level::isLoaded)) return refuse(p, ColonyRules.BuildRefusal.BLOCKED, house).isPresent();
        for (BlockPos c : dev.primordia.neoforge.tribe.TribeHuts.footprint(bp.get(), site.origin(), site.turns()))
            if (!level.isLoaded(c) || level.getBlockEntity(c) != null && !stood.contains(c)) return refuse(p, ColonyRules.BuildRefusal.BLOCKED, house).isPresent();
        dev.primordia.neoforge.work.Building.takeDown(level, was);
        was.retire();
        WorkOrder order = new WorkOrder(UUID.randomUUID(), owner, site.blueprint(), o.dim(), site.origin().getX(), site.origin().getY(), site.origin().getZ(), site.turns(), true);
        board.restore(order);
        WorkData.get(p.server).setDirty();
        Outpost now = current(p.server, o);
        Voyage.Data.get(p.server).putOutpost(now.withBuildings(now.buildings().stream()
                .map(b -> b.order().equals(works.order()) ? new TownBuilding.Placed(house, works.plot(), order.id(), false) : b).toList()));
        ColonyMoods.swapped(p.server, o);
        level.playSound(null, site.origin(), PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, "voyage.outpost.swapped", ColonyMoods.swaps(p.server, o));
        return true;
    }

    /** Whether the planet's level leaves the colony room for one more building and the town can pay for it; the player is told if not. */
    public static boolean mayAdd(ServerPlayer p, Outpost o, TownBuilding kind, int materials) {
        if (!Depots.mayPlan(p, current(p.server, o), kind)) return false;
        TerraRules.Stage stage = Climates.stage(p.server, o.planet());
        if (!ColonyRules.room(current(p.server, o), stage)) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.outpost.build.level", stage.title, stage.buildings);
            return false;
        }
        if (dev.primordia.neoforge.civ.TownStores.affords(p, o.town(), materials, kind.money())) return true;
        Notify.bar(p, Notify.Tone.DANGER, "voyage.outpost.build.short", kind.displayName, materials, dev.primordia.neoforge.money.Money.text(kind.money()));
        return false;
    }

    /** Puts a building on the colony's books, planned or put up by hand. */
    public static void add(MinecraftServer server, Outpost o, TownBuilding.Placed b) {
        Voyage.Data.get(server).putOutpost(current(server, o).add(b));
    }

    private static Optional<WorkOrder> refuse(ServerPlayer p, ColonyRules.BuildRefusal r, TownBuilding kind) {
        Notify.bar(p, Notify.Tone.DANGER, "voyage.outpost.build." + r.name().toLowerCase(java.util.Locale.ROOT), kind.displayName,
                kind.materials, dev.primordia.neoforge.money.Money.text(kind.money()));
        return Optional.empty();
    }

    // ---- the clock --------------------------------------------------------------------------------------------

    /** Every five seconds: finished buildings are marked, kin step out for teammates who are there, and dawn runs. */
    static void tick(MinecraftServer server) {
        Voyage.Data d = Voyage.Data.get(server);
        long today = WorldClock.day(server);
        Climates.tick(server); // the planets first: what a colony makes depends on them
        ticks.get()[0]++;
        var board = WorkData.get(server).board();
        for (Outpost seen : d.allOutposts()) {
            Outpost o = seen;
            List<TownBuilding.Placed> next = new ArrayList<>();
            boolean changed = false;
            for (TownBuilding.Placed b : o.buildings()) {
                if (b.done()) { next.add(b); continue; }
                Optional<WorkOrder> order = board.get(b.order());
                if (order.isEmpty() || order.get().status() == WorkOrder.Status.CANCELLED) changed = true;
                else if (order.get().status() == WorkOrder.Status.DONE) {
                    next.add(b.finished());
                    changed = true;
                    town(server, o).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS,
                            "voyage.outpost.build.done", b.kind().displayName, ColonyRules.effect(b.kind()).orElse("")));
                } else next.add(b);
            }
            if (changed) {
                o = o.withBuildings(next);
                d.putOutpost(o);
                ColonyLessons.built(server, o);
            }
            ServerLevel level = level(server, o.dim());
            if (level != null && level.isLoaded(pos(o))) {
                PlanetNests.prune(level, o);
                CargoLinks.tick(level, o);
                dev.primordia.neoforge.civ.vehicle.ColonyVehicles.tick(level, o);
                o = current(server, o);
            }
            if (level != null && level.isLoaded(pos(o)) && o.colonists().size() < ColonyRules.colonists(o, dev.primordia.neoforge.voyage.people.PlanetPeoples.friends(server, o.dim(), o.town()))) {
                Outpost at = o;
                level.players().stream().filter(pl -> friend(pl, at) && pl.distanceToSqr(pos(at).getCenter()) <= ColonyRules.NEAR * ColonyRules.NEAR)
                        .findFirst().ifPresent(pl -> colonists(level, at, pl));
                o = current(server, o);
            }
            // What lives there is counted every half minute, one colony at a time, while somebody is near to change it.
            if (level != null && (ticks.get()[0] + Math.floorMod(o.x() + o.z(), 6)) % 6 == 0
                    && level.getNearestPlayer(o.x(), o.y(), o.z(), 96, false) != null) Climates.census(level, o);
            if (today > o.day()) dawn(server, o, today);
        }
        CargoLinks.homeTick(server);
        for (UUID town : List.copyOf(d.depots.keySet())) d.pad(town).ifPresent(site -> {
            ServerLevel home = level(server, site.dim());
            if (home != null && home.isLoaded(site.pos())) unloadDepot(home, town, site.pos(), null);
        });
    }

    /** Counts passes of the clock, to spread the counting of life. */
    private static final dev.primordia.neoforge.util.ServerScoped<int[]> ticks = dev.primordia.neoforge.util.ServerScoped.of(() -> new int[1]); // memory-only

    /** Spice a colony makes a dawn as things stand: in full at the town's best colony at its star, half at its others there. */
    static int spiceADawn(MinecraftServer server, Outpost o) {
        int made = spiceInPeace(server, o);
        return made > 0 && unrest(server, o) > 0 ? dev.primordia.core.voyage.fight.StarWar.half(made) : made;
    }

    /** The same where no star was just won by war. */
    static int spiceInPeace(MinecraftServer server, Outpost o) {
        int own = spiceOwn(server, o);
        return own == 0 ? 0 : Math.max(ColonyMoods.oldFloor(server, o), own);
    }

    /** Dawns the colony still makes half for, as its star was just won by war ({@link StarWars#unrest}). */
    public static int unrest(MinecraftServer server, Outpost o) {
        return StarWars.unrest(server, o.town(), StarWars.star(server, o.planet()));
    }

    /** The same without what an old colony keeps for a while of what it made before. */
    static int spiceOwn(MinecraftServer server, Outpost o) {
        int made = spiceMade(server, o);
        return made == 0 || bestAtStar(server, o) ? made : ColonyIncome.other(made);
    }

    /** Whether it is the town's colony that makes the most at its star. */
    static boolean bestAtStar(MinecraftServer server, Outpost o) {
        String star = star(server, o);
        Map<Outpost, Integer> there = new java.util.HashMap<>();
        for (Outpost x : Voyage.Data.get(server).outposts(o.town()).values()) if (star(server, x).equals(star)) there.put(x, spiceMade(server, x));
        return ColonyIncome.best(there).map(b -> b.key().equals(o.key())).orElse(true);
    }

    /** What tells a colony's star from another's; a planet that circles none stands alone. */
    private static String star(MinecraftServer server, Outpost o) {
        return Sicknesses.star(server, o.planet()).map(s -> "" + s.address()).orElse(o.planet());
    }

    private static int spiceMade(MinecraftServer server, Outpost o) {
        if (!Climates.awake(server, o)) return 0;
        int made = ColonyIncome.made(o, Climates.spice(server, o.planet()), Climates.stage(server, o.planet()), Climates.vents(server, o.planet()), Climates.flooded(server, o),
                ColonyMoods.of(server, o), ColonyRules.colonists(o, dev.primordia.neoforge.voyage.people.PlanetPeoples.friends(server, o.dim(), o.town())));
        return ColonyIncome.extras(made, ColonyGovernors.income(server, o), savant(server, o));
    }

    /** What it made by the rules until 2027, awake and dry. */
    static int spiceOnce(MinecraftServer server, Outpost o) {
        return ColonyIncome.old(o, Climates.spice(server, o.planet()), Climates.stage(server, o.planet()), Climates.vents(server, o.planet()), false,
                ColonyGovernors.mood(server, o) + ColonyMoods.feast(server, o), ColonyGovernors.income(server, o), savant(server, o));
    }

    private static boolean savant(MinecraftServer server, Outpost o) {
        return Deeds.townHolds(server, o.town(), dev.primordia.core.voyage.StagePower.SPICE_SAVANT);
    }

    public static int forTestsSpice(MinecraftServer server, Outpost o) { return spiceADawn(server, o); }

    /** A dawn at an outpost: lots are made, the route carries what it can to the home pad's depot, and spice is sold. */
    static void dawn(MinecraftServer server, Outpost o, long today) {
        Voyage.Data d = Voyage.Data.get(server);
        String name = Climates.name(o.planet());
        int ship = shipLots(server, o);
        int cargo = CargoLinks.dawn(server, o, ColonyRules.carries(o, ship)); // the players' own first; the goods wait in the store
        int held = d.depot(o.town()).values().stream().mapToInt(Integer::intValue).sum();
        ColonyRules.Day day = ColonyRules.dawn(o, Climates.stage(server, o.planet()), Climates.awake(server, o), Climates.flooded(server, o), today - o.day(),
                ship, Math.max(0, DEPOT_CAP - held) / ColonyRules.LOT, ColonyMoods.of(server, o), cargo);
        var mineral = Minerals.dug(server, o.dim());
        for (int i = 0; i < day.sent(); i++) {
            int dug = i == 0 && mineral.isPresent() ? ColonyRules.MINERAL : 0;
            if (dug > 0) d.addDepot(o.town(), Minerals.set(mineral.get()).piece().getId().toString(), dug);
            d.addDepot(o.town(), ColonyRules.product(o.planet(), today, i), ColonyRules.LOT - dug);
        }
        d.putOutpost(o.worked(day.waiting(), today));
        // The spice of the days gone by is written down at the rate they had, before anything about the colony changes.
        // Its soldiers eat before the route sells: spice buys what the land doesn't grow them.
        List<UUID> members = town(server, o).map(t -> RivalCities.members(server, t)).orElse(List.of());
        boolean online = Climates.anyOnline(server, members);
        int stored = Empires.stored(server, o.town(), o.key());
        // Its haulers come in first: spice to the store, minerals to the chests by the Outpost block.
        var haul = dev.primordia.neoforge.civ.vehicle.ColonyVehicles.dawn(server, o, name, Climates.vents(server, o.planet()), mineral.isPresent(), spiceInPeace(server, o), online);
        stored = Math.max(stored, Math.min(ColonyRules.spiceRoom(o), stored + haul.spice()));
        int in = Math.min(haul.minerals(), dev.primordia.core.voyage.CargoLink.ARRIVALS - dev.primordia.core.voyage.CargoLink.count(CargoLinks.of(server, o).in()));
        if (in > 0) d.putCargo(o.town(), o.key(), CargoLinks.of(server, o).arrive(Map.of(Minerals.set(mineral.get()).piece().getId().toString(), in)));
        Empires.setStored(server, o, stored - dev.primordia.neoforge.civ.war.ColonyPosts.dawn(server, o, name, Climates.world(server, o.planet()).rows(), stored,
                online));
        CargoLinks.homeDawn(server, o);
        Depots.dawn(server, o); // before the route sells what is left
        ColonyMoods.dawn(server, o);
        PostHints.dawn(server, o, members);
        if (day.sent() > 0) town(server, o).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS,
                "voyage.outpost.sent", name, day.sent() * ColonyRules.LOT));
        if (!o.buyers().isEmpty()) sell(server, o);
        ColonyLessons.guarded(server, o);
        ColonyThreats.dawn(server, current(server, o), today);
    }

    /** The route sells every whole lot of spice in the store to the Trade Post chosen for it, or with a Market to the one of two that pays more today. The money goes to the town's fund. */
    static void sell(MinecraftServer server, Outpost o) {
        var spice = Climates.spice(server, o.planet());
        int had = Empires.stored(server, o.town(), o.key()), lots = had / dev.primordia.core.voyage.SpiceRules.LOT;
        if (spice.isEmpty() || lots == 0) return;
        String post = o.buyers().stream().max(java.util.Comparator.comparingInt(x -> Empires.routePays(server, o.town(), x, spice.get()))).orElse("");
        int paid = Empires.sellByRoute(server, o.town(), post, spice.get(), lots);
        if (paid <= 0) return; // at war with the post's empire, or it has gone: the spice waits
        Empires.setStored(server, o, had - lots * dev.primordia.core.voyage.SpiceRules.LOT);
        if (!Errands.ships(server, o, post, spice.get(), lots, paid)) sold(server, o.town(), o.planet(), post, spice.get(), lots, paid);
    }

    /** A town is paid for what a colony's route sold: at dawn, or once the freighter of an empire it has a pact with has landed with it. */
    static void sold(MinecraftServer server, UUID town, String planet, String post, dev.primordia.core.voyage.Spice spice, int lots, int paid) {
        Money.earnFund(server, town, paid, MoneyRules.ROUTE);
        NeoForge.EVENT_BUS.post(new dev.primordia.api.event.SpiceRouteEvent(server, town, planet, post, spice.id, lots, paid));
        dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "voyage.outpost.route_sold",
                Climates.name(planet), lots * dev.primordia.core.voyage.SpiceRules.LOT,
                net.minecraft.network.chat.Component.translatable(Empires.item(spice).getDescriptionId()), Climates.name(post), Money.text(paid)));
    }

    /**
     * The most a teammate's ship adds to this outpost's route today: one parked, with nobody aboard, at the outpost
     * or at the home Launch Pad, as a caravan parked at the Market crews its road.
     */
    static int shipLots(MinecraftServer server, Outpost o) {
        Optional<Town> t = town(server, o);
        if (t.isEmpty()) return 0;
        Voyage.Data d = Voyage.Data.get(server);
        Optional<Voyage.Site> pad = d.pad(o.town());
        int best = 0;
        for (UUID member : RivalCities.members(server, t.get())) {
            Optional<ShipRecord> r = d.ship(member);
            Optional<ShipEntity> body = r.flatMap(rec -> Voyage.findBody(server, rec));
            if (body.isEmpty() || body.get().isVehicle()) continue;
            ShipEntity s = body.get();
            boolean here = Voyage.dim(s.level()).equals(o.dim()) && Voyage.parkedAt(s, s.level(), pos(o));
            boolean home = pad.map(site -> Voyage.dim(s.level()).equals(site.dim()) && Voyage.parkedAt(s, s.level(), site.pos())).orElse(false);
            if (here || home) best = Math.max(best, ShipRules.routeLots(r.get().stats()));
        }
        return best;
    }

    /**
     * Moves what the routes brought into the chests and barrels by the home pad. With a player (they used the pad) and
     * no chest with room, they are handed it instead.
     */
    static void unloadDepot(ServerLevel level, UUID town, BlockPos pad, ServerPlayer to) {
        Voyage.Data d = Voyage.Data.get(level.getServer());
        Map<String, Integer> depot = Map.copyOf(d.depot(town));
        if (depot.isEmpty()) return;
        List<Container> stores = Building.containers(level, pad, ColonyRules.HOME_CHESTS);
        if (CargoLinks.homeSends(level.getServer(), town)) stores = stores.stream().filter(c -> !(c instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity)).toList(); // those send
        int handed = 0;
        for (var e : depot.entrySet()) {
            int n = e.getValue();
            while (n > 0) {
                int lot = Math.min(n, ColonyRules.LOT);
                if (!stores.isEmpty() && TownTrade.put(stores, e.getKey(), lot)) n -= lot;
                else if (to != null) {
                    ItemStack s = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey())), lot);
                    if (!to.getInventory().add(s)) to.drop(s, false);
                    n -= lot;
                    handed += lot;
                } else break;
            }
            if (n != e.getValue()) d.addDepot(town, e.getKey(), n - e.getValue());
        }
        if (to != null && handed > 0) Notify.bar(to, Notify.Tone.NEWS, "voyage.outpost.handed", handed);
    }

    // ---- ships and the Outpost block --------------------------------------------------------------------------

    /** Once a second for a ship: set down at a friendly outpost, its tank is filled for free (anti-grind rule 2). */
    static void shipSecond(ServerLevel level, ShipEntity ship) {
        if (ship.owner() == null || !ship.onGround()) return;
        Voyage.Data d = Voyage.Data.get(level.getServer());
        Optional<ShipRecord> r = d.ship(ship.owner());
        if (r.isEmpty() || r.get().fuel() >= r.get().stats().tank()) return;
        String dim = Voyage.dim(level);
        Optional<Town> t = RivalCities.townOf(level.getServer(), ship.owner());
        if (t.isEmpty()) return;
        for (Outpost o : d.outposts(t.get().id()).values()) {
            if (!o.dim().equals(dim) || !Voyage.parkedAt(ship, level, pos(o))) continue;
            d.putShip(r.get().withFuel(r.get().stats().tank()));
            if (level.getServer().getPlayerList().getPlayer(ship.owner()) instanceof ServerPlayer owner)
                Notify.bar(owner, Notify.Tone.NEWS, "voyage.outpost.refuelled", r.get().stats().tank());
            return;
        }
    }

    /**
     * The way home that needs no ship. It is for whoever has none on this planet: with one here, they fly it. A ship left behind is
     * told of, and that a pad calls it back.
     */
    static boolean home(ServerPlayer p) {
        Optional<ShipRecord> rec = Voyage.Data.get(p.server).ship(p.getUUID());
        if (rec.flatMap(r -> Voyage.findBody(p.server, r)).filter(b -> b.level() == p.level()).isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.outpost.fly_home", rec.get().design().name());
            return false;
        }
        if (p.isPassenger()) p.stopRiding();
        Planets.sendHome(p);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.outpost.home");
        rec.ifPresent(r -> Notify.chat(p, Notify.Tone.NOTE, "voyage.outpost.ship_waits", r.design().name()));
        return true;
    }

    /** Using the Outpost block: sneaking goes home; else your ship parked there is refitted (with a Workshop), or the colony's screen opens. */
    static void use(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Optional<Outpost> found = at(p.server, Voyage.dim(level), pos);
        if (found.isEmpty()) return;
        Outpost o = found.get();
        if (!friend(p, o)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.outpost.not_yours", town(p.server, o).map(Town::name).orElse("?"));
            return;
        }
        if (p.isSecondaryUseActive()) {
            home(p);
            return;
        }
        homeIn(p, level, pos);
        Optional<ShipEntity> body = Voyage.Data.get(p.server).ship(p.getUUID()).flatMap(r -> Voyage.findBody(p.server, r));
        if (o.has(TownBuilding.WORKSHOP) && body.isPresent() && Voyage.parkedAt(body.get(), level, pos)) {
            Voyage.openEditor(p, pos);
            return;
        }
        Climates.census(level, o);
        ColonyDesk.open(p, o);
    }

    // ---- the kit and the block --------------------------------------------------------------------------------

    /** The Outpost Kit: use it on the ground of a planet to found your town's outpost there. */
    public static class KitItem extends Item {
        public KitItem(Properties props) {
            super(props);
        }

        @Override
        public InteractionResult useOn(UseOnContext ctx) {
            if (!(ctx.getPlayer() instanceof ServerPlayer p) || !(ctx.getLevel() instanceof ServerLevel level))
                return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
            if (!KitSpot.use(p, KitSpot.of(level, ctx.getClickedPos(), ctx.getClickedFace()))) return InteractionResult.FAIL;
            if (!p.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
            return InteractionResult.SUCCESS;
        }

        /** Used on nothing near: it founds where its light stands. */
        @Override
        public net.minecraft.world.InteractionResultHolder<ItemStack> use(Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
            ItemStack kit = player.getItemInHand(hand);
            if (Planets.entryAt(level).isEmpty()) return net.minecraft.world.InteractionResultHolder.pass(kit);
            if (!(player instanceof ServerPlayer p)) return net.minecraft.world.InteractionResultHolder.consume(kit);
            if (!KitSpot.use(p, KitSpot.of(p).orElse(null))) return net.minecraft.world.InteractionResultHolder.fail(kit);
            if (!p.getAbilities().instabuild) kit.shrink(1);
            return net.minecraft.world.InteractionResultHolder.success(kit);
        }

        @Override
        public void inventoryTick(ItemStack stack, Level level, net.minecraft.world.entity.Entity holder, int slot, boolean selected) {
            if (holder instanceof ServerPlayer p && p.tickCount % KitSpot.EVERY == 0 && (selected || p.getOffhandItem() == stack)) KitSpot.tell(p);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
            lines.add(Notify.text("voyage.outpost.kit_tip").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    /** The Outpost block: the centre of a colony's plan. It can't be broken, so a colony is never lost. */
    public static class OutpostBlock extends Block {
        public static final MapCodec<OutpostBlock> CODEC = simpleCodec(OutpostBlock::new);
        static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 16, 15);

        public OutpostBlock(Properties props) {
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

        /** Food in the hand is for the colony's soldiers, if it has any. */
        @Override
        protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && !p.isSecondaryUseActive() && stack.has(net.minecraft.core.component.DataComponents.FOOD)
                    && at(p.server, Voyage.dim(level), pos).filter(o -> friend(p, o) && dev.primordia.neoforge.civ.war.ColonyPosts.feed(p, o, stack)).isPresent())
                return net.minecraft.world.ItemInteractionResult.SUCCESS;
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl) use(p, sl, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && level instanceof ServerLevel sl) blockGone(sl, pos);
            super.onRemove(state, level, pos, now, moved);
        }
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    static CompoundTag write(Outpost o) {
        CompoundTag t = new CompoundTag();
        t.putUUID("Town", o.town());
        t.putString("Planet", o.planet());
        t.putString("Dim", o.dim());
        t.putLong("Pos", pos(o).asLong());
        t.putInt("Waiting", o.waiting());
        t.putLong("Day", o.day());
        ListTag bl = new ListTag();
        for (TownBuilding.Placed b : o.buildings()) {
            CompoundTag e = new CompoundTag();
            e.putString("Kind", b.kind().id);
            e.putString("Quarter", b.plot().quarter().name());
            e.putInt("Ex", b.plot().ex());
            e.putInt("Ez", b.plot().ez());
            e.putUUID("Order", b.order());
            e.putBoolean("Done", b.done());
            bl.add(e);
        }
        t.put("Buildings", bl);
        ListTag cl = new ListTag();
        for (UUID c : o.colonists()) cl.add(net.minecraft.nbt.NbtUtils.createUUID(c));
        t.put("Colonists", cl);
        t.putInt("Number", o.number());
        t.putLong("Founded", o.founded());
        t.putString("Sells", o.sells());
        if (!o.also().isEmpty()) t.putString("SellsToo", o.also());
        t.putLong("Threat", o.threat());
        return t;
    }

    static Optional<Outpost> read(CompoundTag t) {
        if (!t.hasUUID("Town")) return Optional.empty();
        List<TownBuilding.Placed> buildings = new ArrayList<>();
        for (Tag x : t.getList("Buildings", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            Optional<TownBuilding> kind = TownBuilding.byId(e.getString("Kind"));
            CityPlan.Quarter q;
            try {
                q = CityPlan.Quarter.valueOf(e.getString("Quarter"));
            } catch (IllegalArgumentException bad) {
                continue;
            }
            if (kind.isPresent() && e.hasUUID("Order"))
                buildings.add(new TownBuilding.Placed(kind.get(), new CityPlan.Plot(q, e.getInt("Ex"), e.getInt("Ez")), e.getUUID("Order"), e.getBoolean("Done")));
        }
        List<UUID> colonists = new ArrayList<>();
        for (Tag x : t.getList("Colonists", Tag.TAG_INT_ARRAY)) colonists.add(net.minecraft.nbt.NbtUtils.loadUUID(x));
        BlockPos pos = BlockPos.of(t.getLong("Pos"));
        return Optional.of(new Outpost(t.getUUID("Town"), t.getString("Planet"), t.getString("Dim"), pos.getX(), pos.getY(), pos.getZ(),
                buildings, colonists, t.getInt("Waiting"), t.getLong("Day"),
                t.getInt("Number"), t.getLong("Founded"), t.getString("Sells"), t.getLong("Threat"), t.getString("SellsToo")));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Outpost forTestsSaved(Outpost o) { return read(write(o)).orElseThrow(); }

    public static void forTestsShipSecond(ServerLevel level, ShipEntity ship) {
        shipSecond(level, ship);
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    /** Runs a dawn now, as if {@code days} had passed. */
    public static void forTestsDawn(MinecraftServer server, Outpost o, int days) {
        Outpost now = current(server, o);
        dawn(server, now.worked(now.waiting(), WorldClock.day(server) - days), WorldClock.day(server));
    }

    /** Gives a town a Launch Pad on the books, or takes it off them for null. */
    public static void forTestsPad(MinecraftServer server, UUID town, ServerLevel level, BlockPos at) {
        Voyage.Data d = Voyage.Data.get(server);
        if (at == null) d.pads.remove(town);
        else d.pads.put(town, new Voyage.Site(Voyage.dim(level), at));
        d.setDirty();
    }

    public static boolean forTestsFromHome(MinecraftServer server, Outpost o, boolean on) {
        return CargoLinks.fromHome(server, o, on);
    }

    public static boolean forTestsLink(MinecraftServer server, Outpost o, String to) {
        return CargoLinks.link(server, o, to);
    }

    public static Optional<ColonyRules.Refusal> forTestsRefusal(ServerPlayer p, ServerLevel level, BlockPos pos) {
        return refusal(p, level, pos);
    }

    public static void forTestsUse(ServerPlayer p, ServerLevel level, BlockPos pos) {
        use(p, level, pos);
    }

    /** Marks every building of the outpost finished, as its kin would in time. */
    public static void forTestsFinish(MinecraftServer server, Outpost o) {
        Outpost now = current(server, o);
        Voyage.Data.get(server).putOutpost(now.withBuildings(now.buildings().stream().map(TownBuilding.Placed::finished).toList()));
    }

    /** Takes an outpost away, its block and kin too, so tests start clean. */
    public static void forTestsForget(MinecraftServer server, UUID town) {
        Voyage.Data d = Voyage.Data.get(server);
        for (Outpost o : List.copyOf(d.outposts(town).values())) {
            ServerLevel level = level(server, o.dim());
            if (level != null && level.isLoaded(pos(o))) level.setBlockAndUpdate(pos(o), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            forget(server, o);
            Climates.World w = d.climates.get(o.planet());
            if (w != null) w.devices.removeIf(x -> x.town().equals(town));
        }
        d.depots.remove(town);
        d.setDirty();
    }
}
