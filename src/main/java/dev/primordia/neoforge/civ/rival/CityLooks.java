package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.CityWards;
import dev.primordia.core.civ.Land;
import dev.primordia.core.civ.LandShapes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.civ.rival.CityRuins;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownLooks;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Building;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * How a city that comes to a town changes to the town's look. It flies the town's colour at once, on its wall and
 * everywhere else, and its own citizens then rebuild it in the town's look, one building a day the town is played
 * ({@link CityDress}). A Partner keeps its market as it was, a city befriended by influence builds whatever is new in
 * the town's look from the start, and the town's leader may tell any of them to keep the look it has. Where several
 * towns hold a city, the one with the seat decides. A city nobody holds any more goes back to its own, a building a day.
 */
public final class CityLooks {
    private CityLooks() {}

    /**
     * @param pieces each piece's palette, in {@link CityDress} order
     * @param day    the day its last building changed, by its holder's online days (the world's while nobody holds it)
     * @param by     the town whose colour it flies
     * @param keep   its holder told it to keep its look
     * @param ruins  the pieces that lay in ruins on that day ({@link CityRuins}); its people have put up one a day since
     * @param shown  the pieces that stand in ruins in the world
     * @param deck   it was laid on a deck over the marsh; one laid before the marsh had a style stands on the ground, whatever it is built in
     */
    public record Dressed(List<String> pieces, long day, Optional<UUID> by, boolean keep, List<Integer> ruins, List<Integer> shown, boolean deck) {
        public Dressed {
            ruins = List.copyOf(ruins);
            shown = List.copyOf(shown);
        }

        Dressed(List<String> pieces, long day, Optional<UUID> by, boolean keep) {
            this(pieces, day, by, keep, List.of(), List.of(), false);
        }

        static final Codec<Dressed> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.STRING.listOf(), "Pieces", List.<String>of()).forGetter(Dressed::pieces),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(Dressed::day),
                WorldCodecs.optional(WorldCodecs.UUID, "By").forGetter(Dressed::by),
                WorldCodecs.flag("Keep").forGetter(Dressed::keep),
                WorldCodecs.field(Codec.INT.listOf(), "Ruins", List.<Integer>of()).forGetter(Dressed::ruins),
                WorldCodecs.field(Codec.INT.listOf(), "Shown", List.<Integer>of()).forGetter(Dressed::shown),
                WorldCodecs.flag("Deck").forGetter(Dressed::deck)
        ).apply(i, Dressed::new));
    }

    public static final class Data extends WorldStore<Map<UUID, Dressed>> {
        public static final String NAME = "primordia_city_looks";
        static final Codec<Map<UUID, Dressed>> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Dressed.CODEC), "Cities", Map.<UUID, Dressed>of()).codec();
        public static final Kind<Map<UUID, Dressed>, Data> KIND = WorldStore.kind(NAME, SaveFormats.CITY_LOOKS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Dressed> m) {
            super(KIND, m);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        /** What a city stands in; empty for one in its founders' look and wood ({@link CityLooks#plain}), or a save with another number of pieces. */
        Optional<Dressed> of(UUID city) {
            return Optional.ofNullable(get().get(city)).filter(d -> d.pieces().size() == CityDress.PIECES);
        }

        void put(UUID city, Dressed d) {
            if (!d.equals(get().get(city))) update(m -> WorldCodecs.with(m, city, d));
        }

        void remove(UUID city) {
            if (get().containsKey(city)) update(m -> WorldCodecs.without(m, city));
        }
    }

    static void register() {
        WorldClock.every(100, CityLooks::tick);
    }

    private static boolean on() {
        return PrimordiaConfig.get(PrimordiaConfig.TOWN_LOOKS);
    }

    // ---- what a city stands in ----------------------------------------------------------------------------------

    /** A city's own palette: its civilization's look in its land's style, and its civilization's colour ({@link Civilizations}); its founders' look and its species' paint where it stands alone. */
    public static String own(ServerLevel level, RivalCity c) {
        return palette(level, c, CityKit.Look.of(Civilizations.look(level.getServer(), c)), colour(level.getServer(), c));
    }

    private static String colour(MinecraftServer server, RivalCity c) {
        return CityKit.nearestColour(Civilizations.colour(server, c));
    }

    /** What a city with nothing saved stands in, whatever has shipped since: its founders' look in its biome's wood alone. */
    static String plain(ServerLevel level, RivalCity c) {
        return TownForms.paletteIn(biome(level, c), CityKit.Look.of(c.founded()), CityKit.nearestColour(c.colour()));
    }

    /** A look where a city stands: in its land's style, or in its biome's wood alone where the land has none. */
    private static String palette(ServerLevel level, RivalCity c, CityKit.Look look, String colour) {
        String land = LowCities.is(c) ? Land.of(c.dwelling()).name() : TownBuildings.landAt(level, new BlockPos(c.x(), c.y(), c.z()));
        return land.isEmpty() ? TownForms.paletteIn(biome(level, c), look, colour) : TownForms.paletteOn(land, look, colour);
    }

    /** A city is laid: it goes up in its land's style. Saved, because a city with nothing saved is one from before that; whatever was saved of it is gone. */
    static void founded(ServerLevel level, RivalCity c, boolean deck) {
        String own = own(level, c);
        if (own.equals(plain(level, c)) && !deck) Data.get(level.getServer()).remove(c.id());
        else Data.get(level.getServer()).put(c.id(), new Dressed(CityDress.whole(own), WorldClock.day(level.getServer()), Optional.empty(), false, List.of(), List.of(), deck));
    }

    /** Whether a city was laid on a deck over the marsh. */
    static boolean onDeck(MinecraftServer server, UUID city) {
        return Data.get(server).of(city).filter(Dressed::deck).isPresent();
    }

    /** Test hook: makes a city one from before its land's style shipped, with nothing saved. */
    public static void forTestsOld(MinecraftServer server, UUID city) {
        Data.get(server).remove(city);
    }

    /** Test hook: every ward of a held city lies in ruins as of today. */
    public static void forTestsRuins(MinecraftServer server, UUID city) {
        Optional<Holder> h = holder(server, city);
        List<Integer> wards = java.util.stream.IntStream.range(0, dev.primordia.core.civ.rival.CityPlans.WARDS).mapToObj(w -> CityDress.WARDS + w).toList();
        Data.get(server).put(city, new Dressed(java.util.Collections.nCopies(CityDress.PIECES, ""), day(server, h), h.map(x -> x.town().id()), false, wards, List.of(), false));
    }

    /** Test hook: whether anything is saved of how a city looks. */
    public static boolean forTestsSaved(MinecraftServer server, UUID city) {
        return Data.get(server).of(city).isPresent();
    }

    /** How far over its ground a new city here is built: on a deck in the marsh, else on the ground. */
    static int deck(ServerLevel level, BlockPos at) {
        return Land.named(TownBuildings.landAt(level, at)).filter(Land::marsh).isPresent() ? LandShapes.DECK : 0;
    }

    private static String biome(ServerLevel level, RivalCity c) {
        return level.getBiome(new BlockPos(c.x(), c.y(), c.z())).unwrapKey().map(k -> k.location().toString()).orElse("minecraft:plains");
    }

    /** Each piece's palette as it stands. */
    public static List<String> pieces(ServerLevel level, RivalCity c) {
        return Data.get(level.getServer()).of(c.id()).map(Dressed::pieces).orElseGet(() -> CityDress.whole(plain(level, c)));
    }

    /** The look one piece stands in; what its citizens work at goes by it. */
    public static CityKit.Look look(MinecraftServer server, RivalCity c, int piece) {
        return Data.get(server).of(c.id()).map(d -> TownForms.look(d.pieces().get(piece))).orElseGet(() -> CityKit.Look.of(c.founded()));
    }

    /** The plan of a city at a size, each piece in the look it has. A Kindred city's new buildings take its holder's. */
    static CityBuilder.Plan plan(ServerLevel level, RivalCity c, CitySize size) {
        MinecraftServer server = level.getServer();
        List<String> now = pieces(level, c);
        Optional<Holder> h = holder(server, c.id());
        Optional<CitySize> stands = RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id()));
        if (on() && stands.isPresent() && stands.get().ordinal() < size.ordinal() && h.filter(x -> x.kind() == HeldKind.KINDRED).isPresent()
                && !Data.get(server).of(c.id()).map(Dressed::keep).orElse(false)) {
            String theirs = palette(level, c, h.get().town());
            List<String> next = new ArrayList<>(now);
            for (int i = 0; i < CityDress.PIECES; i++)
                if (!CityDress.built(TownForms.look(now.get(i)), stands.get(), i)) next.set(i, theirs);
            if (!next.equals(now)) {
                now = List.copyOf(next);
                Dressed d = Data.get(server).of(c.id()).orElse(new Dressed(now, day(server, h), Optional.empty(), false));
                Data.get(server).put(c.id(), new Dressed(now, d.day(), d.by(), d.keep(), d.ruins(), d.shown(), d.deck()));
            }
        }
        return CityRuins.ruined(CityDress.plan(now, size, seed(c), CityPlanning.shown(server, c.id())), Data.get(server).of(c.id()).map(Dressed::shown).orElse(List.of()), seed(c));
    }

    private static int seed(RivalCity c) {
        return (int) c.id().getLeastSignificantBits();
    }

    // ---- who decides ----------------------------------------------------------------------------------------------

    private record Holder(Town town, HeldKind kind) {}

    /** The town a city answers to: the one with the seat, or the only one that holds it. */
    private static Optional<Holder> holder(MinecraftServer server, UUID city) {
        CityStanding best = null;
        for (CityStanding s : RivalCityData.get(server).standingsOf(city))
            if (s.holds() && (best == null || s.held().get().seat() && !best.held().get().seat())) best = s;
        if (best == null) return Optional.empty();
        HeldKind kind = best.held().get().kind();
        return TownSavedData.get(server).get(best.town()).map(t -> new Holder(t, kind));
    }

    /** The town that decides for a city, if any holds it. */
    static Optional<Town> decider(MinecraftServer server, UUID city) {
        return holder(server, city).map(Holder::town);
    }

    /** A town's palette as a city wears it: the town's look and colour in the style of the city's own land, whatever the town builds in. */
    private static String palette(ServerLevel level, RivalCity c, Town t) {
        TownDress.Choice choice = TownLooks.now(level.getServer(), t);
        return palette(level, c, choice.look(), choice.colour());
    }

    private static long day(MinecraftServer server, Optional<Holder> h) {
        return h.map(x -> TownSavedData.get(server).onlineDays(x.town().id())).orElseGet(() -> WorldClock.day(server));
    }

    /** Cities whose looks wait until a tick, so that what brings a house down is seen before it falls. */
    private static final ServerScoped<Map<UUID, Long>> HELD = ServerScoped.of(HashMap::new); // memory-only: they change at once after a restart

    public static void hold(MinecraftServer server, UUID city, int ticks) { HELD.get().put(city, WorldClock.now(server) + ticks); }

    // ---- changing ---------------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        for (RivalCity c : RivalCityData.get(server).all()) {
            if (!c.placed()) continue;
            Optional<Dressed> d = Data.get(server).of(c.id());
            boolean waiting = CityPlanning.waiting(server, c.id());
            if (HELD.get().getOrDefault(c.id(), 0L) > WorldClock.now(server)) continue;
            HELD.get().remove(c.id());
            if (!waiting && !on() && d.filter(x -> !x.ruins().isEmpty() || !x.shown().isEmpty()).isEmpty()) continue; // whole
            ServerLevel level = level(server, c).orElse(null);
            if (level == null || !level.hasChunkAt(new BlockPos(c.x(), 0, c.z()))) continue;
            if (!waiting && d.isEmpty() && holder(server, c.id()).isEmpty() && own(level, c).equals(plain(level, c))) continue; // whole, and in its own look
            dress(level, c, false);
        }
    }

    /**
     * One look at a city: a new holder's colour goes up at once, and one building changes when the day has. Only a city
     * that is loaded whole, finished building and not under siege. Returns whether anything changed.
     */
    public static boolean dress(ServerLevel level, RivalCity c) {
        return dress(level, c, true);
    }

    /** What has to change in the world, worked out for one city as it was and as it will be. */
    private record Drawn(List<Object> of, CompletableFuture<List<CityDress.Change>> work) {}

    private static final ServerScoped<Map<UUID, Drawn>> DRAWN = ServerScoped.of(HashMap::new); // memory-only: worked out again

    /**
     * Both plans of a whole city and what differs between them take a good part of a second, so they are drawn off the server's
     * thread. Empty while they are, unless it has to wait for them.
     */
    private static Optional<List<CityDress.Change>> changes(UUID city, boolean wait, List<Object> of, Supplier<CityBuilder.Plan> from, Supplier<CityBuilder.Plan> to) {
        Drawn d = DRAWN.get().get(city);
        if (d == null || !d.of().equals(of)) {
            d = new Drawn(of, CompletableFuture.supplyAsync(() -> CityDress.changes(from.get(), to.get()), Util.backgroundExecutor()));
            DRAWN.get().put(city, d);
        }
        if (!wait && !d.work().isDone()) return Optional.empty();
        DRAWN.get().remove(city); // done with, or it failed: then the next look draws it again
        return Optional.of(d.work().join());
    }

    /** Waits for the plans being drawn for a city: a test server's ticks can run out before another thread is done. */
    public static void forTestsDrawn(UUID city) {
        Drawn d = DRAWN.get().get(city);
        if (d != null) d.work().join();
    }

    private static boolean dress(ServerLevel level, RivalCity c, boolean wait) {
        MinecraftServer server = level.getServer();
        boolean big = c.ground().planned();
        int[] shown = RivalCityData.get(server).shown(c.id());
        Optional<CitySize> stands = RivalCityWorld.builtSize(shown);
        if (stands.isEmpty() || !big && stands.get() != c.size() || BigCityWorld.busy(server, c.id())) return false; // a big one may be waiting for its day to grow
        CitySize size = old(c, stands.get());
        if (shown[0] != 0 || shown[2] < dev.primordia.core.civ.rival.RivalCityLayout.version(c.castle())) return false;
        if (!RivalCityWorld.loaded(level, c.x(), c.z(), CityBuilder.WALLED_HALF) || Sieges.on(server, c.id()).isPresent()) return false;
        Data data = Data.get(server);
        Optional<Holder> h = holder(server, c.id());
        String own = own(level, c);
        List<String> now = pieces(level, c);
        Optional<UUID> by = h.map(x -> x.town().id());
        long day = day(server, h);
        Dressed was = data.of(c.id()).orElse(new Dressed(now, day, Optional.empty(), false));
        boolean keep = was.keep() && was.by().equals(by), changedHands = !was.by().equals(by);

        long worked = changedHands ? 0 : Math.max(0, day - was.day());
        List<Integer> ruins = CityRuins.after(was.ruins(), worked);
        List<String> next = now;
        if (on()) {
            String to = h.map(x -> palette(level, c, x.town())).orElse(own);
            String colour = h.map(x -> TownLooks.now(server, x.town()).colour()).orElse(colour(server, c));
            next = CityDress.recoloured(now, colour);
            if (!keep && worked > 0) {
                List<String> wants = wants(own, to, colour, size, h);
                if (was.ruins().isEmpty()) next = CityDress.next(next, wants, size);
                else {
                    // What falls is put up again in the new look, so a wrecked city is done as soon as any other.
                    List<String> up = new ArrayList<>(next);
                    for (int i : was.ruins()) if (!ruins.contains(i)) up.set(i, wants.get(i));
                    next = up;
                }
            }
        }
        var stood = CityPlanning.shown(server, c.id());
        var stand = CityPlanning.standing(server, c.id());
        boolean placed = !stood.equals(stand), moved = !next.equals(now) || !ruins.equals(was.shown());
        if (moved || placed) {
            int seed = seed(c);
            List<String> then = List.copyOf(next);
            // A big one's pieces are its old town; the rest goes by its wall's, a strip at a time.
            var work = changes(c.id(), wait, List.of(now, then, was.shown(), ruins, stood, stand, size, big),
                    () -> drawn(now, size, seed, stood, was.shown(), big, NOW), () -> drawn(then, size, seed, stand, ruins, big, NOW));
            if (work.isEmpty()) return false; // nothing is written down before it shows
            change(level, c, work.get());
        }
        if (placed) CityPlanning.show(server, c.id());
        // Nothing saved means plain, so a city in its land's style keeps its entry.
        if (h.isEmpty() && ruins.isEmpty() && next.equals(CityDress.whole(own)) && own.equals(plain(level, c)) && !was.deck()) data.remove(c.id());
        else data.put(c.id(), new Dressed(List.copyOf(next), moved || changedHands ? day : was.day(), by, keep, ruins, ruins, was.deck()));
        if (big && !next.get(CityDress.WALL).equals(now.get(CityDress.WALL))) BigCityWorld.restyle(server, c.id(), now.get(CityDress.WALL));
        if (changedHands && moved) h.ifPresent(x -> Notify.chatAll(server, RivalCities.members(server, x.town()), Notify.Tone.NEWS, "civ.city_looks.flies", c.name(), x.town().name()));
        return moved || placed;
    }

    /**
     * Goes over a city that stands, or the old town of a big one, for what its plan had before {@code PlanTidy}: lamps
     * hung from nothing, half beds, windows onto a wall. A castle gets its great hall this way too. Only what still stands as it was built changes, so what anyone has
     * put there since stays. Whether it is done; until then it waits for its ground, for a siege to end or for its plans.
     */
    static boolean mend(ServerLevel level, RivalCity c, boolean wait) {
        MinecraftServer server = level.getServer();
        Optional<CitySize> stands = RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id()));
        if (stands.isEmpty() || Sieges.on(server, c.id()).isPresent()) return false;
        boolean big = c.ground().planned();
        int far = CityShape.OLD_TOWN;
        if (c.castle()) {
            far = RivalCityData.get(server).half(c);
            // Nobody is walled in while its keep is built anew.
            net.minecraft.world.phys.AABB keep = new net.minecraft.world.phys.AABB(c.x() - 19, c.y() - 1, c.z() - 40, c.x() + 20, c.y() + 40, c.z() - 8);
            if (level.players().stream().anyMatch(p -> !p.isSpectator() && keep.intersects(p.getBoundingBox()))) return false;
        }
        if (big || c.castle() ? !RivalCityWorld.ask(level, c.x() - far, c.x() + far, c.z() - far, c.z() + far) : !RivalCityWorld.loaded(level, c.x(), c.z(), RivalCityData.get(server).half(c))) return false;
        CitySize size = old(c, stands.get());
        List<String> now = pieces(level, c);
        List<Integer> ruins = Data.get(server).of(c.id()).map(Dressed::shown).orElse(List.of());
        var placed = CityPlanning.shown(server, c.id());
        int seed = seed(c), as = RivalCityData.get(server).shown(c.id())[2];
        var work = changes(c.id(), wait, List.of("mend", now, ruins, placed, size, big, as),
                () -> drawn(now, size, seed, placed, ruins, big, as), () -> drawn(now, size, seed, placed, ruins, big, NOW));
        work.ifPresent(w -> change(level, c, w));
        return work.isPresent();
    }

    /** Stands for the plan as it is drawn today ({@link #drawn}). */
    private static final int NOW = Integer.MAX_VALUE;

    /** @param as the version of the plan to draw, as it once was, or {@link #NOW} */
    private static CityBuilder.Plan drawn(List<String> pieces, CitySize size, int seed, Map<Integer, CityWards.Kind> placed, List<Integer> ruins, boolean big, int as) {
        CityBuilder.Plan p = CityRuins.ruined(as == NOW ? CityDress.plan(pieces, size, seed, placed) : CityDress.before(pieces, size, seed, placed, as), ruins, seed);
        return big ? oldTown(p, pieces) : p;
    }

    private static CityBuilder.Plan oldTown(CityBuilder.Plan square, List<String> pieces) {
        return dev.primordia.core.civ.BigCityBuilder.oldTown(square, (x, z) -> TownForms.look(pieces.get(CityDress.pieceAt(x, z))));
    }

    /** The size a city's houses and wards by the square are built at: in a big city that is a city's from the first day. */
    static CitySize old(RivalCity c, CitySize size) {
        return c.ground().planned() ? CitySize.CITY : size;
    }

    // ---- ruins --------------------------------------------------------------------------------------------------------

    private static Optional<ServerLevel> level(MinecraftServer server, RivalCity c) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(c.dim())) return Optional.of(l);
        return Optional.empty();
    }

    /** Force took the city: every building but its Hall falls. The world shows it once the city is loaded and its siege is over. */
    public static void wreck(MinecraftServer server, UUID city) {
        wreck(server, city, Integer.MAX_VALUE);
        dev.primordia.neoforge.civ.TownScenes.captured(server, city);
    }

    /** Brings down up to {@code n} of a city's buildings. Returns how many fell. */
    public static int wreck(MinecraftServer server, UUID city, int n) {
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        ServerLevel level = c == null || !c.placed() ? null : level(server, c).orElse(null);
        if (level == null) return 0;
        Data data = Data.get(server);
        Optional<Holder> h = holder(server, city);
        long day = day(server, h);
        List<String> now = pieces(level, c);
        Optional<Dressed> d = data.of(city);
        List<Integer> lie = ruins(server, city);
        List<Integer> fell = CityRuins.fall(CityRuins.buildings(now, old(c, c.size())), lie, n, seed(c) + (int) day);
        if (fell.isEmpty()) return 0;
        Optional<UUID> by = h.map(x -> x.town().id());
        boolean keep = d.filter(x -> x.by().equals(by)).map(Dressed::keep).orElse(false);
        data.put(city, new Dressed(now, day, by, keep, CityRuins.plus(lie, fell), d.map(Dressed::shown).orElse(List.of()), d.filter(Dressed::deck).isPresent()));
        return fell.size();
    }

    /** A city in ruins has a new holder, or none: what is left to rebuild goes on by their days, before anyone has gone to see it. */
    static void handedOver(MinecraftServer server, UUID city) {
        CityPlanning.handedOver(server, city);
        Data data = Data.get(server);
        Dressed d = data.of(city).filter(x -> !x.ruins().isEmpty()).orElse(null);
        if (d == null) return;
        Optional<Holder> h = holder(server, city);
        data.put(city, new Dressed(d.pieces(), day(server, h), h.map(x -> x.town().id()), false, d.ruins(), d.shown(), d.deck()));
    }

    /** The pieces of a city still in ruins today, whether or not anyone is there to see them put up. */
    public static List<Integer> ruins(MinecraftServer server, UUID city) {
        Dressed d = Data.get(server).of(city).filter(x -> !x.ruins().isEmpty()).orElse(null);
        if (d == null) return List.of();
        Optional<Holder> h = holder(server, city);
        return h.map(x -> x.town().id()).equals(d.by()) ? CityRuins.after(d.ruins(), day(server, h) - d.day()) : d.ruins();
    }

    /** The middle of each piece that stands in ruins in the world now, on its ground, and how far it reaches from there. */
    public static java.util.Map<BlockPos, Integer> rubble(MinecraftServer server, RivalCity c) {
        java.util.Map<BlockPos, Integer> out = new java.util.LinkedHashMap<>();
        for (int i : Data.get(server).of(c.id()).map(Dressed::shown).orElse(List.of())) out.put(middle(c, i), reach(i));
        return out;
    }

    private static int reach(int i) { return (i >= CityDress.WARDS ? CityGrid.WARD : CityGrid.LOT) / 2; }

    /** The middle of one piece of a city, on its ground. */
    public static BlockPos middle(RivalCity c, int i) {
        boolean ward = i >= CityDress.WARDS;
        int x0 = ward ? CityGrid.WARDS.get(i - CityDress.WARDS).x0() : CityGrid.LOTS.get(i).x0(), z0 = ward ? CityGrid.WARDS.get(i - CityDress.WARDS).z0() : CityGrid.LOTS.get(i).z0();
        return new BlockPos(c.x() + x0 + reach(i), c.y(), c.z() + z0 + reach(i));
    }

    /** How many of a city's buildings stand. */
    public static int standingCount(MinecraftServer server, RivalCity c) {
        return Data.get(server).of(c.id()).map(d -> Math.max(0, CityRuins.buildings(d.pieces(), old(c, c.size())).size() - ruins(server, c.id()).size())).orElse(0);
    }

    /** The share of a city's buildings that stand, 0 to 1. */
    public static double standing(MinecraftServer server, RivalCity c) {
        List<Integer> lie = ruins(server, c.id());
        if (lie.isEmpty()) return 1;
        return Data.get(server).of(c.id()).map(d -> CityRuins.standing(CityRuins.buildings(d.pieces(), old(c, c.size())).size(), lie.size())).orElse(1.0);
    }

    /** The look each piece is headed for: the holder's, but a Partner's market stays its own. */
    private static List<String> wants(String own, String to, String colour, CitySize size, Optional<Holder> h) {
        List<String> out = new ArrayList<>(CityDress.whole(to));
        if (h.filter(x -> x.kind() == HeldKind.PARTNER).isPresent())
            for (int i = 0; i < CityDress.PIECES; i++)
                if (CityDress.market(TownForms.look(own), size, i)) out.set(i, TownForms.recoloured(own, colour));
        return out;
    }

    /**
     * Turns one plan of a city into another in the world. Only the city's own blocks go: anything a player put there, and a chest
     * with something in it, stays. Shapes are joined up at the end, so nothing falls off half way and drops.
     */
    private static void change(ServerLevel level, RivalCity c, List<CityDress.Change> work) {
        List<BlockPos> set = new ArrayList<>();
        boolean sea = c.dwelling() == dev.primordia.core.dwell.Dwelling.WATER; // no pockets of air down there
        int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        for (CityDress.Change ch : work) {
            BlockPos at = new BlockPos(c.x() + ch.x(), c.y() + ch.y(), c.z() + ch.z());
            if (!RivalCityWorld.ours(level, c, at.getX(), at.getZ()) || CityHands.touched(level.getServer(), c.id(), at)) continue;
            BlockState have = level.getBlockState(at);
            String id = BuiltInRegistries.BLOCK.getKey(have.getBlock()).toString();
            boolean theirs = ch.was() != null && TownWall.sameButColour(TownWall.id(ch.was()), id);
            if (!theirs && !have.isAir() && !have.canBeReplaced() || level.getBlockEntity(at) instanceof Container box && !box.isEmpty()) continue;
            Optional<BlockState> to = ch.now() == null || TownWall.isAir(ch.now()) ? Optional.of(Blocks.AIR.defaultBlockState()) : Building.stateOf(ch.now());
            if (to.isPresent() && level.setBlock(at, sea ? LowCityWorld.wet(level, at, to.get()) : to.get(), quiet)) set.add(at);
        }
        for (BlockPos at : set) {
            join(level, at, quiet);
            for (Direction d : Direction.values()) join(level, at.relative(d), quiet);
        }
    }

    /** Fences, panes and walls take the shape their neighbours give them; snow left with nothing under it goes. */
    static void join(ServerLevel level, BlockPos at, int flags) {
        BlockState s = level.getBlockState(at);
        if (s.isAir()) return;
        BlockState joined = Block.updateFromNeighbourShapes(s, level, at);
        if (joined != s && (!joined.isAir() || s.is(Blocks.SNOW))) level.setBlock(at, joined, flags);
    }

    // ---- the leader's say --------------------------------------------------------------------------------------------

    /** Whether this town decides how the city looks. */
    public static boolean decides(MinecraftServer server, UUID city, UUID town) {
        return on() && holder(server, city).filter(h -> h.town().id().equals(town)).isPresent();
    }

    public static boolean keeps(MinecraftServer server, UUID city) {
        return Data.get(server).of(city).map(Dressed::keep).orElse(false);
    }

    /** The leader tells a held city to keep the look it stands in, or to go on taking the town's. */
    public static boolean toggleKeep(ServerPlayer p, UUID city) {
        Optional<Town> t = Roles.townFor(p, TownRoles.Act.LEAD);
        Optional<RivalCity> c = RivalCityData.get(p.server).get(city);
        if (t.isEmpty() || c.isEmpty() || !decides(p.server, city, t.get().id())) return false;
        ServerLevel level = null;
        for (ServerLevel l : p.server.getAllLevels()) if (l.dimension().location().toString().equals(c.get().dim())) level = l;
        if (level == null) return false;
        Data data = Data.get(p.server);
        long day = TownSavedData.get(p.server).onlineDays(t.get().id());
        Dressed d = data.of(city).orElse(null);
        if (d == null) d = new Dressed(pieces(level, c.get()), day, Optional.empty(), false);
        boolean keep = !d.keep();
        data.put(city, new Dressed(d.pieces(), day, Optional.of(t.get().id()), keep, ruins(p.server, city), d.shown(), d.deck())); // its colour follows on the next pass
        Notify.bar(p, Notify.Tone.NEWS, keep ? "civ.city_looks.keeps" : "civ.city_looks.takes", c.get().name());
        return true;
    }
}
