package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.VehicleBook;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehiclePart.Domain;
import dev.primordia.core.civ.vehicle.VehicleRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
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
 * Vehicles, readable with nobody online: each player's garage of saved designs, each town's shelf of them, every vehicle a
 * town or player owns or is building, for the daily upkeep and the limit, those they lost and what lies about of them. What is kept
 * for a town is kept in the same way for a player with vehicles of their own, under the player's id ({@link Owners}).
 */
public final class VehicleSavedData extends SavedData {
    public static final String NAME = "primordia_vehicles";
    public static final Factory<VehicleSavedData> FACTORY = new Factory<>(VehicleSavedData::new, VehicleSavedData::load, null);

    /** Each player's own designs, and those a town's members share, the last saved first. */
    private final Map<UUID, List<DesignEntry>> garages = new LinkedHashMap<>(), shelves = new LinkedHashMap<>();

    /**
     * A vehicle a town owns.
     *
     * @param design the saved design it was built from, or null where there is none
     * @param adopt  it is from before vehicles knew their design, so {@code design} is only the one with its name: that is put right once it is loaded
     */
    private record Craft(String name, @Nullable UUID design, boolean adopt) {}

    /** The keepers of what follows that are players with vehicles of their own; the others are towns. */
    private final Set<UUID> own = new HashSet<>();

    private final Map<UUID, Map<UUID, Craft>> fleets = new LinkedHashMap<>();
    /** The vehicles a town lost, the last first. */
    private final Map<UUID, List<LostVehicle>> lost = new LinkedHashMap<>();

    /** What lies about of a town's wrecked vehicles, the oldest first. */
    private final Map<UUID, List<Wreck>> wrecks = new LinkedHashMap<>();

    /** The town's vehicles that harvest, which have a limit of their own. */
    private final Map<UUID, Set<UUID>> harvesters = new HashMap<>();
    /** The vehicles that go on water or in the air. All others are land vehicles. */
    private final Map<UUID, Domain> domains = new HashMap<>();
    /** What a town's Workshops are building, by where the Workshop is. */
    private final Map<UUID, Map<GlobalPos, Job>> builds = new LinkedHashMap<>();

    /** What is being built: whether it is for harvesting, and what it goes on. */
    private record Job(boolean harvests, Domain domain) {}

    /** Where each vehicle is that a crew is out with, so that it can be loaded and go on. */
    private final Map<UUID, GlobalPos> out = new LinkedHashMap<>();
    /** Where each vehicle was last seen, to within {@link #SEEN_WITHIN} blocks, and those on their way home. */
    private final Map<UUID, GlobalPos> seen = new LinkedHashMap<>();
    private final Map<UUID, Tows.Tow> tows = new LinkedHashMap<>();
    private static final int SEEN_WITHIN = 8;
    /** The loading posts of every world. */
    private final Map<GlobalPos, LoadingPosts.Post> posts = new LinkedHashMap<>();

    public static VehicleSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    Map<GlobalPos, LoadingPosts.Post> posts() {
        return java.util.Collections.unmodifiableMap(posts);
    }

    Optional<LoadingPosts.Post> post(GlobalPos at) {
        return Optional.ofNullable(posts.get(at));
    }

    /** Notes what a loading post does, or with null that it is gone. */
    void putPost(GlobalPos at, @Nullable LoadingPosts.Post post) {
        if (post == null ? posts.remove(at) != null : !post.equals(posts.put(at, post))) setDirty();
    }

    /** Whether a keeper of vehicles is a player, with vehicles of their own, and not a town. */
    public boolean own(UUID keeper) {
        return own.contains(keeper);
    }

    /** Notes that a player keeps vehicles of their own. */
    public void keepsOwn(UUID player) {
        if (own.add(player)) setDirty();
    }

    /** A player's own designs. */
    public List<DesignEntry> garage(UUID player) {
        return garages.getOrDefault(player, List.of());
    }

    /** The designs a town's members share. */
    public List<DesignEntry> shelf(UUID town) {
        return shelves.getOrDefault(town, List.of());
    }

    /** What a design is saved with: a new id, who saved it and when. */
    public static DesignEntry entry(VehicleDesign d, String author, @Nullable UUID by, long day) {
        return new DesignEntry(UUID.randomUUID(), d.name(), d.encode(), author, Optional.ofNullable(by), day, day, false);
    }

    /** Puts a design in a player's garage by the rules of {@link VehicleBook}. Returns it as it is kept, or empty if there is no room. */
    public Optional<DesignEntry> keep(UUID player, DesignEntry fresh) {
        return changed(garages, player, VehicleBook.keep(garage(player), VehicleRules.GARAGE_SIZE, fresh));
    }

    /** Puts a design on a town's shelf, as {@link #keep}. */
    public Optional<DesignEntry> share(UUID town, DesignEntry fresh) {
        return changed(shelves, town, VehicleBook.keep(shelf(town), VehicleRules.SHELF_SIZE, fresh));
    }

    /** One place a design was found: the garage or the shelf it is in. */
    public record Found(DesignEntry entry, boolean onShelf) {}

    /** The design with this id in the player's garage or on the town's shelf. */
    public Optional<Found> design(UUID player, UUID town, UUID id) {
        for (DesignEntry e : garage(player)) if (e.id().equals(id)) return Optional.of(new Found(e, false));
        for (DesignEntry e : shelf(town)) if (e.id().equals(id)) return Optional.of(new Found(e, true));
        return Optional.empty();
    }

    /** Puts a design in place of the one with this id, by whoever may. */
    Optional<DesignEntry> replace(boolean onShelf, UUID owner, UUID id, VehicleDesign d, long day) {
        return changed(onShelf ? shelves : garages, owner, VehicleBook.replace(onShelf ? shelf(owner) : garage(owner), id, d, day));
    }

    /** Lets go of one design for another, by whoever may. */
    Optional<DesignEntry> swap(boolean onShelf, UUID owner, UUID go, DesignEntry fresh) {
        return changed(onShelf ? shelves : garages, owner, onShelf ? VehicleBook.swap(shelf(owner), VehicleRules.SHELF_SIZE, go, fresh) : VehicleBook.swap(garage(owner), VehicleRules.GARAGE_SIZE, go, fresh));
    }

    void delete(boolean onShelf, UUID owner, UUID id) {
        (onShelf ? shelves : garages).put(owner, VehicleBook.delete(onShelf ? shelf(owner) : garage(owner), id));
        setDirty();
    }

    void lock(UUID town, UUID id, boolean on) {
        shelves.put(town, VehicleBook.lock(shelf(town), id, on));
        setDirty();
    }

    private Optional<DesignEntry> changed(Map<UUID, List<DesignEntry>> in, UUID owner, VehicleBook.Kept kept) {
        if (kept.as().isPresent()) {
            in.put(owner, kept.book());
            setDirty();
        }
        return kept.as();
    }

    /** The saved design a vehicle like this is built from: the player's own, else the town's. */
    @Nullable
    public UUID designOf(@Nullable UUID player, UUID town, VehicleDesign d) {
        return (player == null ? Optional.<DesignEntry>empty() : VehicleBook.has(garage(player), d.name(), d.encode()))
                .or(() -> VehicleBook.has(shelf(town), d.name(), d.encode())).map(DesignEntry::id).orElse(null);
    }

    /** The vehicles a town owns: entity id to the design's name. */
    public Map<UUID, String> fleet(UUID town) {
        Map<UUID, String> out = new HashMap<>();
        fleets.getOrDefault(town, Map.of()).forEach((id, c) -> out.put(id, c.name()));
        return Map.copyOf(out);
    }

    /** How many of the town's vehicles were built from each saved design. */
    public Map<UUID, Integer> built(UUID town) {
        Map<UUID, Integer> out = new HashMap<>();
        for (Craft c : fleets.getOrDefault(town, Map.of()).values()) if (c.design() != null) out.merge(c.design(), 1, Integer::sum);
        return out;
    }

    /** The saved design one of the town's vehicles was built from, if that is known. */
    public Optional<UUID> designOf(UUID town, UUID vehicle) {
        return Optional.ofNullable(fleets.getOrDefault(town, Map.of()).get(vehicle)).map(Craft::design);
    }

    public void addVehicle(UUID town, UUID vehicle, String name) {
        addVehicle(town, vehicle, name, null);
    }

    public void addVehicle(UUID town, UUID vehicle, String name, @Nullable UUID design) {
        fleets.computeIfAbsent(town, k -> new LinkedHashMap<>()).put(vehicle, new Craft(name, design, false));
        setDirty();
    }

    /**
     * A vehicle from before they knew their design is loaded: the design of its name is right if it is the same vehicle, else
     * another on the town's shelf that is; and with none its own is put there, if there is room.
     */
    public void adopt(UUID town, UUID vehicle, VehicleDesign d) {
        Craft c = fleets.getOrDefault(town, Map.of()).get(vehicle);
        if (c == null || !c.adopt()) return;
        addVehicle(town, vehicle, c.name(), shelf(town).stream().filter(e -> like(e, d)).min(java.util.Comparator.comparing(e -> !e.id().equals(c.design())))
                .or(() -> share(town, entry(d, "", null, 0))).map(DesignEntry::id).orElse(null));
    }

    /** Whether an entry is the same vehicle, perhaps in a line of an older kind. */
    private static boolean like(DesignEntry e, VehicleDesign d) {
        return e.same(d.encode()) || e.design().filter(x -> x.withName("").encode().equals(d.withName("").encode())).isPresent();
    }

    /** The vehicles a town lost, the last first. */
    public List<LostVehicle> lost(UUID town) {
        return lost.getOrDefault(town, List.of());
    }

    public void lose(UUID town, LostVehicle v) {
        List<LostVehicle> all = new ArrayList<>(lost(town));
        all.add(0, v);
        lost.put(town, List.copyOf(all.subList(0, Math.min(all.size(), LostVehicle.MOST))));
        setDirty();
    }

    /** A lost vehicle is built again, and no longer lost. */
    Optional<LostVehicle> found(UUID town, UUID vehicle) {
        Optional<LostVehicle> v = lost(town).stream().filter(l -> l.id().equals(vehicle)).findFirst();
        if (v.isPresent()) {
            lost.put(town, lost(town).stream().filter(l -> !l.id().equals(vehicle)).toList());
            setDirty();
        }
        return v;
    }

    /** What lies about of a town's wrecked vehicles, the oldest first. */
    List<Wreck> wrecks(UUID town) {
        return wrecks.getOrDefault(town, List.of());
    }

    Set<UUID> townsWithWrecks() {
        return Set.copyOf(wrecks.keySet());
    }

    Optional<Wreck> wreck(UUID id) {
        return wrecks.values().stream().flatMap(List::stream).filter(w -> w.id.equals(id)).findFirst();
    }

    Optional<UUID> townOfWreck(UUID id) {
        return wrecks.entrySet().stream().filter(e -> e.getValue().stream().anyMatch(w -> w.id.equals(id))).map(Map.Entry::getKey).findFirst();
    }

    void addWreck(UUID town, Wreck w) {
        w.hold.addListener(c -> setDirty());
        List<Wreck> all = new ArrayList<>(wrecks(town));
        all.add(w);
        wrecks.put(town, List.copyOf(all));
        setDirty();
    }

    void removeWreck(UUID id) {
        UUID town = townOfWreck(id).orElse(null);
        if (town == null) return;
        List<Wreck> left = wrecks(town).stream().filter(w -> !w.id.equals(id)).toList();
        if (left.isEmpty()) wrecks.remove(town);
        else wrecks.put(town, left);
        setDirty();
    }

    public void removeVehicle(UUID town, UUID vehicle) {
        Map<UUID, Craft> f = fleets.get(town);
        if (f != null && f.remove(vehicle) != null) setDirty();
        Set<UUID> h = harvesters.get(town);
        if (h != null && h.remove(vehicle)) setDirty();
        if (domains.remove(vehicle) != null) setDirty();
        setOut(vehicle, null);
        if (seen.remove(vehicle) != null) setDirty();
        setTow(vehicle, null);
    }

    /** Which town has a vehicle. */
    public Optional<UUID> townOf(UUID vehicle) {
        return fleets.entrySet().stream().filter(e -> e.getValue().containsKey(vehicle)).map(Map.Entry::getKey).findFirst();
    }

    /** Where a vehicle was when it was last loaded. */
    public Optional<GlobalPos> seen(UUID vehicle) {
        return Optional.ofNullable(seen.get(vehicle));
    }

    /** Notes where one of the town's vehicles is, once it has gone some way. */
    public void see(UUID town, UUID vehicle, GlobalPos at) {
        GlobalPos was = seen.get(vehicle);
        if (!fleets.getOrDefault(town, Map.of()).containsKey(vehicle) || was != null && was.dimension().equals(at.dimension()) && was.pos().closerThan(at.pos(), SEEN_WITHIN)) return;
        seen.put(vehicle, at);
        setDirty();
    }

    /** The vehicles on their way home. */
    public Map<UUID, Tows.Tow> tows() {
        return Map.copyOf(tows);
    }

    public Optional<Tows.Tow> tow(UUID vehicle) {
        return Optional.ofNullable(tows.get(vehicle));
    }

    void setTow(UUID vehicle, @Nullable Tows.Tow tow) {
        if (!java.util.Objects.equals(tow == null ? tows.remove(vehicle) : tows.put(vehicle, tow), tow)) setDirty();
    }

    /** Notes whether one of the town's vehicles harvests. */
    public void setHarvester(UUID town, UUID vehicle, boolean harvests) {
        if (!fleets.getOrDefault(town, Map.of()).containsKey(vehicle) || harvesters.getOrDefault(town, Set.of()).contains(vehicle) == harvests) return;
        if (harvests) harvesters.computeIfAbsent(town, k -> new HashSet<>()).add(vehicle);
        else harvesters.get(town).remove(vehicle);
        setDirty();
    }

    /** Notes whether one of the town's vehicles goes on land, on water or in the air. */
    public void setDomain(UUID town, UUID vehicle, Domain domain) {
        if (!fleets.getOrDefault(town, Map.of()).containsKey(vehicle) || domains.getOrDefault(vehicle, Domain.LAND) == domain) return;
        if (domain == Domain.LAND) domains.remove(vehicle);
        else domains.put(vehicle, domain);
        setDirty();
    }

    public void startBuild(UUID town, GlobalPos workshop, boolean harvests, Domain domain) {
        builds.computeIfAbsent(town, k -> new LinkedHashMap<>()).put(workshop, new Job(harvests, domain));
        setDirty();
    }

    /** The Workshop there is done, or gone. */
    public void endBuild(GlobalPos workshop) {
        for (Map<GlobalPos, Job> b : builds.values()) if (b.remove(workshop) != null) setDirty();
    }

    /** Every vehicle out on an errand, and where it is. */
    public Map<UUID, GlobalPos> out() {
        return Map.copyOf(out);
    }

    /** Notes where a vehicle out on an errand is; null once it isn't. */
    public void setOut(UUID vehicle, @Nullable GlobalPos at) {
        if (!java.util.Objects.equals(at == null ? out.remove(vehicle) : out.put(vehicle, at), at)) setDirty();
    }

    /** How many vehicles the town has that harvest, or that don't, those being built at its Workshops with them. */
    public int count(UUID town, boolean harvesting) {
        int all = fleets.getOrDefault(town, Map.of()).size(), h = harvesters.getOrDefault(town, Set.of()).size();
        return (harvesting ? h : all - h) + (int) builds.getOrDefault(town, Map.of()).values().stream().filter(b -> b.harvests() == harvesting).count();
    }

    /** How many the town has that go on land, on water or in the air and don't harvest, those being built with them. */
    public int count(UUID town, Domain domain) {
        Set<UUID> h = harvesters.getOrDefault(town, Set.of());
        return (int) (fleets.getOrDefault(town, Map.of()).keySet().stream().filter(v -> !h.contains(v) && domains.getOrDefault(v, Domain.LAND) == domain).count()
                + builds.getOrDefault(town, Map.of()).values().stream().filter(b -> !b.harvests() && b.domain() == domain).count());
    }

    private static String id(Domain d) {
        return d.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static Optional<Domain> domain(CompoundTag e) {
        return FleetRules.KINDS.stream().filter(d -> id(d).equals(e.getString("Domain"))).findFirst();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag towns = new ListTag();
        Set<UUID> ids = new java.util.LinkedHashSet<>(shelves.keySet());
        ids.addAll(fleets.keySet());
        ids.addAll(builds.keySet());
        ids.addAll(lost.keySet());
        ids.addAll(wrecks.keySet());
        ids.addAll(own);
        for (UUID id : ids) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Town", id);
            if (own.contains(id)) c.putBoolean("Own", true); // it is a player
            c.put("Shelf", designs(shelf(id)));
            ListTag f = new ListTag();
            fleets.getOrDefault(id, Map.of()).forEach((v, craft) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Id", v);
                e.putString("Name", craft.name());
                if (craft.design() != null) e.putUUID("Design", craft.design());
                if (craft.adopt()) e.putBoolean("Adopt", true);
                e.putBoolean("Harvests", harvesters.getOrDefault(id, Set.of()).contains(v));
                e.putString("Domain", id(domains.getOrDefault(v, Domain.LAND)));
                if (out.containsKey(v)) e.put("Out", pos(out.get(v)));
                if (seen.containsKey(v)) e.put("Seen", pos(seen.get(v)));
                if (tows.containsKey(v)) {
                    CompoundTag tow = pos(tows.get(v).workshop());
                    tow.putLong("At", tows.get(v).at());
                    e.put("Tow", tow);
                }
                f.add(e);
            });
            c.put("Fleet", f);
            ListTag w = new ListTag();
            builds.getOrDefault(id, Map.of()).forEach((at, job) -> {
                CompoundTag e = pos(at);
                e.putBoolean("Harvests", job.harvests());
                e.putString("Domain", id(job.domain()));
                w.add(e);
            });
            c.put("Builds", w);
            ListTag l = new ListTag();
            for (LostVehicle v : lost(id)) l.add(v.save());
            c.put("Lost", l);
            ListTag broken = new ListTag();
            for (Wreck x : wrecks(id)) broken.add(x.save(registries));
            c.put("Wrecks", broken);
            towns.add(c);
        }
        tag.put("Towns", towns);
        ListTag players = new ListTag();
        garages.forEach((id, all) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Player", id);
            c.put("Designs", designs(all));
            players.add(c);
        });
        tag.put("Garages", players);
        ListTag stand = new ListTag();
        posts.forEach((at, post) -> stand.add(post.save(at)));
        tag.put("Posts", stand);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.VEHICLES);
    }

    /** Takes what vehicles go on from the saved designs they were built from. One with none counts as a land vehicle until it is loaded and shows its own. */
    private void guessDomains(Set<UUID> vehicles) {
        Map<UUID, DesignEntry> all = new HashMap<>();
        for (var book : List.of(garages, shelves)) for (List<DesignEntry> l : book.values()) for (DesignEntry e : l) all.put(e.id(), e);
        for (Map<UUID, Craft> f : fleets.values()) f.forEach((v, craft) -> {
            if (vehicles.contains(v) && craft.design() != null) Optional.ofNullable(all.get(craft.design())).flatMap(DesignEntry::design).map(FleetRules::domain)
                    .filter(on -> on != Domain.LAND).ifPresent(on -> domains.put(v, on));
        });
    }

    private static ListTag designs(List<DesignEntry> all) {
        ListTag out = new ListTag();
        for (DesignEntry d : all) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", d.id());
            c.putString("Name", d.name());
            c.putString("Code", d.code());
            c.putString("Author", d.author());
            d.by().ifPresent(by -> c.putUUID("By", by));
            c.putLong("Created", d.created());
            c.putLong("Updated", d.updated());
            c.putBoolean("Locked", d.locked());
            out.add(c);
        }
        return out;
    }

    /** Every design in the file, those this version of the game can't read with them. */
    private static List<DesignEntry> designs(ListTag saved) {
        List<DesignEntry> out = new ArrayList<>();
        for (Tag t : saved) {
            CompoundTag c = (CompoundTag) t;
            out.add(new DesignEntry(c.hasUUID("Id") ? c.getUUID("Id") : UUID.randomUUID(), c.getString("Name"), c.getString("Code"), c.getString("Author"),
                    c.hasUUID("By") ? Optional.of(c.getUUID("By")) : Optional.empty(), c.getLong("Created"), c.getLong("Updated"), c.getBoolean("Locked")));
        }
        return List.copyOf(out);
    }

    static CompoundTag pos(GlobalPos at) {
        CompoundTag e = new CompoundTag();
        e.putString("Dim", at.dimension().location().toString());
        e.putIntArray("Pos", new int[]{at.pos().getX(), at.pos().getY(), at.pos().getZ()});
        return e;
    }

    static Optional<GlobalPos> pos(CompoundTag e) {
        int[] at = e.getIntArray("Pos");
        ResourceLocation dim = ResourceLocation.tryParse(e.getString("Dim"));
        return at.length != 3 || dim == null ? Optional.empty()
                : Optional.of(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), new BlockPos(at[0], at[1], at[2])));
    }

    public static VehicleSavedData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.VEHICLES);
        VehicleSavedData d = new VehicleSavedData();
        Set<UUID> unknown = new HashSet<>(); // those saved before what they go on was
        for (Tag t : tag.getList("Towns", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("Town")) continue;
            UUID id = c.getUUID("Town");
            if (c.getBoolean("Own")) d.own.add(id);
            List<DesignEntry> shelf = designs(c.getList("Shelf", Tag.TAG_COMPOUND));
            if (!shelf.isEmpty()) d.shelves.put(id, shelf);
            Map<UUID, Craft> f = new LinkedHashMap<>();
            for (Tag e : c.getList("Fleet", Tag.TAG_COMPOUND)) {
                CompoundTag v = (CompoundTag) e;
                if (!v.hasUUID("Id")) continue;
                f.put(v.getUUID("Id"), new Craft(v.getString("Name"), v.hasUUID("Design") ? v.getUUID("Design") : null, v.getBoolean("Adopt")));
                pos(v.getCompound("Out")).ifPresent(at -> d.out.put(v.getUUID("Id"), at));
                pos(v.getCompound("Seen")).ifPresent(at -> d.seen.put(v.getUUID("Id"), at));
                pos(v.getCompound("Tow")).ifPresent(at -> d.tows.put(v.getUUID("Id"), new Tows.Tow(at, v.getCompound("Tow").getLong("At"))));
                if (v.getBoolean("Harvests")) d.harvesters.computeIfAbsent(id, k -> new HashSet<>()).add(v.getUUID("Id"));
                domain(v).ifPresentOrElse(on -> {
                    if (on != Domain.LAND) d.domains.put(v.getUUID("Id"), on);
                }, () -> unknown.add(v.getUUID("Id")));
            }
            if (!f.isEmpty()) d.fleets.put(id, f);
            for (Tag e : c.getList("Builds", Tag.TAG_COMPOUND)) {
                CompoundTag b2 = (CompoundTag) e;
                pos(b2).ifPresent(at -> d.builds.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(at, new Job(b2.getBoolean("Harvests"), domain(b2).orElse(Domain.LAND))));
            }
            List<LostVehicle> gone = c.getList("Lost", Tag.TAG_COMPOUND).stream().flatMap(e -> LostVehicle.load((CompoundTag) e).stream()).toList();
            if (!gone.isEmpty()) d.lost.put(id, gone);
            for (Tag e : c.getList("Wrecks", Tag.TAG_COMPOUND)) Wreck.load((CompoundTag) e, registries).ifPresent(x -> d.addWreck(id, x));
        }
        d.setDirty(false);
        for (Tag t : tag.getList("Posts", Tag.TAG_COMPOUND))
            pos((CompoundTag) t).ifPresent(at -> LoadingPosts.Post.load((CompoundTag) t).ifPresent(p -> d.posts.put(at, p)));
        for (Tag t : tag.getList("Garages", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            List<DesignEntry> all = designs(c.getList("Designs", Tag.TAG_COMPOUND));
            if (c.hasUUID("Player") && !all.isEmpty()) d.garages.put(c.getUUID("Player"), all);
        }
        if (!unknown.isEmpty()) d.guessDomains(unknown);
        return d;
    }
}
