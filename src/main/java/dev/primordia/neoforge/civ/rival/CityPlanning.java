package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.CityWards;
import dev.primordia.core.civ.IncomeTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.CityPlans;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TavernRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownStores;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What the holder of a city has had put in its wards ({@link CityPlans}). The town that decides for a city pays, its citizens
 * put up one building a day the town is played, and {@link CityLooks} shows it once the city is loaded. What stands stays
 * when the city changes hands. A city nobody has planned has nothing saved here and is just as it was.
 */
public final class CityPlanning {
    private CityPlanning() {}

    /**
     * One ward's order.
     *
     * @param kind  the building's id
     * @param ready the holder's online day it is finished; 0 for one that is
     * @param city  whether the city's own stores paid for it, as its governor's builds do, so calling it off pays the town nothing
     */
    record Order(int ward, String kind, long ready, boolean city) {
        static final Codec<Order> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "Ward", 0).forGetter(Order::ward),
                WorldCodecs.field(Codec.STRING, "Kind", "").forGetter(Order::kind),
                WorldCodecs.field(Codec.LONG, "Ready", 0L).forGetter(Order::ready),
                WorldCodecs.flag("City").forGetter(Order::city)
        ).apply(i, Order::new));

        Optional<TownBuilding> building() {
            return ward < 0 || ward >= CityPlans.WARDS ? Optional.empty() : TownBuilding.byId(kind).filter(CityPlans.BUILDS::contains);
        }
    }

    /**
     * @param orders what has been placed, finished or not
     * @param shown  what of it stands in the world
     */
    record Planned(List<Order> orders, List<Order> shown) {
        static final Planned NONE = new Planned(List.of(), List.of());
        static final Codec<Planned> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Order.CODEC.listOf(), "Orders", List.<Order>of()).forGetter(Planned::orders),
                WorldCodecs.field(Order.CODEC.listOf(), "Shown", List.<Order>of()).forGetter(Planned::shown)
        ).apply(i, Planned::new));

        Planned {
            orders = List.copyOf(orders);
            shown = List.copyOf(shown);
        }

        Planned without(int ward) {
            return new Planned(orders.stream().filter(o -> o.ward() != ward).toList(), shown);
        }

        Planned with(Order o) {
            List<Order> all = new ArrayList<>(without(o.ward()).orders());
            all.add(o);
            return new Planned(all, shown);
        }
    }

    public static final class Data extends WorldStore<Map<UUID, Planned>> {
        public static final String NAME = "primordia_city_plans";
        static final Codec<Map<UUID, Planned>> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Planned.CODEC), "Cities", Map.<UUID, Planned>of()).codec();
        public static final Kind<Map<UUID, Planned>, Data> KIND = WorldStore.kind(NAME, SaveFormats.CITY_PLANS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Planned> m) {
            super(KIND, m);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        Planned of(UUID city) {
            return get().getOrDefault(city, Planned.NONE);
        }

        void put(UUID city, Planned p) {
            if (p.equals(of(city))) return;
            if (p.equals(Planned.NONE)) remove(city);
            else update(m -> WorldCodecs.with(m, city, p));
        }

        void remove(UUID city) {
            if (get().containsKey(city)) update(m -> WorldCodecs.without(m, city));
        }
    }

    // ---- what stands --------------------------------------------------------------------------------------------------

    private static long day(MinecraftServer server, UUID city) {
        return CityLooks.decider(server, city).map(t -> TownSavedData.get(server).onlineDays(t.id())).orElse(Long.MAX_VALUE);
    }

    private static List<Order> done(MinecraftServer server, UUID city) {
        List<Order> all = Data.get(server).of(city).orders();
        if (all.isEmpty()) return all;
        long day = day(server, city);
        return all.stream().filter(o -> o.ready() <= day).toList();
    }

    private static Map<Integer, TownBuilding> map(List<Order> orders) {
        Map<Integer, TownBuilding> out = new LinkedHashMap<>();
        for (Order o : orders) o.building().ifPresent(k -> out.put(o.ward(), k));
        return out;
    }

    /** What has been placed and finished, by ward. */
    public static Map<Integer, TownBuilding> built(MinecraftServer server, UUID city) {
        return map(done(server, city));
    }

    /** Everything placed, finished or not. */
    public static Map<Integer, TownBuilding> placed(MinecraftServer server, UUID city) {
        return map(Data.get(server).of(city).orders());
    }

    /** The day each ward still being built is finished. */
    static Map<Integer, Long> pending(MinecraftServer server, UUID city) {
        Map<Integer, Long> out = new LinkedHashMap<>();
        long day = day(server, city);
        for (Order o : Data.get(server).of(city).orders()) if (o.ready() > day) out.put(o.ward(), o.ready());
        return out;
    }

    static Map<Integer, CityWards.Kind> shown(MinecraftServer server, UUID city) {
        List<Order> shown = Data.get(server).of(city).shown();
        Map<Integer, CityWards.Kind> out = CityPlans.wards(map(shown));
        for (Order o : shown) if (CityPlans.OWN.containsKey(o.kind()) && o.ward() >= 0 && o.ward() < CityPlans.WARDS) out.put(o.ward(), CityPlans.OWN.get(o.kind()));
        return out;
    }

    static Map<Integer, CityWards.Kind> standing(MinecraftServer server, UUID city) {
        Map<Integer, CityWards.Kind> out = CityPlans.wards(stands(server, city));
        out.putAll(theirs(server, city));
        return out;
    }

    /** What has been put up, and the Playhouse a town or city keeps by itself. That one counts for nothing: only a holder's plan pays. */
    private static Map<Integer, TownBuilding> stands(MinecraftServer server, UUID city) {
        Map<Integer, TownBuilding> built = built(server, city);
        tavern(server, city).ifPresent(i -> built.put(i, TownBuilding.PLAYHOUSE));
        return built;
    }

    /**
     * The wards with what the city's people put up themselves ({@link CityPlans#OWN}), once it stands as a town. Each stays where it is
     * unless the city's holder builds over it.
     */
    private static Map<Integer, CityWards.Kind> theirs(MinecraftServer server, UUID city) {
        Map<Integer, CityWards.Kind> out = new LinkedHashMap<>();
        List<CityWards.Kind> own = own(server, city);
        if (own.isEmpty()) return out;
        Map<Integer, CityWards.Kind> taken = CityPlans.wards(placed(server, city));
        tavern(server, city).ifPresent(i -> taken.put(i, CityWards.Kind.TAVERN));
        shown(server, city).forEach((i, k) -> {
            if (CityPlans.OWN.containsValue(k) && taken.putIfAbsent(i, k) == null) out.put(i, k);
        });
        for (CityWards.Kind k : CityPlans.OWN.values()) if (!out.containsValue(k)) CityPlans.spare(own, taken).ifPresent(i -> {
            taken.put(i, k);
            out.put(i, k);
        });
        return out;
    }

    /** What a town's or city's own people build in each ward; empty while it is neither. */
    private static List<CityWards.Kind> own(MinecraftServer server, UUID city) {
        RivalCityData data = RivalCityData.get(server);
        Optional<RivalCity> c = data.get(city).filter(x -> !x.castle());
        Optional<CitySize> size = c.flatMap(x -> RivalCityWorld.builtSize(data.shown(city))).map(s -> CityLooks.old(c.get(), s)).filter(s -> s != CitySize.VILLAGE);
        List<CityWards.Kind> own = new ArrayList<>();
        if (size.isPresent()) for (int i = 0; i < CityPlans.WARDS; i++) own.add(CityWards.kindOf(CityLooks.look(server, c.get(), CityDress.WARDS + i), size.get(), CityGrid.WARDS.get(i)));
        return own;
    }

    /** The ward with the city's own Playhouse ({@link TavernRules#ward}), once it stands as a town. */
    private static Optional<Integer> tavern(MinecraftServer server, UUID city) {
        List<CityWards.Kind> own = own(server, city);
        if (own.isEmpty()) return Optional.empty();
        Map<Integer, TownBuilding> placed = placed(server, city);
        // It stays where it stands: a city that takes its holder's look a building a day would move it about.
        Optional<Integer> stands = placed.containsValue(TownBuilding.PLAYHOUSE) ? Optional.empty()
                : map(Data.get(server).of(city).shown()).entrySet().stream().filter(e -> e.getValue() == TownBuilding.PLAYHOUSE && !placed.containsKey(e.getKey())).map(Map.Entry::getKey).findFirst();
        if (stands.isPresent()) return stands;
        return TavernRules.ward(own, CityPlans.wards(placed));
    }

    /** Whether the world has yet to show something. */
    static boolean waiting(MinecraftServer server, UUID city) {
        return !shown(server, city).equals(standing(server, city));
    }

    /** The world now shows what stands. */
    static void show(MinecraftServer server, UUID city) {
        Planned p = Data.get(server).of(city);
        List<Order> now = new ArrayList<>(stands(server, city).entrySet().stream().map(e -> new Order(e.getKey(), e.getValue().id, 0, false)).toList());
        theirs(server, city).forEach((i, k) -> CityPlans.OWN.forEach((id, own) -> {
            if (own == k) now.add(new Order(i, id, 0, false));
        }));
        Data.get(server).put(city, new Planned(p.orders(), now));
    }

    /** For tests: as if its builders had been. Returns the ward with the tavern. */
    public static Optional<Integer> forTestsShow(MinecraftServer server, UUID city) {
        show(server, city);
        return shownTavern(server, city);
    }

    /** The ward with a back street that stands in the world. */
    public static Optional<Integer> shownBackStreet(MinecraftServer server, UUID city) {
        return shown(server, city, CityWards.Kind.BACK_STREET);
    }

    /** The ward with something of the city's own that stands in the world. */
    public static Optional<Integer> shown(MinecraftServer server, UUID city, CityWards.Kind kind) {
        return shown(server, city).entrySet().stream().filter(e -> e.getValue() == kind).map(Map.Entry::getKey).findFirst();
    }

    /** The ward a spot, from the city's centre, is in, if that stands otherwise than the city's plan has it (tests). */
    public static Optional<Integer> forTestsPlaced(MinecraftServer server, UUID city, int x, int z) {
        return shown(server, city).keySet().stream().filter(i -> {
            CityGrid.Ward w = CityGrid.WARDS.get(i);
            return x >= w.x0() && x < w.x0() + CityGrid.WARD && z >= w.z0() && z < w.z0() + CityGrid.WARD;
        }).findFirst();
    }

    /** The ward with a tavern that stands in the world. */
    public static Optional<Integer> shownTavern(MinecraftServer server, UUID city) {
        return shown(server, city, CityWards.Kind.TAVERN);
    }

    /** The city changed hands: days are counted by another town now, so what was going up is finished. */
    static void handedOver(MinecraftServer server, UUID city) {
        Planned p = Data.get(server).of(city);
        if (!p.orders().isEmpty()) Data.get(server).put(city, new Planned(p.orders().stream().map(o -> new Order(o.ward(), o.kind(), 0, false)).toList(), p.shown()));
    }

    // ---- what it does ---------------------------------------------------------------------------------------------------

    /** The look of each piece, whether or not the city is loaded. */
    static List<CityKit.Look> looks(MinecraftServer server, RivalCity c) {
        List<CityKit.Look> out = new ArrayList<>();
        for (int i = 0; i < CityDress.PIECES; i++) out.add(CityLooks.look(server, c, i));
        return out;
    }

    private static List<CityPlans.Stands> layout(MinecraftServer server, RivalCity c, Map<Integer, TownBuilding> placed) {
        return CityPlans.layout(looks(server, c), CityLooks.old(c, c.size()), placed);
    }

    /** What the city makes a day by what stands in it. */
    static double base(MinecraftServer server, RivalCity c) {
        Map<Integer, TownBuilding> built = built(server, c.id());
        return built.isEmpty() ? IncomeTuning.now().cityLevel() * c.level() : CityPlans.base(layout(server, c, built), c.level(), c.citizens());
    }

    /** What its plan adds to its loyalty a day, or takes. */
    static int mood(MinecraftServer server, RivalCity c) {
        Map<Integer, TownBuilding> built = built(server, c.id());
        return built.isEmpty() ? 0 : CityPlans.mood(layout(server, c, Map.of()), layout(server, c, built));
    }

    /** The houses its plan adds, or takes, for the town's room for vehicles. */
    public static int homes(MinecraftServer server, RivalCity c) {
        Map<Integer, TownBuilding> built = built(server, c.id());
        return built.isEmpty() ? 0 : CityPlans.homes(layout(server, c, Map.of()), layout(server, c, built));
    }

    /** Whether a Barracks was put up there: its soldiers beat off raids as a Defend governor's do. */
    static boolean guarded(MinecraftServer server, UUID city) {
        return built(server, city).containsValue(TownBuilding.BARRACKS);
    }

    // ---- placing ----------------------------------------------------------------------------------------------------------

    /** Why this player can't put {@code kind} in a ward now, if anything. */
    static Optional<CityPlans.Refusal> refusal(ServerPlayer p, Town t, RivalCity c, int ward, TownBuilding kind) {
        MinecraftServer server = p.server;
        return CityPlans.refusal(CityLooks.decider(server, c.id()).filter(x -> x.id().equals(t.id())).isPresent(),
                Roles.may(server, t, p.getUUID(), TownRoles.Act.BUILD), Sieges.on(server, c.id()).isPresent(), CityLooks.old(c, c.size()),
                CityLooks.ruins(server, c.id()).contains(CityDress.WARDS + ward), pending(server, c.id()).containsKey(ward), placed(server, c.id()), ward, kind,
                c.level(), TownStores.affords(p, t.id(), kind.materials, kind.money()));
    }

    /** Whether some ward takes a building from this player now, whatever it costs. */
    public static boolean builds(ServerPlayer p, Town t, RivalCity c) {
        for (int ward = 0; ward < CityPlans.WARDS; ward++) if (refusal(p, t, c, ward, TownBuilding.HOUSE).filter(r -> r != CityPlans.Refusal.COST).isEmpty()) return true;
        return false;
    }

    /** Puts a building in a ward, materials from the town's stockpile and money from its fund. Returns what to tell the player. */
    public static Component place(ServerPlayer p, UUID city, int ward, TownBuilding kind) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        Optional<RivalCity> c = RivalCityData.get(p.server).get(city);
        if (t.isEmpty() || c.isEmpty() || ward < 0 || ward >= CityPlans.WARDS || !CityPlans.BUILDS.contains(kind)) return say(CityPlans.Refusal.NOT_YOURS, kind, 0);
        Optional<CityPlans.Refusal> no = refusal(p, t.get(), c.get(), ward, kind);
        if (no.isPresent()) return say(no.get(), kind, c.get().level());
        TownSavedData towns = TownSavedData.get(p.server);
        TownStores.spend(p, t.get().id(), kind.materials, kind.money(), MoneyRules.BUILDING);
        long left = order(p.server, city, ward, kind, towns.onlineDays(t.get().id()), false);
        return Notify.text("civ.planner.placed", kind.displayName, c.get().name(), left);
    }

    /** Files the order. Returns how many days it takes. */
    private static long order(MinecraftServer server, UUID city, int ward, TownBuilding kind, long today, boolean paidByCity) {
        long ready = CityPlans.ready(today, pending(server, city).values());
        Data.get(server).put(city, Data.get(server).of(city).with(new Order(ward, kind.id, ready, paidByCity)));
        return ready - today;
    }

    /** Calls off what is going up in a ward, its price back, or clears what was put there: the city's own building stands there again. */
    public static Component clear(ServerPlayer p, UUID city, int ward) {
        Optional<Town> t = Roles.townFor(p, TownRoles.Act.BUILD);
        TownBuilding kind = placed(p.server, city).get(ward);
        if (kind == null) return Notify.text("civ.planner.nothing");
        if (t.isEmpty()) return say(CityPlans.Refusal.NOT_YOU, kind, 0);
        if (CityLooks.decider(p.server, city).filter(x -> x.id().equals(t.get().id())).isEmpty()) return say(CityPlans.Refusal.NOT_YOURS, kind, 0);
        if (Sieges.on(p.server, city).isPresent()) return say(CityPlans.Refusal.SIEGE, kind, 0);
        boolean off = pending(p.server, city).containsKey(ward);
        boolean theirs = Data.get(p.server).of(city).orders().stream().anyMatch(o -> o.ward() == ward && o.city());
        Data.get(p.server).put(city, Data.get(p.server).of(city).without(ward));
        if (!off) return Notify.text("civ.planner.cleared", kind.displayName);
        if (theirs) RivalCityData.get(p.server).get(city).ifPresent(c -> RivalCityData.get(p.server).put(c.withStock(c.stock().add(Resource.MATERIALS, kind.materials)
                .add(Resource.WEALTH, dev.primordia.core.civ.rival.RivalCityRules.goods(kind.money())))));
        else TownStores.refund(p.server, t.get().id(), kind.materials, kind.money());
        return Notify.text("civ.planner.called_off", kind.displayName);
    }

    private static Component say(CityPlans.Refusal r, TownBuilding kind, int level) {
        return switch (r) {
            case COST -> Notify.text("civ.planner.no.cost", kind.materials, Money.text(kind.money()));
            case WORKS_FULL -> Notify.text("civ.planner.no.works_full", CityPlans.mostWorks(level));
            default -> Notify.text("civ.planner.no." + r.name().toLowerCase(java.util.Locale.ROOT));
        };
    }

    // ---- the screen -------------------------------------------------------------------------------------------------------

    /** The cities a town decides for, as the planner shows them. */
    public static net.minecraft.nbt.ListTag places(MinecraftServer server, Town t) {
        var out = new net.minecraft.nbt.ListTag();
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        for (UUID id : data.citiesOf(t.id())) {
            RivalCity c = data.get(id).orElse(null);
            CityStanding s = data.existing(id, t.id()).filter(CityStanding::holds).orElse(null);
            if (c == null || s == null || CityLooks.decider(server, id).filter(x -> x.id().equals(t.id())).isEmpty()) continue;
            Map<Integer, TownBuilding> placed = placed(server, id);
            Map<Integer, Long> pending = pending(server, id);
            List<Integer> ruins = CityLooks.ruins(server, id);
            var tag = new net.minecraft.nbt.CompoundTag();
            tag.putString("Id", id.toString());
            tag.putString("Name", c.name());
            tag.putString("Size", c.size().displayName);
            tag.putBoolean("Village", c.size() == dev.primordia.core.civ.CitySize.VILLAGE);
            tag.putInt("Rings", dev.primordia.core.civ.CitySize.CITY.rings);
            tag.putInt("Level", c.level());
            tag.putInt("Citizens", c.people());
            tag.putInt("Loyalty", s.loyalty());
            tag.putInt("Mood", mood(server, c));
            var h = s.held().orElseThrow();
            tag.putInt("Makes", (int) Math.round(dev.primordia.core.civ.rival.CityRuins.pay(CityLooks.standing(server, c)) * dev.primordia.core.civ.TownIncome.city(h.kind(), base(server, c), online - h.since(), 0)));
            tag.putInt("MostWorks", CityPlans.mostWorks(c.level()));
            tag.putString("Focus", Governors.governed(s, online) ? Governors.focus(s).displayName : "");
            tag.putBoolean("Builds", Governors.builds(s));
            tag.putIntArray("Ruins", ruins.stream().filter(i -> i >= CityDress.WARDS && i < CityDress.WARDS + CityPlans.WARDS).map(i -> i - CityDress.WARDS).toList());
            var stand = new net.minecraft.nbt.ListTag();
            for (CityPlans.Stands b : layout(server, c, placed))
                stand.add(dev.primordia.neoforge.civ.Planner.building(b.building(), b.ward(), placed.containsKey(b.ward()),
                        pending.containsKey(b.ward()) ? (int) (pending.get(b.ward()) - online) : 0));
            tag.put("Buildings", stand);
            out.add(tag);
        }
        return out;
    }

    // ---- the governor -----------------------------------------------------------------------------------------------------

    /** Tells the governor to place buildings by itself, or to leave them to you. */
    public static boolean toggleGovernor(ServerPlayer p, UUID city) {
        Optional<Town> t = Roles.townFor(p, TownRoles.Act.BUILD);
        if (t.isEmpty() || CityLooks.decider(p.server, city).filter(x -> x.id().equals(t.get().id())).isEmpty()) return false;
        boolean on = RivalCityData.get(p.server).existing(city, t.get().id()).map(Governors::builds).orElse(false);
        RivalCities.putProgress(p.server, city, t.get().id(), Governors.ROUTE, Governors.BUILDS, on ? 0 : 1);
        return true;
    }

    public static void forTestsGovernor(MinecraftServer server, UUID city, Town t) {
        governorBuilds(server, RivalCityData.get(server).get(city).orElseThrow(), t, RivalCityData.get(server).existing(city, t.id()).orElseThrow(), TownSavedData.get(server).onlineDays(t.id()));
    }

    /** A governor told to build places one building when the city's own stores can pay and nothing else is going up. */
    static void governorBuilds(MinecraftServer server, RivalCity c, Town t, CityStanding s, long online) {
        if (!Governors.builds(s) || !Governors.governed(s, online) || CityLooks.decider(server, c.id()).filter(x -> x.id().equals(t.id())).isEmpty()) return;
        if (!pending(server, c.id()).isEmpty() || !CityLooks.ruins(server, c.id()).isEmpty() || Sieges.on(server, c.id()).isPresent()) return;
        Optional<CityPlans.Pick> pick = CityPlans.suggest(looks(server, c), CityLooks.old(c, c.size()), placed(server, c.id()), Governors.focus(s), c.level(), c.citizens());
        if (pick.isEmpty()) return;
        TownBuilding kind = pick.get().kind();
        RivalCityData data = RivalCityData.get(server);
        var paid = data.get(c.id()).flatMap(x -> x.stock().take(Map.of(Resource.MATERIALS, (long) kind.materials, Resource.WEALTH, dev.primordia.core.civ.rival.RivalCityRules.goods(kind.money()))).map(x::withStock));
        if (paid.isEmpty()) return;
        data.put(paid.get());
        order(server, c.id(), pick.get().ward(), kind, online, true);
    }
}
