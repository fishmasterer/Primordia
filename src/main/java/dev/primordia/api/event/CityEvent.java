package dev.primordia.api.event;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

import javax.annotation.Nullable;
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

    /**
     * How the town stands with the city changed by {@code delta}, to {@code loyalty}. While the town doesn't hold the
     * city, that is one of its three bars there, named by {@code bar} ("TRADE", "SWAY" or "FORCE"); once it does,
     * {@code bar} is empty and it is the city's loyalty.
     */
    public static final class LoyaltyChanged extends CityEvent {
        public final int delta, loyalty;
        public final String source, bar;

        public LoyaltyChanged(MinecraftServer s, UUID city, UUID town, int delta, int loyalty, String source, String bar) {
            super(s, city, town);
            this.delta = delta;
            this.loyalty = loyalty;
            this.source = source;
            this.bar = bar;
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
        /** The nation that has the city now, a town's id or a rival civilization's; null if it rebelled or was given up. */
        @Nullable
        public final UUID takenBy;
        /** By which way they took it, "TRADE", "SWAY" or "FORCE"; empty if nobody did. */
        public final String bar;

        public Left(MinecraftServer s, UUID city, UUID town, String why) {
            this(s, city, town, why, null, "");
        }

        public Left(MinecraftServer s, UUID city, UUID town, String why, @Nullable UUID takenBy, String bar) {
            super(s, city, town);
            this.why = why;
            this.takenBy = takenBy;
            this.bar = bar;
        }
    }

    /** A rival nation's move on a city the town holds, or on the town itself, has been decided: one that was under way, by road or as a raid. */
    public static final class RivalMove extends CityEvent {
        /** The city that sent it. */
        public final UUID from;
        /** The way it went by, "TRADE", "SWAY" or "FORCE". */
        public final String bar;
        /** Whether it got through; else it was stopped or beaten. */
        public final boolean landed;

        public RivalMove(MinecraftServer s, UUID city, UUID town, UUID from, String bar, boolean landed) {
            super(s, city, town);
            this.from = from;
            this.bar = bar;
            this.landed = landed;
        }
    }

    /** The town's leader raised the last banner on its Unity Spire: the Civilization stage is done. {@link #getCity()} is the town. */
    public static final class SpireRaised extends CityEvent {
        public SpireRaised(MinecraftServer s, UUID town) { super(s, town, town); }
    }
}
