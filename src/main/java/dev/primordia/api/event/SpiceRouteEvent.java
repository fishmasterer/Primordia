package dev.primordia.api.event;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

import java.util.UUID;

/**
 * A colony's route sold spice to a Trade Post at dawn. Posted once for each sale on the server thread, after the
 * emeralds have gone to the town's Launch Pad. It can't be changed.
 */
public final class SpiceRouteEvent extends Event {
    private final MinecraftServer server;
    private final UUID town;
    private final String planet, post, spice;
    private final int lots, emeralds;

    public SpiceRouteEvent(MinecraftServer server, UUID town, String planet, String post, String spice, int lots, int emeralds) {
        this.server = server;
        this.town = town;
        this.planet = planet;
        this.post = post;
        this.spice = spice;
        this.lots = lots;
        this.emeralds = emeralds;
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

    public int getEmeralds() { return emeralds; }
}
