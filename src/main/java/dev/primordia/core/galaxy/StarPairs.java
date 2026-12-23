package dev.primordia.core.galaxy;

import java.util.List;
import java.util.Optional;

/**
 * The two suns of a double star (docs/galaxy.md, "Star kinds"). Spore has six kinds of double star
 * ({@code eStarType.h}): every pairing of a blue giant, a yellow star and a red dwarf. Here a {@link Star.Kind#BINARY}
 * star is one of those six, worked out from its address and place, so nothing is saved and every client draws the
 * same pair. The brighter sun is the first. Pure, tested in {@code PlanetSkyTests}.
 */
public final class StarPairs {
    private StarPairs() {}

    /** A double star's suns, the brighter first. */
    public record Pair(Star.Kind primary, Star.Kind companion) {
        /** {@code blue_red} and so on: for names and messages. */
        public String id() {
            return primary.id + "_" + companion.id;
        }

        public static Optional<Pair> byId(String id) {
            return PAIRS.stream().filter(p -> p.id().equals(id)).findFirst();
        }
    }

    /** Spore's six, in order of brightness. */
    public static final List<Pair> PAIRS = List.of(
            new Pair(Star.Kind.BLUE, Star.Kind.BLUE), new Pair(Star.Kind.BLUE, Star.Kind.YELLOW), new Pair(Star.Kind.BLUE, Star.Kind.RED),
            new Pair(Star.Kind.YELLOW, Star.Kind.YELLOW), new Pair(Star.Kind.YELLOW, Star.Kind.RED), new Pair(Star.Kind.RED, Star.Kind.RED));

    /** The pair of a double star at an address and a place on the map; the place makes it differ from world to world. */
    public static Pair of(int address, double x, double y) {
        long m = address * 0x9E3779B97F4A7C15L ^ Double.doubleToLongBits(x) * 0xBF58476D1CE4E5B9L ^ Double.doubleToLongBits(y) * 0x94D049BB133111EBL;
        m ^= m >>> 31;
        m *= 0xD6E8FEB86659FD93L;
        m ^= m >>> 32;
        return PAIRS.get((int) Math.floorMod(m, (long) PAIRS.size()));
    }

    /** A star's two suns, if it is a double star. */
    public static Optional<Pair> of(Star s) {
        return s.kind() == Star.Kind.BINARY ? Optional.of(of(s.address(), s.x(), s.y())) : Optional.empty();
    }

    /** The kind that lights a star's planets most: a double star's brighter sun, any other star itself. */
    public static Star.Kind lightOf(Star s) {
        return of(s).map(Pair::primary).orElse(s.kind());
    }
}
