package dev.primordia.neoforge.civ;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDiplomacy;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Diplomacy between player towns (rival-multiplayer design, step 2; rules in {@link TownDiplomacy}). Towns that have
 * met share the ledger's meter and stance. A leader can denounce another town (Rival, a warning that war may come),
 * offer an alliance (both leaders must agree, at meter 70), end one, and set the town Peaceful or Open (after
 * {@link TownDiplomacy#MODE_DELAY_DAYS} online days). The list is {@code /town towns}, the Hall's Towns button, or
 * another town's Hall. War itself is not here yet. Allies already share their ally land policy through the ledger.
 */
public final class Diplomacy {
    private Diplomacy() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(Diplomacy::commands);
        TownTrade.register();
        dev.primordia.neoforge.civ.war.TownWars.register();
    }

    static Side side(UUID town) {
        return Side.town(town);
    }

    public static Relation relation(MinecraftServer server, UUID a, UUID b) {
        return Relations.get(server, side(a), side(b));
    }

    public static boolean met(MinecraftServer server, UUID a, UUID b) {
        RivalCityData d = RivalCityData.get(server);
        return d.metTowns(a).contains(b) || d.metTowns(b).contains(a);
    }

    /** Both towns know each other from now on (the Atlas and the ledger). */
    public static void meet(MinecraftServer server, UUID a, UUID b) {
        if (a.equals(b)) return;
        RivalCityData d = RivalCityData.get(server);
        d.meetTown(a, b);
        d.meetTown(b, a);
        Relations.meet(server, side(a), side(b));
    }

    /** Moves the meter between two towns (they meet if they hadn't). */
    public static void change(MinecraftServer server, UUID a, UUID b, int delta) {
        if (a.equals(b)) return;
        meet(server, a, b);
        Relations.change(server, side(a), side(b), delta);
    }

    public static TownDiplomacy.Mode mode(MinecraftServer server, UUID town) {
        return Data.get(server).mode(town, TownSavedData.get(server).onlineDays(town));
    }

    /** The world day {@code by} named {@code target} rival, if it did. */
    public static Optional<Long> rivalSince(MinecraftServer server, UUID by, UUID target) {
        return Optional.ofNullable(Data.get(server).get().rivals.getOrDefault(by, Map.of()).get(target));
    }

    /** For tests: backdates a rivalry. */
    public static void forTestsRivalSince(MinecraftServer server, UUID by, UUID target, long day) {
        Data d = Data.get(server);
        d.edit(x -> x.rivals.computeIfAbsent(by, k -> new LinkedHashMap<>()).put(target, day));
    }

    /** Peace: both rivalries are dropped and a truce starts. */
    public static void makeTruce(MinecraftServer server, UUID a, UUID b, long until) {
        Data d = Data.get(server);
        d.edit(x -> {
            Optional.ofNullable(x.rivals.get(a)).ifPresent(m -> m.remove(b));
            Optional.ofNullable(x.rivals.get(b)).ifPresent(m -> m.remove(a));
            return x.truces.put(Data.pair(a, b), until);
        });
    }

    public static boolean inTruce(MinecraftServer server, UUID a, UUID b) {
        return Data.get(server).inTruce(a, b, WorldClock.day(server));
    }

    public static boolean denounced(MinecraftServer server, UUID by, UUID target) {
        return Data.get(server).get().rivals.getOrDefault(by, Map.of()).containsKey(target);
    }

    static boolean rivalsEitherWay(MinecraftServer server, UUID a, UUID b) {
        return denounced(server, a, b) || denounced(server, b, a);
    }

    static boolean anyRival(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        if (!d.get().rivals.getOrDefault(town, Map.of()).isEmpty()) return true;
        for (Map<UUID, Long> m : d.get().rivals.values()) if (m.containsKey(town)) return true;
        return false;
    }

    /** Towns allied with {@code town}. */
    public static List<Town> allies(MinecraftServer server, UUID town) {
        List<Town> out = new ArrayList<>();
        for (Town o : TownSavedData.get(server).all())
            if (!o.id().equals(town) && relation(server, town, o.id()).stance() == Stance.ALLIED) out.add(o);
        return out;
    }

    /** Tells every ally of {@code town}'s online members. */
    public static void tellAllies(MinecraftServer server, UUID town, Notify.Tone tone, String key, Object... args) {
        for (Town a : allies(server, town)) Notify.chatAll(server, RivalCities.members(server, a), tone, key, args);
    }

    // ---- acts -------------------------------------------------------------------------------------------------------

    static Optional<Town> leading(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.found_first"); return Optional.empty(); }
        return Roles.check(p, t.get(), TownRoles.Act.LEAD) ? t : Optional.empty();
    }

    public static boolean denounce(ServerPlayer p, UUID target) {
        MinecraftServer server = p.server;
        Optional<Town> t = leading(p);
        Optional<Town> o = TownSavedData.get(server).get(target);
        if (t.isEmpty() || o.isEmpty()) return false;
        Data d = Data.get(server);
        Optional<String> no = TownDiplomacy.denounceRefusal(met(server, t.get().id(), target), denounced(server, t.get().id(), target),
                relation(server, t.get().id(), target).stance(), d.inTruce(t.get().id(), target, WorldClock.day(server)));
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", no.get()); return false; }
        d.edit(x -> x.rivals.computeIfAbsent(t.get().id(), k -> new LinkedHashMap<>()).put(target, WorldClock.day(server)));
        Notify.alertAll(server, RivalCities.members(server, t.get()), "civ.diplomacy.we_denounce", t.get().name(), o.get().name());
        Notify.alertAll(server, RivalCities.members(server, o.get()), "civ.diplomacy.they_denounce", t.get().name());
        return true;
    }

    public static boolean withdraw(ServerPlayer p, UUID target) {
        MinecraftServer server = p.server;
        Optional<Town> t = leading(p);
        Optional<Town> o = TownSavedData.get(server).get(target);
        if (t.isEmpty() || o.isEmpty()) return false;
        Data d = Data.get(server);
        if (!d.editIf(x -> x.rivals.getOrDefault(t.get().id(), new HashMap<>()).remove(target) != null)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.not_your_rival", o.get().name());
            return false;
        }
        Notify.chatAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.diplomacy.we_withdraw", t.get().name(), o.get().name());
        Notify.chatAll(server, RivalCities.members(server, o.get()), Notify.Tone.NEWS, "civ.diplomacy.they_withdraw", t.get().name());
        return true;
    }

    /** Offers an alliance, or accepts one the other leader offered. */
    public static boolean ally(ServerPlayer p, UUID target) {
        MinecraftServer server = p.server;
        Optional<Town> t = leading(p);
        Optional<Town> o = TownSavedData.get(server).get(target);
        if (t.isEmpty() || o.isEmpty() || target.equals(t.get().id())) return false;
        UUID me = t.get().id();
        Relation r = relation(server, me, target);
        Optional<String> no = TownDiplomacy.allianceRefusal(met(server, me, target), r.stance(), r.meter(), rivalsEitherWay(server, me, target));
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", no.get()); return false; }
        Data d = Data.get(server);
        if (d.get().offers.getOrDefault(target, Set.of()).contains(me)) {
            RelationLedger.StanceResult res = Relations.setStance(server, side(me), side(target), Stance.ALLIED);
            if (res != RelationLedger.StanceResult.CHANGED) {
                Notify.chat(p, Notify.Tone.NOTE, stanceKey(res));
                return false;
            }
            d.edit(x -> {
                x.offers.getOrDefault(target, new LinkedHashSet<>()).remove(me);
                return x.offers.getOrDefault(me, new LinkedHashSet<>()).remove(target);
            });
            for (Town x : List.of(t.get(), o.get()))
                Notify.chatAll(server, RivalCities.members(server, x), Notify.Tone.NEWS, "civ.diplomacy.allied", t.get().name(), o.get().name());
            return true;
        }
        if (!d.editIf(x -> x.offers.computeIfAbsent(me, k -> new LinkedHashSet<>()).add(target))) {
            Notify.news(p, Notify.Tone.NOTE, "civ.diplomacy.offer_waits", o.get().name());
            return false;
        }
        Notify.chatAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.diplomacy.we_offer", o.get().name());
        for (UUID m : RivalCities.members(server, o.get())) {
            ServerPlayer x = server.getPlayerList().getPlayer(m);
            if (x == null) continue;
            Notify.chat(x, Notify.Tone.NEWS, "civ.diplomacy.they_offer", t.get().name());
            if (o.get().leader().equals(m)) x.sendSystemMessage(button("ui.accept_alliance", "/town ally " + me, "ui.accept_alliance_hover"));
        }
        return true;
    }

    public static boolean endAlliance(ServerPlayer p, UUID target) {
        MinecraftServer server = p.server;
        Optional<Town> t = leading(p);
        Optional<Town> o = TownSavedData.get(server).get(target);
        if (t.isEmpty() || o.isEmpty()) return false;
        if (relation(server, t.get().id(), target).stance() != Stance.ALLIED) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.not_allies", o.get().name());
            return false;
        }
        RelationLedger.StanceResult res = Relations.setStance(server, side(t.get().id()), side(target), Stance.NEUTRAL);
        if (res != RelationLedger.StanceResult.CHANGED) {
            Notify.chat(p, Notify.Tone.NOTE, stanceKey(res));
            return false;
        }
        for (Town x : List.of(t.get(), o.get()))
            Notify.alertAll(server, RivalCities.members(server, x), "civ.diplomacy.alliance_ends", t.get().name(), o.get().name());
        return true;
    }

    /** The leader sets the town Peaceful or Open; it takes {@link TownDiplomacy#MODE_DELAY_DAYS} online days. */
    public static boolean setMode(ServerPlayer p, TownDiplomacy.Mode to) {
        MinecraftServer server = p.server;
        Optional<Town> t = leading(p);
        if (t.isEmpty()) return false;
        UUID id = t.get().id();
        Data d = Data.get(server);
        long today = TownSavedData.get(server).onlineDays(id);
        TownDiplomacy.Mode now = d.mode(id, today);
        Optional<TownDiplomacy.Mode> pending = d.pending(id);
        Stance worst = Stance.NEUTRAL;
        for (Town o : TownSavedData.get(server).all())
            if (!o.id().equals(id) && relation(server, id, o.id()).stance() == Stance.WAR) worst = Stance.WAR;
        Optional<String> no = TownDiplomacy.modeRefusal(now, pending, to, anyRival(server, id), worst);
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", no.get()); return false; }
        if (to == now) {
            d.edit(x -> x.pendingMode.remove(id));
            Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.diplomacy.mode_stays", t.get().name(), now.displayName);
            return true;
        }
        d.edit(x -> x.pendingMode.put(id, new Pending(to, TownDiplomacy.modeTakesEffect(today))));
        Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.diplomacy.mode_soon", t.get().name(), to.displayName,
                TownDiplomacy.MODE_DELAY_DAYS);
        return true;
    }

    static String stanceKey(RelationLedger.StanceResult r) {
        return switch (r) {
            case TOO_SOON -> "civ.diplomacy.stance_too_soon";
            case NOT_FRIENDLY_ENOUGH -> "civ.diplomacy.stance_not_friendly_enough";
            case STILL_HOSTILE -> "civ.diplomacy.stance_still_hostile";
            case SAME_SIDE -> "civ.diplomacy.stance_same_side";
            default -> "civ.diplomacy.stance_already";
        };
    }

    // ---- the list ------------------------------------------------------------------------------------------------

    /** Every town yours has met: its level, how you stand, the meter, and (for the leader) what can be done. */
    public static void list(ServerPlayer p) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        if (t.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.found_first"); return; }
        UUID me = t.get().id();
        Data d = Data.get(server);
        TownDiplomacy.Mode mode = mode(server, me);
        Notify.Readout out = Notify.readout("hall", Notify.text("civ.diplomacy.list_head", t.get().name(), mode.displayName));
        d.pending(me).ifPresent(m -> out.line(Notify.Tone.NOTE, "civ.diplomacy.mode_pending", m.displayName));
        boolean leads = t.get().leader().equals(p.getUUID());
        if (leads) {
            TownDiplomacy.Mode other = mode == TownDiplomacy.Mode.PEACEFUL ? TownDiplomacy.Mode.OPEN : TownDiplomacy.Mode.PEACEFUL;
            out.line(button("ui.set_mode." + other.name().toLowerCase(), "/town mode " + other.name().toLowerCase(),
                    "ui.set_mode_hover." + other.name().toLowerCase()));
        }
        Set<UUID> met = new LinkedHashSet<>(RivalCityData.get(server).metTowns(me));
        for (Town o : TownSavedData.get(server).all()) if (met(server, me, o.id())) met.add(o.id());
        met.remove(me);
        for (UUID id : met) TownSavedData.get(server).get(id).ifPresent(o -> out.line(row(server, t.get(), o, leads)));
        // The rival cities met (0.24.6 playtest: "it says this even though I've visited at least 4 towns"): in single
        // player they are the only other towns there are, and the list said none had been met.
        int cities = cities(p, t.get(), out);
        if (met.isEmpty()) out.line(Notify.Tone.NOTE, cities > 0 ? "civ.diplomacy.no_team_towns" : "civ.diplomacy.none_met");
        out.send(p);
    }

    /** One line for each rival city your town has met: size, trait, how you stand, and whether it is yours. */
    static int cities(ServerPlayer p, Town t, Notify.Readout out) {
        MinecraftServer server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        int n = 0;
        for (UUID id : data.atlas(t.id())) {
            var oc = data.get(id);
            if (oc.isEmpty()) continue;
            var c = oc.get();
            var s = data.standing(id, t.id(), online);
            if (!s.met()) continue;
            if (n++ == 0) out.line(Component.empty()).line(Notify.Tone.PLAIN, "civ.diplomacy.cities_head");
            String held = s.held().map(h -> h.kind().displayName).orElse(null);
            boolean route = dev.primordia.neoforge.civ.rival.TradeRoutes.isOpen(server, id, t.id());
            out.line(Notify.Tone.PLAIN, held != null ? "civ.diplomacy.city_row_held" : "civ.diplomacy.city_row",
                    c.name(), c.size().displayName.toLowerCase(), c.trait().displayName,
                    RivalCities.relation(server, c, t), held != null ? held : route ? "trade route open" : "no route");
        }
        if (n > 0) out.line(Notify.Tone.NOTE, "civ.diplomacy.cities_atlas");
        return n;
    }

    /** Another town's Hall: you meet it, and see where you stand. */
    public static void visit(ServerPlayer p, Town other) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || t.get().id().equals(other.id())) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.towns.this_town_hall_belongs");
            return;
        }
        meet(p.server, t.get().id(), other.id());
        if (TownTrade.handOver(p, other)) return; // a crate in hand on an open route: a delivery
        Notify.readout("hall", Component.literal(other.name())).line(row(p.server, t.get(), other, t.get().leader().equals(p.getUUID()))).send(p);
    }

    static MutableComponent row(MinecraftServer server, Town me, Town o, boolean leads) {
        Relation r = relation(server, me.id(), o.id());
        String label = TownDiplomacy.label(r.stance(), denounced(server, me.id(), o.id()), denounced(server, o.id(), me.id()));
        MutableComponent line = Notify.text(Notify.Tone.HINT, "civ.diplomacy.row", o.name(), o.level(), label, r.meter(), mode(server, o.id()).displayName);
        String id = o.id().toString();
        line.append(" ").append(Notify.text(Notify.Tone.NOTE, "civ.town_trade.their_wants", TownTrade.wantsLine(server, o.id())));
        if (r.stance() != Stance.WAR && !TownTrade.isOpen(server, me.id(), o.id()))
            line.append(" ").append(button("ui.open_trade", "/town trade " + id, "ui.open_trade_hover"));
        if (!leads) return line;
        if (r.stance() == Stance.ALLIED) line.append(" ").append(button("ui.end_alliance", "/town unally " + id, "ui.end_alliance_hover"));
        else {
            boolean offered = Data.get(server).get().offers.getOrDefault(o.id(), Set.of()).contains(me.id());
            line.append(" ").append(button(offered ? "ui.accept_alliance" : "ui.offer_alliance", "/town ally " + id, "ui.offer_alliance_hover"));
            if (r.stance() != Stance.WAR)
                line.append(" ").append(denounced(server, me.id(), o.id()) ? button("ui.withdraw", "/town withdraw " + id, "ui.withdraw_hover")
                        : button("ui.denounce", "/town denounce " + id, "ui.denounce_hover"));
        }
        return line;
    }

    static MutableComponent button(String key, String command, String hoverKey) {
        return Notify.text(key).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Notify.text(hoverKey))));
    }

    // ---- commands ---------------------------------------------------------------------------------------------------

    interface Act { boolean run(ServerPlayer p, UUID town); }

    static void commands(RegisterCommandsEvent e) {
        var root = Commands.literal("town")
                .then(Commands.literal("towns").executes(c -> { list(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("mode")
                        .then(Commands.literal("peaceful").executes(c -> setMode(c.getSource().getPlayerOrException(), TownDiplomacy.Mode.PEACEFUL) ? 1 : 0))
                        .then(Commands.literal("open").executes(c -> setMode(c.getSource().getPlayerOrException(), TownDiplomacy.Mode.OPEN) ? 1 : 0)));
        Map<String, Act> acts = Map.of("denounce", Diplomacy::denounce, "withdraw", Diplomacy::withdraw, "ally", Diplomacy::ally,
                "unally", Diplomacy::endAlliance);
        for (Map.Entry<String, Act> a : acts.entrySet())
            root.then(Commands.literal(a.getKey()).then(Commands.argument("town", StringArgumentType.greedyString()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                Optional<UUID> town = resolve(p.server, StringArgumentType.getString(c, "town"));
                if (town.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return 0; }
                boolean done = a.getValue().run(p, town.get());
                if (done) list(p);
                return done ? 1 : 0;
            })));
        e.getDispatcher().register(root);
    }

    public static Optional<UUID> resolve(MinecraftServer server, String s) {
        try {
            UUID id = UUID.fromString(s.trim());
            if (TownSavedData.get(server).get(id).isPresent()) return Optional.of(id);
        } catch (IllegalArgumentException ignored) {}
        for (Town t : TownSavedData.get(server).all()) if (t.name().equalsIgnoreCase(s.trim())) return Optional.of(t.id());
        return Optional.empty();
    }

    // ---- saved ---------------------------------------------------------------------------------------------------------

    record Pending(TownDiplomacy.Mode mode, long onlineDay) {}

    /** Denunciations, alliance offers, Peaceful or Open, and truces ({@code primordia_town_diplomacy}). */
    /** Rivalries, alliance offers, town modes and truces between towns ({@code primordia_town_diplomacy}). */
    public static final class Data extends WorldStore<Data.Book> {
        public static final String NAME = "primordia_town_diplomacy";

        /** Changed only inside {@link #edit}. */
        public static final class Book {
            /** denouncer → town → world day denounced */
            final Map<UUID, Map<UUID, Long>> rivals = new HashMap<>();
            /** offering town → towns offered an alliance */
            final Map<UUID, Set<UUID>> offers = new HashMap<>();
            final Map<UUID, TownDiplomacy.Mode> modes = new HashMap<>();
            final Map<UUID, Pending> pendingMode = new HashMap<>();
            /** "a|b" (sorted) → world day the truce ends */
            final Map<String, Long> truces = new HashMap<>();

            Book copy() {
                Book b = new Book();
                rivals.forEach((k, v) -> b.rivals.put(k, new LinkedHashMap<>(v)));
                offers.forEach((k, v) -> b.offers.put(k, new LinkedHashSet<>(v)));
                b.modes.putAll(modes);
                b.pendingMode.putAll(pendingMode);
                b.truces.putAll(truces);
                return b;
            }
        }

        private record Rivalry(UUID by, UUID to, long day) {}

        private record Offer(UUID by, UUID to) {}

        private record ModeEntry(UUID town, TownDiplomacy.Mode mode, Optional<TownDiplomacy.Mode> pending, Optional<Long> pendingDay) {}

        private static final Codec<TownDiplomacy.Mode> MODE = WorldCodecs.byNameOr(TownDiplomacy.Mode.class, TownDiplomacy.Mode.PEACEFUL);

        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(RecordCodecBuilder.<Rivalry>create(c -> c.group(
                        WorldCodecs.UUID.fieldOf("By").forGetter(Rivalry::by),
                        WorldCodecs.UUID.fieldOf("To").forGetter(Rivalry::to),
                        WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(Rivalry::day)
                ).apply(c, Rivalry::new))), "Rivals", List.of()).forGetter(b -> {
                    List<Rivalry> out = new ArrayList<>();
                    b.rivals.forEach((by, m) -> m.forEach((to, day) -> out.add(new Rivalry(by, to, day))));
                    return out;
                }),
                WorldCodecs.field(WorldCodecs.list(RecordCodecBuilder.<Offer>create(c -> c.group(
                        WorldCodecs.UUID.fieldOf("By").forGetter(Offer::by),
                        WorldCodecs.UUID.fieldOf("To").forGetter(Offer::to)
                ).apply(c, Offer::new))), "Offers", List.of()).forGetter(b -> {
                    List<Offer> out = new ArrayList<>();
                    b.offers.forEach((by, set) -> set.forEach(to -> out.add(new Offer(by, to))));
                    return out;
                }),
                WorldCodecs.field(WorldCodecs.list(RecordCodecBuilder.<ModeEntry>create(c -> c.group(
                        WorldCodecs.UUID.fieldOf("Town").forGetter(ModeEntry::town),
                        WorldCodecs.field(MODE, "Mode", TownDiplomacy.Mode.PEACEFUL).forGetter(ModeEntry::mode),
                        WorldCodecs.optional(MODE, "Pending").forGetter(ModeEntry::pending),
                        WorldCodecs.optional(Codec.LONG, "PendingDay").forGetter(ModeEntry::pendingDay)
                ).apply(c, ModeEntry::new))), "Modes", List.of()).forGetter(b -> {
                    Set<UUID> towns = new LinkedHashSet<>(b.modes.keySet());
                    towns.addAll(b.pendingMode.keySet());
                    List<ModeEntry> out = new ArrayList<>();
                    for (UUID town : towns) {
                        Pending p = b.pendingMode.get(town);
                        out.add(new ModeEntry(town, b.modes.getOrDefault(town, TownDiplomacy.Mode.PEACEFUL),
                                p == null ? Optional.empty() : Optional.of(p.mode()), p == null ? Optional.empty() : Optional.of(p.onlineDay())));
                    }
                    return out;
                }),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.LONG), "Truces", Map.of()).forGetter(b -> b.truces)
        ).apply(i, (rivals, offers, modes, truces) -> {
            Book b = new Book();
            for (Rivalry r : rivals) b.rivals.computeIfAbsent(r.by(), k -> new LinkedHashMap<>()).put(r.to(), r.day());
            for (Offer o : offers) b.offers.computeIfAbsent(o.by(), k -> new LinkedHashSet<>()).add(o.to());
            for (ModeEntry m : modes) {
                b.modes.put(m.town(), m.mode());
                m.pending().ifPresent(p -> b.pendingMode.put(m.town(), new Pending(p, m.pendingDay().orElse(0L))));
            }
            b.truces.putAll(truces);
            return b;
        }));

        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, dev.primordia.neoforge.save.SaveFormats.TOWN_DIPLOMACY, CODEC,
                Book::new, Data::new).copyOnWrite(Book::copy);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book book) {
            super(KIND, book);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        TownDiplomacy.Mode mode(UUID town, long onlineDay) {
            Pending p = get().pendingMode.get(town);
            if (p != null && onlineDay >= p.onlineDay()) {
                edit(b -> {
                    b.modes.put(town, p.mode());
                    return b.pendingMode.remove(town);
                });
            }
            return get().modes.getOrDefault(town, TownDiplomacy.Mode.PEACEFUL);
        }

        Optional<TownDiplomacy.Mode> pending(UUID town) {
            return Optional.ofNullable(get().pendingMode.get(town)).map(Pending::mode);
        }

        static String pair(UUID a, UUID b) {
            return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
        }

        boolean inTruce(UUID a, UUID b, long day) {
            return get().truces.getOrDefault(pair(a, b), Long.MIN_VALUE) > day;
        }

        /** Peace (step 8): neither can denounce the other for {@link TownDiplomacy#TRUCE_DAYS}. */
        public void truce(UUID a, UUID b, long until) {
            edit(x -> x.truces.put(pair(a, b), until));
        }

        public void forget(UUID town) {
            edit(b -> {
                b.rivals.remove(town);
                b.rivals.values().forEach(m -> m.remove(town));
                b.offers.remove(town);
                b.offers.values().forEach(s -> s.remove(town));
                b.modes.remove(town);
                b.pendingMode.remove(town);
                return b.truces.keySet().removeIf(k -> k.contains(town.toString()));
            });
        }
    }
}
