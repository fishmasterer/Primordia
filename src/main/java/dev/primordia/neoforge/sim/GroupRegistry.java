package dev.primordia.neoforge.sim;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Economy;
import dev.primordia.core.sim.GroupBook;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.SimGroup;
import dev.primordia.core.sim.SimMember;
import dev.primordia.core.sim.Simulation;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.random.RandomGenerator;

/**
 * Every simulated group in the world ({@code data/primordia_groups.dat} in the overworld): tribes and rival towns
 * kept as data, with their members and shared stores. Readable and changeable with no entity or player loaded.
 *
 * <p>The ledger API ({@link #deposit}, {@link #withdraw}) is what jobs, building and trade spend through.
 */
public final class GroupRegistry extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String NAME = "primordia_groups";
    public static final Factory<GroupRegistry> FACTORY = new Factory<>(GroupRegistry::new, GroupRegistry::load, null);

    public static final Codec<Owner> OWNER_CODEC = Codec.STRING.comapFlatMap(
            s -> Owner.parse(s).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Bad owner: " + s)),
            Owner::encode);

    static final Codec<SimMember> MEMBER_CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(SimMember::id),
            UUIDUtil.STRING_CODEC.fieldOf("species").forGetter(SimMember::species),
            Codec.STRING.optionalFieldOf("role", "idle").forGetter(SimMember::role),
            Codec.FLOAT.optionalFieldOf("health", 1f).forGetter(SimMember::health),
            Codec.INT.optionalFieldOf("age_days", 0).forGetter(SimMember::ageDays)
    ).apply(i, SimMember::new));

    /** Saved as {@code {cap, amounts: {food: 12, ...}}}; unknown resource ids are dropped. */
    static final Codec<Stockpile> STOCK_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.optionalFieldOf("cap", Stockpile.DEFAULT_CAP).forGetter(Stockpile::cap),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("amounts", Map.of()).forGetter(s -> {
                Map<String, Long> m = new HashMap<>();
                s.asMap().forEach((r, v) -> { if (v != 0) m.put(r.id(), v); });
                return m;
            })
    ).apply(i, (cap, amounts) -> {
        Map<Resource, Long> m = new EnumMap<>(Resource.class);
        amounts.forEach((k, v) -> Resource.byId(k).ifPresent(r -> m.put(r, v)));
        return Stockpile.of(m, cap);
    }));

    public static final Codec<SimGroup> GROUP_CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(SimGroup::id),
            Codec.STRING.optionalFieldOf("name", "Tribe").forGetter(SimGroup::name),
            OWNER_CODEC.fieldOf("owner").forGetter(SimGroup::owner),
            UUIDUtil.STRING_CODEC.fieldOf("species").forGetter(SimGroup::species),
            Codec.STRING.fieldOf("dimension").forGetter(SimGroup::dimension),
            Codec.INT.fieldOf("x").forGetter(SimGroup::x),
            Codec.INT.fieldOf("y").forGetter(SimGroup::y),
            Codec.INT.fieldOf("z").forGetter(SimGroup::z),
            Codec.INT.optionalFieldOf("tier", 0).forGetter(SimGroup::tier),
            Codec.INT.optionalFieldOf("growth", 0).forGetter(SimGroup::growth),
            MEMBER_CODEC.listOf().optionalFieldOf("members", List.of()).forGetter(SimGroup::members),
            STOCK_CODEC.optionalFieldOf("stock", Stockpile.EMPTY).forGetter(SimGroup::stock),
            Codec.LONG.optionalFieldOf("last_day", 0L).forGetter(SimGroup::lastDay),
            Codec.BOOL.optionalFieldOf("rival", false).forGetter(SimGroup::rival)
    ).apply(i, SimGroup::new));

    private final GroupBook book = new GroupBook();
    /** Shared rules; datapacks can replace this later. */
    public static Economy economy = Economy.TRIBE;

    public static GroupRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** World days, from game time (which never runs backwards, unlike the time of day). */
    public static long today(MinecraftServer server) {
        return dev.primordia.neoforge.clock.WorldClock.now(server) / 24_000L;
    }

    public Optional<SimGroup> find(UUID id) {
        return book.find(id);
    }

    public Collection<SimGroup> all() {
        return book.all();
    }

    public List<SimGroup> near(String dimension, int x, int z, int radius) {
        return book.near(dimension, x, z, radius);
    }

    public List<SimGroup> ownedBy(Owner owner) {
        return book.ownedBy(owner);
    }

    public void put(SimGroup g) {
        book.put(g);
        setDirty();
    }

    public boolean remove(UUID id) {
        boolean r = book.remove(id);
        if (r) setDirty();
        return r;
    }

    public boolean update(UUID id, UnaryOperator<SimGroup> change) {
        boolean c = book.update(id, change);
        if (c) setDirty();
        return c;
    }

    // ---- ledger --------------------------------------------------------------------------------------------

    /** Adds to a group's stores (up to its cap). Returns the amount it holds afterwards, or -1 with no such group. */
    public long deposit(UUID group, Resource r, long n) {
        update(group, g -> g.withStock(g.stock().add(r, n)));
        return book.find(group).map(g -> g.stock().amount(r)).orElse(-1L);
    }

    /** Spends all of {@code cost} from a group's stores, or nothing if any part is short. */
    public boolean withdraw(UUID group, Map<Resource, Long> cost) {
        Optional<SimGroup> g = book.find(group);
        if (g.isEmpty()) return false;
        Optional<Stockpile> paid = g.get().stock().take(cost);
        if (paid.isEmpty()) return false;
        book.put(g.get().withStock(paid.get()));
        setDirty();
        return true;
    }

    // ---- simulation ----------------------------------------------------------------------------------------

    public Simulation.Report catchUp(UUID id, long today, RandomGenerator rng) {
        Simulation.Report r = book.catchUp(id, today, economy, rng);
        if (r != null && r.days() > 0) setDirty();
        return r;
    }

    public int advance(long today, int budget, RandomGenerator rng) {
        int n = book.advance(today, budget, economy, rng);
        if (n > 0) setDirty();
        return n;
    }

    public List<UUID> absorbRivals(Predicate<SimGroup> busy) {
        List<UUID> gone = book.absorbRivals(busy);
        if (!gone.isEmpty()) setDirty();
        return gone;
    }

    // ---- saving --------------------------------------------------------------------------------------------

    static GroupRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag t = Versioned.upgrade(tag, SaveFormats.GROUPS);
        GroupRegistry r = new GroupRegistry();
        for (Tag e : t.getList("Groups", Tag.TAG_COMPOUND)) {
            GROUP_CODEC.parse(NbtOps.INSTANCE, e).resultOrPartial(err -> LOG.warn("Skipping a saved group: {}", err))
                    .ifPresent(r.book::put);
        }
        return r;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (SimGroup g : book.all()) GROUP_CODEC.encodeStart(NbtOps.INSTANCE, g).result().ifPresent(list::add);
        tag.put("Groups", list);
        return Versioned.stamp(tag, SaveFormats.GROUPS);
    }
}
