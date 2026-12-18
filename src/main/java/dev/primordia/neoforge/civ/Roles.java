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
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

/**
 * Ranks inside a player town (rival-multiplayer design, step 1; rules in {@link TownRoles}). The leader names stewards
 * from the Citizens list ({@code /town citizens}, or the Hall's Citizens button); stewards and the leader build, hold
 * festivals and plant War Banners; only the leader renames the town and names stewards. A leader away 14 real days
 * may be succeeded by the longest-serving steward ({@code /town lead}), and becomes a steward on return.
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
        return RivalCities.members(server, t).contains(player) && TownRoles.may(acting(server, t, player), a);
    }

    /** The player's town, if their rank there allows {@code a}. */
    public static Optional<Town> townFor(ServerPlayer p, TownRoles.Act a) {
        return RivalCities.townOf(p.server, p.getUUID()).filter(t -> may(p.server, t, p.getUUID(), a));
    }

    /** Whether the player may do {@code a} for their town; if not, one line says who can. */
    public static boolean check(ServerPlayer p, Town t, TownRoles.Act a) {
        if (may(p.server, t, p.getUUID(), a)) return true;
        dev.primordia.neoforge.util.Notify.bar(p, Component.literal(a == TownRoles.Act.LEAD ? "Only " + t.name() + "'s leader can do that."
                : "Only " + t.name() + "'s leader or a steward can do that.").withStyle(ChatFormatting.RED));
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
        TownSavedData.get(server).put(new Town(t.id(), next, t.name(), t.hall(), t.style(), t.citizensAtFounding(), t.foundedDay(), t.level()));
        TribeSavedData tribes = TribeSavedData.get(server);
        tribes.get(t.id()).ifPresent(tr -> tribes.put(new Tribe(tr.id(), next, tr.name(), tr.totem(), tr.copy(), tr.food(), tr.members(), tr.dens(),
                tr.larders(), tr.finishedHuts(), tr.freeHatched(), tr.nextFreeHatch(), tr.starvingDays(), tr.foundedDay(), tr.joinCounter(), tr.peak())));
        OwnershipData owners = OwnershipData.get(server);
        owners.settlement(t.id()).ifPresent(s -> owners.putSettlement(new Settlement(s.id(), s.name(), s.species(), Optional.of(next),
                s.dimension(), s.x(), s.y(), s.z())));
        Data d = Data.get(server);
        d.dismiss(t.id(), next);
        d.appoint(t.id(), old, System.currentTimeMillis());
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
        dev.primordia.neoforge.util.Notify.Readout out = dev.primordia.neoforge.util.Notify.readout("hall", Component.literal("Citizens of " + t.get().name() + " (" + stewards + " of " + TownRoles.stewardCap(members.size())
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
            out.line(line);
        }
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
                .then(Commands.literal("lead").executes(c -> succeed(c.getSource().getPlayerOrException()) ? 1 : 0)));
    }

    static Optional<UUID> resolve(MinecraftServer server, String s) {
        try {
            return Optional.of(UUID.fromString(s));
        } catch (IllegalArgumentException ignored) {}
        ServerPlayer online = server.getPlayerList().getPlayerByName(s);
        if (online != null) return Optional.of(online.getUUID());
        return server.getProfileCache() == null ? Optional.empty() : server.getProfileCache().get(s).map(GameProfile::getId);
    }

    static String name(MinecraftServer server, UUID id) {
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

    /** Stewards (with when each was named) and when each town's leader was last seen ({@code primordia_town_roles}). */
    /** Each town's stewards (with when they were appointed) and when its leader was last seen ({@code primordia_town_roles}). */
    public static final class Data extends WorldStore<Data.Book> {
        public static final String NAME = "primordia_town_roles";

        /** Changed only inside {@link #edit}. */
        public static final class Book {
            final Map<UUID, Map<UUID, Long>> stewards = new HashMap<>();
            final Map<UUID, Long> leaderSeen = new HashMap<>();

            Book copy() {
                Book b = new Book();
                stewards.forEach((t, m) -> b.stewards.put(t, new LinkedHashMap<>(m)));
                b.leaderSeen.putAll(leaderSeen);
                return b;
            }
        }

        private record Steward(UUID town, UUID steward, long since) {}

        private static final Codec<Steward> STEWARD = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Town").forGetter(Steward::town),
                WorldCodecs.UUID.fieldOf("Steward").forGetter(Steward::steward),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(Steward::since)
        ).apply(i, Steward::new));

        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(STEWARD), "Stewards", List.of()).forGetter(b -> {
                    List<Steward> out = new ArrayList<>();
                    b.stewards.forEach((t, m) -> m.forEach((who, since) -> out.add(new Steward(t, who, since))));
                    return out;
                }),
                WorldCodecs.field(WorldCodecs.keyed(WorldCodecs.UUID.fieldOf("Town"), WorldCodecs.field(Codec.LONG, "At", 0L)), "LeaderSeen", Map.of())
                        .forGetter(b -> b.leaderSeen)
        ).apply(i, (stewards, seen) -> {
            Book b = new Book();
            for (Steward st : stewards) b.stewards.computeIfAbsent(st.town(), k -> new LinkedHashMap<>()).put(st.steward(), st.since());
            b.leaderSeen.putAll(seen);
            return b;
        }));

        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, dev.primordia.neoforge.save.SaveFormats.TOWN_ROLES, CODEC, Book::new, Data::new)
                .copyOnWrite(Book::copy);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book book) {
            super(KIND, book);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        public Map<UUID, Long> stewards(UUID town) {
            return Map.copyOf(get().stewards.getOrDefault(town, Map.of()));
        }

        public long leaderSeen(UUID town) {
            return get().leaderSeen.getOrDefault(town, 0L);
        }

        void appoint(UUID town, UUID who, long now) {
            editIf(b -> b.stewards.computeIfAbsent(town, k -> new LinkedHashMap<>()).putIfAbsent(who, now) == null);
        }

        void dismiss(UUID town, UUID who) {
            editIf(b -> {
                Map<UUID, Long> m = b.stewards.get(town);
                return m != null && m.remove(who) != null;
            });
        }

        public void seen(UUID town, long now) {
            edit(b -> b.leaderSeen.put(town, now));
        }

        public void forget(UUID town) {
            edit(b -> {
                b.stewards.remove(town);
                return b.leaderSeen.remove(town);
            });
        }
    }
}
