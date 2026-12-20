package dev.primordia.neoforge.nest;

import dev.primordia.core.journal.JournalPages;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every owned Nest in the world, with what it held when last loaded ({@code data/primordia_nests.dat}). The journal's
 * Nests page reads it, so a far-off Nest is listed without loading its chunk. A Nest is recorded when it is claimed
 * or changes, and when its chunk loads (Nests from before this ledger appear once visited); breaking it removes it.
 */
public final class NestLedger extends SavedData {
    public static final String NAME = "primordia_nests";
    public static final Factory<NestLedger> FACTORY = new Factory<>(NestLedger::new, NestLedger::load, null);

    /**
     * One Nest as last seen. {@code level} is 0 for a Nest from before levels that hasn't loaded since; {@code form}
     * is "nest" (a camp or hall later).
     */
    public record Entry(UUID owner, int food, int level, String form, List<String> residents, int residentCapacity) {}

    private final Map<GlobalPos, Entry> nests = new LinkedHashMap<>();

    public static NestLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** Records an owned Nest's current state (an unowned one is dropped). */
    public static void record(NestBlockEntity nest) {
        if (!(nest.getLevel() instanceof ServerLevel level)) return;
        NestLedger l = get(level.getServer());
        GlobalPos at = GlobalPos.of(level.dimension(), nest.getBlockPos().immutable());
        if (nest.owner() == null) {
            if (l.nests.remove(at) != null) l.setDirty();
            return;
        }
        Entry e = new Entry(nest.owner(), nest.food(), nest.levelPending() ? 0 : nest.nestLevel(), nest.isCamp() ? "camp" : "nest", nest.residentNames(), nest.residentCapacity());
        if (!e.equals(l.nests.put(at, e))) l.setDirty();
    }

    /** True if the ledger knows a standing Nest at {@code at}. */
    public static boolean has(MinecraftServer server, GlobalPos at) {
        return get(server).nests.containsKey(at);
    }

    /** The level of the Nest at {@code at} as last seen, or 0 if unknown. */
    public static int level(MinecraftServer server, GlobalPos at) {
        Entry e = get(server).nests.get(at);
        return e == null ? 0 : e.level();
    }

    /**
     * Why {@code p} can't own one more Nest at {@code pos}, as a {@code primordia.msg.} key, or "". A Nest already
     * standing at {@code pos} is not counted.
     */
    public static String placeRefusal(ServerPlayer p, ServerLevel level, BlockPos pos) {
        GlobalPos here = GlobalPos.of(level.dimension(), pos);
        int owned = 0;
        double nearest = -1;
        for (Map.Entry<GlobalPos, Entry> e : get(p.server).nests.entrySet()) {
            if (!e.getValue().owner().equals(p.getUUID()) || e.getKey().equals(here)) continue;
            owned++;
            if (!e.getKey().dimension().equals(level.dimension())) continue;
            double d = Math.hypot(e.getKey().pos().getX() - pos.getX(), e.getKey().pos().getZ() - pos.getZ());
            if (nearest < 0 || d < nearest) nearest = d;
        }
        return dev.primordia.core.nest.NestLevels.placeRefusal(owned, dev.primordia.neoforge.data.Evolution.get(p).level(), nearest);
    }

    /** The Nest at {@code pos} was broken. */
    public static void forget(ServerLevel level, BlockPos pos) {
        NestLedger l = get(level.getServer());
        if (l.nests.remove(GlobalPos.of(level.dimension(), pos)) != null) l.setDirty();
    }

    /** {@code p}'s nearest Nest that is still standing as far as the ledger knows: same dimension first. */
    public static java.util.Optional<GlobalPos> nearest(ServerPlayer p) {
        return get(p.server).nests.entrySet().stream()
                .filter(e -> e.getValue().owner().equals(p.getUUID()))
                .map(Map.Entry::getKey)
                .min(Comparator.<GlobalPos>comparingInt(g -> g.dimension().equals(p.level().dimension()) ? 0 : 1)
                        .thenComparingDouble(g -> g.pos().distToCenterSqr(p.position())));
    }

    /** {@code p}'s Nests for the journal: the home Nest first, then the rest nearest first. */
    public static List<JournalPages.NestRow> rows(ServerPlayer p) {
        List<GlobalPos> homeList = p.getData(dev.primordia.neoforge.Primordia.HOME);
        GlobalPos home = homeList.isEmpty() ? null : homeList.get(0);
        // A home Nest from before the ledger: load it once so it's recorded (as Nests.home does for a raid).
        if (home != null && !get(p.server).nests.containsKey(home)) {
            NestBlockEntity n = dev.primordia.neoforge.entity.Nests.home(p);
            if (n != null) record(n);
        }
        List<Map.Entry<GlobalPos, Entry>> mine = new ArrayList<>();
        for (var e : get(p.server).nests.entrySet()) if (e.getValue().owner().equals(p.getUUID())) mine.add(e);
        mine.sort(Comparator.<Map.Entry<GlobalPos, Entry>>comparingInt(e -> e.getKey().equals(home) ? 0 : 1)
                .thenComparingInt(e -> e.getKey().dimension().equals(p.level().dimension()) ? 0 : 1)
                .thenComparingDouble(e -> e.getKey().pos().distToCenterSqr(p.position())));
        List<JournalPages.NestRow> rows = new ArrayList<>();
        for (var e : mine) {
            BlockPos b = e.getKey().pos();
            Entry v = e.getValue();
            rows.add(new JournalPages.NestRow(e.getKey().dimension().location().toString(), b.getX(), b.getY(), b.getZ(),
                    e.getKey().equals(home), v.food(), NestBlockEntity.FOOD_CAPACITY, Math.max(1, v.level()),
                    dev.primordia.core.nest.NestLevels.radius(Math.max(1, v.level())), v.residents(), v.residentCapacity()));
        }
        return rows;
    }

    static NestLedger load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.NESTS);
        NestLedger l = new NestLedger();
        for (Tag t : tag.getList("Nests", Tag.TAG_COMPOUND)) {
            CompoundTag n = (CompoundTag) t;
            ResourceLocation dim = ResourceLocation.tryParse(n.getString("Dim"));
            if (dim == null || !n.hasUUID("Owner")) continue;
            List<String> residents = new ArrayList<>();
            for (Tag r : n.getList("Residents", Tag.TAG_STRING)) residents.add(r.getAsString());
            l.nests.put(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), BlockPos.of(n.getLong("Pos"))),
                    new Entry(n.getUUID("Owner"), n.getInt("Food"), n.getInt("Level"), n.getString("Form"), List.copyOf(residents), n.getInt("ResidentCap")));
        }
        return l;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (var e : nests.entrySet()) {
            CompoundTag n = new CompoundTag();
            n.putString("Dim", e.getKey().dimension().location().toString());
            n.putLong("Pos", e.getKey().pos().asLong());
            Entry v = e.getValue();
            n.putUUID("Owner", v.owner());
            n.putInt("Food", v.food());
            n.putInt("Level", v.level());
            n.putString("Form", v.form());
            ListTag residents = new ListTag();
            for (String r : v.residents()) residents.add(StringTag.valueOf(r));
            n.put("Residents", residents);
            n.putInt("ResidentCap", v.residentCapacity());
            list.add(n);
        }
        tag.put("Nests", list);
        return Versioned.stamp(tag, SaveFormats.NESTS);
    }
}
