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
        JOYFUL("Joyful", JOYFUL_PAY, JOYFUL_WORK), CONTENT("Content", CONTENT_PAY, CONTENT_WORK), RESTLESS("Restless", RESTLESS_PAY, RESTLESS_WORK),
        WEARY("Weary", WEARY_PAY, WEARY_WORK), ANGRY("Angry", ANGRY_PAY, ANGRY_WORK);

        public final String displayName;
        private final MoodValue pay, work;

        Band(String displayName, MoodValue pay, MoodValue work) {
            this.displayName = displayName;
            this.pay = pay;
            this.work = work;
        }

        /** What the day's money is multiplied by. */
        public double pay() {
            return pay.get();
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

    /** What makes a mood, each a line on the Hall. {@code asked}: citizens protest for it, and it can be promised. */
    public enum Source {
        LINKS(true), FOOD(true), HOMES(true), WORK(true), LEISURE(true), CIVIC(false), SAFETY(false), FESTIVAL(false), PARTY(false), ANTHEM(false), CLIMATE(false), FEAST(false), GOVERNOR(false);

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
        /** Happy minus unhappy as pips, -5 to 5. */
        public int pips() {
            return Math.max(-5, Math.min(5, happy - unhappy));
        }

        /** The faces of a whole mood: each line gives one for every {@link MoodValue#FACE} mood, the links' as they were counted. */
        public static Faces of(Faces links, List<Row> rows) {
            int h = links.happy, u = links.unhappy;
            for (Row r : rows) {
                if (r.source() == Source.LINKS) continue;
                int n = (int) Math.round(Math.abs(r.value()) / FACE.get());
                if (r.value() > 0) h += n;
                else u += n;
            }
            return new Faces(h, u);
        }
    }

    /**
     * What a town has to make its people happy or not.
     *
     * @param links     the happy and unhappy points of its finished buildings' links
     * @param foodDays  days its food store lasts
     * @param beds      places to sleep in its finished Dens and Houses
     * @param idle      citizens with no job
     * @param noBuilder something is planned and nobody builds
     * @param leisure   finished buildings, and one crier, that entertain; a raised building counts for more than one
     * @param civic     lamps, banners, flowers and monuments, and the town's Fountains, Statues and Gardens, counted by {@link #civicCount}
     * @param anthem    it has a tune of its own
     * @param golems    iron golems near its Hall
     * @param feast     what builders with nothing to build add by feasting the town ({@link dev.primordia.core.civ.sheet.StandingWork#FEAST})
     * @param governor  what the hero who governs it adds
     */
    public record Needs(Faces links, double foodDays, int citizens, int beds, int idle, boolean noBuilder, double leisure, Civic civic, boolean walls, boolean anthem,
                        int golems, int feast, int governor) {
        /** A town whose builders don't feast it and that no hero governs. */
        public Needs(Faces links, double foodDays, int citizens, int beds, int idle, boolean noBuilder, double leisure, Civic civic, boolean walls, boolean anthem, int golems) {
            this(links, foodDays, citizens, beds, idle, noBuilder, leisure, civic, walls, anthem, golems, 0, 0);
        }

        /** A town with no golems. */
        public Needs(Faces links, double foodDays, int citizens, int beds, int idle, boolean noBuilder, double leisure, Civic civic, boolean walls, boolean anthem) {
            this(links, foodDays, citizens, beds, idle, noBuilder, leisure, civic, walls, anthem, 0);
        }

        /** A town with no tune of its own. */
        public Needs(Faces links, double foodDays, int citizens, int beds, int idle, boolean noBuilder, double leisure, Civic civic, boolean walls) {
            this(links, foodDays, citizens, beds, idle, noBuilder, leisure, civic, walls, false);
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
        out.add(food(n.foodDays, n.citizens));
        out.add(townHomes(n.citizens, n.beds));
        out.add(new Row(Source.WORK, clamp(n.idle * WORK_IDLE.get() + (n.noBuilder ? WORK_NO_BUILDER.get() : 0), WORK_LEAST.whole(), 0), n.idle, n.noBuilder ? 1 : 0));
        int counted = dev.primordia.core.civ.TownScale.counted(n.citizens);
        out.add(leisure(n.leisure, counted));
        int wanted = (int) Math.ceil(counted / CIVIC_CITIZENS.get());
        out.add(new Row(Source.CIVIC, n.civic.all < wanted ? 0 : clamp(n.civic.count * CIVIC_EACH.get(), 0, CIVIC_MOST.whole()), n.civic.all, wanted));
        MoodState.Timed t = s.timed();
        double safe = (n.walls ? WALLS.get() : 0) + golemSafety(n.golems) + (t.raidDay() < 0 ? 0
                : t.raidBeaten() ? (online - t.raidDay() < RAID_BEATEN_DAYS.get() ? RAID_BEATEN.get() : 0)
                : online - t.raidDay() < RAID_LOST_DAYS.get() ? RAID_LOST.get() : 0);
        out.add(new Row(Source.SAFETY, clamp(safe, SAFETY_LEAST.whole(), SAFETY_MOST.whole()), n.walls ? 1 : 0, 0));
        boolean fest = t.festivalDay() >= 0 && online - t.festivalDay() < FESTIVAL_DAYS.get();
        out.add(new Row(Source.FESTIVAL, fest ? clamp(t.festivalStars() * FESTIVAL_STAR.get(), 0, FESTIVAL_MOST.whole()) : 0, fest ? t.festivalStars() : 0, 0));
        boolean party = t.partyDay() >= 0 && online - t.partyDay() < PARTY_DAYS.get();
        out.add(new Row(Source.PARTY, party ? PARTY_MOOD.whole() : 0, 0, 0));
        out.add(new Row(Source.ANTHEM, n.anthem ? MoodValue.ANTHEM.whole() : 0, n.anthem ? 1 : 0, 0));
        if (n.feast > 0) out.add(new Row(Source.FEAST, n.feast, 0, 0));
        if (n.governor > 0) out.add(new Row(Source.GOVERNOR, n.governor, 0, 0));
        return List.copyOf(out);
    }

    /** Safety each golem near the Hall adds (second vanilla audit, finding 9), and how many count at most. */
    public static final int GOLEM_SAFETY = 1, GOLEMS_COUNTED = 3;

    /** The safety the town's golems add: one each, three at most, so golems never outweigh walls and guards. */
    public static int golemSafety(int golems) {
        return Math.max(0, Math.min(golems, GOLEMS_COUNTED)) * GOLEM_SAFETY;
    }

    /** A colony's shorter list: food, homes, whether it was raided, and how kind its planet is (0 to 3). */
    public static List<Row> forColony(double foodDays, int settlers, int beds, boolean raided, int climate) {
        return List.of(food(foodDays, settlers), homes(settlers, beds), new Row(Source.SAFETY, raided ? RAID_LOST.whole() : 0, 0, 0),
                new Row(Source.CLIMATE, (Math.max(0, Math.min(3, climate)) - 1) * 5, climate, 0));
    }

    /** A rival city's list: food, homes, what entertains it, whether it was beaten lately, and what its roads do to it ({@code safety}). {@code beds} are all it has. */
    public static List<Row> forCity(double foodDays, int citizens, int beds, boolean beaten, int leisure, int safety) {
        return List.of(food(foodDays, citizens), homes(citizens, beds - HOMES_CAMP.whole()), leisure(leisure, citizens),
                new Row(Source.SAFETY, clamp((beaten ? RAID_LOST.whole() : 0) + safety, SAFETY_LEAST.whole(), SAFETY_MOST.whole()), 0, 0));
    }

    private static Row food(double days, int citizens) {
        double v = citizens == 0 ? 0 : days <= 0 ? FOOD_NONE.get() : days < FOOD_LOW_DAYS.get() ? FOOD_LOW.get() : days >= FOOD_GOOD_DAYS.get() ? FOOD_GOOD.get() : 0;
        return new Row(Source.FOOD, (int) Math.round(v), (int) Math.min(999, Math.max(0, days)), FOOD_GOOD_DAYS.whole());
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
