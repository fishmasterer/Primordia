package dev.primordia.core.civ.mood;

import dev.primordia.core.civ.TownEffects;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static dev.primordia.core.civ.mood.MoodValue.*;

/**
 * How a town's people feel, 0 to 100 with 50 as neutral: what makes it, and what each level does. The mood that is kept
 * from day to day, with parties, protests and riots, is {@link MoodState}. Numbers are {@link MoodValue}s.
 */
public final class TownMood {
    private TownMood() {}

    public enum Band {
        JOYFUL("Joyful", JOYFUL_WORK), CONTENT("Content", CONTENT_WORK), RESTLESS("Restless", RESTLESS_WORK),
        WEARY("Weary", WEARY_WORK), ANGRY("Angry", ANGRY_WORK);

        public final String displayName;
        private final MoodValue work;

        Band(String displayName, MoodValue work) {
            this.displayName = displayName;
            this.work = work;
        }

        /** How fast its citizens work. */
        public double work() {
            return work.get();
        }

        public boolean atLeast(Band b) {
            return ordinal() <= b.ordinal();
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static Band band(double mood) {
        if (mood >= JOYFUL_FROM.get()) return Band.JOYFUL;
        if (mood >= CONTENT_FROM.get()) return Band.CONTENT;
        if (mood >= RESTLESS_FROM.get()) return Band.RESTLESS;
        return mood >= WEARY_FROM.get() ? Band.WEARY : Band.ANGRY;
    }

    /** The faces a mood shows, each way. */
    public static final int PIPS = 5;

    /**
     * A mood as pips to light, of {@link #PIPS}: one for every 20 points, to the nearest, so 3 at neutral. The one way from a mood to its
     * pips, for screens, the balance and whether a city's people can be won over. The mood itself is neutral and every happy point less
     * every unhappy one ({@link #target}).
     */
    public static int lit(double mood) { return Math.clamp((int) Math.floor(mood * PIPS / 100 + 0.5), 0, PIPS); }

    /**
     * What makes a mood, each a line on the Hall: Spore's six, of equal weight. {@code asked}: citizens protest for it, and it
     * can be promised. {@link #SAFETY}, that it was beaten
     * lately, and {@link #WAYS}, what its trait adds, are a rival city's only.
     */
    public enum Source {
        LINKS(true), FOOD(true), HOMES(true), LEISURE(true), CIVIC(false), PARTY(false), SAFETY(false), WAYS(false);

        public final boolean asked;

        Source(boolean asked) {
            this.asked = asked;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Optional<Source> byId(String id) {
            for (Source s : values()) if (s.id().equals(id)) return Optional.of(s);
            return Optional.empty();
        }
    }

    /** One source and the mood it gives now; {@code have} and {@code need} are the numbers its line on the Hall explains it with. */
    public record Row(Source source, int value, int have, int need) {}

    /** Happy and unhappy points, counted apart. */
    public record Faces(int happy, int unhappy) {
        /** Every line's points. Building links have some of both; any other line has the one or the other. */
        public static Faces of(Faces links, List<Row> rows) {
            int h = 0, u = 0;
            for (Row r : rows) {
                int bad = r.source() == Source.LINKS ? (int) Math.min(links.unhappy * FACE.get(), LINKS_MOST.get() - Math.max(0, r.value())) : Math.max(0, -r.value());
                u += bad;
                h += r.value() + bad;
            }
            return new Faces(h, u);
        }
    }

    /**
     * What a town has to make its people happy or not.
     *
     * @param links    the happy and unhappy points of its finished buildings' links
     * @param foodDays days its food store lasts
     * @param beds     places to sleep in its finished Dens and Houses
     * @param leisure  finished buildings, and one crier, that entertain; a raised building counts for more than one
     * @param civic    lamps, banners, flowers and monuments, and the town's Fountains, Statues and Gardens, counted by {@link #civicCount}
     * @param anthem   it has a tune of its own, which entertains
     * @param governor what the hero who governs it adds to its entertainment
     * @param feast    what builders with nothing to build add to its parties ({@link dev.primordia.core.civ.sheet.StandingWork#FEAST})
     */
    public record Needs(Faces links, double foodDays, int citizens, int beds, double leisure, Civic civic, boolean anthem, int governor, int feast) {
        /** A town with no tune of its own, no hero who governs it and no feast. */
        public Needs(Faces links, double foodDays, int citizens, int beds, double leisure, Civic civic) {
            this(links, foodDays, citizens, beds, leisure, civic, false, 0, 0);
        }
    }

    /** Decorations in a town: {@code all} of them, and how many {@code count} with no more than a few of a kind. */
    public record Civic(int all, int count) {
        public static final Civic NONE = new Civic(0, 0);

        public Civic plus(Civic more) {
            return new Civic(all + more.all, count + more.count);
        }
    }

    public static Civic civicCount(int... ofEachKind) {
        int all = 0, count = 0;
        for (int n : ofEachKind) {
            all += n;
            count += Math.min(n, CIVIC_OF_A_KIND.whole());
        }
        return new Civic(all, count);
    }

    /** Every line of a town's mood, in the Hall's order. */
    public static List<Row> rows(Needs n, MoodState s, long online) {
        List<Row> out = new ArrayList<>();
        int net = n.links.happy - n.links.unhappy, most = LINKS_MOST.whole();
        out.add(new Row(Source.LINKS, clamp(net * FACE.get(), -most, most), n.links.happy, n.links.unhappy));
        out.add(townFood(n.foodDays, n.citizens));
        out.add(townHomes(n.citizens, n.beds));
        int counted = dev.primordia.core.civ.TownScale.counted(n.citizens);
        Row fun = leisure(n.leisure, counted);
        out.add(new Row(Source.LEISURE, clamp(fun.value() + (n.anthem ? MoodValue.ANTHEM.get() : 0) + n.governor, LEISURE_LEAST.whole(), LEISURE_MOST.whole()), fun.have(), fun.need()));
        int wanted = (int) Math.ceil(counted / CIVIC_CITIZENS.get());
        out.add(new Row(Source.CIVIC, n.civic.all < wanted ? 0 : clamp(n.civic.count * CIVIC_EACH.get(), 0, CIVIC_MOST.whole()), n.civic.all, wanted));
        MoodState.Timed t = s.timed();
        boolean fest = t.festivalDay() >= 0 && online - t.festivalDay() < FESTIVAL_DAYS.get(), party = t.partyDay() >= 0 && online - t.partyDay() < PARTY_DAYS.get();
        double parties = (fest ? Math.min(FESTIVAL_MOST.get(), t.festivalStars() * FESTIVAL_STAR.get()) : 0) + (party ? PARTY_MOOD.get() : 0) + Math.max(0, n.feast);
        out.add(new Row(Source.PARTY, clamp(parties, 0, PARTY_MOST.whole()), fest ? t.festivalStars() : 0, 0));
        return List.copyOf(out);
    }

    /** A rival city's list: food, homes, what entertains it, whether it was beaten lately, and what its trait adds ({@code ways}). {@code beds} are all it has. */
    public static List<Row> forCity(double foodDays, int citizens, int beds, boolean beaten, int leisure, int ways) {
        return List.of(food(foodDays, citizens), homes(citizens, beds - HOMES_CAMP.whole()), leisure(leisure, citizens),
                new Row(Source.SAFETY, beaten ? RAID_LOST.whole() : 0, 0, 0), new Row(Source.WAYS, ways, 0, 0));
    }

    private static Row food(double days, int citizens) {
        double v = citizens == 0 ? 0 : days <= 0 ? FOOD_NONE.get() : days < FOOD_LOW_DAYS.get() ? FOOD_LOW.get() : days >= FOOD_GOOD_DAYS.get() ? FOOD_GOOD.get() : 0;
        return new Row(Source.FOOD, (int) Math.round(v), (int) Math.min(999, Math.max(0, days)), FOOD_GOOD_DAYS.whole());
    }

    /** A town's food: as {@link #food}, and a little more for each day it has past the good ones. */
    private static Row townFood(double days, int citizens) {
        Row r = food(days, citizens);
        if (citizens == 0 || days < FOOD_GOOD_DAYS.get()) return r;
        double more = Math.floor(Math.min(999, days) - FOOD_GOOD_DAYS.get()) * FOOD_DAY_MORE.get();
        return new Row(Source.FOOD, clamp(r.value() + more, 0, FOOD_MOST.whole()), r.have(), r.need());
    }

    /** A town's homes: as {@link #homes}, and a town that houses many well is proud of it, so filling its Houses doesn't sour it. */
    private static Row townHomes(int citizens, int beds) {
        Row r = homes(citizens, beds);
        if (r.value() < 0) return r;
        double housed = Math.max(0, citizens - HOMES_HOUSED_FROM.get()) * HOMES_HOUSED.get();
        return new Row(Source.HOMES, clamp(r.value() + housed, HOMES_LEAST.whole(), HOMES_MOST.whole()), r.have(), r.need());
    }

    private static Row homes(int citizens, int beds) {
        int spare = beds + HOMES_CAMP.whole() - citizens;
        return new Row(Source.HOMES, clamp(spare < 0 ? -spare * HOMES_SHORT.get() : spare * HOMES_SPARE.get(), HOMES_LEAST.whole(), HOMES_MOST.whole()),
                beds + HOMES_CAMP.whole(), citizens);
    }

    /** Below one for every ten citizens it can't be positive; at or past that, each adds. */
    private static Row leisure(double have, int citizens) {
        int need = (int) (citizens / LEISURE_CITIZENS.get());
        double v = have < need ? (have - need) * LEISURE_EACH.get() : have * LEISURE_EACH.get();
        return new Row(Source.LEISURE, clamp(v, LEISURE_LEAST.whole(), LEISURE_MOST.whole()), (int) have, need);
    }

    private static int clamp(double v, int least, int most) {
        return (int) Math.round(Math.max(least, Math.min(most, v)));
    }

    /** Where the mood is heading: neutral, and every line. */
    public static double target(List<Row> rows) {
        double t = NEUTRAL.get();
        for (Row r : rows) t += r.value();
        return Math.max(0, Math.min(100, t));
    }

    /** The happy and unhappy points of a town's finished buildings. */
    public static Faces faces(List<TownEffects.Link> links) {
        int h = 0, u = 0;
        for (TownEffects.Link l : links) {
            if (l.cheer() > 0) h += l.cheer();
            else u -= l.cheer();
        }
        return new Faces(h, u);
    }

    /** What the pull of a preacher or a rival is multiplied by on a city's people: an angry city is easy to sway, a happy one is not. */
    public static double sway(double mood) {
        double m = Math.max(0, Math.min(100, mood)) / 100;
        return SWAY_ANGRY.get() + (SWAY_HAPPY.get() - SWAY_ANGRY.get()) * m;
    }
}
