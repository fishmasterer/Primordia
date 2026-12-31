package dev.primordia.neoforge.voyage.headquarters;

import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Docking;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The berths of stations: a pilot near a free one docks there by the key that docks with ships ({@link Docking}), if the Dock is open to them. */
public final class HqBerths {
    private HqBerths() {}

    /** Pilots who were told of a berth and haven't left it since. */
    private static final ServerScoped<Set<UUID>> told = ServerScoped.perPlayer(HashSet::new); // memory-only: at worst they are told again

    /** One berth of a station, by its number in the model. */
    private record Berth(int star, String empire, int number, ShipDoor.Frame doorway) implements Docking.Berth {
        @Override
        public String id() {
            return "headquarters:" + star + ":" + number;
        }

        @Override
        public ResourceKey<Level> level() {
            return Deep.KEY;
        }

        /** Once its empire has lost the star, nobody shuts it. */
        @Override
        public Optional<String> refusal(ServerPlayer p) {
            return p.gameMode.isCreative() || !Stations.holds(p, star, empire) || HqVisits.open(p, empire, HqPlace.DOCK) ? Optional.empty() : Optional.of("voyage.headquarters.berth_shut");
        }
    }

    /** A spot's doorway in the world, for a plan whose middle is there. */
    static ShipDoor.Frame doorway(HqPlan.Spot s, BlockPos at) {
        double a = Math.toRadians(s.yaw());
        return new ShipDoor.Frame(at.getX() + s.x(), at.getY() + s.y(), at.getZ() + s.z(), -Math.sin(a), Math.cos(a));
    }

    /** The nearest free berth in reach of the ship a player flies, once its wall is there. */
    private static Optional<Berth> near(ServerPlayer p, ShipEntity ship) {
        if (!(ship.level() instanceof ServerLevel deep) || !Deep.is(deep)) return Optional.empty();
        Vec3 collar = ship.collar().map(c -> c[0]).orElse(ship.position());
        int star = dev.primordia.core.galaxy.SystemLayout.starAt(ship.getBlockX(), ship.getBlockZ());
        Stations.Station s = Stations.of(p.server, star).filter(x -> x.kept().wider(Docking.RANGE).holds(collar.x, collar.y, collar.z)).orElse(null);
        HqPlan plan = s == null ? null : Stations.plan(p.server, s);
        if (plan == null) return Optional.empty();
        var spots = plan.all(HqPlan.Use.BERTH).toList();
        return java.util.stream.IntStream.range(0, spots.size()).mapToObj(i -> new Berth(star, s.empire(), i, doorway(spots.get(i), s.at())))
                .filter(b -> apart(b, collar) <= Docking.RANGE && !Docking.taken(b) && Stations.stands(deep, BlockPos.containing(b.doorway().x() - b.doorway().ox(), b.doorway().y(), b.doorway().z() - b.doorway().oz())))
                .min(Comparator.comparingDouble(b -> apart(b, collar)));
    }

    private static double apart(Berth b, Vec3 collar) {
        return b.doorway().apart(collar.x, collar.y - ShipDoor.HIGH / 2, collar.z);
    }

    /** Whether a free berth this pilot may use is in reach of their ship. */
    public static boolean inReach(ServerPlayer p, ShipEntity ship) {
        return near(p, ship).filter(b -> b.refusal(p).isEmpty()).isPresent();
    }

    /** The key was pressed at the helm: docks at the nearest free berth. False if none is in reach, and the key means a ship. */
    public static boolean dock(ServerPlayer p, ShipEntity ship) {
        Berth b = near(p, ship).orElse(null);
        if (b == null) return false;
        Docking.dockAt(p, b).ifPresentOrElse(no -> Notify.bar(p, Notify.Tone.NOTE, no),
                () -> Notify.bar(p, Notify.Tone.NEWS, "voyage.headquarters.berth", Stations.name(b.empire())));
        return true;
    }

    /** Tells a pilot once that a berth is in reach, and by which key. */
    static void tell(ServerPlayer p) {
        Berth b = p.getVehicle() instanceof ShipEntity ship && ship.getControllingPassenger() == p && ship.docked() == 0 ? near(p, ship).orElse(null) : null;
        if (b == null) told.get().remove(p.getUUID());
        else if (told.get().add(p.getUUID()) && b.refusal(p).isEmpty())
            Notify.bar(p, Notify.Tone.NEWS, "voyage.headquarters.berth_free", Stations.name(b.empire()), Component.keybind("key.primordia.dock"));
    }
}
