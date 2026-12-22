package dev.primordia.neoforge.voyage.space;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.DeepRules;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.ShipEntity;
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
 * course, to fly to yourself. Another star is a warp: ten seconds, by the hop's own rules for range and fuel, and the
 * ship comes out at the edge of that system. A black hole throws a ship with a Wormhole Key to its pair.
 */
public final class Warps {
    private Warps() {}

    /** The drive module that lets a ship through a black hole, by its id. */
    static final String KEY = "wormhole_key";

    /** A ship on its way: which, to where, what to mark on arrival, and when. */
    private record Warp(UUID ship, int star, String body, int at, int of) {}

    private static final ServerScoped<Map<UUID, Warp>> warps = ServerScoped.perPlayer(HashMap::new); // memory-only: ten seconds; one cut short costs nothing
    private static final ServerScoped<java.util.Set<UUID>> testKeys = ServerScoped.of(java.util.HashSet::new); // memory-only: pilots a test gave a key

    static void register() {}

    static boolean warping(ServerPlayer p) {
        return warps.get().containsKey(p.getUUID());
    }

    /** Ticks until this ship's warp goes and how many it takes to charge, or two zeros when it isn't warping. */
    public static int[] charge(MinecraftServer server, UUID ship) {
        for (Warp w : warps.get().values()) if (w.ship().equals(ship)) return new int[]{Math.max(1, w.at() - server.getTickCount()), Math.max(1, w.of())};
        return new int[2];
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
    static Star here(ServerPlayer p) {
        return Deep.systemOf(p).or(() -> Deep.ballOf(p.server, p.level(), Jumps.homeDim(p)).map(Deep.Ball::star)).orElseGet(() -> Galaxies.at(p));
    }

    /** A pilot picked something on the map. Whether they are now on their way, or their course is set. */
    public static boolean choose(ServerPlayer p, String target) {
        if (!Deep.on()) return Jumps.jump(p, target);
        Optional<ShipEntity> ship = Jumps.piloting(p);
        Optional<ShipRecord> rec = Voyage.flown(p);
        if (ship.isEmpty() || rec.isEmpty()) return refuse(p, "voyage.jump.not_pilot");
        if (warping(p)) return refuse(p, "voyage.warp.already");
        Optional<Star> to = starOf(p, target);
        if (to.isEmpty()) return refuse(p, "voyage.hop.unknown");
        Star from = here(p);
        boolean toStar = target.startsWith(Galaxies.STAR);
        if (from.address() == to.get().address()) {
            if (toStar) return refuse(p, "voyage.hop.already_there");
            if (Deep.layout(p.server, from).body(target).isEmpty()) return refuse(p, "voyage.jump.unknown");
            Deep.course(p, target);
            Notify.bar(p, Notify.Tone.NOTE, Deep.is(p.level()) ? "voyage.deep.course" : "voyage.deep.course_climb");
            return true;
        }
        Optional<String> no = refusal(p, target, ship.get(), from, to.get(), rec.get().fuel());
        if (no.isPresent()) return refuse(p, no.get());
        int wait = (int) Math.round(DeepRules.WARP * ship.get().powered().warp()) * (ship.get().crippled() ? dev.primordia.core.voyage.ShipRules.CRIPPLED_SPOOL : 1);
        warps.get().put(p.getUUID(), new Warp(ship.get().getUUID(), to.get().address(), toStar ? "" : target, p.server.getTickCount() + wait, wait));
        Grounds.Hook.current.prepare(p.server, to.get().address());
        tell(ship.get(), wait, known(p, to.get()));
        p.serverLevel().playSound(null, ship.get().blockPosition(), PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 0.6f, 0.7f);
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

    /** Why a pilot can't warp, as a message; the hop's rules, and going home is free from anywhere. */
    private static Optional<String> refusal(ServerPlayer p, String target, ShipEntity ship, Star from, Star to, int fuel) {
        if (!Deep.is(ship.level()) && ship.getY() < PlanetRules.CHART_ALTITUDE - 16) return Optional.of("voyage.hop.too_low");
        if (PlanetRules.HOME.equals(target)) return Optional.empty();
        Planet file = Planets.all().get(target);
        if (file != null) return Jumps.tripRefusal(p, target, file, fuel).map(r -> "voyage.jump." + r.name().toLowerCase(Locale.ROOT));
        return Charting.refusal(true, true, from, to, Galaxies.known(p).getOrDefault(to.address(), Charting.State.UNKNOWN), Jumps.reach(p), fuel)
                .map(r -> "voyage.hop." + r.name().toLowerCase(Locale.ROOT));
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
        if (warps.get().isEmpty()) return;
        for (Map.Entry<UUID, Warp> e : List.copyOf(warps.get().entrySet())) {
            Warp w = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Optional<ShipEntity> ship = p == null || p.isDeadOrDying() ? Optional.empty() : Jumps.piloting(p).filter(s -> s.getUUID().equals(w.ship()));
            if (ship.isEmpty()) { // the pilot let go of the helm: nothing was spent
                warps.get().remove(e.getKey());
                if (p != null) {
                    Net.send(p, new DeepPayloads.Warp(0, ""));
                    Notify.bar(p, Notify.Tone.NOTE, "voyage.warp.stopped");
                }
                Jumps.find(server, w.ship()).ifPresent(s -> tell(s, 0, ""));
                continue;
            }
            if (server.getTickCount() < w.at()) continue;
            warps.get().remove(e.getKey());
            finish(p, ship.get(), w);
        }
    }

    private static void finish(ServerPlayer p, ShipEntity ship, Warp w) {
        Star from = here(p), to = Galaxies.galaxy(p.server).star(w.star()).orElseThrow();
        String target = w.body().isEmpty() ? Galaxies.STAR + w.star() : w.body();
        int fuel = Voyage.flown(p).map(ShipRecord::fuel).orElse(0);
        Optional<String> no = refusal(p, target, ship, from, to, fuel); // things may have changed in ten seconds
        if (no.isPresent()) {
            tell(ship, 0, "");
            refuse(p, no.get());
            return;
        }
        double[] at = Deep.layout(p.server, to).arrival(from.x() - to.x(), from.y() - to.y());
        arrive(p, ship, to, at, cost(p, target, from, to), w.body());
    }

    /** Brings a ship to a place in another system and puts its star on the map. The riders, or empty if it couldn't. */
    private static Optional<List<Entity>> arrive(ServerPlayer p, ShipEntity ship, Star to, double[] at, int cost, String body) {
        List<Entity> riders = new ArrayList<>(ship.getPassengers());
        tell(ship, 0, "");
        if (Jumps.carry(p, ship, Deep.level(p.server), new Vec3(at[0], at[1], at[2]), (float) at[3], 0, cost).isEmpty()) return Optional.empty();
        Galaxies.leaveOrbit(p);
        Deep.course(p, body);
        Galaxies.chartStar(p, riders, to);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 0.8f, 1.4f);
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
        Optional<ShipEntity> ship = Jumps.piloting(p);
        if (ship.isEmpty()) return false;
        warps.get().remove(p.getUUID());
        Star from = here(p);
        return arrive(p, ship.get(), to, Deep.layout(p.server, to).arrival(from.x() - to.x(), from.y() - to.y()), 0, "").isPresent();
    }

    public static void forTestsKey(ServerPlayer p, boolean has) {
        if (has) testKeys.get().add(p.getUUID());
        else testKeys.get().remove(p.getUUID());
    }

    /** Ticks left before this pilot's warp, or -1. */
    public static int forTestsWait(ServerPlayer p) {
        Warp w = warps.get().get(p.getUUID());
        return w == null ? -1 : w.at() - p.server.getTickCount();
    }

    /** Ends a warp's ten seconds now. */
    public static void forTestsHurry(ServerPlayer p) {
        warps.get().computeIfPresent(p.getUUID(), (k, w) -> new Warp(w.ship(), w.star(), w.body(), 0, w.of()));
        tick(p.server);
    }
}
