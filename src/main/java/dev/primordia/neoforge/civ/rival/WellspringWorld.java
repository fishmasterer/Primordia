package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.ClaimNodes;
import dev.primordia.core.civ.SpiceRoot;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.civ.WellspringRules.Claim;
import dev.primordia.core.civ.WellspringTuning;
import dev.primordia.core.civ.Wellsprings;
import dev.primordia.core.civ.Wellsprings.Site;
import dev.primordia.core.civ.Wellsprings.State;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Wellsprings in the world ({@link Wellsprings} has the rules): where they are, who has each, the rival cities' race
 * for the free ones each day, the guards a city keeps at its own, and what is in each one's store. A town takes a free one by
 * placing an ordinary Claim Post on it ({@code ClaimPosts.place} asks {@link #claimable} and {@link #claimed}), or a city's
 * through {@link WellspringDeals}; its vehicles bring home what it gives ({@code vehicle.WellspringHaul}).
 */
public final class WellspringWorld {
    private WellspringWorld() {}

    public static final String TAG = "PrimordiaWellspringGuard";

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Site> sites = new LinkedHashMap<>();
        /** How many wellsprings each town's Atlas has been given, so a growing Atlas gets more and nothing is redone. */
        final Map<UUID, Integer> seeded = new HashMap<>();
        /** How far each town has got with a city's wellspring, by wellspring and town. */
        final Map<UUID, Map<UUID, Claim>> claims = new HashMap<>();
        /** What vehicles are carrying home, by vehicle. */
        final Map<UUID, Load> loads = new LinkedHashMap<>();
        /** Bribes a city hasn't heard of yet. */
        final List<Bribed> bribed = new ArrayList<>();

        /** Goods aboard a vehicle, and the wellspring they are from, or null for a load from before that was kept. */
        public record Load(Resource good, int n, @javax.annotation.Nullable UUID from) {}

        record Bribed(UUID city, UUID town, String kind) {}

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_wellsprings");
        }

        public List<Site> all() {
            return List.copyOf(sites.values());
        }

        /** A wellspring as it is now. Whoever was winning it from a city starts over once that city has lost it. */
        public void put(Site s) {
            Site was = sites.put(s.id(), s);
            if (was != null && (s.state() != State.CITY || !java.util.Objects.equals(was.who(), s.who()))) claims.remove(s.id());
            setDirty();
        }

        public Optional<Site> get(UUID site) {
            return Optional.ofNullable(sites.get(site));
        }

        public Claim claim(UUID site, UUID town) {
            return claims.getOrDefault(site, Map.of()).getOrDefault(town, Claim.NONE);
        }

        public void putClaim(UUID site, UUID town, Claim c) {
            if (c.empty()) {
                Map<UUID, Claim> m = claims.get(site);
                if (m == null || m.remove(town) == null) return;
                if (m.isEmpty()) claims.remove(site);
            } else if (c.equals(claims.computeIfAbsent(site, k -> new HashMap<>()).put(town, c))) return;
            setDirty();
        }

        public Optional<Load> load(UUID vehicle) {
            return Optional.ofNullable(loads.get(vehicle));
        }

        public void putLoad(UUID vehicle, @javax.annotation.Nullable Load l) {
            if (l == null || l.n() <= 0) loads.remove(vehicle);
            else loads.put(vehicle, l);
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            for (Site s : sites.values()) {
                CompoundTag e = new CompoundTag();
                e.putUUID("Id", s.id());
                e.putString("Dim", s.dim());
                e.putInt("X", s.x());
                e.putInt("Z", s.z());
                e.putString("Kind", s.kind().id);
                e.putString("State", s.state().name().toLowerCase());
                if (s.who() != null) e.putUUID("Who", s.who());
                e.putLong("Day", s.day());
                if (s.post() != null) e.putUUID("Post", s.post());
                e.putInt("Store", s.store());
                e.put("Root", save(s.root()));
                if (s.ridden() > 0) e.putInt("Ridden", s.ridden());
                if (s.surface()) e.putBoolean("Surface", true);
                ListTag by = new ListTag();
                claims.getOrDefault(s.id(), Map.of()).forEach((t, c) -> {
                    CompoundTag k = new CompoundTag();
                    k.putUUID("Town", t);
                    k.putInt("Swayed", c.swayed());
                    k.putInt("Paid", c.paid());
                    by.add(k);
                });
                e.put("Claims", by);
                list.add(e);
            }
            tag.put("Sites", list);
            CompoundTag n = new CompoundTag();
            seeded.forEach((t, c) -> n.putInt(t.toString(), c));
            tag.put("Seeded", n);
            ListTag carried = new ListTag();
            loads.forEach((v, l) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Vehicle", v);
                e.putString("Good", l.good().name().toLowerCase());
                e.putInt("N", l.n());
                if (l.from() != null) e.putUUID("From", l.from());
                carried.add(e);
            });
            tag.put("Loads", carried);
            ListTag bribes = new ListTag();
            for (Bribed b : bribed) {
                CompoundTag e = new CompoundTag();
                e.putUUID("City", b.city());
                e.putUUID("Town", b.town());
                e.putString("Kind", b.kind());
                bribes.add(e);
            }
            tag.put("Bribed", bribes);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.WELLSPRINGS);
        }

        private static CompoundTag save(SpiceRoot r) {
            CompoundTag c = new CompoundTag();
            c.putString("State", r.state().name().toLowerCase());
            c.putInt("Y", r.y());
            c.putInt("Store", r.store());
            c.putBoolean("Reached", r.reached());
            c.putInt("Dug", r.dug());
            c.putInt("Spin", r.spin());
            c.putInt("Steps", r.steps());
            c.putInt("Cut", r.cut());
            if (r.parked()) {
                c.putDouble("ParkX", r.parkX());
                c.putDouble("ParkY", r.parkY());
                c.putDouble("ParkZ", r.parkZ());
            }
            return c;
        }

        private static SpiceRoot root(CompoundTag c) {
            return new SpiceRoot(SpiceRoot.State.byId(c.getString("State")), c.getInt("Y"), c.getInt("Store"), c.getBoolean("Reached"), c.getInt("Dug"), c.getInt("Spin"),
                    c.getInt("Steps"), c.getInt("Cut"), c.contains("ParkY"), c.getDouble("ParkX"), c.getDouble("ParkY"), c.getDouble("ParkZ"));
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.WELLSPRINGS);
            Data d = new Data();
            for (Tag t : tag.getList("Sites", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                Site s = new Site(e.getUUID("Id"), e.getString("Dim"), e.getInt("X"), e.getInt("Z"), Wellsprings.Kind.byId(e.getString("Kind")),
                        State.byId(e.getString("State")), e.hasUUID("Who") ? e.getUUID("Who") : null, e.getLong("Day"),
                        e.hasUUID("Post") ? e.getUUID("Post") : null, e.getInt("Store"), root(e.getCompound("Root")), e.getInt("Ridden"), e.getBoolean("Surface"));
                d.sites.put(s.id(), s);
                for (Tag k : e.getList("Claims", Tag.TAG_COMPOUND)) {
                    CompoundTag c = (CompoundTag) k;
                    d.claims.computeIfAbsent(s.id(), i -> new HashMap<>()).put(c.getUUID("Town"), new Claim(c.getInt("Swayed"), c.getInt("Paid")));
                }
            }
            CompoundTag n = tag.getCompound("Seeded");
            for (String k : n.getAllKeys()) d.seeded.put(UUID.fromString(k), n.getInt(k));
            for (Tag t : tag.getList("Loads", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                for (Resource good : Resource.values())
                    if (good.name().equalsIgnoreCase(e.getString("Good"))) d.loads.put(e.getUUID("Vehicle"), new Load(good, e.getInt("N"), e.hasUUID("From") ? e.getUUID("From") : null));
            }
            for (Tag t : tag.getList("Bribed", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.bribed.add(new Bribed(e.getUUID("City"), e.getUUID("Town"), e.getString("Kind")));
            }
            return d;
        }
    }

    /** The guards standing at each city-held wellspring now. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, List<CreatureEntity>>> standing = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: guard entities at a wellspring now, the holding itself is saved
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> ours = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: entities spawned this session

    /** Whether what a wellspring gives has to be fetched, and one can be had for money or by preaching. Off: it pays each day by itself. */
    public static boolean stores() {
        return RivalCities.enabled() && PrimordiaConfig.get(PrimordiaConfig.WELLSPRING_STORES);
    }

    public static void register() {
        WellspringDeals.register();
        WorldClock.every(20, WellspringWorld::tick);
        WorldClock.everyPlayer(100, WellspringWorld::near);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            // A guard saved with its chunk comes back fresh when someone returns, not from the save.
            if (!e.getLevel().isClientSide() && e.getEntity().getPersistentData().getBoolean(TAG) && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> { standing.get().clear(); ours.get().clear(); });
    }

    // ---- where they are -------------------------------------------------------------------------------------------

    /** Gives a town's Atlas its wellsprings, once its cities are placed; a grown Atlas gets the ones it is short of. */
    static void ensure(MinecraftServer server, Town town) {
        Data d = Data.get(server);
        RivalCityData cities = RivalCityData.get(server);
        String dim = town.hall().dim();
        List<int[]> at = new ArrayList<>();
        for (UUID id : cities.atlas(town.id()))
            cities.get(id).filter(c -> c.dim().equals(dim) && !FreeCities.is(server, id)).ifPresent(c -> at.add(new int[]{c.x(), c.z()}));
        int want = Wellsprings.count(at.size()), have = d.seeded.getOrDefault(town.id(), 0);
        if (want <= have) return;
        Optional<ServerLevel> level = RivalCities.level(server, dim);
        if (level.isEmpty()) return;
        List<int[]> spots = Wellsprings.layout(level.get().getSeed() ^ town.id().getLeastSignificantBits(), town.hall().x(), town.hall().z(), at);
        for (int i = have; i < spots.size(); i++) {
            for (int k = 0; k < 12; k++) {
                int[] xz = k == 0 ? spots.get(i) : Wellsprings.resite(spots.get(i), k);
                if (!fits(server, level.get(), dim, xz[0], xz[1])) continue;
                d.put(new Site(UUID.randomUUID(), dim, xz[0], xz[1], Wellsprings.Kind.values()[xz[2]]));
                break;
            }
        }
        d.seeded.put(town.id(), want);
        d.setDirty();
    }

    /** Dry land, spaced from other wellsprings, cities and Halls, and nobody's land. No chunk is loaded. */
    static boolean fits(MinecraftServer server, ServerLevel level, String dim, int x, int z) {
        for (Site s : Data.get(server).sites.values()) if (s.dim().equals(dim) && s.distanceTo(x, z) < Wellsprings.SPACING) return false;
        for (RivalCity c : RivalCityData.get(server).all()) if (c.dim().equals(dim) && Math.hypot(c.x() - x, c.z() - z) < Wellsprings.SPACING) return false;
        for (Town t : TownSavedData.get(server).all())
            if (t.hall().dim().equals(dim) && Math.hypot(t.hall().x() - x, t.hall().z() - z) < Wellsprings.SPACING) return false;
        var biome = level.getBiome(new BlockPos(x, 64, z));
        if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER)) return false;
        return dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), new BlockPos(x, 64, z)).isEmpty();
    }

    public static Optional<Site> at(MinecraftServer server, String dim, int x, int z) {
        return Wellsprings.at(Data.get(server).all(), dim, x, z);
    }

    // ---- a town's Claim Post ----------------------------------------------------------------------------------------

    /** Why a town can't put its Claim Post on this wellspring now, or empty. */
    public static Optional<String> claimable(MinecraftServer server, Site s, Town town) {
        if (s.state() == State.TOWN && !town.id().equals(s.who()))
            return Optional.of(TownSavedData.get(server).get(s.who()).map(Town::name).orElse("Another town") + " holds this wellspring.");
        if (s.state() == State.CITY) {
            Optional<RivalCity> c = RivalCityData.get(server).get(s.who());
            Optional<Town> holder = RivalActs.holder(server, s.who());
            String name = c.map(RivalCity::name).orElse("A city");
            if (holder.isPresent()) return Optional.of(holder.get().id().equals(town.id())
                    ? name + " answers to you and already works this wellspring for your town."
                    : name + " works this wellspring for " + holder.get().name() + ".");
            return Optional.of(name + (stores() ? " holds this wellspring. Talk to one of its guards." : " holds this wellspring. Beat its guards to free it, or win the city."));
        }
        return Optional.empty();
    }

    /** A town's post now stands on the wellspring. A city that was on its way turns back, a little sore. */
    public static void claimed(MinecraftServer server, Site s, Town town, UUID post) {
        Data d = Data.get(server);
        if (s.state() == State.EYED && s.who() != null) {
            RivalCities.addRelation(server, s.who(), town.id(), Wellsprings.BEATEN_RELATION, "you beat them to a wellspring");
            RivalCityData.get(server).get(s.who()).ifPresent(c -> Notify.eventAll(server, RivalCities.members(server, town), "town",
                    "civ.wellsprings.beat_them_to_it", c.name(), s.kind().displayName));
        }
        d.put(s.heldByTown(town.id(), post, WorldClock.day(server)));
    }

    /** A Claim Post is gone: a wellspring it held is free again. */
    public static void postRemoved(MinecraftServer server, UUID post) {
        Data d = Data.get(server);
        for (Site s : d.all()) if (s.state() == State.TOWN && post.equals(s.post())) d.put(s.free());
    }

    // ---- the day --------------------------------------------------------------------------------------------------

    /** Each day: holdings that lapsed are freed, each wellspring pays, cities on their way arrive, and idle cities set out. */
    public static void newDay(MinecraftServer server) {
        if (!RivalCities.enabled()) return;
        Data d = Data.get(server);
        RivalCityData cities = RivalCityData.get(server);
        TownSavedData towns = TownSavedData.get(server);
        long today = WorldClock.day(server);
        boolean stores = stores();
        hearOfBribes(server, d);
        fleetGone(server, d);
        for (Site was : d.all()) {
            // The city that holds one digs a day further down to its cave.
            Site fuller = was.refilled();
            Site s = was.state() == State.CITY ? fuller.withRoot(fuller.root().dugOn()) : fuller;
            if (!s.equals(was)) d.put(s);
            switch (s.state()) {
                case TOWN -> {
                    Optional<Town> t = towns.get(s.who());
                    Optional<ClaimNodes.Post> post = t.flatMap(x -> towns.posts(x.id()).stream().filter(p -> p.id().equals(s.post())).findFirst());
                    long online = towns.onlineDays(s.who());
                    if (post.isEmpty()) { d.put(s.free()); continue; }
                    if (post.get().faded(online)) {
                        if (!stores || !boughtOff(server, d, s, t.get(), today)) d.put(s.free());
                        continue;
                    }
                    if (!stores) {
                        int own = ClaimNodes.dailyYield(post.get().kind(), post.get().distanceTo(t.get().hall().x(), t.get().hall().z()));
                        pay(server, t.get(), s.kind().good, s.fromCave() && !s.root().reached() ? 0 : Wellsprings.bonus(own) + (s.root().reached() ? Wellsprings.CAVE_YIELD : 0));
                        continue;
                    }
                    if (online - post.get().lastVisit() == ClaimNodes.FADE_DAYS - 1)
                        buyer(server, d, s, today).ifPresent(c -> Notify.eventAll(server, RivalCities.members(server, t.get()), "town",
                                "civ.wellsprings.keeper_tempted", c.name(), s.kind().displayName, s.x(), s.z()));
                    if (s.holds() > was.holds() && s.holds() >= s.most() && !(s.fromCave() && !s.root().reached()))
                        Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.wellsprings.full", s.kind().displayName, s.x(), s.z());
                }
                case CITY -> {
                    Optional<RivalCity> c = cities.get(s.who());
                    if (c.isEmpty()) { d.put(s.free()); continue; }
                    int n = s.cityThrough() ? Wellsprings.CITY_YIELD : 0;
                    if (stores) {
                        int take = s.cityTakes();
                        if (take > 0) d.put(s.taken(take));
                        n = WellspringRules.delivered(take);
                    }
                    Optional<Town> holder = RivalActs.holder(server, s.who());
                    if (holder.isPresent()) pay(server, holder.get(), s.kind().good, n);
                    else RivalCities.payStock(server, s.who(), s.kind().good, n);
                }
                case EYED -> {
                    Optional<RivalCity> c = cities.get(s.who());
                    if (c.isEmpty() || !RivalActs.free(server, s.who())) { d.put(s.free()); continue; }
                    if (today < s.day()) continue;
                    d.put(s.heldByCity(today));
                    tellAtlases(server, s.who(), "civ.wellsprings.city_holds", c.get().name(), s.kind().displayName, s.x(), s.z());
                }
                default -> { }
            }
        }
        dev.primordia.neoforge.home.SpiceVents.dawn(server); // the stores just refilled: each spice wellspring throws its plume
        // Idle cities set out, nearest wellspring first. Hermits keep to themselves.
        for (RivalCity c : cities.all()) {
            if (!c.placed() || c.trait() == RivalTrait.HERMIT || !RivalActs.free(server, c.id()) || FreeCities.is(server, c.id())) continue;
            List<Site> now = d.all();
            if (Wellsprings.busy(c.id(), now)) continue;
            Optional<Site> to = Wellsprings.nearestOpen(c.id(), c.dim(), c.x(), c.z(), now, today);
            if (to.isEmpty()) continue;
            d.put(to.get().eyedBy(c.id(), today));
            tellAtlases(server, c.id(), "civ.wellsprings.city_sets_out", c.name(), to.get().kind().displayName, to.get().x(), to.get().z(), Wellsprings.MOVE_DAYS);
        }
    }

    /** Cities hear of the bribes their guards took, once a member of the town that paid is on. */
    private static void hearOfBribes(MinecraftServer server, Data d) {
        for (Data.Bribed b : List.copyOf(d.bribed)) {
            Optional<Town> t = TownSavedData.get(server).get(b.town());
            Optional<RivalCity> c = RivalCityData.get(server).get(b.city());
            if (t.isPresent() && c.isPresent() && RivalCities.members(server, t.get()).stream().noneMatch(m -> server.getPlayerList().getPlayer(m) != null)) continue;
            d.bribed.remove(b);
            d.setDirty();
            if (t.isEmpty() || c.isEmpty()) continue;
            int by = WellspringRules.bribeRelation();
            RivalCities.addRelation(server, b.city(), b.town(), by, "you bribed its guards");
            Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.DANGER, "civ.wellsprings.bribe_heard", c.get().name(),
                    Wellsprings.Kind.byId(b.kind()).displayName, by);
        }
    }

    /** What was aboard a vehicle that is no more is lost. */
    private static void fleetGone(MinecraftServer server, Data d) {
        if (d.loads.isEmpty()) return;
        var fleets = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(server);
        Set<UUID> all = new HashSet<>();
        for (Town t : TownSavedData.get(server).all()) all.addAll(fleets.fleet(t.id()).keySet());
        if (d.loads.keySet().retainAll(all)) d.setDirty();
    }

    /** The nearest city with none that would pay the keeper of a post nobody visits. */
    private static Optional<RivalCity> buyer(MinecraftServer server, Data d, Site s, long today) {
        long price = Math.round(WellspringTuning.now().bribe() / WellspringRules.MONEY_A_GOOD);
        return RivalCityData.get(server).all().stream().filter(c -> c.placed() && c.dim().equals(s.dim()) && c.trait() != RivalTrait.HERMIT && c.amount(Resource.WEALTH) >= price
                        && s.distanceTo(c.x(), c.z()) <= RivalCityData.get(server).rings().wide(Wellsprings.REACH) && RivalActs.free(server, c.id()) && !FreeCities.is(server, c.id()) && !Wellsprings.busy(c.id(), d.all()))
                .min(java.util.Comparator.comparingDouble(c -> s.distanceTo(c.x(), c.z())));
    }

    /** A post nobody visited for days: a city that wants the wellspring pays its keeper, and holds it at once. */
    private static boolean boughtOff(MinecraftServer server, Data d, Site s, Town t, long today) {
        Optional<RivalCity> c = buyer(server, d, s, today);
        if (c.isEmpty()) return false;
        RivalCities.takeStock(server, c.get().id(), Resource.WEALTH, Math.round(WellspringTuning.now().bribe() / WellspringRules.MONEY_A_GOOD));
        d.put(s.eyedBy(c.get().id(), today).heldByCity(today));
        Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.wellsprings.keeper_bought", c.get().name(), s.kind().displayName, s.x(), s.z());
        return true;
    }

    /** Goods from a wellspring come to a town. */
    public static void pay(MinecraftServer server, Town t, Resource good, int n) {
        if (n <= 0) return;
        if (good == Resource.FOOD) dev.primordia.neoforge.tribe.Tribes.storeFood(server, t.id(), n);
        else dev.primordia.neoforge.civ.TownStores.add(server, t.id(), good, n, dev.primordia.core.money.MoneyRules.WELLSPRING);
    }

    /** Every town whose Atlas shows the city hears of it. */
    static void tellAtlases(MinecraftServer server, UUID city, String key, Object... args) {
        RivalCityData cities = RivalCityData.get(server);
        for (Town t : TownSavedData.get(server).all())
            if (cities.atlas(t.id()).contains(city)) Notify.eventAll(server, RivalCities.members(server, t), "town", key, args);
    }

    /** Somebody stands in the cave under a spice wellspring for the first time. */
    public static void caveReached(ServerPlayer p, Site s) {
        Data.get(p.server).put(s.withRoot(s.root().found()));
        Set<UUID> told = new HashSet<>(List.of(p.getUUID()));
        RivalCities.townOf(p.server, p.getUUID()).filter(t -> s.state() == State.TOWN && t.id().equals(s.who())).ifPresent(t -> told.addAll(RivalCities.members(p.server, t)));
        Notify.eventAll(p.server, List.copyOf(told), "town", "civ.wellsprings.cave_reached", s.kind().displayName, s.root().store());
        for (UUID id : told) {
            ServerPlayer one = p.server.getPlayerList().getPlayer(id);
            if (one != null) dev.primordia.neoforge.progress.Prompts.done(one, dev.primordia.core.journal.InstinctPrompts.Prompt.CAVE);
        }
    }

    // ---- being there ------------------------------------------------------------------------------------------------

    /** A town's member near a wellspring sees where it is and reads how it stands above the hotbar. */
    static void near(ServerPlayer p) {
        if (!RivalCities.enabled()) return;
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) return;
        if (p.getVehicle() != null && Data.get(p.server).load(p.getVehicle().getUUID()).isPresent()) return; // it reads how full its vehicle is
        String dim = p.level().dimension().location().toString();
        for (Site s : Data.get(p.server).all()) {
            if (!s.dim().equals(dim) || s.distanceTo(p.getBlockX(), p.getBlockZ()) > Wellsprings.SPRING) continue;
            if (s.caveMark().equals("closed") && stores() && s.state() == State.TOWN && s.who().equals(t.get().id()) && s.fromCave()) dev.primordia.neoforge.progress.Prompts.show(p, dev.primordia.core.journal.InstinctPrompts.Prompt.CAVE);
            ServerLevel level = p.serverLevel();
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.x(), s.z());
            level.sendParticles(p, ParticleTypes.END_ROD, true, s.x() + 0.5, y + 2.5, s.z() + 0.5, 30, 0.2, 2.0, 0.2, 0.01);
            Notify.bar(p, Component.literal(s.kind().displayName + ". " + (stores() ? brief(p.server, s, t.get()) : line(p.server, s, t.get()))).withStyle(ChatFormatting.GOLD));
            return;
        }
    }

    /** Few enough words for the action bar. */
    private static String brief(MinecraftServer server, Site s, Town viewer) {
        String who = s.state() == State.TOWN ? TownSavedData.get(server).get(s.who()).map(Town::name).orElse("Another town")
                : s.who() == null ? "" : RivalCityData.get(server).get(s.who()).map(RivalCity::name).orElse("A city");
        String how = switch (s.state()) {
            case FREE -> "Free";
            case EYED -> who + " is on its way";
            case CITY -> who + " holds it";
            case TOWN -> viewer.id().equals(s.who()) ? "Yours" : who + " holds it";
        };
        String good = " " + s.kind().good.name().toLowerCase();
        if (!s.fromCave()) return how + ". " + s.store() + good + " in it" + (s.surface() && s.root().open() ? ", and more deep below." : ".");
        return how + (s.root().reached() ? ". " + s.root().store() + good + " in its cave." : ". Its" + good + " lies in a cave deep below.");
    }

    /** The three bars a town has at a city's wellspring. */
    public static dev.primordia.core.civ.rival.Bars bars(MinecraftServer server, Site s, UUID town) {
        List<CreatureEntity> guards = standing.get().get(s.id());
        int down = guards == null ? 0 : (int) guards.stream().filter(g -> g.getRemovalReason() == Entity.RemovalReason.KILLED || !g.isRemoved() && !g.isAlive()).count();
        return Data.get(server).claim(s.id(), town).bars(down);
    }

    /** The wellspring this creature guards. */
    static Optional<Site> guardedBy(MinecraftServer server, Entity e) {
        for (var g : standing.get().entrySet())
            if (g.getValue().stream().anyMatch(x -> x == e)) return Data.get(server).get(g.getKey());
        return Optional.empty();
    }

    /** Whether nobody but the city itself has a say in who gets this wellspring: a city holds it, and no town holds the city. */
    static boolean cityOwn(MinecraftServer server, Site s) {
        return s.state() == State.CITY && RivalActs.holder(server, s.who()).isEmpty();
    }

    /** How a wellspring stands for a town, in one line. */
    public static String line(MinecraftServer server, Site s, Town viewer) {
        String who = "";
        boolean yours = false;
        if (s.state() == State.TOWN) {
            who = TownSavedData.get(server).get(s.who()).map(Town::name).orElse("Another town");
            yours = viewer.id().equals(s.who());
        } else if (s.who() != null && s.state() != State.FREE) {
            who = RivalCityData.get(server).get(s.who()).map(RivalCity::name).orElse("A city");
            yours = s.state() == State.CITY && RivalActs.holder(server, s.who()).filter(h -> h.id().equals(viewer.id())).isPresent();
            Optional<Town> other = s.state() == State.CITY && !yours ? RivalActs.holder(server, s.who()) : Optional.empty();
            if (other.isPresent()) return who + " works it for " + other.get().name() + ".";
        }
        if (!stores()) return Wellsprings.describeSimple(s, who, yours, WorldClock.day(server));
        String line = Wellsprings.describe(s, who, yours, WorldClock.day(server));
        return s.state() == State.CITY && !yours ? line + " " + dev.primordia.core.civ.rival.AtlasView.leading(bars(server, s, viewer.id())) + "." : line;
    }

    static void tick(MinecraftServer server) {
        if (!RivalCities.enabled()) return;
        for (Site s : Data.get(server).all()) {
            if (s.state() == State.CITY && RivalActs.holder(server, s.who()).isEmpty()) step(server, s);
            else despawn(s.id());
        }
    }

    /** A city's guards stand while someone from a town is near; all of them killed frees the wellspring. */
    static void step(MinecraftServer server, Site s) {
        Optional<ServerLevel> lvl = RivalCities.level(server, s.dim());
        if (lvl.isEmpty()) return;
        ServerLevel level = lvl.get();
        BlockPos spot = new BlockPos(s.x(), 0, s.z());
        List<ServerPlayer> near = visitors(server, level, s);
        List<CreatureEntity> guards = standing.get().get(s.id());
        if (guards == null) {
            if (!near.isEmpty() && level.isLoaded(spot)) spawn(level, s);
            return;
        }
        boolean gone = false;
        List<CreatureEntity> alive = new ArrayList<>();
        for (CreatureEntity c : guards) {
            if (c.isAlive() && !c.isRemoved()) alive.add(c);
            else if (c.getRemovalReason() != null && c.getRemovalReason() != Entity.RemovalReason.KILLED) gone = true;
        }
        if (alive.isEmpty() && !gone && !guards.isEmpty()) { beaten(server, level, s, near); return; }
        if (alive.isEmpty() || near.isEmpty()) { despawn(s.id()); return; } // unloaded or left alone: they come back with the next visitor
        for (CreatureEntity c : alive) {
            // Guards leave passers-by alone and answer anyone who strikes one of them.
            LivingEntity target = c.getTarget();
            if (target != null && target.isAlive()) continue;
            LivingEntity struck = null;
            for (CreatureEntity g : alive) if (g.getLastHurtByMob() != null && g.getLastHurtByMob().isAlive()) struck = g.getLastHurtByMob();
            if (struck != null) c.setTarget(struck);
            else if (c.getNavigation().isDone() && c.blockPosition().distSqr(new BlockPos(s.x(), c.getBlockY(), s.z())) > 64)
                c.getNavigation().moveTo(s.x() + 0.5, c.getY(), s.z() + 0.5, 1.0);
        }
    }

    static List<ServerPlayer> visitors(MinecraftServer server, ServerLevel level, Site s) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players())
            if (p.isAlive() && !p.isSpectator() && s.distanceTo(p.getBlockX(), p.getBlockZ()) <= Wellsprings.SPRING * 2
                    && RivalCities.townOf(server, p.getUUID()).isPresent()) out.add(p);
        return out;
    }

    static void spawn(ServerLevel level, Site s) {
        Optional<RivalCity> city = RivalCityData.get(level.getServer()).get(s.who());
        List<CreatureEntity> out = new ArrayList<>();
        standing.get().put(s.id(), out);
        if (city.isEmpty()) return;
        for (int i = 0; i < Wellsprings.GUARDS; i++) {
            double angle = i * Math.PI * 2 / Wellsprings.GUARDS;
            int x = s.x() + (int) Math.round(Math.cos(angle) * 3), z = s.z() + (int) Math.round(Math.sin(angle) * 3);
            if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            guard(level, city.get(), new Vec3(x + 0.5, y, z + 0.5), (float) Math.toDegrees(angle), Component.literal(city.get().name() + " wellspring guard")).ifPresent(out::add);
        }
    }

    /** One of a city's people who stands somewhere for as long as someone sees it. It is never saved: {@link #dismiss} it. */
    static Optional<CreatureEntity> guard(ServerLevel level, RivalCity city, Vec3 at, float yaw, net.minecraft.network.chat.MutableComponent name) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(city.species()).map(sp -> sp.body());
        CreatureEntity e = body.isEmpty() ? null : Primordia.CREATURE.get().create(level);
        if (e == null) return Optional.empty();
        e.setGenome(body.get());
        e.moveTo(at.x, at.y, at.z, yaw, 0);
        e.setGroupOwner(Owner.settlement(city.id()));
        e.setPersistenceRequired();
        e.getPersistentData().putBoolean(TAG, true);
        e.setCustomName(name.withStyle(ChatFormatting.YELLOW));
        ours.get().add(e.getUUID());
        if (level.addFreshEntity(e)) return Optional.of(e);
        ours.get().remove(e.getUUID());
        return Optional.empty();
    }

    static void dismiss(CreatureEntity e) {
        ours.get().remove(e.getUUID());
        if (e.isAlive() && !e.isRemoved()) e.discard();
    }

    /** Every guard is down: the wellspring is free, the city stays away a while, and it remembers who did it. */
    static void beaten(MinecraftServer server, ServerLevel level, Site s, List<ServerPlayer> near) {
        despawn(s.id());
        Data.get(server).put(s.drivenOff(WorldClock.day(server)));
        String city = RivalCityData.get(server).get(s.who()).map(RivalCity::name).orElse("The city");
        Set<UUID> told = new HashSet<>();
        for (ServerPlayer p : near) {
            Optional<Town> t = RivalCities.townOf(server, p.getUUID());
            if (t.isEmpty() || !told.add(t.get().id())) continue;
            RivalCities.addRelation(server, s.who(), t.get().id(), Wellsprings.FORCE_RELATION, "you drove its guards off a wellspring");
            Notify.eventAll(server, RivalCities.members(server, t.get()), "town", "civ.wellsprings.guards_beaten", city, s.kind().displayName,
                    Wellsprings.GRACE_DAYS);
        }
    }

    /** Its guards go home. */
    static void despawn(UUID site) {
        List<CreatureEntity> guards = standing.get().remove(site);
        if (guards == null) return;
        for (CreatureEntity c : guards) dismiss(c);
    }

    // ---- tests ----------------------------------------------------------------------------------------------------

    public static Site forTestsAdd(MinecraftServer server, String dim, int x, int z, Wellsprings.Kind kind) {
        Site s = new Site(UUID.randomUUID(), dim, x, z, kind);
        Data.get(server).put(s);
        return s;
    }

    public static Optional<Site> forTestsGet(MinecraftServer server, UUID id) {
        return Optional.ofNullable(Data.get(server).sites.get(id));
    }

    public static void forTestsPut(MinecraftServer server, Site s) {
        Data.get(server).put(s);
    }

    public static void forTestsStep(MinecraftServer server, UUID id) {
        forTestsGet(server, id).ifPresent(s -> step(server, s));
    }

    public static List<CreatureEntity> forTestsGuards(UUID id) {
        return standing.get().getOrDefault(id, List.of());
    }

    public static void forTestsForget(MinecraftServer server, UUID id) {
        despawn(id);
        Data d = Data.get(server);
        d.claims.remove(id);
        if (d.sites.remove(id) != null) d.setDirty();
    }
}
