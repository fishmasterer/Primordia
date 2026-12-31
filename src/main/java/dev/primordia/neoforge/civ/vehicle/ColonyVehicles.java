package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.core.civ.vehicle.Errand;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehiclePay;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.HaulRules;
import dev.primordia.core.voyage.fight.StarWar;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.ColonyThreats;
import dev.primordia.neoforge.voyage.Minerals;
import dev.primordia.neoforge.voyage.Outposts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import java.util.stream.Stream;

/**
 * Vehicles built at a colony (docs/colonies.md, "Vehicles"; the rules are {@link HaulRules}): a saved design, built by the colony's Works
 * and ready at the next dawn. They are the town's vehicles like any other and count toward its limits, but never leave their planet.
 * What each hauler brings is worked out at dawn, loaded or not; its driving, and a war vehicle's going out to a raid, are for whoever is there to see.
 */
public final class ColonyVehicles {
    private ColonyVehicles() {}

    /** A vehicle being built, or built and not yet stood anywhere because nobody has been near since. */
    record Build(String code, @Nullable UUID saved, @Nullable UUID builder, boolean ready) {}

    /** One that was built here: what it is sent for, the slots of its hold, and whether it is a war vehicle. */
    record Built(HaulRules.Job job, int slots, boolean armed) {}

    record Yard(Optional<Build> build, Map<UUID, Built> all) {
        static final Yard NONE = new Yard(Optional.empty(), Map.of());

        Yard with(@Nullable Build b) {
            return new Yard(Optional.ofNullable(b), all);
        }

        Yard with(UUID vehicle, @Nullable Built b) {
            Map<UUID, Built> next = new LinkedHashMap<>(all);
            if (b == null) next.remove(vehicle);
            else next.put(vehicle, b);
            return new Yard(build, next);
        }
    }

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_colony_vehicles";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        private final Map<UUID, Map<String, Yard>> towns = new LinkedHashMap<>();

        static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        Yard of(Outpost o) {
            return towns.getOrDefault(o.town(), Map.of()).getOrDefault(o.key(), Yard.NONE);
        }

        void put(Outpost o, Yard y) {
            Map<String, Yard> of = towns.computeIfAbsent(o.town(), k -> new LinkedHashMap<>());
            if (y.equals(Yard.NONE)) of.remove(o.key());
            else of.put(o.key(), y);
            if (of.isEmpty()) towns.remove(o.town());
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            towns.forEach((town, of) -> of.forEach((colony, y) -> {
                CompoundTag t = new CompoundTag();
                t.putUUID("Town", town);
                t.putString("Colony", colony);
                y.build().ifPresent(b -> {
                    CompoundTag e = new CompoundTag();
                    e.putString("Design", b.code());
                    if (b.saved() != null) e.putUUID("Saved", b.saved());
                    if (b.builder() != null) e.putUUID("Builder", b.builder());
                    e.putBoolean("Ready", b.ready());
                    t.put("Build", e);
                });
                ListTag all = new ListTag();
                y.all().forEach((id, b) -> {
                    CompoundTag e = new CompoundTag();
                    e.putUUID("Id", id);
                    e.putString("Job", b.job().name());
                    e.putInt("Slots", b.slots());
                    e.putBoolean("Armed", b.armed());
                    all.add(e);
                });
                t.put("Vehicles", all);
                l.add(t);
            }));
            tag.put("Colonies", l);
            return Versioned.stamp(tag, SaveFormats.COLONY_VEHICLES);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.COLONY_VEHICLES);
            Data d = new Data();
            for (Tag x : tag.getList("Colonies", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                if (!t.hasUUID("Town") || t.getString("Colony").isEmpty()) continue;
                Map<UUID, Built> all = new LinkedHashMap<>();
                for (Tag y : t.getList("Vehicles", Tag.TAG_COMPOUND)) {
                    CompoundTag e = (CompoundTag) y;
                    if (e.hasUUID("Id")) all.put(e.getUUID("Id"), new Built(HaulRules.Job.byId(e.getString("Job")), e.getInt("Slots"), e.getBoolean("Armed")));
                }
                CompoundTag b = t.getCompound("Build");
                d.towns.computeIfAbsent(t.getUUID("Town"), k -> new LinkedHashMap<>()).put(t.getString("Colony"), new Yard(b.getString("Design").isEmpty() ? Optional.empty()
                        : Optional.of(new Build(b.getString("Design"), b.hasUUID("Saved") ? b.getUUID("Saved") : null, b.hasUUID("Builder") ? b.getUUID("Builder") : null, b.getBoolean("Ready"))), all));
            }
            return d;
        }
    }

    /** Where a colony's build is counted among the town's: at its Outpost block. */
    private static GlobalPos place(ServerLevel level, Outpost o) {
        return GlobalPos.of(level.dimension(), new BlockPos(o.x(), o.y(), o.z()));
    }

    /** Whether a vehicle was built at a colony, and so stays on its planet. */
    static boolean stays(MinecraftServer server, UUID vehicle) {
        return Data.get(server).towns.values().stream().flatMap(m -> m.values().stream()).anyMatch(y -> y.all().containsKey(vehicle));
    }

    // ---- orders -----------------------------------------------------------------------------------------------------

    private static boolean no(ServerPlayer p, net.minecraft.network.chat.Component why) {
        Notify.bar(p, Notify.Tone.NOTE, "voyage.haul.no", why);
        return false;
    }

    private static boolean no(ServerPlayer p, String why, Object... args) {
        return no(p, Notify.text("voyage.haul.no." + why, args));
    }

    /** Whether a player has a design this colony could build. */
    public static boolean hasDesign(ServerPlayer p, Outpost o) {
        return designs(p, o.town()).stream().anyMatch(e -> FleetRules.domain(e.design().orElseThrow()) == VehiclePart.Domain.LAND);
    }

    /** Whether a town has built, or is building, a vehicle at any colony. */
    public static boolean any(MinecraftServer server, UUID town) {
        return Data.get(server).towns.containsKey(town);
    }

    /** The designs a player may build from: their own, then the town's shelf. */
    private static List<DesignEntry> designs(ServerPlayer p, UUID town) {
        VehicleSavedData data = VehicleSavedData.get(p.server);
        return Stream.concat(data.garage(p.getUUID()).stream(), data.shelf(town).stream()).filter(e -> e.design().isPresent()).toList();
    }

    /**
     * The colony's Works begins a saved design. It costs what the design costs at home, from the player's pockets and the chests and barrels by the
     * Outpost block, and its money.
     */
    public static boolean build(ServerPlayer p, Outpost o, UUID design, List<Container> stores) {
        Optional<Town> t = TownSavedData.get(p.server).get(o.town());
        if (t.isEmpty() || !Roles.check(p, t.get(), TownRoles.Act.BUILD)) return false;
        Data data = Data.get(p.server);
        Yard yard = data.of(o);
        if (!o.has(TownBuilding.WORKSHOP)) return no(p, "works");
        if (yard.build().isPresent()) return no(p, "busy");
        VehicleDesign d = designs(p, o.town()).stream().filter(e -> e.id().equals(design)).findFirst().flatMap(DesignEntry::design).orElse(null);
        if (d == null) return no(p, "design");
        if (!VehicleRules.problems(d, false).isEmpty() || FleetRules.domain(d) != VehiclePart.Domain.LAND) return no(p, "land");
        if (Vehicles.unpaidToday(p.server, o.town())) return no(p, "upkeep");
        var full = Vehicles.full(p.server, o.town(), d);
        if (full.isPresent()) return no(p, full.get());
        boolean free = p.getAbilities().instabuild;
        var best = Vehicles.fleet(p.server, o.town()).purposes();
        int price = free ? 0 : FleetRules.price(d, best);
        if (price > Money.reach(p, o.town())) return no(p, "money", Money.text(price));
        if (!free) {
            Map<String, Integer> cost = FleetRules.cost(d, best), pockets = new HashMap<>(), near = new HashMap<>();
            for (String key : cost.keySet()) {
                pockets.put(key, Vehicles.count(p, key));
                near.put(key, count(stores, key));
            }
            VehiclePay.Plan plan = VehiclePay.plan(cost, pockets, near, 0);
            if (!plan.paid()) return no(p, "items", Vehicles.itemWords(plan.lacks()), plan.have(), cost.get(plan.lacks()));
            if (price > 0 && !Money.payForTown(p, o.town(), price, MoneyRules.VEHICLE)) return no(p, "money", Money.text(price));
            plan.pockets().forEach((key, n) -> Vehicles.take(p, key, n));
            plan.chests().forEach((key, n) -> take(stores, key, n));
        }
        data.put(o, yard.with(new Build(d.encode(), design, p.getUUID(), false)));
        VehicleSavedData.get(p.server).startBuild(o.town(), place(p.serverLevel(), o), FleetRules.purpose(d) == FrameStats.Purpose.HARVESTER, FleetRules.domain(d));
        Notify.bar(p, Notify.Tone.NEWS, "voyage.haul.begun", d.name());
        return true;
    }

    private static boolean plain(ItemStack s, String key) {
        return !s.isEmpty() && s.isComponentsPatchEmpty() && Vehicles.matches(s, key);
    }

    private static int count(List<Container> stores, String key) {
        int n = 0;
        for (Container c : stores) for (int i = 0; i < c.getContainerSize(); i++) if (plain(c.getItem(i), key)) n += c.getItem(i).getCount();
        return n;
    }

    private static void take(List<Container> stores, String key, int n) {
        for (Container c : stores) for (int i = 0; i < c.getContainerSize() && n > 0; i++) if (plain(c.getItem(i), key)) {
            n -= c.removeItem(i, n).getCount();
            c.setChanged();
        }
    }

    /** Sends one of the colony's haulers for the other thing. */
    public static boolean turn(ServerPlayer p, Outpost o, UUID vehicle) {
        Data data = Data.get(p.server);
        Built b = data.of(o).all().get(vehicle);
        if (b == null || HaulRules.brings(b.slots()) == 0) return false;
        data.put(o, data.of(o).with(vehicle, new Built(b.job() == HaulRules.Job.SPICE ? HaulRules.Job.MINERALS : HaulRules.Job.SPICE, b.slots(), b.armed())));
        return true;
    }

    // ---- a new day --------------------------------------------------------------------------------------------------

    /** The middle of each finished Works. */
    private static List<int[]> works(Outpost o) {
        return o.buildings().stream().filter(b -> b.kind() == TownBuilding.WORKSHOP && b.done())
                .map(b -> new int[]{o.x() + b.plot().minX() + CityPlan.PLOT / 2, o.z() + b.plot().minZ() + CityPlan.PLOT / 2}).toList();
    }

    /** What its haulers bring. The spice is halved as the colony's own is while its star is newly won by war ({@link Outposts#unrest}). */
    private static HaulRules.Haul haul(MinecraftServer server, Outpost o, List<int[]> vents, boolean mineral, int made) {
        Yard y = Data.get(server).of(o);
        var fleet = VehicleSavedData.get(server).fleet(o.town());
        HaulRules.Haul all = HaulRules.haul(y.all().entrySet().stream().filter(e -> fleet.containsKey(e.getKey())).filter(e -> {
            VehicleEntity v = Vehicles.find(server, o.town(), e.getKey());
            return v == null || !v.knockedOut();
        }).map(e -> new HaulRules.Hauler(e.getValue().job(), e.getValue().slots())).toList(), HaulRules.free(vents, works(o), o.x(), o.z()).size(), mineral, made);
        return new HaulRules.Haul(halved(server, o, all.spice()), all.minerals());
    }

    private static int halved(MinecraftServer server, Outpost o, int spice) { return spice > 0 && Outposts.unrest(server, o) > 0 ? StarWar.half(spice) : spice; }

    /**
     * A dawn at a colony: what was being built is ready, and its haulers come in. Nothing moves while the whole town is away.
     *
     * @param vents   the planet's spice vents, none where it grows no spice
     * @param mineral whether it has a mineral of its own
     * @param made    the spice the colony makes itself a dawn, before a newly won star halves it
     */
    public static HaulRules.Haul dawn(MinecraftServer server, Outpost o, String colony, List<int[]> vents, boolean mineral, int made, boolean online) {
        Data data = Data.get(server);
        Yard y = data.of(o);
        if (y.equals(Yard.NONE) || !online) return new HaulRules.Haul(0, 0);
        var fleet = VehicleSavedData.get(server).fleet(o.town());
        for (UUID id : List.copyOf(y.all().keySet())) if (!fleet.containsKey(id)) y = y.with(id, null); // scrapped or wrecked
        if (y.build().filter(b -> !b.ready()).isPresent()) {
            Build b = y.build().get();
            y = y.with(new Build(b.code(), b.saved(), b.builder(), true));
            String name = VehicleDesign.decode(b.code()).map(VehicleDesign::name).orElse("");
            Notify.chatAll(server, members(server, o.town()), Notify.Tone.NEWS, "voyage.haul.ready", name, colony);
        }
        data.put(o, y);
        return haul(server, o, vents, mineral, made);
    }

    private static List<UUID> members(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town).map(t -> RivalCities.members(server, t)).orElse(List.of());
    }

    private static Built built(HaulRules.Job job, VehicleEntity v) {
        return new Built(job, v.holdSlots(), VehicleRules.armed(v.design()));
    }

    /** How far apart vehicles stand on the street before the Works, and how many places there are. */
    private static final int APART = 6, BERTHS = 6;

    /** Where a colony's vehicle stands: on the street before the first Works, on the side of the Outpost block. The first place nothing stands in, from its own on. */
    private static BlockPos berth(ServerLevel level, Outpost o, int own) {
        BlockPos first = null;
        for (int k = 0; k < BERTHS; k++) {
            BlockPos at = place(o, own + k);
            if (first == null) first = at;
            if (level.getEntitiesOfClass(VehicleEntity.class, new net.minecraft.world.phys.AABB(at).inflate(1.5, 4, 1.5)).isEmpty()) return at;
        }
        return first;
    }

    /** Every few seconds while the colony is loaded: a vehicle that is ready is stood by its Works. */
    public static void tick(ServerLevel level, Outpost o) {
        MinecraftServer server = level.getServer();
        Data data = Data.get(server);
        // A vehicle rebuilt with more or less hold brings more or less, and one given a weapon defends.
        data.of(o).all().forEach((id, was) -> {
            if (level.getEntity(id) instanceof VehicleEntity v && !built(was.job(), v).equals(was)) data.put(o, data.of(o).with(id, built(was.job(), v)));
        });
        rounds(level, o);
        Build b = data.of(o).build().filter(Build::ready).orElse(null);
        if (b == null) return;
        VehicleDesign d = VehicleDesign.decode(b.code()).orElse(null);
        if (d == null) {
            data.put(o, data.of(o).with(null));
            VehicleSavedData.get(server).endBuild(place(level, o));
            return;
        }
        BlockPos at = berth(level, o, data.of(o).all().size());
        if (!level.isPositionEntityTicking(at)) return;
        VehicleEntity v = Vehicles.spawn(level, at, d, o.town(), 0);
        if (v == null) return;
        v.setHome(new BlockPos(o.x(), o.y(), o.z()));
        v.setPlate(VehiclePlate.made(dev.primordia.neoforge.clock.WorldClock.day(server)));
        VehicleSavedData all = VehicleSavedData.get(server);
        all.endBuild(place(level, o));
        all.addVehicle(o.town(), v.getUUID(), d.name(), b.saved());
        Vehicles.noteJob(level, v);
        data.put(o, data.of(o).with(null).with(v.getUUID(), built(HaulRules.Job.SPICE, v)));
    }

    /** A colony is no more. Its vehicles stay the town's, where they are; what was being built is lost with its Works. */
    public static void colonyGone(MinecraftServer server, Outpost o, @Nullable ServerLevel level) {
        Data data = Data.get(server);
        if (data.of(o).build().isPresent() && level != null) VehicleSavedData.get(server).endBuild(place(level, o));
        if (level != null) for (UUID id : data.of(o).all().keySet()) if (level.getEntity(id) instanceof VehicleEntity v && ours(v)) park(v);
        data.put(o, Yard.NONE);
    }

    // ---- seen at work -----------------------------------------------------------------------------------------------

    /** Whether a player is near enough to a place to see a vehicle drive there. */
    static boolean watched(ServerLevel level, double x, double z) {
        return level.players().stream().anyMatch(p -> !p.isSpectator() && Math.hypot(p.getX() - x, p.getZ() - z) < HaulRules.SEEN);
    }

    /** Whether its crew is about the colony's work, or waits to be told of it; anything else is an order of a player's. */
    private static boolean ours(VehicleEntity v) {
        return v.trip() != null && v.trip().what == Errand.COLONY || v.waitsForOrder();
    }

    /** Whether the colony may send it anywhere: whole, on the ground, no player aboard and under no player's order. */
    private static boolean free(VehicleEntity v) {
        return v.isAlive() && !v.knockedOut() && !v.refitting() && !v.aloft() && v.getPassengers().stream().noneMatch(e -> e instanceof Player)
                && (ours(v) || v.crewMode() == CrewOrders.Mode.NONE);
    }

    /** Its crew climbs out where it stands. */
    private static void park(VehicleEntity v) {
        v.setCrew(CrewOrders.Mode.NONE, null);
        List<Entity> crew = List.copyOf(v.getPassengers());
        v.ejectPassengers();
        crew.forEach(Drivers::recheck);
    }

    /** The colonists who are there and on their feet. */
    private static List<CreatureEntity> hands(ServerLevel level, Outpost o) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID id : o.colonists()) if (level.getEntity(id) instanceof CreatureEntity c && c.isAlive() && !c.isDowned() && !c.isBaby() && !c.isPassenger() && !Drivers.busy(c)) out.add(c);
        return out;
    }

    /** Sends the nearest colonist who can drive it to its seat, if so many more stay on foot. */
    private static boolean crew(ServerLevel level, Outpost o, VehicleEntity v, int stay) {
        List<CreatureEntity> hands = hands(level, o);
        return hands.size() > stay && hands.stream().filter(c -> Drivers.refusal(v, c).isEmpty()).min(Comparator.comparingDouble(c -> c.distanceToSqr(v)))
                .filter(c -> Drivers.send(c, v, null).isEmpty()).isPresent();
    }

    /** Sends it to a place, or home. Where its place on the street is goes with it, as where it set out from. */
    private static void drive(VehicleEntity v, BlockPos home, double x, double z) {
        v.setTrip(new Errands.Trip(Errand.COLONY, null, x, z, home.getX() + 0.5, home.getZ() + 0.5));
    }

    private static void home(VehicleEntity v, BlockPos home) {
        drive(v, home, home.getX() + 0.5, home.getZ() + 0.5);
    }

    private static boolean homeward(Errands.Trip t) {
        return t.x == t.fromX && t.z == t.fromZ;
    }

    /** The place of its own that one has on the street, whatever stands in it now. */
    private static BlockPos place(Outpost o, int own) {
        int[] by = works(o).stream().findFirst().orElse(new int[]{o.x(), o.z()});
        int i = own % BERTHS;
        return new BlockPos(by[0] + (o.x() < by[0] ? -1 : 1) * (CityPlan.PLOT / 2 + 2), o.y(), by[1] + (i % 2 == 0 ? 1 : -1) * (i + 1) / 2 * APART);
    }

    /** Out from the Outpost block to dig, each vehicle its own way, on dry ground; null where there is none. */
    @Nullable
    private static double[] digs(ServerLevel level, Outpost o, UUID id) {
        for (int i = 0; i < 8; i++) {
            double a = (Math.floorMod(id.hashCode(), 8) + i) * Math.PI / 4;
            double x = o.x() + HaulRules.DIGS * Math.cos(a), z = o.z() + HaulRules.DIGS * Math.sin(a);
            BlockPos at = BlockPos.containing(x, o.y(), z);
            if (level.isPositionEntityTicking(at) && level.getFluidState(level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at).below()).isEmpty())
                return new double[]{x, z};
        }
        return null;
    }

    /**
     * Every few seconds while the colony is loaded: its haulers go back and forth with a colonist at the helm while somebody is near, and stand
     * parked otherwise. What they bring is worked out at dawn whatever becomes of this, so nothing is lost if one can't get through.
     */
    private static void rounds(ServerLevel level, Outpost o) {
        Map<UUID, Built> all = Data.get(level.getServer()).of(o).all();
        List<UUID> ids = List.copyOf(all.keySet());
        List<HaulRules.Hauler> can = new ArrayList<>();
        for (UUID id : ids) // one that can't go leaves its vent to the next, as at dawn
            can.add(new HaulRules.Hauler(all.get(id).job(), level.getEntity(id) instanceof VehicleEntity v && v.knockedOut() ? 0 : all.get(id).slots()));
        List<int[]> vents = HaulRules.free(Climates.vents(level.getServer(), o.planet()), works(o), o.x(), o.z());
        int[] sent = HaulRules.sent(can, vents.size(), Minerals.dug(level.getServer(), o.dim()).isPresent());
        boolean seen = watched(level, o.x(), o.z()), fight = ColonyThreats.fighting(o);
        for (int i = 0; i < sent.length; i++) {
            if (!(level.getEntity(ids.get(i)) instanceof VehicleEntity v) || !free(v)) continue;
            BlockPos home = place(o, i);
            Errands.Trip t = v.trip();
            if (!seen && !watched(level, v.getX(), v.getZ())) {
                if (!ours(v)) continue;
                park(v);
                BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, berth(level, o, i));
                if (v.distanceToSqr(at.getCenter()) > APART * APART && Math.abs(at.getY() - o.y()) <= 6) v.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                continue;
            }
            if (fight && all.get(ids.get(i)).armed()) continue; // it has other work
            double[] to = fight || sent[i] == HaulRules.STANDS_BY || !Errands.enabled() ? null
                    : sent[i] == HaulRules.DIGGING ? digs(level, o, ids.get(i)) : new double[]{vents.get(sent[i])[0] + 0.5, vents.get(sent[i])[1] + 0.5};
            if (v.waitsForOrder()) {
                if (to == null) home(v, home);
                else drive(v, home, to[0], to[1]);
            } else if (t == null) {
                if (to != null && v.getPassengers().isEmpty() && Drivers.coming(v) == 0) crew(level, o, v, 1); // somebody stays to mind the colony
            } else if (to == null && !homeward(t)) home(v, home);
            else if (t.there && t.left <= 0) {
                if (to == null) park(v);
                else if (homeward(t)) drive(v, home, to[0], to[1]);
                else home(v, home);
            }
        }
    }

    // ---- when it is attacked ----------------------------------------------------------------------------------------

    /** How many Turrets its war vehicles count as: one each, {@link HaulRules#DEFENDS} at most, and none for one that is knocked out. */
    public static int turrets(MinecraftServer server, Outpost o) {
        Yard y = Data.get(server).of(o);
        if (y.all().isEmpty()) return 0;
        var fleet = VehicleSavedData.get(server).fleet(o.town());
        return (int) y.all().entrySet().stream().filter(e -> e.getValue().armed() && fleet.containsKey(e.getKey())).filter(e -> {
            VehicleEntity v = Vehicles.find(server, o.town(), e.getKey());
            return v == null || !v.knockedOut();
        }).limit(HaulRules.DEFENDS).count();
    }

    /** The colony's war vehicles that go out when it is attacked and somebody is there. */
    private static List<VehicleEntity> guards(ServerLevel level, Outpost o) {
        return Data.get(level.getServer()).of(o).all().entrySet().stream().filter(e -> e.getValue().armed())
                .map(e -> level.getEntity(e.getKey()) instanceof VehicleEntity v && free(v) ? v : null).filter(java.util.Objects::nonNull).limit(HaulRules.DEFENDS).toList();
    }

    /** A second of an attack somebody is there for: its war vehicles are crewed, by a hauler's driver if nobody else is free, and drive at the nearest foe. */
    public static void meet(ServerLevel level, Outpost o, List<? extends LivingEntity> foes) {
        if (!Errands.enabled()) return;
        List<UUID> ids = List.copyOf(Data.get(level.getServer()).of(o).all().keySet());
        for (VehicleEntity v : guards(level, o)) {
            LivingEntity foe = foes.stream().filter(f -> f.isAlive() && Math.hypot(f.getX() - o.x(), f.getZ() - o.z()) <= HaulRules.LEASH)
                    .min(Comparator.comparingDouble(v::distanceToSqr)).orElse(null);
            if (!ours(v)) {
                if (!v.getPassengers().isEmpty() || Drivers.coming(v) > 0 || crew(level, o, v, 0)) continue;
                for (UUID id : ids) if (level.getEntity(id) instanceof VehicleEntity h && !VehicleRules.armed(h.design()) && free(h) && ours(h)) {
                    park(h); // its driver is free, and is sent the next second
                    break;
                }
                continue;
            }
            BlockPos home = place(o, ids.indexOf(v.getUUID()));
            if (v.trip() == null || foe != null && v.trip().there) home(v, home);
            v.trip().foe = foe == null ? null : foe.getUUID();
        }
    }

    /** A shot from each of them with a bolt thrower or a catapult at the nearest foe in reach, as hard as a Turret's: what each foe is dealt is added up. */
    public static void volley(ServerLevel level, Outpost o, List<? extends LivingEntity> foes, ToDoubleFunction<LivingEntity> hurt, Map<LivingEntity, Double> hits) {
        for (VehicleEntity v : guards(level, o)) {
            if (!ours(v) || v.driver() == null || !v.stats().boltThrower() && !v.stats().catapult()) continue;
            foes.stream().filter(f -> f.isAlive() && f.distanceToSqr(v) <= HaulRules.REACH * HaulRules.REACH).min(Comparator.comparingDouble(v::distanceToSqr)).ifPresent(f -> {
                BoltThrowers.show(level, v, f);
                hits.merge(f, hurt.applyAsDouble(f), Double::sum);
            });
        }
    }

    // ---- the screen -------------------------------------------------------------------------------------------------

    /** What the Vehicles tab shows. */
    public static CompoundTag screen(ServerPlayer p, Outpost o, List<int[]> vents, boolean mineral, int made, List<Container> stores) {
        CompoundTag t = new CompoundTag();
        Yard y = Data.get(p.server).of(o);
        t.putBoolean("Works", o.has(TownBuilding.WORKSHOP));
        t.putBoolean("May", TownSavedData.get(p.server).get(o.town()).filter(x -> Roles.may(p.server, x, p.getUUID(), TownRoles.Act.BUILD)).isPresent());
        y.build().flatMap(b -> VehicleDesign.decode(b.code())).ifPresent(d -> t.putString("Building", d.name()));
        var best = Vehicles.fleet(p.server, o.town()).purposes();
        ListTag designs = new ListTag();
        for (DesignEntry e : designs(p, o.town())) {
            VehicleDesign d = e.design().orElseThrow();
            if (FleetRules.domain(d) != VehiclePart.Domain.LAND) continue;
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", e.id());
            c.putString("Name", d.name());
            c.putString("Design", d.encode());
            c.putBoolean("Armed", VehicleRules.armed(d));
            c.putInt("Brings", HaulRules.brings(VehicleRules.holdSlots(VehicleRules.stats(d).cargo())));
            c.putInt("Price", FleetRules.price(d, best));
            ListTag cost = new ListTag();
            FleetRules.cost(d, best).forEach((key, n) -> {
                CompoundTag i = new CompoundTag();
                i.putString("Item", Vehicles.itemWords(key));
                i.putInt("N", n);
                i.putInt("Have", Vehicles.count(p, key) + count(stores, key));
                cost.add(i);
            });
            c.put("Cost", cost);
            designs.add(c);
        }
        t.put("Designs", designs);
        ListTag here = new ListTag();
        var fleet = VehicleSavedData.get(p.server).fleet(o.town());
        y.all().forEach((id, b) -> {
            if (!fleet.containsKey(id)) return;
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", id);
            c.putString("Name", fleet.get(id));
            c.putString("Job", b.job().name());
            c.putBoolean("Armed", b.armed());
            VehicleEntity v = Vehicles.find(p.server, o.town(), id);
            if (v != null) {
                c.putString("Design", v.design().encode());
                c.putBoolean("Down", v.knockedOut());
            }
            c.putInt("Brings", HaulRules.brings(b.slots()));
            here.add(c);
        });
        t.put("Here", here);
        t.putInt("Money", Money.reach(p, o.town()));
        HaulRules.Haul h = haul(p.server, o, vents, mineral, made);
        t.putInt("Spice", h.spice());
        t.putInt("Minerals", h.minerals());
        t.putInt("Defends", turrets(p.server, o));
        t.putInt("SpiceMost", halved(p.server, o, HaulRules.spiceMost(made)));
        t.putInt("Vents", HaulRules.free(vents, works(o), o.x(), o.z()).size());
        t.putBoolean("Mineral", mineral);
        return t;
    }

    /** A vehicle ready to be stood at a colony, as after the dawn that finished it. */
    public static void forTestsReady(MinecraftServer server, Outpost o, VehicleDesign d) {
        Data.get(server).put(o, Data.get(server).of(o).with(new Build(d.encode(), null, null, true)));
    }

    /** Whether its crew is out on the colony's work, and after a foe if so asked. */
    public static boolean forTestsOut(VehicleEntity v, boolean foe) {
        return v.trip() != null && v.trip().what == Errand.COLONY && !v.getPassengers().isEmpty() && (!foe || v.trip().foe != null);
    }

    public static boolean forTestsSaved(MinecraftServer server) {
        CompoundTag t = Data.get(server).save(new CompoundTag(), server.registryAccess());
        return Data.load(t, server.registryAccess()).towns.equals(Data.get(server).towns);
    }
}
