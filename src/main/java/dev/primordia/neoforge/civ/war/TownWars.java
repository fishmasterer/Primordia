package dev.primordia.neoforge.civ.war;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDiplomacy;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Contest;
import dev.primordia.neoforge.civ.rival.FreeCities;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * War between player towns (rival multiplayer design, step 8), behind the server's {@code townWar} switch, which is
 * off by default. A leader declares on a town that has stood as their rival for a full day, with one aim: Tribute, or
 * one of the defender's contested cities. Either leader offers peace and the other accepts; a war with no siege for
 * {@link TownDiplomacy#QUIET_WAR_DAYS} days ends by itself. Peace leaves the meter at the peace floor or above and
 * starts a truce. War closes trade routes between the two (TownTrade) and lets each besiege the other's held cities.
 */
public final class TownWars {
    private TownWars() {}

    /** For tests: overrides the server switch. */
    public static Boolean forTestsSwitch;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(TownWars::commands);
        PlayerSieges.register();
    }

    public static boolean switchOn() {
        return forTestsSwitch != null ? forTestsSwitch : PrimordiaConfig.get(PrimordiaConfig.TOWN_WAR);
    }

    /** One war: who declared on whom, the aim (and its city), the day it began, and the day of its last siege. */
    public record War(UUID attacker, UUID defender, TownDiplomacy.Aim aim, UUID city, long since, long lastSiege) {
        boolean involves(UUID t) {
            return attacker.equals(t) || defender.equals(t);
        }
    }

    public static Optional<War> war(MinecraftServer server, UUID a, UUID b) {
        return Optional.ofNullable(Data.get(server).get().wars.get(pair(a, b)));
    }

    public static List<War> wars(MinecraftServer server) {
        return List.copyOf(Data.get(server).get().wars.values());
    }

    // ---- declaring ---------------------------------------------------------------------------------------------

    /** Declares war for Tribute. */
    public static boolean declareTribute(ServerPlayer p, UUID target) {
        return declare(p, target, TownDiplomacy.Aim.TRIBUTE, null);
    }

    /** Declares war for one of the holder's contested cities. */
    public static boolean declareForCity(ServerPlayer p, UUID city) {
        MinecraftServer server = p.server;
        RivalCityData data = RivalCityData.get(server);
        Optional<RivalCity> c = data.get(city);
        CityStanding holding = null;
        for (CityStanding s : data.standingsOf(city)) if (s.holds()) holding = s;
        Optional<Town> holder = holding == null ? Optional.empty() : TownSavedData.get(server).get(holding.town());
        if (c.isEmpty() || holder.isEmpty() || FreeCities.is(server, city)) {
            Notify.chat(p, Notify.Tone.NOTE, "civ.town_war.city_not_held");
            return false;
        }
        if (Contest.safe(server, c.get(), holder.get(), holding.held().orElseThrow())) {
            Notify.chat(p, Notify.Tone.NOTE, "civ.town_war.city_safe", c.get().name(), holder.get().name());
            return false;
        }
        return declare(p, holder.get().id(), TownDiplomacy.Aim.CITY, city);
    }

    static boolean declare(ServerPlayer p, UUID target, TownDiplomacy.Aim aim, UUID city) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        Optional<Town> o = TownSavedData.get(server).get(target);
        if (t.isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.found_first"); return false; }
        if (o.isEmpty() || target.equals(t.get().id())) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return false; }
        if (!Roles.check(p, t.get(), TownRoles.Act.LEAD)) return false;
        UUID a = t.get().id();
        long today = WorldClock.day(server);
        boolean bothOpen = Diplomacy.mode(server, a) == TownDiplomacy.Mode.OPEN && Diplomacy.mode(server, target) == TownDiplomacy.Mode.OPEN;
        Optional<String> no = TownDiplomacy.warRefusal(switchOn(), Diplomacy.met(server, a, target), Diplomacy.relation(server, a, target).stance(),
                Diplomacy.inTruce(server, a, target), bothOpen, Diplomacy.rivalSince(server, a, target), today, t.get().level(), o.get().level());
        if (no.isPresent()) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.refused", no.get()); return false; }
        RelationLedger.StanceResult r = Relations.setStance(server, Side.town(a), Side.town(target), Stance.WAR);
        if (r != RelationLedger.StanceResult.CHANGED) { Notify.chat(p, Notify.Tone.NOTE, "civ.town_war.too_soon"); return false; }
        Data d = Data.get(server);
        d.edit(b -> {
            b.wars.put(pair(a, target), new War(a, target, aim, city, today, today));
            return b.offers.remove(pair(a, target));
        });
        String what = aim == TownDiplomacy.Aim.CITY
                ? RivalCityData.get(server).get(city).map(RivalCity::name).orElse("a city")
                : aim.description;
        List<UUID> both = new ArrayList<>(RivalCities.members(server, t.get()));
        both.addAll(RivalCities.members(server, o.get()));
        Notify.chatAll(server, both, Notify.Tone.DANGER, "civ.town_war.declared", t.get().name(), o.get().name(), what);
        Diplomacy.tellAllies(server, a, Notify.Tone.DANGER, "civ.town_war.ally_at_war", t.get().name(), o.get().name());
        Diplomacy.tellAllies(server, target, Notify.Tone.DANGER, "civ.town_war.ally_at_war", o.get().name(), t.get().name());
        return true;
    }

    // ---- peace ---------------------------------------------------------------------------------------------------

    /** A leader offers peace, or accepts the other's offer. */
    public static boolean peace(ServerPlayer p, UUID target) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        Optional<Town> o = TownSavedData.get(server).get(target);
        if (t.isEmpty() || o.isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return false; }
        if (!Roles.check(p, t.get(), TownRoles.Act.LEAD)) return false;
        if (war(server, t.get().id(), target).isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.town_war.not_at_war", o.get().name()); return false; }
        Data d = Data.get(server);
        String key = pair(t.get().id(), target);
        UUID offered = d.get().offers.get(key);
        if (offered != null && offered.equals(target)) {
            if (!end(server, t.get().id(), target)) { Notify.chat(p, Notify.Tone.NOTE, "civ.town_war.too_soon"); return false; }
            return true;
        }
        d.edit(b -> b.offers.put(key, t.get().id()));
        Notify.chatAll(server, RivalCities.members(server, o.get()), Notify.Tone.NEWS, "civ.town_war.peace_offered", t.get().name(), t.get().name());
        Notify.chatAll(server, RivalCities.members(server, t.get()), Notify.Tone.NOTE, "civ.town_war.peace_sent", o.get().name());
        return true;
    }

    /** Ends a war: the meter to the peace floor at least, neutral, a truce, and both rivalries dropped. */
    static boolean end(MinecraftServer server, UUID a, UUID b) {
        int meter = Diplomacy.relation(server, a, b).meter();
        int floor = TownDiplomacy.peaceMeter(meter);
        if (floor != meter) Relations.change(server, Side.town(a), Side.town(b), floor - meter);
        RelationLedger.StanceResult r = Relations.setStance(server, Side.town(a), Side.town(b), Stance.NEUTRAL);
        if (r != RelationLedger.StanceResult.CHANGED && r != RelationLedger.StanceResult.ALREADY) return false;
        Data d = Data.get(server);
        d.edit(x -> {
            x.wars.remove(pair(a, b));
            return x.offers.remove(pair(a, b));
        });
        Diplomacy.makeTruce(server, a, b, WorldClock.day(server) + TownDiplomacy.TRUCE_DAYS);
        TownSavedData towns = TownSavedData.get(server);
        List<UUID> both = new ArrayList<>();
        towns.get(a).ifPresent(x -> both.addAll(RivalCities.members(server, x)));
        towns.get(b).ifPresent(x -> both.addAll(RivalCities.members(server, x)));
        Notify.chatAll(server, both, Notify.Tone.NEWS, "civ.town_war.peace", towns.get(a).map(Town::name).orElse("?"),
                towns.get(b).map(Town::name).orElse("?"), TownDiplomacy.TRUCE_DAYS);
        return true;
    }

    /** A siege was fought in this war today: it isn't quiet. */
    public static void sieged(MinecraftServer server, UUID a, UUID b) {
        Data d = Data.get(server);
        War w = d.get().wars.get(pair(a, b));
        if (w == null) return;
        d.edit(x -> x.wars.put(pair(a, b), new War(w.attacker(), w.defender(), w.aim(), w.city(), w.since(), WorldClock.day(server))));
    }

    /** The day: quiet wars end by themselves, and every war ends if the server switch is off. */
    public static void newDay(MinecraftServer server) {
        long today = WorldClock.day(server);
        for (War w : wars(server))
            if (!switchOn() || TownSavedData.get(server).get(w.attacker()).isEmpty() || TownSavedData.get(server).get(w.defender()).isEmpty()
                    || TownDiplomacy.quietEnough(w.lastSiege(), today)) {
                end(server, w.attacker(), w.defender()); // inside the stance cooldown it tries again tomorrow
            }
    }

    static String pair(UUID a, UUID b) {
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    /** For tests: forgets a town's wars and offers. */
    public static void forTestsForget(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        d.edit(b -> {
            b.wars.values().removeIf(w -> w.involves(town));
            return b.offers.keySet().removeIf(k -> k.contains(town.toString()));
        });
    }

    // ---- commands -----------------------------------------------------------------------------------------------

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("war")
                        .then(Commands.literal("tribute").then(Commands.argument("town", StringArgumentType.greedyString()).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            Optional<UUID> town = Diplomacy.resolve(p.server, StringArgumentType.getString(c, "town"));
                            if (town.isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return 0; }
                            return declareTribute(p, town.get()) ? 1 : 0;
                        })))
                        .then(Commands.literal("city").then(Commands.argument("city", StringArgumentType.greedyString()).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            String name = StringArgumentType.getString(c, "city").trim();
                            Optional<RivalCity> city = RivalCityData.get(p.server).all().stream().filter(x -> x.name().equalsIgnoreCase(name)).findFirst();
                            if (city.isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.town_war.city_not_held"); return 0; }
                            return declareForCity(p, city.get().id()) ? 1 : 0;
                        }))))
                .then(Commands.literal("peace").then(Commands.argument("town", StringArgumentType.greedyString()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<UUID> town = Diplomacy.resolve(p.server, StringArgumentType.getString(c, "town"));
                    if (town.isEmpty()) { Notify.chat(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return 0; }
                    return peace(p, town.get()) ? 1 : 0;
                }))));
    }

    // ---- saved ---------------------------------------------------------------------------------------------------

    /** Every war between towns, by pair, and the open peace offers ({@code primordia_town_wars}). */
    public static final class Data extends WorldStore<Data.Book> {
        public static final String NAME = "primordia_town_wars";

        /** pair → war, and pair → the town that offered peace. Changed only inside {@link #edit}. */
        public static final class Book {
            final Map<String, War> wars = new HashMap<>();
            final Map<String, UUID> offers = new HashMap<>();

            Book copy() {
                Book b = new Book();
                b.wars.putAll(wars);
                b.offers.putAll(offers);
                return b;
            }
        }

        private static final Codec<War> WAR = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Attacker").forGetter(War::attacker),
                WorldCodecs.UUID.fieldOf("Defender").forGetter(War::defender),
                WorldCodecs.field(WorldCodecs.byNameOr(TownDiplomacy.Aim.class, TownDiplomacy.Aim.TRIBUTE), "Aim", TownDiplomacy.Aim.TRIBUTE).forGetter(War::aim),
                WorldCodecs.nullable(WorldCodecs.UUID, "City").forGetter(War::city),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(War::since),
                WorldCodecs.field(Codec.LONG, "LastSiege", 0L).forGetter(War::lastSiege)
        ).apply(i, War::new));

        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(WAR), "Wars", List.of()).forGetter(b -> List.copyOf(b.wars.values())),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, WorldCodecs.UUID), "Offers", Map.of()).forGetter(b -> b.offers)
        ).apply(i, (wars, offers) -> {
            Book b = new Book();
            for (War w : wars) b.wars.put(pair(w.attacker(), w.defender()), w);
            b.offers.putAll(offers);
            return b;
        }));

        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_WARS, CODEC, Book::new, Data::new).copyOnWrite(Book::copy);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book book) {
            super(KIND, book);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }
}
