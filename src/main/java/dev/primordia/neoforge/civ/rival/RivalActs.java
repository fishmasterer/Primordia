package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalActRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.influence.Influence;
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
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Rival cities acting on their own each new day (rivals-act-design.md): Martial cities raid the weakest neighbour they
 * dislike, Merchants run their own trade route (and race you to the wants), Devout cities hold festivals that pull at
 * your held cities. Builders build and Hermits keep to themselves, as before.
 */
public final class RivalActs {
    private RivalActs() {}

    /** Per city: the day it last acted outward, and a Merchant's route partner. */
    /** What rival cities do on their own: last acts, merchant partners, absorptions ({@code primordia_rival_acts}). */
    public static final class Data extends WorldStore<Data.Book> {
        /** Changed only inside {@link #edit}. */
        public static final class Book {
            final Map<UUID, Long> lastAct = new HashMap<>();
            final Map<UUID, UUID> partner = new HashMap<>();
            /** absorbed city → the city it answers to; absorber → {target, due day} while announced. */
            final Map<UUID, UUID> absorbedBy = new HashMap<>();
            final Map<UUID, UUID> pendingTarget = new HashMap<>();
            final Map<UUID, Long> pendingDue = new HashMap<>();

            Book copy() {
                Book b = new Book();
                b.lastAct.putAll(lastAct);
                b.partner.putAll(partner);
                b.absorbedBy.putAll(absorbedBy);
                b.pendingTarget.putAll(pendingTarget);
                b.pendingDue.putAll(pendingDue);
                return b;
            }
        }

        private record Announced(UUID target, long due) {}

        private static final Codec<Announced> ANNOUNCED = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Target").forGetter(Announced::target),
                WorldCodecs.field(Codec.LONG, "Due", 0L).forGetter(Announced::due)
        ).apply(i, Announced::new));

        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG), "LastAct", Map.of()).forGetter(b -> b.lastAct),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.UUID), "Partner", Map.of()).forGetter(b -> b.partner),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.UUID), "AbsorbedBy", Map.of()).forGetter(b -> b.absorbedBy),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, ANNOUNCED), "Pending", Map.of()).forGetter(b -> {
                    Map<UUID, Announced> out = new java.util.LinkedHashMap<>();
                    b.pendingTarget.forEach((k, v) -> out.put(k, new Announced(v, b.pendingDue.getOrDefault(k, 0L))));
                    return out;
                })
        ).apply(i, (last, partner, absorbed, pending) -> {
            Book b = new Book();
            b.lastAct.putAll(last);
            b.partner.putAll(partner);
            b.absorbedBy.putAll(absorbed);
            pending.forEach((k, v) -> {
                b.pendingTarget.put(k, v.target());
                b.pendingDue.put(k, v.due());
            });
            return b;
        }));

        public static final Kind<Book, Data> KIND = WorldStore.kind("primordia_rival_acts", dev.primordia.neoforge.save.SaveFormats.RIVAL_ACTS,
                CODEC, Book::new, Data::new).copyOnWrite(Book::copy);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book book) {
            super(KIND, book);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        public Optional<UUID> absorbedBy(UUID city) {
            return Optional.ofNullable(get().absorbedBy.get(city));
        }

        public List<UUID> absorbedInto(UUID absorber) {
            List<UUID> out = new ArrayList<>();
            get().absorbedBy.forEach((k, v) -> { if (v.equals(absorber)) out.add(k); });
            return out;
        }

        public Optional<UUID> pending(UUID absorber) {
            return Optional.ofNullable(get().pendingTarget.get(absorber));
        }

        boolean targeted(UUID city) {
            return get().pendingTarget.containsValue(city);
        }

        public void free(UUID city) {
            if (get().absorbedBy.containsKey(city)) edit(b -> b.absorbedBy.remove(city));
        }

        public long lastAct(UUID city) {
            return get().lastAct.getOrDefault(city, -1L);
        }

        /** Makes {@code merchant} run its route to {@code partner} (tests). */
        public void forTestsPartner(UUID merchant, UUID partner) {
            edit(b -> b.partner.put(merchant, partner));
        }

        public Optional<UUID> partner(UUID city) {
            return Optional.ofNullable(get().partner.get(city));
        }

        void acted(UUID city, long day) {
            edit(b -> b.lastAct.put(city, day));
        }

        public void forget(UUID city) {
            edit(b -> {
                b.lastAct.remove(city);
                b.partner.remove(city);
                b.partner.values().removeIf(city::equals);
                b.absorbedBy.remove(city);
                b.absorbedBy.values().removeIf(city::equals);
                b.pendingTarget.remove(city);
                b.pendingDue.remove(city);
                return b.pendingTarget.entrySet().removeIf(e -> { if (e.getValue().equals(city)) { b.pendingDue.remove(e.getKey()); return true; } return false; });
            });
        }
    }

    /** Every placed city's outward act for the day. Runs after the cities' own days. */
    public static void newDay(MinecraftServer server) {
        long today = WorldClock.day(server);
        for (RivalCity c : RivalCityData.get(server).all()) act(server, c, today);
    }

    /** One city's outward act, if it is due. Returns whether it acted. */
    public static boolean act(MinecraftServer server, RivalCity c, long today) {
        Data data = Data.get(server);
        if (!c.placed() || !free(server, c.id()) || Sieges.on(server, c.id()).isPresent()) return false;
        if (data.pending(c.id()).isPresent()) { absorbDue(server, c, today); return false; }
        if (c.trait() == RivalTrait.MERCHANT) trade(server, c); // a route runs every day
        if (!RivalActRules.due(data.lastAct(c.id()), today)) return false;
        boolean acted = switch (c.trait()) {
            case MARTIAL -> raid(server, c);
            case DEVOUT -> festival(server, c);
            case MERCHANT -> data.partner(c.id()).isPresent();
            default -> false;
        };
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

    /** Neither held by a town nor absorbed by another city. */
    public static boolean free(MinecraftServer server, UUID city) {
        return holder(server, city).isEmpty() && Data.get(server).absorbedBy(city).isEmpty();
    }

    /** The city answers to another city that this town doesn't hold: it can't join the town on its own. */
    public static boolean absorbedAway(MinecraftServer server, UUID city, UUID town) {
        Optional<UUID> by = Data.get(server).absorbedBy(city);
        return by.isPresent() && holder(server, by.get()).map(t -> !t.id().equals(town)).orElse(true);
    }

    static double distance(RivalCity a, RivalCity b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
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

    static boolean raid(MinecraftServer server, RivalCity c) {
        List<RivalActRules.Target<Victim>> near = new ArrayList<>();
        for (Town t : TownSavedData.get(server).all()) {
            if (!t.hall().dim().equals(c.dim())) continue;
            near.add(new RivalActRules.Target<>(new Victim(t, null), townStrength(server, t), RivalCities.relation(server, c, t),
                    distance(c, t), !RivalCityData.get(server).atlas(t.id()).contains(c.id())));
        }
        boolean hostile = dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RAIDS)
                && dev.primordia.neoforge.PrimordiaConfig.hostileAllowed(server);
        for (RivalCity o : RivalCityData.get(server).all()) {
            if (o.id().equals(c.id()) || !o.placed() || !o.dim().equals(c.dim()) || RivalCityData.get(server).isCharter(o.id())) continue;
            if (!hostile && holder(server, o.id()).isPresent()) continue; // a player's cities are spared on Peaceful
            // Cities: a held city is disliked as its holder is; a free one only if it isn't Martial too.
            Optional<Town> h = holder(server, o.id());
            int relation = h.map(t -> RivalCities.relation(server, c, t)).orElse(o.trait() == RivalTrait.MARTIAL ? 0 : -1);
            near.add(new RivalActRules.Target<>(new Victim(null, o), o.strength(), relation, distance(c, o), Sieges.on(server, o.id()).isPresent()));
        }
        Optional<Victim> v = RivalActRules.martialTarget(c.strength(), near);
        if (v.isEmpty()) return false;
        if (v.get().town() != null) return TownRaids.summon(server, v.get().town(), c);
        raidCity(server, c, v.get().city());
        return true;
    }

    /** A Martial city's raid on another city: beaten off by a holder's guards, otherwise a fifth of its stock goes. */
    public static void raidCity(MinecraftServer server, RivalCity raider, RivalCity victim) {
        Optional<Town> holder = holder(server, victim.id());
        if (holder.isPresent() && (RivalActRules.beatenOff(GuardPosts.manned(server, holder.get(), RivalCityWorld.claimant(victim.id())))
                || Governors.defends(server, victim.id(), holder.get()))) {
            tell(server, holder.get(), Notify.text("civ.rival_acts.guards_governor_in_beat", victim.name(), raider.name())
                    .withStyle(ChatFormatting.GREEN));
            return;
        }
        List<String> taken = new ArrayList<>();
        for (Resource r : Resource.values()) {
            long n = RivalCities.takeStock(server, victim.id(), r, RivalActRules.taken(victim.amount(r)));
            if (n <= 0) continue;
            RivalCities.payStock(server, raider.id(), r, n);
            taken.add(n + " " + r.name().toLowerCase());
        }
        RivalCities.defeated(server, victim.id(), 0, WorldClock.day(server) + 1);
        String loot = taken.isEmpty() ? "" : ", carrying off " + String.join(", ", taken);
        if (holder.isPresent()) {
            RivalCities.addLoyalty(server, victim.id(), holder.get().id(), RivalActRules.RAIDED_HELD, LoyaltySource.PUSHBACK, false);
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
                .filter(p -> p.placed() && free(server, p.id()));
        if (partner.isEmpty()) {
            List<RivalActRules.Partner<RivalCity>> near = new ArrayList<>();
            for (RivalCity o : cities.all())
                if (!o.id().equals(c.id()) && o.placed() && o.dim().equals(c.dim()))
                    near.add(new RivalActRules.Partner<>(o, o.trait() == RivalTrait.HERMIT, !free(server, o.id()), distance(c, o)));
            partner = RivalActRules.merchantPartner(near);
            if (partner.isEmpty()) { if (data.partner(c.id()).isPresent()) data.edit(bk -> bk.partner.remove(c.id())); return; }
            UUID to = partner.get().id();
            data.edit(bk -> bk.partner.put(c.id(), to));
            for (Town t : townsKnowing(server, partner.get().id()))
                tell(server, t, Notify.text("civ.rival_acts.caravans_now_trade_with", c.name(), partner.get().name())
                        .withStyle(ChatFormatting.YELLOW));
        }
        RivalCity p = partner.get();
        RivalCities.payStock(server, c.id(), Resource.WEALTH, RivalActRules.routeWealth(c.citizens()));
        RivalCities.payStock(server, p.id(), Resource.WEALTH, RivalActRules.routeWealth(p.citizens()));
        if (!p.wants().isEmpty()) cities.markWant(p.id(), p.wants().get(0), WorldClock.day(server));
    }

    // ---- Devout -----------------------------------------------------------------------------------------------------

    /** A Devout city's festival: held cities nearby lose loyalty, unless their holder's landmarks reach them. */
    static boolean festival(MinecraftServer server, RivalCity c) {
        for (RivalCity o : RivalCityData.get(server).all()) {
            if (o.id().equals(c.id()) || !o.dim().equals(c.dim()) || RivalCityData.get(server).isCharter(o.id())) continue;
            Optional<Town> h = holder(server, o.id());
            if (h.isEmpty()) continue;
            boolean covered = !Influence.landmarks(server, h.get()).isEmpty() && InfluenceRules.falloff(distance(o, h.get())) > 0;
            int pull = RivalActRules.festivalPull(distance(c, o), covered);
            if (pull == 0) continue;
            RivalCities.addLoyalty(server, o.id(), h.get().id(), pull, LoyaltySource.PUSHBACK, false);
            tell(server, h.get(), Notify.text("civ.rival_acts.held_festival_loses_loyalty", c.name(), o.name(), -pull).withStyle(ChatFormatting.YELLOW));
        }
        return true; // it holds its festival whether or not anyone is pulled
    }

    // ---- absorbing ---------------------------------------------------------------------------------------------------

    /** Announces absorbing the nearest free neighbour at half its strength or less; due in {@link RivalActRules#ABSORB_DAYS} days. */
    static boolean announceAbsorb(MinecraftServer server, RivalCity c, long today) {
        Data data = Data.get(server);
        List<RivalActRules.Partner<RivalCity>> near = new ArrayList<>();
        for (RivalCity o : RivalCityData.get(server).all()) {
            if (o.id().equals(c.id()) || !o.placed() || !o.dim().equals(c.dim()) || data.targeted(o.id())) continue;
            boolean takeable = free(server, o.id()) && !FreeCities.is(server, o.id()) && data.absorbedInto(o.id()).isEmpty() && Sieges.on(server, o.id()).isEmpty()
                    && RivalActRules.canAbsorb(c.strength(), o.strength(), distance(c, o));
            near.add(new RivalActRules.Partner<>(o, false, !takeable, distance(c, o)));
        }
        Optional<RivalCity> target = RivalActRules.absorbTarget(near);
        if (target.isEmpty()) return false;
        data.edit(bk -> bk.pendingTarget.put(c.id(), target.get().id()));
        data.edit(bk -> bk.pendingDue.put(c.id(), today + RivalActRules.ABSORB_DAYS));
        for (Town t : courting(server, target.get().id()))
            tell(server, t, Notify.text("civ.rival_acts.means_absorb_in_days", c.name(), target.get().name(), RivalActRules.ABSORB_DAYS, c.name()).withStyle(ChatFormatting.GOLD));
        return true;
    }

    /** On the due day the target becomes the absorber's, if it is still free and still that much weaker. */
    static void absorbDue(MinecraftServer server, RivalCity c, long today) {
        Data data = Data.get(server);
        UUID targetId = data.get().pendingTarget.get(c.id());
        if (today < data.get().pendingDue.getOrDefault(c.id(), 0L)) return;
        data.edit(bk -> bk.pendingTarget.remove(c.id()));
        data.edit(bk -> bk.pendingDue.remove(c.id()));
        Optional<RivalCity> target = RivalCityData.get(server).get(targetId);
        if (target.isEmpty() || !free(server, targetId) || Sieges.on(server, targetId).isPresent()
                || !RivalActRules.canAbsorb(c.strength(), target.get().strength(), distance(c, target.get()))) return;
        List<Town> courting = courting(server, targetId);
        data.edit(bk -> bk.absorbedBy.put(targetId, c.id()));
        data.edit(bk -> bk.partner.values().removeIf(targetId::equals));
        for (Town t : courting) {
            RivalCities.addRelation(server, c.id(), t.id(), RivalActRules.ABSORBED_COURTED, "took a city you courted");
            tell(server, t, Notify.text("civ.rival_acts.now_answers_win_comes", target.get().name(), c.name(), c.name(), target.get().name()).withStyle(ChatFormatting.RED));
        }
    }

    /** Towns courting a city: loyalty at {@link RivalActRules#COURTING} or more. */
    static List<Town> courting(MinecraftServer server, UUID city) {
        List<Town> out = new ArrayList<>();
        for (CityStanding s : RivalCityData.get(server).standingsOf(city))
            if (s.loyalty() >= RivalActRules.COURTING) TownSavedData.get(server).get(s.town()).ifPresent(out::add);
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

    static List<Town> townsKnowing(MinecraftServer server, UUID city) {
        List<Town> out = new ArrayList<>();
        for (Town t : TownSavedData.get(server).all())
            if (RivalCityData.get(server).existing(city, t.id()).map(CityStanding::met).orElse(false)) out.add(t);
        return out;
    }

    static void tell(MinecraftServer server, Town t, Component msg) {
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) dev.primordia.neoforge.util.Notify.event(p, "town", msg);
        }
    }
}
