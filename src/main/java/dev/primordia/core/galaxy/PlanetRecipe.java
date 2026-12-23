package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.PlanetDepth;
import dev.primordia.core.terrain.TerrainScript;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Planet;

import java.util.List;

/**
 * Everything a generated planet is made from (docs/runtime-planets.md). The same recipe always makes the same planet,
 * block for block, so a world only has to keep the recipe and the chunks people have changed.
 *
 * @param id        where it is
 * @param name      shown when you arrive
 * @param seed      seeds its ground; the world's own seed plays no part once a planet is rolled
 * @param archetype the kind of world ("cratered_moon"): names the biome and dimension type it borrows
 * @param gravity   1 is the overworld's
 * @param hazards   hazard ids ({@link Hazard})
 * @param seaLevel  the height its fluid stands to
 * @param fluid     the fluid's block id; {@code minecraft:air} for a dry world
 * @param palette   the blocks of its plain ground
 * @param skyColor  0xRRGGBB
 * @param fogColor  0xRRGGBB
 * @param ground    how its plain ground lies, before stamps
 * @param script    its stamps and landing pads; the first pad is where ships arrive
 * @param life      what lives there
 * @param kind      what kind of world it is, for a pilot reading it from orbit ("Mesa badlands"); may be empty
 * @param sites     what was left there to be found ({@link PlanetSites}); none on a planet from before there were any
 * @param dealt     its character ({@link PlanetCharacters}); empty on a planet saved before planets had one, which
 *                  {@link #character()} reads as {@link PlanetCharacter#none}
 * @param deep      its caves, and its land that hangs over land ({@link PlanetDepth}); empty on a planet saved before planets had their own, whose ground
 *                  must stay as it was
 */
public record PlanetRecipe(PlanetId id, String name, long seed, String archetype, double gravity, List<String> hazards,
                           int seaLevel, String fluid, Palette palette, int skyColor, int fogColor, Ground ground, TerrainScript script, Life life, String kind,
                           List<Site> sites, java.util.Optional<PlanetCharacter> dealt, java.util.Optional<PlanetDepth> deep) {
    /** Half the width of the charted area. A story planet's is 1,500. */
    public static final int EDGE = 1000;

    public PlanetRecipe {
        hazards = List.copyOf(hazards);
        sites = List.copyOf(sites);
        java.util.Objects.requireNonNull(dealt);
        java.util.Objects.requireNonNull(deep);
        if (gravity <= 0 || gravity > 3) throw new IllegalArgumentException(name + ": gravity " + gravity);
        for (String h : hazards) if (Hazard.byId(h).isEmpty()) throw new IllegalArgumentException(name + ": no hazard called " + h);
        if (script.pads().isEmpty()) throw new IllegalArgumentException(name + ": a planet needs a pad to land on");
    }

    /** A planet nothing is known to live on. */
    public PlanetRecipe(PlanetId id, String name, long seed, String archetype, double gravity, List<String> hazards,
                        int seaLevel, String fluid, Palette palette, int skyColor, int fogColor, Ground ground, TerrainScript script) {
        this(id, name, seed, archetype, gravity, hazards, seaLevel, fluid, palette, skyColor, fogColor, ground, script, Life.NONE, "", List.of());
    }

    /** A planet with no character dealt yet. */
    public PlanetRecipe(PlanetId id, String name, long seed, String archetype, double gravity, List<String> hazards,
                        int seaLevel, String fluid, Palette palette, int skyColor, int fogColor, Ground ground, TerrainScript script, Life life, String kind,
                        List<Site> sites) {
        this(id, name, seed, archetype, gravity, hazards, seaLevel, fluid, palette, skyColor, fogColor, ground, script, life, kind, sites, java.util.Optional.empty(), java.util.Optional.empty());
    }

    /** The same ground with this life on it, and made of the biome that goes with it. */
    public PlanetRecipe withLife(Life l) {
        String biome = PlanetFamily.byId(l.family()).map(PlanetFamily::archetype).orElse(PlanetFamily.BARREN);
        return new PlanetRecipe(id, name, seed, biome, gravity, hazards, seaLevel, fluid, palette, skyColor, fogColor, ground, script, l, kind, sites, dealt, deep);
    }

    public PlanetRecipe named(String n) {
        return new PlanetRecipe(id, n, seed, archetype, gravity, hazards, seaLevel, fluid, palette, skyColor, fogColor, ground, script, life, kind, sites, dealt, deep);
    }

    public PlanetRecipe ofKind(String k) {
        return new PlanetRecipe(id, name, seed, archetype, gravity, hazards, seaLevel, fluid, palette, skyColor, fogColor, ground, script, life, k, sites, dealt, deep);
    }

    public PlanetRecipe withSites(List<Site> found) {
        return new PlanetRecipe(id, name, seed, archetype, gravity, hazards, seaLevel, fluid, palette, skyColor, fogColor, ground, script, life, kind, found, dealt, deep);
    }

    /** The same planet with this character. */
    public PlanetRecipe withCharacter(PlanetCharacter c) {
        return new PlanetRecipe(id, name, seed, archetype, gravity, hazards, seaLevel, fluid, palette, skyColor, fogColor, ground, script, life, kind, sites, java.util.Optional.of(c), deep);
    }

    /** The same planet with these hazards: only while it is being rolled, never once someone has landed. */
    public PlanetRecipe withHazards(List<String> h) {
        return new PlanetRecipe(id, name, seed, archetype, gravity, h, seaLevel, fluid, palette, skyColor, fogColor, ground, script, life, kind, sites, dealt, deep);
    }

    /** The same planet with this under it: only while it is being rolled, never once someone has landed. */
    public PlanetRecipe withDepth(PlanetDepth d) {
        return new PlanetRecipe(id, name, seed, archetype, gravity, hazards, seaLevel, fluid, palette, skyColor, fogColor, ground, script, life, kind, sites, dealt, java.util.Optional.of(d));
    }

    /** The same planet dressed another way: only while it is being rolled, never once someone has landed. */
    PlanetRecipe withScript(TerrainScript s) {
        return new PlanetRecipe(id, name, seed, archetype, gravity, hazards, seaLevel, fluid, palette, skyColor, fogColor, ground, s, life, kind, sites, dealt, deep);
    }

    /** What it is like beyond its ground; {@link PlanetCharacter#none} on a planet saved before planets had one. */
    public PlanetCharacter character() {
        return dealt.orElseGet(() -> PlanetCharacter.none(life));
    }

    /** Its caves; {@link PlanetDepth#PLAIN} on a planet saved before planets had their own. */
    public PlanetDepth depth() {
        return deep.orElse(PlanetDepth.PLAIN);
    }

    /** Whether it has a sea of water. */
    public boolean sea() {
        return fluid.equals("minecraft:water");
    }

    /**
     * About how much of it lies under water or ice, 0 to 1, from how its sea stands to its usual ground. A crater or a
     * ridge isn't counted: this only says where its climate's water begins.
     */
    public double seaShare() {
        if (!sea() && !fluid.equals("minecraft:ice")) return 0;
        return Math.max(0, Math.min(1, 0.5 + (seaLevel - ground.height()) / (2 * Math.max(1, ground.swell() + ground.hills()))));
    }

    /** Whether there is no air to breathe, carry a sound or colour the sky. */
    public boolean airless() {
        return hazards.contains(Hazard.NO_AIR.id);
    }

    /**
     * What lives on a planet ({@link PlanetLives}).
     *
     * @param family  its part family's id ({@link PlanetFamily}); empty where nothing lives
     * @param species how many species there are
     * @param apex    whether an apex rules them, at {@code lairX}, {@code lairZ}
     * @param homes   where they live: the regions of its ground, 0 being its own, that have creatures of their own
     *                ({@link dev.primordia.core.wild.PlanetNatives}). Empty on a planet from before creatures had home
     *                regions, whose few live all over it
     */
    public record Life(String family, int species, boolean apex, int lairX, int lairZ, List<Integer> homes) {
        public Life {
            homes = List.copyOf(homes);
        }

        public Life(String family, int species, boolean apex, int lairX, int lairZ) {
            this(family, species, apex, lairX, lairZ, List.of());
        }

        /** The same family and apex, with creatures at home in these regions. */
        public Life at(List<Integer> homes) {
            return new Life(family, dev.primordia.core.wild.PlanetNatives.of(0, 1, homes).size(), apex, lairX, lairZ, homes);
        }

        /** The same life with this many species, once its grade and ecology are dealt. */
        public Life with(int count) {
            return new Life(family, count, apex, lairX, lairZ, homes);
        }

        public static final Life NONE = new Life("", 0, false, 0, 0);

        public boolean isNone() {
            return family.isEmpty();
        }
    }

    /**
     * The blocks of the plain ground.
     *
     * @param rock    what it is made of all the way down
     * @param surface the top block
     * @param under   the few blocks below the top
     */
    public record Palette(String rock, String surface, String under) {}

    /**
     * The plain ground: a middle height, broad swells and small hills. All in blocks.
     *
     * @param height the middle height, as a y level
     * @param swell  how far the broad swells rise and fall from it
     * @param hills  how far the small hills do
     * @param rough  how rough the surface is in 3D, 0 for smooth; 0.25 is Hush's
     */
    public record Ground(double height, double swell, double hills, double rough) {}

    /** The planet as the rest of the Space stage sees it: gravity, hazards, landing zones edge and life. */
    public Planet planet() {
        List<List<Integer>> zones = script.pads().stream().map(p -> List.of(p.x(), p.z())).toList();
        return new Planet(name, 1, 0, id.dimension(), true, gravity, hazards, zones, EDGE,
                life.isNone() ? "A quiet world. No animals live here." : "A wild world with life of its own.",
                PlanetFamily.byId(life.family()).map(f -> f.life(life.apex())).orElse(Planet.Life.NONE));
    }
}
