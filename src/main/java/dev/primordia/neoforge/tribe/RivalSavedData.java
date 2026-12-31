package dev.primordia.neoforge.tribe;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Every rival tribe in the world ({@code primordia_rivals}), by rival id, plus DNA owed to chiefs who were offline
 * when a rival was won. Kept apart from {@link TribeSavedData} so the player's tribe record stays unchanged.
 */
public final class RivalSavedData extends SavedData {
    public static final String NAME = "primordia_rivals";
    public static final Factory<RivalSavedData> FACTORY = new Factory<>(RivalSavedData::new, RivalSavedData::load, null);

    private final Map<UUID, RivalTribe> rivals = new LinkedHashMap<>();
    private final Map<UUID, Integer> owedDna = new HashMap<>();
    /** tribe → the last day a rival raided it (never two nights running). */
    private final Map<UUID, Long> lastRaid = new HashMap<>();
    /** tribe → the last day a rival's thief came for its food (one a day at most). */
    private final Map<UUID, Long> lastThief = new HashMap<>();
    /** rival → raids in a row it was beaten off at one of the tribe's drums ({@link dev.primordia.core.tribe.RaidWays}). */
    private final Map<UUID, Long> beatenAtDrum = new HashMap<>();
    /** Won rivals whose spoils the chief has yet to be handed. A rival won before there were spoils is never in it. */
    private final java.util.Set<UUID> spoilsOwed = new java.util.LinkedHashSet<>();

    public static RivalSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Optional<RivalTribe> get(UUID id) {
        return Optional.ofNullable(rivals.get(id));
    }

    /** A tribe's rivals in the order they appeared. */
    public List<RivalTribe> of(UUID tribe) {
        List<RivalTribe> out = new ArrayList<>();
        for (RivalTribe r : rivals.values()) if (!r.isFree() && r.tribe().equals(tribe)) out.add(r);
        out.sort((a, b) -> Integer.compare(a.index(), b.index()));
        return out;
    }

    /** Tribes that face nobody yet ({@link RivalTribe#isFree}). */
    public List<RivalTribe> free() {
        return rivals.values().stream().filter(RivalTribe::isFree).toList();
    }

    /** Every tribe on record, free ones too. */
    public List<RivalTribe> all() {
        return List.copyOf(rivals.values());
    }

    /** The rival whose camp Totem stands at this block, if any. */
    public Optional<RivalTribe> at(String dim, int x, int y, int z) {
        for (RivalTribe r : rivals.values()) {
            Tribe.Totem c = r.camp();
            if (c.dim().equals(dim) && c.x() == x && c.y() == y && c.z() == z) return Optional.of(r);
        }
        return Optional.empty();
    }

    /** Keeps a tribe, and returns it as it is kept: one with the name of another rival of the same tribe gets a name of its own. */
    public RivalTribe put(RivalTribe r) {
        RivalTribe kept = named(r);
        rivals.put(r.id(), kept);
        setDirty();
        return kept;
    }

    /** Rivals are called after their species, and two of them can be of one. The one that came first keeps the name. */
    private RivalTribe named(RivalTribe r) {
        return r.isFree() || !taken(r, r.name()) ? r : r.called(RivalTribe.otherName(r.seed(), name -> taken(r, name)));
    }

    private boolean taken(RivalTribe r, String name) {
        for (RivalTribe o : rivals.values()) if (!o.id().equals(r.id()) && o.tribe().equals(r.tribe()) && o.name().equalsIgnoreCase(name)) return true;
        return false;
    }

    /** A tribe is gone altogether (tests). */
    public void remove(UUID rival) {
        if (rivals.remove(rival) != null) setDirty();
    }

    /** Drops every rival of a tribe that no longer exists. */
    public void forgetTribe(UUID tribe) {
        boolean changed = rivals.values().removeIf(r -> !r.isFree() && r.tribe().equals(tribe));
        if (spoilsOwed.retainAll(rivals.keySet())) changed = true;
        if (beatenAtDrum.keySet().retainAll(rivals.keySet())) changed = true;
        if (lastThief.remove(tribe) != null) changed = true;
        if (lastRaid.remove(tribe) != null) changed = true;
        if (changed) setDirty();
    }

    public long lastRaidDay(UUID tribe) {
        return lastRaid.getOrDefault(tribe, Long.MIN_VALUE / 2);
    }

    public void raided(UUID tribe, long day) {
        lastRaid.put(tribe, day);
        setDirty();
    }

    public int beatenAtDrum(UUID rival) {
        return (int) Math.min(100, beatenAtDrum.getOrDefault(rival, 0L));
    }

    public void beatenAtDrum(UUID rival, int times) {
        Long had = times <= 0 ? beatenAtDrum.remove(rival) : beatenAtDrum.put(rival, (long) times);
        if (had == null ? times > 0 : had != times) setDirty();
    }

    public long lastThiefDay(UUID tribe) {
        return lastThief.getOrDefault(tribe, -1L);
    }

    public void thiefCame(UUID tribe, long day) {
        lastThief.put(tribe, day);
        setDirty();
    }

    public void oweSpoils(UUID rival) {
        if (spoilsOwed.add(rival)) setDirty();
    }

    public void spoilsGiven(UUID rival) {
        if (spoilsOwed.remove(rival)) setDirty();
    }

    public List<UUID> spoilsOwed() {
        return List.copyOf(spoilsOwed);
    }

    public void owe(UUID player, int dna) {
        owedDna.merge(player, dna, Integer::sum);
        setDirty();
    }

    public int takeOwed(UUID player) {
        Integer v = owedDna.remove(player);
        if (v != null) setDirty();
        return v == null ? 0 : v;
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (RivalTribe r : rivals.values()) list.add(write(r));
        tag.put("Rivals", list);
        ListTag owed = new ListTag();
        owedDna.forEach((p, n) -> {
            CompoundTag o = new CompoundTag();
            o.putUUID("Player", p);
            o.putInt("Dna", n);
            owed.add(o);
        });
        tag.put("Owed", owed);
        tag.put("LastRaid", days(lastRaid));
        tag.put("LastThief", days(lastThief));
        if (!beatenAtDrum.isEmpty()) tag.put("BeatenAtDrum", days(beatenAtDrum)); // optional: a save without it has no rival that learnt
        ListTag spoils = new ListTag();
        spoilsOwed.forEach(r -> spoils.add(net.minecraft.nbt.NbtUtils.createUUID(r)));
        tag.put("SpoilsOwed", spoils);
        tag.putInt("Version", 1);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.RIVALS);
    }

    public static RivalSavedData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.RIVALS);
        RivalSavedData d = new RivalSavedData();
        for (Tag t : tag.getList("Rivals", Tag.TAG_COMPOUND)) {
            RivalTribe r = read((CompoundTag) t);
            if (r != null) d.rivals.put(r.id(), r);
        }
        for (Tag t : tag.getList("Owed", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) t;
            if (o.hasUUID("Player")) d.owedDna.put(o.getUUID("Player"), o.getInt("Dna"));
        }
        days(tag.getCompound("LastRaid"), d.lastRaid);
        days(tag.getCompound("LastThief"), d.lastThief);
        days(tag.getCompound("BeatenAtDrum"), d.beatenAtDrum);
        d.beatenAtDrum.keySet().retainAll(d.rivals.keySet());
        for (Tag t : tag.getList("SpoilsOwed", Tag.TAG_INT_ARRAY)) {
            UUID r = net.minecraft.nbt.NbtUtils.loadUUID(t);
            if (d.rivals.containsKey(r)) d.spoilsOwed.add(r);
        }
        return d;
    }

    private static CompoundTag days(Map<UUID, Long> from) {
        CompoundTag out = new CompoundTag();
        from.forEach((t, day) -> out.putLong(t.toString(), day));
        return out;
    }

    private static void days(CompoundTag from, Map<UUID, Long> into) {
        for (String k : from.getAllKeys()) {
            try {
                into.put(UUID.fromString(k), from.getLong(k));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    static CompoundTag write(RivalTribe r) {
        CompoundTag c = new CompoundTag();
        c.putUUID("Id", r.id());
        c.putUUID("Tribe", r.tribe());
        c.putInt("Index", r.index());
        c.putString("Name", r.name());
        c.putLong("Seed", r.seed());
        c.putUUID("Species", r.species());
        c.putString("Diet", r.diet().name());
        c.putInt("Colour", r.colour());
        c.putString("Dim", r.camp().dim());
        c.putIntArray("Camp", new int[]{r.camp().x(), r.camp().y(), r.camp().z()});
        c.putInt("Members", r.members());
        c.putInt("Size", r.size());
        c.putInt("Food", r.food());
        c.putBoolean("Totem", r.totemStanding());
        c.putLong("ChiefDownUntil", r.chiefDownUntil());
        c.putInt("Goodwill", r.goodwill());
        c.putIntArray("Raid", new int[]{r.raid().guardsDefeated(), r.raid().chiefDefeats()});
        CompoundTag trade = new CompoundTag();
        trade.putBoolean("Started", r.trade().started());
        trade.putString("Settle", r.trade().settle().name());
        r.trade().stock().ifPresent(s -> {
            CompoundTag goods = new CompoundTag();
            s.goods().forEach((g, h) -> {
                CompoundTag held = new CompoundTag();
                held.putDouble("Stock", h.stock());
                held.putDouble("Supply", h.supply());
                goods.put(g, held);
            });
            trade.put("Goods", goods);
            trade.putLong("GoodsDay", s.day());
        });
        c.put("Trade", trade);
        c.putInt("TrialsPassed", r.trials().passed());
        c.putLong("TrialRetryAt", r.trials().retryAt());
        r.wonBy().ifPresent(w -> c.putString("WonBy", w.name()));
        if (!r.meeting().equals(RivalTribe.Meeting.NONE)) c.put("Meeting", writeMeeting(r.meeting()));
        if (r.dwelling() != dev.primordia.core.dwell.Dwelling.LAND) c.putString("Dwelling", r.dwelling().id());
        return c;
    }

    static RivalTribe read(CompoundTag c) {
        if (!c.hasUUID("Id") || !c.hasUUID("Tribe") || !c.hasUUID("Species")) return null;
        int[] pos = c.getIntArray("Camp");
        if (pos.length != 3) return null;
        Diet diet;
        try {
            diet = Diet.valueOf(c.getString("Diet"));
        } catch (IllegalArgumentException e) {
            diet = Diet.OMNIVORE;
        }
        int[] raid = c.getIntArray("Raid");
        CompoundTag tr = c.getCompound("Trade");
        Optional<RivalTribe.Route> won = Optional.empty();
        if (c.contains("WonBy")) {
            try {
                won = Optional.of(RivalTribe.Route.valueOf(c.getString("WonBy")));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return new RivalTribe(c.getUUID("Id"), c.getUUID("Tribe"), c.getInt("Index"), c.getString("Name"), c.getLong("Seed"),
                c.getUUID("Species"), diet, c.getInt("Colour"), new Tribe.Totem(c.getString("Dim"), pos[0], pos[1], pos[2]),
                c.getInt("Members"), c.getInt("Size"), c.getInt("Food"), c.getBoolean("Totem"), c.getLong("ChiefDownUntil"),
                c.getInt("Goodwill"), raid.length == 2 ? new RivalTribe.Raid(raid[0], raid[1]) : RivalTribe.Raid.NONE,
                readTrade(tr),
                new RivalTribe.Trials(c.getInt("TrialsPassed"), c.contains("TrialRetryAt") ? c.getLong("TrialRetryAt") : c.contains("TrialDay") && c.getLong("TrialDay") >= 0 ? 0 : -1), won,
                dev.primordia.core.dwell.Dwelling.byId(c.getString("Dwelling")), c.contains("Meeting") ? readMeeting(c.getCompound("Meeting")) : RivalTribe.Meeting.NONE);
    }

    private static CompoundTag writeMeeting(RivalTribe.Meeting m) {
        CompoundTag c = new CompoundTag();
        c.putBoolean("Met", m.met());
        c.putLong("MetDay", m.metDay());
        c.putInt("Loads", m.loads());
        c.putLong("LoadDay", m.loadDay());
        c.putLong("LostDay", m.lostDay());
        c.putBoolean("Pact", m.pact());
        c.putLong("SongDay", m.songDay());
        c.putInt("Songs", m.songs());
        c.putInt("Visits", m.visits());
        if (m.owed() > 0) c.putInt("Owed", m.owed());
        // Optional: one from before deeds in a row were kept has done none yet.
        if (m.deed() != dev.primordia.core.tribe.RivalWants.Deed.NONE) {
            c.putString("Deed", m.deed().name());
            c.putInt("Row", m.row());
            c.putLong("DeedDay", m.deedDay());
        }
        if (m.again()) c.putBoolean("Again", true);
        return c;
    }

    private static RivalTribe.Meeting readMeeting(CompoundTag c) {
        return new RivalTribe.Meeting(c.getBoolean("Met"), day(c, "MetDay"), c.getInt("Loads"), day(c, "LoadDay"), day(c, "LostDay"),
                c.getBoolean("Pact"), day(c, "SongDay"), c.getInt("Visits"), c.getInt("Owed"), c.getInt("Songs"),
                deed(c.getString("Deed")), c.getInt("Row"), day(c, "DeedDay"), c.getBoolean("Again"));
    }

    private static dev.primordia.core.tribe.RivalWants.Deed deed(String name) {
        for (var d : dev.primordia.core.tribe.RivalWants.Deed.values()) if (d.name().equals(name)) return d;
        return dev.primordia.core.tribe.RivalWants.Deed.NONE;
    }

    private static long day(CompoundTag c, String key) { return c.contains(key) ? c.getLong(key) : -1; }

    /** For tests: a rival written and read again. */
    public static RivalTribe forTestsRoundTrip(RivalTribe r) { return read(write(r)); }

    /** What passed between it and the tribe in goods, as saved (v7; {@code SaveFormats.rivalMarket}). */
    public static RivalTribe.Trade readTrade(CompoundTag tr) {
        RivalTribe.Settle settle = RivalTribe.Settle.NOTHING;
        for (RivalTribe.Settle x : RivalTribe.Settle.values()) if (x.name().equals(tr.getString("Settle"))) settle = x;
        if (!tr.contains("Goods")) return new RivalTribe.Trade(tr.getBoolean("Started"), settle, Optional.empty());
        CompoundTag goods = tr.getCompound("Goods");
        java.util.Map<String, dev.primordia.core.civ.rival.CityGoods.Held> held = new java.util.HashMap<>();
        for (String g : goods.getAllKeys()) held.put(g, new dev.primordia.core.civ.rival.CityGoods.Held(goods.getCompound(g).getDouble("Stock"), goods.getCompound(g).getDouble("Supply")));
        return new RivalTribe.Trade(tr.getBoolean("Started"), settle, Optional.of(new dev.primordia.core.tribe.TribeMarket.Stock(held, tr.getLong("GoodsDay"))));
    }
}
