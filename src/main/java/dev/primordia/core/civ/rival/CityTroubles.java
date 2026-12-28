package dev.primordia.core.civ.rival;

import dev.primordia.core.skill.Skill;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What is wrong in a rival city, and who there asks a town to put it right (docs/city-troubles.md). As with Bannerlord's issues, a
 * trouble has a cause that is there in the world, it weighs on the city for as long as nobody deals with it, and whoever does is
 * remembered. It is over when its cause is, whoever saw to that. Pure.
 */
public final class CityTroubles {
    private CityTroubles() {}

    /** Saved by name: add at the end, never rename. */
    public enum Kind {
        /** Robbers have a hideout by one of its roads. Goods do nothing about it: somebody has to clear it out. */
        ROBBERS(Voice.Role.CAPTAIN, 8, Skill.TACTICS),
        /** Half its garrison is dead or gone. Iron arms new recruits. */
        GUARDS(Voice.Role.CAPTAIN, 5, Skill.LEADING),
        /** Its people don't find enough food at its market. Food goes on the shelves. */
        HUNGER(Voice.Role.KEEPER, 5, Skill.TRADING),
        /** One of its tribes was raided. With logs it builds up again sooner ({@link VillageRules#helped}). It takes no Security beside what the raid itself takes ({@link VillageRules#unsafe}). */
        RAID(Voice.Role.SPEAKER, 0, Skill.PROVIDING);

        /** Who speaks of it. */
        public final Voice.Role who;
        /** The most Security it takes. */
        public final int most;
        /** What a hero who is sent about it has to be good at. */
        public final Skill skill;

        Kind(Voice.Role who, int most, Skill skill) {
            this.who = who;
            this.most = most;
            this.skill = skill;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Whether goods put it right, which anybody can bring and a hero can see to. */
        public boolean goods() {
            return this != ROBBERS;
        }
    }

    /** {@link Trouble#about} of a trouble that is about the city itself. */
    public static final UUID ITSELF = new UUID(0, 0);

    /**
     * @param about the hideout or the tribe, or {@link #ITSELF}
     * @param item  what would help, and {@code count} how many; empty where goods don't
     * @param days  dawns it has gone on for
     */
    public record Trouble(Kind kind, UUID about, String item, int count, int days) {
        Trouble older() {
            return new Trouble(kind, about, item, count, days + 1);
        }

        /** The Security it takes {@code later} days from now. */
        public int drag(int later) {
            return Math.min(kind.most, FIRST + Math.max(0, days + later));
        }
    }

    /** One that somebody dealt with: the town they are of, if they are of one, and their name. */
    public record Solved(Kind kind, long day, Optional<UUID> town, String by) {}

    public record City(List<Trouble> open, List<Solved> solved) {
        public static final City NONE = new City(List.of(), List.of());

        public City {
            open = List.copyOf(open);
            solved = List.copyOf(solved);
        }

        public Optional<Trouble> of(Kind k) {
            return open.stream().filter(t -> t.kind == k).findFirst();
        }

        /** What one of its people has to ask. */
        public Optional<Trouble> of(Voice.Role r) {
            return open.stream().filter(t -> t.kind.who == r).findFirst();
        }

        /** The Security one of them asks for, 0 if there is none: {@link CitySafety#parts} counts it inside what its cause may take. */
        public int drag(Kind k, int later) {
            return of(k).map(t -> t.drag(later)).orElse(0);
        }

        /** The last one that was dealt with, while people still speak of it. */
        public Optional<Solved> thanks(long day) {
            return solved.stream().filter(s -> day - s.day < SPOKEN_OF).reduce((a, b) -> b);
        }

        public City solved(Trouble t, long day, Optional<UUID> town, String by) {
            List<Solved> s = new ArrayList<>(solved);
            s.add(new Solved(t.kind, day, town, by));
            return new City(open.stream().filter(o -> !o.equals(t)).toList(), s);
        }

        boolean empty() {
            return open.isEmpty() && solved.isEmpty();
        }
    }

    /** Every city that has a trouble or had one lately. */
    public record State(Map<UUID, City> cities) {
        public static final State NONE = new State(Map.of());

        public State {
            cities = Map.copyOf(cities);
        }

        public City of(UUID city) {
            return cities.getOrDefault(city, City.NONE);
        }

        public State with(UUID city, City c) {
            Map<UUID, City> m = new HashMap<>(cities);
            if (c.empty()) m.remove(city);
            else m.put(city, c);
            return new State(m);
        }
    }

    // ---- the numbers ------------------------------------------------------------------------------------------------

    /** Security a trouble takes on its first day; it is one more each day after, up to {@link Kind#most}. */
    public static final int FIRST = 2;
    /** Days in which the same trouble doesn't come again to a city that was helped with it, and in which its people speak of who did it. */
    public static final int REST = 8, SPOKEN_OF = 14;
    /** A market with less than this share of the food its people buy is a trouble, and with so much it is none any more. */
    public static final double HUNGRY = 0.6, FED = 0.9;
    /** Crates of food asked for at most, and iron and logs. */
    public static final int CRATES_MOST = 4, IRON = 12, LOGS = 128;
    /** A lord sees to a trouble of a city of theirs that is this old, if they are there, on one dawn in {@link #LORD_IN}. */
    public static final int LORD_FROM = 3, LORD_IN = 3;
    /** What a city thinks better of a town for it, beside what whoever asked does. */
    public static final int STANDING = 3;

    // ---- when they come and go ----------------------------------------------------------------------------------------

    /**
     * How things are in a city at dawn.
     *
     * @param hideout a robbers' hideout by a road of its, if there is one
     * @param guards  its garrison, whether they can fight or not, and {@code resting} what it fills by itself
     * @param fed     how much of the food its people buy its market has, 0 to 1
     * @param food    the food it is shortest of
     * @param crates  crates of food its market is short of
     * @param raided  its tribes that were raided and that help would still do some good
     */
    public record Facts(List<UUID> hideout, int guards, int resting, double fed, String food, double crates, List<UUID> raided) {}

    /** The next dawn: what has no cause any more is over, what has goes on, and new ones come. Nobody has two on their mind at once. */
    public static City dawn(City c, Facts f, long day) {
        List<Trouble> open = new ArrayList<>();
        for (Trouble t : c.open) if (lasts(t, f)) open.add(t.older());
        List<Solved> solved = c.solved.stream().filter(s -> day - s.day < SPOKEN_OF).toList();
        for (Kind k : Kind.values()) {
            if (open.stream().anyMatch(t -> t.kind.who == k.who) || k.goods() && solved.stream().anyMatch(s -> s.kind == k && day - s.day < REST)) continue;
            begins(k, f).ifPresent(open::add);
        }
        return new City(open, solved);
    }

    private static boolean thin(Facts f) {
        return 2 * f.guards < f.resting;
    }

    private static boolean lasts(Trouble t, Facts f) {
        return switch (t.kind) {
            case ROBBERS -> f.hideout.contains(t.about);
            case GUARDS -> thin(f);
            case HUNGER -> f.fed < FED;
            case RAID -> f.raided.contains(t.about);
        };
    }

    private static Optional<Trouble> begins(Kind k, Facts f) {
        return switch (k) {
            case ROBBERS -> f.hideout.stream().findFirst().map(h -> new Trouble(k, h, "", 0, 0));
            case GUARDS -> thin(f) ? Optional.of(new Trouble(k, ITSELF, "minecraft:iron_ingot", IRON, 0)) : Optional.empty();
            case HUNGER -> f.fed < HUNGRY && !f.food.isEmpty() ? Optional.of(new Trouble(k, ITSELF, f.food, TradeRoute.CRATE * (int) Math.max(1, Math.min(CRATES_MOST, Math.ceil(f.crates))), 0)) : Optional.empty();
            case RAID -> f.raided.stream().findFirst().map(t -> new Trouble(k, t, "minecraft:oak_log", LOGS, 0));
        };
    }

    /** How many recruits the iron arms. */
    public static int recruits(int resting) {
        return Math.max(2, resting / 4);
    }

    /** Whether a lord of theirs who is there sees to it this dawn. */
    public static boolean lordHelps(Trouble t, double roll) {
        return t.days >= LORD_FROM && roll * LORD_IN < 1;
    }

    // ---- a hero who is sent -------------------------------------------------------------------------------------------

    /** The level at which a hero is sure to manage. */
    public static final int SURE = 75;

    /** Days a hero is away for it. */
    public static int days(int level) {
        return Math.max(1, 4 - level / 50);
    }

    /** How likely it is that a hero can't put it right: a half at most. */
    public static double fails(int level) {
        return Math.max(0, Math.min(0.5, (SURE - level) / 150.0));
    }
}
