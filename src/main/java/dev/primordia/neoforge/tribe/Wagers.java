package dev.primordia.neoforge.tribe;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.progress.DnaBalance;
import dev.primordia.core.tribe.SongMatchRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Holds what two players put into a song match ({@link SongMatches}), from the moment both accept until each has what is
 * theirs. Nothing leaves a pack before that moment, and what does is in {@code primordia_wagers}, not on anybody.
 *
 * <p><b>Nothing is lost or copied, even in a crash.</b> The world's files and each player's file are written at different
 * moments, so each side must be right whichever of them is older:
 * <ol>
 * <li>{@link #take} writes the store to disk <i>first</i>, then empties the packs, marks each player with the wager's id and
 *     saves them. A player whose file is from before that has no mark and still has the things, so {@link #pay} gives
 *     them nothing.</li>
 * <li>{@link #settle} writes who is owed what to disk before anybody is paid.</li>
 * <li>What is owed is a list of parcels, and a player's mark says which they have had. The mark and the pack are in
 *     the same file, so a parcel is either given and marked or neither.</li>
 * <li>The store forgets a player's parcels only after the player's file that marks them all is saved.</li>
 * </ol>
 * A wager still open when the world opens was cut short: everybody gets their own back. Somebody offline is paid when they
 * come back, somebody dead once they stand again, and what a full pack has no room for waits until it does.
 */
public final class Wagers extends WorldStore<List<Wagers.Held>> {
    public static final String NAME = "primordia_wagers";

    /** What one player put in. The stacks are never handed out, only copies. */
    public record Stake(UUID player, int dna, List<ItemStack> items) {
        public boolean nothing() { return dna <= 0 && items.isEmpty(); }
    }

    /** One thing owed: DNA, or a stack. */
    public record Parcel(int dna, ItemStack item) {}

    /** What a player is owed, and whether they won it or have their own back. */
    public record Due(UUID player, boolean won, List<Parcel> parcels) {}

    /** One wager: open while the match is on ({@code due} empty), then owed. */
    public record Held(UUID id, boolean open, List<Stake> stakes, List<Due> due) {
        Optional<Due> dueTo(UUID player) { return due.stream().filter(d -> d.player().equals(player)).findFirst(); }
    }

    private static final Codec<Stake> STAKE = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Player").forGetter(Stake::player),
            WorldCodecs.field(Codec.INT, "Dna", 0).forGetter(Stake::dna),
            WorldCodecs.field(WorldCodecs.list(ItemStack.CODEC), "Items", List.of()).forGetter(Stake::items)).apply(i, Stake::new));
    private static final Codec<Parcel> PARCEL = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.INT, "Dna", 0).forGetter(Parcel::dna),
            // Never skipped if it can't be read: the places in the list are what a player's mark counts by.
            WorldCodecs.field(ItemStack.OPTIONAL_CODEC, "Item", ItemStack.EMPTY).forGetter(Parcel::item)).apply(i, Parcel::new));
    private static final Codec<Due> DUE = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Player").forGetter(Due::player),
            WorldCodecs.field(Codec.BOOL, "Won", false).forGetter(Due::won),
            WorldCodecs.field(PARCEL.listOf(), "Parcels", List.of()).forGetter(Due::parcels)).apply(i, Due::new));
    private static final Codec<Held> HELD = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Id").forGetter(Held::id),
            WorldCodecs.field(Codec.BOOL, "Open", true).forGetter(Held::open),
            WorldCodecs.field(WorldCodecs.list(STAKE), "Stakes", List.of()).forGetter(Held::stakes),
            WorldCodecs.field(WorldCodecs.list(DUE), "Due", List.of()).forGetter(Held::due)).apply(i, Held::new));
    private static final Codec<List<Held>> CODEC = WorldCodecs.list(HELD).fieldOf("Wagers").codec();

    public static final Kind<List<Held>, Wagers> KIND = WorldStore.kind(NAME, SaveFormats.WAGERS, CODEC, List::of, Wagers::new);
    public static final Factory<Wagers> FACTORY = KIND.factory();

    private Wagers(List<Held> held) { super(KIND, held); }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> opened(e.getServer()));
        WorldClock.every(20, Wagers::tick);
    }

    // ---- the packs ----------------------------------------------------------------------------------------------

    /** How many of this very thing (its name, wear and enchantments too) the player's pack holds. */
    static int carried(ServerPlayer p, ItemStack like) {
        int n = 0;
        for (int i = 0; i < SongMatchRules.PACK_SLOTS; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (ItemStack.isSameItemSameComponents(s, like)) n += s.getCount();
        }
        return n;
    }

    /** Whether the player has all of it on them now. */
    static boolean has(ServerPlayer p, int dna, List<ItemStack> items) {
        if (dna < 0 || Evolution.get(p).dna() < dna) return false;
        for (ItemStack like : items) {
            int want = 0;
            for (ItemStack s : items) if (ItemStack.isSameItemSameComponents(s, like)) want += s.getCount();
            if (like.isEmpty() || carried(p, like) < want) return false;
        }
        return true;
    }

    private static boolean fits(ServerPlayer p, ItemStack stack) {
        int room = 0;
        for (int i = 0; i < SongMatchRules.PACK_SLOTS; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty()) room += stack.getMaxStackSize();
            else if (s.isStackable() && ItemStack.isSameItemSameComponents(s, stack)) room += Math.max(0, s.getMaxStackSize() - s.getCount());
        }
        return room >= stack.getCount();
    }

    // ---- a player's mark ----------------------------------------------------------------------------------------

    /** In the part of a player's data that death keeps: the last wager that took from them, and which of its parcels they have had. */
    private static final String MARK = "primordia_wager", ID = "Id", HAD = "Had";

    private static CompoundTag mark(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(MARK);
    }

    private static void mark(ServerPlayer p, UUID wager, long had) {
        CompoundTag kept = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG), m = new CompoundTag();
        m.putUUID(ID, wager);
        m.putLong(HAD, had);
        kept.put(MARK, m);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }

    private static boolean marked(ServerPlayer p, UUID wager) {
        CompoundTag m = mark(p);
        return m.hasUUID(ID) && m.getUUID(ID).equals(wager);
    }

    // ---- the store ----------------------------------------------------------------------------------------------

    /** Whether the file on disk is behind what is here, because it could not be written. Nobody is paid until it is. */
    private boolean behind;

    /** Writes this file now, and comes back once it is on disk. False if it could not be: the game's own writing would only log that. */
    private static boolean write(MinecraftServer server) {
        // The overworld's data folder, where KIND keeps it.
        java.nio.file.Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat");
        Wagers store = KIND.get(server);
        CompoundTag all = new CompoundTag();
        all.put("data", store.save(new CompoundTag(), server.registryAccess()));
        NbtUtils.addCurrentDataVersion(all);
        try {
            IOUtilities.waitUntilIOWorkerComplete(); // the game may be writing this very file
            java.nio.file.Files.createDirectories(file.getParent());
            IOUtilities.writeNbtCompressed(all, file);
            store.behind = false;
        } catch (java.io.IOException e) {
            LogUtils.getLogger().error("What is staked in song matches could not be saved", e);
            store.behind = true;
        }
        return !store.behind;
    }

    /** Every player's file, now. Whoever hosts the world from their own game is kept in the world's file, which the game leaves for later. */
    private static void savePlayers(MinecraftServer server) {
        server.getPlayerList().saveAll();
        CompoundTag host = server.getPlayerList().getSingleplayerData();
        if (host != null) server.storageSource.saveDataTag(server.registryAccess(), server.getWorldData(), host);
    }

    private static Optional<Held> find(MinecraftServer server, UUID id) {
        return KIND.get(server).get().stream().filter(h -> h.id().equals(id)).findFirst();
    }

    /** Puts {@code now} in the place of the wager with its id, or, with null, takes that one out. */
    private static void put(MinecraftServer server, UUID id, Held now) {
        KIND.get(server).update(old -> {
            List<Held> out = new ArrayList<>(old);
            out.removeIf(h -> h.id().equals(id));
            if (now != null) out.add(now);
            return List.copyOf(out);
        });
    }

    /** Whether something of an earlier match is still held for them. They can play on, but not put anything in. */
    public static boolean owed(MinecraftServer server, UUID player) {
        return KIND.get(server).get().stream().anyMatch(h -> h.open() ? h.stakes().stream().anyMatch(s -> s.player().equals(player)) : h.dueTo(player).isPresent());
    }

    // ---- taking, settling, paying -------------------------------------------------------------------------------

    /**
     * Takes both stakes at once, or nothing: false if either no longer has all of theirs, is dead, or is still owed something.
     */
    static boolean take(UUID id, ServerPlayer a, Stake as, ServerPlayer b, Stake bs) {
        MinecraftServer server = a.server;
        if (a.getUUID().equals(b.getUUID()) || !as.player().equals(a.getUUID()) || !bs.player().equals(b.getUUID())) return false;
        if (!a.isAlive() || !b.isAlive() || owed(server, a.getUUID()) || owed(server, b.getUUID()) || find(server, id).isPresent()) return false;
        if (as.items().size() > SongMatchRules.MOST_STACKS || bs.items().size() > SongMatchRules.MOST_STACKS) return false;
        if (!has(a, as.dna(), as.items()) || !has(b, bs.dna(), bs.items())) return false;
        put(server, id, new Held(id, true, List.of(copy(as), copy(bs)), List.of()));
        if (!write(server)) {
            put(server, id, null);
            return false;
        }
        empty(a, id, as);
        empty(b, id, bs);
        savePlayers(server);
        return true;
    }

    private static Stake copy(Stake s) {
        return new Stake(s.player(), s.dna(), s.items().stream().map(ItemStack::copy).toList());
    }

    /** Only after {@link #has}: what is staked leaves the pack, and the player is marked. */
    private static void empty(ServerPlayer p, UUID id, Stake s) {
        Inventory inv = p.getInventory();
        for (ItemStack like : s.items()) {
            int left = like.getCount();
            for (int i = 0; i < SongMatchRules.PACK_SLOTS && left > 0; i++) {
                ItemStack in = inv.getItem(i);
                if (!ItemStack.isSameItemSameComponents(in, like)) continue;
                int n = Math.min(left, in.getCount());
                inv.removeItem(i, n);
                left -= n;
            }
            if (left > 0) throw new IllegalStateException("A stake was counted but not there: " + like);
        }
        if (s.dna() > 0) Evolution.set(p, Evolution.get(p).spend(s.dna()).orElseThrow());
        mark(p, id, 0);
        inv.setChanged();
        p.inventoryMenu.broadcastChanges();
    }

    /**
     * The match is over: the winner is owed everything both put in, or, with no winner, everybody their own. Those who are
     * here are paid at once. A wager that is already settled stays as it is.
     */
    static void settle(MinecraftServer server, UUID id, UUID winner) {
        Held h = find(server, id).filter(Held::open).orElse(null);
        if (h == null) return;
        put(server, id, owed(h, winner));
        write(server);
        for (Stake s : h.stakes()) {
            ServerPlayer p = server.getPlayerList().getPlayer(s.player());
            if (p != null) pay(p);
        }
    }

    private static Held owed(Held h, UUID winner) {
        List<Due> due = new ArrayList<>();
        if (winner != null) {
            List<Parcel> all = new ArrayList<>();
            for (Stake s : h.stakes()) all.addAll(parcels(s));
            due.add(new Due(winner, true, List.copyOf(all)));
        } else for (Stake s : h.stakes()) if (!s.nothing()) due.add(new Due(s.player(), false, parcels(s)));
        return new Held(h.id(), false, h.stakes(), List.copyOf(due));
    }

    private static List<Parcel> parcels(Stake s) {
        List<Parcel> out = new ArrayList<>();
        if (s.dna() > 0) out.add(new Parcel(s.dna(), ItemStack.EMPTY));
        for (ItemStack i : s.items()) out.add(new Parcel(0, i.copy()));
        return List.copyOf(out);
    }

    /** Gives a player what they are owed and have room for. */
    static void pay(ServerPlayer p) {
        MinecraftServer server = p.server;
        if (!p.isAlive() || p.hasDisconnected()) return;
        if (KIND.get(server).behind && !write(server)) return;
        for (Held h : KIND.get(server).get()) {
            Due d = h.open() ? null : h.dueTo(p.getUUID()).orElse(null);
            if (d == null) continue;
            if (!marked(p, h.id())) { // their file is from before anything was taken: they still have it
                forget(server, h, d);
                continue;
            }
            long had = mark(p).getLong(HAD), before = had;
            for (int i = 0; i < d.parcels().size(); i++) {
                Parcel x = d.parcels().get(i);
                if ((had & 1L << i) != 0 || !x.item().isEmpty() && !fits(p, x.item())) continue;
                // DNA from a match is spent like any other, but isn't earned: it never raises a level.
                if (x.dna() > 0) Evolution.set(p, Evolution.get(p).withDna(DnaBalance.add(Evolution.get(p).dna(), x.dna())));
                if (!x.item().isEmpty()) p.getInventory().add(x.item().copy());
                had |= 1L << i;
            }
            if (had != before) {
                mark(p, h.id(), had);
                p.inventoryMenu.broadcastChanges();
            }
            int left = d.parcels().size() - Long.bitCount(had);
            if (left > 0) {
                if (had != before || server.getTickCount() % 200 < 20) Notify.bar(p, Notify.Tone.HINT, "tribe.song_match.make_room", left);
                continue;
            }
            savePlayers(server);
            forget(server, h, d);
            Notify.news(p, Notify.Tone.NEWS, d.won() ? "tribe.song_match.paid_won" : "tribe.song_match.paid_back");
        }
    }

    private static void forget(MinecraftServer server, Held h, Due d) {
        Held now = find(server, h.id()).orElse(h);
        List<Due> rest = now.due().stream().filter(x -> !x.player().equals(d.player())).toList();
        put(server, h.id(), rest.isEmpty() ? null : new Held(now.id(), false, now.stakes(), rest));
    }

    private static void tick(MinecraftServer server) {
        for (Held h : KIND.get(server).get()) for (Due d : h.due()) {
            ServerPlayer p = server.getPlayerList().getPlayer(d.player());
            if (p != null) pay(p);
        }
    }

    /** The world has opened: a match that was on when it closed is off, and everybody gets their own back. */
    static void opened(MinecraftServer server) {
        for (Held h : KIND.get(server).get()) if (h.open()) put(server, h.id(), owed(h, null));
        if (!KIND.get(server).get().isEmpty()) write(server);
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    public static void forTestsPay(ServerPlayer p) { pay(p); }

    public static void forTestsOpened(MinecraftServer server) { opened(server); }

    /** For tests: nothing is held for this player, or by a match of theirs, any more. */
    public static void forTestsForget(MinecraftServer server, UUID player) {
        for (Held h : KIND.get(server).get()) if (h.stakes().stream().anyMatch(s -> s.player().equals(player))) put(server, h.id(), null);
    }

    /** For tests: a saved store with its open matches won by this player and nobody paid. */
    public static CompoundTag forTestsSettled(CompoundTag open, UUID winner, net.minecraft.core.HolderLookup.Provider registries) {
        Wagers w = FACTORY.deserializer().apply(open, registries);
        w.update(all -> all.stream().map(h -> h.open() ? owed(h, winner) : h).toList());
        return w.save(new CompoundTag(), registries);
    }
}
