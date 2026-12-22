package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.PlanetSky;

import java.util.Optional;

/**
 * The colours a team gave a Living planet of its own: a hue for the sky and one for the water, and how strongly both
 * show over the planet's own colours. Pure; the client works the colours out from this for each kind of air.
 *
 * @param sky      0 to 359, round the colour wheel
 * @param water    the same
 * @param strength 0, the planet's own colours, to 100
 */
public record PlanetTint(int sky, int water, int strength) {
    public static final PlanetTint NONE = new PlanetTint(210, 220, 0);
    /** Even at full strength some of the planet's own colour is left, so that parts of it still differ. */
    private static final double MOST = 0.85;

    public PlanetTint {
        sky = Math.floorMod(sky, 360);
        water = Math.floorMod(water, 360);
        strength = Math.max(0, Math.min(100, strength));
    }

    public boolean none() {
        return strength == 0;
    }

    /** These colours over some air's own. */
    public PlanetSky over(PlanetSky own) {
        if (none()) return own;
        double k = strength / 100.0 * MOST;
        return new PlanetSky(PlanetSky.mix(own.sky(), hue(sky, 0.5, 1), k), PlanetSky.mix(own.fog(), hue(sky, 0.22, 0.95), k),
                PlanetSky.mix(own.water(), hue(water, 0.7, 0.9), k), PlanetSky.mix(own.waterFog(), hue(water, 0.8, 0.25), k));
    }

    /** A colour of the wheel, for the screen to show beside a slider. */
    public static int swatch(int hue) {
        return hue(Math.floorMod(hue, 360), 0.6, 0.95);
    }

    private static int hue(int h, double s, double v) {
        double c = v * s, x = c * (1 - Math.abs(h / 60.0 % 2 - 1)), m = v - c;
        double[] rgb = switch (h / 60) {
            case 0 -> new double[]{c, x, 0};
            case 1 -> new double[]{x, c, 0};
            case 2 -> new double[]{0, c, x};
            case 3 -> new double[]{0, x, c};
            case 4 -> new double[]{x, 0, c};
            default -> new double[]{c, 0, x};
        };
        int out = 0;
        for (double part : rgb) out = out << 8 | (int) Math.round((part + m) * 255);
        return out;
    }

    /** As the screen sends it. */
    public String encode() {
        return sky + "," + water + "," + strength;
    }

    public static Optional<PlanetTint> decode(String s) {
        String[] parts = s.split(",", -1);
        if (parts.length != 3) return Optional.empty();
        try {
            return Optional.of(new PlanetTint(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Why a team may not choose a planet's colours. */
    public enum Refusal { NOT_LIVING, SHARED, TODAY }

    /**
     * @param others whether another team has a colony there
     * @param today  whether the colours were already changed today: once a day, so that one hand can't undo another's for ever
     */
    public static Optional<Refusal> refusal(TerraRules.Stage stage, boolean others, boolean today) {
        return stage != TerraRules.Stage.LIVING ? Optional.of(Refusal.NOT_LIVING) : others ? Optional.of(Refusal.SHARED) : today ? Optional.of(Refusal.TODAY) : Optional.empty();
    }
}
