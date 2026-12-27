package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.NestDawn;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestScouting.Sight;
import dev.primordia.core.nest.NestService;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What an owned Nest keeps whether or not its chunk is loaded (Nest system design, step 4): its item store, the last
 * look at its land, its meals, and what came in. The {@link NestLedger} holds and saves it, so the dawn pay and an
 * outpost's Haulers work on far Nests without loading them.
 */
public final class NestYard {
    /** No dawn has come to this Nest yet. */
    public static final long NO_MEAL_YET = Long.MIN_VALUE;
    /** The key food points go by in {@link #brought} and {@link #morning}. */
    public static final String FOOD = "food";

    /** The Nest's item store: as many slots as its level has open; Residents' goods land here first. */
    public static final class Store extends SimpleContainer {
        private int open = NestLevels.storeSlots(1);

        Store() { super(NestLevels.storeSlots(NestLevels.MAX)); }

        public int open() { return open; }

        void open(int slots) { open = slots; }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot < open;
        }

        /** Slots with something in them. */
        public int used() {
            int n = 0;
            for (int i = 0; i < getContainerSize(); i++) if (!getItem(i).isEmpty()) n++;
            return n;
        }

        public int items() {
            int n = 0;
            for (int i = 0; i < getContainerSize(); i++) n += getItem(i).getCount();
            return n;
        }
    }

    /** A raid that got nothing. */
    public static final String HELD = "held";

    private final Store store = new Store();
    NestDawn.Land land = NestDawn.Land.UNSEEN;
    /** The day of the last dawn meal ({@code NestWork.mealDay}). */
    long mealDay = NO_MEAL_YET;
    /** Working ticks since that dawn in which the Nest was loaded and its residents did the work themselves. */
    int watched;
    /** Residents the last meal didn't reach. */
    final Set<UUID> unfed = new HashSet<>();
    /** Residents that can't see to work in a Den with no light ({@code NestPlace.speed}), when it was last loaded. */
    final Set<UUID> dim = new HashSet<>();
    /** Residents that moulted into the store at the last dawn, so a brush gets nothing more from them that day ({@link Moults}). */
    final Set<UUID> moulted = new HashSet<>();
    /** What came in since the last dawn, and what the last dawn's tally was: item id (or {@link #FOOD}) to count. */
    final Map<String, Integer> brought = new LinkedHashMap<>(), morning = new LinkedHashMap<>();
    /** Beds in the ground when it was last loaded. */
    int beds;
    /** All needs were met at the last dawn: residents work faster today ({@code NestNeeds}). */
    boolean thriving;
    /** What the Nest has done: these only go up. Raids, nights, eggs and leads count for its level goals ({@code NestGrowth}). */
    int built, thrived, raidsHeld, guardNights, hatched, leadsFollowed;
    /** How the last raid ended ({@link #HELD}, or the food it took), and what the last dawn's tally says of it; "" for none. */
    String raid = "", raidMorning = "";
    /** What the Scout saw at the last look, the leads it told of last (oldest first), and the one that stands now. */
    List<Sight> seen = new ArrayList<>();
    final List<Sight> told = new ArrayList<>();
    Optional<Sight> lead = Optional.empty();
    boolean followed, newLead;
    /** Fed working days at each role since residents were last loaded here: theirs to keep once they are ({@code NestJobs}). */
    final Map<UUID, Map<String, Integer>> served = new LinkedHashMap<>();
    /** Teammates who have stood at this Nest, so they may travel to it, and whether its owner closed it to them ({@code NestTravels}). */
    final Set<UUID> visitors = new HashSet<>();
    boolean closed;
    /** The dawn pay changed the food while the Nest wasn't loaded: the ledger's number holds until it is. */
    boolean owed;

    public Store store() { return store; }

    public NestDawn.Land land() { return land; }

    /** The last look at the land, and the day whose dawn was paid last. */
    public void set(NestDawn.Land land, long mealDay) {
        this.land = land;
        this.mealDay = mealDay;
    }

    public Map<String, Integer> morning() { return Map.copyOf(morning); }

    public Set<UUID> unfed() { return Set.copyOf(unfed); }

    /** "count item-id" for each thing the last dawn's tally holds, food first and then most first. */
    public List<String> morningLines() {
        return morning.entrySet().stream().sorted(java.util.Comparator.<Map.Entry<String, Integer>>comparingInt(e -> e.getKey().equals(FOOD) ? 0 : 1)
                .thenComparingInt(e -> -e.getValue())).map(e -> e.getValue() + " " + e.getKey()).toList();
    }

    public boolean thriving() { return thriving; }

    public String raidMorning() { return raidMorning; }

    public Optional<Sight> lead() { return lead; }

    /** The days a resident has worked in each role, with those not yet handed to it. */
    Map<String, Integer> days(Resident r) {
        return NestService.plus(r.days(), served.getOrDefault(r.id(), Map.of()));
    }

    void bring(String what, int n) {
        if (n > 0) brought.merge(what, n, Integer::sum);
    }

    static String id(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    // ---- saving --------------------------------------------------------------------------------------------------

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag t = new CompoundTag();
        ListTag items = new ListTag();
        for (int i = 0; i < store.getContainerSize(); i++) {
            if (store.getItem(i).isEmpty()) continue;
            CompoundTag slot = new CompoundTag();
            slot.putByte("Slot", (byte) i);
            slot.put("Item", store.getItem(i).save(registries));
            items.add(slot);
        }
        if (!items.isEmpty()) t.put("Store", items);
        CompoundTag gives = new CompoundTag();
        land.gives().forEach((role, m) -> gives.put(role, counts(m)));
        if (!gives.isEmpty()) t.put("Land", gives);
        if (!land.forage().isEmpty()) t.putString("Forage", land.forage());
        if (mealDay != NO_MEAL_YET) t.putLong("MealDay", mealDay);
        if (watched > 0) t.putInt("Watched", watched);
        ListTag hungry = new ListTag();
        for (UUID id : unfed) hungry.add(NbtUtils.createUUID(id));
        if (!hungry.isEmpty()) t.put("Unfed", hungry);
        ListTag shed = new ListTag();
        for (UUID id : moulted) shed.add(NbtUtils.createUUID(id));
        if (!shed.isEmpty()) t.put("Moulted", shed);
        ListTag blind = new ListTag();
        for (UUID id : dim) blind.add(NbtUtils.createUUID(id));
        if (!blind.isEmpty()) t.put("Dim", blind);
        if (!brought.isEmpty()) t.put("Brought", counts(brought));
        if (!morning.isEmpty()) t.put("Morning", counts(morning));
        if (owed) t.putBoolean("Owed", true);
        if (thriving) t.putBoolean("Thriving", true);
        CompoundTag deeds = new CompoundTag();
        deeds.putInt("Beds", beds);
        deeds.putInt("Built", built);
        deeds.putInt("Thrived", thrived);
        deeds.putInt("RaidsHeld", raidsHeld);
        deeds.putInt("GuardNights", guardNights);
        deeds.putInt("Hatched", hatched);
        deeds.putInt("Leads", leadsFollowed);
        t.put("Deeds", deeds);
        if (!raid.isEmpty()) t.putString("Raid", raid);
        if (!seen.isEmpty()) t.put("Seen", sights(seen));
        if (!told.isEmpty()) t.put("Told", sights(told));
        lead.ifPresent(s -> t.putString("Lead", s.line()));
        if (followed) t.putBoolean("Followed", true);
        CompoundTag days = new CompoundTag();
        served.forEach((id, m) -> days.put(id.toString(), counts(m)));
        if (!days.isEmpty()) t.put("Served", days);
        if (!raidMorning.isEmpty()) t.putString("RaidMorning", raidMorning);
        ListTag been = new ListTag();
        for (UUID id : visitors) been.add(NbtUtils.createUUID(id));
        if (!been.isEmpty()) t.put("Visitors", been);
        if (closed) t.putBoolean("Closed", true);
        return t;
    }

    static NestYard load(CompoundTag t, HolderLookup.Provider registries) {
        NestYard y = new NestYard();
        for (Tag s : t.getList("Store", Tag.TAG_COMPOUND)) {
            CompoundTag slot = (CompoundTag) s;
            int i = slot.getByte("Slot");
            if (i >= 0 && i < y.store.getContainerSize()) y.store.setItem(i, ItemStack.parse(registries, slot.getCompound("Item")).orElse(ItemStack.EMPTY));
        }
        Map<String, Map<String, Integer>> gives = new LinkedHashMap<>();
        CompoundTag land = t.getCompound("Land");
        for (String role : land.getAllKeys()) gives.put(role, counts(land.getCompound(role)));
        y.land = new NestDawn.Land(gives, t.getString("Forage"));
        if (t.contains("MealDay")) y.mealDay = t.getLong("MealDay");
        y.watched = t.getInt("Watched");
        for (Tag id : t.getList("Unfed", Tag.TAG_INT_ARRAY)) y.unfed.add(NbtUtils.loadUUID(id));
        for (Tag id : t.getList("Moulted", Tag.TAG_INT_ARRAY)) y.moulted.add(NbtUtils.loadUUID(id));
        for (Tag id : t.getList("Dim", Tag.TAG_INT_ARRAY)) y.dim.add(NbtUtils.loadUUID(id));
        y.brought.putAll(counts(t.getCompound("Brought")));
        y.morning.putAll(counts(t.getCompound("Morning")));
        y.owed = t.getBoolean("Owed");
        y.thriving = t.getBoolean("Thriving");
        CompoundTag deeds = t.getCompound("Deeds");
        y.beds = deeds.getInt("Beds");
        y.built = deeds.getInt("Built");
        y.thrived = deeds.getInt("Thrived");
        y.raidsHeld = deeds.getInt("RaidsHeld");
        y.guardNights = deeds.getInt("GuardNights");
        y.hatched = deeds.getInt("Hatched");
        y.leadsFollowed = deeds.getInt("Leads");
        y.raid = t.getString("Raid");
        y.seen = sights(t.getList("Seen", Tag.TAG_STRING));
        y.told.addAll(sights(t.getList("Told", Tag.TAG_STRING)));
        y.lead = Sight.parse(t.getString("Lead"));
        y.followed = t.getBoolean("Followed");
        CompoundTag days = t.getCompound("Served");
        for (String id : days.getAllKeys()) y.served.put(UUID.fromString(id), counts(days.getCompound(id)));
        y.raidMorning = t.getString("RaidMorning");
        for (Tag id : t.getList("Visitors", Tag.TAG_INT_ARRAY)) y.visitors.add(NbtUtils.loadUUID(id));
        y.closed = t.getBoolean("Closed");
        return y;
    }

    private static ListTag sights(List<Sight> l) {
        ListTag out = new ListTag();
        for (Sight s : l) out.add(net.minecraft.nbt.StringTag.valueOf(s.line()));
        return out;
    }

    private static List<Sight> sights(ListTag l) {
        List<Sight> out = new ArrayList<>();
        for (Tag s : l) Sight.parse(s.getAsString()).ifPresent(out::add);
        return out;
    }

    static CompoundTag counts(Map<String, Integer> m) {
        CompoundTag t = new CompoundTag();
        m.forEach(t::putInt);
        return t;
    }

    static Map<String, Integer> counts(CompoundTag t) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String k : t.getAllKeys()) m.put(k, t.getInt(k));
        return m;
    }

    /** For game tests: as if the Nest had seen this many nights guarded, eggs hatched and leads followed. */
    public void forTestsDid(int nights, int eggs, int leads) {
        guardNights = nights;
        hatched = eggs;
        leadsFollowed = leads;
    }
}
