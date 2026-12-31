package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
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
import dev.primordia.core.voyage.errand.Captains;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.core.voyage.errand.ErrandBook;
import dev.primordia.core.voyage.errand.ErrandRules;
import dev.primordia.core.voyage.mind.EmpireMind;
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
 * The empires' ships on their errands ({@link ErrandRules}, docs/empires-and-spice.md). What an empire picks on its turn is done
 * by ships: settlers, builders, war fleets and envoys change nothing until they land, and nothing at all if they are lost
 * ({@link EmpireMinds#lands}). Patrols keep Corsairs off. A freighter carries a real load of spice from a star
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
        private static final Codec<Errand.Kind> TRIP_KIND = WorldCodecs.byId(Errand.Kind::byId, k -> k.id, "errand kind"); // a trip of a kind nobody knows is left out, not made a freighter
        private static final Codec<Errand> ERRAND = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("Id").forGetter(Errand::id),
                Codec.STRING.fieldOf("Empire").forGetter(Errand::empire),
                Codec.INT.fieldOf("From").forGetter(Errand::from),
                Codec.INT.fieldOf("To").forGetter(Errand::to),
                Codec.STRING.fieldOf("Spice").forGetter(Errand::spice),
                Codec.INT.fieldOf("Lots").forGetter(Errand::lots),
                Codec.LONG.fieldOf("Leaves").forGetter(Errand::leaves),
                WorldCodecs.flag("Trouble").forGetter(Errand::trouble),
                WorldCodecs.unless(Codec.LONG, "Waited", 0L).forGetter(Errand::waited),
                TRIP_KIND.optionalFieldOf("Kind", Errand.Kind.FREIGHT).forGetter(Errand::kind),
                WorldCodecs.unless(Codec.STRING, "Other", "").forGetter(Errand::other)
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
        private static final Codec<ErrandBook.Loss> LOSS = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("Empire").forGetter(ErrandBook.Loss::empire),
                TRIP_KIND.fieldOf("Kind").forGetter(ErrandBook.Loss::kind),
                Codec.INT.fieldOf("Times").forGetter(ErrandBook.Loss::times)
        ).apply(i, ErrandBook.Loss::new));
        private static final Codec<ErrandBook.Missing> MISSING = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("Empire").forGetter(ErrandBook.Missing::empire),
                Codec.INT.fieldOf("Captain").forGetter(ErrandBook.Missing::captain),
                TRIP_KIND.fieldOf("Kind").forGetter(ErrandBook.Missing::kind),
                Codec.INT.fieldOf("From").forGetter(ErrandBook.Missing::from),
                Codec.INT.fieldOf("To").forGetter(ErrandBook.Missing::to),
                Codec.INT.fieldOf("Star").forGetter(ErrandBook.Missing::star),
                Codec.LONG.fieldOf("Since").forGetter(ErrandBook.Missing::since)
        ).apply(i, ErrandBook.Missing::new));
        private static final Codec<ErrandBook.Word> WORD = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("Town").forGetter(ErrandBook.Word::town),
                Codec.STRING.fieldOf("Empire").forGetter(ErrandBook.Word::empire),
                Codec.INT.fieldOf("Captain").forGetter(ErrandBook.Word::captain),
                WorldCodecs.byId(Captains.Deed::byId, k -> k.id, "captain's memory").fieldOf("Deed").forGetter(ErrandBook.Word::deed)
        ).apply(i, ErrandBook.Word::new));
        private static final Codec<ErrandBook.Load> LOAD = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("Id").forGetter(ErrandBook.Load::id),
                Codec.STRING.fieldOf("Town").forGetter(ErrandBook.Load::town),
                Codec.STRING.fieldOf("Planet").forGetter(ErrandBook.Load::planet),
                Codec.STRING.fieldOf("Post").forGetter(ErrandBook.Load::post),
                Codec.STRING.fieldOf("Spice").forGetter(ErrandBook.Load::spice),
                Codec.INT.fieldOf("Lots").forGetter(ErrandBook.Load::lots),
                Codec.INT.fieldOf("Paid").forGetter(ErrandBook.Load::paid)
        ).apply(i, ErrandBook.Load::new));
        private static final Codec<ErrandBook.Taken> TAKEN = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("Town").forGetter(ErrandBook.Taken::town),
                Codec.STRING.fieldOf("Empire").forGetter(ErrandBook.Taken::empire),
                Codec.STRING.fieldOf("Spice").forGetter(ErrandBook.Taken::spice),
                Codec.INT.fieldOf("Count").forGetter(ErrandBook.Taken::count),
                Codec.LONG.fieldOf("Since").forGetter(ErrandBook.Taken::since)
        ).apply(i, ErrandBook.Taken::new));
        static final Codec<ErrandBook> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.LONG, "Clock", 0L).forGetter(ErrandBook::clock),
                WorldCodecs.field(Codec.LONG, "Next", 1L).forGetter(ErrandBook::next),
                WorldCodecs.field(WorldCodecs.list(ERRAND), "Out", List.<Errand>of()).forGetter(ErrandBook::out),
                WorldCodecs.field(WorldCodecs.list(LANDED), "Landed", List.<ErrandBook.Landed>of()).forGetter(ErrandBook::landed),
                WorldCodecs.field(WorldCodecs.list(SHORT), "Shorts", List.<ErrandBook.Short>of()).forGetter(ErrandBook::shorts),
                WorldCodecs.unless(WorldCodecs.list(LOSS), "Losses", List.<ErrandBook.Loss>of()).forGetter(ErrandBook::losses),
                WorldCodecs.unless(WorldCodecs.list(WORD), "Words", List.<ErrandBook.Word>of()).forGetter(ErrandBook::words),
                WorldCodecs.unless(WorldCodecs.list(MISSING), "Missing", List.<ErrandBook.Missing>of()).forGetter(ErrandBook::missing),
                WorldCodecs.unless(WorldCodecs.list(LOAD), "Loads", List.<ErrandBook.Load>of()).forGetter(ErrandBook::loads),
                WorldCodecs.unless(WorldCodecs.list(TAKEN), "Taken", List.<ErrandBook.Taken>of()).forGetter(ErrandBook::taken)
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
        /** Those that fly with it, and how many of them all are out of it for good. */
        final List<CorsairEntity> wings = new ArrayList<>();
        int down;
        /** The towns that fired on it. */
        final Set<UUID> foes = new HashSet<>();
        /** The towns this patrol has asked for stolen spice, and since when they have been near it, on the errands' clock. */
        final Map<UUID, Long> asked = new HashMap<>();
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
        Harbour.register();
    }

    static ErrandBook book(MinecraftServer server) {
        return Data.get(server).get();
    }

    static void update(MinecraftServer server, java.util.function.UnaryOperator<ErrandBook> f) {
        Data.get(server).update(f);
    }

    // ---- once a second ----------------------------------------------------------------------------------------

    /** Every trip goes on by a second, if anyone is on. */
    static void second(MinecraftServer server) {
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        Data d = Data.get(server);
        Set<Long> held = new HashSet<>();
        Set<Long> flown = Escorts.trips(server), promised = promises(server), waits = new HashSet<>();
        held.addAll(flown);
        for (Errand e : d.get().out())
            if (!flown.contains(e.id()) && (promised.contains(e.id()) && d.get().clock() >= e.leaves() || underfoot(server, e, d.get().clock()))) waits.add(e.id());
        for (Errand e : d.get().out()) if (waits.contains(e.id()) && e.waited() < ErrandRules.WAITS) held.add(e.id());
        lives.get().forEach((id, v) -> { if (v.trouble || v.ship != null && (v.ship.adrift() || v.ship.boarded())) held.add(id); });
        d.update(b -> {
            ErrandBook now = b.pass(20, held);
            for (long id : waits) now = now.change(id, e -> e.waiting(20));
            return now;
        });
        if (d.get().clock() % ErrandRules.LOOK < 20) look(server);
        for (Errand e : d.get().out()) if (!flown.contains(e.id())) step(server, e);
        lives.get().keySet().removeIf(id -> d.get().errand(id).isEmpty());
        pay(server);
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
            if (v.ship == null) launch(p, e, v, at);
            if (e.kind() == Errand.Kind.PATROL && v.ship != null && seeks(p, e, v)) continue;
            if (v.ship != null && !needed) call(p, e, "voyage.errand.passes");
        }
    }

    /** Now and then: whether another trip starts, and which shortages have been made good. */
    private static void look(MinecraftServer server) {
        Data d = Data.get(server);
        scatter(server);
        for (ErrandBook.Short s : d.get().shorts())
            if (s.on() && Spice.byId(s.spice()).filter(x -> plenty(server, s.star(), x)).isPresent()) d.update(b -> b.filled(s.star(), s.spice()));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (server.overworld().getRandom().nextInt(ErrandRules.CALLS) == 0) distress(p, Jumps.reach(p));
        Set<Integer> here = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) here.add(Galaxies.at(p).address());
        Set<Integer> homes = new HashSet<>();
        for (String empire : EmpireRealms.realms(server).keySet()) Harbour.home(server, empire).ifPresent(homes::add);
        ErrandRules.next(d.get(), stops(server, here), here, homes, EmpireLand.REACH, (a, b) -> Empires.between(server, a, b) != Stance.WAR,
                new java.util.Random(server.overworld().getRandom().nextLong())).ifPresent(e -> d.update(b -> b.start(e)));
        int roll = server.overworld().getRandom().nextInt(ErrandRules.PATROLS);
        if (roll > 0) here.removeIf(star -> roll > ErrandRules.SEEKS || server.getPlayerList().getPlayers().stream().noneMatch(p -> Galaxies.at(p).address() == star && wanted(p, EmpireRealms.land(server).get(star)).isPresent())); // they send more after spice of theirs
        patrol(server, here);
    }

    /** An empire whose headquarters was taken by force has nobody to send ships: those that are out make for the largest star it has left. */
    private static void scatter(MinecraftServer server) {
        for (String empire : book(server).out().stream().map(Errand::empire).distinct().toList()) {
            if (!Harbour.fallen(server, empire)) continue;
            int refuge = EmpireLand.of(EmpireRealms.land(server), empire).stream().map(Galaxies.galaxy(server)::star).flatMap(Optional::stream).filter(s -> !planets(server, s).isEmpty())
                    .max(Comparator.comparingInt((Star s) -> s.planets().size()).thenComparingInt(Star::address)).map(Star::address).orElse(-1);
            Data.get(server).update(b -> refuge < 0 ? b.gone(empire) : b.scatter(empire, refuge));
        }
    }

    // ---- what empires do on their turns -----------------------------------------------------------------------

    /**
     * An empire sends ships to do what it picked on its turn. False if it can't, because it has no ship to spare or no world to
     * fly from or to: then it is done at once, as it was before there were ships.
     */
    static boolean carries(MinecraftServer server, String empire, EmpireMind.Choice c) {
        Errand.Kind kind = switch (c.act()) {
            case SETTLE -> Errand.Kind.SETTLERS;
            case DEVELOP -> Errand.Kind.BUILDERS;
            case RAID -> Errand.Kind.FLEET;
            case ALLY -> Errand.Kind.ENVOY;
            case WAR -> null; // words
        };
        if (kind == null) return false;
        if (Harbour.fallen(server, empire)) return true; // nobody is left to send them
        ErrandBook b = book(server);
        if (ErrandRules.under(b, kind, empire, c.star())) return true; // they are on their way
        Star to = Galaxies.galaxy(server).star(c.star()).orElse(null);
        Star from = to == null || !ErrandRules.room(b, empire) || planets(server, to).isEmpty() ? null : from(server, empire, to).orElse(null);
        if (from == null) return false;
        if (b.losses(empire, kind) >= ErrandRules.LOST_BEFORE_SURE) {
            done(server, empire, kind);
            return false;
        }
        java.util.Random r = new java.util.Random(server.overworld().getRandom().nextLong());
        Errand e = Errand.of(kind, empire, from.address(), to.address(), kind == Errand.Kind.FLEET || kind == Errand.Kind.ENVOY ? c.target() : "",
                b.clock() + r.nextInt((int) ErrandRules.LOOK), false);
        Errand set = ErrandRules.troubled(b, e, r) ? Errand.of(kind, empire, e.from(), e.to(), e.other(), e.leaves(), true) : e;
        Data.get(server).update(x -> x.start(set));
        return true;
    }

    /** An empire did what it sent a ship of this kind for, so it begins its count of lost ones again. */
    static void done(MinecraftServer server, String empire, Errand.Kind kind) {
        Data.get(server).update(b -> b.done(empire, kind));
    }

    /** Where an empire's ships set out for a star from: its home if that is in reach, else its nearest star. */
    private static Optional<Star> from(MinecraftServer server, String empire, Star to) {
        Galaxy g = Galaxies.galaxy(server);
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(empire);
        List<Star> own = EmpireLand.of(EmpireRealms.land(server), empire).stream().map(g::star).flatMap(Optional::stream)
                .filter(s -> s.address() != to.address() && !planets(server, s).isEmpty()).toList();
        return own.stream().filter(s -> realm != null && s.address() == realm.home() && s.distance(to) <= EmpireLand.REACH).findFirst()
                .or(() -> own.stream().min(Comparator.comparingDouble((Star s) -> s.distance(to)).thenComparingInt(Star::address)));
    }

    /** A patrol sets out where a pilot is in an empire's space, for its nearest other star. */
    private static void patrol(MinecraftServer server, Set<Integer> here) {
        for (int star : new java.util.TreeSet<>(here)) {
            String empire = EmpireRealms.land(server).get(star);
            Star at = Galaxies.galaxy(server).star(star).orElse(null);
            ErrandBook b = book(server);
            if (at == null || empire == null || Harbour.fallen(server, empire) || Empires.get(empire).map(Empire::core).orElse(true) || ErrandRules.full(b) || planets(server, at).isEmpty()
                    || b.out().stream().anyMatch(e -> e.kind() == Errand.Kind.PATROL && e.empire().equals(empire))) continue;
            Star next = EmpireLand.of(EmpireRealms.land(server), empire).stream().map(Galaxies.galaxy(server)::star).flatMap(Optional::stream)
                    .filter(s -> s.address() != star && !planets(server, s).isEmpty()).min(Comparator.comparingDouble((Star s) -> s.distance(at)).thenComparingInt(Star::address)).orElse(null);
            if (next != null) Data.get(server).update(x -> x.start(Errand.of(Errand.Kind.PATROL, empire, star, next.address(), "", x.clock(), false)));
        }
    }

    /** Whether a patrol keeps Corsairs off whoever flies where this player is. */
    static boolean patrolled(ServerPlayer p) {
        return ErrandRules.patrolled(book(p.server), Galaxies.at(p).address());
    }

    /** Whether settlers or builders are about to land where somebody is on the ground: they wait until nobody is. */
    private static boolean underfoot(MinecraftServer server, Errand e, long clock) {
        return (e.kind() == Errand.Kind.SETTLERS || e.kind() == Errand.Kind.BUILDERS) && clock + 20 >= e.lands() && aground(server, e.to());
    }

    /** Whether anyone is on one of a star's planets. */
    static boolean aground(MinecraftServer server, int star) {
        return server.getPlayerList().getPlayers().stream().anyMatch(p -> !p.isSpectator() && Galaxies.at(p).address() == star && Deep.systemOf(p).isEmpty());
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
            out.add(new ErrandRules.Stop(s.address(), x.getValue(), s.x(), s.y(), Harbour.fallen(server, x.getValue()) ? "" : Empires.nativeSpice(server, place).map(n -> n.id).orElse(""),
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
        if (v != null) flock(e, v);
        if (v != null && e.kind().armed() && v.down >= book(server).ships(e)) { // the last of them is out of it
            miss(server, e);
            lost(server, e, v);
            return;
        }
        if (v != null && v.ship != null && v.ship.isRemoved()) {
            CorsairEntity c = v.ship;
            v.ship = null;
            // Shot down, or taken by whoever boarded it.
            if (c.isDeadOrDying() || c.boarded()) {
                miss(server, e);
                lost(server, e, v);
                return;
            }
            // It ran, or mended after it was left adrift, and jumped away: it is between stars, or in.
            if (c.getRemovalReason() == Entity.RemovalReason.DISCARDED) {
                Errand now = e.calm().later(Math.min(0, clock - ErrandRules.LEG - e.leaves()));
                if (clock - e.leaves() < ErrandRules.LEG) d.update(b -> b.change(e.id(), x -> now));
                else land(server, e);
                v.trouble = false; // what was beaten of those beside it stays beaten
                v.raiders.clear();
                v.wings.forEach(EmpireFleets::leave);
                v.wings.clear();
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
                v.wings.forEach(Entity::discard);
                v.wings.clear();
            } else {
                v.ship.goal = v.trouble ? at.at : place(server, e, clock + 20).map(Place::at).orElse(at.at);
                for (int i = 0; i < v.wings.size(); i++) v.wings.get(i).goal = v.ship.goal.add(beside(i));
            }
        }
        if (v.trouble) trouble(server, e, v, at);
        else if (ErrandRules.found(e, clock) && !ErrandRules.patrolled(d.get(), at.star) && server.getWorldData().getDifficulty() != Difficulty.PEACEFUL)
            for (ServerPlayer p : pilots(server, at.star)) if (theirs(server, e, p) && call(p, e, "voyage.errand.trouble")) v.trouble = true;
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
        SystemLayout.Body body = all.get((int) Math.floorMod(e.id(), (long) all.size()));
        Vec3 dock = Harbour.dock(server, e, s).orElse(null); // at its empire's headquarters, from its own place there
        Vec3 a = dock != null ? dock : new Vec3(body.x(), body.y(), body.z());
        double[] gate = Deep.layout(server, s).arrival(other.x() - s.x(), other.y() - s.y());
        double out = leg.leaving() ? leg.along() : 1 - leg.along(); // 0 at the planet, 1 where it jumps
        // It climbs over the middle of the system, clear of the sun, as the star's own merchant does.
        double over = Math.sin(Math.PI * out) * Deep.bodies(server, s).get(0).radius() * 1.8 + (dock != null ? 0 : body.radius() * (1 - out));
        return Optional.of(new Place(s.address(), new Vec3(a.x + (gate[0] - a.x) * out, a.y + (gate[1] - a.y) * out + over, a.z + (gate[2] - a.z) * out)));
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

    /** Its ships are there: one, and those that fly with it, less any that were beaten. */
    private static void launch(ServerPlayer met, Errand e, Live v, Vec3 at) {
        int n = book(met.server).ships(e) - v.down;
        v.wings.forEach(Entity::discard); // any that were left when the one in front was unloaded
        v.wings.clear();
        v.ship = make(met, e, at, false);
        for (int i = 0; v.ship != null && i < n - 1; i++) {
            CorsairEntity c = make(met, e, at.add(beside(i)), true);
            if (c != null) v.wings.add(c);
            else v.down++; // no room for it about here, so it isn't waited for
        }
    }

    /** Where the ones that fly with a ship keep: at either side, a little behind. */
    private static Vec3 beside(int i) {
        return new Vec3(i % 2 == 0 ? 14 : -14, 3, 14 * (1 + i / 2));
    }

    /** Whether a ship is out of a fight for good. */
    private static boolean beaten(CorsairEntity c) {
        return c.isDeadOrDying() || c.boarded() || c.adrift() || c.gaveUp() || c.leaving() || c.getRemovalReason() == Entity.RemovalReason.DISCARDED;
    }

    /** Which of a trip's ships still fly. With the one in front beaten another takes its place, if they are armed. */
    private static void flock(Errand e, Live v) {
        for (var it = v.wings.iterator(); it.hasNext(); ) {
            CorsairEntity c = it.next();
            if (beaten(c)) v.down++;
            if (beaten(c) || c.isRemoved()) it.remove();
        }
        if (!e.kind().armed() || v.ship == null || !beaten(v.ship)) return;
        v.down++;
        v.ship = v.wings.isEmpty() ? null : v.wings.remove(0);
    }

    @Nullable
    private static CorsairEntity make(ServerPlayer met, Errand e, Vec3 at, boolean wing) {
        ServerLevel level = met.serverLevel();
        Empire empire = Empires.get(e.empire()).orElse(null);
        CorsairEntity c = empire == null ? null : Voids.EMPIRE_SHIP.get().create(level);
        int about = level.getEntitiesOfClass(CorsairEntity.class, new AABB(at, at).inflate(EmpireFleets.FAR), Entity::isAlive).size();
        if (c == null || FleetRules.room(1, about) == 0) return null;
        c.step = Voids.strength(level, at, e.empire());
        boolean armed = wing || e.kind().armed();
        c.flyFor(e.empire(), empire, armed ? ShipKind.INTERCEPTOR : ShipKind.MERCHANT, armed ? CorsairEntity.Duty.WING : CorsairEntity.Duty.TRADE, Voids.random(level));
        if (!e.freight()) c.setCustomName(Notify.text("voyage.fleet.of", bare(empire), what(e)));
        if (!armed) load(c, e);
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
        v.wings.forEach(Entity::discard);
        v.wings.clear();
        if (c == null || c.isRemoved() || c.adrift() || c.boarded() || !(c.level() instanceof ServerLevel sl)) return;
        sl.sendParticles(ParticleTypes.REVERSE_PORTAL, c.getX(), c.getY() + 1, c.getZ(), 40, 1, 0.6, 1, 0.2);
        c.discard();
    }

    /** The trip this ship is on, if it is on one. */
    static Optional<Errand> of(CorsairEntity c) {
        for (var x : lives.get().entrySet())
            if (x.getValue().ship == c || x.getValue().wings.contains(c)) return book(java.util.Objects.requireNonNull(c.level().getServer())).errand(x.getKey());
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

    /** A town fired on a ship that is on an errand: those that fight, fight it from now on. */
    public static void struck(CorsairEntity c, UUID town) {
        for (Live v : lives.get().values()) if (v.ship == c || v.wings.contains(c)) v.foes.add(town);
    }

    /** Whether an armed ship on an errand fights this town: only one that fired on its own. */
    public static boolean fights(CorsairEntity c, UUID town) {
        return lives.get().values().stream().anyMatch(v -> v.foes.contains(town) && (v.ship == c || v.wings.contains(c)));
    }

    // ---- how it ends ------------------------------------------------------------------------------------------

    /** Its captain is missing, last heard from where it was. */
    private static void miss(MinecraftServer server, Errand e) {
        ErrandBook b = book(server);
        int star = ErrandRules.leg(e, b.clock()).map(ErrandRules.Leg::star).orElse(b.clock() < e.leaves() ? e.from() : e.to());
        Data.get(server).update(x -> x.miss(e, star));
    }

    /** It is in. One that set out from its empire's headquarters goes back there, with nothing aboard. */
    private static void land(MinecraftServer server, Errand e) {
        boolean loaded = book(server).loaded(e.id()).isPresent(); // the town is paid in a moment (pay), and its price fell when it was sold
        if (ErrandRules.returns(e, Harbour.home(server, e.empire()).filter(h -> h == e.from()).isPresent()))
            Data.get(server).update(b -> b.start(Errand.of(Errand.Kind.HOME, e.empire(), e.to(), e.from(), "", b.clock(), false), Captains.of(e)));
        Data.get(server).update(b -> b.land(e.id()));
        if (!e.freight()) {
            if (e.kind().act) EmpireMinds.lands(server, e);
            return;
        }
        if (!loaded) Spice.byId(e.spice()).ifPresent(s -> Empires.landed(server, Galaxies.STAR + e.to(), s, ErrandRules.counts(e.lots(), SpiceRules.GLUT_STEP)));
    }

    /** It was brought down, or taken: the post goes short. Whoever did it is remembered for it where it was hit ({@link EmpireFleets#downed}). */
    private static void lost(MinecraftServer server, Errand e, @Nullable Live v) {
        if (v != null) {
            v.raiders.clear();
            stopped(server, e, v.foes);
            v.wings.forEach(EmpireFleets::leave); // with whoever they flew with gone, they go home
        }
        lives.get().remove(e.id());
        ErrandBook.Load load = book(server).loaded(e.id()).orElse(null);
        // Another town's doing isn't the town's loss: its empire pays all the same.
        if (load != null) {
            boolean theirs = v == null || v.foes.isEmpty() || v.foes.contains(UUID.fromString(load.town()));
            Data.get(server).update(b -> theirs ? b.lose(e.id()).settled(e.id()) : b.lose(e.id()));
            if (theirs) tell(server, load, "voyage.outpost.load_lost", Climates.name(load.planet()));
            return;
        }
        if (!e.freight()) {
            Data.get(server).update(b -> b.lose(e.id()));
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                int at = Galaxies.at(p).address();
                if ((at == e.to() || at == e.from()) && Voyage.town(p).isPresent())
                    Notify.chat(p, Notify.Tone.NEWS, "voyage.errand.never." + e.kind().id, Empires.get(e.empire()).map(Errands::bare).orElse(""), star(server, e.to()));
            }
            return;
        }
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

    /** Towns stopped a ship: its captain remembers, an envoy's hosts blame them too, and whoever sent them for it has the job done. */
    private static void stopped(MinecraftServer server, Errand e, Set<UUID> towns) {
        for (UUID town : towns) {
            if (e.kind() == Errand.Kind.PATROL) Data.get(server).update(b -> b.forgave(town.toString(), e.empire())); // beaten, they ask no more: that costs standing instead
            if (e.freight() && e.lots() > 0) Data.get(server).update(b -> b.took(town.toString(), e.empire(), e.spice(), dev.primordia.core.voyage.fight.AdriftRules.handed(e.lots() * SpiceRules.LOT)));
            if (book(server).remembered(town.toString(), e).filter(d -> d == Captains.Deed.ROBBED).isEmpty()) remember(server, town, e, Captains.Deed.DOWNED);
            if (e.kind() == Errand.Kind.ENVOY && Relations.ledger(server).known(Side.town(town), Empire.side(e.other())))
                Standing.feel(server, town, e.other(), EmpireDeeds.ALLY_SHIP_DOWNED);
            for (String giver : EmpireRealms.realms(server).keySet())
                Jobs.change(server, town, giver, j -> j.kind() == EmpireJob.Kind.HINDER && ErrandRules.trip(j.target()).filter(id -> id == e.id()).isPresent(), j -> j.counted(1));
        }
    }

    static void remember(MinecraftServer server, UUID town, Errand e, Captains.Deed deed) {
        Data.get(server).update(b -> b.remember(town.toString(), e, deed));
    }

    /** What a trip's captain is called. */
    static String captain(MinecraftServer server, Errand e) {
        return Captains.name(Empires.seed(server), e.empire(), Captains.of(e));
    }

    /** An empire's name as it stands before a word for one of its ships: "Vashti Exchange", not "the Vashti Exchange". */
    static String bare(Empire e) {
        return e.name().regionMatches(true, 0, "the ", 0, 4) ? e.name().substring(4) : e.name();
    }

    /** An empire's name at the start of a sentence: "The Vashti Exchange". */
    static String first(Empire e) {
        return Character.toUpperCase(e.name().charAt(0)) + e.name().substring(1);
    }

    /** What kind of ship it is, in a word or two. */
    static Component what(Errand e) {
        return Notify.text("voyage.errand.what." + e.kind().id);
    }

    /** It gave up half its load for its passage: the rest is too little to land with, and its empire remembers the town. */
    static void paid(MinecraftServer server, Errand e, @Nullable UUID town, @Nullable ServerPlayer by) {
        if (book(server).errand(e.id()).isEmpty()) return;
        robbed(server, e.empire(), town, by);
        Live v = lives.get().get(e.id());
        if (town != null) {
            remember(server, town, e, Captains.Deed.ROBBED);
            if (v != null) v.foes.add(town);
        }
        lost(server, e, v);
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

    // ---- what a town's routes sold ----------------------------------------------------------------------------

    /**
     * What a colony's route sold to an empire its town has a pact with leaves aboard one of that empire's freighters, and
     * the town is paid when it lands. False if it can't, and the town is paid at once: with nobody of it on, no ship to spare, one of
     * that colony's still out, or no way to fly.
     */
    static boolean ships(MinecraftServer server, dev.primordia.core.voyage.Outpost o, String post, Spice s, int lots, int paid) {
        if (SharedTestWorld.is(server) && forTestsOnline == null) return false;
        String town = o.town().toString(), empire = Empires.postEmpire(server, post, o.town()).orElse("");
        Star from = EmpireRealms.planetStar(server, o.planet()).orElse(null), to = Galaxies.starTarget(post).map(a -> Galaxies.galaxy(server).star(a)).orElseGet(() -> EmpireRealms.planetStar(server, post)).orElse(null);
        ErrandBook b = book(server);
        if (empire.isEmpty() || from == null || to == null || from.address() == to.address() || !EmpireHails.pact(server, o.town(), empire) || !online(server, o.town()) || ErrandRules.full(b)
                || Harbour.fallen(server, empire) || b.loads().stream().anyMatch(l -> l.town().equals(town) && l.planet().equals(o.planet())) || planets(server, from).isEmpty() || planets(server, to).isEmpty()) return false;
        var r = server.overworld().getRandom();
        Errand e = new Errand(0, empire, from.address(), to.address(), s.id, lots, b.clock() + r.nextInt((int) ErrandRules.LOOK), r.nextInt(ErrandRules.TROUBLE) == 0);
        Data.get(server).update(x -> x.load(e, town, o.planet(), post, paid));
        ErrandBook.Load l = book(server).loads().getLast();
        tell(server, l, "voyage.outpost.loaded", Climates.name(o.planet()), lots * SpiceRules.LOT, spice(e), Empires.get(empire).map(Errands::bare).orElse(""), star(server, to.address()), dev.primordia.neoforge.money.Money.text(paid));
        return true;
    }

    /** Towns are paid for loads that are in, or whose ship is out no more for any reason but its loss; and at once where nobody of the town is on any more. */
    private static void pay(MinecraftServer server) {
        for (ErrandBook.Load l : book(server).loads()) {
            UUID town = UUID.fromString(l.town());
            boolean out = book(server).errand(l.id()).isPresent();
            if (out && online(server, town)) continue;
            Live v = lives.get().get(l.id());
            Data.get(server).update(b -> {
                ErrandBook now = b.settled(l.id());
                return !out ? now : v == null || v.ship == null ? now.drop(l.id()) : now.change(l.id(), e -> e.with(0));
            });
            Spice.byId(l.spice()).ifPresent(s -> Outposts.sold(server, town, l.planet(), l.post(), s, l.lots(), l.paid()));
        }
    }

    private static boolean online(MinecraftServer server, UUID town) {
        return forTestsOnline != null ? forTestsOnline : dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).filter(t -> Climates.anyOnline(server, dev.primordia.neoforge.civ.rival.RivalCities.members(server, t))).isPresent();
    }

    private static void tell(MinecraftServer server, ErrandBook.Load l, String key, Object... args) {
        dev.primordia.neoforge.civ.TownSavedData.get(server).get(UUID.fromString(l.town())).ifPresent(t -> Notify.chatAll(server, dev.primordia.neoforge.civ.rival.RivalCities.members(server, t), Notify.Tone.NEWS, key, args));
    }

    /** Whether raiders may come for a ship because of this pilot: one with a town's own load only for a pilot of that town. */
    private static boolean theirs(MinecraftServer server, Errand e, ServerPlayer p) {
        return book(server).loaded(e.id()).map(l -> Voyage.town(p).filter(t -> t.id().toString().equals(l.town())).isPresent()).orElse(true);
    }

    /** The load a trip has aboard for a town, if it is this one's. */
    static Optional<ErrandBook.Load> load(MinecraftServer server, Errand e) {
        return book(server).loaded(e.id());
    }

    // ---- stolen spice -----------------------------------------------------------------------------------------

    /** Spice of an empire's that a pilot's town took, and that is in the hold of the ship they fly. */
    static Optional<ErrandBook.Taken> wanted(ServerPlayer p, @Nullable String empire) {
        ShipEntity hold = Jumps.piloting(p).orElse(null);
        String town = Voyage.town(p).map(t -> t.id().toString()).orElse("");
        return hold == null || empire == null || p.server.getWorldData().getDifficulty() == Difficulty.PEACEFUL ? Optional.empty()
                : book(p.server).taken(town, empire).stream().filter(t -> Spice.byId(t.spice()).filter(s -> Cargo.count(hold, Empires.item(s)) > 0).isPresent()).findFirst();
    }

    /** A patrol asks a pilot who has spice of its empire's aboard for it, once; whoever stays near it without an answer is fired on. Whether it is after them. */
    private static boolean seeks(ServerPlayer p, Errand e, Live v) {
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        ErrandBook.Taken t = town == null || v.foes.contains(town) ? null : wanted(p, e.empire()).orElse(null);
        if (t == null || v.ship == null) return false;
        long now = book(p.server).clock();
        boolean near = v.ship.distanceTo(p) <= ErrandRules.HAIL;
        Long since = v.asked.get(town);
        if (since == null && near) {
            v.asked.put(town, now);
            Notify.chat(p, Notify.Tone.DANGER, "voyage.errand.stolen", Empires.get(e.empire()).map(Errands::bare).orElse(""), spice(t), Component.keybind("key.primordia.hail"), ErrandRules.ANSWERS / 20);
        } else if (since != null && !near && now - since < ErrandRules.ANSWERS) v.asked.put(town, now); // whoever keeps away is left alone
        else if (since != null && near && now - since >= ErrandRules.ANSWERS) {
            v.foes.add(town);
            Notify.chat(p, Notify.Tone.DANGER, "voyage.errand.stolen_fire", Empires.get(e.empire()).map(Errands::bare).orElse(""));
        }
        return true;
    }

    /** They have their spice back, or its worth: this patrol has nothing against the town any more. */
    static void settled(CorsairEntity c, UUID town) {
        for (Live v : lives.get().values()) if (v.ship == c || v.wings.contains(c)) {
            v.foes.remove(town);
            v.asked.remove(town);
        }
    }

    static Component spice(ErrandBook.Taken t) {
        return Spice.byId(t.spice()).map(s -> (Component) Component.translatable(Empires.item(s).getDescriptionId())).orElse(Component.empty());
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
        String name = Empires.get(e.empire()).map(Errands::bare).orElse("");
        Component press = Component.keybind("key.primordia.hail");
        if (key.endsWith("trouble")) Notify.chat(p, Notify.Tone.DANGER, key, name, (int) (at.distanceTo(p.position()) / 10) * 10, what(e));
        else Notify.chat(p, Notify.Tone.NOTE, key, name, star(p.server, e.to()), press, what(e));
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
                miss(server, e);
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
        if (empire == null) return;
        boolean first = true;
        for (ServerPlayer p : near) {
            UUID town = Voyage.town(p).map(Town::id).orElse(null);
            if (town == null) continue;
            Jobs.change(server, town, e.empire(), j -> j.kind() == EmpireJob.Kind.DISTRESS && ErrandRules.trip(j.target()).filter(id -> id == e.id()).isPresent(), j -> j.counted(1));
            EmpireHails.meet(p, town, e.empire(), empire, EmpireDeeds.SPOKE);
            int felt = towns.add(town) ? Standing.feel(server, town, e.empire(), EmpireDeeds.SHIP_HELPED, 1, p).delta() : 0;
            remember(server, town, e, Captains.Deed.HELPED);
            ShipEntity hold = Cargo.shipOf(p).orElse(null);
            Errand now = book(server).errand(e.id()).orElse(e);
            if (first && s != null && now.lots() > 0 && hold != null && Cargo.fits(hold, Empires.item(s), SpiceRules.LOT)) {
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
        String key = kind == EmpireJob.Kind.HINDER ? "why_hinder" : kind == EmpireJob.Kind.DISTRESS ? "why_distress" : "why_escort";
        return e.freight() ? Notify.text("voyage.errand." + key, spice(e), star(server, e.to()), star(server, star)).getString()
                : Notify.text("voyage.errand." + key + (kind == EmpireJob.Kind.DISTRESS ? ".other" : "." + e.kind().id), Empires.get(kind == EmpireJob.Kind.HINDER ? e.empire() : e.other()).map(kind == EmpireJob.Kind.HINDER ? Errands::first : Empire::name).orElse(""),
                star(server, e.to()), star(server, star), what(e)).getString();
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
        // An enemy's settlers, and a fleet that is coming for them, unless the town is that enemy's friend.
        if (server.getWorldData().getDifficulty() != Difficulty.PEACEFUL)
            b.out().stream().filter(e -> !e.empire().equals(empire) && !flown.contains(e.id()) && ErrandRules.stoppable(e, b.clock()) && EmpireRealms.realms(server).containsKey(e.empire())
                    && (e.other().equals(empire) || e.kind() == Errand.Kind.SETTLERS && Empires.between(server, empire, e.empire()) == Stance.WAR)
                    && Relations.get(server, Side.town(town), Empire.side(e.empire())).stance() != Stance.ALLIED && !hired(server, town, e)).findFirst()
                    .ifPresent(e -> out.add(new EmpireJob(EmpireJob.Kind.HINDER, ErrandRules.target(e.to(), e.id()), 1, ErrandRules.HINDER_PAY, ErrandRules.JOB_STANDING)
                            .withChain("", why(server, EmpireJob.Kind.HINDER, e, e.to()))));
        if (!waits) b.out().stream().filter(e -> e.empire().equals(empire) && free(server, e) && !against(server, town, e)).findFirst()
                .ifPresent(e -> out.add(job(EmpireJob.Kind.ESCORT, e, e.to()).withChain("", why(server, EmpireJob.Kind.ESCORT, e, e.from()))));
        return out;
    }

    /** Whether a trip can be promised an escort: on its way out, whole, with something aboard, and with nobody yet. */
    private static boolean free(MinecraftServer server, Errand e) {
        return ErrandRules.joinable(e, book(server).clock()) && (e.freight() ? e.lots() > 0 : e.kind().act) && !troubled(e) && !Escorts.trips(server).contains(e.id()) && !promises(server).contains(e.id());
    }

    /** Whether somebody pays a town to stop a trip already: it is paid for once. */
    private static boolean hired(MinecraftServer server, UUID town, Errand e) {
        return EmpireRealms.Data.get(server).boards.entrySet().stream().anyMatch(x -> x.getKey().startsWith(town.toString()) && x.getValue().open.stream()
                .anyMatch(j -> j.kind() == EmpireJob.Kind.HINDER && ErrandRules.trip(j.target()).filter(id -> id == e.id()).isPresent()));
    }

    /** Whether a trip goes against a friend of a town's. */
    private static boolean against(MinecraftServer server, UUID town, Errand e) {
        return e.kind() == Errand.Kind.FLEET && Relations.get(server, Side.town(town), Empire.side(e.other())).stance() == Stance.ALLIED;
    }

    /** Whether an empire asks a town in its hall to fly with a trip: one that is free, and against no friend of the town's. */
    static boolean offers(MinecraftServer server, UUID town, String empire, Errand e) {
        return e.empire().equals(empire) && free(server, e) && !against(server, town, e);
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

    /** The trips that wait for a town that has promised to see them in, or was sent to stop them. A job about one that is over, gone or safe is taken back, and nobody minds. */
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
                boolean on = e != null && (j.kind() == EmpireJob.Kind.DISTRESS ? troubled(e) : j.kind() == EmpireJob.Kind.HINDER ? !flown.contains(id) && ErrandRules.stoppable(e, b.clock()) : flown.contains(id) || ErrandRules.joinable(e, b.clock()));
                if (!on) over.add(new Over(town, k.substring(cut + 1), j));
                else if (j.kind() == EmpireJob.Kind.ESCORT) {
                    out.add(id);
                    Talks.tell(server, town, e.from()); // where to meet it is on their map
                    Talks.tell(server, town, e.to());
                } else if (j.kind() == EmpireJob.Kind.HINDER) {
                    if (ErrandRules.met(e, b.clock())) out.add(id);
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
        if (!ErrandRules.joinable(e, book(p.server).clock()) || troubled(e) || !theirs(p.server, e, p)) return Optional.empty();
        Live v = lives.get().get(e.id());
        if (v != null && v.ship != null && (v.ship.adrift() || v.ship.boarded() || v.ship.leaving())) return Optional.empty();
        return place(p.server, e, book(p.server).clock()).map(Place::at).filter(at -> Deep.systemOf(p).filter(s -> s.address() == e.from()).isPresent()
                && at.distanceTo(p.position()) <= ErrandRules.HAIL).map(at -> v != null && v.ship != null ? v.ship.position() : at);
    }

    /** It flies with a pilot from here: its own ship makes room for the one beside them. */
    static void handOver(MinecraftServer server, long id) {
        Live v = lives.get().remove(id);
        if (v == null) return;
        if (v.ship != null) v.ship.discard();
        v.wings.forEach(Entity::discard);
    }

    /** Seen in by a town's pilot: it lands at once. Its captain remembers, and whoever a fleet was sent against knows who flew with it. */
    static void seenIn(MinecraftServer server, UUID town, long id) {
        book(server).errand(id).ifPresent(e -> {
            remember(server, town, e, Captains.Deed.HELPED);
            if ((e.kind() == Errand.Kind.SETTLERS || e.kind() == Errand.Kind.BUILDERS) && aground(server, e.to())) { // there, but it waits to land until nobody is underfoot
                Data.get(server).update(b -> b.change(id, x -> x.calm().later(b.clock() + 20 - x.lands())));
                return;
            }
            if (e.kind() == Errand.Kind.FLEET && Relations.ledger(server).known(Side.town(town), Empire.side(e.other()))) Standing.feel(server, town, e.other(), EmpireDeeds.SIDED_AGAINST);
            land(server, e);
        });
    }

    /** Its pilot left it: it goes on alone from where it was, and raiders who have had their try don't come again. */
    static void goesOn(MinecraftServer server, long id, boolean attacked) {
        if (attacked) Data.get(server).update(b -> b.change(id, Errand::calm));
    }

    /** It was brought down beside its pilot. */
    static void sunk(MinecraftServer server, long id) {
        book(server).errand(id).ifPresent(e -> {
            miss(server, e);
            lost(server, e, null);
        });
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
            if (there == null || !e.freight() && (!e.trouble() || !ErrandRules.alone(d.get(), e)) || !theirs(server, e, p) || at.star == here.address() || here.distance(there) > reach || troubled(e) || Escorts.trips(server).contains(e.id())) continue;
            if (lives.get().containsKey(e.id()) || !pilots(server, at.star).isEmpty() || !answers(p, ship, town.id(), e, true)) continue;
            calledOn.get().put(p.getUUID(), today);
            Live v = new Live();
            v.trouble = true;
            v.called = p.getUUID();
            lives.get().put(e.id(), v);
            Talks.tell(server, town.id(), at.star);
            boolean job = Jobs.offer(server, town.id(), e.empire(), job(EmpireJob.Kind.DISTRESS, e, at.star), why(server, EmpireJob.Kind.DISTRESS, e, at.star));
            Notify.chat(p, Notify.Tone.DANGER, job ? "voyage.errand.distress_job" : "voyage.errand.distress", Empires.get(e.empire()).map(Errands::bare).orElse(""), there.name(), ErrandRules.CALLED_HOLDS_OUT / 60);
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

    /** Set by a test that wants what a route sells to go by ship: whether its town counts as on. */
    @Nullable public static Boolean forTestsOnline;

    public static boolean forTestsShips(MinecraftServer server, dev.primordia.core.voyage.Outpost o, String post, Spice s, int lots, int paid) {
        return ships(server, o, post, s, lots, paid);
    }

    public static void forTestsSunk(MinecraftServer server, long id) {
        sunk(server, id);
    }

    public static void forTestsLost(MinecraftServer server, long id) {
        book(server).errand(id).ifPresent(e -> lost(server, e, lives.get().get(id)));
    }

    public static ErrandBook forTestsBook(MinecraftServer server) {
        return book(server);
    }

    public static void forTestsSet(MinecraftServer server, ErrandBook b) {
        lives.get().values().forEach(v -> {
            if (v.ship != null) v.ship.discard();
            v.wings.forEach(Entity::discard);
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

    /** The ships that fly with a trip's own. */
    public static List<CorsairEntity> forTestsWings(long id) {
        Live v = lives.get().get(id);
        return v == null ? List.of() : List.copyOf(v.wings);
    }

    public static boolean forTestsCarries(MinecraftServer server, String empire, EmpireMind.Choice c) {
        return carries(server, empire, c);
    }

    /** What an empire would ask of a town about the ships that are out. */
    public static List<EmpireJob> forTestsAsks(MinecraftServer server, UUID town, String empire) {
        return asks(server, town, empire);
    }

    public static List<CorsairEntity> forTestsRaiders(long id) {
        Live v = lives.get().get(id);
        return v == null ? List.of() : List.copyOf(v.raiders);
    }
}
