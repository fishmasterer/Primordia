package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.DesignEntry;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What is left of a town's vehicle where it was wrecked: its cargo and half of what it was made of. It is kept with the world's
 * vehicles ({@link VehicleSavedData}) and nowhere else. {@link WreckEntity} only shows it, and is made anew whenever the place is
 * loaded, so nothing in it can be there twice or go with a chunk.
 */
public final class Wreck {
    /** The slots the screen has: what is over that moves up as those are emptied. */
    static final int ROWS = 6, SHOWN = ROWS * 9;

    /** This wreck, which is not the vehicle's own id. */
    final UUID id;
    /** The vehicle it was, as its {@link LostVehicle} has it. */
    final UUID vehicle;
    /** Its design's line. */
    final String code;
    final GlobalPos at;
    /** How high it lies, and the way it faces. */
    final double y;
    final float yaw;
    /** When it was wrecked and when it is brought home, in the overworld's game time. */
    final long since, until;
    /** The Workshop the vehicle belonged to, if it had one. */
    final Optional<GlobalPos> home;
    final SimpleContainer hold;

    Wreck(UUID id, UUID vehicle, String code, GlobalPos at, double y, float yaw, long since, long until, Optional<GlobalPos> home, List<ItemStack> holds) {
        this.id = id;
        this.vehicle = vehicle;
        this.code = code;
        this.at = at;
        this.y = y;
        this.yaw = yaw;
        this.since = since;
        this.until = until;
        this.home = home;
        this.hold = new SimpleContainer(Math.max(SHOWN, holds.size()));
        for (int i = 0; i < holds.size(); i++) hold.setItem(i, holds.get(i));
    }

    String name() {
        return DesignEntry.nameIn(code);
    }

    /** Everything in it. */
    List<ItemStack> items() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < hold.getContainerSize(); i++) if (!hold.getItem(i).isEmpty()) out.add(hold.getItem(i));
        return out;
    }

    /** Takes everything out of it. */
    List<ItemStack> empty() {
        List<ItemStack> out = items();
        hold.clearContent();
        return out;
    }

    /** Moves what is in it up, so that all the screen shows is full before anything is out of sight. */
    void moveUp() {
        List<ItemStack> all = empty();
        for (int i = 0; i < all.size(); i++) hold.setItem(i, all.get(i));
    }

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag c = VehicleSavedData.pos(at);
        c.putUUID("Id", id);
        c.putUUID("Vehicle", vehicle);
        c.putString("Code", code);
        c.putDouble("Y", y);
        c.putFloat("Yaw", yaw);
        c.putLong("Since", since);
        c.putLong("Until", until);
        home.ifPresent(h -> c.put("Home", VehicleSavedData.pos(h)));
        ListTag l = new ListTag();
        for (ItemStack s : items()) l.add(s.save(registries));
        c.put("Items", l);
        return c;
    }

    static Optional<Wreck> load(CompoundTag c, HolderLookup.Provider registries) {
        if (!c.hasUUID("Id") || !c.hasUUID("Vehicle")) return Optional.empty();
        List<ItemStack> items = new ArrayList<>();
        for (Tag t : c.getList("Items", Tag.TAG_COMPOUND)) ItemStack.parse(registries, t).ifPresent(items::add);
        return VehicleSavedData.pos(c).map(at -> new Wreck(c.getUUID("Id"), c.getUUID("Vehicle"), c.getString("Code"), at, c.getDouble("Y"), c.getFloat("Yaw"),
                c.getLong("Since"), c.getLong("Until"), VehicleSavedData.pos(c.getCompound("Home")), items));
    }
}
