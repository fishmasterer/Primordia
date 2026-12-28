package dev.primordia.neoforge.civ;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.ownership.Settlement;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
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
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Ranks inside a player town (rival-multiplayer design, step 1; rules in {@link TownRoles}). The leader names stewards
 * from the Citizens list ({@code /town citizens}, or the Hall's Citizens button); stewards and the leader build, hold
 * festivals and plant War Banners; only the leader renames the town and names stewards. A leader away 14 real days
 * may be succeeded by the longest-serving steward ({@code /town lead}), and becomes a steward on return. The leader also
 * gives out the three offices ({@link TownRoles.Office}, {@code /town office}).
 */
public final class Roles {
    private Roles() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(Roles::commands);
        Diplomacy.register();
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> seen(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> seen(e.getEntity()));
    }

    // ---- who may do what -----------------------------------------------------------------------------------------

    public static TownRoles.Rank rank(MinecraftServer server, Town t, UUID player) {
        return TownRoles.rank(player, t.leader(), Data.get(server).stewards(t.id()).keySet());
    }

    /** The rank a member acts with (a small team's citizens act as stewards). */
    public static TownRoles.Rank acting(MinecraftServer server, Town t, UUID player) {
        return TownRoles.acting(rank(server, t, player), RivalCities.members(server, t).size());
    }

    public static boolean may(MinecraftServer server, Town t, UUID player, TownRoles.Act a) {
        if (dev.primordia.neoforge.team.Teams.isGuest(server, player) && !t.leader().equals(player)) return false; // a newcomer's first online day
        if (a == TownRoles.Act.BUILD && dev.primordia.neoforge.civ.war.HeldTowns.is(server, t.id())) return false; // a town a ruler holds is not built on or changed
        return RivalCities.members(server, t).contains(player) && TownRoles.may(acting(server, t, player), actingOffices(server, t, player), a);
    }

    /** The offices the leader gave the player. */
    public static Set<TownRoles.Office> offices(MinecraftServer server, Town t, UUID player) {
        Set<TownRoles.Office> out = EnumSet.noneOf(TownRoles.Office.class);
        Data.get(server).offices(t.id()).forEach((o, who) -> { if (who.equals(player)) out.add(o); });
        return out;
    }

    /** The offices a member acts with (everyone in a small team acts with all). */
    public static Set<TownRoles.Office> actingOffices(MinecraftServer server, Town t, UUID player) {
        return TownRoles.acting(offices(server, t, player), RivalCities.members(server, t).size());
    }

    /** The player's town, if their rank there allows {@code a}. */
    public static Optional<Town> townFor(ServerPlayer p, TownRoles.Act a) {
        return RivalCities.townOf(p.server, p.getUUID()).filter(t -> may(p.server, t, p.getUUID(), a));
    }

    /** Whether the player may do {@code a} for their town; if not, one line says who can. */
    public static boolean check(ServerPlayer p, Town t, TownRoles.Act a) {
        if (may(p.server, t, p.getUUID(), a)) return true;
        if (a == TownRoles.Act.BUILD && dev.primordia.neoforge.civ.war.HeldTowns.is(p.server, t.id())) {
            dev.primordia.neoforge.civ.war.HeldTowns.refusal(p.server, t).ifPresent(m -> dev.primordia.neoforge.util.Notify.bar(p, m.copy().withStyle(ChatFormatting.RED)));
            return false;
        }
        if (dev.primordia.neoforge.team.Teams.isGuest(p.server, p.getUUID())) {
            dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.NOTE, "team.teams.guest_no");
            return false;
        }
        dev.primordia.neoforge.util.Notify.bar(p, Component.literal("Only " + t.name() + "'s " + TownRoles.who(a) + " can do that.").withStyle(ChatFormatting.RED));
        return false;
    }

    // ---- naming stewards ---------------------------------------------------------------------------------------

    /** The leader names or removes a steward. Returns whether anything changed. */
    public static boolean toggleSteward(ServerPlayer leader, UUID who) {
        MinecraftServer server = leader.server;
        Optional<Town> t = RivalCities.townOf(server, leader.getUUID());
        if (t.isEmpty() || !check(leader, t.get(), TownRoles.Act.LEAD)) return false;
        Data d = Data.get(server);
        Map<UUID, Long> stewards = d.stewards(t.get().id());
        if (stewards.containsKey(who)) {
            d.dismiss(t.get().id(), who);
            tell(server, t.get(), name(server, who) + " is a citizen again.");
            return true;
        }
        List<UUID> members = RivalCities.members(server, t.get());
        Optional<String> no = TownRoles.appointRefusal(members.contains(who), who.equals(t.get().leader()), false, stewards.size(), members.size());
        if (no.isPresent()) {
            dev.primordia.neoforge.util.Notify.bar(leader, Component.literal(no.get()).withStyle(ChatFormatting.RED));
            return false;
        }
        d.appoint(t.get().id(), who, System.currentTimeMillis());
        tell(server, t.get(), name(server, who) + " is now a steward of " + t.get().name() + ".");
        return true;
    }

    /** The leader gives a member an office, or takes it back from whoever holds it. Returns whether anything changed. */
    public static boolean toggleOffice(ServerPlayer leader, TownRoles.Office office, UUID who) {
        MinecraftServer server = leader.server;
        Optional<Town> t = RivalCities.townOf(server, leader.getUUID());
        if (t.isEmpty() || !check(leader, t.get(), TownRoles.Act.LEAD)) return false;
        Data d = Data.get(server);
        if (who.equals(d.offices(t.get().id()).get(office))) {
            d.office(t.get().id(), office, null);
            tell(server, t.get(), Notify.text("civ.offices.taken", name(server, who), office.displayName, t.get().name()).getString());
            return true;
        }
        Optional<String> no = TownRoles.officeRefusal(RivalCities.members(server, t.get()).contains(who), who.equals(t.get().leader()));
        if (no.isPresent()) {
            Notify.bar(leader, Component.literal(no.get()).withStyle(ChatFormatting.RED));
            return false;
        }
        d.office(t.get().id(), office, who);
        tell(server, t.get(), Notify.text("civ.offices.given", name(server, who), office.displayName, t.get().name(), office.does).getString());
        return true;
    }

    // ---- deeds that mark the town's name -------------------------------------------------------------------------

    private record Asked(String deed, long until) {}

    /** How long a second yes counts for the first. */
    private static final int ASK_TICKS = 200;
    private static final ServerScoped<Map<UUID, Asked>> asked = ServerScoped.of(HashMap::new); // memory-only: a deed asked about in the last ten seconds

    /** Whether the player just asked for this same deed and now means it. The first time, {@code warning} says what it costs. */
    public static boolean sure(ServerPlayer p, String deed, Component warning) {
        long now = p.server.getTickCount();
        Asked before = asked.get().remove(p.getUUID());
        if (before != null && before.deed().equals(deed) && now <= before.until()) return true;
        asked.get().put(p.getUUID(), new Asked(deed, now + ASK_TICKS));
        Notify.bar(p, warning.copy().withStyle(ChatFormatting.RED));
        return false;
    }

    /** A steward takes the seat of a leader away {@link TownRoles#ABSENT_MS}; the old leader becomes a steward. */
    public static boolean succeed(ServerPlayer p) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        if (t.isEmpty()) return false;
        Data d = Data.get(server);
        UUID old = t.get().leader();
        boolean online = server.getPlayerList().getPlayer(old) != null;
        if (online || !TownRoles.leaderAbsent(d.leaderSeen(t.get().id()), System.currentTimeMillis())) {
            p.sendSystemMessage(Component.literal(name(server, old) + " has been here within " + TownRoles.ABSENT_MS / 86_400_000L
                    + " days. The seat is theirs.").withStyle(ChatFormatting.GRAY));
            return false;
        }
        if (!TownRoles.successor(d.stewards(t.get().id())).filter(p.getUUID()::equals).isPresent()) {
            p.sendSystemMessage(Component.literal("The longest-serving steward takes the seat.").withStyle(ChatFormatting.GRAY));
            return false;
        }
        transfer(server, t.get(), p.getUUID());
        return true;
    }

    /** Moves the town's (and its tribe's and settlement's) leadership to {@code next}. Public for tests. */
    public static void transfer(MinecraftServer server, Town t, UUID next) {
        UUID old = t.leader();
        TownSavedData.get(server).put(t.withLeader(next));
        TribeSavedData tribes = TribeSavedData.get(server);
        tribes.get(t.id()).ifPresent(tr -> tribes.put(new Tribe(tr.id(), next, tr.name(), tr.totem(), tr.copy(), tr.food(), tr.members(), tr.dens(),
                tr.larders(), tr.finishedHuts(), tr.freeHatched(), tr.nextFreeHatch(), tr.starvingDays(), tr.foundedDay(), tr.joinCounter(), tr.peak())));
        OwnershipData owners = OwnershipData.get(server);
        owners.settlement(t.id()).ifPresent(s -> owners.putSettlement(new Settlement(s.id(), s.name(), s.species(), Optional.of(next),
                s.dimension(), s.x(), s.y(), s.z())));
        Data d = Data.get(server);
        d.dismiss(t.id(), next);
        d.appoint(t.id(), old, System.currentTimeMillis());
        d.offices(t.id()).forEach((o, who) -> { if (who.equals(next)) d.office(t.id(), o, null); }); // a leader needs none
        d.seen(t.id(), System.currentTimeMillis());
        tell(server, t, name(server, next) + " now leads " + t.name() + ". " + name(server, old) + " is a steward.");
    }

    static void seen(net.minecraft.world.entity.player.Player pl) {
        if (!(pl instanceof ServerPlayer p)) return;
        TownSavedData.get(p.server).ledBy(p.getUUID()).ifPresent(t -> Data.get(p.server).seen(t.id(), System.currentTimeMillis()));
    }

    // ---- the Citizens list ----------------------------------------------------------------------------------------

    /** Every member and their rank; for the leader, a button to name or remove each steward. */
    public static void citizens(ServerPlayer p) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        if (t.isEmpty()) { dev.primordia.neoforge.util.Notify.bar(p, Component.literal("Found a town first.").withStyle(ChatFormatting.RED)); return; }
        List<UUID> members = RivalCities.members(server, t.get());
        boolean leads = t.get().leader().equals(p.getUUID());
        int stewards = Data.get(server).stewards(t.get().id()).size();
        dev.primordia.neoforge.util.Notify.Readout out = dev.primordia.neoforge.util.Notify.readout("hall", Component.literal("Players of " + t.get().name() + " (" + stewards + " of " + TownRoles.stewardCap(members.size())
                + " stewards)"));
        if (members.size() <= TownRoles.SMALL_TEAM)
            out.line(Component.literal("With " + members.size() + (members.size() == 1 ? " member" : " members")
                    + ", everyone acts as a steward.").withStyle(ChatFormatting.GRAY));
        for (UUID m : members) {
            TownRoles.Rank r = rank(server, t.get(), m);
            MutableComponent line = Component.literal(name(server, m) + ": " + r.displayName + " ").withStyle(ChatFormatting.YELLOW);
            if (leads && r != TownRoles.Rank.LEADER) {
                String label = r == TownRoles.Rank.STEWARD ? "[Make citizen]" : "[Make steward]";
                line.append(Component.literal(label).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/town steward " + m))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(
                                "Stewards build, spend the stockpile, hold festivals and plant War Banners.")))));
            }
            Set<TownRoles.Office> held = offices(server, t.get(), m);
            for (TownRoles.Office o : TownRoles.Office.values()) {
                boolean has = held.contains(o);
                if (leads && r != TownRoles.Rank.LEADER) line.append(Component.literal(" ")).append(Notify.text(has ? "civ.offices.button_held" : "civ.offices.button", o.displayName)
                        .withStyle(Style.EMPTY.withColor(has ? ChatFormatting.GREEN : ChatFormatting.DARK_AQUA)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/town office " + o.id() + " " + m))
                                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Notify.text(has ? "civ.offices.hover_held" : "civ.offices.hover", o.displayName, o.does)))));
                else if (has) line.append(Component.literal(" " + o.displayName).withStyle(ChatFormatting.GREEN));
            }
            if (leads && Residents.livesIn(server, m, t.get().id()) && !dev.primordia.neoforge.team.Teams.allied(server, p.getUUID(), m)) {
                line.append(Component.literal(" [Remove from town]").withStyle(Style.EMPTY.withColor(ChatFormatting.RED)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/town remove " + m))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(
                                "They are not on your team. Removed, they lose their home here: the Hall, the Launch Pad and the town's standing.")))));
            }
            if (m.equals(p.getUUID()) && Residents.livesIn(server, m, t.get().id())) {
                line.append(Component.literal(" [Leave town]").withStyle(Style.EMPTY.withColor(ChatFormatting.RED)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/town leave"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(
                                "You give up your home here. On a team with a town, you live in its oldest town again.")))));
            }
            out.line(line);
        }
        // What each rank may do (Town Hall design, the Players page), so a greyed button never needs explaining twice.
        out.line(Component.literal("Ranks").withStyle(ChatFormatting.GOLD));
        out.line(Component.literal("Leader: everything a Steward may, and renames the town, names stewards, changes its look, and decides alliance, rivalry, war and peace.").withStyle(ChatFormatting.GRAY));
        out.line(Component.literal("Steward: everything a Citizen may, and places and raises buildings, rings the bell, spends the fund, holds festivals and plants War Banners. One for every three members.").withStyle(ChatFormatting.GRAY));
        out.line(Component.literal("Citizen: looks at every tab, pays into the fund, uses the stores and runs their own creatures.").withStyle(ChatFormatting.GRAY));
        out.line(Notify.text("civ.offices.about").withStyle(ChatFormatting.GOLD));
        for (TownRoles.Office o : TownRoles.Office.values()) out.line(Component.literal(o.displayName + ": " + o.does + ".").withStyle(ChatFormatting.GRAY));
        out.line(Notify.text("civ.offices.deeds").withStyle(ChatFormatting.GRAY));
        out.send(p);
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("citizens").executes(c -> { citizens(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("steward").then(Commands.argument("player", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<UUID> who = resolve(p.server, StringArgumentType.getString(c, "player"));
                    if (who.isEmpty()) { dev.primordia.neoforge.util.Notify.bar(p, Component.literal("No such player.").withStyle(ChatFormatting.RED)); return 0; }
                    boolean done = toggleSteward(p, who.get());
                    if (done) citizens(p);
                    return done ? 1 : 0;
                })))
                .then(officeCommand())
                .then(Commands.literal("remove").then(Commands.argument("player", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<UUID> who = resolve(p.server, StringArgumentType.getString(c, "player"));
                    if (who.isEmpty()) { dev.primordia.neoforge.util.Notify.bar(p, Component.literal("No such player.").withStyle(ChatFormatting.RED)); return 0; }
                    return Residents.remove(p, who.get()) ? 1 : 0;
                })))
                .then(Commands.literal("leave").executes(c -> Residents.leave(c.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("lead").executes(c -> succeed(c.getSource().getPlayerOrException()) ? 1 : 0)));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> officeCommand() {
        var root = Commands.literal("office");
        for (TownRoles.Office o : TownRoles.Office.values())
            root.then(Commands.literal(o.id()).then(Commands.argument("player", StringArgumentType.word()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                Optional<UUID> who = resolve(p.server, StringArgumentType.getString(c, "player"));
                if (who.isEmpty()) { Notify.bar(p, Component.literal("No such player.").withStyle(ChatFormatting.RED)); return 0; }
                boolean done = toggleOffice(p, o, who.get());
                if (done) citizens(p);
                return done ? 1 : 0;
            })));
        return root;
    }

    static Optional<UUID> resolve(MinecraftServer server, String s) {
        try {
            return Optional.of(UUID.fromString(s));
        } catch (IllegalArgumentException ignored) {}
        ServerPlayer online = server.getPlayerList().getPlayerByName(s);
        if (online != null) return Optional.of(online.getUUID());
        return server.getProfileCache() == null ? Optional.empty() : server.getProfileCache().get(s).map(GameProfile::getId);
    }

    public static String name(MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        if (p != null) return p.getGameProfile().getName();
        return server.getProfileCache() == null ? "A member" : server.getProfileCache().get(id).map(GameProfile::getName).orElse("A member");
    }

    static void tell(MinecraftServer server, Town t, String line) {
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) p.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.GOLD));
        }
    }

    // ---- saved ---------------------------------------------------------------------------------------------------

    /** Stewards (with when each was named), who holds each office, and when each town's leader was last seen ({@code primordia_town_roles}). */
    public static final class Data extends SavedData {
        public static final String NAME = "primordia_town_roles";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        private final Map<UUID, Map<UUID, Long>> stewards = new HashMap<>();
        private final Map<UUID, Long> leaderSeen = new HashMap<>();
        /** Town → who holds each office. One who has left the town keeps the name of it and none of its power ({@link #may}). */
        private final Map<UUID, Map<TownRoles.Office, UUID>> offices = new HashMap<>();
        /** Player → the town they have a saved home in ({@link Residents}). A town's leader is never listed. */
        private final Map<UUID, UUID> homes = new LinkedHashMap<>();
        /** Players who have come to Civilization at some time, kept here to be known while they are away (RivalCities.grown). */
        private final Set<UUID> grown = new java.util.HashSet<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        public Map<UUID, Long> stewards(UUID town) {
            return Map.copyOf(stewards.getOrDefault(town, Map.of()));
        }

        public Map<TownRoles.Office, UUID> offices(UUID town) {
            return Map.copyOf(offices.getOrDefault(town, Map.of()));
        }

        void office(UUID town, TownRoles.Office o, @javax.annotation.Nullable UUID who) {
            Map<TownRoles.Office, UUID> m = offices.computeIfAbsent(town, k -> new EnumMap<>(TownRoles.Office.class));
            if (who == null) m.remove(o); else m.put(o, who);
            if (m.isEmpty()) offices.remove(town);
            setDirty();
        }

        public boolean grown(UUID player) { return grown.contains(player); }

        public void grew(UUID player) {
            if (grown.add(player)) setDirty();
        }

        public Optional<UUID> home(UUID player) {
            return Optional.ofNullable(homes.get(player));
        }

        /** The players with a saved home in the town, in the order they came. */
        public List<UUID> residents(UUID town) {
            List<UUID> out = new java.util.ArrayList<>();
            homes.forEach((player, home) -> { if (home.equals(town)) out.add(player); });
            return out;
        }

        void settle(UUID player, UUID town) {
            if (town.equals(homes.get(player))) return;
            homes.remove(player); // to the end: residents are kept in the order they came
            homes.put(player, town);
            setDirty();
        }

        public void forTestsSettle(UUID player, UUID town) { settle(player, town); }

        public void forTestsUnsettle(UUID player) {
            unsettle(player);
            grown.remove(player);
        }

        void unsettle(UUID player) {
            if (homes.remove(player) != null) setDirty();
        }

        public long leaderSeen(UUID town) {
            return leaderSeen.getOrDefault(town, 0L);
        }

        void appoint(UUID town, UUID who, long now) {
            stewards.computeIfAbsent(town, k -> new LinkedHashMap<>()).putIfAbsent(who, now);
            setDirty();
        }

        void dismiss(UUID town, UUID who) {
            Map<UUID, Long> m = stewards.get(town);
            if (m != null && m.remove(who) != null) setDirty();
        }

        public void seen(UUID town, long now) {
            leaderSeen.put(town, now);
            setDirty();
        }

        public void forget(UUID town) {
            stewards.remove(town);
            leaderSeen.remove(town);
            offices.remove(town);
            homes.values().removeIf(town::equals);
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            for (Map.Entry<UUID, Map<UUID, Long>> t : stewards.entrySet())
                for (Map.Entry<UUID, Long> s : t.getValue().entrySet()) {
                    CompoundTag c = new CompoundTag();
                    c.putUUID("Town", t.getKey());
                    c.putUUID("Steward", s.getKey());
                    c.putLong("Since", s.getValue());
                    list.add(c);
                }
            tag.put("Stewards", list);
            ListTag seen = new ListTag();
            for (Map.Entry<UUID, Long> e : leaderSeen.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Town", e.getKey());
                c.putLong("At", e.getValue());
                seen.add(c);
            }
            tag.put("LeaderSeen", seen);
            ListTag residents = new ListTag();
            for (Map.Entry<UUID, UUID> e : homes.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Player", e.getKey());
                c.putUUID("Town", e.getValue());
                residents.add(c);
            }
            tag.put("Residents", residents);
            ListTag held = new ListTag();
            offices.forEach((town, m) -> m.forEach((o, who) -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("Town", town);
                c.putString("Office", o.id());
                c.putUUID("Player", who);
                held.add(c);
            }));
            tag.put("Offices", held);
            ListTag come = new ListTag();
            for (UUID id : grown) come.add(net.minecraft.nbt.NbtUtils.createUUID(id));
            tag.put("Grown", come);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TOWN_ROLES);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TOWN_ROLES);
            Data d = new Data();
            for (Tag x : tag.getList("Stewards", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (c.hasUUID("Town") && c.hasUUID("Steward"))
                    d.stewards.computeIfAbsent(c.getUUID("Town"), k -> new LinkedHashMap<>()).put(c.getUUID("Steward"), c.getLong("Since"));
            }
            for (Tag x : tag.getList("LeaderSeen", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (c.hasUUID("Town")) d.leaderSeen.put(c.getUUID("Town"), c.getLong("At"));
            }
            for (Tag x : tag.getList("Residents", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (c.hasUUID("Player") && c.hasUUID("Town")) d.homes.put(c.getUUID("Player"), c.getUUID("Town"));
            }
            for (Tag x : tag.getList("Offices", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (c.hasUUID("Town") && c.hasUUID("Player")) TownRoles.Office.byId(c.getString("Office")).ifPresent(o ->
                        d.offices.computeIfAbsent(c.getUUID("Town"), k -> new EnumMap<>(TownRoles.Office.class)).put(o, c.getUUID("Player")));
            }
            for (Tag x : tag.getList("Grown", Tag.TAG_INT_ARRAY)) d.grown.add(net.minecraft.nbt.NbtUtils.loadUUID(x));
            return d;
        }
    }
}
