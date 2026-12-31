package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.progress.CreatureGoals.Goal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The Civilization stage's guidance (playtest, Dec 2026: "definitely needs a lot more guidance"): the whole stage in
 * one pinned line, and under it the next concrete steps in the order a new town needs them. The first step shows on
 * the HUD; the Journal lists them all. {@link TownSteps} still decides the first hour (food, the first chest, the
 * bell); this adds what comes after: a first building, the nearest rival city and one named way to win it, and what
 * the next level is waiting for.
 */
public final class CivGuide {
    private CivGuide() {}

    /** At most this many next steps at once. */
    public static final int MAX_STEPS = 3;

    /**
     * One rival city as the guide sees it.
     *
     * @param met        a member has been there
     * @param held       it answers to this town (or an ally) already, or is excused: nothing left to do
     * @param lead       this town's fullest bar there
     * @param loyalty    how full that is, of {@code cap}
     * @param routeOpen  a trade route is open
     * @param invited    it is a guest at the town's next festival, or influence has started
     * @param siege      a siege is declared
     * @param distance   blocks from the Town Hall
     * @param direction  "north-east"
     */
    public record City(String name, RivalTrait trait, boolean met, boolean held, dev.primordia.core.civ.rival.Bar lead, int loyalty, int cap, boolean routeOpen,
                       boolean invited, boolean siege, int distance, String direction) {
        public boolean started() {
            return loyalty > 0 || routeOpen || invited || siege;
        }
    }

    /**
     * What the guide needs to know about a town.
     *
     * @param banners     cities won (hooks filled on the Unity Spire), of {@code atlas}
     * @param spireBuilt  the Unity Spire stands
     * @param raised      the last banner is raised: the stage is done
     * @param buildings   buildings finished or under way
     * @param temple      a Temple is finished (festivals need its stage)
     * @param nextLevel   what the next level costs, or empty at the top level
     * @param money       what the town has toward it
     */
    public record State(TownSteps.State town, int banners, int atlas, boolean spireBuilt, boolean raised, int buildings,
                        boolean temple, Optional<TownLevel.Cost> nextLevel, long money, List<City> cities) {
        public State {
            cities = List.copyOf(cities);
        }
    }

    /** The pinned line: the point of the stage, with the count of cities won. Empty once the last banner is up. */
    public static Optional<Goal> stageGoal(State s) {
        if (s.raised() || s.atlas() <= 0) return Optional.empty();
        if (s.banners() >= s.atlas())
            return Optional.of(new Goal("Goal: raise the last banner at the Unity Spire", s.banners(), s.atlas()));
        if (s.banners() == 0) return Optional.of(new Goal("Goal: win your first city", 0, 1));
        return Optional.of(new Goal("Goal: win every rival city, or ally with the last of them (" + s.banners() + "/" + s.atlas() + ")",
                s.banners(), s.atlas()));
    }

    /**
     * The next steps, most pressing first. The first hour's step stands alone until the town reaches level 1, so a
     * new founder reads one thing at a time.
     */
    public static List<Goal> steps(State s) {
        List<Goal> first = TownSteps.firstHour(s.town());
        if (s.raised()) return first;
        if (!first.isEmpty() && s.town().level() == 0) return first;
        List<Goal> out = new ArrayList<>(first);
        boolean allWon = s.atlas() > 0 && s.banners() >= s.atlas();
        if (allWon) {
            out.add(s.spireBuilt() ? new Goal("Raise the last banner: use the Spire Stone at the Unity Spire", 0, 0)
                    : new Goal("Build the Unity Spire: take its Blueprint at the Town Hall", 0, 1));
            return cut(out);
        }
        if (s.buildings() == 0)
            out.add(new Goal("Build a House: take its Blueprint at the Town Hall, then use it on a plot", 0, 1));
        city(s).ifPresent(out::add);
        level(s).ifPresent(out::add);
        TownSteps.intake(s.town()).ifPresent(out::add);
        return cut(out);
    }

    private static List<Goal> cut(List<Goal> out) {
        return out.size() > MAX_STEPS ? List.copyOf(out.subList(0, MAX_STEPS)) : out;
    }

    /** The city to work on now: the one furthest along, else the nearest met one, else the nearest to go and meet. */
    public static Optional<City> target(List<City> cities) {
        Optional<City> met = cities.stream().filter(c -> c.met() && !c.held())
                .min(Comparator.comparingInt((City c) -> -c.loyalty()).thenComparingInt(City::distance));
        if (met.isPresent()) return met;
        return cities.stream().filter(c -> !c.met() && !c.held()).min(Comparator.comparingInt(City::distance));
    }

    public static Optional<Goal> city(State s) {
        Optional<City> t = target(s.cities());
        if (t.isEmpty()) return Optional.empty();
        return Optional.of(work(t.get(), s.temple()));
    }

    /** What to do about one city now. */
    static Goal work(City c, boolean temple) {
        if (!c.met()) return new Goal("Visit a rival city: " + c.distance() + " blocks " + c.direction() + " (use your Atlas)", 0, 1);
        if (c.started()) {
            boolean sale = c.lead() == dev.primordia.core.civ.rival.Bar.TRADE && c.loyalty() >= 100;
            String how = c.siege() ? "your War Banner opens the siege camp" : sale ? "make its market keeper an offer" : c.routeOpen() ? "deliver what its market wants"
                    : c.invited() ? "hold your festival at dusk" : "your Atlas says what it likes";
            return new Goal("Win " + c.name() + ": " + c.lead().displayName.toLowerCase(java.util.Locale.ROOT) + " " + c.loyalty() + " of " + c.cap() + ", " + how, c.loyalty(), Math.max(1, c.cap()));
        }
        return new Goal("Win " + c.name() + " " + firstMove(c.trait(), temple), 0, 1);
    }

    /** How to start on a city by the way the player picked. */
    public static String firstMove(dev.primordia.core.civ.rival.Bar way) {
        return switch (way) {
            case TRADE -> "by trade: talk to its market keeper to open a route";
            case FORCE -> "by force: plant a War Banner by day near its gate";
            case SWAY -> "with a festival: sneak-use its Hall to invite it";
        };
    }

    // ---- small firsts ----------------------------------------------------------------------------------------

    /**
     * What may need a line of its own for a while, without a lesson.
     *
     * @param raid      a raid on the town is under way, or due at the next dusk
     * @param raidAhead one is due later
     * @param sour      Mood has lost a pip and no Playhouse stands or is being built
     * @param quietDay  what Quiet Day costs when the town could call it and is unhappy enough to need it, or empty
     * @param fair      the city to hold a Fair for, once Trade is the way picked and the town can hold one, or empty
     * @param doors    the city whose walls the town has won while its Hall's doors still stand, or empty
     */
    public record Now(boolean raid, boolean raidAhead, boolean sour, String quietDay, String fair, String doors) {
        public static final Now NOTHING = new Now(false, false, false, "", "", "");
    }

    /** What can't wait for a lesson. */
    public static Optional<Goal> urgent(Now n) {
        if (!n.doors().isEmpty()) return Optional.of(new Goal("Break the doors of " + n.doors() + "'s Hall: a ram, stones or blows", 0, 0));
        return n.raid() ? Optional.of(new Goal("A raid at dusk. Hold the gate", 0, 0))
                : n.raidAhead() ? Optional.of(new Goal("A raid is coming. Your Atlas shows who and from where", 0, 0)) : Optional.empty();
    }

    /** One line for each of the small firsts whose time it is. */
    public static List<Goal> small(Now n) {
        List<Goal> out = new ArrayList<>();
        if (n.sour()) out.add(new Goal("Build a Playhouse beside a House: your people are unhappy", 0, 1));
        if (!n.quietDay().isEmpty()) out.add(new Goal("Call Quiet Day at the Hall (" + n.quietDay() + ")", 0, 0));
        if (!n.fair().isEmpty()) out.add(new Goal("Hold a Fair for " + n.fair(), 0, 0));
        return out;
    }

    /** One named way to start on a city: the easiest at first for one of its trait (docs/city-bars.md). The other two are on its Atlas card. */
    public static String firstMove(RivalTrait trait, boolean temple) {
        return switch (trait) {
            case MERCHANT, BUILDER -> firstMove(dev.primordia.core.civ.rival.Bar.TRADE);
            case DEVOUT, HERMIT -> firstMove(dev.primordia.core.civ.rival.Bar.FORCE);
            case MARTIAL -> temple ? firstMove(dev.primordia.core.civ.rival.Bar.SWAY) : "with festivals: first build a Temple from the Town Hall";
        };
    }

    /** What the next level is waiting for: the first of materials and money it lacks, or the bell itself. */
    static Optional<Goal> level(State s) {
        if (s.nextLevel().isEmpty() || s.town().level() == 0) return Optional.empty();
        TownLevel.Cost c = s.nextLevel().get();
        String level = "Level " + c.level() + " needs ";
        if (s.town().materials() < c.materials())
            return Optional.of(new Goal(level + "materials: put logs, stone or ingots in a Town Chest", (int) s.town().materials(), c.materials()));
        if (s.money() < c.money())
            return Optional.of(new Goal(level + "money: a Works, trade, or treasure in a Town Chest", (int) Math.min(Integer.MAX_VALUE, s.money()), c.money()));
        return Optional.of(new Goal("Ring the Town Hall's bell for level " + c.level() + ": carry " + c.itemCount() + " "
                + TownLevel.itemName(c.item()), 0, 0));
    }

    // ---- first-time hints ------------------------------------------------------------------------------------

    /**
     * One-off hints, each told the first time its moment comes ({@code primordia.msg.civ.hints.<id>}). What a town needs
     * before its first city is won is in {@link CivLesson} instead, where the player does it.
     */
    public enum Hint {
        /** The first city is won: what is left. */
        WON("won"),
        /** Every city is won: the Unity Spire. */
        SPIRE("spire");

        public final String id;

        Hint(String id) { this.id = id; }

        /** The journal mark set once it has been told: "hint:civ_build". */
        public String mark() { return "hint:civ_" + id; }
    }

    /** The hints whose moment has come for this town, in the order to tell them. */
    public static List<Hint> hints(State s) {
        List<Hint> out = new ArrayList<>();
        if (s.raised() || s.town().level() == 0) return out;
        if (s.banners() > 0 && s.banners() < s.atlas()) out.add(Hint.WON);
        if (s.atlas() > 0 && s.banners() >= s.atlas()) out.add(Hint.SPIRE);
        return out;
    }
}
