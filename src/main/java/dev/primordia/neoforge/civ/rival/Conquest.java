package dev.primordia.neoforge.civ.rival;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.CivilizationRules;
import dev.primordia.core.civ.rival.ConquestRules;
import dev.primordia.core.civ.rival.ConquestRules.Member;
import dev.primordia.core.civ.rival.ConquestRules.Place;
import dev.primordia.core.civ.rival.ConquestRules.Stage;
import dev.primordia.core.civ.rival.ConquestRules.Status;
import dev.primordia.core.civ.rival.DryLand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.tribe.EarlyPeoples;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;

/**
 * The conquest of the world (docs/conquest.md, {@link ConquestRules}): chooses its places over some minutes, reading the land away from
 * the server's thread, and opens it, all of it or nothing. The record goes on the disk before the first place is written down, so that a
 * server that stopped in the middle goes on with it.
 */
public final class Conquest {
    private Conquest() {}

    private static final Logger LOG = LogUtils.getLogger();

    // ---- on record --------------------------------------------------------------------------------------------------

    public static final class Data extends WorldStore<ConquestRules.Conquest> {
        public static final String NAME = "primordia_conquest";
        private static final Codec<Place> PLACE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.flag("Castle").forGetter(Place::castle),
                Codec.LONG.fieldOf("Seed").forGetter(Place::seed),
                Codec.INT.fieldOf("X").forGetter(Place::x),
                Codec.INT.fieldOf("Z").forGetter(Place::z),
                WorldCodecs.field(Codec.INT, "Level", 2).forGetter(Place::level),
                WorldCodecs.field(Codec.LONG, "Lord", 0L).forGetter(Place::lord),
                WorldCodecs.field(Codec.INT, "Empire", 0).forGetter(Place::empire),
                WorldCodecs.field(WorldCodecs.byName(Status.class), "Status", Status.STANDS).forGetter(Place::status),
                WorldCodecs.unless(Codec.STRING, "Why", "").forGetter(Place::why)
        ).apply(i, Place::new));
        private static final Codec<Member> MEMBER = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Town").forGetter(Member::town),
                WorldCodecs.field(Codec.LONG, "Joined", 0L).forGetter(Member::joined),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID), "Entered", List.<UUID>of()).forGetter(Member::entered),
                WorldCodecs.field(Codec.LONG, "Left", -1L).forGetter(Member::left),
                WorldCodecs.field(Codec.LONG, "Again", -1L).forGetter(Member::again),
                WorldCodecs.field(Codec.LONG, "LastOn", 0L).forGetter(Member::lastOn)
        ).apply(i, Member::new));
        private static final Codec<ConquestRules.Honours> HONOURS = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.flag("Monument").forGetter(ConquestRules.Honours::monument),
                WorldCodecs.flag("Bare").forGetter(ConquestRules.Honours::bare)
        ).apply(i, ConquestRules.Honours::new));
        static final Codec<ConquestRules.Conquest> CODEC = RecordCodecBuilder.create(i -> i.group(
                // Not lenient: a record that doesn't say how far it is can't be read, and is made again from the places themselves.
                WorldCodecs.byName(Stage.class).fieldOf("Stage").forGetter(ConquestRules.Conquest::stage),
                WorldCodecs.field(Codec.LONG, "Seed", 0L).forGetter(ConquestRules.Conquest::seed),
                WorldCodecs.optional(WorldCodecs.UUID, "By").forGetter(ConquestRules.Conquest::by),
                WorldCodecs.field(Codec.INT, "X", 0).forGetter(ConquestRules.Conquest::x),
                WorldCodecs.field(Codec.INT, "Z", 0).forGetter(ConquestRules.Conquest::z),
                WorldCodecs.field(Codec.LONG, "Began", -1L).forGetter(ConquestRules.Conquest::began),
                WorldCodecs.field(Codec.INT, "Cities", 0).forGetter(ConquestRules.Conquest::cities),
                WorldCodecs.field(Codec.INT, "Castles", 0).forGetter(ConquestRules.Conquest::castles),
                WorldCodecs.field(Codec.INT, "Cursor", 0).forGetter(ConquestRules.Conquest::cursor),
                WorldCodecs.field(WorldCodecs.list(PLACE), "Places", List.<Place>of()).forGetter(ConquestRules.Conquest::places),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID), "Empires", List.<UUID>of()).forGetter(ConquestRules.Conquest::empires),
                WorldCodecs.field(WorldCodecs.list(MEMBER), "Towns", List.<Member>of()).forGetter(ConquestRules.Conquest::towns),
                WorldCodecs.optional(WorldCodecs.UUID, "Winner").forGetter(ConquestRules.Conquest::winner),
                WorldCodecs.field(Codec.LONG, "Won", -1L).forGetter(ConquestRules.Conquest::won),
                WorldCodecs.field(HONOURS, "Honours", ConquestRules.Honours.NONE).forGetter(ConquestRules.Conquest::honours)
        ).apply(i, ConquestRules.Conquest::new));
        public static final Kind<ConquestRules.Conquest, Data> KIND = WorldStore.kind(NAME, SaveFormats.CONQUEST, CODEC, () -> ConquestRules.Conquest.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(ConquestRules.Conquest c) {
            super(KIND, c);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    static void register() {
        WorldClock.every(2, Conquest::tick);
        ConquestTowns.register();
        WorldKing.register();
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    public static ConquestRules.Conquest state(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** Whether its map stands in the world. */
    public static boolean open(MinecraftServer server) {
        return state(server).open();
    }

    /** Whether a side of {@link dev.primordia.neoforge.civ.war.RealmWars} is one of the conquest: an empire of it, or a town that joined. */
    public static boolean in(MinecraftServer server, UUID side) {
        ConquestRules.Conquest c = state(server);
        return c.open() && (c.empires().contains(side) || RivalCityData.get(server).conquest(side) || c.towns().stream().anyMatch(t -> t.in() && t.town().equals(side)));
    }

    /** Whether two sides have nothing to do with each other: one is in the conquest and the other is not. */
    public static boolean apart(MinecraftServer server, UUID a, UUID b) {
        return open(server) && in(server, a) != in(server, b);
    }

    /** Whether a lord leaves a place alone whatever war there is: it is not of the same map as their own city, or a town entered with it. */
    public static boolean sheltered(MinecraftServer server, RivalCity home, RivalCity c) {
        if (!open(server)) return false;
        RivalCityData data = RivalCityData.get(server);
        return data.conquest(home.id()) != data.conquest(c.id()) || ConquestTowns.entered(server, c.id());
    }

    /** Whether a side holds more than half of the conquest's cities, and so begins no war. */
    public static boolean tooMuch(MinecraftServer server, UUID side) {
        if (!in(server, side)) return false;
        List<UUID> cities = state(server).places().stream().filter(p -> !p.castle() && p.status() == Status.STANDS).map(p -> RivalCities.idOf(p.seed())).toList();
        return ConquestRules.tooMuch((int) cities.stream().filter(c -> dev.primordia.neoforge.civ.war.RealmWars.side(server, c).equals(side)).count(), cities.size());
    }

    // ---- planning ---------------------------------------------------------------------------------------------------

    /** What a look at the land found: fit to build on, and how much it rises and falls. */
    private record Look(int cursor, long seed, int[] at, boolean castle, long lord, CompletableFuture<Integer> relief) {}

    private static final ServerScoped<Look[]> LOOKING = ServerScoped.of(() -> new Look[1]); // memory-only: a restart looks at that spot again
    private static final ServerScoped<Boolean[]> MENDED = ServerScoped.of(() -> new Boolean[]{false}); // memory-only: once each time the server starts
    /** Spots weighed in one tick, which takes next to no time while none is let through to a look at its land. */
    private static final int SPOTS = 12;

    /** Whether a town stands where the map would be. */
    static boolean here(MinecraftServer server, Town t) {
        return t.hall().dim().equals(server.overworld().dimension().location().toString());
    }

    /** A town asks for the map: its places are looked for from now on. False if somebody did before, or the town isn't in the Overworld. */
    public static boolean ask(MinecraftServer server, Town t) {
        if (!PrimordiaConfig.get(PrimordiaConfig.CONQUEST) || state(server).stage() != Stage.NONE || !here(server, t)) return false;
        RivalCityData data = RivalCityData.get(server);
        int own = data.stageAtlas(t.id()).size() + data.far(t.id()).size(), out = data.far(t.id()).isEmpty() ? data.rings().edge() : data.rings().far().to();
        int castles = (int) data.castles().stream().filter(c -> c.distanceTo(t.hall().x(), t.hall().z()) < out).count();
        long seed = server.overworld().getSeed() ^ t.id().getLeastSignificantBits() + 31 * WorldClock.day(server); // a second try looks elsewhere
        Data.get(server).update(c -> ConquestRules.Conquest.plan(seed, t.id(), t.hall().x(), t.hall().z(), WorldClock.day(server),
                Math.max(ConquestRules.LEAST, ConquestRules.CITIES - own), Math.max(0, ConquestRules.CASTLES - castles)));
        return true;
    }

    /** The plan is thrown away before anything of it is in the world. */
    public static boolean dismiss(MinecraftServer server) {
        if (state(server).open() || state(server).stage() == Stage.NONE) return false;
        LOOKING.get()[0] = null;
        Data.get(server).update(c -> ConquestRules.Conquest.NONE);
        return true;
    }

    private static void tick(MinecraftServer server) {
        if (!MENDED.get()[0]) {
            MENDED.get()[0] = true;
            mend(server);
        }
        if (state(server).stage() == Stage.PLANNING && !SharedTestWorld.is(server)) plan(server, (x, z) -> true);
    }

    /** One step of the search. */
    private static void plan(MinecraftServer server, DryLand.Spot may) {
        Look look = LOOKING.get()[0];
        if (look != null) {
            if (!look.relief().isDone()) return;
            LOOKING.get()[0] = null;
            ConquestRules.Conquest c = state(server);
            if (c.cursor() == look.cursor() && good(server, c, look)) found(server, new Place(look.castle(), look.seed(), look.at()[0], look.at()[1],
                    look.castle() ? ConquestRules.CASTLE_LEVEL : ConquestRules.level(c.count(false)), look.lord(), 0, Status.PLANNED, ""));
            else update(server, x -> x.looked(look.cursor() + 1));
            return;
        }
        ConquestRules.Conquest c = state(server);
        int cursor = c.cursor(), was = cursor;
        List<int[]> taken = taken(c);
        for (int n = 0; n < SPOTS; n++, cursor++) {
            Spot s = spot(server, c, cursor);
            if (s == null) {
                ready(server);
                return;
            }
            if (s.skip() > cursor) {
                cursor = s.skip() - 1;
                continue;
            }
            if (!may.at(s.x(), s.z()) || !free(server, s.x(), s.z(), s.half(), taken)) continue;
            ServerLevel level = server.overworld();
            var land = RivalCities.land(level);
            int at = cursor, half = s.half(), x = s.x(), z = s.z();
            boolean castle = s.castle();
            LOOKING.get()[0] = new Look(at, ConquestRules.seed(c.seed(), at), new int[]{x, z}, castle, s.lord(), CompletableFuture.supplyAsync(() ->
                    DryLand.city(land, x, z, half, DryLand.NEW_SHARE) ? castle ? DryLand.relief(land, x, z, half, RivalCityLayout.WIDE_STEEP) : 0 : Integer.MAX_VALUE, Util.backgroundExecutor()));
            break;
        }
        if (cursor != was) {
            int to = cursor;
            update(server, x -> x.looked(to));
        }
    }

    /** Whether a look that came back lets a place stand there. The first looks for a castle hold out for flat ground. */
    private static boolean good(MinecraftServer server, ConquestRules.Conquest c, Look look) {
        int relief;
        try {
            relief = look.relief().join();
        } catch (RuntimeException e) {
            LOG.error("Could not read the land at {}, {}", look.at()[0], look.at()[1], e);
            return false;
        }
        boolean early = (look.cursor() - ConquestRules.CITY_LOOKS) % ConquestRules.CASTLE_LOOKS < ConquestRules.CASTLE_LOOKS / 2;
        if (relief > (look.castle() && early ? RivalCityLayout.WIDE_FLAT : RivalCityLayout.WIDE_STEEP)) return false;
        return free(server, look.at()[0], look.at()[1], half(look.castle()), taken(c))
                && !EarlyCities.villageStarts(server.overworld(), look.at()[0], look.at()[1], RivalCities.VILLAGE_BUFFER);
    }

    /** A spot to weigh, or how far on to go at once. */
    private record Spot(int x, int z, int half, boolean castle, long lord, int skip) {}

    /** What the look number {@code cursor} is at; null when nothing is left to look for. */
    private static Spot spot(MinecraftServer server, ConquestRules.Conquest c, int cursor) {
        if (cursor < ConquestRules.CITY_LOOKS) {
            if (c.count(false) >= c.cities()) return new Spot(0, 0, 0, false, 0, ConquestRules.CITY_LOOKS);
            int[] at = ConquestRules.spot(c.seed(), cursor, c.x(), c.z());
            return new Spot(at[0], at[1], half(false), false, 0, 0);
        }
        if (c.count(true) >= c.castles()) return null;
        List<Place> cities = c.places().stream().filter(p -> !p.castle()).toList();
        int n = cursor - ConquestRules.CITY_LOOKS, turn = n / ConquestRules.CASTLE_LOOKS;
        if (cities.isEmpty() || turn >= cities.size() * ConquestRules.EACH) return null;
        Place lord = cities.get(turn % cities.size());
        long nth = turn / cities.size();
        if (c.places().stream().filter(p -> p.castle() && p.lord() == lord.seed()).count() > nth) // it has this one
            return new Spot(0, 0, 0, true, 0, ConquestRules.CITY_LOOKS + (turn + 1) * ConquestRules.CASTLE_LOOKS);
        int[] at = ConquestRules.castleSpot(ConquestRules.seed(lord.seed(), (int) nth), n % ConquestRules.CASTLE_LOOKS, lord.x(), lord.z(), RivalCityRules.apart(half(true), half(false)));
        return new Spot(at[0], at[1], half(true), true, lord.seed(), 0);
    }

    /** How far from its middle a place is kept free: for a city, room for the smallest of the plans big cities are laid on. */
    private static int half(boolean castle) {
        return castle ? RivalCityLayout.extent(CitySize.CASTLE).most() : Math.max(BigCities.LEAST, RivalCityLayout.maxFootprint());
    }

    private static List<int[]> taken(ConquestRules.Conquest c) {
        return c.places().stream().filter(p -> p.status() == Status.PLANNED).map(p -> new int[]{p.x(), p.z(), half(p.castle())}).toList();
    }

    /** Whether a place may be put here: away from every town and tribe of players, with room round it, and where nobody has ever been. */
    private static boolean free(MinecraftServer server, int x, int z, int half, List<int[]> taken) {
        ServerLevel level = server.overworld();
        String dim = level.dimension().location().toString();
        return mayStand(server, x, z) && RivalCities.apart(server, dim, x, z, null, half, taken) && !RivalCities.waterBiome(level, x, z)
                && !EarlyPeoples.visited(server, x, z, half + 16) && RivalCities.unclaimed(server, RivalCityWorld.chunks(dim, x, z, half), null);
    }

    /** Whether a place of it is far enough from every town, and from every tribe, which may found a town with a ring of its own. */
    static boolean mayStand(MinecraftServer server, int x, int z) {
        ConquestRules.Conquest c = state(server);
        String dim = server.overworld().dimension().location().toString();
        int edge = Math.max(ConquestRules.FROM, RivalCityData.get(server).rings().edge());
        if (Math.hypot(x - c.x(), z - c.z()) > ConquestRules.TO + 200) return false;
        RivalCityData data = RivalCityData.get(server);
        for (Town t : TownSavedData.get(server).all())
            if (t.hall() != null && t.hall().dim().equals(dim) && Math.hypot(t.hall().x() - x, t.hall().z() - z) < (data.far(t.id()).isEmpty() ? edge : Math.max(edge, data.rings().far().to()))) return false;
        for (var t : TribeSavedData.get(server).all()) if (t.totem().dim().equals(dim) && Math.hypot(t.totem().x() - x, t.totem().z() - z) < edge) return false;
        return true;
    }

    private static void found(MinecraftServer server, Place p) {
        update(server, c -> {
            int next = p.castle() ? ConquestRules.CITY_LOOKS + ((c.cursor() - ConquestRules.CITY_LOOKS) / ConquestRules.CASTLE_LOOKS + 1) * ConquestRules.CASTLE_LOOKS : c.cursor() + 1;
            return c.with(p).looked(next);
        });
    }

    private static void ready(MinecraftServer server) {
        update(server, c -> c.with(ConquestRules.share(c.places(), c.x(), c.z(), ConquestRules.EMPIRES)).at(Stage.READY));
        ConquestRules.Conquest c = state(server);
        LOG.info("The conquest of the world is planned: room for {} of {} cities and {} of {} castles", c.count(false), c.cities(), c.count(true), c.castles());
        ConquestTowns.planned(server);
    }

    private static void update(MinecraftServer server, UnaryOperator<ConquestRules.Conquest> to) {
        Data.get(server).update(to);
    }

    // ---- opening ----------------------------------------------------------------------------------------------------

    /** Opens the map that was planned. False if it isn't ready, or too few of its places are still free. */
    public static boolean begin(MinecraftServer server) {
        if (!PrimordiaConfig.get(PrimordiaConfig.CONQUEST) || state(server).stage() != Stage.READY) return false;
        // Somebody may have settled there since.
        for (Place p : state(server).places())
            if (p.status() == Status.PLANNED && !free(server, p.x(), p.z(), half(p.castle()), List.of())) update(server, c -> c.change(p.seed(), x -> x.dropped("somebody was there first")));
        if (!state(server).enough()) return false;
        update(server, c -> c.at(Stage.OPENING));
        server.overworld().getDataStorage().save(); // on the disk first: whatever happens now, the next start knows what was to be done
        write(server);
        ConquestTowns.opened(server);
        return true;
    }

    /** Writes down whatever of it isn't there yet. Nothing that is there is ever touched. */
    private static void write(MinecraftServer server) {
        ServerLevel level = server.overworld();
        RivalCityData data = RivalCityData.get(server);
        long today = WorldClock.day(server);
        int made = 0;
        List<Long> stands = new ArrayList<>();
        for (boolean castle : new boolean[]{false, true}) // a castle needs its lord
            for (Place p : state(server).places()) {
                if (p.castle() != castle || p.status() == Status.DROPPED) continue;
                UUID id = RivalCities.idOf(p.seed());
                if (data.get(id).isEmpty()) {
                    int[] at = {p.x(), p.z()};
                    if (castle) {
                        Optional<RivalCity> lord = data.get(RivalCities.idOf(p.lord()));
                        if (lord.isEmpty()) {
                            update(server, c -> c.change(p.seed(), x -> x.dropped("its lord's city is gone")));
                            continue;
                        }
                        Castles.create(server, lord.get(), p.seed(), at, p.level());
                    } else data.put(RivalCities.create(level, p.seed(), at, p.level(), today));
                    made++;
                }
                data.markConquest(id);
                stands.add(p.seed());
            }
        Set<Long> there = new HashSet<>(stands);
        update(server, c -> c.with(c.places().stream().map(p -> there.contains(p.seed()) ? p.stands() : p).toList()));
        empires(server);
        if (made > 0) LOG.info("The conquest of the world: {} places written down", made);
        if (state(server).stage() != Stage.OPENING) return;
        server.overworld().getDataStorage().save(); // every place is on the disk before the record says that they are
        update(server, c -> c.at(Stage.OPEN));
    }

    /** Puts its cities that are in no civilization into their empires, and founds those that aren't there yet. */
    private static void empires(MinecraftServer server) {
        RivalCityData data = RivalCityData.get(server);
        ConquestRules.Conquest c = state(server);
        List<Civilization> all = new ArrayList<>(Civilizations.all(server));
        List<UUID> ids = new ArrayList<>();
        for (int e = 0; e < ConquestRules.EMPIRES; e++) {
            int empire = e;
            List<RivalCity> lost = c.places().stream().filter(p -> !p.castle() && p.empire() == empire && p.status() == Status.STANDS).map(p -> data.get(RivalCities.idOf(p.seed())))
                    .flatMap(Optional::stream).filter(x -> RivalActs.free(server, x.id()) && all.stream().noneMatch(v -> v.has(x.id()) || v.lost().contains(x.id()))).toList();
            UUID known = e < c.empires().size() ? c.empires().get(e) : null;
            int at = -1;
            for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(known)) at = i;
            if (at >= 0) {
                for (RivalCity x : lost) all.set(at, all.get(at).with(x.id()));
                ids.add(known);
            } else if (!lost.isEmpty()) {
                Civilization made = CivilizationRules.found(lost, all);
                all.add(made);
                ids.add(made.id());
            } else ids.add(known == null ? new UUID(0, e) : known); // it keeps its number
        }
        Civilizations.founded(server, all);
        dev.primordia.neoforge.civ.war.Clans.found(server, 1);
        update(server, x -> x.under(ids));
    }

    /** At each start: goes on with an opening that was cut short, brings back places that went missing, and makes a record that was lost again from the places. */
    private static void mend(MinecraftServer server) {
        RivalCityData data = RivalCityData.get(server);
        ConquestRules.Conquest c = state(server);
        if (!c.open() && !data.conquest().isEmpty()) {
            LOG.error("The record of the conquest of the world is gone, but {} of its places stand: it is made again from them", data.conquest().size());
            List<UUID> empires = new ArrayList<>();
            for (UUID id : data.conquest()) Civilizations.of(server, id).map(Civilization::id).filter(x -> !empires.contains(x)).ifPresent(empires::add);
            List<Place> places = new ArrayList<>();
            for (UUID id : data.conquest()) data.get(id).ifPresent(x -> places.add(new Place(x.castle(), id.getMostSignificantBits(), x.x(), x.z(), x.ringLevel(),
                    data.lord(id).map(UUID::getMostSignificantBits).orElse(0L), Math.max(0, Civilizations.of(server, id).map(v -> empires.indexOf(v.id())).orElse(0)), Status.STANDS, "")));
            update(server, x -> new ConquestRules.Conquest(Stage.OPEN, 0, Optional.empty(), 0, 0, WorldClock.day(server), 0, 0, 0, places, empires, List.of(), Optional.empty(), -1, ConquestRules.Honours.NONE));
            return;
        }
        if (c.open()) write(server);
    }

    /** A place of it is given up for good. */
    static void dropped(MinecraftServer server, UUID place, String why) {
        if (RivalCityData.get(server).conquest(place)) update(server, c -> c.change(place.getMostSignificantBits(), p -> p.dropped(why)));
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    /** Sets the record as it is (tests). */
    public static void forTestsSet(MinecraftServer server, ConquestRules.Conquest c) {
        LOOKING.get()[0] = null;
        update(server, x -> c);
    }

    /** Does at once what every start of the server does. */
    public static void forTestsStart(MinecraftServer server) {
        mend(server);
    }

    /** Writes the places of a record down at once, wherever they are. */
    public static void forTestsOpen(MinecraftServer server) {
        update(server, c -> c.at(Stage.OPENING));
        write(server);
    }

    /** Plans the whole of it at once, waiting for each look at the land. Gives the time the server's thread took, and its longest step, in nanoseconds. */
    static long[] forBenchPlan(MinecraftServer server) {
        long sum = 0, worst = 0;
        while (state(server).stage() == Stage.PLANNING) {
            Look look = LOOKING.get()[0];
            if (look != null) look.relief().exceptionally(e -> null).join();
            long t = System.nanoTime();
            plan(server, (x, z) -> true);
            t = System.nanoTime() - t;
            sum += t;
            worst = Math.max(worst, t);
        }
        return new long[]{sum, worst};
    }

    /** The Test menu: the search stops here, and what it found is the plan. */
    public static boolean forTestsEnough(MinecraftServer server) {
        if (state(server).stage() != Stage.PLANNING || !state(server).enough()) return false;
        LOOKING.get()[0] = null;
        ready(server);
        return true;
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, state(server)).flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t)).result().filter(state(server)::equals).isPresent();
    }
}
