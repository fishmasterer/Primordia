package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.PlayerTrade;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import java.util.function.Function;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Trade routes between player towns (rival-multiplayer design, step 3; rules in {@link PlayerTrade}). Any member
 * opens a route at the other town's Hall (or from the town list). Crates of 16 go in person (use their Hall with the
 * crate in hand) or by your Market's crews at dawn, their wants first. The goods land in the receiver's Market
 * chests; the sender is paid wealth, the receiver a little, and the meter between the towns rises.
 */
public final class TownTrade {
    private TownTrade() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(TownTrade::commands);
    }

    // ---- wants -----------------------------------------------------------------------------------------------------

    /** The two goods a town's Market shows: those a steward set, then automatic ones. */
    public static List<String> wants(MinecraftServer server, UUID town) {
        long rotation = TownSavedData.get(server).onlineDays(town) / PlayerTrade.ROTATE_DAYS;
        return PlayerTrade.wants(Data.get(server).get().wants.getOrDefault(town, List.of()),
                PlayerTrade.autoWants(town.getMostSignificantBits() ^ town.getLeastSignificantBits(), rotation));
    }

    static String words(String item) {
        Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(item));
        return it.getDescription().getString();
    }

    static String wantsLine(MinecraftServer server, UUID town) {
        List<String> w = new ArrayList<>();
        for (String s : wants(server, town)) w.add(words(s));
        return String.join(" and ", w);
    }

    /** A steward sets a want from the item in hand ({@code slot} 1 or 2), or clears the set ones. */
    public static boolean setWant(ServerPlayer p, int slot) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || !Roles.check(p, t.get(), TownRoles.Act.BUILD)) return false;
        Data d = Data.get(p.server);
        List<String> set = new ArrayList<>(d.get().wants.getOrDefault(t.get().id(), List.of()));
        if (slot <= 0) set.clear();
        else {
            ItemStack held = p.getMainHandItem();
            if (held.isEmpty() || held.getMaxStackSize() < PlayerTrade.CRATE) {
                Notify.chat(p, Notify.Tone.NOTE, "civ.town_trade.hold_a_good");
                return false;
            }
            String id = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
            set.remove(id);
            while (set.size() < slot - 1) set.add(id);
            if (set.size() >= slot) set.set(slot - 1, id); else set.add(id);
            while (set.size() > PlayerTrade.WANTS) set.remove(set.size() - 1);
        }
        d.edit(b -> b.wants.put(t.get().id(), List.copyOf(new LinkedHashSet<>(set))));
        Notify.chat(p, Notify.Tone.NEWS, "civ.town_trade.wants_now", t.get().name(), wantsLine(p.server, t.get().id()));
        return true;
    }

    // ---- routes ------------------------------------------------------------------------------------------------------

    public static boolean isOpen(MinecraftServer server, UUID from, UUID to) {
        return Data.get(server).get().routes.contains(Data.key(from, to));
    }

    /** A member opens a route from their town to another. */
    public static boolean open(ServerPlayer p, UUID to) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        Optional<Town> o = TownSavedData.get(server).get(to);
        if (t.isEmpty() || o.isEmpty()) return false;
        Optional<PlayerTrade.Refusal> no = PlayerTrade.openRefusal(t.get().id().equals(to), Diplomacy.met(server, t.get().id(), to),
                Diplomacy.relation(server, t.get().id(), to).stance(), isOpen(server, t.get().id(), to));
        if (no.isPresent()) {
            Notify.chat(p, Notify.Tone.NOTE, switch (no.get()) {
                case SAME_TOWN -> "civ.town_trade.same_town";
                case NOT_MET -> "civ.town_trade.not_met";
                case AT_WAR -> "civ.town_trade.at_war";
                case ALREADY_OPEN -> "civ.town_trade.already_open";
            }, o.get().name());
            return false;
        }
        Data d = Data.get(server);
        d.edit(b -> b.routes.add(Data.key(t.get().id(), to)));
        Notify.chatAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.town_trade.opened", o.get().name(),
                wantsLine(server, to), PlayerTrade.CRATE);
        Notify.chatAll(server, RivalCities.members(server, o.get()), Notify.Tone.NEWS, "civ.town_trade.opened_to_us", t.get().name());
        return true;
    }

    /** What one crate did. */
    public record Delivered(boolean wanted, int paid, int meter) {}

    /**
     * One crate of {@code item} goes from {@code from} to {@code to}: the goods into their Market (returns empty if
     * there is no room, the route is shut or today's crates are used up), wealth to both, and the meter.
     */
    public static Optional<Delivered> deliver(MinecraftServer server, Town from, Town to, String item) {
        if (!isOpen(server, from.id(), to.id()) || Diplomacy.relation(server, from.id(), to.id()).stance() == Stance.WAR) return Optional.empty();
        Data d = Data.get(server);
        long day = WorldClock.day(server);
        if (PlayerTrade.full(d.today(x -> x.routeDone, Data.key(from.id(), to.id()), day), d.today(x -> x.received, to.id().toString(), day),
                TownChests.citizens(server, to.id())).isPresent()) return Optional.empty();
        List<Container> market = TradeRoutes.marketStores(server, to);
        if (!put(market, item, PlayerTrade.CRATE)) return Optional.empty();
        d.bump(x -> x.routeDone, Data.key(from.id(), to.id()), day);
        d.bump(x -> x.received, to.id().toString(), day);
        boolean wanted = wants(server, to.id()).contains(item);
        int paid = PlayerTrade.senderPay(wanted);
        TownSavedData towns = TownSavedData.get(server);
        towns.putLedger(from.id(), towns.ledger(from.id()).receive(Resource.WEALTH, paid));
        towns.putLedger(to.id(), towns.ledger(to.id()).receive(Resource.WEALTH, PlayerTrade.RECEIVER_PAY));
        String pair = Data.key(from.id(), to.id()).compareTo(Data.key(to.id(), from.id())) < 0 ? Data.key(from.id(), to.id()) : Data.key(to.id(), from.id());
        int meter = PlayerTrade.meterGain(d.today(x -> x.meterGained, pair, day));
        if (meter > 0) {
            Relations.change(server, Side.town(from.id()), Side.town(to.id()), meter);
            for (int i = 0; i < meter; i++) d.bump(x -> x.meterGained, pair, day);
        }
        Notify.chatAll(server, RivalCities.members(server, to), Notify.Tone.NEWS, "civ.town_trade.crate_in", from.name(), PlayerTrade.CRATE, words(item));
        return Optional.of(new Delivered(wanted, paid, meter));
    }

    /** Puts {@code n} of {@code item} into the stores, only if all of it fits. */
    static boolean put(List<Container> stores, String item, int n) {
        Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(item));
        int room = 0;
        for (Container c : stores)
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (s.isEmpty()) room += it.getDefaultMaxStackSize();
                else if (s.is(it)) room += s.getMaxStackSize() - s.getCount();
            }
        if (room < n) return false;
        for (Container c : stores) {
            for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
                ItemStack s = c.getItem(i);
                if (s.is(it) && s.getCount() < s.getMaxStackSize()) {
                    int k = Math.min(n, s.getMaxStackSize() - s.getCount());
                    s.grow(k);
                    n -= k;
                }
            }
            for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
                if (!c.getItem(i).isEmpty()) continue;
                int k = Math.min(n, it.getDefaultMaxStackSize());
                c.setItem(i, new ItemStack(it, k));
                n -= k;
            }
            c.setChanged();
        }
        return true;
    }

    /** A member uses another town's Hall with a crate in hand. Returns whether it was a delivery attempt. */
    public static boolean handOver(ServerPlayer p, Town to) {
        ItemStack held = p.getMainHandItem();
        Optional<Town> from = RivalCities.townOf(p.server, p.getUUID());
        if (from.isEmpty() || held.isEmpty() || !isOpen(p.server, from.get().id(), to.id())) return false;
        if (held.getCount() < PlayerTrade.CRATE) {
            Notify.chat(p, Notify.Tone.NOTE, "civ.town_trade.crate_size", PlayerTrade.CRATE);
            return true;
        }
        String item = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
        Optional<Delivered> d = deliver(p.server, from.get(), to, item);
        if (d.isEmpty()) {
            Notify.chat(p, Notify.Tone.NOTE, "civ.town_trade.not_taken", to.name());
            return true;
        }
        held.shrink(PlayerTrade.CRATE);
        Cheer.drop(p.serverLevel(), p.blockPosition(), p, dev.primordia.core.civ.CheerRules.DELIVERY);
        Notify.chat(p, Notify.Tone.HINT, "civ.town_trade.took_crate", to.name(), d.get().paid,
                d.get().wanted() ? Notify.text("civ.town_trade.wanted") : Component.empty());
        return true;
    }

    /** At dawn, after the city routes: your Market's crews carry crates to each open town route, their wants first. */
    public static int crews(MinecraftServer server, Town from, List<Container> stores) {
        if (stores.isEmpty()) return 0;
        int made = 0;
        for (Town to : TownSavedData.get(server).all()) {
            if (to.id().equals(from.id()) || !isOpen(server, from.id(), to.id())) continue;
            for (int i = 0; i < PlayerTrade.PER_ROUTE_DAY; i++) {
                Optional<String> item = pick(stores, wants(server, to.id()));
                if (item.isEmpty() || deliver(server, from, to, item.get()).isEmpty()) break;
                take(stores, item.get(), PlayerTrade.CRATE);
                made++;
            }
        }
        return made;
    }

    static Optional<String> pick(List<Container> stores, List<String> wants) {
        Map<String, Integer> have = new HashMap<>();
        for (Container ct : stores)
            for (int i = 0; i < ct.getContainerSize(); i++) {
                ItemStack s = ct.getItem(i);
                if (!s.isEmpty() && s.getMaxStackSize() >= PlayerTrade.CRATE)
                    have.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount(), Integer::sum);
            }
        for (String w : wants) if (have.getOrDefault(w, 0) >= PlayerTrade.CRATE) return Optional.of(w);
        return Optional.empty(); // crews carry only what the other town asks for; anything else goes in person
    }

    static void take(List<Container> stores, String item, int n) {
        for (Container ct : stores)
            for (int i = 0; i < ct.getContainerSize() && n > 0; i++) {
                ItemStack s = ct.getItem(i);
                if (s.isEmpty() || !BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(item)) continue;
                int k = Math.min(n, s.getCount());
                s.shrink(k);
                n -= k;
                ct.setChanged();
            }
    }

    // ---- commands -----------------------------------------------------------------------------------------------------

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("trade").then(Commands.argument("town", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<UUID> town = Diplomacy.resolve(p.server, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "town"));
                    if (town.isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return 0; }
                    return open(p, town.get()) ? 1 : 0;
                })))
                .then(Commands.literal("want")
                        .then(Commands.literal("1").executes(c -> setWant(c.getSource().getPlayerOrException(), 1) ? 1 : 0))
                        .then(Commands.literal("2").executes(c -> setWant(c.getSource().getPlayerOrException(), 2) ? 1 : 0))
                        .then(Commands.literal("auto").executes(c -> setWant(c.getSource().getPlayerOrException(), 0) ? 1 : 0))));
    }

    // ---- saved ----------------------------------------------------------------------------------------------------------

    /** Routes, day counters and set wants ({@code primordia_town_trade}). */
    /** Open trade routes, today's counters, and what each town wants ({@code primordia_town_trade}). */
    public static final class Data extends WorldStore<Data.Book> {
        public static final String NAME = "primordia_town_trade";

        /** Changed only inside {@link #edit}. Counters are {@code key → {day, count}}, replaced, never changed in place. */
        public static final class Book {
            /** "from>to" */
            final Set<String> routes = new LinkedHashSet<>();
            final Map<String, long[]> routeDone = new HashMap<>(), received = new HashMap<>(), meterGained = new HashMap<>();
            final Map<UUID, List<String>> wants = new HashMap<>();

            Book copy() {
                Book b = new Book();
                b.routes.addAll(routes);
                b.routeDone.putAll(routeDone);
                b.received.putAll(received);
                b.meterGained.putAll(meterGained);
                b.wants.putAll(wants);
                return b;
            }
        }

        private static final Codec<Map<String, long[]>> COUNTERS = WorldCodecs.map(Codec.STRING, Codec.LONG_STREAM.comapFlatMap(st -> {
            long[] v = st.toArray();
            return v.length == 2 ? com.mojang.serialization.DataResult.success(v) : com.mojang.serialization.DataResult.error(() -> "Expected {day, count}");
        }, java.util.Arrays::stream));

        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(Codec.STRING), "Routes", List.of()).forGetter(b -> List.copyOf(b.routes)),
                WorldCodecs.field(COUNTERS, "RouteDone", Map.of()).forGetter(b -> b.routeDone),
                WorldCodecs.field(COUNTERS, "Received", Map.of()).forGetter(b -> b.received),
                WorldCodecs.field(COUNTERS, "MeterGained", Map.of()).forGetter(b -> b.meterGained),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.list(Codec.STRING)), "Wants", Map.of()).forGetter(b -> b.wants)
        ).apply(i, (routes, done, received, meter, wants) -> {
            Book b = new Book();
            b.routes.addAll(routes);
            b.routeDone.putAll(done);
            b.received.putAll(received);
            b.meterGained.putAll(meter);
            b.wants.putAll(wants);
            return b;
        }));

        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, dev.primordia.neoforge.save.SaveFormats.TOWN_TRADE, CODEC, Book::new, Data::new)
                .copyOnWrite(Book::copy);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book book) {
            super(KIND, book);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        static String key(UUID from, UUID to) {
            return from + ">" + to;
        }

        private static int today(Map<String, long[]> m, String k, long day) {
            long[] v = m.get(k);
            return v != null && v[0] == day ? (int) v[1] : 0;
        }

        int today(Function<Book, Map<String, long[]>> which, String k, long day) {
            return today(which.apply(get()), k, day);
        }

        void bump(Function<Book, Map<String, long[]>> which, String k, long day) {
            edit(b -> {
                Map<String, long[]> m = which.apply(b);
                return m.put(k, new long[] {day, today(m, k, day) + 1});
            });
        }

        public void forget(UUID town) {
            String id = town.toString();
            edit(b -> {
                b.routes.removeIf(r -> r.contains(id));
                b.routeDone.keySet().removeIf(r -> r.contains(id));
                b.received.remove(id);
                b.meterGained.keySet().removeIf(r -> r.contains(id));
                return b.wants.remove(town);
            });
        }
    }
}
