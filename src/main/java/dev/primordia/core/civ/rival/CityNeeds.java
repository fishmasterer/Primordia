package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.rival.CityMissions.Ask;
import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.people.People;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sense.Sense;
import dev.primordia.core.sense.Senses;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * What a city asks for because its own people's body can't do it: a thing from where they can't go, one of theirs who is lost, and a hunter that
 * is after them. Worked out from the species' body and the city's home, never saved. Which of them is asked is {@link CityMissions#offer}'s. Each
 * can be done by any body, and is quicker for one that has what this people lacks. See {@code docs/city-missions.md}.
 */
public final class CityNeeds {
    private CityNeeds() {}

    /** Ground a people can't take. */
    public enum Reach {
        /** Dry land well above the sea: for a people of the sea. */
        HIGH("minecraft:honeycomb", "minecraft:apple", "minecraft:pumpkin"),
        /** Under the open sky, by day: for a people of the caves. */
        SKY("minecraft:sunflower", "minecraft:melon_slice", "minecraft:poppy"),
        /** Under water: for a people of the land who neither swim nor breathe there. */
        DEEP("minecraft:kelp", "minecraft:sea_pickle", "minecraft:prismarine_shard"),
        /** Deep in a dark cave: for a people of the land without night eyes. */
        DARK("minecraft:glow_berries", "minecraft:glow_lichen", "minecraft:amethyst_shard");

        /** What may be wanted from there. */
        public final List<String> things;

        Reach(String... things) {
            this.things = List.of(things);
        }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public static Optional<Reach> byId(String id) {
            return Arrays.stream(values()).filter(r -> r.id().equals(id)).findFirst();
        }
    }

    /** What the gaps of a people are worked out from. */
    public record Folk(Dwelling home, WayOfLife way, Diet diet, Set<String> abilities, Set<Sense> senses) {
        public Folk {
            abilities = Set.copyOf(abilities);
            senses = Set.copyOf(senses);
        }

        public static Folk of(Genome g, PartLookup parts, Dwelling home) {
            return new Folk(home, People.of(g, parts, home).way(), Diet.of(g, parts), StatCalculator.profile(g, parts).abilities(), Senses.of(g, parts).has());
        }

        boolean has(String ability) { return abilities.contains(ability); }

        /** At home on the land or above it. */
        boolean ashore() { return home != Dwelling.WATER && home != Dwelling.UNDERGROUND; }
    }

    // ---- who asks for what ------------------------------------------------------------------------------------------

    /** The ground this people can't take; empty if they go anywhere. */
    public static List<Reach> reaches(Folk f) {
        if (f.home == Dwelling.WATER) return List.of(Reach.HIGH);
        if (f.home == Dwelling.UNDERGROUND) return List.of(Reach.SKY);
        List<Reach> out = new ArrayList<>();
        if (!f.has(Abilities.SWIM) && !f.has(Abilities.GILLS)) out.add(Reach.DEEP);
        if (!f.has(Abilities.NIGHT_EYES)) out.add(Reach.DARK);
        return out;
    }

    /** Whether they can't find one of their own: no nose, or a home whose door they seldom go out by. */
    public static boolean loses(Folk f) {
        return !f.ashore() || !f.senses.contains(Sense.NOSE);
    }

    /** Whether hunters go for them. */
    public static boolean hunted(Folk f) {
        return f.diet != Diet.CARNIVORE && switch (f.way) {
            case HERD, SCHOOL, SCAVENGER, BURROWER -> true;
            default -> false;
        };
    }

    /** Everything this people could ask for now. {@code hostile} is whether the world lets hunters come. */
    public static List<Ask> asks(Folk f, boolean hostile) {
        List<Ask> out = new ArrayList<>();
        for (Reach r : reaches(f)) for (String thing : r.things) out.add(new Ask(Kind.FETCH, r.id() + "|" + thing));
        if (loses(f)) out.add(new Ask(Kind.FIND, ""));
        if (hostile && hunted(f)) out.add(new Ask(Kind.DRIVE, ""));
        return out;
    }

    /** Where what a {@link Kind#FETCH} asks for is. */
    public static Reach reach(String target) {
        return Reach.byId(target.split("\\|", 2)[0]).orElse(Reach.SKY);
    }

    /** What is asked for: the item of a delivery, or of a {@link Kind#FETCH}. */
    public static String item(String target) {
        return target.substring(target.indexOf('|') + 1);
    }

    // ---- who it suits -----------------------------------------------------------------------------------------------

    /** Something of a body that makes an ask quicker. */
    public enum Suit {
        LEGS, SWIM, GILLS, NIGHT_EYES, ECHO, GLOW, NOSE, EARS, HEAT, STRONG, CHARM, INTIMIDATE,
        /** These three only count for what villagers ask ({@link dev.primordia.core.people.VillagerNeeds}). */
        DIG, SPRINT, WINGS;

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public boolean of(Build b) {
            return switch (this) {
                case LEGS -> b.legs;
                case SWIM -> b.has(Abilities.SWIM);
                case GILLS -> b.has(Abilities.GILLS);
                case NIGHT_EYES -> b.has(Abilities.NIGHT_EYES);
                case ECHO -> b.has(Abilities.ECHO);
                case GLOW -> b.has(Abilities.GLOW);
                case NOSE -> b.senses.contains(Sense.NOSE);
                case EARS -> b.senses.contains(Sense.EARS);
                case HEAT -> b.senses.contains(Sense.HEAT);
                case STRONG -> b.strong;
                case CHARM -> b.charms;
                case INTIMIDATE -> b.has(Abilities.INTIMIDATE);
                case DIG -> b.has(Abilities.DIG);
                case SPRINT -> b.has(Abilities.SPRINT);
                case WINGS -> b.has(Abilities.GLIDE);
            };
        }
    }

    /** What of a body the suits go by. {@code strong} as a heavy door of a ruin takes it, {@code charms} with a display of any kind. */
    public record Build(Set<String> abilities, Set<Sense> senses, boolean legs, boolean strong, boolean charms) {
        public Build {
            abilities = Set.copyOf(abilities);
            senses = Set.copyOf(senses);
        }

        boolean has(String ability) { return abilities.contains(ability); }

        public static boolean legs(Genome g, PartLookup parts) {
            return g.parts().stream().anyMatch(x -> parts.get(x.partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent());
        }
    }

    /** What an ask suits, three things at most. Empty for the kinds that any hands do. */
    public static List<Suit> suits(Ask a) {
        return switch (a.kind()) {
            case FETCH -> suits(reach(a.target()));
            case FIND -> List.of(Suit.NOSE, Suit.EARS, Suit.HEAT);
            case DRIVE -> List.of(Suit.STRONG, Suit.CHARM, Suit.INTIMIDATE);
            default -> List.of();
        };
    }

    public static List<Suit> suits(Reach r) {
        return switch (r) {
            case HIGH, SKY -> List.of(Suit.LEGS);
            case DEEP -> List.of(Suit.SWIM, Suit.GILLS);
            case DARK -> List.of(Suit.NIGHT_EYES, Suit.ECHO, Suit.GLOW);
        };
    }

    public static boolean suits(Reach r, Build b) {
        return suits(r).stream().anyMatch(s -> s.of(b));
    }

    // ---- where ------------------------------------------------------------------------------------------------------

    /** How far from the city each is, in blocks: from and to. */
    public static final int[] FETCH = {150, 400}, LOST = {120, 300}, HUNTER = {64, 128};
    /** How far a city of the sea looks for dry land when there is none nearer: it lies in the deep. */
    public static final int SEA_CITY = 800;
    /** Dry land is high from this far above the sea, the deep is under so much water, and the dark is under this height. */
    public static final int HIGH = 20, DEPTH = 8, DARK_UNDER = 30;

    /** The {@code n}th place to look at, as {x, z} from the city: the same for the same seed. */
    public static int[] spot(long seed, int n, int from, int to) {
        SplittableRandom rng = new SplittableRandom(seed + n * 0x9E3779B97F4A7C15L);
        double angle = rng.nextDouble() * Math.PI * 2, d = from + (to - from) * rng.nextDouble();
        return new int[]{(int) Math.round(Math.cos(angle) * d), (int) Math.round(Math.sin(angle) * d)};
    }

    /** The part of {@link #spot} that two asks don't share: a town's own, in its own days. */
    public static long seed(java.util.UUID city, java.util.UUID town, long window, Kind k) {
        return (CityMissions.roll(city, town, window) ^ town.getLeastSignificantBits() * 0x9E3779B97F4A7C15L) * 31 + k.ordinal();
    }

    // ---- fetching ---------------------------------------------------------------------------------------------------

    /** How many of it are wanted, how near one has to stay, and how long an ordinary body stays, in seconds. */
    public static final int AMOUNT = 8, NEAR = 4, TAKES = 24;
    /** A captain's party sent there has reached it this near. */
    public static final int SENT = 24;

    /** How much faster than an ordinary body: a body made for the place 4 times, one with a friend beside it who is, or that friend alone, twice. */
    public static int pace(boolean suits, boolean friend) {
        return suits ? 4 : friend ? 2 : 1;
    }

    /** Whether it can be taken at this hour. */
    public static boolean now(Reach r, boolean night) {
        return r != Reach.SKY || !night;
    }

    // ---- finding ----------------------------------------------------------------------------------------------------

    /** Half the width of the circle on the Atlas that holds who is lost. */
    public static final int CIRCLE = 48;
    /** How near eyes see them, how far off ears hear them and heat shows them, and how many seconds lie between calls. */
    public static final int SEEN = 16, HEARD = 48, CALLS = 10;
    /** How far off a nose finds each stretch of their scent, and how many blocks lie between two. */
    public static final int SMELT = 24, STRETCH = 12;
    /** How long they are guarded until their own people come, in seconds, and how near. */
    public static final int GUARD = 300, GUARDS = 16;
    /** Brought this near the governor, or the city's bell, they are home. */
    public static final int HOME = 10;
    /** A body takes up who is this much smaller. */
    public static final double CARRIES = 1.5;

    /** The middle of the circle: somewhere near them, never on them. */
    public static int[] circle(int x, int z) {
        SplittableRandom rng = new SplittableRandom(x * 341873128712L + z * 132897987541L);
        double angle = rng.nextDouble() * Math.PI * 2, d = 12 + 24 * rng.nextDouble();
        return new int[]{x + (int) Math.round(Math.cos(angle) * d), z + (int) Math.round(Math.sin(angle) * d)};
    }

    /** One stretch of a scent, and the way it went, as an entity turns. */
    public record Stretch(double x, double z, float yaw) {}

    /** Their scent from the edge of the circle to where they are, first to last: by the long way, past the middle. */
    public static List<Stretch> scent(int x, int z) {
        int[] c = circle(x, z);
        double dx = c[0] - x, dz = c[1] - z, far = Math.max(1, Math.hypot(dx, dz));
        double ex = c[0] + dx / far * CIRCLE, ez = c[1] + dz / far * CIRCLE, all = far + CIRCLE;
        int n = (int) Math.ceil(all / STRETCH);
        double[][] at = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double k = (double) i / n, aside = 5 * Math.sin(k * Math.PI * 2);
            at[i] = new double[]{ex + (x - ex) * k - dz / far * aside, ez + (z - ez) * k + dx / far * aside};
        }
        List<Stretch> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new Stretch(at[i][0], at[i][1], (float) Math.toDegrees(Math.atan2(at[i][0] - at[i + 1][0], at[i + 1][1] - at[i][1]))));
        return out;
    }

    /** Whether a body of this size takes one of that size on its back. Sizes are {@link Senses#size}. */
    public static boolean carries(double size, double its) {
        return size >= CARRIES * its;
    }

    // ---- driving off ------------------------------------------------------------------------------------------------

    /** How near a hunter has to be to be frightened off. */
    public static final int FRIGHT = 8;

    /** Whether a hunter runs for good from a body that intimidates: hurt to under half, or from somebody much larger. */
    public static boolean frightens(double healthShare, double size, double its) {
        return healthShare < 0.5 || size >= CARRIES * its;
    }

    // ---- a piece of them --------------------------------------------------------------------------------------------

    /** Where a town's standing with a city keeps which kinds have taught its people a step to a part. */
    public static final String ROUTE = "asks";
    /** Who is this near when it is done learns it. */
    public static final int LEARNS = 64;

    /** Whether doing this kind for the city would still teach the town's people something: the first time only. */
    public static boolean teaches(CityStanding s, Kind k) {
        return k.gap() && s.progress(ROUTE, CityMissions.id(k)) == 0;
    }

    public static CityStanding taught(CityStanding s, Kind k) {
        return s.withProgress(ROUTE, CityMissions.id(k), 1);
    }
}
