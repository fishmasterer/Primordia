package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownLevel;
import dev.primordia.core.civ.rival.AimTuning;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalActRules;
import dev.primordia.core.civ.rival.RivalAims;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalGrowth;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Rival cities acting on their own each new day ({@code docs/rivals-act.md}): each raids, preaches or trades by its leaning, against
 * the side that {@link RivalMinds} picks. A Merchant's route runs every day, and races you to the wants. Hermits keep to themselves.
 */
public final class RivalActs {
    private RivalActs() {}

    /** Per city: the day it last acted outward, and a Merchant's route partner. */
    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Long> lastAct = new HashMap<>();
        final Map<UUID, UUID> partner = new HashMap<>();
        /** absorbed city → the city it answers to; absorber → {target, due day} while announced. */
        final Map<UUID, UUID> absorbedBy = new HashMap<>();
        final Map<UUID, UUID> pendingTarget = new HashMap<>();
        final Map<UUID, Long> pendingDue = new HashMap<>();

        /** What a city has in mind ({@link RivalMinds}): the side it went for last, and its nemesis for so many more dawns. */
        private record Mind(@javax.annotation.Nullable UUID last, @javax.annotation.Nullable UUID nemesis, int left, long round) {
            static final Mind NONE = new Mind(null, null, 0, 0);
        }

        private final Map<UUID, Mind> minds = new HashMap<>();

        private Mind mind(UUID city) {
            return minds.getOrDefault(city, Mind.NONE);
        }

        private void put(UUID city, Mind m) {
            minds.put(city, m);
            setDirty();
        }

        /** The day each Devout city last held a festival, for its prices ({@link CityMarket}). No version of its own: without it, none has. */
        private final Map<UUID, Long> festivals = new HashMap<>();

        /** What nations mean to do to each town's side. */
        private RivalPlans.Book plans = new RivalPlans.Book();

        RivalPlans.Book plans() {
            return plans;
        }

        /** Which cities make a way of winning them harder, and until when ({@link Shoring}). */
        private final Map<UUID, dev.primordia.core.civ.rival.ShoreRules.Shore> shores = new HashMap<>();

        Map<UUID, dev.primordia.core.civ.rival.ShoreRules.Shore> shores() {
            return shores;
        }

        /** The day a city last held a festival, or -1. */
        public long festival(UUID city) {
            return festivals.getOrDefault(city, -1L);
        }

        void festive(UUID city, long day) {
            festivals.put(city, day);
            setDirty();
        }

        /** The side a city went for last: its first city, or the town. */
        public Optional<UUID> lastTarget(UUID city) {
            return Optional.ofNullable(mind(city).last());
        }

        void went(UUID city, UUID side) {
            Mind m = mind(city);
            put(city, new Mind(side, m.nemesis(), m.left(), m.round()));
        }

        /** The side a city has set itself against. */
        public Optional<UUID> nemesis(UUID city) {
            return Optional.ofNullable(mind(city).nemesis());
        }

        long round(UUID city) {
            return mind(city).round();
        }

        /** One dawn less. Returns whether it is time to choose. */
        boolean nemesisDue(UUID city) {
            Mind m = mind(city);
            if (m.left() <= 1) return true;
            put(city, new Mind(m.last(), m.nemesis(), m.left() - 1, m.round()));
            return false;
        }

        public void putNemesis(UUID city, @javax.annotation.Nullable UUID nemesis, int days, long round) {
            put(city, new Mind(mind(city).last(), nemesis, days, round));
        }

        /** The seat of a civilization has moved: its nemesis goes with it. */
        void inherit(UUID from, UUID to) {
            Mind m = mind(from);
            put(to, new Mind(mind(to).last(), m.nemesis(), m.left(), m.round()));
        }

        public Optional<UUID> absorbedBy(UUID city) {
            return Optional.ofNullable(absorbedBy.get(city));
        }

        public List<UUID> absorbedInto(UUID absorber) {
            List<UUID> out = new ArrayList<>();
            absorbedBy.forEach((k, v) -> { if (v.equals(absorber)) out.add(k); });
            return out;
        }

        public Optional<UUID> pending(UUID absorber) {
            return Optional.ofNullable(pendingTarget.get(absorber));
        }

        boolean targeted(UUID city) {
            return pendingTarget.containsValue(city);
        }

        public void free(UUID city) {
            if (absorbedBy.remove(city) != null) setDirty();
        }

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_rival_acts");
        }

        public long lastAct(UUID city) {
            return lastAct.getOrDefault(city, -1L);
        }

        /** Every route between two cities, by the one that runs it. */
        Map<UUID, UUID> routes() {
            return Map.copyOf(partner);
        }

        /** Whether a route runs between these two cities, either way. */
        public boolean trades(UUID a, UUID b) {
            return b.equals(partner.get(a)) || a.equals(partner.get(b));
        }

        /** The route between these two cities ends, whoever runs it. */
        void part(UUID a, UUID b) {
            if (partner.remove(a, b) | partner.remove(b, a)) setDirty();
        }

        /** Makes {@code merchant} run its route to {@code partner} (tests). */
        public void forTestsPartner(UUID merchant, UUID partner) {
            this.partner.put(merchant, partner);
            setDirty();
        }

        /** Makes {@code city} answer to {@code absorber} (tests). */
        public void forTestsAbsorb(UUID absorber, UUID city) {
            absorbedBy.put(city, absorber);
            setDirty();
        }

        public Optional<UUID> partner(UUID city) {
            return Optional.ofNullable(partner.get(city));
        }

        void acted(UUID city, long day) {
            lastAct.put(city, day);
            setDirty();
        }

        public void forget(UUID city) {
            lastAct.remove(city);
            festivals.remove(city);
            partner.remove(city);
            partner.values().removeIf(city::equals);
            absorbedBy.remove(city);
            absorbedBy.values().removeIf(city::equals);
            minds.remove(city);
            minds.replaceAll((k, m) -> new Mind(city.equals(m.last()) ? null : m.last(), city.equals(m.nemesis()) ? null : m.nemesis(), m.left(), m.round()));
            plans.forget(city);
            shores.remove(city);
            pendingTarget.remove(city);
            pendingDue.remove(city);
            pendingTarget.entrySet().removeIf(e -> { if (e.getValue().equals(city)) { pendingDue.remove(e.getKey()); return true; } return false; });
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            CompoundTag a = new CompoundTag();
            lastAct.forEach((k, v) -> a.putLong(k.toString(), v));
            CompoundTag p = new CompoundTag();
            partner.forEach((k, v) -> p.putUUID(k.toString(), v));
            tag.put("LastAct", a);
            tag.put("Partner", p);
            CompoundTag ab = new CompoundTag();
            absorbedBy.forEach((k, v) -> ab.putUUID(k.toString(), v));
            tag.put("AbsorbedBy", ab);
            CompoundTag pe = new CompoundTag();
            pendingTarget.forEach((k, v) -> { CompoundTag e = new CompoundTag(); e.putUUID("Target", v); e.putLong("Due", pendingDue.getOrDefault(k, 0L)); pe.put(k.toString(), e); });
            tag.put("Pending", pe);
            CompoundTag mi = new CompoundTag();
            minds.forEach((k, m) -> {
                CompoundTag e = new CompoundTag();
                if (m.last() != null) e.putUUID("Last", m.last());
                if (m.nemesis() != null) e.putUUID("Nemesis", m.nemesis());
                e.putInt("Left", m.left());
                e.putLong("Round", m.round());
                mi.put(k.toString(), e);
            });
            tag.put("Minds", mi);
            CompoundTag fe = new CompoundTag();
            festivals.forEach((k, v) -> fe.putLong(k.toString(), v));
            tag.put("Festivals", fe);
            tag.put("Plans", plans.save());
            CompoundTag sh = new CompoundTag();
            shores.forEach((k, s) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Way", s.way().name());
                e.putInt("Times", s.times());
                e.putLong("Until", s.until());
                sh.put(k.toString(), e);
            });
            tag.put("Shores", sh);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.RIVAL_ACTS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.RIVAL_ACTS);
            Data d = new Data();
            CompoundTag a = tag.getCompound("LastAct"), p = tag.getCompound("Partner");
            for (String k : a.getAllKeys()) d.lastAct.put(UUID.fromString(k), a.getLong(k));
            for (String k : p.getAllKeys()) d.partner.put(UUID.fromString(k), p.getUUID(k));
            CompoundTag ab = tag.getCompound("AbsorbedBy"), pe = tag.getCompound("Pending");
            for (String k : ab.getAllKeys()) d.absorbedBy.put(UUID.fromString(k), ab.getUUID(k));
            for (String k : pe.getAllKeys()) {
                CompoundTag e = pe.getCompound(k);
                d.pendingTarget.put(UUID.fromString(k), e.getUUID("Target"));
                d.pendingDue.put(UUID.fromString(k), e.getLong("Due"));
            }
            d.plans = RivalPlans.Book.load(tag.getCompound("Plans"));
            CompoundTag sh = tag.getCompound("Shores");
            for (String k : sh.getAllKeys()) {
                CompoundTag e = sh.getCompound(k);
                RivalPlans.Book.bar(e.getString("Way")).ifPresent(b -> d.shores.put(UUID.fromString(k), new dev.primordia.core.civ.rival.ShoreRules.Shore(b, e.getInt("Times"), e.getLong("Until"))));
            }
            CompoundTag fe = tag.getCompound("Festivals");
            for (String k : fe.getAllKeys()) d.festivals.put(UUID.fromString(k), fe.getLong(k));
            CompoundTag mi = tag.getCompound("Minds");
            for (String k : mi.getAllKeys()) {
                CompoundTag e = mi.getCompound(k);
                d.minds.put(UUID.fromString(k), new Mind(e.hasUUID("Last") ? e.getUUID("Last") : null, e.hasUUID("Nemesis") ? e.getUUID("Nemesis") : null, e.getInt("Left"), e.getLong("Round")));
            }
            return d;
        }
    }

    /** Every placed city's outward act for the day. Runs after the cities' own days. */
    static void dawn(MinecraftServer server, List<Runnable> jobs) {
        long today = WorldClock.day(server);
        jobs.add(() -> Dealings.hiredRaids(server));
        jobs.add(() -> RivalMinds.newDay(server));
        jobs.add(() -> Shoring.newDay(server));
        jobs.add(() -> RivalPlans.newDay(server));
        for (Town t : TownSavedData.get(server).all()) jobs.add(() -> peer(server, t, today));
        jobs.add(() -> TradeAgreements.newDay(server));
        jobs.add(() -> dev.primordia.neoforge.civ.war.RealmWars.newDay(server));
        jobs.add(() -> dev.primordia.neoforge.civ.war.Leaders.newDay(server));
        jobs.add(() -> dev.primordia.neoforge.civ.war.Clans.newDay(server));
        jobs.add(() -> dev.primordia.neoforge.civ.war.LordCaptives.newDay(server));
        for (RivalCity c : RivalCityData.get(server).all()) jobs.add(() -> RivalCityData.get(server).get(c.id()).ifPresent(now -> act(server, now, today, true)));
    }

    /** One city's outward act, if it is due, done at once. Returns whether it acted. */
    public static boolean act(MinecraftServer server, RivalCity c, long today) {
        return act(server, c, today, false);
    }

    /** The same, with raiders and preachers sent {@code byRoad} if they can go that way ({@link RivalRoads}). */
    private static boolean act(MinecraftServer server, RivalCity c, long today, boolean byRoad) {
        Data data = Data.get(server);
        if (!RivalCityData.get(server).onMap(c) || !free(server, c.id()) || Sieges.shut(server, c.id())) return false;
        if (data.pending(c.id()).isPresent()) { absorbDue(server, c, today); return false; }
        if (dev.primordia.neoforge.civ.act.GrandActs.staysIn(server, c.id())) return false; // paid off, or becalmed
        Optional<RivalAims.Leaning> leaning = RivalMinds.enabled() ? RivalMinds.leaning(server, c) : Optional.empty();
        // A route runs every day. One of a city that has turned from trade ends.
        if (c.trait() == RivalTrait.MERCHANT || leaning.equals(Optional.of(RivalAims.Leaning.DOVE))) trade(server, c);
        else if (data.partner.remove(c.id()) != null) data.setDirty();
        if (RivalCityData.get(server).conquest(c.id()) || RivalCityData.get(server).outer(c.id())) return false; // an empire's cities and the far ones fight by their lords and their wars alone
        if (!RivalActRules.due(data.lastAct(c.id()), today)) return false;
        // A city at war through a pact fights that war first; otherwise it acts by its leaning.
        boolean acted = Dealings.war(server, c, byRoad) || (leaning.isPresent() ? switch (leaning.get()) {
            case HAWK -> RivalMinds.raid(server, c, byRoad);
            case PREACHER -> RivalMinds.preach(server, c, byRoad) || c.trait() == RivalTrait.DEVOUT && festival(server, c);
            case DOVE -> c.trait() == RivalTrait.MERCHANT && data.partner(c.id()).isPresent();
        } : switch (c.trait()) {
            case MARTIAL -> raid(server, c, byRoad);
            case DEVOUT -> festival(server, c);
            case MERCHANT -> data.partner(c.id()).isPresent();
            default -> false;
        });
        // Otherwise a strong city looks to absorb a weak neighbour (Hermits keep to themselves).
        if (!acted && c.trait() != RivalTrait.HERMIT && !FreeCities.is(server, c.id())) acted = announceAbsorb(server, c, today);
        if (acted) data.acted(c.id(), today);
        return acted;
    }

    // ---- who holds what ------------------------------------------------------------------------------------------

    /** The town holding a city, if any. */
    public static Optional<Town> holder(MinecraftServer server, UUID city) {
        for (CityStanding s : RivalCityData.get(server).standingsOf(city))
            if (s.holds()) return TownSavedData.get(server).get(s.town());
        return Optional.empty();
    }

    /** Whether it acts for itself: neither held by a town, nor of the sea floor or the caves, nor absorbed by another city, nor an early village still asleep. */
    public static boolean free(MinecraftServer server, UUID city) {
        return !LowCities.is(server, city) && !EarlyCities.asleep(server, city) && holder(server, city).isEmpty() && Data.get(server).absorbedBy(city).isEmpty();
    }

    /** The city answers to another city that this town doesn't hold: it can't join the town on its own. */
    public static boolean absorbedAway(MinecraftServer server, UUID city, UUID town) {
        Optional<UUID> by = Data.get(server).absorbedBy(city);
        return by.isPresent() && holder(server, by.get()).map(t -> !t.id().equals(town)).orElse(true);
    }

    static double distance(RivalCity a, RivalCity b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    /** How near two cities are to the rules about neighbours, from edge to edge. */
    static double between(MinecraftServer server, RivalCity a, RivalCity b) {
        return RivalCityData.get(server).rings().neighbours(a, b);
    }

    static double distance(RivalCity a, Town t) {
        return Math.hypot(a.x() - t.hall().x(), a.z() - t.hall().z());
    }

    static int townStrength(MinecraftServer server, Town t) {
        int citizens = TribeSavedData.get(server).get(t.id()).map(dev.primordia.core.tribe.Tribe::population).orElse(0);
        return RivalActRules.strength(citizens, TownSavedData.get(server).buildings(t.id()).size());
    }

    // ---- Martial ----------------------------------------------------------------------------------------------------

    /** A town or a city a Martial city might raid. */
    record Victim(Town town, RivalCity city) {}

    static boolean raid(MinecraftServer server, RivalCity c, boolean byRoad) {
        List<RivalActRules.Target<Victim>> near = new ArrayList<>();
        for (Town t : TownSavedData.get(server).all()) {
            if (!t.hall().dim().equals(c.dim())) continue;
            near.add(new RivalActRules.Target<>(new Victim(t, null), townStrength(server, t), RivalCities.relation(server, c, t),
                    RivalCityData.get(server).rings().usual(distance(c, t) - c.wider()), !RivalCityData.get(server).atlas(t.id()).contains(c.id()) || Dealings.truce(server, c.id(), t.id()) || dev.primordia.neoforge.civ.war.TownSides.barred(server, c, t)));
        }
        boolean hostile = dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RAIDS)
                && dev.primordia.neoforge.PrimordiaConfig.hostileAllowed(server);
        for (RivalCity o : RivalCityData.get(server).all()) {
            if (o.id().equals(c.id()) || !RivalCityData.get(server).onMap(o) || RivalCityData.get(server).conquest(o.id()) || RivalCityData.get(server).outer(o.id()) || !o.dim().equals(c.dim()) || RivalCityData.get(server).isCharter(o.id()) || Civilizations.together(server, c.id(), o.id()) || EarlyCities.asleep(server, o.id()) || LowCities.is(o)) continue;
            if (!hostile && holder(server, o.id()).isPresent()) continue; // a player's cities are spared on Peaceful
            // Cities: a held city is disliked as its holder is; a free one only if it isn't Martial too.
            Optional<Town> h = holder(server, o.id());
            int relation = h.map(t -> RivalCities.relation(server, c, t)).orElse(o.trait() == RivalTrait.MARTIAL ? 0 : -1);
            near.add(new RivalActRules.Target<>(new Victim(null, o), o.strength(), relation, between(server, c, o),
                    Sieges.on(server, o.id()).isPresent() || h.map(t -> Dealings.truce(server, c.id(), t.id()) || dev.primordia.neoforge.civ.war.TownSides.barred(server, c, t)).orElse(false)));
        }
        Optional<Victim> v = RivalActRules.martialTarget(c.strength(), near);
        if (v.isEmpty()) return false;
        if (v.get().town() != null) return TownRaids.summon(server, v.get().town(), c);
        raidCity(server, c, v.get().city(), byRoad);
        return true;
    }

    /** Raids a city, by road if it can. */
    static void raidCity(MinecraftServer server, RivalCity raider, RivalCity victim, boolean byRoad) {
        if (!byRoad || !RivalRoads.send(server, RoadParties.Kind.RAID, raider, victim)) raidCity(server, raider, victim);
    }

    /** A Martial city's raid on another city: beaten off by a holder's guards, otherwise a fifth of its stock goes. */
    public static void raidCity(MinecraftServer server, RivalCity of, RivalCity victim) {
        RivalCity raider = dev.primordia.neoforge.civ.war.Clans.real(server, of);
        Optional<Town> holder = holder(server, victim.id());
        if (holder.isPresent() && (RivalActRules.beatenOff(GuardPosts.manned(server, holder.get(), RivalCityWorld.claimant(victim.id())))
                || Governors.defends(server, victim.id(), holder.get()))) {
            tell(server, holder.get(), Notify.text("civ.rival_acts.guards_governor_in_beat", victim.name(), raider.name())
                    .withStyle(ChatFormatting.GREEN));
            return;
        }
        raided(server, raider, victim);
    }

    /** Raiders who got through carry off a fifth of a city's stock. */
    static void raided(MinecraftServer server, RivalCity raider, RivalCity victim) {
        Optional<Town> holder = holder(server, victim.id());
        List<String> taken = new ArrayList<>();
        for (Resource r : Resource.values()) {
            long n = RivalCities.takeStock(server, victim.id(), r, RivalActRules.taken(victim.amount(r)));
            if (n <= 0) continue;
            RivalCities.payStock(server, raider.id(), r, n);
            taken.add(n + " " + r.name().toLowerCase());
        }
        RivalCities.defeated(server, victim.id(), 0, WorldClock.day(server) + 1);
        dev.primordia.neoforge.civ.war.RealmWars.count(server, victim.id(), raider.id(), 0, 0, 1); // counts for the peace, if their sides are at war
        String loot = taken.isEmpty() ? "" : ", carrying off " + String.join(", ", taken);
        if (holder.isPresent()) {
            RivalCities.addLoyalty(server, victim.id(), holder.get().id(), RivalActRules.RAIDED_HELD, LoyaltySource.PUSHBACK);
            tell(server, holder.get(), Notify.text("civ.rival_acts.raided_city_loses_loyalty", raider.name(), victim.name(), loot, -RivalActRules.RAIDED_HELD, RivalActRules.GUARDS_TO_BEAT_OFF)
                    .withStyle(ChatFormatting.RED));
        } else {
            for (Town t : townsKnowing(server, victim.id()))
                tell(server, t, Notify.text("civ.rival_acts.raided_guards_are_down", raider.name(), victim.name(), loot)
                        .withStyle(ChatFormatting.GRAY));
        }
    }

    // ---- Merchant ---------------------------------------------------------------------------------------------------

    /** Keeps a Merchant's route: picks a partner if it has none (or its partner was taken), then trades the day. */
    static void trade(MinecraftServer server, RivalCity c) {
        Data data = Data.get(server);
        RivalCityData cities = RivalCityData.get(server);
        Optional<RivalCity> partner = data.partner(c.id()).flatMap(cities::get)
                .filter(p -> RivalCityData.get(server).onMap(p) && free(server, p.id()) && !Dealings.atWar(server, c, p) && !Demands.embargoed(server, c, p));
        if (partner.isEmpty()) {
            List<RivalActRules.Partner<RivalCity>> near = new ArrayList<>();
            for (RivalCity o : cities.all())
                if (!o.id().equals(c.id()) && RivalCityData.get(server).onMap(o) && o.dim().equals(c.dim()) && !Dealings.atWar(server, c, o) && !Demands.embargoed(server, c, o))
                    near.add(new RivalActRules.Partner<>(o, o.trait() == RivalTrait.HERMIT, !free(server, o.id()), between(server, c, o)));
            partner = RivalActRules.merchantPartner(near);
            if (partner.isEmpty()) { if (data.partner.remove(c.id()) != null) data.setDirty(); return; }
            data.partner.put(c.id(), partner.get().id());
            data.setDirty();
            for (Town t : townsKnowing(server, partner.get().id()))
                tell(server, t, Notify.text("civ.rival_acts.caravans_now_trade_with", c.name(), partner.get().name())
                        .withStyle(ChatFormatting.YELLOW));
        }
        RivalCity p = partner.get();
        if (Sieges.shut(server, p.id())) return; // nobody gets in there
        RivalCities.payStock(server, c.id(), Resource.WEALTH, RivalActRules.routeWealth(c.citizens()));
        RivalCities.payStock(server, p.id(), Resource.WEALTH, RivalActRules.routeWealth(p.citizens()));
        // On dry land goods go by the caravans that choose their road ({@link Caravans}). Elsewhere each sends the other what makes the most there.
        if (Caravans.serves(server, c) && Caravans.serves(server, p)) return;
        Markets.send(server, c, p);
        Markets.send(server, p, c);
    }

    // ---- Devout -----------------------------------------------------------------------------------------------------

    /** A Devout city's festival: held cities nearby lose loyalty, unless their holder's landmarks reach them. */
    static boolean festival(MinecraftServer server, RivalCity c) {
        Data.get(server).festive(c.id(), WorldClock.day(server));
        if (RivalMinds.enabled()) return true; // what is done against a player's cities is chosen days ahead ({@link RivalPlans})
        for (RivalCity o : RivalCityData.get(server).all()) {
            if (o.id().equals(c.id()) || !o.dim().equals(c.dim()) || RivalCityData.get(server).isCharter(o.id())) continue;
            Optional<Town> h = holder(server, o.id());
            if (h.isEmpty() || !RivalMinds.on(server, h.get())) continue;
            int pull = RivalActRules.festivalPull(between(server, c, o), RivalMinds.covered(server, h.get(), o));
            if (pull == 0) continue;
            RivalCities.addLoyalty(server, o.id(), h.get().id(), pull, LoyaltySource.PUSHBACK);
            tell(server, h.get(), Notify.text("civ.rival_acts.held_festival_loses_loyalty", c.name(), o.name(), -pull).withStyle(ChatFormatting.YELLOW));
        }
        return true; // it holds its festival whether or not anyone is pulled
    }

    // ---- absorbing ---------------------------------------------------------------------------------------------------

    /** How many cities the largest of the towns that have a city on their Atlas has, its own town among them; 0 where none has. */
    public static int yours(MinecraftServer server, UUID city) {
        int most = 0;
        for (Town t : TownSavedData.get(server).all())
            if (RivalCityData.get(server).atlas(t.id()).contains(city)) most = Math.max(most, 1 + RivalCities.held(server, t));
        return most;
    }

    /** The highest level a city may reach now ({@link RivalGrowth#level}); one a town holds, or that no town has on its Atlas, has no such limit. */
    public static int mostLevel(MinecraftServer server, RivalCity c) {
        int yours = yours(server, c.id());
        RivalCityData data = RivalCityData.get(server);
        if (yours == 0 || data.conquest(c.id()) || holder(server, c.id()).isPresent()) return TownLevel.MAX;
        boolean top = false;
        for (Town t : TownSavedData.get(server).all()) {
            List<UUID> atlas = data.atlas(t.id());
            if (atlas.contains(c.id())) top |= atlas.stream().anyMatch(id -> !id.equals(c.id()) && holder(server, id).isEmpty() && data.get(id).filter(o -> !o.castle() && o.level() >= TownLevel.MAX).isPresent());
        }
        return RivalGrowth.level(yours, c.ringLevel(), top);
    }

    /** How many cities a city's nation has, itself among them. */
    static int size(MinecraftServer server, UUID city) {
        return Civilizations.of(server, city).map(c -> c.cities().size()).orElseGet(() -> 1 + Data.get(server).absorbedInto(city).size());
    }

    /** Whether a city's nation may take one more now ({@link RivalGrowth}). */
    private static boolean mayGrow(MinecraftServer server, UUID city) {
        return RivalGrowth.may(yours(server, city), size(server, city));
    }

    /** Whether it may take this one, from whatever nation has it. */
    public static boolean mayTake(MinecraftServer server, UUID city, UUID from) {
        return RivalGrowth.from(yours(server, city), size(server, city), size(server, from));
    }

    /** Whether a city that acts for itself could be taken in by {@code c} at all, however strong either is. */
    private static boolean takeable(MinecraftServer server, RivalCity c, RivalCity o) {
        RivalCityData cities = RivalCityData.get(server);
        Data data = Data.get(server);
        return !o.id().equals(c.id()) && cities.onMap(o) && !cities.conquest(o.id()) && !cities.outer(o.id()) && o.dim().equals(c.dim()) && !Civilizations.together(server, c.id(), o.id())
                && free(server, o.id()) && mayTake(server, c.id(), o.id()) && !FreeCities.is(server, o.id()) && data.absorbedInto(o.id()).isEmpty()
                && Sieges.on(server, o.id()).isEmpty() && dev.primordia.neoforge.civ.war.LordSieges.on(server, o.id()).isEmpty();
    }

    /** Whether the player round here has outgrown every rival nation. */
    private static boolean wantsPeer(MinecraftServer server, UUID city) {
        for (Town t : TownSavedData.get(server).all()) {
            List<UUID> atlas = RivalCityData.get(server).atlas(t.id());
            if (!atlas.contains(city)) continue;
            int largest = atlas.stream().filter(id -> free(server, id)).mapToInt(id -> size(server, id)).max().orElse(0);
            if (RivalGrowth.wantsPeer(1 + RivalCities.held(server, t), largest)) return true;
        }
        return false;
    }

    /** A dawn: if a town has outgrown every nation it knows, the largest of them announces that it takes in its weakest neighbour. */
    static void peer(MinecraftServer server, Town t, long today) {
        Data data = Data.get(server);
        RivalCityData cities = RivalCityData.get(server);
        List<RivalCity> seats = cities.atlas(t.id()).stream().map(cities::get).flatMap(Optional::stream)
                .filter(c -> cities.onMap(c) && !cities.conquest(c.id()) && !cities.outer(c.id()) && free(server, c.id()) && !FreeCities.is(server, c.id()) && Civilizations.isSeat(server, c.id())).toList();
        int largest = seats.stream().mapToInt(c -> size(server, c.id())).max().orElse(0);
        if (!RivalGrowth.wantsPeer(1 + RivalCities.held(server, t), largest) || seats.stream().anyMatch(c -> data.pending(c.id()).isPresent())) return;
        List<RivalCity> by = seats.stream().filter(c -> c.trait() != RivalTrait.HERMIT && !Sieges.shut(server, c.id()))
                .sorted(Comparator.comparingInt((RivalCity c) -> -size(server, c.id())).thenComparingInt(c -> -c.strength()).thenComparing(RivalCity::id)).toList();
        for (RivalCity c : by) {
            List<RivalGrowth.Neighbour<RivalCity>> near = new ArrayList<>();
            for (RivalCity o : cities.all())
                if (takeable(server, c, o) && !data.targeted(o.id()) && distance(c, o) <= cities.rings().wide(AimTuning.now().reach()))
                    near.add(new RivalGrowth.Neighbour<>(o, o.strength(), distance(c, o)));
            Optional<RivalCity> o = RivalGrowth.weakest(near);
            if (o.isEmpty()) continue; // nobody near it: the next largest
            announce(server, c, o.get(), today);
            return;
        }
    }

    public static void forTestsPeer(MinecraftServer server, Town t, long today) {
        peer(server, t, today);
    }

    /** Announces absorbing the nearest free neighbour at half its strength or less; due in {@link RivalActRules#ABSORB_DAYS} days. */
    static boolean announceAbsorb(MinecraftServer server, RivalCity c, long today) {
        if (!mayGrow(server, c.id())) return false;
        Data data = Data.get(server);
        List<RivalActRules.Partner<RivalCity>> near = new ArrayList<>();
        for (RivalCity o : RivalCityData.get(server).all()) {
            if (o.id().equals(c.id()) || !RivalCityData.get(server).onMap(o) || RivalCityData.get(server).conquest(o.id()) || RivalCityData.get(server).outer(o.id()) || !o.dim().equals(c.dim()) || data.targeted(o.id()) || Civilizations.together(server, c.id(), o.id())) continue;
            boolean takeable = takeable(server, c, o) && RivalActRules.canAbsorb(c.strength(), o.strength(), between(server, c, o));
            near.add(new RivalActRules.Partner<>(o, false, !takeable, between(server, c, o)));
        }
        Optional<RivalCity> target = RivalActRules.absorbTarget(near);
        if (target.isEmpty()) return false;
        announce(server, c, target.get(), today);
        return true;
    }

    private static void announce(MinecraftServer server, RivalCity c, RivalCity target, long today) {
        Data data = Data.get(server);
        data.pendingTarget.put(c.id(), target.id());
        data.pendingDue.put(c.id(), today + RivalActRules.ABSORB_DAYS);
        data.setDirty();
        for (Town t : courting(server, target.id()))
            tell(server, t, Notify.text("civ.rival_acts.means_absorb_in_days", c.name(), target.name(), RivalActRules.ABSORB_DAYS, c.name()).withStyle(ChatFormatting.GOLD));
    }

    /** On the due day the target becomes the absorber's, if it is still free, its nation may still grow, and it is still that much weaker or the player still has no match. */
    static void absorbDue(MinecraftServer server, RivalCity c, long today) {
        Data data = Data.get(server);
        UUID targetId = data.pendingTarget.get(c.id());
        if (today < data.pendingDue.getOrDefault(c.id(), 0L)) return;
        data.pendingTarget.remove(c.id());
        data.pendingDue.remove(c.id());
        data.setDirty();
        Optional<RivalCity> target = RivalCityData.get(server).get(targetId);
        if (target.isEmpty() || !mayTake(server, c.id(), targetId) || !free(server, targetId) || Sieges.on(server, targetId).isPresent() || dev.primordia.neoforge.civ.war.LordSieges.on(server, targetId).isPresent()
                || !RivalActRules.canAbsorb(c.strength(), target.get().strength(), between(server, c, target.get())) && !wantsPeer(server, c.id())) return;
        List<Town> courting = courting(server, targetId);
        data.absorbedBy.put(targetId, c.id());
        data.partner.values().removeIf(targetId::equals);
        Civilizations.update(server);
        for (Town t : courting) {
            RivalCities.addRelation(server, c.id(), t.id(), RivalActRules.ABSORBED_COURTED, "took a city you courted");
            tell(server, t, Notify.text("civ.rival_acts.now_answers_win_comes", target.get().name(), c.name(), c.name(), target.get().name()).withStyle(ChatFormatting.RED));
        }
    }

    /** Lords took a city for their own: it answers to them, its old traders stay away, and the towns that courted it hear of it. */
    public static void takenByLords(MinecraftServer server, RivalCity by, RivalCity c) {
        takenByLords(server, by, c, Optional.empty(), dev.primordia.core.civ.war.HeldRules.Spoils.PILLAGE);
    }

    /** The same, from the {@code town} that held it, and what they did to it. */
    public static void takenByLords(MinecraftServer server, RivalCity by, RivalCity c, Optional<UUID> town, dev.primordia.core.civ.war.HeldRules.Spoils how) {
        Data data = Data.get(server);
        List<Town> courting = courting(server, c.id());
        Optional<UUID> from = Civilizations.from(server, c.id());
        data.partner.values().removeIf(c.id()::equals);
        data.partner.remove(c.id());
        data.pendingTarget.remove(c.id());
        data.pendingDue.remove(c.id());
        data.setDirty();
        Civilizations.takenBy(server, c.id(), by.id());
        Unrest.taken(server, c.id(), by.id(), from, town, how);
        for (Town t : courting) RivalCities.addRelation(server, by.id(), t.id(), RivalActRules.ABSORBED_COURTED, "took a city you courted");
    }

    /** Towns courting a city, or holding it: a bar, or its loyalty, at {@link RivalActRules#COURTING} or more. */
    static List<Town> courting(MinecraftServer server, UUID city) {
        List<Town> out = new ArrayList<>();
        for (CityStanding s : RivalCityData.get(server).standingsOf(city))
            if (s.footing() >= RivalActRules.COURTING) TownSavedData.get(server).get(s.town()).ifPresent(out::add);
        return out;
    }

    /** A town has won a city: the cities it absorbed come with it. */
    static void joinedWith(MinecraftServer server, UUID city, UUID town, dev.primordia.core.civ.rival.HeldKind kind) {
        Data data = Data.get(server);
        for (UUID v : data.absorbedInto(city)) {
            data.free(v);
            RivalCities.join(server, v, town, kind, dev.primordia.core.civ.rival.RivalCityRules.FORCE_JOIN);
        }
    }

    // ---- telling ----------------------------------------------------------------------------------------------------

    public static List<Town> townsKnowing(MinecraftServer server, UUID of) {
        UUID city = dev.primordia.neoforge.civ.war.Clans.place(server, of); // who knows a ruler's city knows the lords who live there
        List<Town> out = new ArrayList<>();
        for (Town t : TownSavedData.get(server).all())
            if (RivalCityData.get(server).existing(city, t.id()).map(CityStanding::met).orElse(false)) out.add(t);
        return out;
    }

    public static void tell(MinecraftServer server, Town t, Component msg) {
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) dev.primordia.neoforge.util.Notify.event(p, "town", msg);
        }
    }
}
