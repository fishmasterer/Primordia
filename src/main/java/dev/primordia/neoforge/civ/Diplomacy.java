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
import net.minecraft.world.level.saveddata.SavedData;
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
 * another town's Hall. War is {@code war.TownWars}. Allies already share their ally land policy through the ledger.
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

    /** The world day {@code by} named {@code target} rival, if it did. Teammates' towns are never rivals ({@link TeamTowns}). */
    public static Optional<Long> rivalSince(MinecraftServer server, UUID by, UUID target) {
        return Optional.ofNullable(Data.get(server).rivals.getOrDefault(by, Map.of()).get(target)).filter(d -> !TeamTowns.bonded(server, by, target));
    }

    /** What a leader reads who tries to turn on a town their teammate leads. */
    static final String TEAMMATES = "Your leaders share a team. Teammates' towns stay allied.";

    /** For tests: backdates a rivalry. */
    public static void forTestsRivalSince(MinecraftServer server, UUID by, UUID target, long day) {
        Data d = Data.get(server);
        d.rivals.computeIfAbsent(by, k -> new LinkedHashMap<>()).put(target, day);
        d.setDirty();
    }

    /** Peace: both rivalries are dropped and a truce starts. */
    public static void makeTruce(MinecraftServer server, UUID a, UUID b, long until) {
        Data d = Data.get(server);
        Optional.ofNullable(d.rivals.get(a)).ifPresent(m -> m.remove(b));
        Optional.ofNullable(d.rivals.get(b)).ifPresent(m -> m.remove(a));
        d.truce(a, b, until);
    }

    public static boolean inTruce(MinecraftServer server, UUID a, UUID b) {
        return Data.get(server).inTruce(a, b, WorldClock.day(server));
    }

    public static boolean denounced(MinecraftServer server, UUID by, UUID target) {
        return rivalSince(server, by, target).isPresent();
    }

    static boolean rivalsEitherWay(MinecraftServer server, UUID a, UUID b) {
        return denounced(server, a, b) || denounced(server, b, a);
    }

    static boolean anyRival(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        for (UUID o : d.rivals.getOrDefault(town, Map.of()).keySet()) if (denounced(server, town, o)) return true;
        for (UUID by : d.rivals.keySet()) if (denounced(server, by, town)) return true;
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

    // ---- an ally under attack ------------------------------------------------------------------------------------------

    /** town under attack → the world day the call for help was made. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> calls =
            dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: a call for help lasts the day, a restart ends it early

    /**
     * A town is raided or besieged: its allies are told, and until the next day each of them may ring one of their own
     * Signal Posts to arrive at its Hall ({@code travel.SignalPosts}; multiplayer audit, decision 2).
     */
    public static void callAllies(MinecraftServer server, UUID town, String key, Object... args) {
        calls.get().put(town, WorldClock.day(server));
        tellAllies(server, town, Notify.Tone.DANGER, key, args);
        for (Town a : allies(server, town)) Notify.newsAll(server, RivalCities.members(server, a), Notify.Tone.HINT, "civ.diplomacy.ally_aid",
                TownSavedData.get(server).get(town).map(Town::name).orElse("your ally"));
    }

    /** The allies of {@code town} that called for help today. */
    public static List<Town> calling(MinecraftServer server, UUID town) {
        long today = WorldClock.day(server);
        calls.get().values().removeIf(day -> day < today);
        List<Town> out = new ArrayList<>();
        for (Town a : allies(server, town)) if (calls.get().containsKey(a.id())) out.add(a);
        return out;
    }

    /** For tests: forgets every call for help. */
    public static void forTestsNoCalls() {
        calls.get().clear();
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
        Optional<String> no = TeamTowns.bonded(server, t.get().id(), target) ? Optional.of(TEAMMATES)
                : TownDiplomacy.denounceRefusal(met(server, t.get().id(), target), denounced(server, t.get().id(), target),
                relation(server, t.get().id(), target).stance(), d.inTruce(t.get().id(), target, WorldClock.day(server)));
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", no.get()); return false; }
        d.rivals.computeIfAbsent(t.get().id(), k -> new LinkedHashMap<>()).put(target, WorldClock.day(server));
        d.setDirty();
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
        if (d.rivals.getOrDefault(t.get().id(), new HashMap<>()).remove(target) == null) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.not_your_rival", o.get().name());
            return false;
        }
        d.setDirty();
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
        if (d.offers.getOrDefault(target, Set.of()).contains(me)) {
            RelationLedger.StanceResult res = Relations.setStance(server, side(me), side(target), Stance.ALLIED);
            if (res != RelationLedger.StanceResult.CHANGED) {
                Notify.chat(p, Notify.Tone.NOTE, stanceKey(res));
                return false;
            }
            d.offers.getOrDefault(target, new LinkedHashSet<>()).remove(me);
            d.offers.getOrDefault(me, new LinkedHashSet<>()).remove(target);
            d.setDirty();
            for (Town x : List.of(t.get(), o.get()))
                Notify.chatAll(server, RivalCities.members(server, x), Notify.Tone.NEWS, "civ.diplomacy.allied", t.get().name(), o.get().name());
            return true;
        }
        if (!d.offers.computeIfAbsent(me, k -> new LinkedHashSet<>()).add(target)) {
            Notify.news(p, Notify.Tone.NOTE, "civ.diplomacy.offer_waits", o.get().name());
            return false;
        }
        d.setDirty();
        Notify.chatAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.diplomacy.we_offer", o.get().name());
        for (UUID m : RivalCities.members(server, o.get())) {
            ServerPlayer x = server.getPlayerList().getPlayer(m);
            if (x == null) continue;
            Notify.chat(x, Notify.Tone.NEWS, "civ.diplomacy.they_offer", t.get().name());
            if (o.get().leader().equals(m)) x.sendSystemMessage(button("ui.accept_alliance", "/town ally " + me, "ui.accept_alliance_hover"));
        }
        return true;
    }

    /** The leader leaves an alliance, which ends a day from now ({@code war.WarPacts}). Asked again, they stay. */
    public static boolean endAlliance(ServerPlayer p, UUID target) {
        MinecraftServer server = p.server;
        Optional<Town> t = leading(p);
        Optional<Town> o = TownSavedData.get(server).get(target);
        if (t.isEmpty() || o.isEmpty()) return false;
        if (TeamTowns.bonded(server, t.get().id(), target)) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", TEAMMATES); return false; }
        if (relation(server, t.get().id(), target).stance() != Stance.ALLIED) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.not_allies", o.get().name());
            return false;
        }
        Optional<dev.primordia.neoforge.civ.war.WarPacts.Notice> given = dev.primordia.neoforge.civ.war.WarPacts.notice(server, t.get().id(), target);
        if (given.filter(n -> !n.by().equals(t.get().id())).isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.war_pact.they_leave", o.get().name());
            return false;
        }
        if (given.isPresent()) dev.primordia.neoforge.civ.war.WarPacts.forgetNotice(server, t.get().id(), target);
        else dev.primordia.neoforge.civ.war.WarPacts.giveNotice(server, t.get().id(), target);
        for (Town x : List.of(t.get(), o.get()))
            Notify.alertAll(server, RivalCities.members(server, x), given.isPresent() ? "civ.war_pact.stays" : "civ.war_pact.leaves", t.get().name(), o.get().name());
        return true;
    }

    /** The day's notice is up: the alliance ends. False while the ledger won't have it yet, or the leaders share a team. */
    public static boolean part(MinecraftServer server, UUID by, UUID other) {
        if (TeamTowns.bonded(server, by, other)) return false;
        if (Relations.setStance(server, side(by), side(other), Stance.NEUTRAL) != RelationLedger.StanceResult.CHANGED) return false;
        TownSavedData towns = TownSavedData.get(server);
        for (UUID x : List.of(by, other)) towns.get(x).ifPresent(t -> Notify.alertAll(server, RivalCities.members(server, t), "civ.diplomacy.alliance_ends",
                towns.get(by).map(Town::name).orElse("?"), towns.get(other).map(Town::name).orElse("?")));
        return true;
    }

    /** The leader opens the town's chests to its allies, or shuts them again. Doors stay open to allies either way. */
    public static boolean setAllyChests(ServerPlayer p, boolean open) {
        Optional<Town> t = leading(p);
        if (t.isEmpty()) return false;
        var land = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.get().id());
        var claims = dev.primordia.neoforge.claim.Claims.map(p.server);
        dev.primordia.neoforge.claim.Claims.setPolicy(p.server, land, claims.policy(land).alliesOpenContainers(open));
        Notify.newsAll(p.server, RivalCities.members(p.server, t.get()), Notify.Tone.NEWS, open ? "civ.diplomacy.ally_chests_on" : "civ.diplomacy.ally_chests_off", t.get().name());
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
        Optional<String> no = modeRefusal(server, id, to);
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", no.get()); return false; }
        if (to == now) {
            d.pendingMode.remove(id);
            d.setDirty();
            Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.diplomacy.mode_stays", t.get().name(), now.displayName);
            return true;
        }
        d.pendingMode.put(id, new Pending(to, TownDiplomacy.modeTakesEffect(today)));
        d.setDirty();
        Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.diplomacy.mode_soon", t.get().name(), to.displayName,
                TownDiplomacy.MODE_DELAY_DAYS);
        return true;
    }

    /** Why the town can't be set to {@code to} now, or empty. */
    static Optional<String> modeRefusal(MinecraftServer server, UUID id, TownDiplomacy.Mode to) {
        Data d = Data.get(server);
        Stance worst = Stance.NEUTRAL;
        for (Town o : TownSavedData.get(server).all())
            if (!o.id().equals(id) && relation(server, id, o.id()).stance() == Stance.WAR) worst = Stance.WAR;
        return TownDiplomacy.modeRefusal(d.mode(id, TownSavedData.get(server).onlineDays(id)), d.pending(id), to, anyRival(server, id), worst);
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

    /** Every city and town yours has met, as the "Other towns" menu ({@link TownsMenu}). */
    public static void list(ServerPlayer p) {
        TownsMenu.open(p);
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
        TownsMenu.open(p, other.id().toString());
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
                .then(Commands.literal("return").executes(c -> dev.primordia.neoforge.civ.travel.SignalPosts.goBack(c.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("allychests")
                        .then(Commands.literal("on").executes(c -> setAllyChests(c.getSource().getPlayerOrException(), true) ? 1 : 0))
                        .then(Commands.literal("off").executes(c -> setAllyChests(c.getSource().getPlayerOrException(), false) ? 1 : 0)))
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
    public static final class Data extends SavedData {
        public static final String NAME = "primordia_town_diplomacy";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        /** denouncer → town → world day denounced */
        final Map<UUID, Map<UUID, Long>> rivals = new HashMap<>();
        /** offering town → towns offered an alliance */
        final Map<UUID, Set<UUID>> offers = new HashMap<>();
        final Map<UUID, TownDiplomacy.Mode> modes = new HashMap<>();
        final Map<UUID, Pending> pendingMode = new HashMap<>();
        /** "a|b" (sorted) → world day the truce ends */
        final Map<String, Long> truces = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        TownDiplomacy.Mode mode(UUID town, long onlineDay) {
            Pending p = pendingMode.get(town);
            if (p != null && onlineDay >= p.onlineDay()) {
                modes.put(town, p.mode());
                pendingMode.remove(town);
                setDirty();
            }
            return modes.getOrDefault(town, TownDiplomacy.Mode.PEACEFUL);
        }

        Optional<TownDiplomacy.Mode> pending(UUID town) {
            return Optional.ofNullable(pendingMode.get(town)).map(Pending::mode);
        }

        static String pair(UUID a, UUID b) {
            return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
        }

        boolean inTruce(UUID a, UUID b, long day) {
            return truces.getOrDefault(pair(a, b), Long.MIN_VALUE) > day;
        }

        /** Peace (step 8): neither can denounce the other for {@link TownDiplomacy#TRUCE_DAYS}. */
        public void truce(UUID a, UUID b, long until) {
            truces.put(pair(a, b), until);
            setDirty();
        }

        /** Two towns' leaders teamed up: neither calls the other rival, and no alliance offer waits between them. */
        void settle(UUID a, UUID b) {
            boolean changed = Optional.ofNullable(rivals.get(a)).map(m -> m.remove(b) != null).orElse(false);
            changed |= Optional.ofNullable(rivals.get(b)).map(m -> m.remove(a) != null).orElse(false);
            changed |= Optional.ofNullable(offers.get(a)).map(s -> s.remove(b)).orElse(false);
            changed |= Optional.ofNullable(offers.get(b)).map(s -> s.remove(a)).orElse(false);
            if (changed) setDirty();
        }

        public void forget(UUID town) {
            rivals.remove(town);
            rivals.values().forEach(m -> m.remove(town));
            offers.remove(town);
            offers.values().forEach(s -> s.remove(town));
            modes.remove(town);
            pendingMode.remove(town);
            truces.keySet().removeIf(k -> k.contains(town.toString()));
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag r = new ListTag();
            rivals.forEach((by, m) -> m.forEach((to, day) -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("By", by);
                c.putUUID("To", to);
                c.putLong("Day", day);
                r.add(c);
            }));
            tag.put("Rivals", r);
            ListTag o = new ListTag();
            offers.forEach((by, s) -> s.forEach(to -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("By", by);
                c.putUUID("To", to);
                o.add(c);
            }));
            tag.put("Offers", o);
            ListTag m = new ListTag();
            for (UUID town : new LinkedHashSet<UUID>() {{ addAll(modes.keySet()); addAll(pendingMode.keySet()); }}) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Town", town);
                c.putString("Mode", modes.getOrDefault(town, TownDiplomacy.Mode.PEACEFUL).name());
                Pending p = pendingMode.get(town);
                if (p != null) {
                    c.putString("Pending", p.mode().name());
                    c.putLong("PendingDay", p.onlineDay());
                }
                m.add(c);
            }
            tag.put("Modes", m);
            CompoundTag t = new CompoundTag();
            truces.forEach(t::putLong);
            tag.put("Truces", t);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TOWN_DIPLOMACY);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TOWN_DIPLOMACY);
            Data d = new Data();
            for (Tag x : tag.getList("Rivals", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (c.hasUUID("By") && c.hasUUID("To")) d.rivals.computeIfAbsent(c.getUUID("By"), k -> new LinkedHashMap<>()).put(c.getUUID("To"), c.getLong("Day"));
            }
            for (Tag x : tag.getList("Offers", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (c.hasUUID("By") && c.hasUUID("To")) d.offers.computeIfAbsent(c.getUUID("By"), k -> new LinkedHashSet<>()).add(c.getUUID("To"));
            }
            for (Tag x : tag.getList("Modes", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (!c.hasUUID("Town")) continue;
                UUID town = c.getUUID("Town");
                d.modes.put(town, parse(c.getString("Mode")));
                if (c.contains("Pending")) d.pendingMode.put(town, new Pending(parse(c.getString("Pending")), c.getLong("PendingDay")));
            }
            CompoundTag t = tag.getCompound("Truces");
            for (String k : t.getAllKeys()) d.truces.put(k, t.getLong(k));
            return d;
        }

        static TownDiplomacy.Mode parse(String s) {
            try {
                return TownDiplomacy.Mode.valueOf(s);
            } catch (IllegalArgumentException e) {
                return TownDiplomacy.Mode.PEACEFUL;
            }
        }
    }
}
