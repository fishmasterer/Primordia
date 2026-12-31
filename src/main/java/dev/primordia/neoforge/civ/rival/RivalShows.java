package dev.primordia.neoforge.civ.rival;

import dev.primordia.api.event.RivalEvent;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityFront;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.MoveRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalMove;
import dev.primordia.core.civ.rival.RivalShow;
import dev.primordia.core.civ.rival.RivalShow.What;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.Dress;
import dev.primordia.neoforge.civ.TownLooks;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.Townsfolk;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.RivalShowPayload;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What players see of a rival's move, of a rival that hates their town and of a neighbour that digs in ({@link RivalShow}, docs/city-moments.md).
 * It follows {@link RivalPlans} and {@link RivalEvent}: whatever is shown is settled and saved already, and everyone near sees it, member or guest.
 * Nothing here is saved. After a restart the moves are asked for again.
 */
public final class RivalShows {
    private RivalShows() {}

    /** How near one has to be, how often it is said again, and how often the scouts look round, in blocks and ticks. */
    private static final double NEAR = 112;
    private static final int EVERY = 60, LOOKS = 10, FOLLOWS = 100;
    /** How near one of the town's has to come to pick up what a rival left. */
    private static final double PICKS_UP = 2.5;

    private static final class Show {
        final UUID id, from, at;
        What what;
        final Bar way;
        int amount;
        long began, day;
        BlockPos hill;

        Show(UUID id, What what, Bar way, UUID from, UUID at, int amount) {
            this.id = id;
            this.what = what;
            this.way = way;
            this.from = from;
            this.at = at;
            this.amount = amount;
        }
    }

    private static final ServerScoped<List<Show>> SHOWS = ServerScoped.of(ArrayList::new); // memory-only: moves are asked for again

    /** A town or a city, as far as anything here has to know it. */
    private record Place(ServerLevel level, BlockPos bell, CityGround.Gate gate, String dye, Optional<Genome> people, float far, boolean front) {}

    static void register() {
        WorldClock.every(EVERY, server -> { for (Show s : SHOWS.get()) tell(server, s); });
        WorldClock.every(LOOKS, RivalShows::look);
        WorldClock.every(FOLLOWS, RivalShows::follow);
        NeoForge.EVENT_BUS.addListener((RivalEvent.Moved e) -> stage(e.getServer(), e.move, e.way, e.getFrom(), e.target, e.now, e.left, e.target.equals(e.town)));
        NeoForge.EVENT_BUS.addListener((RivalEvent.NemesisChosen e) -> {
            NEWS.get().scorn.remove(e.getNation());
            if (e.now != null && TownSavedData.get(e.getServer()).get(e.now).isPresent()) NEWS.get().scorn.put(e.getNation(), new Scorn(e.getFrom(), e.now));
        });
        NeoForge.EVENT_BUS.addListener((RivalEvent.Shored e) -> {
            if (e.times > 0) show(e.getServer(), e.id, What.SHORED, e.way, e.getFrom(), e.getFrom(), e.times);
            else end(e.id);
        });
        NeoForge.EVENT_BUS.addListener((RivalEvent.Offered e) -> {
            if (e.offer != MoveRules.Offer.GIVES_IN) return; // one who asks for a treaty comes alone
            if (e.open) givesIn(e.getServer(), e.town, e.getFrom());
            else end(offer(e.town, e.getFrom()));
        });
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NightFell e) -> dusk(e.getServer()));
    }

    // ---- what rivals decide -----------------------------------------------------------------------------------------------------

    private record Scorn(UUID ruler, UUID town) {}

    /** Whose ruler is still to come to which town, by nation, and which moves' scouts have been chased off. */
    private static final class News {
        final Map<UUID, Scorn> scorn = new HashMap<>();
        final Set<UUID> chased = new HashSet<>();
    }

    private static final ServerScoped<News> NEWS = ServerScoped.of(News::new); // memory-only: a ruler who has not come yet stays at home after a restart

    /** Shows how far a move is. On the road it is its own party that is seen. */
    private static void stage(MinecraftServer server, UUID move, Bar way, UUID from, UUID target, RivalMove.Stage now, double left, boolean firstTown) {
        if (now != RivalMove.Stage.EYES) NEWS.get().chased.remove(move);
        What what = switch (now) {
            case EYES -> NEWS.get().chased.contains(move) || showing(move).isPresent() ? null : What.EYES;
            case CHOSEN -> What.CHOSEN;
            case LEADING -> What.LEADING;
            case LAST_PUSH -> firstTown ? What.LEADING : What.LAST_PUSH; // nobody can take it
            case BEATEN -> What.BEATEN;
            case ROAD, DROPPED -> null;
        };
        if (what != null) show(server, move, what, way, from, target, what == What.LEADING || what == What.LAST_PUSH ? RivalShow.pieces(left) : 0);
        else if (now != RivalMove.Stage.EYES) end(move);
    }

    private static UUID offer(UUID town, UUID city) { return UUID.nameUUIDFromBytes(("gives in " + city + " " + town).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }

    private static void givesIn(MinecraftServer server, UUID town, UUID city) { show(server, offer(town, city), What.GIVES_IN, Bar.TRADE, city, town, 0); }

    /** Asks how everything stands: after a restart, and because what a rival still has at a place changes between its stages. */
    private static void follow(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) for (RivalPlans.Under u : RivalPlans.against(server, t.id())) stage(server, u.id(), u.way(), u.from(), u.target(), u.stage(), u.left(), !u.takeable());
        for (Town t : TownSavedData.get(server).all()) RivalPlans.guest(server, t.id()).filter(c -> RivalPlans.offered(server, t.id(), c).filter(o -> o == MoveRules.Offer.GIVES_IN).isPresent())
                .ifPresent(c -> givesIn(server, t.id(), c));
        for (UUID city : List.copyOf(RivalActs.Data.get(server).shores().keySet()))
            Shoring.of(server, city).ifPresentOrElse(s -> show(server, Shoring.id(city), What.SHORED, s.way(), city, city, s.times()), () -> end(Shoring.id(city)));
    }

    /** A ruler comes at the first dusk that finds one of the town's at home. */
    private static void dusk(MinecraftServer server) {
        for (Iterator<Map.Entry<UUID, Scorn>> i = NEWS.get().scorn.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<UUID, Scorn> e = i.next();
            Scorn s = e.getValue();
            Town t = TownSavedData.get(server).get(s.town).orElse(null);
            Place p = place(server, s.town).orElse(null);
            RivalCity c = RivalCityData.get(server).get(s.ruler).orElse(null);
            if (t == null || p == null || c == null) {
                i.remove();
                continue;
            }
            if (Sieges.on(server, t.id()).isPresent() || RivalCities.members(server, t).stream().map(server.getPlayerList()::getPlayer)
                    .noneMatch(m -> m != null && m.serverLevel() == p.level && m.position().closerThan(p.bell.getCenter(), p.far + 24))) continue;
            i.remove();
            Bar way = RivalMinds.leaning(server, c).map(l -> switch (l) {
                case HAWK -> Bar.FORCE;
                case PREACHER -> Bar.SWAY;
                case DOVE -> Bar.TRADE;
            }).orElse(Bar.FORCE);
            show(server, scorn(e.getKey(), t.id()), What.NEMESIS, way, c.id(), t.id(), 0);
        }
    }

    /** What a nation's scorn for a town is shown under. */
    public static UUID scorn(UUID nation, UUID town) { return UUID.nameUUIDFromBytes((nation + " " + town).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }

    /** For tests: night falls for whoever is still to come. */
    public static Optional<What> forTestsDusk(MinecraftServer server, UUID nation, UUID town) {
        dusk(server);
        return showing(scorn(nation, town));
    }

    // ---- for whoever decides ----------------------------------------------------------------------------------------------------

    /**
     * From now on this is seen, in place of whatever was shown under the same id.
     * @param id     the move, or whatever else it belongs to
     * @param from   the rival's city
     * @param at     the town or the city it is seen at
     * @param amount pieces of what has settled in ({@link RivalShow#pieces}), or how many times a neighbour digs in
     */
    public static void show(MinecraftServer server, UUID id, What what, Bar way, UUID from, UUID at, int amount) {
        Show s = SHOWS.get().stream().filter(o -> o.id.equals(id)).findFirst().orElse(null);
        if (s != null && s.what == what && s.at.equals(at) && s.way == way) {
            if (s.amount == amount) return;
            s.amount = amount;
        } else {
            if (s != null) SHOWS.get().remove(s);
            s = new Show(id, what, way, from, at, amount);
            s.began = WorldClock.now(server);
            s.day = WorldClock.day(server);
            if (what == What.EYES && (s.hill = hill(server, s)) == null) return; // no hill to look from
            SHOWS.get().add(s);
        }
        tell(server, s);
    }

    /** It is over, and nothing is left of it. */
    public static void end(UUID id) { SHOWS.get().removeIf(s -> s.id.equals(id)); }

    /** What is seen under an id now. */
    public static Optional<What> showing(UUID id) { return SHOWS.get().stream().filter(s -> s.id.equals(id)).map(s -> s.what).findFirst(); }

    // ---- as time goes by --------------------------------------------------------------------------------------------------------

    private static void look(MinecraftServer server) {
        if (SHOWS.get().isEmpty()) return;
        long now = WorldClock.now(server), day = WorldClock.day(server);
        for (Iterator<Show> i = SHOWS.get().iterator(); i.hasNext(); ) {
            Show s = i.next();
            Place p = place(server, s.at).orElse(null);
            if (p == null || s.what == What.BROKEN && day != s.day) {
                i.remove();
                continue;
            }
            if (s.what.seconds > 0 && now - s.began >= s.what.seconds * 20) switch (s.what) {
                case BEATEN -> becomes(server, s, What.BROKEN);
                case NEMESIS -> becomes(server, s, What.SCORNED);
                default -> i.remove(); // the scouts are gone
            } else if (s.what == What.EYES && s.hill != null && p.level.players().stream().anyMatch(q -> !q.isSpectator() && q.position().closerThan(s.hill.getCenter(), RivalShow.SHY))) {
                NEWS.get().chased.add(s.id);
                becomes(server, s, What.FLEES);
            } else if (s.what == What.SCORNED && takes(server, s, p)) i.remove();
        }
    }

    private static void becomes(MinecraftServer server, Show s, What what) {
        s.what = what;
        s.began = WorldClock.now(server);
        s.day = WorldClock.day(server);
        tell(server, s);
    }

    /** One of the town's has walked up to the banner a rival planted. */
    private static boolean takes(MinecraftServer server, Show s, Place p) {
        BlockPos o = origin(s, p);
        double x = o.getX() + 0.5 + RivalShow.PLANTED[0] * p.gate.outZ() + RivalShow.PLANTED[1] * p.gate.outX(), z = o.getZ() + 0.5 - RivalShow.PLANTED[0] * p.gate.outX() + RivalShow.PLANTED[1] * p.gate.outZ();
        return TownSavedData.get(server).get(s.at).filter(t -> RivalCities.members(server, t).stream().map(server.getPlayerList()::getPlayer)
                .anyMatch(m -> m != null && m.serverLevel() == p.level && !m.isSpectator() && Math.abs(m.getY() - o.getY()) < 4 && Math.hypot(m.getX() - x, m.getZ() - z) < PICKS_UP)).isPresent();
    }

    // ---- where ------------------------------------------------------------------------------------------------------------------

    private static Optional<Place> place(MinecraftServer server, UUID id) {
        Town t = TownSavedData.get(server).get(id).orElse(null);
        if (t != null) {
            int ring = TownWall.ring(Towns.size(server, t));
            return RivalCities.level(server, t.hall().dim()).map(l -> new Place(l, new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()), new CityGround.Gate(0, ring, 0, 1), TownLooks.now(server, t).colour(),
                    TribeSavedData.get(server).get(t.id()).flatMap(k -> k.members().stream().findFirst().flatMap(m -> Townsfolk.body(server, k, m))), ring + 6, false));
        }
        return RivalCityData.get(server).get(id).filter(RivalCity::placed).flatMap(c -> RivalCities.level(server, c.dim()).map(l -> new Place(l, new BlockPos(c.x(), c.y() + 1, c.z()), c.ground().gates(c.size()).get(0),
                CityMoments.flies(l, c), Townsfolk.body(server, c.id()), c.reach() + 6, RivalCities.holder(server, c.id()).isEmpty())));
    }

    /** Before the gate, round the bell stone or on the hill. A rival city's own front stands between its gate and what others bring. */
    private static BlockPos origin(Show s, Place p) {
        return switch (s.what.frame(s.way)) {
            case SQUARE -> p.bell;
            case HILL -> s.hill;
            case GATE -> {
                int out = CityFront.CLEAR + (p.front && s.what != What.SHORED ? CityFront.DEEP : 0);
                yield p.bell.offset(p.gate.dx() + p.gate.outX() * out, 0, p.gate.dz() + p.gate.outZ() * out);
            }
        };
    }

    /** The highest dry ground 60 to 90 blocks off the wall that is loaded, or null. The same one for as long as it is shown. */
    private static BlockPos hill(MinecraftServer server, Show s) {
        Place p = place(server, s.at).orElse(null);
        if (p == null) return null;
        BlockPos best = null;
        for (int i = 0; i < 72; i++) {
            double a = i % 24 * Math.PI / 12, r = p.far - 6 + 62 + i / 24 * 13;
            int x = p.bell.getX() + (int) (Math.cos(a) * r), z = p.bell.getZ() + (int) (Math.sin(a) * r);
            if (!p.level.hasChunk(x >> 4, z >> 4)) continue;
            BlockPos q = new BlockPos(x, p.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
            if (p.level.getFluidState(q.below()).isEmpty() && !p.level.getBlockState(q.below()).is(net.minecraft.tags.BlockTags.LEAVES) && (best == null || q.getY() > best.getY())) best = q;
        }
        return best;
    }

    // ---- told -------------------------------------------------------------------------------------------------------------------

    private static void tell(MinecraftServer server, Show s) {
        Place p = place(server, s.at).orElse(null);
        if (p == null) return;
        List<ServerPlayer> near = p.level.players().stream().filter(q -> q.position().closerThan(origin(s, p).getCenter(), NEAR + (s.what == What.LAST_PUSH ? p.far : 0))).toList();
        if (near.isEmpty()) return;
        payload(server, s, p).ifPresent(m -> near.forEach(q -> Net.send(q, m)));
    }

    private static Optional<RivalShowPayload> payload(MinecraftServer server, Show s, Place p) {
        RivalCity c = RivalCityData.get(server).get(s.from).orElse(null);
        if (c == null) return Optional.empty();
        CityFront.Kind kind = CityFront.of(c.trait(), RivalMinds.leaning(server, c));
        int outX = p.gate.outX(), outZ = p.gate.outZ();
        BlockPos at = origin(s, p);
        if (s.what.frame(s.way) == RivalShow.Frame.SQUARE) {
            outX = 0;
            outZ = 1;
        } else if (s.what.frame(s.way) == RivalShow.Frame.HILL) {
            int dx = at.getX() - p.bell.getX(), dz = at.getZ() - p.bell.getZ();
            outX = Math.abs(dx) > Math.abs(dz) ? Integer.signum(dx) : 0;
            outZ = outX == 0 ? dz < 0 ? -1 : 1 : 0;
        }
        int nth = 0;
        for (Show o : SHOWS.get()) {
            if (o == s) break;
            if (o.at.equals(s.at) && o.what == s.what) nth++;
        }
        int colour = Civilizations.colour(server, c);
        String dye = dev.primordia.core.civ.CityKit.nearestColour(colour);
        Dress.Job job = s.way == Bar.FORCE ? Dress.Job.GUARD : s.way == Bar.TRADE ? Dress.Job.TRADER : Dress.Job.HEALER;
        return Optional.of(new RivalShowPayload(s.id, s.what.ordinal(), s.way.ordinal(), kind.ordinal(), s.amount, nth, at, outX, outZ, p.bell, p.far, (int) Math.min(1_000_000, WorldClock.now(server) - s.began),
                dye, colour, p.dye, Townsfolk.body(server, c.id()), Dress.pack(job, 1, s.way == Bar.FORCE, colour), Dress.pack(Dress.Job.RULER, colour, Civilizations.look(server, c.id())), p.people));
    }

    /** For tests: all that is shown at a place. */
    public static List<What> forTestsAt(UUID at) { return SHOWS.get().stream().filter(s -> s.at.equals(at)).map(s -> s.what).toList(); }

    /** For tests: what a player near it would be told. */
    public static Optional<RivalShowPayload> forTestsTold(MinecraftServer server, UUID id) {
        return SHOWS.get().stream().filter(s -> s.id.equals(id)).findFirst().flatMap(s -> place(server, s.at).flatMap(p -> payload(server, s, p)));
    }
}
