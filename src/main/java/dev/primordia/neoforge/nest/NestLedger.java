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
    public record Entry(UUID owner, int food, int level, String form, List<Resident> residents, int residentCapacity,
                        Pending pending) {
        public List<String> residentNames() {
            return residents.stream().map(Resident::name).toList();
        }

        Entry withPending(Pending p) {
            return new Entry(owner, food, level, form, residents, residentCapacity, p);
        }
    }

    /**
     * A creature living at a Nest, with its job and what the dawn needs (step 3). {@code id} is null and the rest
     * are defaults for a resident recorded before jobs.
     */
    public record Resident(String name, String job, @javax.annotation.Nullable UUID id, boolean plants, boolean meat, String species, double power) {
        public Resident(String name, String job) {
            this(name, job, null, true, true, "", 1);
        }
    }

    /** What the residents brought in at dawn and the Nest hasn't taken yet: food and young wait for it to load, DNA for its owner. */
    public record Pending(int food, int young, int dna) {
        public static final Pending NONE = new Pending(0, 0, 0);
    }

    private final Map<GlobalPos, Entry> nests = new LinkedHashMap<>();

    /** Dawn jobs and paying hunters' DNA at login. */
    public static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.WorldClockEvent.DayBroke e) -> dawn(e.getServer(), e.getDay()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) payDna(p);
        });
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
        List<Resident> residents = new ArrayList<>();
        nest.residents().forEach((id, name) -> {
            var w = nest.work(id);
            residents.add(new Resident(name, w.job(), id, w.plants(), w.meat(), w.species(), w.power()));
        });
        Entry old = l.nests.get(at);
        Entry e = new Entry(nest.owner(), nest.food(), nest.levelPending() ? 0 : nest.nestLevel(), "nest", List.copyOf(residents),
                nest.residentCapacity(), old == null || !old.owner().equals(nest.owner()) ? Pending.NONE : old.pending());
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

    // ---- dawn jobs (step 3) ------------------------------------------------------------------------------

    /**
     * Dawn: every Nest's residents work from the saved list, so far-off Nests pay too and nothing is force-loaded.
     * Food and young wait in the list until the Nest loads; DNA goes to the owner now if online, else when they log in.
     */
    public static void dawn(MinecraftServer server, long day) {
        NestLedger l = get(server);
        for (var e : l.nests.entrySet()) {
            Entry v = e.getValue();
            if (v.residents().isEmpty()) continue;
            List<dev.primordia.core.nest.NestJobs.Worker> workers = new ArrayList<>();
            for (Resident r : v.residents())
                workers.add(new dev.primordia.core.nest.NestJobs.Worker(dev.primordia.core.nest.NestJobs.Job.parse(r.job()), r.plants(), r.meat(), r.species(), r.power()));
            var out = dev.primordia.core.nest.NestJobs.dawn(Math.max(1, v.level()), workers, day);
            if (out.equals(dev.primordia.core.nest.NestJobs.Dawn.NONE)) continue;
            Pending p = v.pending();
            e.setValue(v.withPending(new Pending(Math.min(NestBlockEntity.FOOD_CAPACITY, p.food() + out.food()),
                    Math.min(dev.primordia.core.nest.NestJobs.MAX_YOUNG, p.young() + out.young()), p.dna() + out.dna())));
            l.setDirty();
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) payDna(p);
    }

    /** Pays {@code p} the DNA their Nests' hunters brought in. */
    public static void payDna(ServerPlayer p) {
        NestLedger l = get(p.server);
        int dna = 0;
        for (var e : l.nests.entrySet()) {
            Entry v = e.getValue();
            if (!v.owner().equals(p.getUUID()) || v.pending().dna() <= 0) continue;
            dna += v.pending().dna();
            e.setValue(v.withPending(new Pending(v.pending().food(), v.pending().young(), 0)));
            l.setDirty();
        }
        if (dna > 0) dev.primordia.neoforge.progress.Progression.giveDna(p, dna, "Nest hunters");
    }

    /** Takes the food and young waiting for the Nest at {@code pos} (it has loaded). */
    public static Pending takeForNest(ServerLevel level, BlockPos pos) {
        NestLedger l = get(level.getServer());
        GlobalPos at = GlobalPos.of(level.dimension(), pos);
        Entry v = l.nests.get(at);
        if (v == null || (v.pending().food() == 0 && v.pending().young() == 0)) return Pending.NONE;
        l.nests.put(at, v.withPending(new Pending(0, 0, v.pending().dna())));
        l.setDirty();
        return new Pending(v.pending().food(), v.pending().young(), 0);
    }

    /** Puts back young the Nest couldn't raise yet (no parent nearby, no room). */
    public static void returnYoung(ServerLevel level, BlockPos pos, int young) {
        if (young <= 0) return;
        NestLedger l = get(level.getServer());
        GlobalPos at = GlobalPos.of(level.dimension(), pos);
        Entry v = l.nests.get(at);
        if (v == null) return;
        l.nests.put(at, v.withPending(new Pending(v.pending().food(), Math.min(dev.primordia.core.nest.NestJobs.MAX_YOUNG, v.pending().young() + young), v.pending().dna())));
        l.setDirty();
    }

    /** Guards living at the Nest at {@code at}, as last seen. */
    public static int guards(MinecraftServer server, GlobalPos at) {
        Entry v = get(server).nests.get(at);
        return v == null ? 0 : (int) v.residents().stream().filter(r -> dev.primordia.core.nest.NestJobs.Job.parse(r.job()) == dev.primordia.core.nest.NestJobs.Job.GUARD).count();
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
                    dev.primordia.core.nest.NestLevels.radius(Math.max(1, v.level())), v.residentNames(), v.residentCapacity()));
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
            List<Resident> residents = new ArrayList<>();
            for (Tag r : n.getList("Residents", Tag.TAG_COMPOUND)) {
                CompoundTag rc = (CompoundTag) r;
                residents.add(new Resident(rc.getString("Name"), rc.getString("Job"), rc.hasUUID("Id") ? rc.getUUID("Id") : null,
                        !rc.contains("Plants") || rc.getBoolean("Plants"), !rc.contains("Meat") || rc.getBoolean("Meat"),
                        rc.getString("Species"), rc.contains("Power") ? rc.getDouble("Power") : 1));
            }
            Pending pending = new Pending(n.getInt("PendingFood"), n.getInt("PendingYoung"), n.getInt("PendingDna"));
            l.nests.put(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), BlockPos.of(n.getLong("Pos"))),
                    new Entry(n.getUUID("Owner"), n.getInt("Food"), n.getInt("Level"), n.getString("Form"), List.copyOf(residents), n.getInt("ResidentCap"), pending));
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
            for (Resident r : v.residents()) {
                CompoundTag rc = new CompoundTag();
                rc.putString("Name", r.name());
                rc.putString("Job", r.job());
                if (r.id() != null) {
                    rc.putUUID("Id", r.id());
                    rc.putBoolean("Plants", r.plants());
                    rc.putBoolean("Meat", r.meat());
                    rc.putString("Species", r.species());
                    rc.putDouble("Power", r.power());
                }
                residents.add(rc);
            }
            if (v.pending().food() > 0) n.putInt("PendingFood", v.pending().food());
            if (v.pending().young() > 0) n.putInt("PendingYoung", v.pending().young());
            if (v.pending().dna() > 0) n.putInt("PendingDna", v.pending().dna());
            n.put("Residents", residents);
            n.putInt("ResidentCap", v.residentCapacity());
            list.add(n);
        }
        tag.put("Nests", list);
        return Versioned.stamp(tag, SaveFormats.NESTS);
    }
}
