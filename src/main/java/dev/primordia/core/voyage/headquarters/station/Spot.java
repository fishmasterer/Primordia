package dev.primordia.core.voyage.headquarters.station;

/**
 * A marked place in a station: where somebody stands or something is used, and which way it faces.
 *
 * @param id  what it is for and which one, as {@code berth/1} or {@code envoy/3}; never changed once a station has it
 * @param x   the middle of it, in blocks from the station's own middle
 * @param y   what one stands on
 * @param yaw the way it faces, in the game's degrees: 0 south, 90 west, 180 north, 270 east. A berth faces out, to its ship
 */
public record Spot(String id, double x, double y, double z, float yaw) {
    /** What it is for: the name before the slash. */
    public String kind() {
        int i = id.indexOf('/');
        return i < 0 ? id : id.substring(0, i);
    }
}
