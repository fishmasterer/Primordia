package dev.primordia.core.wild.events;

/**
 * The rain storm as a director event, as in Spore. Weather is one for the whole world in Minecraft, so whether the
 * event may start the rain itself is a server setting ({@code wildEventsWeather}): on by default in single player,
 * off on a dedicated server, where one player's storm would rain on everyone. With it off the event waits for real
 * rain and runs on top of it.
 */
public final class RainStormRules {
    private RainStormRules() {}

    /** The {@code wildEventsWeather} setting. */
    public enum Setting { AUTO, ON, OFF }

    /** Distant thunder rolls this often while it runs, for the feel of it. */
    public static final int THUNDER_TICKS = 15 * 20;

    /** Whether the event may start and stop the rain on this server. */
    public static boolean controlsWeather(Setting s, boolean dedicated) {
        return switch (s) {
            case ON -> true;
            case OFF -> false;
            case AUTO -> !dedicated;
        };
    }

    /** Whether a storm may start now: it brings its own rain, or rain is falling already. */
    public static boolean mayStart(boolean controls, boolean raining) {
        return controls || raining;
    }

    /** Whether to clear the sky when it ends: only rain it started itself, and only while still raining. */
    public static boolean clearsAtEnd(boolean startedRain, boolean stillRaining) {
        return startedRain && stillRaining;
    }
}
