package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.civ.TownStyle;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Every player town in the world ({@code primordia_towns}), keyed by town id (the id of the tribe it grew from), and
 * each town's goods ledger (materials, wealth and today's Town Chest intake, {@link TownGoods.Ledger}).
 *
 * <p>Version 2 added the ledgers; a version 1 file reads with every ledger empty.
 */
public final class TownSavedData extends SavedData {
    public static final String NAME = "primordia_towns";
    public static final Factory<TownSavedData> FACTORY = new Factory<>(TownSavedData::new, TownSavedData::load, null);

    private final Map<UUID, Town> towns = new LinkedHashMap<>();
    private final Map<UUID, TownGoods.Ledger> ledgers = new LinkedHashMap<>();
    private final Map<UUID, List<dev.primordia.core.civ.TownBuilding.Placed>> buildings = new LinkedHashMap<>();
    private final Map<UUID, List<dev.primordia.core.civ.ClaimNodes.Post>> posts = new LinkedHashMap<>();
    private final Map<UUID, Long> onlineDays = new LinkedHashMap<>();
    /** Each town's look when it isn't the timber look (TownForms): a trait's stone, plaster and roofs. */
    private final Map<UUID, dev.primordia.core.civ.CityKit.Look> looks = new LinkedHashMap<>();

    public static TownSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Optional<Town> get(UUID id) {
        return Optional.ofNullable(towns.get(id));
    }

    public Optional<Town> ledBy(UUID leader) {
        for (Town t : towns.values()) if (t.leader().equals(leader)) return Optional.of(t);
        return Optional.empty();
    }

    public Collection<Town> all() {
        return List.copyOf(towns.values());
    }

    public void put(Town t) {
        towns.put(t.id(), t);
        setDirty();
    }

    public void remove(UUID id) {
        boolean gone = towns.remove(id) != null | buildings.remove(id) != null | posts.remove(id) != null | onlineDays.remove(id) != null | looks.remove(id) != null;
        if (ledgers.remove(id) != null || gone) setDirty();
    }

    /** The town's goods ledger (empty for a town that has none yet). */
    public TownGoods.Ledger ledger(UUID town) {
        return ledgers.getOrDefault(town, TownGoods.Ledger.EMPTY);
    }

    /** The town's buildings, planned and finished, in the order they were placed. */
    public List<dev.primordia.core.civ.TownBuilding.Placed> buildings(UUID town) {
        return List.copyOf(buildings.getOrDefault(town, List.of()));
    }

    public void addBuilding(UUID town, dev.primordia.core.civ.TownBuilding.Placed b) {
        buildings.computeIfAbsent(town, k -> new java.util.ArrayList<>()).add(b);
        setDirty();
    }

    /** Replaces the building with the same work order. */
    public void putBuilding(UUID town, dev.primordia.core.civ.TownBuilding.Placed b) {
        var list = buildings.get(town);
        if (list == null) return;
        for (int i = 0; i < list.size(); i++) if (list.get(i).order().equals(b.order())) { list.set(i, b); setDirty(); }
    }

    public void removeBuilding(UUID town, UUID order) {
        var list = buildings.get(town);
        if (list != null && list.removeIf(b -> b.order().equals(order))) setDirty();
    }

    /** The town's Claim Posts. */
    public List<dev.primordia.core.civ.ClaimNodes.Post> posts(UUID town) {
        return List.copyOf(posts.getOrDefault(town, List.of()));
    }

    /** Every town's posts, for spacing. */
    public List<dev.primordia.core.civ.ClaimNodes.Post> allPosts() {
        List<dev.primordia.core.civ.ClaimNodes.Post> out = new java.util.ArrayList<>();
        posts.values().forEach(out::addAll);
        return out;
    }

    /** Adds or replaces (by id) a post. */
    public void putPost(UUID town, dev.primordia.core.civ.ClaimNodes.Post post) {
        var list = posts.computeIfAbsent(town, k -> new java.util.ArrayList<>());
        list.removeIf(p -> p.id().equals(post.id()));
        list.add(post);
        setDirty();
    }

    public void removePost(UUID town, UUID post) {
        var list = posts.get(town);
        if (list != null && list.removeIf(p -> p.id().equals(post))) setDirty();
    }

    /** Days on which someone from the town was online: the clock Claim Posts fade by. */
    public long onlineDays(UUID town) {
        return onlineDays.getOrDefault(town, 0L);
    }

    public void tickOnlineDay(UUID town) {
        onlineDays.merge(town, 1L, Long::sum);
        setDirty();
    }

    /** The town's look: the timber look unless it chose a trait's. */
    public dev.primordia.core.civ.CityKit.Look look(UUID town) {
        return looks.getOrDefault(town, dev.primordia.core.civ.CityKit.Look.HEARTH);
    }

    public void setLook(UUID town, dev.primordia.core.civ.CityKit.Look look) {
        if (look == dev.primordia.core.civ.CityKit.Look.HEARTH) looks.remove(town);
        else looks.put(town, look);
        setDirty();
    }

    public void putLedger(UUID town, TownGoods.Ledger ledger) {
        ledgers.put(town, ledger);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Town t : towns.values()) list.add(write(t));
        tag.put("Towns", list);
        ListTag books = new ListTag();
        ledgers.forEach((id, l) -> books.add(writeLedger(id, l)));
        tag.put("Ledgers", books);
        ListTag built = new ListTag();
        buildings.forEach((id, placed) -> {
            for (var b : placed) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Town", id);
                c.putString("Kind", b.kind().id);
                c.putString("Quarter", b.plot().quarter().name());
                c.putInt("Ex", b.plot().ex());
                c.putInt("Ez", b.plot().ez());
                c.putUUID("Order", b.order());
                c.putBoolean("Done", b.done());
                if (b.ward()) c.putBoolean("Ward", true);
                built.add(c);
            }
        });
        tag.put("Buildings", built);
        ListTag stakes = new ListTag();
        posts.forEach((id, held) -> {
            for (var p : held) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Town", id);
                c.putUUID("Id", p.id());
                c.putString("Dim", p.dim());
                c.putIntArray("Pos", new int[]{p.x(), p.y(), p.z()});
                c.putString("Kind", p.kind().id);
                c.putLong("LastVisit", p.lastVisit());
                c.putBoolean("OwnChunk", p.ownChunk());
                stakes.add(c);
            }
        });
        tag.put("Posts", stakes);
        CompoundTag days = new CompoundTag();
        onlineDays.forEach((id, d) -> days.putLong(id.toString(), d));
        tag.put("OnlineDays", days);
        CompoundTag lookTag = new CompoundTag();
        looks.forEach((id, l) -> lookTag.putString(id.toString(), l.name()));
        tag.put("Looks", lookTag);
        tag.putInt("Version", 2);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TOWNS);
    }

    static TownSavedData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TOWNS);
        TownSavedData d = new TownSavedData();
        for (Tag t : tag.getList("Towns", Tag.TAG_COMPOUND)) {
            Town town = read((CompoundTag) t);
            if (town != null) d.towns.put(town.id(), town);
        }
        for (Tag t : tag.getList("Ledgers", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (c.hasUUID("Town")) d.ledgers.put(c.getUUID("Town"), readLedger(c));
        }
        for (Tag t : tag.getList("Buildings", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            var kind = dev.primordia.core.civ.TownBuilding.byId(c.getString("Kind"));
            dev.primordia.core.civ.CityPlan.Quarter q;
            try { q = dev.primordia.core.civ.CityPlan.Quarter.valueOf(c.getString("Quarter")); } catch (IllegalArgumentException e) { continue; }
            if (kind.isEmpty() || !c.hasUUID("Town") || !c.hasUUID("Order")) continue;
            d.buildings.computeIfAbsent(c.getUUID("Town"), k -> new java.util.ArrayList<>()).add(new dev.primordia.core.civ.TownBuilding.Placed(kind.get(),
                    new dev.primordia.core.civ.CityPlan.Plot(q, c.getInt("Ex"), c.getInt("Ez")), c.getUUID("Order"), c.getBoolean("Done"), c.getBoolean("Ward")));
        }
        for (Tag t : tag.getList("Posts", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            int[] pos = c.getIntArray("Pos");
            var kind = dev.primordia.core.civ.ClaimNodes.Kind.byId(c.getString("Kind"));
            if (pos.length != 3 || kind.isEmpty() || !c.hasUUID("Town") || !c.hasUUID("Id")) continue;
            d.posts.computeIfAbsent(c.getUUID("Town"), k -> new java.util.ArrayList<>()).add(new dev.primordia.core.civ.ClaimNodes.Post(
                    c.getUUID("Id"), c.getString("Dim"), pos[0], pos[1], pos[2], kind.get(), c.getLong("LastVisit"), c.getBoolean("OwnChunk")));
        }
        CompoundTag days = tag.getCompound("OnlineDays");
        for (String k : days.getAllKeys()) {
            try { d.onlineDays.put(UUID.fromString(k), days.getLong(k)); } catch (IllegalArgumentException ignored) {}
        }
        CompoundTag lookTag = tag.getCompound("Looks");
        for (String k : lookTag.getAllKeys()) {
            try { d.looks.put(UUID.fromString(k), dev.primordia.core.civ.CityKit.Look.valueOf(lookTag.getString(k))); } catch (IllegalArgumentException ignored) {}
        }
        return d;
    }

    static CompoundTag write(Town t) {
        CompoundTag c = new CompoundTag();
        c.putUUID("Id", t.id());
        c.putUUID("Leader", t.leader());
        c.putString("Name", t.name());
        c.putString("Dim", t.hall().dim());
        c.putIntArray("Hall", new int[]{t.hall().x(), t.hall().y(), t.hall().z()});
        c.putString("Style", t.style().name());
        c.putInt("CitizensAtFounding", t.citizensAtFounding());
        c.putLong("FoundedDay", t.foundedDay());
        c.putInt("Level", t.level());
        return c;
    }

    static Town read(CompoundTag c) {
        if (!c.hasUUID("Id") || !c.hasUUID("Leader")) return null;
        int[] pos = c.getIntArray("Hall");
        if (pos.length != 3) return null;
        return new Town(c.getUUID("Id"), c.getUUID("Leader"), c.getString("Name"), new Town.Hall(c.getString("Dim"), pos[0], pos[1], pos[2]),
                TownStyle.parse(c.getString("Style")), c.getInt("CitizensAtFounding"), c.getLong("FoundedDay"), c.getInt("Level"));
    }

    public static CompoundTag writeLedger(UUID town, TownGoods.Ledger l) {
        CompoundTag c = new CompoundTag();
        c.putUUID("Town", town);
        c.putLong("Materials", l.amount(Resource.MATERIALS));
        c.putLong("Wealth", l.amount(Resource.WEALTH));
        c.putLong("Cap", l.goods().cap());
        c.putLong("Day", l.day());
        c.putInt("MaterialsToday", l.materialsToday());
        c.putInt("WealthToday", l.wealthToday());
        c.putInt("MaterialsOver", l.materialsOver());
        c.putInt("WealthOver", l.wealthOver());
        return c;
    }

    public static TownGoods.Ledger readLedger(CompoundTag c) {
        Map<Resource, Long> amounts = new EnumMap<>(Resource.class);
        amounts.put(Resource.MATERIALS, c.getLong("Materials"));
        amounts.put(Resource.WEALTH, c.getLong("Wealth"));
        long cap = c.contains("Cap") ? c.getLong("Cap") : Stockpile.DEFAULT_CAP;
        return new TownGoods.Ledger(Stockpile.of(amounts, cap), c.contains("Day") ? c.getLong("Day") : -1,
                c.getInt("MaterialsToday"), c.getInt("WealthToday"), c.getInt("MaterialsOver"), c.getInt("WealthOver"));
    }
}
