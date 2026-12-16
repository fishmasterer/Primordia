package dev.primordia.core.tribe;

/**
 * The HUD's raid banner: whether a rival raid is on its way, whose, how long until it arrives and which way to look.
 *
 * @param bearing degrees clockwise from north, from the Totem toward the raiders' camp
 */
public record RivalRaidView(boolean incoming, String rival, int secondsLeft, float bearing) {
    public static final RivalRaidView NONE = new RivalRaidView(false, "", 0, 0);

    /** Minecraft's bearing from (fromX, fromZ) to (toX, toZ): 0 north (-z), 90 east (+x). */
    public static float bearing(int fromX, int fromZ, int toX, int toZ) {
        double deg = Math.toDegrees(Math.atan2(toX - fromX, -(toZ - fromZ)));
        return (float) ((deg + 360) % 360);
    }
}
