package dev.primordia.core.battle;

import dev.primordia.core.battle.BreedTuning.Key;
import dev.primordia.core.people.WayOfLife;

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

    /** How near what the two sides have lost is, as shares, for a fight to be even. */
    private static final double EVEN = 0.1;
    /** Under how much of its courage a tank is worn down. */
    private static final double WORN = 0.45;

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

    /** What something that costs courage costs this one, of what it would anybody: by the hour, and by how its people hold (docs/battle-ai.md). */
    private double costs(Fighter f) {
        if (!f.breed.known()) return 1;
        double n = 1 + BreedTuning.now(Key.WARY_OFF) * battle.hour().off(f.breed.waking());
        Ground g = battle.ground;
        Key way = switch (f.breed.way()) {
            case HERD -> close(f) ? Key.HERD_CLOSE : Key.HERD_ALONE;
            case STALKER -> battle.now() < f.group.surprises ? Key.STALKER_SURPRISE : Key.STALKER_LATER;
            case WING -> f.foes >= 2 || g.wooded(f.x, f.z) ? Key.WING_PINNED : Key.WING_FREE;
            case BURROWER -> g.diggable(f.x, f.z) ? Key.BURROWER_EARTH : Key.BURROWER_STONE;
            case SCHOOL -> g.wet(f.x, f.z) ? Key.SCHOOL_WATER : Key.SCHOOL_DRY;
            case SCAVENGER -> f.army.gone() > f.army.enemy.gone() ? Key.SCAVENGER_BEHIND : null;
            case PACK, TANK -> null;
        };
        return way == null ? n : n * BreedTuning.now(way);
    }

    /** How many times as much it gains by what gives heart. */
    private double gains(Fighter f) {
        return f.breed.is(WayOfLife.PACK) ? BreedTuning.now(Key.PACK_GAINS) : f.breed.is(WayOfLife.SCAVENGER) && f.army.gone() < f.army.enemy.gone() ? BreedTuning.now(Key.SCAVENGER_AHEAD) : 1;
    }

    /** Whether one of a herd stands shoulder to shoulder: three friends within three blocks. */
    private static boolean close(Fighter f) {
        int n = 0;
        for (Fighter o : f.group.standing) if (o != f && o.off(f) < 3 && ++n == 3) return true;
        return false;
    }

    /** Who leads a herd is down, and it is as if the ground went from under all of them, but not where they live. */
    private void headless(Group g, Key much) {
        if (!g.breed().is(WayOfLife.HERD) || g.army.defendsHome) return;
        for (Fighter o : g.standing) if (feels(o)) {
            o.nerve -= o.heart * BreedTuning.now(much);
            if (o.nerve <= 0) o.breaking = true;
        }
    }

    /** Someone fell, to somebody's blow or shot. */
    void fell(Fighter f, Fighter by) {
        if (f.leader()) for (Group g : f.army.groups) headless(g, Key.HERD_LEADER);
        else if (f.captain) headless(f.group, Key.HERD_CAPTAIN);
        CourageTuning t = CourageTuning.now();
        double n = matters(f);
        lose(f, n * (f.byShot ? t.shotLoses() : t.fallLoses()));
        gain(f, by, n * (f.byShot ? t.shotGains() : t.fallGains()));
    }

    /** The lord or ruler of a side fell among their troops: everyone of theirs loses what those beside a fall do, and the other side takes as much heart. */
    void leaderFell(Fighter f) {
        for (Group g : f.army.groups) headless(g, Key.HERD_LEADER);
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
        f.nerve = Math.min(MOST, f.nerve - n * (n > 0 ? costs(f) : gains(f)) * weighs(f.group.came()) / resists(f));
        empties(f);
    }

    /** What becomes of one who has little courage left, or none: it turns at the next look, and its neighbours after it. */
    private void empties(Fighter f) {
        if (f.breed.is(WayOfLife.STALKER) && !f.slipped && f.nerve <= f.heart * BreedTuning.now(Key.STALKER_SLIPS)) f.slips = true;
        else if (f.nerve > 0) return;
        else if (f.breed.is(WayOfLife.TANK)) f.nerve = 0;
        else if (f.breed.is(WayOfLife.HERD) && f.army.defendsHome) f.nerve = 1;
        else f.breaking = true;
    }

    /** One that slipped away comes back, with its heart in it again. */
    void returns(Fighter f) {
        f.nerve = Math.max(f.nerve, f.heart * BreedTuning.now(Key.STALKER_HEART));
    }

    /** A roar that frightens, and the more so the bigger who roars is beside who hears it. */
    void frighten(Fighter by, double far) {
        for (Group g : by.army.enemy.groups) for (Fighter f : g.standing) if (feels(f) && !f.frightened && f.off(by) < far) {
            f.frightened = true; // once: then it knows that voice
            f.nerve -= BreedTuning.now(Key.ROAR) * costs(f) * Math.max(0.5, Math.min(2, by.bulk() / f.bulk())) / resists(f);
            empties(f);
        }
    }

    /** Somebody came down from the sky or up from the ground beside one. */
    void startle(Fighter f) {
        if (!feels(f) || f.startled) return;
        f.startled = true;
        f.nerve -= BreedTuning.now(Key.STARTLES) * costs(f) / resists(f);
        empties(f);
    }

    /** A pack tires of a fight that goes neither way. */
    private void tires(Army a) {
        a.tired = false;
        if (battle.now() - battle.metAt() < 20 * BreedTuning.now(Key.PACK_EVEN_AFTER) || Math.abs(a.gone() - a.enemy.gone()) > EVEN) return;
        a.tired = true;
        for (Group g : a.groups) if (g.breed().is(WayOfLife.PACK) && g.engaged(battle.now())) for (Fighter f : g.standing) if (feels(f)) {
            f.nerve -= BreedTuning.now(Key.PACK_EVEN) / 5 / resists(f);
            empties(f);
        }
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
        for (Army a : battle.armies) tires(a);
        for (Army a : battle.armies) for (Group g : a.groups) for (Fighter f : List.copyOf(g.standing)) {
            if (f.slips && !f.breaking) { // away while it can, and back when nobody looks
                f.slipped = true;
                f.landsAt = -1;
                f.slipsUntil = battle.now() + (int) (20 * BreedTuning.now(Key.STALKER_BACK));
                g.leaves(f);
                g.slipped.add(f);
                continue;
            }
            f.worn = f.breed.is(WayOfLife.TANK) && f.nerve < f.heart * WORN;
            if (f.breaking) {
                f.runs = true;
                f.landsAt = -1;
                double n = matters(f);
                g.leaves(f);
                lose(f, n * t.routLoses() * (f.breed.is(WayOfLife.HERD) ? BreedTuning.now(Key.HERD_RUNS) : 1));
                f.breaking = false;
                gain(f, null, n * t.routGains());
                battle.ran(g);
            } else if (f.nerve < f.heart / 2 && !(a.tired && f.breed.is(WayOfLife.PACK))) f.nerve = Math.min(f.heart / 2, f.nerve + t.mends() / 5);
        }
    }
}
