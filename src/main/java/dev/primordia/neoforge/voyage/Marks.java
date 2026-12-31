package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.fight.AimRules;
import dev.primordia.core.voyage.fight.AimRules.Aim;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A ship's mark, the one place it lives: which ship its pilot has marked, and where on it they aim (boarding design 4.2).
 * The mark key ({@code key.primordia.mark}, CREW) marks what is on the pilot's line, and pressed again with that ship
 * still marked steps the aim through Hull, Engines, Weapons, Shield, Drive. Turrets and gunners fire at the same mark
 * (P4b). A player in the gunner's seat may press it too and keep a mark of their own, for the turrets and their own shots, so
 * two aboard can hold two ships. Until they do, they share the pilot's. Memory only: a restart forgets marks.
 */
public final class Marks {
    private Marks() {}

    /** A mark: the target, and the aim. */
    public record Mark(UUID target, Aim aim) {}

    private static final ServerScoped<Map<UUID, Mark>> marks = ServerScoped.perPlayer(HashMap::new); // memory-only: a ship's mark, by the ship, and a gunner's own, by the player until they log out
    private static final DustParticleOptions RING = new DustParticleOptions(new Vector3f(1f, 0.85f, 0.2f), 1.0f);

    /** The pilot pressed the mark key. */
    static void press(ServerPlayer p) {
        if (!(p.getVehicle() instanceof ShipEntity ship)) return;
        UUID holder = ship.getControllingPassenger() == p ? ship.getUUID() : gunner(p, ship) ? p.getUUID() : null;
        if (holder == null) return;
        var line = ShipTools.aim(p, ship, AimRules.MARK_RANGE);
        Mark had = marks.get().get(holder);
        Entity marked = had == null ? null : p.serverLevel().getEntity(had.target());
        if (line.target() instanceof ShipEntity t && (had == null || !t.getUUID().equals(had.target()))) {
            put(holder, t, Aim.HULL);
            Strikes.tell(ship, t, VoyagePayloads.Foe.NOTHING, null);
            Notify.bar(p, Notify.Tone.NOTE, "voyage.mark.on", t.getDisplayName());
        } else if (marked instanceof ShipEntity t && t.isAlive()) {
            Aim next = AimRules.step(had.aim(), !aimable(t));
            put(holder, t, next);
            Strikes.tell(ship, t, VoyagePayloads.Foe.NOTHING, null);
            Notify.bar(p, Notify.Tone.NOTE, aimable(t) ? "voyage.mark.aim." + next.id() : "voyage.mark.player", t.getDisplayName());
        } else if (had != null) {
            marks.get().remove(holder);
            Notify.bar(p, Notify.Tone.NOTE, "voyage.mark.off");
        }
    }

    /** Whether a ship can be aimed at in its systems: one that isn't a player's. */
    public static boolean aimable(ShipEntity t) {
        return t instanceof Voids.CorsairEntity;
    }

    static void set(ShipEntity ship, ShipEntity target, Aim aim) {
        put(ship.getUUID(), target, aim);
    }

    private static void put(UUID holder, ShipEntity target, Aim aim) {
        marks.get().put(holder, new Mark(target.getUUID(), aimable(target) ? aim : Aim.HULL));
    }

    /**
     * A crew member's shot hit this ship: it is marked, so the crew sees how it is doing and one press of the mark key aims at
     * its engines. The pilot's hits move the mark, with its aim; a gunner's never take it off what the pilot marked.
     */
    static void follow(ServerPlayer by, ShipEntity ship, ShipEntity target) {
        Mark had = marks.get().get(ship.getUUID());
        if (had == null) set(ship, target, Aim.HULL);
        else if (!had.target().equals(target.getUUID()) && ship.getControllingPassenger() == by) set(ship, target, had.aim());
    }

    /** A ship's mark, if it has one. */
    public static Optional<Mark> of(ShipEntity ship) {
        return Optional.ofNullable(marks.get().get(ship.getUUID()));
    }

    /** Whether this player works the gunner's seat of this ship, and doesn't fly it. */
    private static boolean gunner(ServerPlayer p, ShipEntity ship) {
        return ship.getControllingPassenger() != p && ship.seatOf(p) == BeltRules.GUNNER && BeltRules.GUNNER != ship.stationSeat() && ship.works(BeltRules.GUNNER);
    }

    /** The mark a gunner keeps of their own, if they sit there and have one. */
    static Optional<Mark> own(ServerPlayer p, ShipEntity ship) {
        Mark m = marks.get().get(p.getUUID());
        return m != null && gunner(p, ship) ? Optional.of(m) : Optional.empty();
    }

    /** The mark someone aboard goes by: a gunner's own, or else the ship's. */
    static Optional<Mark> seen(ServerPlayer p, ShipEntity ship) {
        return own(p, ship).or(() -> of(ship));
    }

    /** Someone got off a ship: a mark of their own stays with its guns. */
    static void left(Entity e) {
        marks.get().remove(e.getUUID());
    }

    /** The aim of whoever fired this hit at this ship: a system only if the shooter's ship has it marked. */
    public static Aim aimOf(@Nullable Entity shooter, ShipEntity at) {
        if (!(shooter instanceof ServerPlayer p) || !(p.getVehicle() instanceof ShipEntity ship) || !aimable(at)) return Aim.HULL;
        return own(p, ship).filter(m -> m.target().equals(at.getUUID())).or(() -> of(ship).filter(m -> m.target().equals(at.getUUID()))).map(Mark::aim).orElse(Aim.HULL);
    }

    /** The aim of a ship's mark, for its weapons' rate: they share a trigger, so a gunner who aims at a system slows them as the pilot does. */
    static Aim aimOf(ShipEntity ship) {
        Aim aim = of(ship).map(Mark::aim).orElse(Aim.HULL);
        if (aim == Aim.HULL) for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer p && own(p, ship).isPresent()) return own(p, ship).get().aim();
        return aim;
    }

    /** Once a second: marks out of reach or on ships gone are dropped, and the pilot sees a ring where they aim. */
    static void second(ServerLevel level, ShipEntity ship) {
        second(level, ship, ship.getUUID(), ship.getControllingPassenger() instanceof ServerPlayer p ? p : null);
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer p) {
            if (gunner(p, ship)) second(level, ship, p.getUUID(), p);
            else marks.get().remove(p.getUUID()); // they left the guns
        }
    }

    private static void second(ServerLevel level, ShipEntity ship, UUID holder, @Nullable ServerPlayer aims) {
        Mark m = marks.get().get(holder);
        if (m == null) return;
        Entity t = level.getEntity(m.target());
        if (!(t instanceof ShipEntity target) || !t.isAlive() || t.distanceTo(ship) > AimRules.MARK_RANGE) {
            marks.get().remove(holder);
            return;
        }
        Strikes.tell(ship, target, VoyagePayloads.Foe.NOTHING, null);
        if (aims == null) return;
        Vec3 at = m.aim().system().flatMap(target::systemAt).orElse(target.position().add(0, target.getBbHeight() / 2, 0));
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * i / 12;
            level.sendParticles(aims, RING, true, at.x + Math.cos(a) * 1.2, at.y, at.z + Math.sin(a) * 1.2, 1, 0, 0, 0, 0);
        }
    }

    /** Who has marked this ship: the pilots of the ships whose mark it is, and the gunners who marked it themselves. */
    public static java.util.List<ServerPlayer> markedBy(ServerLevel level, ShipEntity target) {
        java.util.List<ServerPlayer> out = new java.util.ArrayList<>();
        for (var e : marks.get().entrySet())
            if (e.getValue().target().equals(target.getUUID()) && level.getEntity(e.getKey()) instanceof ServerPlayer p) {
                if (p.getVehicle() instanceof ShipEntity s && gunner(p, s)) out.add(p);
            }
            else if (e.getValue().target().equals(target.getUUID()) && level.getEntity(e.getKey()) instanceof ShipEntity s && s.getControllingPassenger() instanceof ServerPlayer sp)
                out.add(sp);
        return out;
    }

    public static void forTestsSet(ShipEntity ship, ShipEntity target, Aim aim) {
        set(ship, target, aim);
    }

    public static void forTestsPress(ServerPlayer p) {
        press(p);
    }
}
