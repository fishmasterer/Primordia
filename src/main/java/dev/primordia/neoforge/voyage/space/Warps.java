package dev.primordia.neoforge.voyage.space;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.galaxy.AutoRoute;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.DeepRules;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.Routes;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.AddOn;
import dev.primordia.core.voyage.ship.PowerRules;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.StarTravel;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.AddOns;
import dev.primordia.neoforge.voyage.Autopilot;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.core.voyage.fight.StopRules;
import dev.primordia.neoforge.voyage.GloamStops;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What picking something on the galaxy map does while ships fly in space. Somewhere round this star becomes your
 * course, to fly to yourself. Another star is a warp, by the hop's own rules for range and energy: the drive spools
 * ({@link StarTravel#spoolTicks}, longer with less power, set back by hits), then the trip takes its time by distance, and
 * the ship comes out at the edge of that system. A star past reach is a route of hops through stars in reach, each one
 * spooled. A hop the tank can't pay is paid from the hull. A black hole throws a ship with a Wormhole Key to its pair.
 */
public final class Warps {
    private Warps() {}

    /** The drive module that lets a ship through a black hole, by its id. */
    static final String KEY = "wormhole_key";

    /**
     * A ship on its way: which, to where, what to mark on arrival, the tick its spool or trip ends, the spool's length,
     * and once spooled the trip's length (0 while it is still spooling).
     */
    private record Warp(UUID ship, int star, String body, int at, int of, int trip) {
        boolean spooling() {
            return trip == 0;
        }
    }

    private static final ServerScoped<Map<UUID, Warp>> warps = ServerScoped.perPlayer(HashMap::new); // memory-only: seconds; one cut short costs nothing
    /** Ships whose spool was called off last tick: their drive winds down to nothing this tick, so no jump boom plays. */
    private static final ServerScoped<java.util.Set<UUID>> windDown = ServerScoped.of(java.util.HashSet::new); // memory-only: a tick
    /** The stars still to come on each pilot's plotted route, after the one being warped to. */
    private static final ServerScoped<Map<UUID, List<Integer>>> routes = ServerScoped.perPlayer(HashMap::new); // memory-only: picked again on the map
    /** Pilots whose drive an interceptor holds back now. */
    private static final ServerScoped<java.util.Set<UUID>> slowed = ServerScoped.perPlayer(java.util.HashSet::new); // memory-only: while a drive spools
    private static final ServerScoped<java.util.Set<UUID>> testKeys = ServerScoped.of(java.util.HashSet::new); // memory-only: pilots a test gave a key

    static void register() {}

    static boolean warping(ServerPlayer p) {
        return warps.get().containsKey(p.getUUID());
    }

    /** Ticks until this ship's spool is charged and how many it takes, or two zeros when it isn't spooling. */
    public static int[] charge(MinecraftServer server, UUID ship) {
        for (Warp w : warps.get().values())
            if (w.ship().equals(ship) && w.spooling()) return new int[]{Math.max(1, w.at() - server.getTickCount()), Math.max(1, w.of())};
        return new int[2];
    }

    /** The name of the star this ship spools up for or is on its way to, "" for one its pilot hasn't charted; empty when it doesn't warp. */
    public static Optional<String> bound(ShipEntity ship) {
        for (var e : warps.get().entrySet()) if (e.getValue().ship().equals(ship.getUUID())) {
            ServerPlayer pilot = ship.getServer().getPlayerList().getPlayer(e.getKey());
            return Optional.of(pilot == null ? "" : Galaxies.galaxy(ship.getServer()).star(e.getValue().star()).map(s -> known(pilot, s)).orElse(""));
        }
        return Optional.empty();
    }

    /** Whether this ship is between stars: spooled, paid for, and on its way. Nothing touches it then. */
    public static boolean inTrip(UUID ship) {
        for (Warp w : warps.get().values()) if (w.ship().equals(ship) && !w.spooling()) return true;
        return false;
    }

    /** A hit got through this ship's shield: a spool loses half of what it had charged. */
    public static void knocked(MinecraftServer server, UUID ship) {
        int now = server.getTickCount();
        warps.get().replaceAll((k, w) -> {
            if (!w.ship().equals(ship) || !w.spooling()) return w;
            int left = StarTravel.knocked(Math.max(0, w.at() - now), w.of());
            return new Warp(w.ship(), w.star(), w.body(), now + left, w.of(), 0);
        });
    }

    /** Ticks this ship's drive takes to spool now, by the drive and the power the DRIVE system has; twice that when crippled. */
    static int spool(ShipEntity ship) {
        var wants = ship.powerWanted();
        var now = ship.running(); // a pip knocked out of the drive slows the spool
        int t = StarTravel.spoolTicks(PowerRules.share(now, wants, PowerSystem.DRIVE), PowerRules.boost(now, wants, PowerSystem.DRIVE)) * ship.stats().spool() / 100;
        if (AddOns.has(ship, AddOn.FLYWHEEL)) t = t * StarTravel.FLYWHEEL_PERCENT / 100;
        return demon(ship, t * (ship.crippled() ? dev.primordia.core.voyage.ShipRules.CRIPPLED_SPOOL : 1));
    }

    /** Spore's Speed Demon: a warp, spool and trip, in half the time. Only star travel; flight in a world is untouched. */
    static int demon(ShipEntity ship, int ticks) {
        return dev.primordia.core.voyage.StagePower.warp(ticks, ship.owner() != null && dev.primordia.neoforge.voyage.Deeds.holds(ship.getServer(), ship.owner(), dev.primordia.core.voyage.StagePower.SPEED_DEMON));
    }

    /** The star a target on the map belongs to, or empty for one that isn't there. */
    private static Optional<Star> starOf(ServerPlayer p, String target) {
        var g = Galaxies.galaxy(p.server);
        Optional<Integer> star = Galaxies.starTarget(target);
        if (star.isPresent()) return g.star(star.get());
        if (PlanetRules.HOME.equals(target)) return Optional.of(g.home());
        Optional<PlanetId> made = PlanetId.ofDimension(target);
        if (made.isPresent()) return Deep.number(made.get().star()).flatMap(g::star);
        return Optional.ofNullable(Planets.all().get(target)).map(f -> g.role(f.starRole()));
    }

    /** The star a pilot's ship is at: the one it flies round, or the one whose planet it is over. */
    public static Star here(ServerPlayer p) {
        return Deep.systemOf(p).or(() -> Deep.ballOf(p.server, p.level(), Jumps.homeDim(p)).map(Deep.Ball::star)).orElseGet(() -> Galaxies.at(p));
    }

    /** A pilot picked something on the map. Whether they are now on their way, or their course is set. */
    public static boolean choose(ServerPlayer p, String target) {
        if (!Deep.on()) return Jumps.jump(p, target);
        Optional<ShipEntity> ship = Jumps.piloting(p);
        Optional<ShipRecord> rec = Voyage.flown(p);
        if (ship.isEmpty() || rec.isEmpty()) return refuse(p, "voyage.jump.not_pilot");
        if (warping(p)) return refuse(p, "voyage.warp.already");
        if (AutoRoute.STATION.equals(target)) { // an empire's, at this star
            if (!Deep.is(p.level()) || dev.primordia.neoforge.voyage.headquarters.Stations.of(p.server, here(p).address()).isEmpty()) return refuse(p, "voyage.jump.unknown");
            return course(p, ship.get(), target);
        }
        Optional<Star> to = starOf(p, target);
        if (to.isEmpty()) return refuse(p, "voyage.hop.unknown");
        Star from = here(p);
        boolean toStar = target.startsWith(Galaxies.STAR);
        if (from.address() == to.get().address()) {
            if (toStar) return refuse(p, "voyage.hop.already_there");
            if (Deep.layout(p.server, from).body(target).isEmpty()) return refuse(p, "voyage.jump.unknown");
            return course(p, ship.get(), target);
        }
        routes.get().remove(p.getUUID());
        Optional<String> no = refusal(p, target, ship.get(), from, to.get(), rec.get().fuel());
        if (no.filter("voyage.hop.out_of_range"::equals).isPresent() && (toStar || to.get().role() == Star.Role.CENTRE)) {
            // Past reach: a chain of hops through stars in reach, each spooled in turn.
            Optional<Routes.Route> route = plot(p, from, to.get());
            if (route.isEmpty()) return refuse(p, Galaxies.galaxy(p.server).coreSpace().bars(from, to.get(), Jumps.drive(p)) ? "voyage.jump.kiln_shut" : "voyage.route.none");
            List<Integer> rest = new ArrayList<>(route.get().stars());
            int first = rest.remove(0);
            Star next = Galaxies.galaxy(p.server).star(first).orElseThrow();
            no = refusal(p, Galaxies.STAR + first, ship.get(), from, next, rec.get().fuel());
            if (no.isPresent()) return refuse(p, no.get());
            routes.get().put(p.getUUID(), rest);
            Notify.bar(p, Notify.Tone.NEWS, "voyage.route.plotted", route.get().hops(), route.get().total());
            return start(p, ship.get(), next, "");
        }
        if (no.isPresent()) return refuse(p, no.get());
        return start(p, ship.get(), to.get(), toStar ? "" : target);
    }

    /** Marks something round this star as the course; an autopilot that is on goes there. */
    private static boolean course(ServerPlayer p, ShipEntity ship, String target) {
        Deep.course(p, target);
        if (Autopilot.on(ship)) Autopilot.retarget(p, ship, target);
        else Notify.bar(p, Notify.Tone.NOTE, Deep.is(p.level()) ? "voyage.deep.course" : "voyage.deep.course_climb", Autopilot.key());
        return true;
    }

    /** A spool called off winds down over two ticks, so nobody hears a jump that never happened. */
    private static void calledOff(ShipEntity ship) {
        ship.setSpool(Math.min(ship.spool(), 0.5f));
        windDown.get().add(ship.getUUID());
    }

    /** The cheapest route from here to a star, through stars this pilot's team knows. */
    public static Optional<Routes.Route> plot(ServerPlayer p, Star from, Star to) {
        return Routes.plot(Galaxies.galaxy(p.server), from, to, Galaxies.known(p), Jumps.reach(p), Jumps.drive(p));
    }

    /** Starts the drive spooling for a warp to a star, or one of its bodies. */
    private static boolean start(ServerPlayer p, ShipEntity ship, Star to, String body) {
        int wait = spool(ship), risk = Voids.strength(p.server, to);
        if (risk > Voids.strength(p.server, here(p)))
            Notify.chat(p, Notify.Tone.NOTE, "voyage.warp.tougher", String.format(Locale.ROOT, "%.1f", dev.primordia.core.voyage.fight.NpcShip.strength(risk)).replace(".0", ""));
        slowed.get().remove(p.getUUID());
        warps.get().put(p.getUUID(), new Warp(ship.getUUID(), to.address(), body, p.server.getTickCount() + wait, wait, 0));
        Grounds.Hook.current.prepare(p.server, to.address());
        Globes.prepare(p.server, to.address());
        Globes.survey(p.server, to, p);
        tell(ship, wait, known(p, to));
        dev.primordia.neoforge.voyage.VoyageMoments.setsOut(p, ship, here(p), to);
        p.serverLevel().playSound(null, ship.blockPosition(), PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 0.6f, 0.7f);
        return true;
    }

    /** A star's name, for a team that has been there. */
    private static String known(ServerPlayer p, Star s) {
        return Galaxies.known(p).get(s.address()) == Charting.State.CHARTED ? s.name() : "";
    }

    private static boolean refuse(ServerPlayer p, String key) {
        Notify.bar(p, Notify.Tone.NOTE, key);
        return false;
    }

    /**
     * Why a pilot can't warp, as a message; the hop's rules, and going home is free from anywhere. A hop the tank can't pay
     * is still allowed while the hull can pay what is short ({@link StarTravel#hullAfter}).
     */
    private static Optional<String> refusal(ServerPlayer p, String target, ShipEntity ship, Star from, Star to, int fuel) {
        if (!Deep.is(ship.level()) && ship.getY() < PlanetRules.CHART_ALTITUDE - 16) return Optional.of("voyage.hop.too_low");
        if (PlanetRules.HOME.equals(target)) return Optional.empty();
        if (to.role() != Star.Role.HOME && dev.primordia.neoforge.voyage.StoryFlights.grounded(p)) return Optional.of("voyage.flight.no_drive");
        Planet file = Planets.all().get(target);
        double reach = Galaxies.galaxy(p.server).coreSpace().reach(from, to, Jumps.reach(p), Jumps.drive(p));
        Optional<String> no = file != null ? Jumps.tripRefusal(p, target, file, Integer.MAX_VALUE).map(r -> "voyage.jump." + r.name().toLowerCase(Locale.ROOT))
                : Charting.refusal(true, true, from, to, Galaxies.known(p).getOrDefault(to.address(), Charting.State.UNKNOWN), reach, Integer.MAX_VALUE)
                .map(r -> "voyage.hop." + r.name().toLowerCase(Locale.ROOT));
        if (no.isPresent()) return no;
        if (file != null && file.ring() == 0 && from.distance(to) > reach) return Optional.of("voyage.hop.out_of_range"); // the Kiln: hop by hop
        return hullAfter(p, target, ship, from, to, fuel).isPresent() ? Optional.empty() : Optional.of("voyage.warp.hull_low");
    }

    /** The hull a ship has left after this hop, paying from it what the tank can't; empty if that would leave too little. */
    private static Optional<Double> hullAfter(ServerPlayer p, String target, ShipEntity ship, Star from, Star to, int fuel) {
        return StarTravel.hullAfter(cost(p, target, from, to), fuel, ship.getHealth(), ship.getMaxHealth());
    }

    private static int cost(ServerPlayer p, String target, Star from, Star to) {
        if (PlanetRules.HOME.equals(target)) return 0;
        Planet file = Planets.all().get(target);
        return file != null ? Galaxies.planetCost(p, target, file) : DriveRange.cost(from.distance(to));
    }

    /** Tells everyone aboard, in its seats or its rooms, that the ship is warping, or (0) that it no longer is. */
    private static void tell(ShipEntity ship, int ticks, String star) {
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer sp) Net.send(sp, new DeepPayloads.Warp(ticks, star));
        for (ServerPlayer sp : dev.primordia.neoforge.voyage.Rides.inside(ship)) Net.send(sp, new DeepPayloads.Warp(ticks, star));
    }

    static void tick(MinecraftServer server) {
        if (!windDown.get().isEmpty()) {
            for (UUID id : windDown.get()) Jumps.find(server, id).ifPresent(s -> s.setSpool(0));
            windDown.get().clear();
        }
        if (!routes.get().isEmpty() && server.getTickCount() % 20 == 0) nextLegs(server);
        if (warps.get().isEmpty()) return;
        for (Map.Entry<UUID, Warp> e : List.copyOf(warps.get().entrySet())) {
            Warp w = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Optional<ShipEntity> ship = p == null || p.isDeadOrDying() ? Optional.empty() : Jumps.piloting(p).filter(s -> s.getUUID().equals(w.ship()));
            if (ship.isEmpty() && !w.spooling() && p != null && !p.isDeadOrDying())
                ship = Jumps.find(server, w.ship()); // on its way: the ship goes whether the pilot holds the helm or not
            if (ship.isEmpty()) { // the pilot let go of the helm while it spooled, or is gone: nothing was spent
                warps.get().remove(e.getKey());
                routes.get().remove(e.getKey());
                if (p != null) {
                    Net.send(p, new DeepPayloads.Warp(0, ""));
                    Notify.bar(p, Notify.Tone.NOTE, "voyage.warp.stopped");
                }
                Jumps.find(server, w.ship()).ifPresent(s -> {
                    tell(s, 0, "");
                    calledOff(s);
                });
                continue;
            }
            Warp on = w.spooling() ? heldBack(p, ship.get(), w) : w;
            // The drive's charge for everyone who sees the ship: its rings, hum and the pull on the screen.
            ship.get().setSpool(on.spooling() ? 1 - Math.max(0, on.at() - server.getTickCount()) / (float) Math.max(1, on.of()) : 1);
            if (server.getTickCount() < on.at()) continue;
            if (on.spooling()) spooled(p, ship.get(), on);
            else {
                warps.get().remove(e.getKey());
                finish(p, ship.get(), on);
            }
        }
    }

    /** Near one of the Gloam's interceptors, in their space, a drive charges at a fifth of its speed ({@link StopRules}). */
    private static Warp heldBack(ServerPlayer p, ShipEntity ship, Warp w) {
        int now = p.server.getTickCount();
        boolean held = now < w.at() && GloamStops.holdsBack(p, ship), was = slowed.get().contains(p.getUUID());
        if (held && StopRules.held(now)) {
            w = new Warp(w.ship(), w.star(), w.body(), w.at() + 1, w.of(), 0);
            warps.get().put(p.getUUID(), w);
        }
        if (held == was) return w;
        if (held) slowed.get().add(p.getUUID());
        else slowed.get().remove(p.getUUID());
        if (now < w.at()) {
            tell(ship, StopRules.left(w.at() - now, held), Galaxies.galaxy(p.server).star(w.star()).map(s -> known(p, s)).orElse(""));
            Notify.bar(p, held ? Notify.Tone.DANGER : Notify.Tone.NEWS, held ? "voyage.stop.slow" : "voyage.stop.free");
        }
        return w;
    }

    /** The drive is charged: unless something changed, the ship is off, and the trip takes its time by distance. */
    private static void spooled(ServerPlayer p, ShipEntity ship, Warp w) {
        Star from = here(p), to = Galaxies.galaxy(p.server).star(w.star()).orElseThrow();
        String target = w.body().isEmpty() ? Galaxies.STAR + w.star() : w.body();
        int fuel = ShipTools.record(ship).map(ShipRecord::fuel).orElse(0);
        Optional<String> no = refusal(p, target, ship, from, to, fuel); // things may have changed while it spooled
        if (no.isPresent()) {
            warps.get().remove(p.getUUID());
            routes.get().remove(p.getUUID());
            tell(ship, 0, "");
            calledOff(ship);
            refuse(p, no.get());
            return;
        }
        if (dev.primordia.neoforge.voyage.Rides.atDoor(ship)) return; // someone is halfway through a door: wait for them
        int trip = demon(ship, StarTravel.tripTicks(from.distance(to)));
        warps.get().put(p.getUUID(), new Warp(w.ship(), w.star(), w.body(), p.server.getTickCount() + trip, w.of(), trip));
        tell(ship, trip, known(p, to));
        p.serverLevel().playSound(null, ship.blockPosition(), PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 0.9f, 1.8f);
    }

    private static void finish(ServerPlayer p, ShipEntity ship, Warp w) {
        Star from = here(p), to = Galaxies.galaxy(p.server).star(w.star()).orElseThrow();
        String target = w.body().isEmpty() ? Galaxies.STAR + w.star() : w.body();
        int fuel = ShipTools.record(ship).map(ShipRecord::fuel).orElse(0);
        int cost = cost(p, target, from, to);
        // Paid for when it set off: what the tank can't pay comes off the hull, never below a tenth of it.
        Optional<Double> hull = StarTravel.hullAfter(cost, fuel, ship.getHealth(), ship.getMaxHealth());
        if (hull.isEmpty()) hull = Optional.of(Math.max(1.0, StarTravel.HULL_LEFT * ship.getMaxHealth()));
        if (hull.get() < ship.getHealth()) {
            ship.setHealth((float) (double) hull.get());
            Notify.bar(p, Notify.Tone.DANGER, "voyage.warp.hull_paid", cost - fuel);
        }
        double[] at = Deep.layout(p.server, to).arrival(from.x() - to.x(), from.y() - to.y());
        ship.setSpool(0); // it goes: the jump's boom for everyone near
        if (arrive(p, ship, to, at, Math.min(cost, fuel), w.body()).isEmpty()) routes.get().remove(p.getUUID());
        else if (routes.get().containsKey(p.getUUID())) Notify.bar(p, Notify.Tone.NOTE, "voyage.route.leg", routes.get().get(p.getUUID()).size());
    }

    /**
     * Once a second: a pilot on a route who has arrived starts the next hop as soon as the tank pays for it (energy comes
     * back by itself). A route ends where it can't go on: the pilot left the helm, or the next star is no longer in reach.
     */
    private static void nextLegs(MinecraftServer server) {
        for (Map.Entry<UUID, List<Integer>> e : List.copyOf(routes.get().entrySet())) {
            if (warps.get().containsKey(e.getKey())) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Optional<ShipEntity> ship = p == null ? Optional.empty() : Jumps.piloting(p);
            if (ship.isEmpty() || e.getValue().isEmpty()) {
                routes.get().remove(e.getKey());
                if (p != null && ship.isPresent()) Notify.bar(p, Notify.Tone.NEWS, "voyage.route.done");
                continue;
            }
            if (Jumps.seating(p)) continue; // still sitting down after the last hop
            Star from = here(p);
            Optional<Star> next = Galaxies.galaxy(server).star(e.getValue().get(0));
            if (next.isEmpty()) {
                routes.get().remove(e.getKey());
                continue;
            }
            int fuel = ShipTools.record(ship.get()).map(ShipRecord::fuel).orElse(0);
            if (fuel < DriveRange.cost(from.distance(next.get()))) continue; // waits for the tank to fill
            Optional<String> no = refusal(p, Galaxies.STAR + next.get().address(), ship.get(), from, next.get(), fuel);
            if (no.isPresent()) {
                routes.get().remove(e.getKey());
                refuse(p, no.get());
                continue;
            }
            List<Integer> rest = new ArrayList<>(e.getValue());
            rest.remove(0);
            routes.get().put(e.getKey(), rest);
            // The last hop of a route to the centre goes on to the Kiln.
            start(p, ship.get(), next.get(), rest.isEmpty() && next.get().role() == Star.Role.CENTRE ? kiln() : "");
        }
    }

    /** The Kiln's id. */
    private static String kiln() {
        return Planets.all().entrySet().stream().filter(e -> e.getValue().ring() == 0).map(Map.Entry::getKey).findFirst().orElse("");
    }

    /** Brings a ship to a place in another system and puts its star on the map. The riders, or empty if it couldn't. */
    private static Optional<List<Entity>> arrive(ServerPlayer p, ShipEntity ship, Star to, double[] at, int cost, String body) {
        List<Entity> riders = new ArrayList<>(ship.getPassengers());
        tell(ship, 0, "");
        Optional<ShipEntity> there = Jumps.carry(p, ship, Deep.level(p.server), new Vec3(at[0], at[1], at[2]), (float) at[3], 0, cost);
        if (there.isEmpty()) return Optional.empty();
        Galaxies.leaveOrbit(p);
        Deep.course(p, body);
        Galaxies.chartStar(p, riders, to);
        dev.primordia.neoforge.voyage.VoyageMoments.comesIn(p, ship, to);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 0.8f, 1.4f);
        dev.primordia.neoforge.voyage.EndingGifts.flies(p, there.get(), to.equals(Galaxies.galaxy(p.server).home()), routes.get().getOrDefault(p.getUUID(), List.of()).isEmpty());
        return Optional.of(riders);
    }

    // ---- black holes ------------------------------------------------------------------------------------------

    /** Whether a pilot's ship has the Wormhole Key fitted. */
    static boolean hasKey(ServerPlayer p) {
        return testKeys.get().contains(p.getUUID())
                || Voyage.flown(p).map(r -> r.design().count(KEY) > 0).orElse(false);
    }

    /** A ship at a black hole's rim: with a key it comes out over the hole's pair. */
    static boolean fall(ServerPlayer p, ShipEntity ship, Star hole) {
        Optional<Star> pair = Galaxies.galaxy(p.server).star(hole.link());
        if (pair.isEmpty() || !hasKey(p)) return refuse(p, "voyage.deep.no_key");
        SystemLayout there = Deep.layout(p.server, pair.get());
        // Out of the far side, going the way it went in.
        double dx = ship.getX() - SystemLayout.middleX(hole.address()), dz = ship.getZ() - SystemLayout.middleZ(hole.address()), len = Math.max(1e-6, Math.hypot(dx, dz));
        double[] at = there.above(there.sun(), new double[]{-dx / len, 0, -dz / len});
        Optional<List<Entity>> aboard = arrive(p, ship, pair.get(), at, 0, "");
        if (aboard.isEmpty()) return false;
        Notify.bar(p, Notify.Tone.NEWS, "voyage.deep.through", pair.get().name());
        java.util.Set<ServerPlayer> crew = new java.util.LinkedHashSet<>(List.of(p));
        for (Entity e : aboard.get()) if (e instanceof ServerPlayer sp) crew.add(sp);
        for (ServerPlayer sp : crew)
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new DeedEvent(sp, DeedEvent.BLACK_HOLE, Integer.toString(pair.get().address())));
        return true;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Takes a pilot's ship to a star now: no wait, no reach and no fuel. */
    public static boolean forTestsGo(ServerPlayer p, Star to) {
        Star from = here(p);
        return forTestsGo(p, to, Deep.layout(p.server, to).arrival(from.x() - to.x(), from.y() - to.y()));
    }

    /** As above, to a place in the Deep: x, y, z and the yaw. */
    public static boolean forTestsGo(ServerPlayer p, Star to, double[] at) {
        Optional<ShipEntity> ship = Jumps.piloting(p);
        if (ship.isEmpty()) return false;
        warps.get().remove(p.getUUID());
        routes.get().remove(p.getUUID());
        return arrive(p, ship.get(), to, at, 0, "").isPresent();
    }

    public static void forTestsKey(ServerPlayer p, boolean has) {
        if (has) testKeys.get().add(p.getUUID());
        else testKeys.get().remove(p.getUUID());
    }

    /** Ticks left before this pilot's warp, or -1. */
    public static int forTestsSpoolOf(ShipEntity ship) {
        return spool(ship);
    }

    public static int forTestsWait(ServerPlayer p) {
        Warp w = warps.get().get(p.getUUID());
        return w == null ? -1 : w.at() - p.server.getTickCount();
    }

    /** Ends a warp's spool now, and its trip too. */
    public static void forTestsHurry(ServerPlayer p) {
        for (int i = 0; i < 2; i++) {
            warps.get().computeIfPresent(p.getUUID(), (k, w) -> new Warp(w.ship(), w.star(), w.body(), 0, w.of(), w.trip()));
            tick(p.server);
        }
    }

    /** Ends only the spool, leaving the trip to run. */
    public static void forTestsSpool(ServerPlayer p) {
        warps.get().computeIfPresent(p.getUUID(), (k, w) -> w.spooling() ? new Warp(w.ship(), w.star(), w.body(), 0, w.of(), 0) : w);
        tick(p.server);
    }

    /** The stars left on this pilot's route after the one being warped to. */
    public static List<Integer> forTestsRoute(ServerPlayer p) {
        return routes.get().getOrDefault(p.getUUID(), List.of());
    }
}
