package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.VoidRules;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.core.voyage.errand.ErrandBook;
import dev.primordia.core.voyage.errand.ErrandRules;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.core.voyage.fight.RankScale;
import dev.primordia.core.voyage.fight.ShipKind;
import dev.primordia.core.voyage.fight.SpacingRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import dev.primordia.neoforge.voyage.Voids.CorsairEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The empires' freighters ({@link ErrandRules}, docs/empires-and-spice.md): each carries a real load of spice from a star
 * of its empire's to one that buys it. Where it lands the price of that spice falls for the day; where it never comes the
 * post runs short and pays more. A freighter is a line in a book and the time, and a ship only while a pilot is near it.
 * Raiders find some while a pilot is at the same star, who may help, or not.
 *
 * <p>For many players: a trip is one thing for the whole server, the time it takes passes only while someone is on, and
 * a robbery or a rescue is remembered of the town of whoever did it, never a bystander's.
 */
public final class Errands {
    private Errands() {}

    public static final class Data extends WorldStore<ErrandBook> {
        public static final String NAME = "primordia_errands";
        private static final Codec<Errand> ERRAND = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("Id").forGetter(Errand::id),
                Codec.STRING.fieldOf("Empire").forGetter(Errand::empire),
                Codec.INT.fieldOf("From").forGetter(Errand::from),
                Codec.INT.fieldOf("To").forGetter(Errand::to),
                Codec.STRING.fieldOf("Spice").forGetter(Errand::spice),
                Codec.INT.fieldOf("Lots").forGetter(Errand::lots),
                Codec.LONG.fieldOf("Leaves").forGetter(Errand::leaves),
                WorldCodecs.flag("Trouble").forGetter(Errand::trouble),
                WorldCodecs.unless(Codec.LONG, "Waited", 0L).forGetter(Errand::waited)
        ).apply(i, Errand::new));
        private static final Codec<ErrandBook.Landed> LANDED = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("Star").forGetter(ErrandBook.Landed::star),
                Codec.LONG.fieldOf("At").forGetter(ErrandBook.Landed::at)
        ).apply(i, ErrandBook.Landed::new));
        private static final Codec<ErrandBook.Short> SHORT = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("Star").forGetter(ErrandBook.Short::star),
                Codec.STRING.fieldOf("Spice").forGetter(ErrandBook.Short::spice),
                Codec.LONG.fieldOf("Since").forGetter(ErrandBook.Short::since),
                WorldCodecs.flag("On").forGetter(ErrandBook.Short::on)
        ).apply(i, ErrandBook.Short::new));
        static final Codec<ErrandBook> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.LONG, "Clock", 0L).forGetter(ErrandBook::clock),
                WorldCodecs.field(Codec.LONG, "Next", 1L).forGetter(ErrandBook::next),
                WorldCodecs.field(WorldCodecs.list(ERRAND), "Out", List.<Errand>of()).forGetter(ErrandBook::out),
                WorldCodecs.field(WorldCodecs.list(LANDED), "Landed", List.<ErrandBook.Landed>of()).forGetter(ErrandBook::landed),
                WorldCodecs.field(WorldCodecs.list(SHORT), "Shorts", List.<ErrandBook.Short>of()).forGetter(ErrandBook::shorts)
        ).apply(i, ErrandBook::new));
        public static final Kind<ErrandBook, Data> KIND = WorldStore.kind(NAME, SaveFormats.ERRANDS, CODEC, () -> ErrandBook.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(ErrandBook b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** What is there of a trip while someone is near it, or while raiders are after it. */
    private static final class Live {
        @Nullable CorsairEntity ship;
        /** Raiders have found it, so it waits where it is. */
        boolean trouble;
        final List<CorsairEntity> raiders = new ArrayList<>();
        /** Whether a pilot came near enough for the raiders to be there. */
        boolean met;
        /** How many of them were beaten. */
        int beaten;
        /** Seconds with no pilot near while it is in trouble. */
        int alone;
        /** The pilot it called from another star, if it did: it holds out longer for them. */
        @Nullable UUID called;
    }

    /** The star a pilot is at, and whether a ship has called them there. */
    private record Visit(int star, boolean called) {}

    private static final ServerScoped<Map<Long, Live>> lives = ServerScoped.of(HashMap::new); // memory-only: the trip is saved, its ship comes again
    private static final ServerScoped<Map<UUID, Visit>> visits = ServerScoped.perPlayer(HashMap::new); // memory-only: a visit ends when you leave

    /** The last day each player was called from another star. */
    private static final ServerScoped<Map<UUID, Long>> calledOn = ServerScoped.of(HashMap::new); // memory-only: a restart may bring one more call that day
    /** Which ships each player lets call them: their own game's setting. */
    private static final ServerScoped<Map<UUID, ErrandRules.Radio>> radios = ServerScoped.perPlayer(HashMap::new); // memory-only: their game sends it when they join

    static void radio(ServerPlayer p, ErrandRules.Radio r) {
        radios.get().put(p.getUUID(), r);
    }

    static void register() {
        Jobs.source(Errands::asks);
        // Tests share one world: there trips are made by hand (forTests), so no test meets another's ships.
        WorldClock.every(20, server -> { if (!SharedTestWorld.is(server)) second(server); });
        WorldClock.everyPlayer(20, p -> { if (!SharedTestWorld.is(p.server)) second(p); });
        ShipHails.register();
    }

    static ErrandBook book(MinecraftServer server) {
        return Data.get(server).get();
    }

    // ---- once a second ----------------------------------------------------------------------------------------

    /** Every trip goes on by a second, if anyone is on. */
    static void second(MinecraftServer server) {
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        Data d = Data.get(server);
        Set<Long> held = new HashSet<>();
        Set<Long> flown = Escorts.trips(server), promised = promises(server);
        held.addAll(flown);
        for (Errand e : d.get().out()) if (promised.contains(e.id()) && e.waited() < ErrandRules.WAITS) held.add(e.id());
        lives.get().forEach((id, v) -> { if (v.trouble || v.ship != null && (v.ship.adrift() || v.ship.boarded())) held.add(id); });
        d.update(b -> {
            ErrandBook now = b.pass(20, held);
            for (long id : promised) if (!flown.contains(id)) now = now.change(id, e -> e.waiting(20));
            return now;
        });
        if (d.get().clock() % ErrandRules.LOOK < 20) look(server);
        for (Errand e : d.get().out()) if (!flown.contains(e.id())) step(server, e);
        lives.get().keySet().removeIf(id -> d.get().errand(id).isEmpty());
    }

    /** Once a second for each player: the freighters near them are there, and one says so. */
    static void second(ServerPlayer p) {
        Star here = Deep.systemOf(p).orElse(null);
        Visit was = visits.get().get(p.getUUID());
        if (here == null) return; // a landing doesn't end a visit
        if (was == null || was.star != here.address()) visits.get().put(p.getUUID(), new Visit(here.address(), false));
        if (p.isSpectator() || !p.isAlive()) return;
        ErrandBook b = book(p.server);
        // A ship calls once a visit, and one that will need help comes before one that only passes.
        boolean needed = b.out().stream().anyMatch(e -> e.trouble() && ErrandRules.leg(e, b.clock()).filter(l -> l.star() == here.address() && l.along() <= ErrandRules.TROUBLE_TO).isPresent());
        Set<Long> flown = Escorts.trips(p.server);
        for (Errand e : b.out()) {
            if (flown.contains(e.id())) continue;
            Vec3 at = place(p.server, e, b.clock()).filter(q -> q.star == here.address()).map(Place::at).orElse(null);
            if (at == null || at.distanceTo(p.position()) > EmpireFleets.NEAR) continue;
            Live v = lives.get().computeIfAbsent(e.id(), k -> new Live());
            if (v.ship == null) v.ship = make(p, e, at);
            if (v.ship != null && !needed) call(p, e, "voyage.errand.passes");
        }
    }

    /** Now and then: whether another trip starts, and which shortages have been made good. */
    private static void look(MinecraftServer server) {
        Data d = Data.get(server);
        for (ErrandBook.Short s : d.get().shorts())
            if (s.on() && Spice.byId(s.spice()).filter(x -> plenty(server, s.star(), x)).isPresent()) d.update(b -> b.filled(s.star(), s.spice()));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (server.overworld().getRandom().nextInt(ErrandRules.CALLS) == 0) distress(p, Jumps.reach(p));
        Set<Integer> here = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) here.add(Galaxies.at(p).address());
        ErrandRules.next(d.get(), stops(server, here), here, EmpireLand.REACH, (a, b) -> Empires.between(server, a, b) != Stance.WAR,
                new java.util.Random(server.overworld().getRandom().nextLong())).ifPresent(e -> d.update(b -> b.start(e)));
    }

    /** The stars near a pilot where empires trade. Those further off are asleep, as their minds are. */
    private static List<ErrandRules.Stop> stops(MinecraftServer server, Set<Integer> here) {
        Galaxy g = Galaxies.galaxy(server);
        List<ErrandRules.Stop> out = new ArrayList<>();
        for (var x : EmpireRealms.land(server).entrySet()) {
            Star s = g.star(x.getKey()).orElse(null);
            if (s == null || Empires.get(x.getValue()).map(Empire::core).orElse(true)) continue;
            if (here.stream().map(g::star).flatMap(Optional::stream).noneMatch(at -> at.distance(s) <= EmpireLand.REACH) || planets(server, s).isEmpty()) continue;
            String place = Galaxies.STAR + s.address();
            out.add(new ErrandRules.Stop(s.address(), x.getValue(), s.x(), s.y(), Empires.nativeSpice(server, place).map(n -> n.id).orElse(""),
                    Empires.wants(server, place).stream().map(w -> w.id).collect(java.util.stream.Collectors.toSet())));
        }
        out.sort(Comparator.comparingInt(ErrandRules.Stop::star));
        return out;
    }

    /** One trip's second: whether it is in, or lost, and where its ship should be. */
    private static void step(MinecraftServer server, Errand e) {
        Data d = Data.get(server);
        long clock = d.get().clock();
        Live v = lives.get().get(e.id());
        if (clock >= e.lands() || Empires.get(e.empire()).isEmpty()) {
            if (v != null) gone(v);
            land(server, e);
            return;
        }
        if (v != null && v.ship != null && v.ship.isRemoved()) {
            CorsairEntity c = v.ship;
            v.ship = null;
            // Shot down, or taken by whoever boarded it.
            if (c.isDeadOrDying() || c.boarded()) {
                lost(server, e, v);
                return;
            }
            // It ran, or mended after it was left adrift, and jumped away: it is between stars, or in.
            if (c.getRemovalReason() == Entity.RemovalReason.DISCARDED) {
                Errand now = e.calm().later(Math.min(0, clock - ErrandRules.LEG - e.leaves()));
                if (clock - e.leaves() < ErrandRules.LEG) d.update(b -> b.change(e.id(), x -> now));
                else land(server, e);
                lives.get().remove(e.id());
                return;
            }
        }
        if (v != null && v.ship != null && v.ship.leaving()) { // it paid for its passage: by the talk's button, or the chat's
            paid(server, e, v.ship.claimHolder().flatMap(t -> town(server, t)).orElse(null), null);
            return;
        }
        Place at = place(server, e, clock).orElse(null);
        if (at == null) { // on its way between stars
            if (v != null) gone(v);
            return;
        }
        if (v == null && !ErrandRules.found(e, clock)) return;
        if (v == null) lives.get().put(e.id(), v = new Live());
        if (v.ship != null) {
            if (v.ship.level().getNearestPlayer(v.ship, EmpireFleets.FAR) == null) {
                v.ship.discard();
                v.ship = null;
            } else v.ship.goal = v.trouble ? at.at : place(server, e, clock + 20).map(Place::at).orElse(at.at);
        }
        if (v.trouble) trouble(server, e, v, at);
        else if (ErrandRules.found(e, clock) && server.getWorldData().getDifficulty() != Difficulty.PEACEFUL)
            for (ServerPlayer p : pilots(server, at.star)) if (call(p, e, "voyage.errand.trouble")) v.trouble = true;
    }

    // ---- where it is ------------------------------------------------------------------------------------------

    record Place(int star, Vec3 at) {}

    private static List<SystemLayout.Body> planets(MinecraftServer server, Star s) {
        return Deep.bodies(server, s).stream().filter(SystemLayout.Body::planet).toList();
    }

    /** Where a trip is in the Deep: between one of the star's planets and where ships come in from the other star. */
    static Optional<Place> place(MinecraftServer server, Errand e, long clock) {
        ErrandRules.Leg leg = ErrandRules.leg(e, clock).orElse(null);
        Galaxy g = Galaxies.galaxy(server);
        Star s = leg == null ? null : g.star(leg.star()).orElse(null), other = leg == null ? null : g.star(leg.leaving() ? e.to() : e.from()).orElse(null);
        if (s == null || other == null) return Optional.empty();
        List<SystemLayout.Body> all = planets(server, s);
        if (all.isEmpty()) return Optional.empty();
        SystemLayout.Body a = all.get((int) Math.floorMod(e.id(), (long) all.size()));
        double[] gate = Deep.layout(server, s).arrival(other.x() - s.x(), other.y() - s.y());
        double out = leg.leaving() ? leg.along() : 1 - leg.along(); // 0 at the planet, 1 where it jumps
        // It climbs over the middle of the system, clear of the sun, as the star's own merchant does.
        double over = Math.sin(Math.PI * out) * Deep.bodies(server, s).get(0).radius() * 1.8 + a.radius() * (1 - out);
        return Optional.of(new Place(s.address(), new Vec3(a.x() + (gate[0] - a.x()) * out, a.y() + (gate[1] - a.y()) * out + over, a.z() + (gate[2] - a.z()) * out)));
    }

    /** Every empire's freighter flying where this player is, for the strip: x, y, z and 2, or 3 for one in trouble. */
    public static List<Integer> marks(ServerPlayer p) {
        Star here = Deep.systemOf(p).orElse(null);
        List<Integer> out = new ArrayList<>();
        if (here == null) return out;
        ErrandBook b = book(p.server);
        Set<Long> flown = Escorts.trips(p.server);
        for (Errand e : b.out()) if (!flown.contains(e.id())) place(p.server, e, b.clock()).filter(q -> q.star == here.address()).ifPresent(q -> {
            Live v = lives.get().get(e.id());
            out.addAll(List.of((int) q.at.x, (int) q.at.y, (int) q.at.z, v != null && v.trouble ? 3 : 2));
        });
        return out;
    }

    // ---- its ship ---------------------------------------------------------------------------------------------

    @Nullable
    private static CorsairEntity make(ServerPlayer met, Errand e, Vec3 at) {
        ServerLevel level = met.serverLevel();
        Empire empire = Empires.get(e.empire()).orElse(null);
        CorsairEntity c = empire == null ? null : Voids.EMPIRE_SHIP.get().create(level);
        int about = level.getEntitiesOfClass(CorsairEntity.class, new AABB(at, at).inflate(EmpireFleets.FAR), Entity::isAlive).size();
        if (c == null || FleetRules.room(1, about) == 0) return null;
        c.step = Voids.strength(level, at, e.empire());
        c.flyFor(e.empire(), empire, ShipKind.MERCHANT, CorsairEntity.Duty.TRADE, Voids.random(level));
        load(c, e);
        c.moveTo(at.x, at.y, at.z, 0, 0);
        c.goal = at;
        return level.addFreshEntity(c) ? c : null;
    }

    /** What falls out of it if it is brought down is what is aboard. */
    private static void load(CorsairEntity c, Errand e) {
        c.carry = e.lots() * SpiceRules.LOT;
        c.carryItem = Spice.byId(e.spice()).map(Empires::item).orElse(null);
    }

    /** It jumps, or lands: its ship goes, unless something is being done with it. */
    private static void gone(Live v) {
        CorsairEntity c = v.ship;
        v.ship = null;
        if (c == null || c.isRemoved() || c.adrift() || c.boarded() || !(c.level() instanceof ServerLevel sl)) return;
        sl.sendParticles(ParticleTypes.REVERSE_PORTAL, c.getX(), c.getY() + 1, c.getZ(), 40, 1, 0.6, 1, 0.2);
        c.discard();
    }

    /** The trip this ship is on, if it is on one. */
    static Optional<Errand> of(CorsairEntity c) {
        for (var x : lives.get().entrySet())
            if (x.getValue().ship == c) return book(java.util.Objects.requireNonNull(c.level().getServer())).errand(x.getKey());
        return Optional.empty();
    }

    /** Whether raiders are after it now. */
    static boolean troubled(Errand e) {
        Live v = lives.get().get(e.id());
        return v != null && v.trouble;
    }

    /** Lots were bought out of its hold. */
    static void sold(CorsairEntity c, Errand e, int lots) {
        Data.get(java.util.Objects.requireNonNull(c.level().getServer())).update(b -> b.change(e.id(), x -> x.with(x.lots() - lots)));
        of(c).ifPresent(now -> load(c, now));
    }

    // ---- how it ends ------------------------------------------------------------------------------------------

    private static void land(MinecraftServer server, Errand e) {
        Data.get(server).update(b -> b.land(e.id()));
        Spice.byId(e.spice()).ifPresent(s -> Empires.landed(server, Galaxies.STAR + e.to(), s, ErrandRules.counts(e.lots(), SpiceRules.GLUT_STEP)));
    }

    /** It was brought down, or taken: the post goes short. Whoever did it is remembered for it where it was hit ({@link EmpireFleets#downed}). */
    private static void lost(MinecraftServer server, Errand e, @Nullable Live v) {
        if (v != null) v.raiders.clear();
        lives.get().remove(e.id());
        boolean was = book(server).isShort(e.to(), e.spice());
        Data.get(server).update(b -> b.lose(e.id()));
        if (was || !book(server).isShort(e.to(), e.spice())) return;
        // Whoever is at the star it was bound for, or where it was lost, hears what it means for them.
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            int at = Galaxies.at(p).address();
            if ((at == e.to() || at == e.from()) && Voyage.town(p).isPresent())
                Notify.chat(p, Notify.Tone.NEWS, "voyage.errand.short", star(server, e.to()), spice(e));
        }
    }

    /** It gave up half its load for its passage: the rest is too little to land with, and its empire remembers the town. */
    static void paid(MinecraftServer server, Errand e, @Nullable UUID town, @Nullable ServerPlayer by) {
        if (book(server).errand(e.id()).isEmpty()) return;
        robbed(server, e.empire(), town, by);
        lost(server, e, lives.get().get(e.id()));
    }

    /** A town robbed one of an empire's ships: it remembers, and those at war with it like it a little. */
    static void robbed(MinecraftServer server, String empireId, @Nullable UUID town, @Nullable ServerPlayer by) {
        if (town == null) return;
        Standing.feel(server, town, empireId, EmpireDeeds.SHIP_ROBBED, 1, by);
        for (String other : EmpireRealms.realms(server).keySet())
            if (!other.equals(empireId) && Relations.ledger(server).known(Side.town(town), Empire.side(other)) && Empires.between(server, other, empireId) == Stance.WAR)
                Standing.feel(server, town, other, EmpireDeeds.SHARED_ENEMY, 0.5, by);
    }

    /** The town a claim on a ship is held by, if it is a town's. */
    private static Optional<UUID> town(MinecraftServer server, String team) {
        try {
            return Optional.of(UUID.fromString(team)).filter(id -> dev.primordia.neoforge.civ.TownSavedData.get(server).get(id).isPresent());
        } catch (IllegalArgumentException no) {
            return Optional.empty();
        }
    }

    // ---- raiders ----------------------------------------------------------------------------------------------

    /** The pilots flying at a star, with a town. */
    private static List<ServerPlayer> pilots(MinecraftServer server, int star) {
        return server.getPlayerList().getPlayers().stream().filter(p -> Deep.systemOf(p).filter(s -> s.address() == star).isPresent()
                && Jumps.piloting(p).isPresent() && Voyage.town(p).isPresent()).toList();
    }

    /** One line from a ship to a pilot: once a visit to a star, never from an empire that is after them, never in a fight. Whether it was said. */
    private static boolean call(ServerPlayer p, Errand e, String key) {
        Visit v = visits.get().get(p.getUUID());
        Star here = Deep.systemOf(p).orElse(null);
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        ShipEntity ship = Jumps.piloting(p).orElse(null);
        if (here == null || town == null || ship == null || v != null && v.star == here.address() && v.called) return false;
        if (!answers(p, ship, town, e, key.endsWith("trouble"))) return false;
        visits.get().put(p.getUUID(), new Visit(here.address(), true));
        Vec3 at = place(p.server, e, book(p.server).clock()).map(Place::at).orElse(p.position());
        String name = Empires.get(e.empire()).map(Empire::name).orElse("");
        Component press = Component.keybind("key.primordia.hail");
        if (key.endsWith("trouble")) Notify.chat(p, Notify.Tone.DANGER, key, name, (int) (at.distanceTo(p.position()) / 10) * 10);
        else Notify.chat(p, Notify.Tone.NOTE, key, name, star(p.server, e.to()), press);
        return true;
    }

    /** Whether a pilot would hear a ship now: not in a fight, nor from an empire that is after them, nor one their radio keeps out. */
    private static boolean answers(ServerPlayer p, ShipEntity ship, UUID town, Errand e, boolean trouble) {
        boolean ally = Empires.relation(p.server, town, e.empire()).stance() == Stance.ALLIED;
        return radios.get().getOrDefault(p.getUUID(), ErrandRules.Radio.ALL).hears(trouble, ally, has(p.server, town, e))
                && !ship.crippled() && !EmpireFleets.hostile(p.server, town, e.empire()) && p.serverLevel().getEntitiesOfClass(CorsairEntity.class,
                ship.getBoundingBox().inflate(EmpireFleets.NEAR), c -> c.isAlive() && c.hostileTo(p)).isEmpty();
    }

    /** How many raiders come for a ship a pilot is with: one for a new captain, two once they are known for something. */
    static int raiders(ServerPlayer p) {
        return RankScale.step(Deeds.rankAround(p)) == 0 ? 1 : 2;
    }

    /** Raiders are after it: they are there once a pilot is, and it is over when they are beaten, or it is, or nobody comes. */
    private static void trouble(MinecraftServer server, Errand e, Live v, Place at) {
        List<ServerPlayer> near = new ArrayList<>(pilots(server, at.star));
        near.removeIf(p -> p.position().distanceTo(at.at) > EmpireFleets.NEAR);
        near.sort(Comparator.comparingDouble(p -> p.position().distanceTo(at.at)));
        if (v.met) {
            for (var it = v.raiders.iterator(); it.hasNext(); ) {
                CorsairEntity c = it.next();
                boolean beaten = c.isDeadOrDying() || c.adrift() || c.gaveUp() || c.leaving();
                if (beaten) v.beaten++;
                if (beaten || c.isRemoved()) it.remove();
            }
            if (v.raiders.isEmpty()) {
                if (v.beaten > 0) saved(server, e, near);
                calm(server, e, v);
                return;
            }
        }
        if (near.isEmpty()) {
            if (++v.alone < (v.called == null ? ErrandRules.HOLDS_OUT : ErrandRules.CALLED_HOLDS_OUT)) return;
            ServerPlayer called = v.called == null ? null : server.getPlayerList().getPlayer(v.called);
            if (called != null) Notify.chat(called, Notify.Tone.NOTE, ErrandRules.getsAway(e) ? "voyage.errand.called_away" : "voyage.errand.called_lost", star(server, at.star));
            v.raiders.forEach(Entity::discard);
            if (ErrandRules.getsAway(e)) calm(server, e, v);
            else {
                gone(v);
                lost(server, e, v);
            }
            return;
        }
        v.alone = 0;
        if (!v.met && v.ship != null) {
            v.met = true;
            List<CorsairEntity> pack = Voids.corsairs(near.get(0), raiders(near.get(0)), false, v.ship);
            // They are after the ship, not whoever came: they start round it, within reach of it.
            double first = v.ship.getRandom().nextDouble() * Math.PI * 2;
            for (int i = 0; i < pack.size(); i++) {
                double a = SpacingRules.angle(first, i, pack.size());
                pack.get(i).moveTo(v.ship.getX() + Math.cos(a) * VoidRules.CORSAIR_ORBIT * 2, v.ship.getY() + 8, v.ship.getZ() + Math.sin(a) * VoidRules.CORSAIR_ORBIT * 2, 0, 0);
            }
            v.raiders.addAll(pack);
        }
    }

    private static void calm(MinecraftServer server, Errand e, Live v) {
        v.trouble = false;
        v.raiders.clear();
        Data.get(server).update(b -> b.change(e.id(), Errand::calm));
    }

    /** Its raiders are beaten: its empire remembers the towns that were there, and the nearest pilot has a lot of its load. */
    private static void saved(MinecraftServer server, Errand e, List<ServerPlayer> near) {
        Set<UUID> towns = new LinkedHashSet<>();
        Empire empire = Empires.get(e.empire()).orElse(null);
        Spice s = Spice.byId(e.spice()).orElse(null);
        if (empire == null || s == null) return;
        boolean first = true;
        for (ServerPlayer p : near) {
            UUID town = Voyage.town(p).map(Town::id).orElse(null);
            if (town == null) continue;
            Jobs.change(server, town, e.empire(), j -> j.kind() == EmpireJob.Kind.DISTRESS && ErrandRules.trip(j.target()).filter(id -> id == e.id()).isPresent(), j -> j.counted(1));
            EmpireHails.meet(p, town, e.empire(), empire, EmpireDeeds.SPOKE);
            int felt = towns.add(town) ? Standing.feel(server, town, e.empire(), EmpireDeeds.SHIP_HELPED, 1, p).delta() : 0;
            ShipEntity hold = Cargo.shipOf(p).orElse(null);
            Errand now = book(server).errand(e.id()).orElse(e);
            if (first && now.lots() > 0 && hold != null && Cargo.fits(hold, Empires.item(s), SpiceRules.LOT)) {
                Cargo.put(hold, Empires.item(s), SpiceRules.LOT);
                Live v = lives.get().get(e.id());
                if (v != null && v.ship != null) sold(v.ship, e, 1);
                Notify.news(p, Notify.Tone.NEWS, "voyage.errand.saved_gift", empire.name(), SpiceRules.LOT, spice(e), felt);
            } else Notify.news(p, Notify.Tone.NEWS, "voyage.errand.saved", empire.name(), felt);
            first = false;
        }
    }

    // ---- jobs about them --------------------------------------------------------------------------------------

    /** A trip's job for a town: to see it in, or to come to its help. */
    private static EmpireJob job(EmpireJob.Kind kind, Errand e, int star) {
        return new EmpireJob(kind, ErrandRules.target(star, e.id()), 1, kind == EmpireJob.Kind.DISTRESS ? ErrandRules.RESCUE_PAY : ErrandRules.ESCORT_PAY, ErrandRules.JOB_STANDING);
    }

    private static String why(MinecraftServer server, EmpireJob.Kind kind, Errand e, int star) {
        return Notify.text(kind == EmpireJob.Kind.DISTRESS ? "voyage.errand.why_distress" : "voyage.errand.why_escort", spice(e), star(server, e.to()), star(server, star)).getString();
    }

    /** What an empire asks of a town about its freighters now: help for one in trouble, else company for one that is setting out. */
    private static List<EmpireJob> asks(MinecraftServer server, UUID town, String empire) {
        List<EmpireJob> out = new ArrayList<>();
        ErrandBook b = book(server);
        Set<Long> promised = promises(server), flown = Escorts.trips(server);
        boolean waits = false;
        for (Errand e : b.out()) {
            if (!e.empire().equals(empire) || flown.contains(e.id())) continue;
            Place at = place(server, e, b.clock()).orElse(null);
            if (at != null && troubled(e)) out.add(0, job(EmpireJob.Kind.DISTRESS, e, at.star).withChain("", why(server, EmpireJob.Kind.DISTRESS, e, at.star)));
            waits |= promised.contains(e.id()); // one of theirs waits at a time, so the rest keep flying
        }
        if (!waits) b.out().stream().filter(e -> e.empire().equals(empire) && free(server, e)).findFirst()
                .ifPresent(e -> out.add(job(EmpireJob.Kind.ESCORT, e, e.to()).withChain("", why(server, EmpireJob.Kind.ESCORT, e, e.from()))));
        return out;
    }

    /** Whether a trip can be promised an escort: on its way out, whole, with something aboard, and with nobody yet. */
    private static boolean free(MinecraftServer server, Errand e) {
        return ErrandRules.joinable(e, book(server).clock()) && e.lots() > 0 && !troubled(e) && !Escorts.trips(server).contains(e.id()) && !promises(server).contains(e.id());
    }

    /** Whether a freighter that is hailed would take this town's pilot along. */
    static boolean wantsEscort(MinecraftServer server, Errand e) {
        return free(server, e);
    }

    /** A pilot offers a freighter company: its empire opens the job, and it flies with them from here. */
    static boolean escort(ServerPlayer p, UUID town, Errand e) {
        return free(p.server, e) && Jobs.offer(p.server, town, e.empire(), job(EmpireJob.Kind.ESCORT, e, e.to()), why(p.server, EmpireJob.Kind.ESCORT, e, e.from()));
    }

    /** Whether a town has a job open about a trip. */
    private static boolean has(MinecraftServer server, UUID town, Errand e) {
        EmpireRealms.Board b = EmpireRealms.Data.get(server).boards.get(Empires.key(town, e.empire()));
        return b != null && b.open.stream().anyMatch(j -> j.done() < j.need() && ErrandRules.trip(j.target()).filter(id -> id == e.id()).isPresent());
    }

    /** The trips some town has promised to see in. A job about one that is over, gone or safe is taken back, and nobody minds. */
    private static Set<Long> promises(MinecraftServer server) {
        ErrandBook b = book(server);
        Set<Long> out = new HashSet<>(), flown = Escorts.trips(server);
        record Over(UUID town, String empire, EmpireJob job) {}
        List<Over> over = new ArrayList<>();
        EmpireRealms.Data.get(server).boards.forEach((k, board) -> {
            for (EmpireJob j : board.open) {
                Long id = j.done() >= j.need() ? null : ErrandRules.trip(j.target()).orElse(null);
                if (id == null) continue;
                int cut = k.indexOf('|');
                UUID town = UUID.fromString(k.substring(0, cut));
                Errand e = b.errand(id).orElse(null);
                boolean on = e != null && (j.kind() == EmpireJob.Kind.DISTRESS ? troubled(e) : flown.contains(id) || ErrandRules.joinable(e, b.clock()));
                if (!on) over.add(new Over(town, k.substring(cut + 1), j));
                else if (j.kind() == EmpireJob.Kind.ESCORT) {
                    out.add(id);
                    Talks.tell(server, town, e.from()); // where to meet it is on their map
                    Talks.tell(server, town, e.to());
                }
            }
        });
        over.forEach(o -> Jobs.over(server, o.town, o.empire, o.job));
        return out;
    }

    /** Where an escort's freighter sets out from, for the job's line. */
    static Optional<Star> from(MinecraftServer server, EmpireJob j) {
        return ErrandRules.trip(j.target()).flatMap(id -> book(server).errand(id)).flatMap(e -> Galaxies.galaxy(server).star(e.from()));
    }

    /** Where a pilot who is near enough meets a freighter that may fly with them. */
    static Optional<Vec3> joins(ServerPlayer p, Errand e) {
        if (!ErrandRules.joinable(e, book(p.server).clock()) || troubled(e)) return Optional.empty();
        Live v = lives.get().get(e.id());
        if (v != null && v.ship != null && (v.ship.adrift() || v.ship.boarded() || v.ship.leaving())) return Optional.empty();
        return place(p.server, e, book(p.server).clock()).map(Place::at).filter(at -> Deep.systemOf(p).filter(s -> s.address() == e.from()).isPresent()
                && at.distanceTo(p.position()) <= ErrandRules.HAIL).map(at -> v != null && v.ship != null ? v.ship.position() : at);
    }

    /** It flies with a pilot from here: its own ship makes room for the one beside them. */
    static void handOver(MinecraftServer server, long id) {
        Live v = lives.get().remove(id);
        if (v != null && v.ship != null) v.ship.discard();
    }

    /** Seen in by a pilot: its load lands at once. */
    static void seenIn(MinecraftServer server, long id) {
        book(server).errand(id).ifPresent(e -> land(server, e));
    }

    /** Its pilot left it: it goes on alone from where it was, and raiders who have had their try don't come again. */
    static void goesOn(MinecraftServer server, long id, boolean attacked) {
        if (attacked) Data.get(server).update(b -> b.change(id, Errand::calm));
    }

    /** It was brought down beside its pilot. */
    static void sunk(MinecraftServer server, long id) {
        book(server).errand(id).ifPresent(e -> lost(server, e, null));
    }

    /** A freighter one jump from a pilot calls for help: once a day, never in a fight. Whether one did. */
    private static boolean distress(ServerPlayer p, double reach) {
        MinecraftServer server = p.server;
        Star here = Deep.systemOf(p).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        ShipEntity ship = Jumps.piloting(p).orElse(null);
        long today = WorldClock.day(server);
        if (here == null || town == null || ship == null || calledOn.get().getOrDefault(p.getUUID(), -1L) == today || server.getWorldData().getDifficulty() == Difficulty.PEACEFUL) return false;
        Data d = Data.get(server);
        long clock = d.get().clock();
        for (Errand e : d.get().out()) {
            Place at = place(server, e, clock).orElse(null);
            Star there = at == null ? null : Galaxies.galaxy(server).star(at.star).orElse(null);
            if (there == null || at.star == here.address() || here.distance(there) > reach || troubled(e) || Escorts.trips(server).contains(e.id())) continue;
            if (lives.get().containsKey(e.id()) || !pilots(server, at.star).isEmpty() || !answers(p, ship, town.id(), e, true)) continue;
            calledOn.get().put(p.getUUID(), today);
            Live v = new Live();
            v.trouble = true;
            v.called = p.getUUID();
            lives.get().put(e.id(), v);
            Talks.tell(server, town.id(), at.star);
            boolean job = Jobs.offer(server, town.id(), e.empire(), job(EmpireJob.Kind.DISTRESS, e, at.star), why(server, EmpireJob.Kind.DISTRESS, e, at.star));
            Notify.chat(p, Notify.Tone.DANGER, job ? "voyage.errand.distress_job" : "voyage.errand.distress", Empires.get(e.empire()).map(Empire::name).orElse(""), there.name(), ErrandRules.CALLED_HOLDS_OUT / 60);
            return true;
        }
        return false;
    }

    // ---- prices -----------------------------------------------------------------------------------------------

    private static boolean plenty(MinecraftServer server, int star, Spice s) {
        return Empires.glut(server, Galaxies.STAR + star, s) >= ErrandRules.counts(ErrandRules.LOTS, SpiceRules.GLUT_STEP);
    }

    /** What a place pays today for a spice, given what it would: more where it has run short of it. */
    static int price(MinecraftServer server, String place, Spice s, int today, boolean allied) {
        Integer star = Galaxies.starTarget(place).orElse(null);
        if (star == null || !book(server).isShort(star, s.id) || plenty(server, star, s)) return today;
        return ErrandRules.shortPrice(today, s.base * SpiceRules.glutFactor(Empires.glut(server, place, s)) * (allied ? SpiceRules.ALLIED : 1));
    }

    static String star(MinecraftServer server, int address) {
        return Galaxies.galaxy(server).star(address).map(Star::name).orElse("?");
    }

    static Component spice(Errand e) {
        return Spice.byId(e.spice()).map(s -> (Component) Component.translatable(Empires.item(s).getDescriptionId())).orElse(Component.empty());
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static ErrandBook forTestsBook(MinecraftServer server) {
        return book(server);
    }

    public static void forTestsSet(MinecraftServer server, ErrandBook b) {
        lives.get().values().forEach(v -> {
            if (v.ship != null) v.ship.discard();
            v.raiders.forEach(Entity::discard);
        });
        lives.get().clear();
        visits.get().clear();
        calledOn.get().clear();
        Data.get(server).update(old -> b);
    }

    public static Data forTestsReload(MinecraftServer server) {
        return new Data(Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, Data.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess())).getOrThrow());
    }

    /** A second passing for every trip and for these players, though they aren't on the server's list. */
    public static void forTestsSecond(MinecraftServer server, ServerPlayer... players) {
        for (ServerPlayer p : players) second(p);
        second(server);
    }

    public static void forTestsLook(MinecraftServer server) {
        look(server);
    }

    public static boolean forTestsDistress(ServerPlayer p, double reach) {
        return distress(p, reach);
    }

    public static void forTestsRadio(ServerPlayer p, ErrandRules.Radio r) {
        radio(p, r);
    }

    /** Where a trip is now. */
    public static Optional<Vec3> forTestsAt(MinecraftServer server, long id) {
        return book(server).errand(id).flatMap(e -> place(server, e, book(server).clock())).map(Place::at);
    }

    @Nullable
    public static CorsairEntity forTestsShip(long id) {
        Live v = lives.get().get(id);
        return v == null ? null : v.ship;
    }

    public static List<CorsairEntity> forTestsRaiders(long id) {
        Live v = lives.get().get(id);
        return v == null ? List.of() : List.copyOf(v.raiders);
    }
}
