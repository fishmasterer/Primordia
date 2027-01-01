package dev.primordia.core.battle;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Each soldier's own courage. Only two things change it: somebody falls, or somebody runs. A few of their friends lose some and a few of
 * their enemies gain some, those close by first; better soldiers feel either less, and it matters more when a better one falls. At nothing
 * they run, for good. No group and no army breaks as a whole: it comes apart one by one, the faster the more are gone.
 */
final class Fear {
    /** Courage is never less than this at the start, nor more than the other at any time. */
    static final double LEAST = 15, MOST = 100;
    /** How much the balance of the two sides changes the start, either way. */
    static final double BALANCE = 5;
    /** How much more a mounted one matters, and one who leads a side: as this tier, and by so much. */
    private static final double MOUNTED = 1.2, HERO = 1.5;
    /** Near a player who leads their side, friends lose this much of what they would. */
    private static final double STEADIED = 0.5;

    private final Battle battle;
    private final SplittableRandom luck;

    Fear(Battle battle, SplittableRandom luck) {
        this.battle = battle;
        this.luck = luck;
    }

    /** Nobody is quite as brave as the next. */
    double start(Fighter f) {
        CourageTuning t = CourageTuning.now();
        return t.start() + luck.nextDouble() * t.luck();
    }

    /** Before the first tick, once both sides are there: everyone sees how the two compare. Those who come later saw it too. */
    void begin() {
        double all = 0;
        for (Army a : battle.armies) all += a.power(g -> true) + a.waitingPower();
        for (Army a : battle.armies) {
            a.odds = all <= 0 ? 0 : (2 * (a.power(g -> true) + a.waitingPower()) / all - 1) * BALANCE;
            for (Group g : a.groups) for (Fighter f : g.all) begin(f, a.odds);
        }
    }

    /** What one comes with, once that is added to it. */
    static void begin(Fighter f, double more) {
        f.nerve = f.heart = held(f.nerve + more);
    }

    static double held(double nerve) {
        return Math.max(LEAST, Math.min(MOST, nerve));
    }

    /** How much it matters when one falls or runs. */
    static double matters(Fighter f) {
        return matters(f.tier, f.group != null && f.group.riders(), f.leader(), f.captain);
    }

    static double matters(int tier, boolean mounted, boolean leader, boolean captain) {
        double power = 0.54 * BattleTuning.now().holds(tier) * (mounted ? MOUNTED : 1) * (leader ? HERO : 1);
        double n = 1 + (power - 0.32) / 2;
        CourageTuning t = CourageTuning.now();
        return leader ? n * t.leader() : captain ? n * t.captain() : n;
    }

    /** What everything one feels is divided by. */
    static double resists(Fighter f) {
        return resists(f.tier);
    }

    static double resists(int tier) {
        return 1 + tier / 2.0;
    }

    /** Someone fell, to somebody's blow or shot. */
    void fell(Fighter f, Fighter by) {
        CourageTuning t = CourageTuning.now();
        double n = matters(f);
        lose(f, n * (f.byShot ? t.shotLoses() : t.fallLoses()));
        gain(f, by, n * (f.byShot ? t.shotGains() : t.fallGains()));
    }

    /** The lord or ruler of a side fell among their troops: everyone of theirs loses what those beside a fall do, and the other side takes as much heart. */
    void leaderFell(Fighter f) {
        CourageTuning t = CourageTuning.now();
        double n = matters(f.tier, f.group != null && f.group.riders(), true, false);
        for (Group g : f.army.groups) for (Fighter o : List.copyOf(g.standing)) if (o != f && feels(o)) shake(o, n * t.fallLoses());
        for (Group g : f.army.enemy.groups) for (Fighter o : List.copyOf(g.standing)) if (feels(o)) shake(o, -n * t.fallGains());
    }

    /** Those close by, and when they are fewer than it touches, others of its group. */
    private void lose(Fighter f, double n) {
        double more = 1 + CourageTuning.now().gone() * f.army.gone();
        List<Fighter> who = new ArrayList<>();
        near(f.army, f, who);
        if (f.group != null && (f.breaking || !f.runs)) some(f.group.standing, who); // one who ran before has no group any more
        for (Fighter o : who) shake(o, n * more * (o.group.steadied(o) ? STEADIED : 1));
    }

    /** Whoever did it, those close to where it was, those close to whoever did it, and the rest of that one's group. */
    private void gain(Fighter f, Fighter by, double n) {
        List<Fighter> who = new ArrayList<>();
        if (by != null && by.army != f.army && feels(by)) who.add(by);
        near(f.army.enemy, f, who);
        if (by != null && by.army != f.army) {
            if (by.off(f) > 1.5) near(by.army, by, who);
            if (by.group != null) some(by.group.standing, who);
        }
        for (Fighter o : who) shake(o, -n);
    }

    private void near(Army a, Fighter at, List<Fighter> who) {
        double far = CourageTuning.now().near();
        List<Fighter> close = new ArrayList<>();
        for (Group g : a.groups) for (Fighter o : g.standing) if (o != at && o.off(at) <= far) close.add(o);
        some(close, who);
    }

    /** Adds some of these, by luck, until there are as many as it touches. */
    private void some(List<Fighter> of, List<Fighter> who) {
        int most = (int) Math.round(CourageTuning.now().sees());
        if (who.size() >= most) return;
        List<Fighter> left = new ArrayList<>(of);
        left.removeIf(o -> !feels(o) || who.contains(o));
        while (who.size() < most && !left.isEmpty()) {
            int i = luck.nextInt(left.size());
            who.add(left.get(i));
            left.set(i, left.getLast());
            left.removeLast();
        }
    }

    /** Players do as they like, and a leader stays as long as anyone does. */
    private static boolean feels(Fighter f) {
        return f.group != null && !f.played && !f.runs && f.up();
    }

    /**
     * How much more a fall counts in a small group. Who is left at the end has seen all of a small group fall, but of a big one so many more,
     * though a fall touches only a few: this makes up for it, so that losing the same share weighs the same in any.
     */
    static double weighs(int came) {
        CourageTuning t = CourageTuning.now();
        return Math.max(1, seen(t.crowd(), t.sees()) / seen(came, t.sees()));
    }

    /** How many falls the last of so many has felt, when each touches a few of those who stand. */
    private static double seen(double came, double sees) {
        return came <= sees ? Math.max(1, came) : sees * (1 + Math.log(came / sees));
    }

    private void shake(Fighter f, double n) {
        f.nerve = Math.min(MOST, f.nerve - n * weighs(f.group.came()) / resists(f));
        if (f.nerve <= 0) f.breaking = true; // it turns at the next look, and its neighbours after it
    }

    /** A player's roar: their own who hear it take heart, all but those who already run. */
    void roar(Fighter by, double far, double heart) {
        for (Group g : by.army.groups) for (Fighter f : g.standing) if (feels(f) && f.off(by) < far) {
            f.nerve = Math.min(MOST, f.nerve + heart / resists(f));
            f.breaking &= f.nerve <= 0;
        }
    }

    /** Five times a second: who turns to run, and who finds a little heart again. */
    void tick() {
        CourageTuning t = CourageTuning.now();
        for (Army a : battle.armies) for (Group g : a.groups) for (Fighter f : List.copyOf(g.standing)) {
            if (f.breaking) {
                f.runs = true;
                f.landsAt = -1;
                double n = matters(f);
                g.leaves(f);
                lose(f, n * t.routLoses());
                f.breaking = false;
                gain(f, null, n * t.routGains());
                battle.ran(g);
            } else if (f.nerve < f.heart / 2) f.nerve = Math.min(f.heart / 2, f.nerve + t.mends() / 5);
        }
    }
}
