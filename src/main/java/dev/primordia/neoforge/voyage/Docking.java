package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Two ships side by side with their docking collars joined, so that each crew can walk into the other's rooms
 * ({@link Interiors}). One pilot asks and the other agrees, and it is for friends: each has to be allowed aboard the other's
 * ship. Neither ship moves until a pilot undocks them.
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

    static void register() {
        WorldClock.every(20, Docking::second);
    }

    // ---- the key ----------------------------------------------------------------------------------------------

    /** A pilot pressed the key: undock, agree to being asked, or ask the nearest ship. */
    public static void press(ServerPlayer p) {
        Optional<ShipEntity> mine = Jumps.piloting(p);
        if (mine.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.dock.pilot");
            return;
        }
        ShipEntity ship = mine.get();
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
        Optional<String> no = notReady(ship);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, no.get());
            return;
        }
        Optional<ShipEntity> near = p.serverLevel().getEntitiesOfClass(ShipEntity.class, ship.getBoundingBox().inflate(RANGE + 32),
                        s -> s != ship && s.getClass() == ShipEntity.class && s.isAlive() && s.owner() != null && gap(ship, s) <= RANGE)
                .stream().min(Comparator.comparingDouble(s -> gap(ship, s)));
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
        if (no.isEmpty() && of(other.getUUID()).isPresent()) no = Optional.of("voyage.dock.taken");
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
        mine.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        other.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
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
            Interiors.toHatch(p, own);
            Notify.bar(p, Notify.Tone.NEWS, "voyage.dock.back");
        }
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
            if (a == null || b == null || gap(a, b) > RANGE + 1 || a.work() != null || b.work() != null) {
                undock(server, l, 0);
                continue;
            }
            // A body that was unloaded and came back has a new id, and no mark of its own.
            a.setDocked(b.getId());
            b.setDocked(a.getId());
            if (Interiors.anyone(server, l.plotA()) || Interiors.anyone(server, l.plotB()))
                for (ShipEntity s : List.of(a, b)) Jumps.hold((ServerLevel) s.level(), BlockPos.containing(s.position()));
        }
    }

    /** A ship is about to be no more: what is docked to it lets go. */
    static void gone(ShipEntity ship) {
        of(ship.getUUID()).ifPresent(l -> undock(ship.getServer(), l, l.a().equals(ship.getUUID()) ? l.plotA() : l.plotB()));
    }

    /** A ship is about to be taken elsewhere, by a pad or into the hangar: guests go back at once. */
    static void apart(ShipEntity ship) {
        of(ship.getUUID()).ifPresent(l -> undock(ship.getServer(), l, 0));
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
        Link l = at(plot).orElse(null);
        ShipEntity other = l == null ? null : Jumps.find(p.server, l.over(plot)).orElse(null);
        if (other == null) return Optional.of("voyage.dock.hatch_shut");
        return home(p, l, plot) ? Optional.empty() : Voyage.strangerRefusal(p, other);
    }

    /** Someone inside used the hatch: they go over to the other ship, or back. */
    static void through(ServerPlayer p, int plot) {
        Optional<String> no = shut(p, plot);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, no.get());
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

    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    /** Someone went into a ship by its door: they are where they mean to be. */
    static void forget(ServerPlayer p) {
        guests.get().remove(p.getUUID());
    }
}
