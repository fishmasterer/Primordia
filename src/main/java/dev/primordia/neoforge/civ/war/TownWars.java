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
import dev.primordia.neoforge.civ.rival.ConquestTowns;
import dev.primordia.neoforge.civ.rival.Contest;
import dev.primordia.neoforge.civ.rival.FreeCities;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import javax.annotation.Nullable;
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
 * off by default. A leader declares on a town that has stood as their rival for a full day, with one aim: Tribute (a
 * siege of the Hall's square, {@link PlayerSieges}), or one of the defender's won cities that isn't a home city (a War
 * Banner at that city, {@link Sieges}). Sieges start the day after the declaration, and one siege settles the war.
 * Either leader offers peace and the other accepts; a war with no siege for {@link TownDiplomacy#QUIET_WAR_DAYS} days
 * ends by itself and costs its attacker the price of a beaten siege. Peace leaves the meter at the peace floor or above
 * and starts a truce. War closes trade routes between the two (TownTrade). With the switch off no war has any effect:
 * ask {@link #between}, never the ledger's stance. See docs/player-wars.md.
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
        return forTestsSwitch != null ? forTestsSwitch : PrimordiaConfig.townWar();
    }

    /** One war: who declared on whom, the aim (and its city), the day it began, and the day of its last siege. */
    public record War(UUID attacker, UUID defender, TownDiplomacy.Aim aim, UUID city, long since, long lastSiege) {
        boolean involves(UUID t) {
            return attacker.equals(t) || defender.equals(t);
        }
    }

    public static Optional<War> war(MinecraftServer server, UUID a, UUID b) {
        return Optional.ofNullable(Data.get(server).wars.get(pair(a, b)));
    }

    /** The war two towns are fighting now: none with the switch off, whatever is on record. */
    public static Optional<War> between(MinecraftServer server, UUID a, UUID b) {
        return switchOn() ? war(server, a, b) : Optional.empty();
    }

    /** The war {@code town} declared on this city's holder to take it, if one is on. */
    public static Optional<War> cityWar(MinecraftServer server, UUID city, UUID town) {
        return RivalCities.holder(server, city).flatMap(h -> between(server, town, h))
                .filter(w -> w.aim() == TownDiplomacy.Aim.CITY && city.equals(w.city()) && w.attacker().equals(town));
    }

    public static List<War> wars(MinecraftServer server) {
        return List.copyOf(Data.get(server).wars.values());
    }

    // ---- declaring ---------------------------------------------------------------------------------------------

    /** Declares war for Tribute. */
    public static boolean declareTribute(ServerPlayer p, UUID target) {
        return declare(p, target, TownDiplomacy.Aim.TRIBUTE, null);
    }

    /** Declares war for one of the holder's contested cities. */
    public static boolean declareForCity(ServerPlayer p, UUID city) {
        MinecraftServer server = p.server;
        Optional<RivalCity> c = RivalCityData.get(server).get(city);
        Optional<Town> holder = RivalCities.holder(server, city).flatMap(TownSavedData.get(server)::get);
        if (c.isEmpty() || holder.isEmpty() || FreeCities.is(server, city)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.town_war.city_not_held");
            return false;
        }
        if (home(server, c.get(), holder.get())) {
            Notify.news(p, Notify.Tone.NOTE, "civ.town_war.city_safe", c.get().name(), holder.get().name());
            return false;
        }
        return declare(p, holder.get().id(), TownDiplomacy.Aim.CITY, city);
    }

    /** Whether this is one of its holder's home cities, which no war can take. */
    public static boolean home(MinecraftServer server, RivalCity c, Town holder) {
        return RivalCityData.get(server).existing(c.id(), holder.id()).flatMap(CityStanding::held)
                .map(h -> Contest.safe(server, c, holder, h)).orElse(false);
    }

    /**
     * Whether a Launch Pad keeps two towns out of a war: one of them has one and the other has none. Not in a war for a place of the
     * conquest between two towns in it: a holder with a pad would be safe there from every town without one, and nobody could win.
     */
    private static boolean padsApart(MinecraftServer server, UUID a, UUID b, @Nullable UUID city) {
        return Voyage.hasPad(server, a) != Voyage.hasPad(server, b) && !forConquest(server, a, b, city);
    }

    private static boolean forConquest(MinecraftServer server, UUID a, UUID b, @Nullable UUID city) {
        return city != null && RivalCityData.get(server).conquest(city) && ConquestTowns.in(server, a) && ConquestTowns.in(server, b);
    }

    /** Why this town can't declare war on the other now, for this city or, with none, for tribute; or empty. */
    public static Optional<String> refusal(MinecraftServer server, Town t, Town o, @Nullable UUID city) {
        boolean bothOpen = Diplomacy.mode(server, t.id()) == TownDiplomacy.Mode.OPEN && Diplomacy.mode(server, o.id()) == TownDiplomacy.Mode.OPEN;
        if (dev.primordia.neoforge.civ.TeamTowns.bonded(server, t.id(), o.id())) return Optional.of("Your leaders share a team. Teammates' towns can't go to war.");
        if (padsApart(server, t.id(), o.id(), city))
            return Optional.of((Voyage.hasPad(server, t.id()) ? t : o).name() + " has a Launch Pad and the other town has none. Towns at war must both have one, or neither.");
        return TownDiplomacy.warRefusal(switchOn(), Diplomacy.met(server, t.id(), o.id()), Diplomacy.relation(server, t.id(), o.id()).stance(),
                        Diplomacy.inTruce(server, t.id(), o.id()), bothOpen, Diplomacy.rivalSince(server, t.id(), o.id()), WorldClock.day(server), t.level(), o.level())
                .or(() -> PlayerSieges.safe(server, t.id(), o.id()));
    }

    static boolean declare(ServerPlayer p, UUID target, TownDiplomacy.Aim aim, UUID city) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        Optional<Town> o = TownSavedData.get(server).get(target);
        if (t.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.found_first"); return false; }
        if (o.isEmpty() || target.equals(t.get().id())) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return false; }
        if (!Roles.check(p, t.get(), TownRoles.Act.LEAD)) return false;
        UUID a = t.get().id();
        long today = WorldClock.day(server);
        Optional<String> no = refusal(server, t.get(), o.get(), city);
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", no.get()); return false; }
        Optional<net.minecraft.network.chat.Component> kept = aim == TownDiplomacy.Aim.CITY ? ConquestTowns.refusal(server, a, city) : Optional.empty();
        if (kept.isPresent()) { Notify.bar(p, kept.get()); return false; }
        RelationLedger.StanceResult r = Relations.setStance(server, Side.town(a), Side.town(target), Stance.WAR);
        if (r != RelationLedger.StanceResult.CHANGED) { Notify.bar(p, Notify.Tone.NOTE, "civ.town_war.too_soon"); return false; }
        Data d = Data.get(server);
        d.wars.put(pair(a, target), new War(a, target, aim, city, today, today));
        d.offers.remove(pair(a, target));
        d.setDirty();
        String what = aim == TownDiplomacy.Aim.CITY
                ? RivalCityData.get(server).get(city).map(RivalCity::name).orElse("a city")
                : aim.description;
        List<UUID> both = new ArrayList<>(RivalCities.members(server, t.get()));
        both.addAll(RivalCities.members(server, o.get()));
        Notify.alertAll(server, both, "civ.town_war.declared", t.get().name(), o.get().name(), what);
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
        if (t.isEmpty() || o.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return false; }
        if (!Roles.check(p, t.get(), TownRoles.Act.LEAD)) return false;
        if (war(server, t.get().id(), target).isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.town_war.not_at_war", o.get().name()); return false; }
        Data d = Data.get(server);
        String key = pair(t.get().id(), target);
        UUID offered = d.offers.get(key);
        if (offered != null && offered.equals(target)) {
            if (!mayEnd(server, t.get().id(), target)) { Notify.bar(p, Notify.Tone.NOTE, "civ.town_war.too_soon"); return false; }
            end(server, t.get().id(), target);
            return true;
        }
        d.offers.put(key, t.get().id());
        d.setDirty();
        Notify.eventAll(server, RivalCities.members(server, o.get()), "town", "civ.town_war.peace_offered", t.get().name(), t.get().name());
        Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NOTE, "civ.town_war.peace_sent", o.get().name());
        return true;
    }

    /** Whether two towns' leaders may settle a peace yet: not within a day of the declaration. */
    public static boolean mayEnd(MinecraftServer server, UUID a, UUID b) {
        return Relations.cooled(server, Side.town(a), Side.town(b));
    }

    /** Whether a town's leader has offered this one peace. */
    public static boolean offered(MinecraftServer server, UUID by, UUID to) {
        return by.equals(Data.get(server).offers.get(pair(by, to)));
    }

    /**
     * Ends a war at once: off the record, a truce, both rivalries dropped, and the meter at the peace floor at least.
     * The ledger's stance may still be in its cooldown; {@link #newDay} then tries it again.
     */
    static void end(MinecraftServer server, UUID a, UUID b) {
        Data d = Data.get(server);
        d.wars.remove(pair(a, b));
        d.offers.remove(pair(a, b));
        d.setDirty();
        neutral(server, a, b);
        Diplomacy.makeTruce(server, a, b, WorldClock.day(server) + TownDiplomacy.TRUCE_DAYS);
        TownSavedData towns = TownSavedData.get(server);
        List<UUID> both = new ArrayList<>();
        towns.get(a).ifPresent(x -> both.addAll(RivalCities.members(server, x)));
        towns.get(b).ifPresent(x -> both.addAll(RivalCities.members(server, x)));
        Notify.eventAll(server, both, "town", "civ.town_war.peace", towns.get(a).map(Town::name).orElse("?"),
                towns.get(b).map(Town::name).orElse("?"), TownDiplomacy.TRUCE_DAYS);
    }

    /** Whose Launch Pad would end a war was told so, and at which game time. */
    private static final ServerScoped<Map<UUID, Long>> PAD_WARNED = ServerScoped.of(HashMap::new); // memory-only: a restart only asks again
    /** A second try within this many ticks accepts. */
    private static final int PAD_CONFIRM_TICKS = 600;

    /** The towns this one's Launch Pad would end a war with ({@link #padsApart}). */
    private static List<UUID> groundFoes(MinecraftServer server, UUID town) {
        List<UUID> out = new ArrayList<>();
        for (War w : wars(server)) {
            if (!w.involves(town)) continue;
            UUID other = w.attacker().equals(town) ? w.defender() : w.attacker();
            if (!Voyage.hasPad(server, other) && !forConquest(server, town, other, w.city())) out.add(other);
        }
        return out;
    }

    /** What a leader is told once before a Launch Pad that ends a war, as it costs their town the price of a beaten siege. */
    public static Optional<Component> padWarning(ServerPlayer p, Town t) {
        List<UUID> foes = switchOn() ? groundFoes(p.server, t.id()) : List.of();
        if (foes.isEmpty()) return Optional.empty();
        long now = p.server.overworld().getGameTime();
        Long asked = PAD_WARNED.get().get(p.getUUID());
        if (asked != null && now - asked <= PAD_CONFIRM_TICKS) {
            PAD_WARNED.get().remove(p.getUUID());
            return Optional.empty();
        }
        PAD_WARNED.get().put(p.getUUID(), now);
        TownSavedData towns = TownSavedData.get(p.server);
        String names = String.join(", ", foes.stream().map(id -> towns.get(id).map(Town::name).orElse("?")).toList());
        return Optional.of(Notify.text("civ.town_war.sure_pad", names));
    }

    /** A town's Launch Pad stands: its wars with towns that have none are over, and it pays each of them as if beaten off, so it is no free way out. */
    public static void padPlaced(MinecraftServer server, UUID town) {
        for (UUID other : groundFoes(server, town)) {
            if (switchOn()) {
                String paid = PlayerSieges.repulsed(server, town, other, false);
                TownSavedData towns = TownSavedData.get(server);
                PlayerSieges.tellBoth(server, town, other, Notify.Tone.NEWS, "civ.town_war.pad", towns.get(town).map(Town::name).orElse("?"),
                        towns.get(other).map(Town::name).orElse("?"), paid);
            }
            end(server, town, other);
        }
    }

    /** A town left the conquest and gave back what it took: its wars for the conquest's places are over at once. */
    public static void leftConquest(MinecraftServer server, UUID town) {
        RivalCityData data = RivalCityData.get(server);
        for (War w : wars(server)) if (w.involves(town) && w.city() != null && data.conquest(w.city())) end(server, w.attacker(), w.defender());
    }

    /** The two towns' stance from war to neutral, unless it changed within the day. */
    static void neutral(MinecraftServer server, UUID a, UUID b) {
        Side x = Side.town(a), y = Side.town(b);
        if (!Relations.atWar(server, x, y) || !Relations.cooled(server, x, y)) return;
        int meter = Relations.get(server, x, y).meter(), floor = TownDiplomacy.peaceMeter(meter);
        if (floor != meter) Relations.change(server, x, y, floor - meter);
        Relations.setStance(server, x, y, Stance.NEUTRAL);
    }

    /**
     * The day: a war nobody fought ends by itself and its attacker pays as if beaten off, so a declaration is no free
     * way to close a town's trade. It pays nothing if it was kept from fighting: the defender is safe, someone else's
     * siege is in the way, or the defender lost the city the war was for. A war with a siege set waits for it. Every war ends if the switch is off.
     */
    public static void newDay(MinecraftServer server) {
        long today = WorldClock.day(server);
        TownSavedData towns = TownSavedData.get(server);
        for (War w : wars(server)) {
            boolean gone = towns.get(w.attacker()).isEmpty() || towns.get(w.defender()).isEmpty();
            if (switchOn() && !gone) {
                boolean set = w.city() != null ? Sieges.on(server, w.city()).filter(s -> s.town.equals(w.attacker())).isPresent()
                        : PlayerSieges.set(server, w.attacker(), w.defender());
                boolean moot = w.city() != null && RivalCities.holder(server, w.city()).filter(w.defender()::equals).isEmpty();
                if (!moot && (set || !TownDiplomacy.quietEnough(w.lastSiege(), today))) continue;
                boolean kept = moot || PlayerSieges.safe(server, w.attacker(), w.defender()).isPresent()
                        || (w.city() == null ? PlayerSieges.pending(server, w.defender()).isPresent() || PlayerSieges.active(server, w.defender()).isPresent()
                        : Sieges.on(server, w.city()).isPresent());
                if (!kept) {
                    String paid = PlayerSieges.repulsed(server, w.attacker(), w.defender(), false);
                    Notify.eventAll(server, RivalCities.members(server, towns.get(w.attacker()).orElseThrow()), "town", "civ.town_war.quiet",
                            towns.get(w.defender()).orElseThrow().name(), paid);
                }
            }
            end(server, w.attacker(), w.defender());
        }
        // Wars that ended inside the stance cooldown.
        List<Town> all = List.copyOf(towns.all());
        for (int i = 0; i < all.size(); i++)
            for (int j = i + 1; j < all.size(); j++)
                if (war(server, all.get(i).id(), all.get(j).id()).isEmpty()) neutral(server, all.get(i).id(), all.get(j).id());
    }

    static String pair(UUID a, UUID b) {
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    /** For tests: a war on record since {@code since}, its stance out of the cooldown. */
    public static void forTestsWar(MinecraftServer server, UUID attacker, UUID defender, UUID city, long since) {
        Data d = Data.get(server);
        d.wars.put(pair(attacker, defender), new War(attacker, defender, city == null ? TownDiplomacy.Aim.TRIBUTE : TownDiplomacy.Aim.CITY, city, since, since));
        d.setDirty();
        Relations.restore(server, Side.town(attacker), Side.town(defender), new dev.primordia.core.faction.Relation(-40, Stance.WAR, 0, 0, 0));
    }

    /** For tests: forgets a town's wars and offers. */
    public static void forTestsForget(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        d.wars.values().removeIf(w -> w.involves(town));
        d.offers.keySet().removeIf(k -> k.contains(town.toString()));
        d.setDirty();
    }

    // ---- commands -----------------------------------------------------------------------------------------------

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("war")
                        .then(Commands.literal("tribute").then(Commands.argument("town", StringArgumentType.greedyString()).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            Optional<UUID> town = Diplomacy.resolve(p.server, StringArgumentType.getString(c, "town"));
                            if (town.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return 0; }
                            return declareTribute(p, town.get()) ? 1 : 0;
                        })))
                        .then(Commands.literal("city").then(Commands.argument("city", StringArgumentType.greedyString()).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            String name = StringArgumentType.getString(c, "city").trim();
                            Optional<RivalCity> city = RivalCityData.get(p.server).all().stream().filter(x -> x.name().equalsIgnoreCase(name)).findFirst();
                            if (city.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.town_war.city_not_held"); return 0; }
                            return declareForCity(p, city.get().id()) ? 1 : 0;
                        }))))
                .then(Commands.literal("peace").then(Commands.argument("town", StringArgumentType.greedyString()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<UUID> town = Diplomacy.resolve(p.server, StringArgumentType.getString(c, "town"));
                    if (town.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return 0; }
                    return peace(p, town.get()) ? 1 : 0;
                }))));
    }

    // ---- saved ---------------------------------------------------------------------------------------------------

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_town_wars";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        final Map<String, War> wars = new HashMap<>();
        /** pair → the town that offered peace */
        final Map<String, UUID> offers = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            for (War w : wars.values()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Attacker", w.attacker());
                c.putUUID("Defender", w.defender());
                c.putString("Aim", w.aim().name());
                if (w.city() != null) c.putUUID("City", w.city());
                c.putLong("Since", w.since());
                c.putLong("LastSiege", w.lastSiege());
                list.add(c);
            }
            tag.put("Wars", list);
            CompoundTag o = new CompoundTag();
            offers.forEach(o::putUUID);
            tag.put("Offers", o);
            return Versioned.stamp(tag, SaveFormats.TOWN_WARS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.TOWN_WARS);
            Data d = new Data();
            for (Tag x : tag.getList("Wars", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (!c.hasUUID("Attacker") || !c.hasUUID("Defender")) continue;
                TownDiplomacy.Aim aim;
                try { aim = TownDiplomacy.Aim.valueOf(c.getString("Aim")); } catch (IllegalArgumentException e) { aim = TownDiplomacy.Aim.TRIBUTE; }
                War w = new War(c.getUUID("Attacker"), c.getUUID("Defender"), aim, c.hasUUID("City") ? c.getUUID("City") : null,
                        c.getLong("Since"), c.getLong("LastSiege"));
                d.wars.put(pair(w.attacker(), w.defender()), w);
            }
            CompoundTag o = tag.getCompound("Offers");
            for (String k : o.getAllKeys()) if (o.hasUUID(k)) d.offers.put(k, o.getUUID(k));
            return d;
        }
    }
}
