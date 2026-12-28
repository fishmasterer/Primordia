package dev.primordia.neoforge.civ.war;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.war.CarryRules;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What a player's party carries (docs/party-goods.md): every kind of item once, with how many of it there are, and the animals led along. It is kept with
 * the player, so what goes between their pockets and it lies in one file. Who may use it, and when, is {@link PartyGoods}.
 */
public final class GoodsStore {
    /** The most kinds of things, how large each may be when it is saved, and all of them together, so that the player's file stays readable. */
    public static final int KINDS = 512, KIND_BYTES = 32 << 10, BYTES = 1 << 20;
    private static final long MOST = 1_000_000_000L;

    /** So many of one kind of item. Kept ones are never eaten, sold or handed over. */
    public static final class Row {
        /** Its number, which no other row of this store ever has. */
        public final int id;
        private final ItemStack one;
        private final int bytes;
        private final long weighs;
        private long count;
        private boolean kept;

        private Row(int id, ItemStack one, int bytes, long count, boolean kept) {
            this.id = id;
            this.one = one;
            this.bytes = bytes;
            this.weighs = GoodsStore.weighs(one);
            this.count = count;
            this.kept = kept;
        }

        /** One of them. Never changed by whoever gets it. */
        public ItemStack one() { return one; }

        public long count() { return count; }

        public boolean kept() { return kept; }

        public int bytes() { return bytes; }

        /** What one of them weighs, with all that is in it ({@link CarryRules}). */
        public long weighs() { return weighs; }
    }

    /** An animal led along, as it was saved, and whether it wears a chest. */
    public record Beast(CompoundTag saved, boolean pack) {
        public String type() { return saved.getString("id"); }
    }

    private final List<Row> rows = new ArrayList<>();
    /** Rows that this game can't read, say from a mod that is gone. They are saved again as they were. */
    private final List<Tag> unread = new ArrayList<>();
    private final List<Beast> beasts = new ArrayList<>();
    /** The party that has it, or else it lies at the Hall of the town. */
    @Nullable UUID party, town;
    private int next = 1, changes;

    public List<Row> rows() { return List.copyOf(rows); }

    public List<Beast> beasts() { return List.copyOf(beasts); }

    public Optional<Row> row(int id) { return rows.stream().filter(r -> r.id == id).findFirst(); }

    public Optional<Row> row(ItemStack like) { return rows.stream().filter(r -> ItemStack.isSameItemSameComponents(r.one, like)).findFirst(); }

    /** How much room all of it takes in the save. */
    public long bytes() {
        return rows.stream().mapToLong(Row::bytes).sum() + beasts.stream().mapToLong(b -> b.saved().sizeInBytes()).sum() + unread.stream().mapToLong(Tag::sizeInBytes).sum();
    }

    public boolean isEmpty() { return rows.isEmpty() && beasts.isEmpty() && unread.isEmpty(); }

    /** Grows with every change. */
    public int changes() { return changes; }

    /** What it all weighs. */
    public long load() { return rows.stream().mapToLong(r -> r.count * r.weighs).sum(); }

    /** What one of an item weighs, with all that is in it. */
    public static long weighs(ItemStack s) {
        long all = CarryRules.weight(1, s.getMaxStackSize());
        for (ItemStack in : s.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems()) all += in.getCount() * weighs(in);
        for (ItemStack in : s.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).items()) all += in.getCount() * weighs(in);
        return all;
    }

    /** Puts so many of an item in. False if there are too many kinds of things, or too much is written on this one. */
    public boolean add(ItemStack like, long n, HolderLookup.Provider registries) {
        if (like.isEmpty() || n <= 0) return false;
        Row r = row(like).orElse(null);
        if (r == null) {
            ItemStack one = like.copyWithCount(1);
            int bytes = one.save(registries).sizeInBytes();
            if (rows.size() >= KINDS || bytes > KIND_BYTES || bytes + bytes() > BYTES) return false;
            rows.add(r = new Row(next++, one, bytes, 0, false));
        }
        if (r.count + n > MOST) return false;
        r.count += n;
        changes++;
        return true;
    }

    /** Takes up to so many out. Returns how many. */
    public long take(Row r, long n) {
        if (!rows.contains(r)) return 0;
        long by = Math.clamp(n, 0, r.count);
        r.count -= by;
        if (r.count == 0) rows.remove(r);
        if (by > 0) changes++;
        return by;
    }

    public void keep(Row r, boolean on) {
        r.kept = on;
        changes++;
    }

    void lead(Beast b) {
        beasts.add(b);
        changes++;
    }

    void letGo(Beast b) {
        beasts.remove(b);
        changes++;
    }

    void at(@Nullable UUID party, @Nullable UUID town) {
        this.party = party;
        this.town = town;
        changes++;
    }

    // ---- how it is saved ----------------------------------------------------------------------------------------------

    private record SavedRow(ItemStack one, long count, boolean kept, int version) {
        static final Codec<SavedRow> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemStack.SINGLE_ITEM_CODEC.fieldOf("item").forGetter(SavedRow::one),
                Codec.LONG.fieldOf("count").forGetter(SavedRow::count),
                Codec.BOOL.optionalFieldOf("kept", false).forGetter(SavedRow::kept),
                Codec.INT.fieldOf("mc").forGetter(SavedRow::version)).apply(i, SavedRow::new));
    }

    private record Loaded(SavedRow row, int bytes) {}

    private record SavedBeast(CompoundTag saved, boolean pack, int version) {
        static final Codec<SavedBeast> CODEC = RecordCodecBuilder.create(i -> i.group(
                CompoundTag.CODEC.fieldOf("entity").forGetter(SavedBeast::saved),
                Codec.BOOL.optionalFieldOf("pack", false).forGetter(SavedBeast::pack),
                Codec.INT.fieldOf("mc").forGetter(SavedBeast::version)).apply(i, SavedBeast::new));
    }

    private static int now() { return SharedConstants.getCurrentVersion().getDataVersion().getVersion(); }

    /** The game upgrades the items in a player's own slots, but not those in here. */
    private static CompoundTag upgraded(CompoundTag row, String what, com.mojang.datafixers.DSL.TypeReference as) {
        int from = row.getInt("mc");
        if (from <= 0 || from >= now() || !row.contains(what)) return row;
        CompoundTag out = row.copy();
        out.put(what, DataFixers.getDataFixer().update(as, new Dynamic<>(NbtOps.INSTANCE, row.get(what)), from, now()).getValue());
        out.putInt("mc", now());
        return out;
    }

    /** One row, or what was saved for it if it can't be read. Never an error, which would lose all the others with it. */
    private static final Codec<Object> ROW = new Codec<>() {
        @Override
        public <T> DataResult<Pair<Object, T>> decode(DynamicOps<T> ops, T input) {
            Tag raw = ops.convertTo(NbtOps.INSTANCE, input);
            try {
                T now = raw instanceof CompoundTag c ? NbtOps.INSTANCE.convertTo(ops, upgraded(c, "item", References.ITEM_STACK)) : input;
                var read = SavedRow.CODEC.parse(ops, now);
                if (read.isSuccess() && !read.getOrThrow().one.isEmpty() && read.getOrThrow().count > 0) return DataResult.success(Pair.of(new Loaded(read.getOrThrow(), raw.sizeInBytes()), ops.empty()));
            } catch (RuntimeException e) {
                LogUtils.getLogger().warn("Something a party carries can't be read", e);
            }
            return DataResult.success(Pair.of(raw, ops.empty()));
        }

        @Override
        public <T> DataResult<T> encode(Object row, DynamicOps<T> ops, T prefix) {
            return row instanceof SavedRow s ? SavedRow.CODEC.encode(s, ops, prefix) : DataResult.success(NbtOps.INSTANCE.convertTo(ops, (Tag) row));
        }
    };

    private record Saved(List<Object> rows, List<SavedBeast> beasts, Optional<UUID> party, Optional<UUID> town) {}

    /** The {@code primordia:party_goods} attachment. */
    public static final Codec<GoodsStore> CODEC = Versioned.codec(RecordCodecBuilder.<Saved>create(i -> i.group(
            ROW.listOf().optionalFieldOf("rows", List.of()).forGetter(Saved::rows),
            SavedBeast.CODEC.listOf().optionalFieldOf("beasts", List.of()).forGetter(Saved::beasts),
            UUIDUtil.CODEC.optionalFieldOf("party").forGetter(Saved::party),
            UUIDUtil.CODEC.optionalFieldOf("town").forGetter(Saved::town)).apply(i, Saved::new)).xmap(GoodsStore::read, GoodsStore::written), SaveFormats.PARTY_GOODS);

    private static GoodsStore read(Saved in) {
        GoodsStore s = new GoodsStore();
        for (Object o : in.rows) {
            if (o instanceof Loaded(SavedRow r, int bytes)) s.rows.add(new Row(s.next++, r.one, bytes, Math.min(MOST, r.count), r.kept));
            else s.unread.add((Tag) o);
        }
        for (SavedBeast b : in.beasts) {
            CompoundTag t = new CompoundTag();
            t.put("entity", b.saved);
            t.putInt("mc", b.version);
            s.beasts.add(new Beast(upgraded(t, "entity", References.ENTITY).getCompound("entity"), b.pack));
        }
        s.party = in.party.orElse(null);
        s.town = in.town.orElse(null);
        return s;
    }

    private Saved written() {
        List<Object> all = new ArrayList<>();
        for (Row r : rows) all.add(new SavedRow(r.one, r.count, r.kept, now()));
        all.addAll(unread);
        return new Saved(all, beasts.stream().map(b -> new SavedBeast(b.saved, b.pack, now())).toList(), Optional.ofNullable(party), Optional.ofNullable(town));
    }

    /** How many rows this game can't read. */
    public int forTestsUnread() { return unread.size(); }
}
