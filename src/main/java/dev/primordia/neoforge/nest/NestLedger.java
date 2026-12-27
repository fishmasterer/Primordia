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
     * is "nest" (a camp or hall later). {@code living} is who lives there; {@code biome} the biome id it stands in, ""
     * until it loads with 0.27 or later.
     */
    public record Entry(UUID owner, int food, int level, String form, List<Resident> living, int residentCapacity, String biome) {
        public List<String> residents() {
            return living.stream().map(Resident::name).toList();
        }
    }

    private final Map<GlobalPos, Entry> nests = new LinkedHashMap<>();
    private final Map<GlobalPos, NestYard> yards = new LinkedHashMap<>();

    /** Enters a Nest that isn't loaded, as last seen (in-game tests of far Nests). */
    public static void enter(MinecraftServer server, GlobalPos at, Entry e) {
        get(server).nests.put(at, e);
        yard(server, at);
    }

    /** Every owned Nest as last seen. */
    public Map<GlobalPos, Entry> nests() {
        return java.util.Collections.unmodifiableMap(nests);
    }

    /** What the Nest at {@code at} keeps, loaded or not. Asked for to be changed, so it is saved. */
    public static NestYard yard(MinecraftServer server, GlobalPos at) {
        NestLedger l = get(server);
        l.setDirty();
        NestYard y = l.yards.computeIfAbsent(at, k -> new NestYard());
        Entry e = l.nests.get(at);
        if (e != null) y.store().open(dev.primordia.core.nest.NestLevels.storeSlots(e.level()));
        return y;
    }

    /** What the Nest at {@code at} keeps, only to be read; null if nothing was kept yet. */
    @javax.annotation.Nullable
    NestYard peek(GlobalPos at) { return yards.get(at); }

    /** Sets a far Nest's food; the Nest takes it over when it next loads. */
    public static void owe(MinecraftServer server, GlobalPos at, int food) {
        get(server).nests.computeIfPresent(at, (k, e) -> new Entry(e.owner(), food, e.level(), e.form(), e.living(), e.residentCapacity(), e.biome()));
        yard(server, at).owed = true;
    }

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
        NestYard yard = l.yards.get(at);
        if (yard != null && yard.owed) { // the dawn pay ran while it was unloaded
            yard.owed = false;
            Entry known = l.nests.get(at);
            if (known != null) nest.adoptFood(known.food());
        }
        Entry e = new Entry(nest.owner(), nest.food(), nest.levelPending() ? 0 : nest.nestLevel(), nest.isCamp() ? "camp" : "nest", List.copyOf(nest.residents().values()), nest.residentCapacity(),
                level.getBiome(nest.getBlockPos()).unwrapKey().map(k -> k.location().toString()).orElse(""));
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
        boolean rivalLand = dev.primordia.neoforge.tribe.Rivals.landAt(p.server, level.dimension().location().toString(), pos.getX(), pos.getZ()).isPresent();
        String no = dev.primordia.core.nest.NestLevels.placeRefusal(owned, dev.primordia.neoforge.data.Evolution.get(p).level(), nearest, rivalLand);
        return no.isEmpty() ? NestPlaces.refusal(level, pos) : no;
    }

    /** The Nest at {@code pos} was broken. */
    public static void forget(ServerLevel level, BlockPos pos) {
        NestLedger l = get(level.getServer());
        GlobalPos at = GlobalPos.of(level.dimension(), pos);
        NestYard yard = l.yards.remove(at);
        if (yard != null) net.minecraft.world.Containers.dropContents(level, pos, yard.store()); // spills like a broken chest
        if (l.nests.remove(at) != null) l.setDirty();
    }

    /** Every Nest the ledger knows, wherever it stands and whoever owns it. */
    public static List<GlobalPos> all(MinecraftServer server) {
        return List.copyOf(get(server).nests.keySet());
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
        List<JournalPages.NestRow> rows = new ArrayList<>();
        owned(p).forEach((at, v) -> {
            BlockPos b = at.pos();
            rows.add(new JournalPages.NestRow(at.dimension().location().toString(), b.getX(), b.getY(), b.getZ(),
                    at.equals(home), v.food(), NestBlockEntity.FOOD_CAPACITY, Math.max(1, v.level()),
                    dev.primordia.core.nest.NestLevels.radius(Math.max(1, v.level())), v.residents(), v.residentCapacity()));
        });
        return rows;
    }

    /** Where {@code owner}'s Nests stand, in no order. */
    public static List<GlobalPos> ownedBy(MinecraftServer server, UUID owner) {
        List<GlobalPos> out = new ArrayList<>();
        get(server).nests.forEach((at, e) -> { if (e.owner().equals(owner)) out.add(at); });
        return out;
    }

    /** {@code p}'s Nests by place: the home Nest first, then the rest nearest first. */
    public static Map<GlobalPos, Entry> owned(ServerPlayer p) {
        List<GlobalPos> homeList = p.getData(dev.primordia.neoforge.Primordia.HOME);
        GlobalPos home = homeList.isEmpty() ? null : homeList.get(0);
        List<Map.Entry<GlobalPos, Entry>> mine = new ArrayList<>();
        for (var e : get(p.server).nests.entrySet()) if (e.getValue().owner().equals(p.getUUID())) mine.add(e);
        mine.sort(Comparator.<Map.Entry<GlobalPos, Entry>>comparingInt(e -> e.getKey().equals(home) ? 0 : 1)
                .thenComparingInt(e -> e.getKey().dimension().equals(p.level().dimension()) ? 0 : 1)
                .thenComparingDouble(e -> e.getKey().pos().distToCenterSqr(p.position())));
        Map<GlobalPos, Entry> out = new LinkedHashMap<>();
        for (var e : mine) out.put(e.getKey(), e.getValue());
        return out;
    }

    static NestLedger load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.NESTS);
        NestLedger l = new NestLedger();
        for (Tag t : tag.getList("Nests", Tag.TAG_COMPOUND)) {
            CompoundTag n = (CompoundTag) t;
            ResourceLocation dim = ResourceLocation.tryParse(n.getString("Dim"));
            if (dim == null || !n.hasUUID("Owner")) continue;
            List<Resident> living = new ArrayList<>();
            for (Tag r : n.getList("Living", Tag.TAG_COMPOUND)) living.add(Resident.load((CompoundTag) r));
            if (living.isEmpty()) // saved before 0.27: names only
                for (Tag r : n.getList("Residents", Tag.TAG_STRING)) living.add(new Resident(new UUID(0, living.size()), r.getAsString(), java.util.Optional.empty()));
            GlobalPos at = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), BlockPos.of(n.getLong("Pos")));
            if (n.contains("Yard")) l.yards.put(at, NestYard.load(n.getCompound("Yard"), registries));
            l.nests.put(at,
                    new Entry(n.getUUID("Owner"), n.getInt("Food"), n.getInt("Level"), n.getString("Form"), List.copyOf(living), n.getInt("ResidentCap"), n.getString("Biome")));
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
            // Known by name only until the Nest loads again: kept as they were.
            boolean namesOnly = v.living().stream().anyMatch(r -> r.id().getMostSignificantBits() == 0);
            ListTag living = new ListTag();
            for (Resident r : v.living()) living.add(namesOnly ? StringTag.valueOf(r.name()) : r.save());
            n.put(namesOnly ? "Residents" : "Living", living);
            if (!v.biome().isEmpty()) n.putString("Biome", v.biome());
            n.putInt("ResidentCap", v.residentCapacity());
            if (yards.containsKey(e.getKey())) n.put("Yard", yards.get(e.getKey()).save(registries));
            list.add(n);
        }
        tag.put("Nests", list);
        return Versioned.stamp(tag, SaveFormats.NESTS);
    }
}
