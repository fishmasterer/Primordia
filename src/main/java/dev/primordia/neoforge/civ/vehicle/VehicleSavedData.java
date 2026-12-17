package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleRules;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Each town's vehicles, readable with nobody online: the blueprint book of named designs (research 14.3: "Saved
 * designs sit in the team's blueprint book"), and every vehicle it owns, for the daily upkeep.
 */
public final class VehicleSavedData extends SavedData {
    public static final String NAME = "primordia_vehicles";
    public static final Factory<VehicleSavedData> FACTORY = new Factory<>(VehicleSavedData::new, VehicleSavedData::load, null);

    private final Map<UUID, List<VehicleDesign>> books = new LinkedHashMap<>();
    private final Map<UUID, Map<UUID, String>> fleets = new LinkedHashMap<>();

    public static VehicleSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public List<VehicleDesign> book(UUID town) {
        return List.copyOf(books.getOrDefault(town, List.of()));
    }

    /** Saves a design under its name, replacing one of the same name; the oldest drops off past the cap. */
    public void saveDesign(UUID town, VehicleDesign d) {
        List<VehicleDesign> b = books.computeIfAbsent(town, k -> new ArrayList<>());
        b.removeIf(x -> x.name().equalsIgnoreCase(d.name()));
        b.add(0, d);
        while (b.size() > VehicleRules.BOOK_SIZE) b.remove(b.size() - 1);
        setDirty();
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
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag towns = new ListTag();
        java.util.Set<UUID> ids = new java.util.LinkedHashSet<>(books.keySet());
        ids.addAll(fleets.keySet());
        for (UUID id : ids) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Town", id);
            ListTag b = new ListTag();
            for (VehicleDesign d : books.getOrDefault(id, List.of())) b.add(StringTag.valueOf(d.encode()));
            c.put("Book", b);
            ListTag f = new ListTag();
            fleets.getOrDefault(id, Map.of()).forEach((v, name) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Id", v);
                e.putString("Name", name);
                f.add(e);
            });
            c.put("Fleet", f);
            towns.add(c);
        }
        tag.put("Towns", towns);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.VEHICLES);
    }

    static VehicleSavedData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.VEHICLES);
        VehicleSavedData d = new VehicleSavedData();
        for (Tag t : tag.getList("Towns", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("Town")) continue;
            UUID id = c.getUUID("Town");
            List<VehicleDesign> b = new ArrayList<>();
            for (Tag s : c.getList("Book", Tag.TAG_STRING)) VehicleDesign.decode(s.getAsString()).ifPresent(b::add);
            if (!b.isEmpty()) d.books.put(id, b);
            Map<UUID, String> f = new LinkedHashMap<>();
            for (Tag e : c.getList("Fleet", Tag.TAG_COMPOUND)) {
                CompoundTag v = (CompoundTag) e;
                if (v.hasUUID("Id")) f.put(v.getUUID("Id"), v.getString("Name"));
            }
            if (!f.isEmpty()) d.fleets.put(id, f);
        }
        return d;
    }
}
