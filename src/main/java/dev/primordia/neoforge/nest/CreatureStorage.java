package dev.primordia.neoforge.nest;

import dev.primordia.core.companion.Resting;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Each player's creature storage ({@code data/primordia_creature_storage.dat}): befriended creatures packed away,
 * shared by every Nest, camp and hall the player owns. It replaced the herd that waited inside each Nest (Nest
 * levels design, step 1). An entry is the whole saved creature, as the herd kept it, and keeps its UUID so tribe
 * roles and journal entries still point at it after a trip through storage. On a LAN world it lives in the host's
 * world, one list per player.
 */
public final class CreatureStorage extends SavedData {
    public static final String NAME = "primordia_creature_storage";
    public static final Factory<CreatureStorage> FACTORY = new Factory<>(CreatureStorage::new, CreatureStorage::load, null);

    /** How many creatures one player can keep in storage. Herds moved in from old Nests may go past it. */
    /** Five pages of sixty on the Creatures tab. */
    public static final int CAPACITY = 300;

    private final Map<UUID, List<CompoundTag>> stored = new LinkedHashMap<>();
    /** Fainted creatures getting well, by owner. They are no one's to move until they wake ({@link Fainting}). */
    private final Map<UUID, List<Fainting.Recovering>> recovering = new LinkedHashMap<>();

    List<UUID> recoveringOwners() { return List.copyOf(recovering.keySet()); }

    /** {@code owner}'s recovering creatures (a copy of the list). */
    public List<Fainting.Recovering> recovering(UUID owner) { return List.copyOf(recovering.getOrDefault(owner, List.of())); }

    void recover(UUID owner, Fainting.Recovering r) {
        if (!r.creature.hasUUID("UUID")) r.creature.putUUID("UUID", UUID.randomUUID());
        recovering.computeIfAbsent(owner, k -> new ArrayList<>()).add(r);
        setDirty();
    }

    /** It is well: no longer on the list of recovering ones. */
    public void well(UUID owner, Fainting.Recovering r) {
        List<Fainting.Recovering> list = recovering.get(owner);
        if (list == null) return;
        list.remove(r);
        if (list.isEmpty()) recovering.remove(owner);
        setDirty();
    }

    public static CreatureStorage get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** {@code owner}'s stored creatures, oldest first (a copy of the list; the tags are the saved ones). */
    public List<CompoundTag> of(UUID owner) {
        return List.copyOf(stored.getOrDefault(owner, List.of()));
    }

    /** One of a player's stored creatures as it was saved, still stored. */
    public Optional<CompoundTag> stored(UUID owner, UUID creature) {
        return stored.getOrDefault(owner, List.of()).stream().filter(t -> t.hasUUID("UUID") && t.getUUID("UUID").equals(creature)).findFirst();
    }

    public int size(UUID owner) {
        return stored.getOrDefault(owner, List.of()).size();
    }

    public boolean hasRoom(UUID owner) {
        return size(owner) < CAPACITY;
    }

    /**
     * Adds a saved creature. {@code force} lets it past {@link #CAPACITY} (a herd moving in from an old Nest, so
     * nothing is lost). A tag without a UUID gets a fresh one. False if there was no room.
     */
    public boolean add(UUID owner, CompoundTag creature, boolean force) {
        if (!force && !hasRoom(owner)) return false;
        CompoundTag tag = creature.copy();
        tag.remove("Pos");
        tag.remove("Motion");
        if (!tag.hasUUID("UUID")) tag.putUUID("UUID", UUID.randomUUID());
        tag.remove(RESTS_SINCE);
        unmarked = true;
        stored.computeIfAbsent(owner, k -> new ArrayList<>()).add(tag);
        setDirty();
        return true;
    }

    /** Takes the creature with this UUID out of {@code owner}'s storage; null if it isn't there. */
    @Nullable
    public CompoundTag take(UUID owner, UUID creature) {
        List<CompoundTag> list = stored.get(owner);
        if (list == null) return null;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.get(i);
            if (t.hasUUID("UUID") && t.getUUID("UUID").equals(creature)) {
                list.remove(i);
                if (list.isEmpty()) stored.remove(owner);
                setDirty();
                return t;
            }
        }
        return null;
    }

    /** The newest stored creature's UUID, or null if storage is empty. */
    @Nullable
    public UUID newest(UUID owner) {
        List<CompoundTag> list = stored.get(owner);
        return list == null || list.isEmpty() ? null : list.get(list.size() - 1).getUUID("UUID");
    }

    // ---- moving creatures in and out ---------------------------------------------------------------------

    /** Packs {@code c} away into {@code owner}'s storage. False if storage is full ({@code force} skips the check). */
    /**
     * Names every creature in {@code owner}'s storage that has no name yet (stored before 0.26.2, when one befriended
     * straight into storage skipped its naming), from its species' sounds and unlike the others stored. True if any
     * was named.
     */
    public boolean nameUnnamed(UUID owner) {
        List<CompoundTag> list = stored.get(owner);
        if (list == null) return false;
        List<String> taken = new ArrayList<>();
        for (CompoundTag t : list) if (!t.getString(CreatureEntity.TAG_GIVEN_NAME).isEmpty()) taken.add(t.getString(CreatureEntity.TAG_GIVEN_NAME));
        boolean named = false;
        for (CompoundTag t : list) {
            if (!t.getString(CreatureEntity.TAG_GIVEN_NAME).isEmpty()) continue;
            var genome = dev.primordia.neoforge.entity.CreatureRecord.summary(t).genome()
                    .flatMap(g -> dev.primordia.neoforge.data.GenomeCodecs.GENOME.parse(net.minecraft.nbt.NbtOps.INSTANCE, g).result());
            if (genome.isEmpty()) continue;
            long seed = t.hasUUID("UUID") ? t.getUUID("UUID").getLeastSignificantBits() : taken.size();
            String name = dev.primordia.core.species.GivenNames.pick(genome.get().name(), seed, taken);
            t.putString(CreatureEntity.TAG_GIVEN_NAME, name);
            taken.add(name);
            named = true;
        }
        if (named) setDirty();
        return named;
    }

    // ---- getting well ------------------------------------------------------------------------------------

    /** On a saved creature: the share of its health it went in with, and the game time it rests since. */
    private static final String HEALTH_SHARE = "PrimordiaHealthShare", RESTS_SINCE = "PrimordiaRestsSince";
    /** Somebody's rest has not begun yet: they came in since the last look, or before 0.46.0, when nobody healed here. */
    private boolean unmarked = true;

    static void register() {
        WorldClock.every(20, server -> get(server).beginRests(WorldClock.now(server)));
    }

    /** Everyone who came in since the last look rests from now on. */
    public void beginRests(long now) {
        if (!unmarked) return;
        unmarked = false;
        for (List<CompoundTag> list : stored.values()) for (CompoundTag t : list) if (!t.contains(RESTS_SINCE)) {
            t.putLong(RESTS_SINCE, now);
            setDirty();
        }
    }

    /** Writes how healthy a creature is beside its saved self, for its rest here. */
    static void markHealth(CompoundTag tag, float share) { tag.putFloat(HEALTH_SHARE, share); }

    /** The share of its health a stored creature has by now; one from before this was kept counts from nothing. */
    private static float rested(CompoundTag t, long now) {
        return Resting.inBox(t.getFloat(HEALTH_SHARE), t.contains(RESTS_SINCE) ? now - t.getLong(RESTS_SINCE) : 0);
    }

    /** As {@link #rested}, or -1 while it isn't known: one stored before this was kept, and not yet surely well. */
    public static float shownHealth(CompoundTag t, long now) {
        float share = rested(t, now);
        return t.contains(HEALTH_SHARE) || share >= 1 ? share : -1;
    }

    /** The hours their owner slept through count as rest. */
    void slept(UUID owner, int ticks) {
        for (CompoundTag t : stored.getOrDefault(owner, List.of())) if (t.contains(RESTS_SINCE)) {
            t.putLong(RESTS_SINCE, t.getLong(RESTS_SINCE) - ticks);
            setDirty();
        }
    }

    public static boolean store(ServerPlayer owner, CreatureEntity c, boolean force) {
        return store(owner.server, owner.getUUID(), c, force);
    }

    public static boolean store(MinecraftServer server, UUID owner, CreatureEntity c, boolean force) {
        if (c.arenaCopy()) return false; // the one it stands in for is kept already
        CreatureStorage s = get(server);
        if (!force && !s.hasRoom(owner)) return false;
        if (c.order() == dev.primordia.core.companion.Order.NEST) c.setOrder(dev.primordia.core.companion.Order.FOLLOW); // frees its Nest place
        c.nameIfKept(); // one befriended straight into storage never ticked as a companion, so name it now
        if (c.bagsHoldItems()) c.dropBags(false); // the screens refuse full bags; never take items into Storage
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        markHealth(tag, c.getHealth() / Math.max(1, c.getMaxHealth()));
        s.add(owner, tag, true);
        c.discard();
        return true;
    }

    /**
     * Lets a stored creature out at {@code at} (beside a Nest), befriended to {@code p} and following them. Null if
     * it isn't in their storage.
     */
    @Nullable
    public static CreatureEntity release(ServerPlayer p, UUID creature, ServerLevel level, BlockPos at) {
        CompoundTag tag = get(p.server).take(p.getUUID(), creature);
        if (tag == null) return null;
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) {
            get(p.server).add(p.getUUID(), tag, true);
            return null;
        }
        // Never two creatures with one UUID: if one somehow still stands in the world, the stored copy gets a new one.
        float share = rested(tag, WorldClock.now(p.server));
        if (level.getEntity(creature) != null) tag.putUUID("UUID", UUID.randomUUID());
        c.load(tag);
        c.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, p.getYRot(), 0);
        c.tame(p);
        c.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        c.setHealth(Math.max(c.getHealth(), share * c.getMaxHealth()));
        BoxMarks.taken(c);
        level.addFreshEntity(c);
        return c;
    }

    // ---- saving ------------------------------------------------------------------------------------------

    static CreatureStorage load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.CREATURE_STORAGE);
        CreatureStorage s = new CreatureStorage();
        for (Tag t : tag.getList("Players", Tag.TAG_COMPOUND)) {
            CompoundTag p = (CompoundTag) t;
            if (!p.hasUUID("Owner")) continue;
            List<CompoundTag> list = new ArrayList<>();
            for (Tag c : p.getList("Creatures", Tag.TAG_COMPOUND)) list.add((CompoundTag) c);
            if (!list.isEmpty()) s.stored.put(p.getUUID("Owner"), list);
        }
        for (Tag t : tag.getList("Recovering", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            if (r.hasUUID("Owner") && r.getCompound("Creature").hasUUID("UUID"))
                s.recovering.computeIfAbsent(r.getUUID("Owner"), k -> new ArrayList<>()).add(Fainting.Recovering.load(r));
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag players = new ListTag();
        stored.forEach((owner, list) -> {
            if (list.isEmpty()) return;
            CompoundTag p = new CompoundTag();
            p.putUUID("Owner", owner);
            ListTag creatures = new ListTag();
            for (CompoundTag c : list) creatures.add(c.copy());
            p.put("Creatures", creatures);
            players.add(p);
        });
        tag.put("Players", players);
        ListTag faint = new ListTag();
        recovering.forEach((owner, list) -> list.forEach(r -> {
            CompoundTag t = r.save();
            t.putUUID("Owner", owner);
            faint.add(t);
        }));
        if (!faint.isEmpty()) tag.put("Recovering", faint);
        return Versioned.stamp(tag, SaveFormats.CREATURE_STORAGE);
    }
}
