package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.ShipBoards;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a ship's rooms keep beside their blocks, saved with the plot (interiors brief R1): each player's locker, the Galley's
 * larder, and who placed and broke what lately. Kept by plot, so it stays with the ship's inside through refits and the hangar.
 */
public final class RoomStore {
    /** Slots each player has in the lockers of a ship, and in its larder. */
    public static final int LOCKER = 18, LARDER = 9;
    /** Changes remembered for the owner, newest last. */
    public static final int LOG = 200;

    /** One block placed or broken: by whom, what, and when (game time). */
    public record Change(UUID who, String name, String block, boolean placed, long when) {}

    /**
     * A creature that crews the ship: which, whose, its job ("" for none) and the day it last ate aboard. Only a note: the creature
     * itself stays in its owner's storage ({@link dev.primordia.neoforge.nest.CreatureStorage}), so whatever becomes of the ship or of
     * this note, it is never lost and there are never two of it. A note whose creature is no longer stored means nothing ({@link Berths}).
     */
    public record Berth(UUID id, UUID owner, String job, int fed) {}

    final List<Berth> berths = new ArrayList<>();
    final Map<UUID, NonNullList<ItemStack>> lockers = new LinkedHashMap<>();
    final NonNullList<ItemStack> larder = NonNullList.withSize(LARDER, ItemStack.EMPTY);
    /** The last worlds the ship was at, the newest last, and the day of the first of them (-1: none yet). */
    private final List<ShipBoards.Stop> journey = new ArrayList<>();
    private int since = -1;
    final Deque<Change> log = new ArrayDeque<>();

    /** A player's own locker slots: the same 18 in every locker of the ship. */
    public NonNullList<ItemStack> locker(UUID who) {
        return lockers.computeIfAbsent(who, k -> NonNullList.withSize(LOCKER, ItemStack.EMPTY));
    }

    public NonNullList<ItemStack> larder() {
        return larder;
    }

    /** The notes of who crews the ship, in the order they came. */
    public List<Berth> berths() {
        return List.copyOf(berths);
    }

    /** Whether any locker of the ship, or its larder, holds anything: such a ship isn't scrapped. */
    public boolean lockersHoldAnything() {
        return lockers.values().stream().anyMatch(l -> l.stream().anyMatch(s -> !s.isEmpty())) || larder.stream().anyMatch(s -> !s.isEmpty());
    }

    public List<ShipBoards.Stop> journey() {
        return List.copyOf(journey);
    }

    public int since() {
        return since;
    }

    /** The ship is at this world. True if it wasn't when last asked, which is then to be saved. */
    public boolean arrived(String world, int sky, int day) {
        if (!journey.isEmpty() && journey.getLast().world().equals(world)) return false;
        if (since < 0) since = day;
        journey.add(new ShipBoards.Stop(world, sky));
        while (journey.size() > ShipBoards.STOPS) journey.removeFirst();
        return true;
    }

    public void note(Change c) {
        log.addLast(c);
        while (log.size() > LOG) log.removeFirst();
    }

    public java.util.List<Change> log() {
        return java.util.List.copyOf(log);
    }

    boolean empty() {
        return !lockersHoldAnything() && log.isEmpty() && journey.isEmpty() && berths.isEmpty();
    }

    CompoundTag write(int plot, HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        t.putInt("Plot", plot);
        ListTag ls = new ListTag();
        lockers.forEach((who, items) -> {
            if (items.stream().allMatch(ItemStack::isEmpty)) return;
            CompoundTag l = new CompoundTag();
            l.putUUID("Who", who);
            ContainerHelper.saveAllItems(l, items, reg);
            ls.add(l);
        });
        t.put("Lockers", ls);
        CompoundTag lard = new CompoundTag();
        ContainerHelper.saveAllItems(lard, larder, reg);
        t.put("Larder", lard);
        ListTag lg = new ListTag();
        for (Change c : log) {
            CompoundTag e = new CompoundTag();
            e.putUUID("Who", c.who());
            e.putString("Name", c.name());
            e.putString("Block", c.block());
            e.putBoolean("Placed", c.placed());
            e.putLong("When", c.when());
            lg.add(e);
        }
        t.put("Log", lg);
        ListTag stops = new ListTag();
        for (ShipBoards.Stop s : journey) {
            CompoundTag e = new CompoundTag();
            e.putString("World", s.world());
            e.putInt("Sky", s.sky());
            stops.add(e);
        }
        t.put("Journey", stops);
        t.putInt("Since", since);
        if (berths.isEmpty()) return t;
        ListTag crew = new ListTag();
        for (Berth b : berths) {
            CompoundTag e = new CompoundTag();
            e.putUUID("Id", b.id());
            e.putUUID("Owner", b.owner());
            e.putString("Job", b.job());
            e.putInt("Fed", b.fed());
            crew.add(e);
        }
        t.put("Berths", crew);
        return t;
    }

    static RoomStore read(CompoundTag t, HolderLookup.Provider reg) {
        RoomStore s = new RoomStore();
        for (Tag x : t.getList("Lockers", Tag.TAG_COMPOUND)) {
            CompoundTag l = (CompoundTag) x;
            if (!l.hasUUID("Who")) continue;
            ContainerHelper.loadAllItems(l, s.locker(l.getUUID("Who")), reg);
        }
        ContainerHelper.loadAllItems(t.getCompound("Larder"), s.larder, reg);
        for (Tag x : t.getList("Journey", Tag.TAG_COMPOUND)) s.journey.add(new ShipBoards.Stop(((CompoundTag) x).getString("World"), ((CompoundTag) x).getInt("Sky")));
        if (!s.journey.isEmpty()) s.since = t.getInt("Since");
        for (Tag x : t.getList("Berths", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            if (e.hasUUID("Id") && e.hasUUID("Owner")) s.berths.add(new Berth(e.getUUID("Id"), e.getUUID("Owner"), e.getString("Job"), e.getInt("Fed")));
        }
        for (Tag x : t.getList("Log", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            if (e.hasUUID("Who")) s.note(new Change(e.getUUID("Who"), e.getString("Name"), e.getString("Block"), e.getBoolean("Placed"), e.getLong("When")));
        }
        return s;
    }
}
