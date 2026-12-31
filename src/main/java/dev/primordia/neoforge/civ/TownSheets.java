package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.civ.TownIncome;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.folk.Trade;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.sheet.LoopStep;
import dev.primordia.core.civ.sheet.Security;
import dev.primordia.core.civ.sheet.SheetRow;
import dev.primordia.core.civ.sheet.SheetRow.Cause;
import dev.primordia.core.civ.sheet.SheetRules;
import dev.primordia.core.civ.sheet.StandingWork;
import dev.primordia.core.civ.sheet.TownSheet;
import dev.primordia.core.civ.Wellsprings;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.WayIn;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.CitySheets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.Races;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.WaysIn;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.Defences;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.Payroll;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.JobToday;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import dev.primordia.neoforge.tribe.Alliances;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The sheet of a player's town (docs/town-sheet.md): its people, food, loyalty, security and militia, what each does by the next dawn and why, and
 * what its builders do with nothing to build. The rules are in {@code core.civ.sheet}; {@link CitySheets} does the same for the cities.
 */
public final class TownSheets {
    private TownSheets() {}

    /** The jobs that bring food. */
    private static final List<String> FOOD_JOBS = List.of(Roles.GATHERER, Roles.HUNTER, JobCatalogue.FISHER);

    /**
     * Server to client: open a sheet, or show the open one anew. {@code hall} is what the Hall knows, for the player's own town and the cities they
     * look at from there; empty for a city looked up elsewhere.
     */
    public record Show(Optional<OpenTownHallPayload> hall, CompoundTag sheet) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_sheet"));
        public static final StreamCodec<FriendlyByteBuf, Show> STREAM_CODEC = StreamCodec.of((b, m) -> {
            b.writeOptional(m.hall, OpenTownHallPayload.STREAM_CODEC);
            b.writeNbt(m.sheet);
        }, b -> new Show(b.readOptional(OpenTownHallPayload.STREAM_CODEC), b.readNbt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void payloads(PayloadRegistrar r) {
        r.playToClient(Show.TYPE, Show.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.TownSheetScreen.open(msg)));
    }

    // ---- security ----------------------------------------------------------------------------------------------------

    /** Guards at home with a post on the town's land, and the rest of those at home who can fight. Those out with a party aren't at home. */
    private record Guards(int posted, int others) {}

    private static Guards guards(MinecraftServer server, Town t) {
        int all = Garrisons.guards(server, t.id()), posted = Math.min(all, GuardPosts.manned(server, t, new Claimant(Claimant.SETTLEMENT, t.id())));
        return new Guards(posted, all - posted);
    }

    private static int citizens(MinecraftServer server, UUID town) {
        return TribeSavedData.get(server).get(town).map(Tribe::population).orElse(0);
    }

    private static double target(MinecraftServer server, Town t) {
        Guards g = guards(server, t);
        return Security.target(g.posted(), g.others(), citizens(server, t.id()));
    }

    /** How safe a town is now, 0 to 100. */
    public static double security(MinecraftServer server, Town t) {
        return TownSavedData.get(server).sheet(t.id()).security(target(server, t));
    }

    // ---- what builders do with nothing to build ----------------------------------------------------------------------

    /** A town's builders while nothing is to be built: none as soon as there is. */
    public static int idle(MinecraftServer server, UUID town) {
        if (!WorkData.get(server).board().open(Owner.settlement(town)).isEmpty() || TownSavedData.get(server).buildings(town).stream().anyMatch(b -> !b.done())) return 0;
        return TribeSavedData.get(server).get(town).map(t -> (int) t.members().stream().filter(m -> m.role().equals(Roles.BUILDER)).count()).orElse(0);
    }

    /** What they add of this work now: nothing when the town picked another. */
    public static int gives(MinecraftServer server, Town t, StandingWork work) {
        return TownSavedData.get(server).sheet(t.id()).work() == work ? work.gives(idle(server, t.id())) : 0;
    }

    /** Picks what they do. Returns whether this player may. */
    public static boolean pick(ServerPlayer p, Town t, StandingWork work) {
        if (!dev.primordia.neoforge.civ.Roles.check(p, t, TownRoles.Act.BUILD)) return false;
        TownSavedData data = TownSavedData.get(p.server);
        data.putSheet(t.id(), data.sheet(t.id()).withWork(work));
        return true;
    }

    // ---- the dawn ----------------------------------------------------------------------------------------------------

    /** The dawn of a town's online day, before anybody eats: idle builders' work comes in, and security moves. Public for tests. */
    public static void dawn(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        int fields = gives(server, t, StandingWork.FIELDS), coin = gives(server, t, StandingWork.COIN);
        if (fields > 0) Tribes.storeFood(server, t.id(), fields);
        if (coin > 0) Money.earnFund(server, t.id(), CivTuning.money(coin), MoneyRules.STANDING);
        Map<String, Integer> brought = new LinkedHashMap<>();
        for (String job : FOOD_JOBS) {
            int n = JobToday.yesterday(server, t.id(), job);
            if (n > 0) brought.put(job, n);
        }
        data.putSheet(t.id(), data.sheet(t.id()).dawn(target(server, t), brought));
    }

    // ---- the sheet ---------------------------------------------------------------------------------------------------

    /** Opens the sheet of the town whose Hall this is, or of the city {@code place}. */
    static void open(ServerPlayer p, OpenTownHallPayload hall, Town t, String place) {
        CompoundTag sheet = place.isEmpty() ? null : city(p, t, place).orElse(null);
        Net.send(p, new Show(Optional.of(hall), sheet == null ? view(p, t) : sheet));
    }

    /** Opens the page of the town's goods: its sheet, and where in town each good is ({@code TownGoodsScreen}). */
    static void openGoods(ServerPlayer p, OpenTownHallPayload hall, Town t) {
        CompoundTag sheet = view(p, t);
        sheet.put("Goods", goodSites(p.serverLevel(), t));
        Net.send(p, new Show(Optional.of(hall), sheet));
    }

    /**
     * The place in town that each good hangs over, by its id: the Granary or the Market, the Town Chest and the Works nearest the Hall. One without a
     * place is left out. Public for tests.
     */
    public static CompoundTag goodSites(ServerLevel level, Town t) {
        MinecraftServer server = level.getServer();
        CompoundTag c = new CompoundTag();
        site(server, t, TownBuilding.GRANARY).or(() -> site(server, t, TownBuilding.MARKET)).ifPresent(p -> c.putLong(Resource.FOOD.id(), p.asLong()));
        chest(level, t).ifPresent(p -> c.putLong(TownGoods.name(Resource.MATERIALS), p.asLong()));
        site(server, t, TownBuilding.WORKS).ifPresent(p -> c.putLong(TownGoods.name(Resource.WEALTH), p.asLong()));
        return c;
    }

    /** How many chunks round the Hall a Town Chest is looked for in: about as far as its page can show. */
    private static final int CHEST_CHUNKS = 3;

    /** The Town Chest nearest the Hall that stands on the town's land, among the land that is loaded. */
    private static Optional<BlockPos> chest(ServerLevel level, Town t) {
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        List<BlockPos> all = new ArrayList<>();
        for (int x = -CHEST_CHUNKS; x <= CHEST_CHUNKS; x++) for (int z = -CHEST_CHUNKS; z <= CHEST_CHUNKS; z++) {
            var chunk = level.getChunkSource().getChunkNow((hall.getX() >> 4) + x, (hall.getZ() >> 4) + z);
            if (chunk != null) chunk.getBlockEntities().forEach((at, what) -> { if (what instanceof TownChestBlockEntity) all.add(at.immutable()); });
        }
        return all.stream().sorted(Comparator.comparingDouble(q -> q.distSqr(hall)))
                .filter(q -> TownChests.townAt(level.getServer(), level, q).filter(o -> o.id().equals(t.id())).isPresent()).findFirst();
    }

    /** Opens the sheet of a city a town has met, from wherever the player reads about it. */
    public static boolean openCity(ServerPlayer p, Town t, String place) {
        Optional<CompoundTag> sheet = city(p, t, place);
        sheet.ifPresent(s -> Net.send(p, new Show(Optional.empty(), s)));
        return sheet.isPresent();
    }

    private static Optional<CompoundTag> city(ServerPlayer p, Town t, String place) {
        try {
            return CitySheets.view(p, t, UUID.fromString(place));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** The four rows of a town. Public for tests. */
    public static List<SheetTags.Shown> rows(MinecraftServer server, Town t) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElse(null);
        if (tribe == null) return List.of();
        List<SheetTags.Shown> out = new ArrayList<>();
        int eaters = Math.max(0, tribe.population() - Townsfolk.fed(server, tribe)), troops = Garrisons.of(server, t.id()).roster().size();
        double loyalty = Moods.of(server, t.id()).mood(), then = Moods.enabled() ? Moods.tomorrow(server, t) : loyalty;
        TownMood.Band band = Moods.enabled() ? TownMood.band(loyalty) : TownMood.Band.CONTENT;

        boolean hungry = SheetRules.dry(tribe.food(), eaters) && tribe.starvingDays() + 1 >= TribeRules.STARVING_DAYS_TO_LEAVE;
        int cap = tribe.cap(Tribes.maxMembers(server, t.id()));
        SheetRow people = SheetRules.people(tribe.population(), Townsfolk.of(server, t.id()).coming(), Arrivals.stop(server, t), Arrivals.places(server, t), band,
                Arrivals.comfortable(server, t.id()), hungry);
        out.add(new SheetTags.Shown(people, cap, people.change() > 0 ? "people.come" : people.change() < 0 ? "people.leave" : "people.room",
                people.change() == 0 ? Math.max(0, cap - tribe.population()) : (int) Math.abs(people.change()), "people", 0));

        SheetRow food = SheetRules.food(tribe.food(), Tribes.foodCap(server, tribe), food(server, t), eaters, troops, Garrisons.of(server, t.id()).jail().size(), dev.primordia.neoforge.civ.war.Armies.out(server, t.id()));
        int days = (int) Math.min(99, Moods.foodDays(server, t));
        out.add(new SheetTags.Shown(food, Tribes.foodCap(server, tribe), "food.days", days, "food", TribeRules.STARVING_DAYS_TO_LEAVE));

        if (Moods.enabled()) out.add(new SheetTags.Shown(SheetRules.loyalty(loyalty, then, Moods.rows(server, t)), 100, "loyalty." + band.id(), 0, "loyalty", 0));

        Defences.town(server, t.id()).ifPresent(d -> out.add(new SheetTags.Shown(SheetRules.defenders(d), 0,
                Defences.holds(server, t.id()).map(h -> h ? "defenders.hold" : "defenders.fall").orElse("defenders.quiet"), 0, "defenders", 0)));
        return out;
    }

    /** What comes into the store on a day like the last one, by where it is from. */
    private static Map<String, Integer> food(MinecraftServer server, Town t) {
        Map<String, Integer> last = TownSavedData.get(server).sheet(t.id()).food(), in = new LinkedHashMap<>();
        // The day before says what a whole day brings. The first day there is only what came so far.
        for (String job : FOOD_JOBS) in.put(job, last.isEmpty() ? JobToday.of(server, t.id(), job) : last.getOrDefault(job, 0));
        in.put("fields", gives(server, t, StandingWork.FIELDS));
        in.put("posts", TownSavedData.get(server).posts(t.id()).isEmpty() ? 0 : ClaimPosts.day(server, t).yields().getOrDefault(Resource.FOOD, 0));
        int friends = 0;
        for (RivalTribe r : Rivals.of(server, t.id())) if (r.won()) friends += r.routeFoodPerDay() + (Alliances.isAlly(server, r) ? r.friendGiftFood() : 0);
        in.put("friends", friends);
        return in;
    }

    /** What the next dawn does to the fund, by what it is from. Crates, chests and deals come on top. */
    private static List<Cause> money(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        List<TownBuilding.Placed> placed = data.buildings(t.id());
        int rings = Towns.size(server, t).rings;
        double pay = Moods.payAtDawn(server, t.id());
        List<Cause> out = new ArrayList<>();
        double hero = 1 + Heroes.income(server, t, t.id()); // as at dawn (Moods.dawn)
        add(out, "works", (int) Math.round(hero * TownIncome.paid(TownIncome.works(placed, rings, citizens(server, t.id()), TownWards.of(server, t.id())), pay)));
        add(out, "trade", (int) Math.round(hero * TownIncome.paid(TownIncome.trade(placed, rings), pay)) + Trade.STALL_MONEY * Townsfolk.times(server, t.id(), Trade.STALL));
        add(out, "cities", TownIncome.paid(RivalCities.pay(server, t), Moods.payWithoutParty(server, t)));
        add(out, "coin", CivTuning.money(gives(server, t, StandingWork.COIN)));
        add(out, "wages", -Payroll.tomorrow(server, t));
        if (!data.posts(t.id()).isEmpty()) add(out, "posts", -CivTuning.money(ClaimPosts.day(server, t).upkeep()));
        add(out, "vehicles", -CivTuning.money(VehicleSavedData.get(server).fleet(t.id()).size() * VehicleRules.UPKEEP_MONEY));
        return out;
    }

    /** What of it is in the fund before the wages are paid: all that comes in but the Market stalls' money, which comes after them. */
    public static int beforeWages(MinecraftServer server, Town t) {
        double in = money(server, t).stream().mapToDouble(Cause::n).filter(n -> n > 0).sum();
        return (int) in - Trade.STALL_MONEY * Townsfolk.times(server, t.id(), Trade.STALL);
    }

    private static void add(List<Cause> out, String key, double n) {
        if (n != 0) out.add(Cause.of(key, n));
    }

    /** The place in town that each number hangs over: the building nearest the Hall that it is about. A number without one is left out. */
    private static CompoundTag sites(MinecraftServer server, Town t) {
        CompoundTag c = new CompoundTag();
        site(server, t, TownBuilding.HOUSE).ifPresent(p -> c.putLong(SheetRow.Kind.PEOPLE.name(), p.asLong()));
        site(server, t, TownBuilding.GRANARY).or(() -> site(server, t, TownBuilding.MARKET)).ifPresent(p -> c.putLong(SheetRow.Kind.FOOD.name(), p.asLong()));
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        GuardPosts.Data.get(server).of(t.id()).stream().filter(p -> p.dim().equals(t.hall().dim())).map(GuardPosts.Post::pos).min(Comparator.comparingDouble(p -> p.distSqr(hall)))
                .or(() -> site(server, t, TownBuilding.WATCHTOWER)).or(() -> site(server, t, TownBuilding.BARRACKS)).ifPresent(p -> c.putLong(SheetRow.Kind.DEFENDERS.name(), p.asLong()));
        site(server, t, TownBuilding.WORKS).ifPresent(p -> c.putLong(LoopStep.INCOME.name(), p.asLong()));
        site(server, t, TownBuilding.WORKSHOP).ifPresent(p -> c.putLong(LoopStep.BUILD.name(), p.asLong()));
        return c;
    }

    private static Optional<BlockPos> site(MinecraftServer server, Town t, TownBuilding kind) {
        int half = CityPlan.PLOT / 2;
        return TownSavedData.get(server).buildings(t.id()).stream().filter(b -> b.kind() == kind && b.done())
                .min(Comparator.comparingInt(b -> Math.abs(b.plot().minX() + half) + Math.abs(b.plot().minZ() + half)))
                .map(b -> new BlockPos(t.hall().x() + b.plot().minX() + half, Arrivals.door(server, t, b).getY(), t.hall().z() + b.plot().minZ() + half));
    }

    /**
     * The four steps along the bottom of the town's screen ({@link LoopStep}): what each says, the city to work on, the step that needs the
     * player most, and what threatens the town. Public for tests.
     */
    public static CompoundTag loop(MinecraftServer server, Town t) {
        CompoundTag c = new CompoundTag();
        TownSavedData data = TownSavedData.get(server);
        int springs = 0;
        boolean known = false;
        for (Wellsprings.Site s : WellspringWorld.Data.get(server).all()) {
            if (s.state() == Wellsprings.State.TOWN && t.id().equals(s.who())) springs++;
            else if (s.dim().equals(t.hall().dim()) && s.distanceTo(t.hall().x(), t.hall().z()) <= Wellsprings.REACH) known = true;
        }
        int pays = springs == 0 || data.posts(t.id()).isEmpty() ? 0 : RivalCityRules.worth(ClaimPosts.day(server, t).yields().getOrDefault(Resource.WEALTH, 0));
        int works = (int) data.buildings(t.id()).stream().filter(b -> b.kind() == TownBuilding.WORKS && b.done()).count();
        List<Cause> money = money(server, t);
        double day = money.stream().mapToDouble(Cause::n).sum(), made = money.stream().filter(m -> m.key().equals("works")).mapToDouble(Cause::n).sum();
        // Kinds it may have none of, such as what flies before it can build that, are left out.
        CompoundTag kinds = new CompoundTag();
        int have = 0, room = 0;
        for (var k : Vehicles.limits(server, t.id()).entrySet()) if (k.getValue().most() != 0 || k.getValue().have() > 0) {
            kinds.putIntArray(k.getKey().name(), new int[]{k.getValue().have(), k.getValue().most()});
            have += k.getValue().have();
            room = room < 0 || k.getValue().most() < 0 ? -1 : room + k.getValue().most();
        }
        int all = dev.primordia.core.civ.vehicle.FleetTuning.now().most(); // of all kinds together
        if (room > all) room = all;
        var count = Spire.count(server, t);
        var target = Towns.workOn(server, t);
        boolean met = target.flatMap(x -> RivalCityData.get(server).existing(x.id(), t.id())).map(s -> s.met()).orElse(false);
        Map<Bar, WayIn> ways = met ? WaysIn.of(server, target.get().id(), t.id()) : Map.of();
        LoopStep.Facts f = new LoopStep.Facts(springs, known, works, day, data.buildings(t.id()).stream().anyMatch(b -> b.kind() == TownBuilding.WORKSHOP && b.done()),
                have, room, count.banners(), count.need(), target.isPresent(), met, way(ways));
        c.putInt("Springs", springs);
        c.putInt("SpringPays", pays);
        c.putInt("Works", works);
        c.putInt("WorksPay", (int) made);
        c.putInt("Vehicles", f.vehicles());
        c.putInt("Room", f.room());
        c.put("Kinds", kinds);
        c.putInt("Held", f.held());
        c.putInt("Cities", f.cities());
        c.putString("Next", LoopStep.next(f).name());
        for (LoopStep s : LoopStep.values()) c.putString("Say" + s.name(), s.advice(f));
        target.ifPresent(x -> {
            c.putString("City", x.name());
            if (!met) return; // its place is a secret until somebody has been there
            c.putString("CityId", x.id().toString());
            c.putLong("CityAt", new BlockPos(x.x(), x.y(), x.z()).asLong());
            c.putString("CityDim", x.dim());
            CompoundTag doors = new CompoundTag();
            ways.forEach((b, w) -> doors.putString(low(b), low(w)));
            c.put("Ways", doors);
        });
        TownRaids.due(server, t).ifPresent(r -> c.putString("Raid", r));
        threat(server, t).ifPresent(r -> {
            c.putString("Rival", r.who());
            c.putString("RivalBar", low(r.bar()));
            c.putString("RivalAt", r.city());
        });
        return c;
    }

    /** The most open way into a city as {@link LoopStep.Facts} names it, Force before Influence before Trade among equals. */
    private static String way(Map<Bar, WayIn> ways) {
        for (WayIn w : List.of(WayIn.OPEN, WayIn.HALF)) for (Bar b : List.of(Bar.FORCE, Bar.SWAY, Bar.TRADE)) if (ways.get(b) == w) return low(b) + "." + low(w);
        return LoopStep.NO_WAY;
    }

    private static String low(Enum<?> e) { return e.name().toLowerCase(java.util.Locale.ROOT); }

    /** Points of 100 from which somebody else's lead at a city the town holds is worth a warning. */
    private static final int THREAT = 20;

    private record Threat(String who, Bar bar, String city, int points) {}

    /** Who is closest to taking a city this town holds, and by which way. */
    private static Optional<Threat> threat(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<Threat> all = new ArrayList<>();
        for (UUID id : data.citiesOf(t.id())) if (data.existing(id, t.id()).map(CityStanding::holds).orElse(false)) data.get(id).ifPresent(c -> data.race(id).leads().forEach((bar, lead) -> {
            if (lead.points() >= THREAT && !lead.who().equals(t.id())) Races.name(server, lead.who()).ifPresent(n -> all.add(new Threat(n, bar, c.name(), lead.points())));
        }));
        return all.stream().max(java.util.Comparator.comparingInt(Threat::points));
    }

    /** Everything the sheet of the player's own town shows. Public for tests. */
    public static CompoundTag view(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        TownSavedData data = TownSavedData.get(server);
        CompoundTag c = new CompoundTag();
        c.putString("Id", "");
        c.putString("Name", t.name());
        c.putString("Kind", "town");
        c.put("Places", places(server, t));
        c.put("Rows", SheetTags.rows(rows(server, t)));
        c.put("Sites", sites(server, t));
        c.putInt("Fund", Money.fund(server, t.id()));
        c.put("Money", SheetTags.causes(money(server, t)));
        c.put("Loop", loop(server, t));
        TownWalk.tell(p, c);
        c.putBoolean("May", dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), TownRoles.Act.BUILD));
        c.putBoolean("Leads", t.leader().equals(p.getUUID()));
        c.putBoolean("Reshape", TownGroundLayer.asks(p.server, t));
        c.putInt("Colour", Garrisons.colour(server, t));
        c.put("Governor", governor(p, t, t.id(), true));
        Garrisons.leader(server, t.id()).flatMap(id -> Tribes.level(server, t.id()).map(l -> l.getEntity(id))).filter(CreatureEntity.class::isInstance).map(CreatureEntity.class::cast)
                .ifPresent(m -> c.put("Marshal", SheetTags.person(m.getName().getString(), m.genome())));
        c.putString("Work", data.sheet(t.id()).work().id());
        c.putInt("Idle", idle(server, t.id()));
        c.putInt("Builders", TribeSavedData.get(server).get(t.id()).map(x -> (int) x.members().stream().filter(m -> m.role().equals(Roles.BUILDER)).count()).orElse(0));
        List<TownBuilding.Placed> rising = data.buildings(t.id()).stream().filter(b -> !b.done()).toList();
        c.putInt("Rising", rising.size());
        c.putInt("Planned", TownDrafts.of(server, t.id()).entries().size());
        if (!rising.isEmpty()) {
            TownBuilding.Placed b = rising.get(0);
            c.putString("Building", b.kind().displayName);
            c.putString("Effect", b.kind().effect);
            Optional<WorkOrder> o = WorkData.get(server).board().get(b.order());
            c.putDouble("Progress", o.flatMap(x -> Blueprints.get(x.blueprint()).map(bp -> x.progress(Building.steps(bp, x.turns()).size()))).orElse(0.0));
            c.putString("Waits", o.filter(x -> x.status() == WorkOrder.Status.WAITING).map(WorkOrder::waitingFor).orElse(""));
        }
        return c;
    }

    /**
     * The hero who governs a place, the town by its own id or a city it holds, what they give it, and whether this player could pick another.
     * In a city in unrest they give nothing yet: {@code calm} is false.
     */
    public static CompoundTag governor(ServerPlayer p, Town t, UUID place, boolean calm) {
        var who = Heroes.governorOf(p.server, t, place);
        CompoundTag c = SheetTags.person(who.map(Heroes.Governor::name).orElse(""), who.flatMap(Heroes.Governor::body));
        c.putUUID("Place", place);
        c.putInt("Loyalty", calm ? Heroes.loyalty(p.server, t, place) : 0);
        c.putInt("Income", calm ? (int) Math.round(100 * Heroes.income(p.server, t, place)) : 0);
        c.putBoolean("Calm", calm);
        c.putBoolean("May", dev.primordia.neoforge.civ.Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD));
        c.putBoolean("Heroes", !Heroes.owned(p.server, p.getUUID()).isEmpty());
        return c;
    }

    /** The town and the cities it holds, in the order the arrows go. */
    public static ListTag places(MinecraftServer server, Town t) {
        ListTag l = new ListTag();
        CompoundTag own = new CompoundTag();
        own.putString("Id", "");
        own.putString("Name", t.name());
        l.add(own);
        for (var h : dev.primordia.neoforge.civ.rival.Governors.ledger(server, t)) {
            CompoundTag c = new CompoundTag();
            c.putString("Id", h.id());
            c.putString("Name", h.name());
            l.add(c);
        }
        return l;
    }
}
