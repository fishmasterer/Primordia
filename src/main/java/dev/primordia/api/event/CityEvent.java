package dev.primordia.api.event;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

import java.util.UUID;

/**
 * Rival cities and the towns dealing with them (Civilization stage). Advancements, the Unity Spire, DNA rewards and
 * the HUD listen to these, never to a route directly.
 */
public abstract class CityEvent extends Event {
    private final MinecraftServer server;
    private final UUID city, town;

    protected CityEvent(MinecraftServer server, UUID city, UUID town) {
        this.server = server;
        this.city = city;
        this.town = town;
    }

    public MinecraftServer getServer() { return server; }

    public UUID getCity() { return city; }

    /** The town (its id is the tribe id it grew from). */
    public UUID getTown() { return town; }

    /** A member of the town met the city for the first time. */
    public static final class Met extends CityEvent {
        public Met(MinecraftServer s, UUID city, UUID town) { super(s, city, town); }
    }

    /** The town's loyalty there changed by {@code delta}, to {@code loyalty}. */
    public static final class LoyaltyChanged extends CityEvent {
        public final int delta, loyalty;
        public final String source;

        public LoyaltyChanged(MinecraftServer s, UUID city, UUID town, int delta, int loyalty, String source) {
            super(s, city, town);
            this.delta = delta;
            this.loyalty = loyalty;
            this.source = source;
        }
    }

    /** The city joined the town, as {@code kind} (Partner, Befriended, Occupied, Joined). */
    public static final class Joined extends CityEvent {
        public final String kind;

        public Joined(MinecraftServer s, UUID city, UUID town, String kind) {
            super(s, city, town);
            this.kind = kind;
        }
    }

    /** The town no longer holds the city (rebellion, or displaced in a war). */
    public static final class Left extends CityEvent {
        public final String why;

        public Left(MinecraftServer s, UUID city, UUID town, String why) {
            super(s, city, town);
            this.why = why;
        }
    }

    /** The town's leader raised the last banner on its Unity Spire: the Civilization stage is done. {@link #getCity()} is the town. */
    public static final class SpireRaised extends CityEvent {
        public SpireRaised(MinecraftServer s, UUID town) { super(s, town, town); }
    }
}
