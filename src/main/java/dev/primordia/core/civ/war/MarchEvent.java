package dev.primordia.core.civ.war;

import dev.primordia.core.civ.rival.TownName.Deed;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Something that comes up in a player's party and waits for a word from them (docs/march-events.md). Each has a cause in how the party really is,
 * and every answer has its price. The last answer costs neither money nor food, so there is always one to give. When none comes,
 * the troops settle it ({@link #settled}). None of the numbers is playtested.
 */
public enum MarchEvent {
    /** The dead of a beaten foe lie on the field. */
    FALLEN(true, f -> true,
            answer("bury").does(What.MORALE, -2).deed(Deed.BURIED_FOES),
            answer("strip").does(What.MONEY, 150).deed(Deed.STRIPPED_FOES),
            answer("leave")),
    /** They won, and want their part of it. */
    SHARE(true, f -> true,
            answer("share").does(What.MONEY, -100).does(What.MORALE, 7),
            answer("drink").does(What.MONEY, -40).does(What.MORALE, 3),
            answer("no").does(What.MORALE, -4)),
    /** One of the best has seen enough of war. */
    VETERAN(true, f -> f.skilled && f.troops >= 12,
            answer("purse").does(What.BEST_GOES, 1).does(What.MONEY, -20).does(What.MORALE, 4).deed(Deed.GAVE),
            answer("go").does(What.BEST_GOES, 1).does(What.MORALE, 1),
            answer("hold").maybe(50, What.MORALE, -7)),
    /** The hurt slow them down. */
    HURT(false, f -> f.hurt >= 3 && f.hurt * 10 >= f.troops,
            answer("salves").does(What.MONEY, -60).does(What.MEND, 50).does(What.MORALE, 2),
            answer("broth").does(What.FOOD, -50).does(What.MEND, 25).does(What.MORALE, 1),
            answer("on").does(What.MORALE, -3)),
    /** Troops who don't get on. */
    QUARREL(false, f -> f.stacks >= 2 && f.morale < 70,
            answer("treat").does(What.MONEY, -30).does(What.MORALE, 3),
            answer("fists").does(What.HURT, 4).maybe(60, What.MORALE, 6),
            answer("dig").does(What.DRILL, 5).does(What.MORALE, -4)),
    /** Food that has been carried for long. */
    SPOILT(false, f -> f.food >= 500,
            answer("throw").does(What.FOOD, -100),
            answer("sort").does(What.FOOD, -50).maybe(25, What.HURT, 8),
            answer("eat").maybe(50, What.HURT, 15)),
    /** There is little left to eat, and game about. */
    HUNT(false, f -> f.food < 200 && !f.night,
            answer("hunt").does(What.FOOD, 150).maybe(35, What.HURT, 6),
            answer("berries").does(What.FOOD, 50),
            answer("on").does(What.MORALE, -2)),
    /** Whoever stood watch was asleep. */
    SENTRY(false, f -> f.night && f.food >= 100,
            answer("punish").does(What.DRILL, 4).does(What.MORALE, -3),
            answer("double").does(What.MORALE, -1),
            answer("spare").does(What.MORALE, 2).maybe(35, What.FOOD, -100)),
    /** A trader of the city near by says one of them owes money. */
    DEBT(false, f -> f.near == Near.PEACE,
            answer("pay").does(What.MONEY, -50).does(What.STANDING, 2).does(What.MORALE, 3),
            answer("hand").does(What.ONE_GOES, 1).does(What.STANDING, 3).does(What.MORALE, -5),
            answer("deny").does(What.STANDING, -4).does(What.MORALE, 1)),
    /** People on the road who fled from the war of a city near by. */
    REFUGEES(false, f -> f.near == Near.WAR,
            answer("feed").does(What.FOOD, -60).does(What.STANDING, 2).deed(Deed.GAVE),
            answer("coins").does(What.MONEY, -40).does(What.STANDING, 2).deed(Deed.GAVE),
            answer("turn").deed(Deed.TURNED_AWAY));

    /** The fewest troops anything comes up among. */
    public static final int SQUAD = 8;
    /** Days from one to the next: the first number, and up to one less than the second more. The same one stays away for {@link #AGAIN}. */
    public static final int REST = 2, MORE = 3, AGAIN = 12;
    /** Days they wait for an answer. */
    public static final int WAITS = 1;

    /** Whether a victory brings it, a little while ago at the most. */
    public final boolean afterBattle;
    private final Predicate<Facts> when;
    public final List<Answer> answers;

    MarchEvent(boolean afterBattle, Predicate<Facts> when, Answer... answers) {
        this.afterBattle = afterBattle;
        this.when = when;
        this.answers = List.of(answers);
    }

    /** The city a party is by: at war with somebody else, at peace, or none that it can speak with. */
    public enum Near { NONE, PEACE, WAR }

    /**
     * How a party is.
     *
     * @param hurt    how many are hurt, and {@code stacks} the kinds of troops
     * @param skilled whether any is more than a guard
     * @param morale  0 to 100
     * @param food    what they carry, in hundredths of a day
     * @param won     whether they beat somebody a little while ago
     */
    public record Facts(int troops, int hurt, int stacks, boolean skilled, int morale, int food, boolean night, Near near, boolean won) {}

    /** What an answer does. Money is in hundredths of what the troops are paid a day, food of what they eat a day, and the hurt, the mended and what is learnt in hundredths of them all. */
    public enum What { MORALE, MONEY, FOOD, HURT, MEND, BEST_GOES, ONE_GOES, DRILL, STANDING }

    public record Effect(What what, int n) {}

    /**
     * @param sure   what it does
     * @param chance out of a hundred, that {@code luck} happens too
     * @param deed   what people say of it
     */
    public record Answer(String id, List<Effect> sure, int chance, List<Effect> luck, Optional<Deed> deed) {
        Answer does(What w, int n) {
            return new Answer(id, and(sure, w, n), chance, luck, deed);
        }

        Answer maybe(int of100, What w, int n) {
            return new Answer(id, sure, of100, and(luck, w, n), deed);
        }

        Answer deed(Deed d) {
            return new Answer(id, sure, chance, luck, Optional.of(d));
        }

        /** What it surely does to one thing. */
        public int sure(What w) {
            return sure.stream().filter(e -> e.what == w).mapToInt(Effect::n).sum();
        }

        private static List<Effect> and(List<Effect> had, What w, int n) {
            List<Effect> out = new ArrayList<>(had);
            out.add(new Effect(w, n));
            return List.copyOf(out);
        }
    }

    private static Answer answer(String id) {
        return new Answer(id, List.of(), 0, List.of(), Optional.empty());
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<MarchEvent> byId(String id) {
        for (MarchEvent e : values()) if (e.id().equals(id)) return Optional.of(e);
        return Optional.empty();
    }

    public Optional<Answer> answer(int i) {
        return i >= 0 && i < answers.size() ? Optional.of(answers.get(i)) : Optional.empty();
    }

    /** What they do by themselves: never what risks most, and nothing a city or anybody else would hold against their player. */
    public Answer settled() {
        Answer a = this == SPOILT || this == SENTRY ? answers.get(1) : answers.getLast();
        return new Answer(a.id, a.sure.stream().filter(e -> e.what != What.STANDING).toList(), a.chance, a.luck, Optional.empty());
    }

    public boolean comesUp(Facts f) {
        return f.troops >= SQUAD && (!afterBattle || f.won) && when.test(f);
    }

    /** All that could come up now. Right after a victory it is about that, if there is anything to say. */
    public static List<MarchEvent> of(Facts f, MarchLog log, long day) {
        List<MarchEvent> all = new ArrayList<>();
        for (MarchEvent e : values()) if (e.comesUp(f) && log.may(e, day)) all.add(e);
        List<MarchEvent> battle = all.stream().filter(e -> e.afterBattle).toList();
        return battle.isEmpty() ? all : battle;
    }

    /** So many hundredths of a number of troops, and one at least if there is anybody. */
    public static int share(int hundredths, int of) {
        return of <= 0 || hundredths <= 0 ? 0 : Math.max(1, Math.min(of, (int) Math.round(of * hundredths / 100.0)));
    }

    /** So many of the well of a party are hurt, one stack after the other from {@code from} on, until they mend. One at least stays well. */
    public static Roster hurt(Roster r, long day, int n, int from) {
        int left = Math.min(n, r.fit(day) - 1);
        List<Squad> out = new ArrayList<>(r.stacks());
        for (int i = 0; i < out.size() && left > 0; i++) {
            int at = Math.floorMod(from + i, out.size());
            Squad s = out.get(at);
            int go = Math.min(left, s.fit(day));
            out.set(at, s.withHurt(java.util.Collections.nCopies(s.size() - s.fit(day) + go, RosterRules.ROAD)));
            left -= go;
        }
        return new Roster(out);
    }

    /** One leaves for good: of the best troops, or of the least. The last one never does. */
    public static Roster goes(Roster r, long day, boolean best) {
        if (r.size() <= 1) return r;
        java.util.Comparator<Squad> tier = java.util.Comparator.comparingInt(s -> s.rank().tier());
        return r.stacks().stream().filter(s -> s.fit(day) > 0).max(best ? tier : tier.reversed()).map(s -> r.take(s.id(), 1, day).left()).orElse(r);
    }

    /** They learn so many hundredths of what brings them to the next rank. */
    public static Roster drilled(Roster r, long day, int hundredths) {
        return r.each(s -> SquadRules.learnt(s, s.rank().lesson() * s.fit(day) * hundredths / 100.0));
    }
}
