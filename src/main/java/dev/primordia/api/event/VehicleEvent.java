package dev.primordia.api.event;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import javax.annotation.Nullable;

import java.util.UUID;

/**
 * Civilization vehicles. The vehicle is a {@code dev.primordia.neoforge.civ.vehicle.VehicleEntity}; read its design,
 * stats, hold and town through {@code Vehicles}. All are posted on the server thread.
 */
public abstract class VehicleEvent extends net.neoforged.bus.api.Event {
    private final Entity vehicle;
    @Nullable private final UUID town;

    protected VehicleEvent(Entity vehicle, @Nullable UUID town) {
        this.vehicle = vehicle;
        this.town = town;
    }

    public Entity getVehicle() { return vehicle; }

    /** The town that built it, or null for one spawned by a command. */
    @Nullable public UUID getTown() { return town; }

    /** A Vehicle Workshop finished a vehicle and set it down. */
    public static final class Built extends VehicleEvent {
        public Built(Entity vehicle, @Nullable UUID town) { super(vehicle, town); }
    }

    /** A vehicle was wrecked; half its materials dropped. */
    public static final class Wrecked extends VehicleEvent {
        public Wrecked(Entity vehicle, @Nullable UUID town) { super(vehicle, town); }
    }

    /**
     * A vehicle rolled (or sailed) onto a rival city's land. Posted once each time it enters, with whoever is driving
     * (null if nobody is). Trade deliveries listen to this.
     */
    public static final class Arrived extends VehicleEvent {
        private final UUID city;
        @Nullable private final Player driver;

        public Arrived(Entity vehicle, @Nullable UUID town, UUID city, @Nullable Player driver) {
            super(vehicle, town);
            this.city = city;
            this.driver = driver;
        }

        public UUID getCity() { return city; }

        @Nullable public Player getDriver() { return driver; }
    }

    /**
     * A crewed ram is against a city gate. Posted once a second while it stays there. {@code fillPerSecond} is the
     * share of the gate meter a second of ramming is worth for this wall ({@code SiegeHooks.gateFillPerSecond}); the
     * gate meter itself is the siege's.
     */
    public static final class RamAtGate extends VehicleEvent {
        private final UUID city;
        private final BlockPos gate;
        private final String wall;
        private final double fillPerSecond;

        public RamAtGate(Entity vehicle, @Nullable UUID town, UUID city, BlockPos gate, String wall, double fillPerSecond) {
            super(vehicle, town);
            this.city = city;
            this.gate = gate;
            this.wall = wall;
            this.fillPerSecond = fillPerSecond;
        }

        public UUID getCity() { return city; }

        /** The gate cell the ram touches (ground level). */
        public BlockPos getGate() { return gate; }

        /** PALISADE or STONE. */
        public String getWall() { return wall; }

        public double getFillPerSecond() { return fillPerSecond; }
    }

    /**
     * A parked, crewed catapult hit a city's wall post. The guard on that post should duck for {@code suppressTicks}.
     * No block is changed.
     */
    public static final class CatapultHit extends VehicleEvent {
        private final UUID city;
        private final BlockPos post;
        private final int suppressTicks;

        public CatapultHit(Entity vehicle, @Nullable UUID town, UUID city, BlockPos post, int suppressTicks) {
            super(vehicle, town);
            this.city = city;
            this.post = post;
            this.suppressTicks = suppressTicks;
        }

        public UUID getCity() { return city; }

        public BlockPos getPost() { return post; }

        public int getSuppressTicks() { return suppressTicks; }
    }

    /** In a siege the defenders have climbed on a vehicle with too few of its own on foot beside it: the first of them is on it. */
    public static final class Boarded extends VehicleEvent {
        public Boarded(Entity vehicle, @Nullable UUID town) { super(vehicle, town); }
    }
}
