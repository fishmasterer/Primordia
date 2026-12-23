package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Giant;
import dev.primordia.core.galaxy.PlanetCharacter.Moon;
import dev.primordia.core.galaxy.PlanetCharacter.Ring;
import dev.primordia.core.galaxy.PlanetCharacter.RingKind;
import dev.primordia.core.galaxy.PlanetCharacter.Sky;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Where a planet's sun, moons, ring and giant are in its sky (docs/planet-sky.md). Pure numbers: the client draws
 * them, the Deep draws the same moons and ring round the planet's ball, and these say where and how big.
 *
 * <p>Directions are in the game's own axes as seen from where you stand: x east, y up, z south. The sun crosses the
 * sky from east to west over your head, as at home, turning round the north-south line.
 */
public final class PlanetHeavens {
    private PlanetHeavens() {}

    /** How far north or south of the map's middle the sky looks as it does from the planet's poles' halfway point. */
    public static final double MOST_LATITUDE = 55;
    /** How much of the sky a giant fills at its biggest: a sixth of what is overhead. */
    public static final double GIANT_SKY_SHARE = 1 / 6.0;

    // ---- the sun ------------------------------------------------------------------------------------------------

    /**
     * How a star's sun looks from its planets.
     *
     * @param colour      the disc's colour
     * @param size        across, 1 being the home sun
     * @param second      the second sun's colour, for a double star
     * @param secondSize  the second sun's size; 0 for none
     * @param trail       how far behind the first the second crosses, in degrees: it rises later and sets later
     * @param fog         what daylight does to the fog's colour: a blue giant's light is hard and cold, a red dwarf's warm
     */
    public record Sun(int colour, double size, int second, double secondSize, double trail, int fog) {
        public boolean twin() {
            return secondSize > 0;
        }
    }

    public static final Sun HOME_SUN = new Sun(0xFFFFFF, 1, 0, 0, 0, 0xFFFFFF);

    /** A red dwarf is a big dull red disc, a blue giant a small hard white-blue one, a double star has a second smaller sun trailing the first. */
    public static Sun sun(Star.Kind kind, boolean secondSun) {
        Sun s = switch (kind) {
            case RED -> new Sun(0xFF5A3A, 1.9, 0, 0, 0, 0xFFD8C8);
            case BLUE -> new Sun(0xC8DCFF, 0.6, 0, 0, 0, 0xDCE8FF);
            case YOUNG -> new Sun(0xFFE6B0, 1.3, 0, 0, 0, 0xFFF0DC);
            case BLACK_HOLE -> new Sun(0xD8C8FF, 0.45, 0, 0, 0, 0xE8E0FF);
            case CENTRE -> new Sun(0xFFD8A0, 1.5, 0, 0, 0, 0xFFEEDC);
            case YELLOW, BINARY -> HOME_SUN;
        };
        return secondSun || kind == Star.Kind.BINARY ? new Sun(s.colour(), s.size(), 0xFFB070, 0.55, 26, s.fog()) : s;
    }

    /**
     * The suns of a double star: its brighter sun as that kind's sun, and the other trailing it in its own colour, a
     * little over half its own size (a red companion is big and dull, a blue one small and hard).
     */
    public static Sun sun(StarPairs.Pair pair) {
        Sun first = sun(pair.primary(), false), second = sun(pair.companion(), false);
        return new Sun(first.colour(), first.size(), second.colour(), second.size() * 0.55, 26, first.fog());
    }

    /** A planet's suns: a double star's pair when it has one, else by its star's kind. */
    public static Sun sun(Star.Kind kind, boolean secondSun, java.util.Optional<StarPairs.Pair> pair) {
        return kind == Star.Kind.BINARY && pair.isPresent() ? sun(pair.get()) : sun(kind, secondSun);
    }

    /** A star's kind and, for a double star, its pair, in one byte for a message; read back by {@link #kindOf} and {@link #pairOf}. */
    public static int packStar(Star.Kind kind, java.util.Optional<StarPairs.Pair> pair) {
        return kind.ordinal() & 15 | pair.map(p -> StarPairs.PAIRS.indexOf(p) + 1).orElse(0) << 4;
    }

    public static Star.Kind kindOf(int packed) {
        Star.Kind[] kinds = Star.Kind.values();
        return kinds[Math.floorMod(packed & 15, kinds.length)];
    }

    public static java.util.Optional<StarPairs.Pair> pairOf(int packed) {
        int i = (packed >> 4 & 15) - 1;
        return i >= 0 && i < StarPairs.PAIRS.size() ? java.util.Optional.of(StarPairs.PAIRS.get(i)) : java.util.Optional.empty();
    }

    // ---- moons --------------------------------------------------------------------------------------------------

    private static final double[] TILTS = {-14, 9, 23};

    private static long mix(long a) {
        a *= 0x9E3779B97F4A7C15L;
        a ^= a >>> 31;
        a *= 0xBF58476D1CE4E5B9L;
        return a ^ a >>> 29;
    }

    /** How far a moon's path leans from the sun's, in degrees: each moon has its own. */
    public static double tilt(int index, Moon m) {
        return TILTS[index % TILTS.length] + Math.floorMod(mix(m.colour() * 31L + m.days()), 7) - 3;
    }

    /** Where a moon is round its planet, 0 to 1: 0 opposite the sun (full), a half beside it (new). */
    public static double orbit(int index, Moon m, double days) {
        double offset = (mix(index * 977L + m.colour() + m.days() * 131L) >>> 11) / (double) (1L << 53);
        double o = days / m.days() + offset;
        return o - Math.floor(o);
    }

    /** How much of a moon is lit as seen from the ground, 0 (new) to 1 (full). */
    public static double lit(double orbit) {
        return (1 + Math.cos(orbit * 2 * Math.PI)) / 2;
    }

    /**
     * How far round the sky a moon is, in turns, given where the sun is ({@code sunTurn}, the game's time of day:
     * 0 overhead). A full moon is opposite the sun.
     */
    public static double moonTurn(double sunTurn, double orbit) {
        double t = sunTurn + 0.5 - orbit;
        return t - Math.floor(t);
    }

    /** The direction of something on the sun's path {@code turn} of the way round, its path leant by {@code tilt} degrees. */
    public static double[] onPath(double turn, double tilt) {
        double a = turn * 2 * Math.PI, t = Math.toRadians(tilt);
        // The sun's path: overhead at 0, west a quarter on. Then the path is leant round the east-west line.
        double x = -Math.sin(a), y = Math.cos(a), z = 0;
        return new double[]{x, y * Math.cos(t) - z * Math.sin(t), y * Math.sin(t) + z * Math.cos(t)};
    }

    // ---- the ring -----------------------------------------------------------------------------------------------

    /** How far from the planet's equator a place on the map is, in degrees: the map's north is north. */
    public static double latitude(double z, double edge) {
        return Math.max(-1, Math.min(1, -z / edge)) * MOST_LATITUDE;
    }

    /** The ring's inner and outer edges, in the planet's radii. */
    public static double[] ringEdges(RingKind kind) {
        return switch (kind) {
            case NONE -> new double[]{0, 0};
            case THIN -> new double[]{1.95, 2.15};
            case BROAD -> new double[]{1.45, 2.45};
        };
    }

    /**
     * The direction from a place at {@code latitude} degrees to the point of the ring {@code radius} planet radii out
     * and {@code t} of the way round it, before the ring's own lean ({@link Ring#tilt}, which turns it round the up
     * line). On the equator the ring is edge-on, a line over your head from east to west; toward the poles it opens
     * into a wide arch over the equator's side of the sky.
     */
    public static double[] ringPoint(double latitude, double radius, double t) {
        double f = Math.toRadians(latitude), a = t * 2 * Math.PI;
        // The planet's middle is one radius below; its axis rises toward the north at the latitude's angle.
        double cx = 0, cy = -1, cz = 0;
        double e2y = Math.cos(f), e2z = Math.sin(f); // in the ring's plane, square to the east-west line
        double px = cx + radius * Math.cos(a), py = cy + radius * Math.sin(a) * e2y, pz = cz + radius * Math.sin(a) * e2z;
        double len = Math.sqrt(px * px + py * py + pz * pz);
        return new double[]{px / len, py / len, pz / len};
    }

    /** Turns a direction round the up line by {@code degrees}. */
    public static double[] turned(double[] d, double degrees) {
        double r = Math.toRadians(degrees), c = Math.cos(r), s = Math.sin(r);
        return new double[]{d[0] * c - d[2] * s, d[1], d[0] * s + d[2] * c};
    }

    // ---- the giant ----------------------------------------------------------------------------------------------

    /** How wide a giant looks, as the angle from its middle to its edge in degrees. Size 1 fills a sixth of what is overhead. */
    public static double giantRadius(Giant g) {
        double most = Math.toDegrees(Math.acos(1 - GIANT_SKY_SHARE)); // a cap of a sixth of the half of the sky
        return most * Math.sqrt(g.size());
    }

    /** Where a giant hangs, never moving: its direction from the planet's seed, a third to a half of the way up. */
    public static double[] giantAt(long seed) {
        long m = mix(seed ^ 0x51ED270B27A1B3C5L);
        double round = (m >>> 40 & 0xFFFF) / 65536.0 * 2 * Math.PI, up = Math.toRadians(28 + (m >>> 20 & 0xFF) / 255.0 * 22);
        return new double[]{Math.cos(up) * Math.sin(round), Math.sin(up), -Math.cos(up) * Math.cos(round)};
    }

    // ---- sending a sky ------------------------------------------------------------------------------------------

    /** A sky as numbers, to send to a client or put on the Deep's ball: what {@link #unpack} reads back. */
    public static int[] pack(Sky sky) {
        List<Integer> out = new ArrayList<>();
        out.add(sky.moons().size());
        for (Moon m : sky.moons()) {
            out.add((int) Math.round(m.size() * 100));
            out.add(m.colour());
            out.add(m.days());
        }
        out.add(sky.ring().kind().ordinal());
        out.add(sky.ring().colour());
        out.add(sky.ring().tilt());
        out.add(sky.secondSun() ? 1 : 0);
        out.add(sky.giant().isPresent() ? 1 : 0);
        if (sky.giant().isPresent()) {
            out.add(sky.giant().get().colour());
            out.add(sky.giant().get().bands());
            out.add((int) Math.round(sky.giant().get().size() * 100));
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** The sky {@link #pack} wrote; an empty sky for anything that doesn't read. */
    public static Sky unpack(int[] a) {
        try {
            int i = 0, n = Math.min(Sky.MOST_MOONS, Math.max(0, a[i++]));
            List<Moon> moons = new ArrayList<>();
            for (int k = 0; k < n; k++) moons.add(new Moon(a[i++] / 100.0, a[i++], Math.max(1, a[i++])));
            RingKind kind = RingKind.values()[Math.floorMod(a[i++], RingKind.values().length)];
            int colour = a[i++], tilt = a[i++];
            Ring ring = kind == RingKind.NONE ? Ring.NONE : new Ring(kind, colour, tilt);
            boolean second = a[i++] != 0;
            Optional<Giant> giant = a[i++] != 0 ? Optional.of(new Giant(a[i++], a[i++], a[i++] / 100.0)) : Optional.empty();
            return new Sky(moons, ring, second, giant);
        } catch (RuntimeException e) {
            return Sky.EMPTY;
        }
    }
}
