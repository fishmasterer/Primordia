package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Ecology;
import dev.primordia.core.galaxy.PlanetCharacter.WeatherKind;
import dev.primordia.core.terrain.StampField;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * The small things underfoot on a planet (docs/small-finds.md): which kinds a planet has, and in which chunks one lies.
 * All of it is worked out from the planet's seed, and a small find lies wholly inside its own chunk, so a chunk that is
 * thrown away and made again has the same one. What each does is {@code neoforge.voyage.Underfoot}. Pure.
 */
public final class SmallFinds {
    private SmallFinds() {}

    public enum Kind {
        /** Refills the hazard meter. Grows back. Only where there is a hazard. */
        POD(true),
        /** Shut until a storm is over it. Only where there is weather. */
        BLOOM(false),
        /** Cracked open for what is inside. On every planet. */
        GEODE(false),
        /** What is left of something that lived here. */
        BONES(false),
        /** Points to a find nobody has told you of. */
        MARKER(false),
        /** Eggs, with their herd not far off. Only where herds live. */
        CLUTCH(false),
        /** A lump of metal out of the sky. */
        STAR_STONE(false),
        /** What a traveller dropped. */
        PACK(false),
        /** Throws whoever steps on it into the air, every time. */
        PUFF(true),
        /** Rings, and what lies near rings back: a pulse of the lens for nothing. Grows still again. */
        CHIME(true),
        /** Seeds from somewhere else. */
        HUSK(false),
        /** A line somebody cut in stone. */
        TILE(false),
        /** Turned earth with something under it. */
        MOUND(false);

        /** Whether it can be used again, so it is never used up for a player. */
        public final boolean lasts;

        Kind(boolean lasts) {
            this.lasts = lasts;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** How many kinds a planet has. */
    public static final int KINDS = 6;
    /** The share of chunks with one: about one every three chunks, and twice as many where nothing lives. */
    public static final double SHARE = 0.32, DEAD_SHARE = 0.62;
    /** The share of a dead world's small finds that are puffcaps, its way of getting about. */
    public static final double LEAPS = 0.2;
    /** The share of a planet's small finds that are pods, where there are any. */
    public static final double PODS = 0.3;
    /** Spots tried in a chunk before it goes without. */
    public static final int TRIES = 8;

    /**
     * What a planet has underfoot.
     *
     * @param kinds {@link Kind#POD} first where there is a hazard
     * @param share the chance that a chunk has one
     */
    public record Deck(long seed, List<Kind> kinds, double share) {
        public Deck {
            kinds = List.copyOf(kinds);
        }

        /** Whether nothing lives there. */
        public boolean dead() {
            return share >= DEAD_SHARE;
        }
    }

    public static Deck of(PlanetRecipe planet) {
        PlanetCharacter c = planet.character();
        boolean alive = !planet.life().isNone();
        return deal(planet.seed(), !planet.hazards().isEmpty(), alive, alive && c.ecology() != Ecology.GARDEN && c.ecology() != Ecology.SEA,
                c.weather().kind() != WeatherKind.CLEAR);
    }

    /**
     * @param alive   whether anything lives there
     * @param herds   whether herds do
     * @param weather whether storms cross it
     */
    public static Deck deal(long seed, boolean hazard, boolean alive, boolean herds, boolean weather) {
        List<Kind> out = new ArrayList<>(), rest = new ArrayList<>();
        if (hazard) out.add(Kind.POD);
        out.add(Kind.GEODE);
        if (weather) out.add(Kind.BLOOM);
        if (!alive) { // a digger's world, crossed in leaps
            out.add(Kind.PUFF);
            out.add(Kind.STAR_STONE);
        }
        for (Kind k : Kind.values()) if (!out.contains(k) && k != Kind.POD && k != Kind.BLOOM && (k != Kind.CLUTCH || herds)) rest.add(k);
        SplittableRandom r = new SplittableRandom(seed ^ 0x510E527FADE682D1L);
        while (out.size() < KINDS) out.add(rest.remove(r.nextInt(rest.size())));
        return new Deck(seed, out, alive ? SHARE : DEAD_SHARE);
    }

    private static long roll(Deck deck, int chunkX, int chunkZ) {
        return StampField.mix(deck.seed() ^ 0x1F83D9ABFB41BD6BL ^ StampField.mix(chunkX * 0x9E3779B97F4A7C15L) ^ StampField.mix(chunkZ * 0xC2B2AE3D27D4EB4FL + 7));
    }

    /** The kind a chunk was dealt, if any. Whether there is ground for it there is the world's to say. */
    public static Optional<Kind> in(Deck deck, int chunkX, int chunkZ) {
        SplittableRandom r = new SplittableRandom(roll(deck, chunkX, chunkZ));
        if (r.nextDouble() >= deck.share()) return Optional.empty();
        List<Kind> kinds = deck.kinds();
        boolean pods = kinds.contains(Kind.POD);
        if (pods && r.nextDouble() < PODS) return Optional.of(Kind.POD);
        if (deck.dead() && r.nextDouble() < LEAPS) return Optional.of(Kind.PUFF);
        int from = pods ? 1 : 0;
        return Optional.of(kinds.get(from + r.nextInt(kinds.size() - from)));
    }

    /** The spots in a chunk to try, in order, as x and z from 0 to 15. */
    public static int[][] spots(Deck deck, int chunkX, int chunkZ) {
        SplittableRandom r = new SplittableRandom(roll(deck, chunkX, chunkZ) ^ 0x3C6EF372FE94F82BL);
        int[][] out = new int[TRIES][];
        for (int i = 0; i < TRIES; i++) out[i] = new int[]{1 + r.nextInt(14), 1 + r.nextInt(14)};
        return out;
    }

    /** Whether a spot is kept clear: a landing pad, a find, the lair or somebody's home. */
    public static boolean keptClear(PlanetRecipe planet, int x, int z) {
        for (var pad : planet.script().pads()) if (Math.hypot(pad.x() - x, pad.z() - z) <= pad.radius() + 4) return true;
        for (Site s : planet.sites()) if (s.covers(x, z, 3)) return true;
        if (planet.life().apex() && Math.hypot(planet.life().lairX() - x, planet.life().lairZ() - z) <= 20) return true;
        if (planet.character().people().isPresent())
            for (var p : planet.character().people().get().places()) if (Math.hypot(p.x() - x, p.z() - z) <= p.size() + 6) return true;
        return false;
    }

    // ---- what they pay --------------------------------------------------------------------------------------------

    /** The first of a kind on a planet, kept with a player's firsts: {@code FIRST} followed by its id. */
    public static final String FIRST = "small:";
    /** Every kind of a planet's. */
    public static final String ALL = "all_small";
    /** What a first of a kind pays, what every kind pays, and what each one after pays while it still does. */
    public static final int FIRST_DNA = 10, ALL_DNA = 40, EACH_DNA = 2;
    /** How many on one planet pay {@link #EACH_DNA}: enough for a walk, not enough to farm. */
    public static final int PAID = 20;

    /** How many of a planet's kinds are in a player's firsts. */
    public static int known(Deck deck, Set<String> firsts) {
        int n = 0;
        for (Kind k : deck.kinds()) if (firsts.contains(FIRST + k.id())) n++;
        return n;
    }

    /** @param taken how many the player had taken on the planet before this one */
    public static int dna(int taken) {
        return taken < PAID ? EACH_DNA : 0;
    }

    /** How much of the hazard meter a pod gives back. */
    public static final double POD_FILL = 0.4;
    /** Seconds until a pod has grown back, and a chime is still again. */
    public static final int POD_SECONDS = 480, CHIME_SECONDS = 180;
}
