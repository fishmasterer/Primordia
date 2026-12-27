package dev.primordia.core.civ;

import dev.primordia.core.civ.Scene.When;
import dev.primordia.core.civ.rival.RivalTrait;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Which scene a town, a camp or a city shows next. Every condition a scene names must hold; of those left, one is drawn by
 * weight, and what has just happened here weighs most, so that a visitor can read the place without a screen.
 */
public final class Scenes {
    private Scenes() {}

    /** Ticks between two scenes of one place, at least and at most. */
    public static final int GAP_LEAST = 600, GAP_MOST = 1200;
    /** A place shows this many at once, no two of them in one area this wide. */
    public static final int AT_ONCE = 3, AREA = 16;
    /** Scenes are shown while a player is this near. */
    public static final int NEAR = 48;
    /** How wide a full block is shown when it is a scene's prop, and the room between it and a body. */
    public static final double PROP = 0.6, ELBOW_ROOM = 0.5;
    /** Ticks an actor may take to walk to its place. */
    public static final int GIVE_UP = 200;
    /** Ticks a player stands in a circle to have joined, and how much cheer a town can get that way in a day. */
    public static final int JOIN = 60, CHEER_A_DAY = 3;
    /** Ticks a fire's embers, or a captured city's surrender, wait for citizens to come. */
    public static final int CALL = 2400;
    /** Embers left where a fire was put out, at most; each time somebody sprays for so many ticks one goes out. */
    public static final int EMBERS = 5, SPRAY = 30;
    /** Citizens this near a fire run to it, whatever their work. */
    public static final int HELP = 32;
    /** How much more what just happened weighs, and what tells this place from another. */
    static final int NOTABLE = 6, PARTICULAR = 2;

    /**
     * How things stand in a place now.
     *
     * @param nearest how the place feels about the nearest player's town, and {@code owner} about the side that owns it
     * @param after   what happened here lately
     * @param has     buildings that stand
     * @param free    citizens with nothing to do
     */
    public record Moment(double mood, String time, String speciality, String owner, String nearest, Set<String> after, Set<String> has, boolean civ, int free) {}

    public static boolean fits(Scene s, Moment m) {
        When w = s.when();
        return m.mood >= w.least() && m.mood <= w.most()
                && is(w.time(), m.time) && is(w.speciality(), m.speciality) && is(w.attitude(), w.greets() ? m.nearest : m.owner)
                && (w.after().equals("none") || m.after.contains(w.after()))
                && m.has.containsAll(w.needs()) && (!s.where().startsWith("building:") || m.has.contains(s.where().substring(9)))
                && (w.stage().equals("both") || w.stage().equals(m.civ ? "civ" : "tribe"))
                && s.places().size() <= m.free;
    }

    private static boolean is(String wanted, String now) {
        return wanted.equals("any") || wanted.equals(now);
    }

    static int weight(Scene s) {
        return s.weight() * (s.when().notable() ? NOTABLE : 1) * (s.when().particular() ? PARTICULAR : 1);
    }

    /** Draws one of the scenes that fit and are not in {@code not}. {@code roll} is 0 to 1. */
    public static Optional<String> pick(Map<String, Scene> all, Moment m, Collection<String> not, double roll) {
        List<String> ids = new ArrayList<>();
        int total = 0;
        for (var e : new TreeMap<>(all).entrySet()) {
            if (not.contains(e.getKey()) || !fits(e.getValue(), m)) continue;
            ids.add(e.getKey());
            total += weight(e.getValue());
        }
        double at = Math.max(0, Math.min(0.999999, roll)) * total;
        for (String id : ids) if ((at -= weight(all.get(id))) < 0) return Optional.of(id);
        return Optional.empty();
    }

    /** The part of the day, by the game's day ticks. */
    public static String time(long dayTime) {
        int t = (int) Math.floorMod(dayTime, 24_000L);
        return t >= 23_000 || t < 1_500 ? "dawn" : t < 11_500 ? "day" : t < 13_800 ? "dusk" : "night";
    }

    public static String speciality(TownStyle s) {
        return switch (s) {
            case MARTIAL -> "war";
            case MERCANTILE -> "trade";
            case HEARTHBOUND -> "faith";
        };
    }

    public static String speciality(RivalTrait t) {
        return switch (t) {
            case MARTIAL -> "war";
            case MERCHANT -> "trade";
            case DEVOUT -> "faith";
            case BUILDER -> "craft";
            case HERMIT -> "farm";
        };
    }

    /** How a city shows it feels about a town, from the relation between them. */
    public static String attitude(int relation) {
        return relation >= 40 ? "friendly" : relation <= -25 ? "hostile" : "neutral";
    }

    /** How much further out than written a body of this width stands, so that it is beside the prop: 1 where there is room already. */
    public static double beside(double far, double width) {
        return far <= 0 ? 1 : Math.max(1, (PROP / 2 + ELBOW_ROOM + width / 2) / far);
    }

    /** Whether two scenes would stand in one area. */
    public static boolean crowded(double x, double z, double ox, double oz) {
        return Math.max(Math.abs(x - ox), Math.abs(z - oz)) < AREA;
    }
}
