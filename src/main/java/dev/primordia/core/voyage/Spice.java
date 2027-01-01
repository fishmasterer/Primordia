package dev.primordia.core.voyage;

import java.util.Optional;

/**
 * The spices of the star trade (voyage.md, "Empires and spice"): one grows on each planet, and the
 * further out and the harder the world, the more it is worth. Names are placeholders in the lang file.
 */
public enum Spice {
    MOONSALT("moonsalt", "hush", 1, 200, 0xC9D2E0),
    BRINEPEARL("brinepearl", "selke", 1, 200, 0x4FA8D8),
    EMBERPEPPER("emberpepper", "scald", 2, 300, 0xE8643A),
    FROSTCLOVE("frostclove", "brumal", 2, 300, 0xA8DCF0),
    GLOWMACE("glowmace", "verdance", 3, 400, 0x8FE04A),
    SKYANISE("skyanise", "loft", 3, 400, 0xF0E6B0),
    /** The rare one: a dead world grows it only once you have made its land Living. */
    DUSTROOT("dustroot", "fallow", 3, 700, 0xB08A5A);

    public final String id;
    /** The planet it grows on, without a namespace. */
    public final String planet;
    /** That planet's ring. */
    public final int ring;
    /** Money a lot ({@link SpiceRules#LOT} items) is worth before a post's own view of it. */
    public final int base;
    public final int colour;

    Spice(String id, String planet, int ring, int base, int colour) {
        this.id = id;
        this.planet = planet;
        this.ring = ring;
        this.base = base;
        this.colour = colour;
    }

    public static Optional<Spice> byId(String id) {
        for (Spice s : values()) if (s.id.equals(id)) return Optional.of(s);
        return Optional.empty();
    }

    /** A planet id with or without its namespace. */
    public static String bare(String planetId) {
        return planetId.contains(":") ? planetId.substring(planetId.indexOf(':') + 1) : planetId;
    }

    /** What its world is like: how hot (-1 to 1), and how wet, how much air and how much life (0 to 1). */
    private double[] world() {
        return switch (this) {
            case MOONSALT -> new double[]{-1, 0, 0, 0};
            case BRINEPEARL -> new double[]{0, 1, 1, 1};
            case EMBERPEPPER -> new double[]{1, 0, 1, 0.3};
            case FROSTCLOVE -> new double[]{-1, 0.5, 1, 0.3};
            case GLOWMACE -> new double[]{0.3, 0.7, 1, 1};
            case SKYANISE -> new double[]{0, 0.5, 0.5, 0.5};
            case DUSTROOT -> new double[]{0, 0, 0.5, 0};
        };
    }

    /** How unlike its world is to another spice's: 0 for the same, up to about 4. */
    public double unlike(Spice o) {
        double[] a = world(), b = o.world();
        double d = 0;
        for (int i = 0; i < a.length; i++) d += Math.abs(a[i] - b[i]);
        return d;
    }

    /** The spice a planet grows, if it grows one. */
    public static Optional<Spice> ofPlanet(String planetId) {
        String key = bare(planetId);
        for (Spice s : values()) if (s.planet.equals(key)) return Optional.of(s);
        return Optional.empty();
    }

}
