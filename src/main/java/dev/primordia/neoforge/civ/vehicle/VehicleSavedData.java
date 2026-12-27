package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.VehicleBook;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Each town's vehicles, readable with nobody online: the blueprint book of named designs (research 14.3: "Saved
 * designs sit in the team's blueprint book"), and every vehicle it owns or is building, for the daily upkeep and the limit.
 */
public final class VehicleSavedData extends SavedData {
    public static final String NAME = "primordia_vehicles";
    public static final Factory<VehicleSavedData> FACTORY = new Factory<>(VehicleSavedData::new, VehicleSavedData::load, null);

    private final Map<UUID, List<VehicleDesign>> books = new LinkedHashMap<>();
    /** Lines of a town's book that this version of the game can't read, kept as they are in case a later one can. */
    private final Map<UUID, List<String>> unread = new HashMap<>();
    private final Map<UUID, Map<UUID, String>> fleets = new LinkedHashMap<>();

    /** The town's vehicles that harvest, which have a limit of their own. */
    private final Map<UUID, Set<UUID>> harvesters = new HashMap<>();
    /** What a town's Workshops are building, by where the Workshop is: whether it is for harvesting. */
    private final Map<UUID, Map<GlobalPos, Boolean>> builds = new LinkedHashMap<>();

    /** Where each vehicle is that a crew is out with, so that it can be loaded and go on. */
    private final Map<UUID, GlobalPos> out = new LinkedHashMap<>();

    public static VehicleSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public List<VehicleDesign> book(UUID town) {
        return List.copyOf(books.getOrDefault(town, List.of()));
    }

    /** Puts a design in the town's book by the rules of {@link VehicleBook}. Returns it as the book has it, or empty if the book is full. */
    public java.util.Optional<VehicleDesign> saveDesign(UUID town, VehicleDesign d) {
        VehicleBook.Kept kept = VehicleBook.keep(books.getOrDefault(town, List.of()), d);
        books.put(town, kept.book());
        setDirty();
        return kept.as();
    }

    /** The vehicles a town owns: entity id to the design's name. */
    public Map<UUID, String> fleet(UUID town) {
        return Map.copyOf(fleets.getOrDefault(town, Map.of()));
    }

    public void addVehicle(UUID town, UUID vehicle, String name) {
        fleets.computeIfAbsent(town, k -> new LinkedHashMap<>()).put(vehicle, name);
        setDirty();
    }

    public void removeVehicle(UUID town, UUID vehicle) {
        Map<UUID, String> f = fleets.get(town);
        if (f != null && f.remove(vehicle) != null) setDirty();
        Set<UUID> h = harvesters.get(town);
        if (h != null && h.remove(vehicle)) setDirty();
        setOut(vehicle, null);
    }

    /** Notes whether one of the town's vehicles harvests. */
    public void setHarvester(UUID town, UUID vehicle, boolean harvests) {
        if (!fleets.getOrDefault(town, Map.of()).containsKey(vehicle) || harvesters.getOrDefault(town, Set.of()).contains(vehicle) == harvests) return;
        if (harvests) harvesters.computeIfAbsent(town, k -> new HashSet<>()).add(vehicle);
        else harvesters.get(town).remove(vehicle);
        setDirty();
    }

    public void startBuild(UUID town, GlobalPos workshop, boolean harvests) {
        builds.computeIfAbsent(town, k -> new LinkedHashMap<>()).put(workshop, harvests);
        setDirty();
    }

    /** The Workshop there is done, or gone. */
    public void endBuild(GlobalPos workshop) {
        for (Map<GlobalPos, Boolean> b : builds.values()) if (b.remove(workshop) != null) setDirty();
    }

    /** Every vehicle out on an errand, and where it is. */
    public Map<UUID, GlobalPos> out() {
        return Map.copyOf(out);
    }

    /** Notes where a vehicle out on an errand is; null once it isn't. */
    public void setOut(UUID vehicle, @javax.annotation.Nullable GlobalPos at) {
        if (!java.util.Objects.equals(at == null ? out.remove(vehicle) : out.put(vehicle, at), at)) setDirty();
    }

    /** How many vehicles of this kind the town has, those being built at its Workshops with them. */
    public int count(UUID town, boolean harvesting) {
        int all = fleets.getOrDefault(town, Map.of()).size(), h = harvesters.getOrDefault(town, Set.of()).size();
        return (harvesting ? h : all - h) + (int) builds.getOrDefault(town, Map.of()).values().stream().filter(b -> b == harvesting).count();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag towns = new ListTag();
        java.util.Set<UUID> ids = new java.util.LinkedHashSet<>(books.keySet());
        ids.addAll(unread.keySet());
        ids.addAll(fleets.keySet());
        ids.addAll(builds.keySet());
        for (UUID id : ids) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Town", id);
            ListTag b = new ListTag();
            for (VehicleDesign d : books.getOrDefault(id, List.of())) b.add(StringTag.valueOf(d.encode()));
            for (String line : unread.getOrDefault(id, List.of())) b.add(StringTag.valueOf(line));
            c.put("Book", b);
            ListTag f = new ListTag();
            fleets.getOrDefault(id, Map.of()).forEach((v, name) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Id", v);
                e.putString("Name", name);
                e.putBoolean("Harvests", harvesters.getOrDefault(id, Set.of()).contains(v));
                if (out.containsKey(v)) e.put("Out", pos(out.get(v)));
                f.add(e);
            });
            c.put("Fleet", f);
            ListTag w = new ListTag();
            builds.getOrDefault(id, Map.of()).forEach((at, harvests) -> {
                CompoundTag e = pos(at);
                e.putBoolean("Harvests", harvests);
                w.add(e);
            });
            c.put("Builds", w);
            towns.add(c);
        }
        tag.put("Towns", towns);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.VEHICLES);
    }

    private static CompoundTag pos(GlobalPos at) {
        CompoundTag e = new CompoundTag();
        e.putString("Dim", at.dimension().location().toString());
        e.putIntArray("Pos", new int[]{at.pos().getX(), at.pos().getY(), at.pos().getZ()});
        return e;
    }

    private static java.util.Optional<GlobalPos> pos(CompoundTag e) {
        int[] at = e.getIntArray("Pos");
        ResourceLocation dim = ResourceLocation.tryParse(e.getString("Dim"));
        return at.length != 3 || dim == null ? java.util.Optional.empty()
                : java.util.Optional.of(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), new BlockPos(at[0], at[1], at[2])));
    }

    public static VehicleSavedData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.VEHICLES);
        VehicleSavedData d = new VehicleSavedData();
        for (Tag t : tag.getList("Towns", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("Town")) continue;
            UUID id = c.getUUID("Town");
            List<VehicleDesign> b = new ArrayList<>();
            for (Tag s : c.getList("Book", Tag.TAG_STRING)) VehicleDesign.decode(s.getAsString())
                    .ifPresentOrElse(b::add, () -> d.unread.computeIfAbsent(id, k -> new ArrayList<>()).add(s.getAsString()));
            if (!b.isEmpty()) d.books.put(id, b);
            Map<UUID, String> f = new LinkedHashMap<>();
            for (Tag e : c.getList("Fleet", Tag.TAG_COMPOUND)) {
                CompoundTag v = (CompoundTag) e;
                if (!v.hasUUID("Id")) continue;
                f.put(v.getUUID("Id"), v.getString("Name"));
                pos(v.getCompound("Out")).ifPresent(at -> d.out.put(v.getUUID("Id"), at));
                if (v.getBoolean("Harvests")) d.harvesters.computeIfAbsent(id, k -> new HashSet<>()).add(v.getUUID("Id"));
            }
            if (!f.isEmpty()) d.fleets.put(id, f);
            for (Tag e : c.getList("Builds", Tag.TAG_COMPOUND)) {
                CompoundTag b2 = (CompoundTag) e;
                pos(b2).ifPresent(at -> d.builds.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(at, b2.getBoolean("Harvests")));
            }
        }
        return d;
    }
}
