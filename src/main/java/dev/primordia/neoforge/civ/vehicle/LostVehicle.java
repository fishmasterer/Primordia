package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A vehicle that was wrecked, as its town remembers it, so that it can be built again. It holds the design's own line, so
 * deleting the saved design takes nothing from it, and dropping this record takes nothing from the saved design.
 *
 * @param design the saved design it was built from, if that is known
 * @param how    what was said of its end
 * @param day    the world's day it was lost on
 * @param cargo  what it carried most of, as words
 */
public record LostVehicle(UUID id, Optional<UUID> design, String code, VehiclePlate plate, GlobalPos at, String how, long day, List<String> cargo) {
    /** How many a town remembers; the oldest is forgotten first. */
    public static final int MOST = 20;
    private static final int KINDS = 5, NEAR = 250;

    public String name() {
        return DesignEntry.nameIn(code);
    }

    /** What a hold carries most of, a few kinds of it. */
    static List<String> cargo(Container hold) {
        Map<Item, Integer> all = new LinkedHashMap<>();
        for (int i = 0; i < hold.getContainerSize(); i++) {
            ItemStack s = hold.getItem(i);
            if (!s.isEmpty()) all.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        return all.entrySet().stream().sorted(Map.Entry.<Item, Integer>comparingByValue().reversed().thenComparing(e -> BuiltInRegistries.ITEM.getKey(e.getKey())))
                .limit(KINDS).map(e -> e.getValue() + " " + e.getKey().getDescription().getString()).toList();
    }

    /** Where it was lost, in words: by the nearest rival city, or else the place itself. */
    String where(MinecraftServer server) {
        BlockPos p = at.pos();
        String dim = at.dimension().location().toString();
        return RivalCityData.get(server).all().stream().filter(c -> c.placed() && c.dim().equals(dim) && Math.hypot(c.x() - p.getX(), c.z() - p.getZ()) <= NEAR)
                .min(Comparator.comparingDouble(c -> Math.hypot(c.x() - p.getX(), c.z() - p.getZ()))).map(c -> Notify.text("civ.vehicles.lost_near", c.name()))
                .orElseGet(() -> Notify.text("civ.vehicles.lost_at", p.getX(), p.getZ())).getString();
    }

    /** What it carried, in words, or "". */
    String carried() {
        return String.join(", ", cargo);
    }

    CompoundTag save() {
        CompoundTag c = VehicleSavedData.pos(at);
        c.putUUID("Id", id);
        design.ifPresent(d -> c.putUUID("Design", d));
        c.putString("Code", code);
        c.put("Plate", plate.save());
        c.putString("How", how);
        c.putLong("Day", day);
        ListTag l = new ListTag();
        for (String s : cargo) l.add(net.minecraft.nbt.StringTag.valueOf(s));
        c.put("Cargo", l);
        return c;
    }

    static Optional<LostVehicle> load(CompoundTag c) {
        if (!c.hasUUID("Id")) return Optional.empty();
        List<String> cargo = new ArrayList<>();
        for (Tag t : c.getList("Cargo", Tag.TAG_STRING)) cargo.add(t.getAsString());
        return VehicleSavedData.pos(c).map(at -> new LostVehicle(c.getUUID("Id"), c.hasUUID("Design") ? Optional.of(c.getUUID("Design")) : Optional.empty(),
                c.getString("Code"), VehiclePlate.load(c.getCompound("Plate")), at, c.getString("How"), c.getLong("Day"), List.copyOf(cargo)));
    }
}
