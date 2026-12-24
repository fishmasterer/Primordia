package dev.primordia.core.vanilla;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The lines of a Way Sign (vanilla bridges audit, idea 5, after Supplementaries' Way Sign): a compass used on a sign
 * writes on it how far, and which way, your own places and the places you have met lie from it. Pure rules: which
 * places, in what order, and how a line reads.
 */
public final class WayLines {
    private WayLines() {}

    /** A sign has four lines of about fifteen characters. */
    public static final int LINES = 4, WIDTH = 15;

    /** A place that may go on a sign: your own (Nest, Totem, Town Hall) or one you have met. */
    public record Place(String name, int x, int z, boolean own) {}

    /** The eight compass points, from north round to north-west. */
    private static final String[] POINTS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    /** The compass point from the sign to the place (Minecraft's north is -z). */
    public static String point(int dx, int dz) {
        double deg = Math.toDegrees(Math.atan2(dx, -dz));
        int i = (int) Math.round(((deg % 360) + 360) % 360 / 45.0) % 8;
        return POINTS[i];
    }

    /** One line: the name, cut to fit, then the distance in blocks and the compass point, "Nest 120 NE". */
    public static String line(Place p, int fromX, int fromZ) {
        return name(p, fromX, fromZ) + tail(p, fromX, fromZ);
    }

    /** The line's end: the distance in blocks and the compass point, or "here" beside the sign. */
    public static String tail(Place p, int fromX, int fromZ) {
        int dx = p.x() - fromX, dz = p.z() - fromZ;
        int dist = (int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz));
        return dist < 8 ? " here" : " " + dist + " " + point(dx, dz);
    }

    /** The place's name, cut to leave room for the line's end. */
    public static String name(Place p, int fromX, int fromZ) {
        int room = Math.max(1, WIDTH - tail(p, fromX, fromZ).length());
        return p.name().length() > room ? p.name().substring(0, room) : p.name();
    }

    /** The places a sign shows: your own first, nearest first, then the nearest places you have met, four at most. */
    public static List<Place> pick(List<Place> places, int fromX, int fromZ) {
        Comparator<Place> near = Comparator.comparingDouble(p -> {
            double dx = p.x() - fromX, dz = p.z() - fromZ;
            return dx * dx + dz * dz;
        });
        List<Place> out = new ArrayList<>(places.stream().filter(Place::own).sorted(near).toList());
        places.stream().filter(p -> !p.own()).sorted(near).forEach(out::add);
        return out.size() > LINES ? List.copyOf(out.subList(0, LINES)) : List.copyOf(out);
    }
}
