package dev.primordia.core.galaxy.deep;

import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityRules;

import java.util.ArrayList;
import java.util.List;

/**
 * A city as seen from space: a patch of roofs by day and of lit windows by night, where it stands on the ground.
 *
 * @param way  the way to it from the planet's middle, as a unit
 * @param size how far its lights reach, as an angle at the planet's middle
 * @param who  whose it is, which is the colour of its lights
 */
public record CityLight(double[] way, double size, Who who) {
    /** Whose a city is, to one player. */
    public enum Who {
        /** A planet's own people, or a city of the home world. */
        PEOPLE(0xFFC468),
        /** An empire that flies between stars. */
        EMPIRE(0xD9B0FF),
        /** The player's own town. */
        YOURS(0x74F0D0),
        /** Another player's town. */
        OTHERS(0xFF9C8C);

        public final int rgb;

        Who(int rgb) {
            this.rgb = rgb;
        }
    }

    static final double LEAST = 0.05, MOST = 0.24;

    /**
     * A city that stands at x, z on a planet whose land reaches {@code half} from its middle.
     *
     * @param grown how big it has grown, 0 for a few huts to 1 for a great city
     */
    public static CityLight at(double x, double z, double half, double grown, Who who) {
        return new CityLight(SystemLayout.up(x, z, half), LEAST + (MOST - LEAST) * Grain.clamp(grown), who);
    }

    /** A city of a planet's people, or of an empire on a world of its own. */
    public static CityLight of(City c, double edge, Who who) {
        double built = switch (c.size()) {
            case VILLAGE -> 0.1;
            case TOWN -> 0.35;
            case CITY, GREAT_CITY, CAPITAL, CASTLE -> 0.65;
        };
        return at(c.x(), c.z(), SystemLayout.half(edge), built + 0.3 * c.wealth() / CityRules.MOST_WEALTH, who);
    }

    /** Three numbers a city: its way as two angles, its size, and whose it is. */
    public static int[] pack(List<CityLight> cities) {
        int[] out = new int[cities.size() * 3];
        for (int i = 0; i < cities.size(); i++) {
            CityLight c = cities.get(i);
            out[i * 3] = (int) Math.round(Math.atan2(c.way[2], c.way[0]) * 10000);
            out[i * 3 + 1] = (int) Math.round(Math.asin(Math.max(-1, Math.min(1, c.way[1]))) * 10000);
            out[i * 3 + 2] = (int) Math.round(c.size * 1000) << 4 | c.who.ordinal();
        }
        return out;
    }

    public static List<CityLight> unpack(int[] a) {
        List<CityLight> out = new ArrayList<>();
        for (int i = 0; i + 2 < a.length; i += 3) {
            double round = a[i] / 10000.0, up = a[i + 1] / 10000.0;
            out.add(new CityLight(new double[]{Math.cos(round) * Math.cos(up), Math.sin(up), Math.sin(round) * Math.cos(up)},
                    Math.max(LEAST, Math.min(MOST, (a[i + 2] >> 4) / 1000.0)), Who.values()[Math.min(Who.values().length - 1, a[i + 2] & 15)]));
        }
        return out;
    }
}
