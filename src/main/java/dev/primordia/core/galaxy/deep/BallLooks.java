package dev.primordia.core.galaxy.deep;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetPlants;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetSky;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Land;
import dev.primordia.core.terrain.Region;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;

/** What a made planet looks like from space, from the recipe its ground is made by: what you see is what you land on. Pure. */
public final class BallLooks {
    private BallLooks() {}

    /** @param colour a block's colour from afar, by its id */
    public static BallLook of(PlanetRecipe r, ToIntFunction<String> colour) {
        boolean airless = r.airless();
        Optional<List<PlanetPlants>> plants = PlanetPlants.all(r);
        Set<Integer> grounds = new LinkedHashSet<>();
        Dressing own = r.script().dressing();
        grounds.add(ground(own == null || own.top().isEmpty() ? r.palette().surface() : own.top(), colour, plants, 0));
        List<Region> regions = r.script().regions();
        for (int i = 0; i < regions.size(); i++) {
            Dressing d = regions.get(i).dressing();
            if (d != null && !d.top().isEmpty()) grounds.add(ground(d.top(), colour, plants, i + 1));
        }
        if (own != null) for (Dressing.Patch p : own.patches()) grounds.add(ground(p.block(), colour, plants, 0));
        if (grounds.size() == 1) grounds.add(Grain.scale(grounds.iterator().next(), 0.82));

        boolean lava = r.fluid().equals("minecraft:lava"), dry = dry(r);
        int sea = lava ? 0xFF7A22 : r.sea() ? Grain.scale(PlanetSky.of(r).water(), 0.72) : dry ? 0 : colour.applyAsInt(r.fluid());
        PlanetCharacter.Weather w = r.character().weather();
        // Thin enough that the land shows between, or every planet with weather would look the same.
        double cloud = airless ? 0 : switch (w.kind()) {
            case CLEAR -> 0.06;
            case RAIN, SNOW, THUNDER -> 0.1 + 0.2 * w.share();
            case FOG -> 0.16 + 0.22 * w.share();
            case DUST, ASH -> 0.08 + 0.2 * w.share();
        };
        int clouds = switch (w.kind()) {
            case DUST -> Grain.mix(r.fogColor(), 0xE8D8B8, 0.5);
            case ASH -> Grain.mix(r.fogColor(), 0x5A5450, 0.6);
            case THUNDER -> 0xC2CAD6;
            default -> 0xF4F8FC;
        };
        double ice = airless || lava ? 0 : w.kind() == PlanetCharacter.WeatherKind.SNOW ? 0.42 : r.sea() ? 0.14 : 0;
        return new BallLook(List.copyOf(grounds.stream().limit(BallLook.MOST).toList()), sea, dry ? 0 : share(r), lava, cloud, clouds, ice, airless, airless ? -1 : bright(r.skyColor()));
    }

    static boolean dry(PlanetRecipe r) {
        return r.fluid().isEmpty() || r.fluid().equals("minecraft:air");
    }

    /** A made planet's real ground for its ball, in the same colours. Slow: make it away from the game's own thread. */
    public static Optional<BallMap> map(PlanetRecipe r, ToIntFunction<String> colour) {
        Optional<List<PlanetPlants>> plants = PlanetPlants.all(r);
        return BallMap.of(r, (region, block) -> ground(block, colour, plants, region));
    }

    /** The share of a planet under its sea: how high the sea stands between the land's hollows and its swells. */
    private static double share(PlanetRecipe r) {
        Land l = r.script().land();
        if (l == null) return r.seaShare() > 0 ? r.seaShare() : 0.3;
        double low = l.low() - l.hills() / 2, high = l.high() + l.hills() / 2 + l.peaks() * l.range();
        return Math.max(0.04, Math.min(0.92, (r.seaLevel() - low) / Math.max(1, high - low)));
    }

    /** Grass is grey until its planet colours it, and comes out about half as bright as that colour. */
    private static int ground(String block, ToIntFunction<String> colour, Optional<List<PlanetPlants>> plants, int region) {
        if (block.equals("minecraft:grass_block") && plants.isPresent())
            return Grain.scale(plants.get().get(Math.min(region, plants.get().size() - 1)).grass(), 0.68);
        return colour.applyAsInt(block) & 0xFFFFFF;
    }

    /** Air catches the light, so even a dark sky's shows from outside. */
    private static int bright(int sky) {
        int most = Math.max(sky >> 16 & 255, Math.max(sky >> 8 & 255, sky & 255));
        return most == 0 ? 0x506080 : Grain.scale(sky, Math.max(1, 210.0 / most));
    }
}
