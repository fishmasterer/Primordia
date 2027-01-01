package dev.primordia.core.galaxy;

import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.wild.spawn.Niche;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/** Whether anything lives on a generated planet, and what. Rolled once from the planet's seed and kept in its recipe. */
public final class PlanetLives {
    private PlanetLives() {}

    /** This share of planets is dead. */
    public static final double DEAD = 0.4;
    /** This share of the planets with life has an apex. */
    public static final double APEX = 0.25;
    public static final int FEWEST = 2, MOST = 4;
    /** How far from the middle of the planet an apex lives: a walk from the landing, well inside the edge. */
    static final int LAIR_NEAR = 160, LAIR_FAR = 320;

    /**
     * @param climate how warm the planet is
     * @param hazards its hazards; the family is one whose parts cover the first of them, if any does
     * @param sea     whether it has a sea of water
     */
    public static PlanetRecipe.Life roll(long seed, Climate climate, List<String> hazards, boolean sea) {
        SplittableRandom r = new SplittableRandom(seed ^ 0x3C6EF372FE94F82BL);
        if (r.nextDouble() < DEAD) return PlanetRecipe.Life.NONE;
        // alive(seed) reads the same first draw: keep the two together.
        List<PlanetFamily> fit = families(climate, hazards, sea);
        PlanetFamily family = fit.get(r.nextInt(fit.size()));
        int species = FEWEST + r.nextInt(MOST - FEWEST + 1);
        boolean apex = r.nextDouble() < APEX;
        double turn = r.nextDouble() * 2 * Math.PI, far = LAIR_NEAR + r.nextDouble() * (LAIR_FAR - LAIR_NEAR);
        return new PlanetRecipe.Life(family.id, species, apex, (int) Math.round(StrictMath.cos(turn) * far), (int) Math.round(StrictMath.sin(turn) * far));
    }

    /** Whether a planet of this seed has life, known from the seed alone, so the galaxy can count living planets without rolling any. */
    public static boolean alive(long seed) {
        return new SplittableRandom(seed ^ 0x3C6EF372FE94F82BL).nextDouble() >= DEAD;
    }

    /** This share of moons has air and life; the rest are bare, as most of Spore's are. */
    public static final double LIVING_MOONS = 0.2;

    /** Whether a gas giant's moon is one of the few with air and life. One that isn't has neither, whatever {@link #alive} says of its seed. */
    public static boolean moonLives(long seed) {
        return alive(seed) && new SplittableRandom(seed ^ 0x1F83D9ABFB41BD6BL).nextDouble() < LIVING_MOONS / (1 - DEAD);
    }

    public static List<PlanetFamily> families(Climate climate, List<String> hazards, boolean sea) {
        for (String id : hazards) {
            Hazard h = Hazard.byId(id).orElse(null);
            for (PlanetFamily f : PlanetFamily.values()) if (h != null && f.covers == h) return List.of(f);
        }
        List<PlanetFamily> out = new ArrayList<>(switch (climate) {
            case MOLTEN -> List.of(PlanetFamily.SCORIA);
            case HOT -> List.of(PlanetFamily.SCORIA, PlanetFamily.AERIAL);
            case MILD -> List.of(PlanetFamily.MYCEL, PlanetFamily.AERIAL);
            case COLD -> List.of(PlanetFamily.MAMMOTH);
        });
        if (sea && climate != Climate.MOLTEN) out.add(PlanetFamily.ABYSSAL);
        return out;
    }

    /**
     * The niches a planet's species fill, out of its habitat's: as many as its recipe says, always with a common one,
     * on whatever ground the planet has (a habitat file names its story planet's blocks). A niche the planet can't
     * offer a place for is left out: one that needs a cliff to perch on, or water where there is no sea.
     */
    public static List<Niche> niches(List<Niche> habitat, PlanetRecipe recipe) {
        List<Niche> fit = new ArrayList<>();
        for (Niche n : habitat) {
            boolean water = n.context() == Niche.Context.WATER || n.context() == Niche.Context.SURFACE;
            if (n.newcomer() || n.context() == Niche.Context.AIR || n.context() == Niche.Context.CAVE || water && !recipe.sea()) continue;
            fit.add(n.withGround(List.of()));
        }
        SplittableRandom r = new SplittableRandom(recipe.seed() ^ 0x510E527FADE682D1L);
        while (fit.size() > recipe.life().species()) {
            int out = r.nextInt(fit.size());
            boolean common = fit.get(out).bucket() == Niche.Bucket.COMMON;
            if (common && fit.stream().filter(n -> n.bucket() == Niche.Bucket.COMMON).count() == 1) continue;
            fit.remove(out);
        }
        return fit;
    }
}
