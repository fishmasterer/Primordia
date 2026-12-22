package dev.primordia.api.event;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

import java.util.UUID;

/**
 * A colony's route sold spice to a Trade Post at dawn. Posted once for each sale on the server thread, after the
 * money has gone to the town's fund. It can't be changed.
 */
public final class SpiceRouteEvent extends Event {
    private final MinecraftServer server;
    private final UUID town;
    private final String planet, post, spice;
    private final int lots, paid;

    public SpiceRouteEvent(MinecraftServer server, UUID town, String planet, String post, String spice, int lots, int paid) {
        this.server = server;
        this.town = town;
        this.planet = planet;
        this.post = post;
        this.spice = spice;
        this.lots = lots;
        this.paid = paid;
    }

    public MinecraftServer getServer() { return server; }

    /** The town whose colony sold it. */
    public UUID getTown() { return town; }

    /** The planet the spice came from. */
    public String getPlanet() { return planet; }

    /** The planet whose Trade Post bought it. */
    public String getPost() { return post; }

    /** The spice's id, without a namespace ("moonsalt"). */
    public String getSpice() { return spice; }

    public int getLots() { return lots; }

    /** What the town was paid ({@code MoneyEvent} is posted for it too). */
    public int getPaid() { return paid; }

    /** @deprecated the money is a balance now, not emeralds: use {@link #getPaid()}. */
    @Deprecated
    public int getEmeralds() { return paid; }
}
