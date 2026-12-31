package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.DockRules;
import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.CompanionRecall;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Two ships with their docking collars joined, so that each crew can walk into the other's rooms ({@link Interiors}). One pilot
 * asks and the other agrees, and it is for friends: each has to be allowed aboard the other's ship. The ship that asked is then
 * drawn in until the two collars meet ({@link DockRules}), and the hatches stand open as one doorway ({@link Doorways}).
 * Neither ship moves until a pilot undocks them. A {@link Berth} is docked to in the same way, with no other ship.
 *
 * <p>Nothing here is saved. After a restart the ships are apart and whoever was over in the other one is a guest there, who
 * leaves by its bay door like any other. The same goes for everyone whose own ship is gone.
 */
public final class Docking {
    private Docking() {}

    /** Blocks between two collars at most. */
    public static final int RANGE = 24;
    /** Blocks a tick that still count as holding still. */
    private static final double STILL = 0.05;
    /** How long a pilot has to agree, in ticks. */
    private static final int ASK = 20 * 30;

    /** Two ships' bodies and their plots. */
    private record Link(UUID a, int plotA, UUID b, int plotB) {
        boolean has(UUID ship) {
            return a.equals(ship) || b.equals(ship);
        }

        /** The other ship's body and plot, seen from this plot. */
        UUID over(int plot) {
            return plot == plotA ? b : a;
        }

        int overPlot(int plot) {
            return plot == plotA ? plotB : plotA;
        }
    }

    private record Asked(UUID by, int until) {}

    private static final ServerScoped<List<Link>> links = ServerScoped.of(ArrayList::new); // memory-only: ships are apart after a restart
    /** By the ship that was asked: which one asked it, and until when it may agree. */
    private static final ServerScoped<Map<UUID, Asked>> asked = ServerScoped.of(HashMap::new); // memory-only: half a minute
    /** Who went over by a hatch, and the plot of the ship they came from. */
    private static final ServerScoped<Map<UUID, Integer>> guests = ServerScoped.of(HashMap::new); // memory-only: goes with the links

    /** A ship on its way to where its collar meets what it docks to, or, joined already, going after it: its hatch stays open then. */
    private record Pull(DockRules.Pose from, DockRules.Pose to, int start, int ticks, boolean follows) {}

    private static final ServerScoped<Map<UUID, Pull>> pulls = ServerScoped.of(HashMap::new); // memory-only: a few seconds

    /**
     * Somewhere that isn't a ship and has room for one: a station's berth. Its doorway stands in the station's wall, faces away
     * from the station towards the ship, and has solid floor for a block and a half behind it.
     */
    public interface Berth {
        /** The same for the same berth, always. */
        String id();

        ResourceKey<Level> level();

        ShipDoor.Frame doorway();

        /** Why this pilot may not dock here, or this player not come in, as a message; empty if they may. */
        Optional<String> refusal(ServerPlayer p);
    }

    /** @param gap how long the sleeve between its collar and the doorway is */
    private record Moored(UUID ship, int plot, Berth berth, double gap) {}

    /** Where each docked ship was last seen: one whose chunk isn't loaded lies there still. */
    private static final ServerScoped<Map<UUID, GlobalPos>> lies = ServerScoped.of(HashMap::new); // memory-only: goes with the links

    /** Ships at berths, by the berth's name. */
    private static final ServerScoped<Map<String, Moored>> moored = ServerScoped.of(HashMap::new); // memory-only: as links are

    static void register() {
        WorldClock.every(20, Docking::second);
        WorldClock.every(1, Docking::tick);
    }

    // ---- drawn together ---------------------------------------------------------------------------------------

    private static DockRules.Pose pose(ShipEntity s) {
        return new DockRules.Pose(s.getX(), s.getY(), s.getZ(), s.getYRot());
    }

    /**
     * Draws a ship in until its collar meets the other's collar or, of one that is boarded, its bay door. On the ground, or where
     * something is in the way, it stays and the sleeve between them is as long as it has to be.
     */
    static void pull(ShipEntity ship, ShipEntity to) {
        if (ship.onGround() || to.onGround()) return;
        DockRules.Port mine = port(ship).orElse(null), other = port(to).orElse(null);
        if (mine == null || other == null) return;
        pull(ship, DockRules.meet(mine, other.placed(pose(to)), DockRules.gap(ship.design(), mine, to.design(), other)), false);
    }

    /** Whether no block is in the way of a ship that lies like this. Only the hull itself counts: a berth's wall may be right before a collar in the side of a long ship. */
    private static boolean fits(ShipEntity ship, DockRules.Pose at) {
        return fits(ship, ship.design(), at);
    }

    /** The same for a ship as it would be with another layout. */
    private static boolean fits(ShipEntity ship, dev.primordia.core.voyage.ship.ShipLayout as, DockRules.Pose at) {
        for (double[] b : DockRules.hull(as, at))
            if (ship.level().getBlockCollisions(ship, new AABB(b[0], b[1], b[2], b[3], b[4], b[5])).iterator().hasNext()) return false;
        return true;
    }

    /** How long the sleeve from a berth's doorway to a ship's collar has to be for its hull to be clear of the station, or empty if none is long enough. */
    private static java.util.OptionalDouble sleeve(ShipEntity ship, Berth berth) {
        return port(ship).map(by -> sleeve(ship, ship.design(), by, berth)).orElse(java.util.OptionalDouble.empty());
    }

    private static java.util.OptionalDouble sleeve(ShipEntity ship, dev.primordia.core.voyage.ship.ShipLayout as, DockRules.Port by, Berth berth) {
        DockRules.Port to = DockRules.Port.of(berth.doorway());
        for (double g = DockRules.LEAST; g <= DockRules.MOST; g += DockRules.STEP) if (fits(ship, as, DockRules.meet(by, to, g))) return java.util.OptionalDouble.of(g);
        return java.util.OptionalDouble.empty();
    }

    private static void pull(ShipEntity ship, DockRules.Pose to, boolean follows) {
        if (!fits(ship, to)) return;
        DockRules.Pose from = pose(ship);
        pulls.get().put(ship.getUUID(), new Pull(from, to, ship.getServer().getTickCount(), DockRules.ticks(from, to), follows));
    }

    /** Has a ship that is joined to another go after it, should that one have moved. */
    static void follow(ShipEntity ship, ShipEntity to) {
        if (pulls.get().containsKey(ship.getUUID()) || ship.onGround() || to.onGround()) return;
        DockRules.Port mine = port(ship).orElse(null), other = port(to).orElse(null);
        if (mine == null || other == null) return;
        DockRules.Pose at = DockRules.meet(mine, other.placed(pose(to)), DockRules.gap(ship.design(), mine, to.design(), other));
        if (at.apart(pose(ship)) > 0.75) pull(ship, at, true);
    }

    /** By what a ship is docked to: its collar, or its bay door if it has none, in its own space. */
    static Optional<DockRules.Port> port(ShipEntity ship) {
        return DockRules.port(ship.design(), ModuleKind.COLLAR).or(() -> DockRules.port(ship.design(), ModuleKind.BAY_DOOR));
    }

    /** Whether a ship is still being drawn in: its hatch opens when it is there. */
    static boolean pulling(UUID ship) {
        Pull p = pulls.get().get(ship);
        return p != null && !p.follows();
    }

    private static void tick(MinecraftServer server) {
        if (pulls.get().isEmpty()) return;
        for (var e : List.copyOf(pulls.get().entrySet())) {
            Pull p = e.getValue();
            ShipEntity ship = Jumps.find(server, e.getKey()).orElse(null);
            if (moored(e.getKey()) == null && of(e.getKey()).isEmpty() && (ship == null || ship.docked() == 0)) {
                pulls.get().remove(e.getKey());
                continue;
            }
            if (ship == null) continue; // not loaded just now: it is put in its place when it is

            double done = (server.getTickCount() - p.start()) / (double) p.ticks();
            DockRules.Pose at = p.from().towards(p.to(), done);
            ship.setPos(at.x(), at.y(), at.z());
            ship.setYRot(at.yaw());
            ship.yBodyRot = ship.yHeadRot = at.yaw();
            ship.setDeltaMovement(Vec3.ZERO);
            if (done < 1) continue;
            pulls.get().remove(e.getKey());
            lies(ship);
            if (p.follows()) continue;
            if (moored(e.getKey()) instanceof Moored m) ship.setSleeve((float) m.gap());
            sound(ship, true);
            for (var r : ship.getPassengers()) if (r instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.NEWS, "voyage.dock.joined");
        }
    }

    // ---- the key ----------------------------------------------------------------------------------------------

    /**
     * A pilot pressed one key that both docks and boosts: it docks, undocks or answers where there is something to do that with,
     * and boosts anywhere else. A ship on its way in goes on.
     */
    public static void pressOrBoost(ServerPlayer p) {
        ShipEntity ship = Jumps.piloting(p).orElse(null);
        if (ship == null) return;
        Asked ask = asked.get().get(ship.getUUID());
        boolean docks = Boarding.collared(ship) || ship.docked() != 0 || ask != null && ask.until() >= p.server.getTickCount()
                || notReady(ship).isEmpty() && (dev.primordia.neoforge.voyage.headquarters.HqBerths.inReach(p, ship) || nearest(p, ship).isPresent());
        if (docks) press(p);
        else ship.boost(p);
    }

    /** The nearest ship in reach of this one's collar. */
    private static Optional<ShipEntity> nearest(ServerPlayer p, ShipEntity ship) {
        return p.serverLevel().getEntitiesOfClass(ShipEntity.class, ship.getBoundingBox().inflate(RANGE + 32),
                        s -> s != ship && s.getClass() == ShipEntity.class && s.isAlive() && s.owner() != null && gap(ship, s) <= RANGE)
                .stream().min(Comparator.comparingDouble(s -> gap(ship, s)));
    }

    /** A pilot pressed the key: undock, agree to being asked, or ask the nearest ship. */
    public static void press(ServerPlayer p) {
        Optional<ShipEntity> mine = Jumps.piloting(p);
        if (mine.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.dock.pilot");
            return;
        }
        ShipEntity ship = mine.get();
        if (Boarding.collared(ship)) {
            Boarding.letGo(p.server, ship);
            return;
        }
        Moored at = moored(ship.getUUID());
        if (at != null) {
            if (!pulling(ship.getUUID())) unmoor(p.server, at); // let go half way in, it would lie there with its hatch shut
            return;
        }
        Optional<Link> link = of(ship.getUUID());
        if (link.isPresent()) {
            undock(p.server, link.get(), 0);
            return;
        }
        int now = p.server.getTickCount();
        Asked ask = asked.get().remove(ship.getUUID());
        if (ask != null && ask.until() >= now && p.serverLevel().getEntity(ask.by()) instanceof ShipEntity other && gap(ship, other) <= RANGE) {
            dock(p, ship, other);
            return;
        }
        if (Boarding.again(p.server, ship)) return; // its collar joins the prize it is beside in a few seconds
        Optional<String> no = notReady(ship);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, no.get());
            return;
        }
        if (dev.primordia.neoforge.voyage.headquarters.HqBerths.dock(p, ship)) return; // a station's berth is in reach
        Optional<ShipEntity> near = nearest(p, ship);
        if (near.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.dock.nobody");
            return;
        }
        ShipEntity other = near.get();
        String name = other.design().name();
        if (other.docked() != 0) Notify.bar(p, Notify.Tone.NOTE, "voyage.dock.taken", name);
        else if (!(other.getControllingPassenger() instanceof ServerPlayer pilot)) {
            // Its owner may have said already that this pilot can do with it as they like.
            if (Hangars.mayFly(p, other)) dock(p, ship, other);
            else Notify.bar(p, Notify.Tone.NOTE, "voyage.dock.no_pilot", name);
        } else if (!friends(p, ship, pilot, other)) Notify.bar(p, Notify.Tone.DANGER, "voyage.dock.not_friends");
        else {
            asked.get().put(other.getUUID(), new Asked(ship.getUUID(), now + ASK));
            Notify.bar(p, Notify.Tone.NOTE, "voyage.dock.asked", name);
            Notify.chat(pilot, Notify.Tone.NEWS, "voyage.dock.asks", p.getGameProfile().getName(), Component.keybind("key.primordia.dock"));
        }
    }

    /** Whether each pilot may go aboard the other's ship. */
    private static boolean friends(ServerPlayer p, ShipEntity ship, ServerPlayer other, ShipEntity theirs) {
        return Voyage.strangerRefusal(p, theirs).isEmpty() && Voyage.strangerRefusal(other, ship).isEmpty();
    }

    /** What keeps a ship from docking just now, as a message key. */
    private static Optional<String> notReady(ShipEntity s) {
        if (s.work() != null) return Optional.of("voyage.ship.being_built");
        if (Boarding.collared(s)) return Optional.of("voyage.dock.collared"); // its collar is joined to a prize
        if (s.design().of(ModuleKind.COLLAR).isEmpty() || !Interiors.hasHatch(s.design())) return Optional.of("voyage.dock.no_collar");
        if (!Deep.is(s.level()) && !s.onGround()) return Optional.of("voyage.dock.where");
        return s.getDeltaMovement().length() > STILL ? Optional.of("voyage.dock.moving") : Optional.empty();
    }

    /** Blocks between two ships' collars, or more than any range if one has none. */
    private static double gap(ShipEntity a, ShipEntity b) {
        if (a.level() != b.level()) return Double.MAX_VALUE;
        return a.collar().flatMap(x -> b.collar().map(y -> x[0].distanceTo(y[0]))).orElse(Double.MAX_VALUE);
    }

    // ---- docked -----------------------------------------------------------------------------------------------

    private static Optional<Link> of(UUID ship) {
        return links.get().stream().filter(l -> l.has(ship)).findFirst();
    }

    /** Joins two ships: the one whose pilot this is, and one that asked or may be docked to. */
    public static void dock(ServerPlayer p, ShipEntity mine, ShipEntity other) {
        Optional<String> no = notReady(mine).or(() -> notReady(other));
        if (no.isEmpty() && other.docked() != 0) no = Optional.of("voyage.dock.taken");
        if (no.isEmpty() && mine.docked() != 0) no = Optional.of("voyage.dock.undock_first");
        if (no.isEmpty() && (other.getControllingPassenger() instanceof ServerPlayer q ? !friends(p, mine, q, other) : Voyage.strangerRefusal(p, other).isPresent()))
            no = Optional.of("voyage.dock.not_friends");
        Optional<ShipRecord> a = ShipTools.record(mine), b = ShipTools.record(other);
        if (no.isPresent() || a.isEmpty() || b.isEmpty()) {
            no.ifPresent(key -> Notify.bar(p, Notify.Tone.NOTE, key, other.design().name()));
            return;
        }
        asked.get().remove(mine.getUUID());
        asked.get().remove(other.getUUID());
        links.get().add(new Link(mine.getUUID(), Interiors.prepare(p.server, mine, a.get()), other.getUUID(), Interiors.prepare(p.server, other, b.get())));
        mine.setDocked(other.getId());
        other.setDocked(mine.getId());
        mine.setDeltaMovement(Vec3.ZERO);
        other.setDeltaMovement(Vec3.ZERO);
        lies(mine);
        lies(other);
        // The one that asked comes to the one that agreed; one with nobody at its helm stays where it is.
        if (other.getControllingPassenger() instanceof ServerPlayer) pull(other, mine);
        else pull(mine, other);
        tell(mine, "voyage.dock.docked", other);
        tell(other, "voyage.dock.docked", mine);
        sound(mine, true);
    }

    private static void tell(ShipEntity ship, String key, ShipEntity other) {
        for (var e : ship.getPassengers()) if (e instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NEWS, key, other.design().name());
    }

    private static void sound(ShipEntity at, boolean on) {
        at.level().playSound(null, at.blockPosition(), on ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.IRON_DOOR_OPEN, SoundSource.NEUTRAL, 1.2f, 0.6f);
    }

    /**
     * Lets two ships go. Whoever went over by the hatch is put back in the collar of their own, if it is still whole.
     *
     * @param lost the plot of the one that is being destroyed, or 0
     */
    private static void undock(MinecraftServer server, Link l, int lost) {
        links.get().remove(l);
        pulls.get().remove(l.a());
        pulls.get().remove(l.b());
        Optional<ShipEntity> a = Jumps.find(server, l.a()), b = Jumps.find(server, l.b());
        a.ifPresent(s -> s.setDocked(0));
        b.ifPresent(s -> s.setDocked(0));
        if (a.isPresent() && b.isPresent()) {
            tell(a.get(), "voyage.dock.undocked", b.get());
            tell(b.get(), "voyage.dock.undocked", a.get());
            sound(a.get(), false);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Integer own = guests.get().get(p.getUUID());
            int in = Interiors.plotOf(p);
            if (own == null || in == 0 || !(in == l.plotA() && own == l.plotB() || in == l.plotB() && own == l.plotA())) continue;
            guests.get().remove(p.getUUID());
            if (own == lost || !Interiors.whole(server, own)) continue; // a guest of the ship they are in
            List<CreatureEntity> pack = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, Interiors.bounds(in), c -> c.isAlive() && p.getUUID().equals(c.getOwnerUUID()) && c.travelsWithOwner());
            Interiors.toHatch(p, own);
            for (CreatureEntity c : pack) CompanionRecall.bring(c, p.serverLevel(), p.blockPosition()); // they walked over with them
            Notify.bar(p, Notify.Tone.NEWS, "voyage.dock.back");
        }
    }

    private static void lies(ShipEntity ship) {
        lies.get().put(ship.getUUID(), GlobalPos.of(ship.level().dimension(), ship.blockPosition()));
    }

    /** Someone is about to leave the outside of a ship for its rooms: a docked one stays loaded without them. */
    static void stays(ShipEntity ship) {
        if (ship.docked() == 0 || !(ship.level() instanceof ServerLevel level)) return;
        lies(ship);
        Jumps.hold(level, ship.blockPosition());
    }

    /** Whether a docked ship that can't be found is only not loaded. It is fetched back while anyone is inside. */
    private static boolean unloaded(MinecraftServer server, UUID ship, boolean wanted) {
        GlobalPos at = lies.get().get(ship);
        ServerLevel level = at == null ? null : server.getLevel(at.dimension());
        if (level == null) return false;
        if (wanted) Jumps.hold(level, at.pos());
        return !level.isPositionEntityTicking(at.pos()) || !level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(at.pos()));
    }

    /** Once a second: ships that can't be docked any more come apart, and both stay loaded while anyone is inside either. */
    private static void second(MinecraftServer server) {
        int now = server.getTickCount();
        for (Map.Entry<UUID, Asked> e : List.copyOf(asked.get().entrySet())) {
            if (e.getValue().until() >= now) continue;
            asked.get().remove(e.getKey());
            String name = Jumps.find(server, e.getKey()).map(s -> s.design().name()).orElse(null);
            if (name != null) Jumps.find(server, e.getValue().by()).filter(s -> s.docked() == 0 && s.getControllingPassenger() instanceof ServerPlayer)
                    .ifPresent(s -> Notify.bar((ServerPlayer) s.getControllingPassenger(), Notify.Tone.NOTE, "voyage.dock.lapsed", name));
        }
        for (Link l : List.copyOf(links.get())) {
            ShipEntity a = Jumps.find(server, l.a()).orElse(null), b = Jumps.find(server, l.b()).orElse(null);
            boolean inside = Interiors.anyone(server, l.plotA()) || Interiors.anyone(server, l.plotB());
            if ((a == null || b == null) && (a != null || unloaded(server, l.a(), inside)) && (b != null || unloaded(server, l.b(), inside))) continue;
            if (a == null || b == null || gap(a, b) > RANGE + 1 || a.work() != null || b.work() != null) {
                undock(server, l, 0);
                continue;
            }
            // A body that was unloaded and came back has a new id, and no mark of its own.
            a.setDocked(b.getId());
            b.setDocked(a.getId());
            for (ShipEntity s : List.of(a, b)) {
                lies(s);
                if (inside) Jumps.hold((ServerLevel) s.level(), s.blockPosition());
            }
        }
        for (Moored m : List.copyOf(moored.get().values())) {
            ShipEntity s = Jumps.find(server, m.ship()).orElse(null);
            if (s == null && unloaded(server, m.ship(), Interiors.anyone(server, m.plot()))) continue;
            if (s == null || s.work() != null || s.level().dimension() != m.berth().level() || gap(s, m.berth()) > RANGE + 1) unmoor(server, m);
            else {
                s.setDocked(s.getId());
                if (!pulls.get().containsKey(m.ship())) s.setSleeve((float) m.gap());
                lies(s);
                if (Interiors.anyone(server, m.plot())) Jumps.hold((ServerLevel) s.level(), s.blockPosition());
            }
        }
        lies.get().keySet().removeIf(id -> moored(id) == null && of(id).isEmpty());
    }

    // ---- berths -----------------------------------------------------------------------------------------------

    private static double gap(ShipEntity s, Berth b) {
        DockRules.Port to = DockRules.Port.of(b.doorway());
        return s.collar().map(c -> c[0].distanceTo(new Vec3(to.x(), to.y(), to.z()))).orElse(Double.MAX_VALUE);
    }

    @javax.annotation.Nullable
    private static Moored moored(UUID ship) {
        for (Moored m : moored.get().values()) if (m.ship().equals(ship)) return m;
        return null;
    }

    /** Whether a ship lies at a berth. */
    public static boolean taken(Berth b) {
        return moored.get().containsKey(b.id());
    }

    /** Docks the ship this player flies at a berth within {@link #RANGE} blocks. Returns why it can't be, as a message, or empty once it is on its way in. */
    public static Optional<String> dockAt(ServerPlayer p, Berth berth) {
        ShipEntity ship = Jumps.piloting(p).orElse(null);
        if (ship == null) return Optional.of("voyage.dock.pilot");
        Optional<ShipRecord> r = ShipTools.record(ship);
        Optional<String> no = notReady(ship);
        if (no.isPresent()) return no;
        if (r.isEmpty() || ship.docked() != 0) return Optional.of("voyage.dock.undock_first");
        if (ship.level().dimension() != berth.level() || gap(ship, berth) > RANGE) return Optional.of("voyage.dock.far");
        if (taken(berth)) return Optional.of("voyage.dock.berth_taken");
        if ((no = berth.refusal(p)).isPresent()) return no;
        // The whole hull has to be clear of the station: a ship with its collar far in gets a longer sleeve.
        java.util.OptionalDouble gap = sleeve(ship, berth);
        if (gap.isEmpty()) return Optional.of("voyage.dock.no_fit");
        asked.get().remove(ship.getUUID());
        asked.get().values().removeIf(a -> a.by().equals(ship.getUUID()));
        moored.get().put(berth.id(), new Moored(ship.getUUID(), Interiors.prepare(p.server, ship, r.get()), berth, gap.getAsDouble()));
        ship.setDocked(ship.getId()); // no other ship: itself, so that it holds still
        ship.setDeltaMovement(Vec3.ZERO);
        lies(ship);
        port(ship).ifPresent(by -> pull(ship, DockRules.meet(by, DockRules.Port.of(berth.doorway()), gap.getAsDouble()), false));
        return Optional.empty();
    }

    private static void unmoor(MinecraftServer server, Moored m) {
        moored.get().remove(m.berth().id());
        pulls.get().remove(m.ship());
        Jumps.find(server, m.ship()).ifPresent(s -> {
            s.setDocked(0);
            sound(s, false);
            // Whoever is inside finds the hatch shut: they are told why.
            for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p.getVehicle() == s || Interiors.plotOf(p) == m.plot()) Notify.bar(p, Notify.Tone.NEWS, "voyage.dock.left_berth");
        });
    }

    /** Why a ship can't be rebuilt to this where it is docked, as a message; empty if it can. */
    static Optional<String> refit(ShipEntity ship, dev.primordia.core.voyage.ship.ShipLayout to) {
        if (ship.docked() == 0) return Optional.empty();
        Moored m = moored(ship.getUUID());
        if (m == null) return Optional.of("voyage.dock.undock_first");
        if (Interiors.anyone(ship.getServer(), m.plot())) return Optional.of("voyage.yard.aboard");
        DockRules.Port by = DockRules.port(to, ModuleKind.COLLAR).orElse(null);
        if (by == null || !Interiors.hasHatch(to)) return Optional.of("voyage.yard.keep_collar");
        return sleeve(ship, to, by, m.berth()).isPresent() ? Optional.empty() : Optional.of("voyage.yard.no_room");
    }

    /** A ship at a berth has been rebuilt: its rooms are drawn as they are now, and it is drawn in again by where its collar is now. */
    static void refitted(ShipEntity ship) {
        Moored m = moored(ship.getUUID());
        ShipRecord r = ShipTools.record(ship).orElse(null);
        if (m == null || r == null) return;
        Interiors.prepare(ship.getServer(), ship, r);
        sleeve(ship, m.berth()).ifPresent(gap -> {
            moored.get().put(m.berth().id(), new Moored(m.ship(), m.plot(), m.berth(), gap));
            port(ship).ifPresent(by -> pull(ship, DockRules.meet(by, DockRules.Port.of(m.berth().doorway()), gap), true));
        });
    }

    // ---- the open hatch ---------------------------------------------------------------------------------------

    /** The way on from where a player is, if the hatch by them stands open to them or they are at a berth with a ship. */
    static Optional<Doorways.Pass> pass(ServerPlayer p) {
        MinecraftServer server = p.server;
        int plot = Interiors.plotOf(p);
        if (plot == 0) {
            for (Moored m : moored.get().values()) {
                if (p.level().dimension() != m.berth().level() || pulling(m.ship()) || m.berth().doorway().apart(p.getX(), p.getY(), p.getZ()) > ShipDoor.FAR) continue;
                ShipEntity s = Jumps.find(server, m.ship()).orElse(null);
                ShipDoor.Frame in = Interiors.hatchFrame(server, m.plot());
                if (s == null || in == null || Voyage.strangerRefusal(p, s).isPresent()) continue;
                return Optional.of(new Doorways.Pass(m.berth().id(), m.berth().doorway(), in.turned(), Interiors.KEY, m.plot(), s.getId(), Doorways.NOTHING, Doorways.HATCH,
                        (who, to, yaw) -> Interiors.stepIn(who, s, m.plot(), to, yaw)));
            }
            return Optional.empty();
        }
        ShipDoor.Frame here = Interiors.hatchFrame(server, plot);
        if (here == null) return Optional.empty();
        for (Moored m : moored.get().values()) if (m.plot() == plot) {
            if (pulling(m.ship()) || m.berth().refusal(p).isPresent()) return Optional.empty();
            ServerLevel out = server.getLevel(m.berth().level());
            return out == null ? Optional.empty() : Optional.of(new Doorways.Pass(m.berth().id(), here, m.berth().doorway().turned(), out.dimension(), 0, 0, Doorways.HATCH, Doorways.NOTHING,
                    (who, to, yaw) -> Interiors.walkTo(who, out, to, yaw)));
        }
        Link l = at(plot).orElse(null);
        if (l == null || pulling(l.a()) || pulling(l.b()) || shut(p, plot).isPresent()) return Optional.empty();
        int over = l.overPlot(plot);
        ShipDoor.Frame there = Interiors.hatchFrame(server, over);
        return there == null ? Optional.empty() : Optional.of(new Doorways.Pass(l, here, there.turned(), Interiors.KEY, over, 0, Doorways.HATCH, Doorways.HATCH, (who, to, yaw) -> {
            if (home(who, l, plot)) guests.get().remove(who.getUUID());
            else guests.get().put(who.getUUID(), plot);
            Interiors.walkTo(who, Interiors.level(server), to, yaw);
        }));
    }

    /** A ship is about to be no more: what is docked to it lets go. */
    static void gone(ShipEntity ship) {
        of(ship.getUUID()).ifPresent(l -> undock(ship.getServer(), l, l.a().equals(ship.getUUID()) ? l.plotA() : l.plotB()));
        if (moored(ship.getUUID()) instanceof Moored m) unmoor(ship.getServer(), m);
        Boarding.tornOff(ship);
        pulls.get().remove(ship.getUUID());
    }

    /** A ship is about to be taken elsewhere, by a pad or into the hangar: guests go back at once. */
    public static void apart(ShipEntity ship) {
        of(ship.getUUID()).ifPresent(l -> undock(ship.getServer(), l, 0));
        if (moored(ship.getUUID()) instanceof Moored m) unmoor(ship.getServer(), m);
        Boarding.tornOff(ship);
        pulls.get().remove(ship.getUUID());
    }

    // ---- the hatch --------------------------------------------------------------------------------------------

    private static Optional<Link> at(int plot) {
        return links.get().stream().filter(x -> x.plotA() == plot || x.plotB() == plot).findFirst();
    }

    /** Whether the way on from this plot leads someone back to the ship they came from. */
    private static boolean home(ServerPlayer p, Link l, int plot) {
        return Integer.valueOf(l.overPlot(plot)).equals(guests.get().get(p.getUUID()));
    }

    /** Why someone can't go over by the hatch of this plot, as a message. */
    static Optional<String> shut(ServerPlayer p, int plot) {
        for (Moored m : moored.get().values()) if (m.plot() == plot) return m.berth().refusal(p);
        Link l = at(plot).orElse(null);
        ShipEntity other = l == null ? null : Jumps.find(p.server, l.over(plot)).orElse(null);
        if (other == null) return Optional.of("voyage.dock.hatch_shut");
        return home(p, l, plot) ? Optional.empty() : Voyage.strangerRefusal(p, other);
    }

    /** Where the hatch of a plot leads this player now, for its label. */
    static int leads(ServerPlayer p, int plot) {
        if (shut(p, plot).isPresent()) return DoorPayloads.Here.SHUT;
        return moored.get().values().stream().anyMatch(m -> m.plot() == plot) ? DoorPayloads.Here.STATION : DoorPayloads.Here.SHIP;
    }

    /** Someone inside used the hatch: they go over to the other ship, or back. */
    static void through(ServerPlayer p, int plot) {
        Optional<String> no = shut(p, plot);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, no.get());
            return;
        }
        for (Moored m : moored.get().values()) if (m.plot() == plot) {
            ServerLevel out = p.server.getLevel(m.berth().level());
            ShipDoor.Frame f = m.berth().doorway();
            if (out != null) Interiors.walkTo(p, out, f.at(-1.2, 0, 0), (float) Math.toDegrees(Math.atan2(f.ox(), -f.oz())));
            return;
        }
        Link l = at(plot).orElseThrow();
        ShipEntity other = Jumps.find(p.server, l.over(plot)).orElseThrow();
        int to = l.overPlot(plot);
        boolean home = home(p, l, plot);
        if (home) guests.get().remove(p.getUUID());
        else guests.get().put(p.getUUID(), plot);
        Interiors.toHatch(p, to);
        Notify.bar(p, Notify.Tone.NOTE, "voyage.dock.crossed", other.design().name());
    }

    /** Shows two ships as docked, for a picture. */
    public static void forTestsShow(ShipEntity a, ShipEntity b) {
        a.setDocked(b.getId());
        b.setDocked(a.getId());
    }

    /** Whether the hatch of the rooms a player is in stands open to a station. */
    public static boolean forTestsOpen(ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        return leads(p, plot) == DoorPayloads.Here.STATION && pass(p).isPresent();
    }

    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    /** Draws a docked ship in as in space, where the test world has only air. */
    public static void forTestsPull(ShipEntity ship, ShipEntity to) {
        ship.setOnGround(false);
        to.setOnGround(false);
        pull(ship, to);
    }

    /** Has every ship that is being drawn in be there at once. */
    public static void forTestsArrive(MinecraftServer server) {
        pulls.get().replaceAll((id, p) -> new Pull(p.from(), p.to(), server.getTickCount() - p.ticks(), p.ticks(), p.follows()));
        tick(server);
    }

    /** Someone went into a ship by its door: they are where they mean to be. */
    static void forget(ServerPlayer p) {
        guests.get().remove(p.getUUID());
    }
}
