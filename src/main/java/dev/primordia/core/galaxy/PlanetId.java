package dev.primordia.core.galaxy;

import java.util.Optional;

/**
 * A generated planet's address: its star, and which of that star's planets it is. The address is the same in every
 * world with the same galaxy, and it names the planet's dimension and folder.
 *
 * @param star  the star's address: lower case letters, digits, {@code _}, {@code -} and {@code .}
 * @param index the planet's place round its star, from 0
 */
public record PlanetId(String star, int index) {
    private static final String NAMESPACE = "primordia:";
    private static final String FOLDER = "galaxy/";

    public PlanetId {
        // Two dots would climb out of the planet's folder.
        if (!star.matches("[a-z0-9_.-]{1,64}") || star.contains("..") || star.equals("."))
            throw new IllegalArgumentException("Not a star address: " + star);
        if (index < 0 || index > 99) throw new IllegalArgumentException("Not a planet's place: " + index);
    }

    /** The path of its dimension in Primordia's namespace: {@code galaxy/<star>/<index>}. */
    public String path() {
        return FOLDER + star + "/" + index;
    }

    /** Its dimension's id, which is also its id as a planet: {@code primordia:galaxy/<star>/<index>}. */
    public String dimension() {
        return NAMESPACE + path();
    }

    /** The planet a dimension id belongs to, or empty for any other dimension. */
    public static Optional<PlanetId> ofDimension(String dimension) {
        String start = NAMESPACE + FOLDER;
        if (!dimension.startsWith(start)) return Optional.empty();
        int slash = dimension.lastIndexOf('/');
        if (slash <= start.length()) return Optional.empty();
        try {
            PlanetId id = new PlanetId(dimension.substring(start.length(), slash), Integer.parseInt(dimension.substring(slash + 1)));
            return id.dimension().equals(dimension) ? Optional.of(id) : Optional.empty(); // "01" is not "1"
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
