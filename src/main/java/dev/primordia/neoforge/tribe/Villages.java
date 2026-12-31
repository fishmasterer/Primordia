package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.RivalsConfig;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.EarlyCities;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.TribeCarts;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.SharedTestWorld;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * The tribes that belong to rival cities (docs/villages.md, {@link VillageRules}). Each is an ordinary free tribe
 * ({@link RivalTribe#isFree}); which city it belongs to is kept here, so whoever holds the city has its tribes too. They feed it, send
 * it goods and give its garrison recruits.
 */
public final class Villages {
    private Villages() {}

    /** World data {@code primordia_villages}. */
    public static final class Data extends WorldStore<VillageRules.State> {
        public static final String NAME = "primordia_villages";
        private static final Codec<VillageRules.Village> VILLAGE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Tribe").forGetter(VillageRules.Village::tribe),
                WorldCodecs.UUID.fieldOf("City").forGetter(VillageRules.Village::city),
                Codec.STRING.fieldOf("Good").forGetter(VillageRules.Village::good),
                WorldCodecs.field(Codec.LONG, "Carted", 0L).forGetter(VillageRules.Village::carted),
                WorldCodecs.field(Codec.LONG, "Raided", -1L).forGetter(VillageRules.Village::raided),
                WorldCodecs.flag("Lost").forGetter(VillageRules.Village::lost)
        ).apply(i, VillageRules.Village::new));
        static final Codec<VillageRules.State> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(VILLAGE, () -> SaveBackups.unreadable(NAME)), "Villages", List.<VillageRules.Village>of()).forGetter(VillageRules.State::villages),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT), "Places", Map.<UUID, Integer>of()).forGetter(VillageRules.State::places)
        ).apply(i, VillageRules.State::new));
        public static final Kind<VillageRules.State, Data> KIND = WorldStore.kind(NAME, SaveFormats.VILLAGES, CODEC, () -> VillageRules.State.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(VillageRules.State s) {
            super(KIND, s);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    static void register() {
        WorldClock.every(200, Villages::ensure);
        WorldClock.every(200, Villages::carts);
        VillageRaids.register();
    }

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.RIVALS) && PrimordiaConfig.get(PrimordiaConfig.VILLAGES);
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    public static VillageRules.State state(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** The city a tribe belongs to, if any. */
    public static Optional<RivalCity> city(MinecraftServer server, UUID tribe) {
        return state(server).of(tribe).flatMap(v -> RivalCityData.get(server).get(v.city()));
    }

    /** The tribes that belong to a city. */
    public static List<RivalTribe> of(MinecraftServer server, UUID city) {
        RivalSavedData tribes = RivalSavedData.get(server);
        return state(server).in(city).stream().map(v -> tribes.get(v.tribe())).flatMap(Optional::stream).toList();
    }

    /** Free tribes of the land that belong to nobody: only those are taken on as a new tribe's rivals, or lend robbers their name. */
    public static List<RivalTribe> onTheirOwn(MinecraftServer server) {
        VillageRules.State s = state(server);
        return RivalSavedData.get(server).free().stream().filter(r -> r.dwelling().buildable() && s.of(r.id()).isEmpty()).toList();
    }

    /** Whether a tribe has food, goods and recruits to give. */
    public static boolean gives(MinecraftServer server, RivalTribe r) {
        return VillageRules.gives(r.totemStanding(), r.members(), r.size()) && mends(server, r.id()) == 0;
    }

    /** Days until a raided tribe has mended: 0 for one that nobody raided lately. */
    public static int mends(MinecraftServer server, UUID tribe) {
        return state(server).of(tribe).map(v -> v.mends(WorldClock.day(server))).orElse(0);
    }

    /** What raids on its tribes take off a city's security, {@code later} days from now. */
    public static int unsafe(MinecraftServer server, UUID city, int later) {
        long day = WorldClock.day(server) + later;
        return enabled() ? state(server).in(city).stream().mapToInt(v -> VillageRules.unsafe(v.mends(day))).sum() : 0;
    }

    /** Raiders have had it all: it gives nothing until it has mended, and some of its people go for good. How many. */
    public static int raided(MinecraftServer server, UUID tribe) {
        Data.get(server).update(s -> s.of(tribe).map(v -> s.with(v.raidedOn(WorldClock.day(server)))).orElse(s));
        RivalTribe r = RivalSavedData.get(server).get(tribe).orElse(null);
        if (r == null || !r.isFree()) return 0;
        RivalTribe left = r.freeShrunk(VillageRules.raided(r.size()));
        RivalSavedData.get(server).put(left);
        dev.primordia.neoforge.civ.rival.RealmBench.note("people left raided tribes", r.size() - left.size());
        return r.size() - left.size();
    }

    /** The crates a tribe sends at a time. */
    public static int crates(RivalTribe r) {
        return VillageRules.crates(r.size());
    }

    /** Somebody helped it build up again: it has mended sooner, and one of those who left comes back. */
    public static void helped(MinecraftServer server, UUID tribe) {
        long day = WorldClock.day(server);
        if (mends(server, tribe) > VillageRules.HELPED) RivalSavedData.get(server).get(tribe).filter(r -> r.isFree() && r.size() < VillageRules.MOST).ifPresent(r -> RivalSavedData.get(server).put(r.freeGrown()));
        Data.get(server).update(s -> s.of(tribe).filter(v -> v.mends(day) > VillageRules.HELPED)
                .map(v -> s.with(v.raidedOn(Math.max(0, day + VillageRules.helped(v.mends(day)) - VillageRules.MENDS)))).orElse(s));
    }

    /** Whether what a tribe brings gets to its city: it has something to give, and its last cart wasn't taken on the way. */
    private static boolean brings(MinecraftServer server, RivalTribe r) {
        return gives(server, r) && !state(server).of(r.id()).map(VillageRules.Village::lost).orElse(false);
    }

    /** A tribe's cart has come in, or was taken on the way: then nothing of its food reaches the city until another gets through. */
    public static void cart(MinecraftServer server, UUID tribe, boolean lost) {
        Data.get(server).update(s -> s.of(tribe).filter(v -> v.lost() != lost).map(v -> s.with(v.withLost(lost))).orElse(s));
    }

    /** How much of what its tribes should bring reaches a city, 0 to 1. */
    public static double share(MinecraftServer server, UUID city) {
        if (!enabled()) return 1;
        List<RivalTribe> all = of(server, city);
        return VillageRules.share(state(server).places().getOrDefault(city, 0), all.size(), all.stream().filter(r -> brings(server, r)).mapToDouble(r -> VillageRules.food(r.size())).sum());
    }

    /** The same if none of them gave anything: what it makes up for by itself. */
    public static double own(MinecraftServer server, UUID city) {
        return enabled() ? VillageRules.share(state(server).places().getOrDefault(city, 0), of(server, city).size(), 0) : 1;
    }

    /** The good a tribe makes for its city. */
    public static Optional<String> good(MinecraftServer server, UUID tribe) {
        return state(server).of(tribe).map(VillageRules.Village::good);
    }

    // ---- where they stand -------------------------------------------------------------------------------------------

    /** Finds the tribes of one city that has had none looked for yet: one city at a time, so no tick carries them all. */
    static void ensure(MinecraftServer server) {
        if (!enabled() || SharedTestWorld.is(server)) return; // camps would land on other tests
        VillageRules.State s = state(server);
        RivalCityData cities = RivalCityData.get(server);
        for (RivalCity c : cities.places())
            if (!s.places().containsKey(c.id()) && !cities.isCharter(c.id()) && c.dwelling().buildable()) { // no land round one of the sea or the caves
                settle(server, c);
                return;
            }
    }

    private static void settle(MinecraftServer server, RivalCity c) {
        ServerLevel level = RivalCities.level(server, c.dim()).orElse(null);
        int places = c.castle() ? VillageRules.CASTLE : VillageRules.count(c.ringLevel()), further = further(server, c);
        List<VillageRules.Village> found = new ArrayList<>();
        if (level != null && level == server.overworld()) {
            EarlyPeoples.Made made = new EarlyPeoples.Made(server);
            long seed = c.id().getMostSignificantBits() ^ 0x56494C4C41474553L;
            for (int place = 0; place < places; place++)
                for (int n = 0; n < VillageRules.TRIES; n++) {
                    int[] at = VillageRules.spot(seed, place, places, n, c.x(), c.z(), further);
                    if (!mayStand(server, c, null, at[0], at[1]) || made.near(at[0], at[1], CampPlan.REACH + 16) || EarlyCities.villageMayStart(level, at[0], at[1])
                            || !Rivals.dry(level, at[0], at[1])) continue;
                    found.add(settle(server, level, c, seed + 1 + place, at));
                    break;
                }
        }
        Data.get(server).update(s -> s.settled(c.id(), places, found));
    }

    private static VillageRules.Village settle(MinecraftServer server, ServerLevel level, RivalCity c, long seed, int[] at) {
        RivalTribe r = EarlyPeoples.create(level, seed, new RivalRules.Spot(at[0], at[1]), VillageRules.size(c.ringLevel(), seed), new HashSet<>(),
                RivalCityRules.name(seed) + " Tribe");
        RivalSavedData.get(server).put(r);
        List<String> land = RivalCities.local(level.getUncachedNoiseBiome(at[0] >> 2, level.getSeaLevel() >> 2, at[1] >> 2));
        return new VillageRules.Village(r.id(), c.id(), VillageRules.good(seed, land), WorldClock.day(server), -1);
    }

    /** Whether a city's tribe may have its camp here, for all that others have near: {@code self} is one that moves. */
    static boolean mayStand(MinecraftServer server, RivalCity c, UUID self, int x, int z) {
        List<int[]> cities = new ArrayList<>(), camps = new ArrayList<>(), halls = new ArrayList<>(), totems = new ArrayList<>();
        for (RivalCity o : RivalCityData.get(server).places()) if (o.dim().equals(c.dim())) cities.add(new int[]{o.x(), o.z()});
        for (RivalTribe r : RivalSavedData.get(server).all()) if (r.camp().dim().equals(c.dim()) && !r.id().equals(self)) camps.add(new int[]{r.camp().x(), r.camp().z()});
        for (Town t : TownSavedData.get(server).all()) if (t.hall() != null && t.hall().dim().equals(c.dim())) halls.add(new int[]{t.hall().x(), t.hall().z()});
        for (var nest : NestLedger.all(server)) if (nest.dimension().location().toString().equals(c.dim())) halls.add(new int[]{nest.pos().getX(), nest.pos().getZ()});
        for (Tribe t : TribeSavedData.get(server).all()) if (t.totem().dim().equals(c.dim())) totems.add(new int[]{t.totem().x(), t.totem().z()});
        return VillageRules.fits(x, z, c.x(), c.z(), further(server, c), cities, camps, halls, totems)
                && Tribes.reservedBy(server, ChunkRef.ofBlock(c.dim(), x, z)).filter(o -> !o.id().equals(self)).isEmpty();
    }

    /** The ring round its city that a tribe's camp stands in, for one that has to move. */
    static RivalsConfig ring(MinecraftServer server, RivalCity c) {
        return new RivalsConfig(1, List.of(VillageRules.MOST), 1, VillageRules.FROM + further(server, c), VillageRules.TO + further(server, c), 1);
    }

    private static int further(MinecraftServer server, RivalCity c) {
        return VillageRules.further(RivalCityData.get(server).half(c));
    }

    /** Whether a city that is looking for a place would stand too near a camp that belongs to another. */
    public static boolean near(MinecraftServer server, String dim, int x, int z) {
        VillageRules.State s = state(server);
        RivalSavedData tribes = RivalSavedData.get(server);
        for (VillageRules.Village v : s.villages()) {
            Tribe.Totem at = tribes.get(v.tribe()).map(RivalTribe::camp).orElse(null);
            if (at != null && at.dim().equals(dim) && Math.hypot(at.x() - x, at.z() - z) < VillageRules.FROM_CITY) return true;
        }
        return false;
    }

    /** A city is gone. Its tribes that stand are on their own from now, and those that were never built are gone with it. */
    public static void forget(MinecraftServer server, UUID city) {
        for (RivalTribe r : of(server, city)) {
            Pledges.forget(server, r.id());
            if (!r.placed()) RivalSavedData.get(server).remove(r.id());
        }
        Data.get(server).update(s -> s.places().containsKey(city) || !s.in(city).isEmpty() ? s.without(city) : s);
    }

    // ---- the day ----------------------------------------------------------------------------------------------------

    /** Dawn: a tribe that lost nobody grows now and then. Its good goes to the city by {@link TribeCarts}, or where those don't run it is simply there, unless the city is besieged. */
    public static void newDay(MinecraftServer server) {
        List<Runnable> jobs = new java.util.ArrayList<>();
        dawn(server, jobs);
        jobs.forEach(Runnable::run);
    }

    /** The same in jobs of a few villages each. */
    public static void dawn(MinecraftServer server, List<Runnable> jobs) {
        if (!enabled()) return;
        long day = WorldClock.day(server);
        List<VillageRules.Village> all = state(server).villages();
        for (int i = 0; i < all.size(); i += 20) {
            List<VillageRules.Village> some = List.copyOf(all.subList(i, Math.min(all.size(), i + 20)));
            jobs.add(() -> dawn(server, some, day));
        }
    }

    private static void dawn(MinecraftServer server, List<VillageRules.Village> some, long day) {
        for (VillageRules.Village v : some) {
            RivalTribe r = RivalSavedData.get(server).get(v.tribe()).orElse(null);
            RivalCity c = RivalCityData.get(server).get(v.city()).orElse(null);
            if (r == null || c == null || !r.isFree() || EarlyCities.asleep(server, c.id())) continue;
            if (v.mends(day) == 0 && VillageRules.grows(r.members(), r.size(), r.seed(), day)) RivalSavedData.get(server).put(r.freeGrown());
            if (TribeCarts.runs(server, c) || !due(server, v, r, c, day)) continue;
            Markets.move(server, c, v.good(), crates(r));
            Data.get(server).update(s -> s.with(v.cartedOn(day).withLost(false)));
        }
    }

    private static boolean due(MinecraftServer server, VillageRules.Village v, RivalTribe r, RivalCity c, long day) {
        return VillageRules.cartDue(v.carted(), day) && gives(server, r) && !dev.primordia.neoforge.civ.war.Sieges.shut(server, c.id());
    }

    /** The most carts that set out at one look: in an old world many are due at once. */
    private static final int CARTS = 4;

    /** Through the day each tribe whose cart is due sends it on its way. */
    private static void carts(MinecraftServer server) {
        if (!enabled() || SharedTestWorld.is(server) || server.getPlayerList().getPlayerCount() == 0) return; // on the test server only a test sends one
        long day = WorldClock.day(server), time = Math.floorMod(WorldClock.dayTime(server), 24000L);
        if (time > VillageRules.SETS_OUT + 1000) return; // none sets out into the night
        int left = CARTS;
        for (VillageRules.Village v : state(server).villages()) {
            if (left == 0) return;
            if (time < VillageRules.leaves(v.tribe()) || !VillageRules.cartDue(v.carted(), day)) continue;
            RivalTribe r = RivalSavedData.get(server).get(v.tribe()).orElse(null);
            RivalCity c = RivalCityData.get(server).get(v.city()).orElse(null);
            if (r == null || c == null || !r.isFree() || EarlyCities.asleep(server, c.id()) || !TribeCarts.runs(server, c) || !due(server, v, r, c, day)) continue;
            TribeCarts.send(server, r, c, v.good());
            Data.get(server).update(s -> s.with(v.cartedOn(day)));
            left--;
        }
    }

    // ---- for tests and the test command ------------------------------------------------------------------------------

    /** A tribe of a city, with its camp chosen at {@code at} and built like any other. */
    public static RivalTribe forTests(ServerLevel level, RivalCity c, BlockPos at) {
        MinecraftServer server = level.getServer();
        VillageRules.Village v = settle(server, level, c, level.getSeed() ^ at.asLong(), new int[]{at.getX(), at.getZ()});
        Data.get(server).update(s -> s.settled(c.id(), s.places().getOrDefault(c.id(), 0) + 1, List.of(v)));
        return RivalSavedData.get(server).get(v.tribe()).orElseThrow();
    }

    /** Looks for the tribes of a city now. */
    public static List<RivalTribe> forTestsSettle(MinecraftServer server, RivalCity c) {
        settle(server, c);
        return of(server, c.id());
    }

    /** A tribe's last cart came long ago. */
    public static void forTestsCartDue(MinecraftServer server, UUID tribe) {
        Data.get(server).update(s -> s.of(tribe).map(v -> s.with(v.cartedOn(WorldClock.day(server) - VillageRules.CART_DAYS))).orElse(s));
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        VillageRules.State s = state(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }
}
