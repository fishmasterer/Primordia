package dev.primordia.core.battle;

import dev.primordia.core.battle.BreedTuning.Key;
import dev.primordia.core.people.WayOfLife;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Courage in an assault on a city (docs/sieges.md, "Courage"): the sums of {@link Fear}, for soldiers who are no {@link Fighter}s of a
 * {@link Battle}. Everyone feels it for himself; whoever shares a way in with one who falls or runs feels it with those close by. A fall
 * weighs by the size of the whole side, since only a few hold each way in. How its people lives decides how each of them holds, as on a
 * battlefield ({@link Breed}): a city's own are at home, so a herd of them never runs. Pure: the caller says where everybody is, once a second.
 */
public final class Nerves {
    /** A hero feels everything by so much less than a soldier of the same tier. */
    private static final double HERO = 1.5;
    /** What is lost weighs so much more here than on a battlefield: with a tenth of a side at each way in, few see any one fall. */
    private static final double LOSS = 1.5;
    /** What a party or a garrison has when nothing is wrong, and how much of what it has more or less each of them feels. */
    private static final double MORALE = 50, OF_MORALE = 0.5;

    /** How near what the two sides have lost is, as shares, for an assault to be even, and how near a foe is for one to be fighting him. */
    private static final double EVEN = 0.1, FIGHTS = 6;
    /** Within how many blocks a friend stands shoulder to shoulder, or a foe pins one with wings; and under how much of its courage a tank is worn down. */
    private static final double BESIDE = 3, WORN = 0.45;

    /** One who can lose heart. */
    public static final class Soldier {
        public final UUID id;
        public final boolean attacks;
        final int tier;
        final boolean hero;
        final Breed breed;
        double nerve, heart, x, y, z;
        String way = "";
        boolean breaks, runs, earth, wet, roofed;

        private Soldier(UUID id, boolean attacks, int tier, boolean hero, Breed breed) {
            this.id = id;
            this.attacks = attacks;
            this.tier = tier;
            this.hero = hero;
            this.breed = breed;
        }

        public boolean runs() {
            return runs;
        }

        public double nerve() {
            return nerve;
        }

        /** A tank that has lost heart stays, but hits less hard. */
        public boolean worn() {
            return breed.is(WayOfLife.TANK) && nerve < heart * WORN;
        }

        private double off(Soldier o) {
            return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z));
        }

        private double matters() {
            return Fear.matters(tier, false, hero, false);
        }
    }

    private final SplittableRandom luck;
    private final Map<UUID, Soldier> all = new LinkedHashMap<>();
    /** How many came to each side, those who wait counted, how many of them are gone, and what the balance of the two gives each at the start. */
    private final int[] came = new int[2], gone = new int[2];
    private final double[] odds = new double[2];
    private Hour hour = Hour.DAY;
    /** Seconds since the first one fell, or -1. */
    private int blood = -1;

    /**
     * @param attackers how many attack and {@code defenders} how many defend, all who wait counted, and what each side is worth
     */
    public Nerves(long seed, int attackers, double attack, int defenders, double defend) {
        luck = new SplittableRandom(seed);
        came[0] = Math.max(1, attackers);
        came[1] = Math.max(1, defenders);
        double sum = attack + defend;
        odds[0] = sum <= 0 ? 0 : (2 * attack / sum - 1) * Fear.BALANCE;
        odds[1] = -odds[0];
    }

    /** Somebody steps into the fight. */
    public Soldier join(UUID id, boolean attacks, int tier, boolean hero, double morale) {
        return join(id, attacks, tier, hero, morale, Breed.NONE);
    }

    /** The same for one of a people. */
    public Soldier join(UUID id, boolean attacks, int tier, boolean hero, double morale, Breed breed) {
        Soldier s = new Soldier(id, attacks, tier, hero, breed);
        CourageTuning t = CourageTuning.now();
        s.nerve = s.heart = Fear.held(t.start() + luck.nextDouble() * t.luck() + (morale - MORALE) * OF_MORALE + odds[side(s)]);
        all.put(id, s);
        return s;
    }

    /** More came to a side than it began with: friends who joined it. */
    public void more(boolean attacks, int n) {
        came[attacks ? 0 : 1] += Math.max(0, n);
    }

    public Soldier of(UUID id) {
        return all.get(id);
    }

    /** Where one is now, and the way in they share with others. */
    public void at(UUID id, String way, double x, double y, double z) {
        Soldier s = all.get(id);
        if (s == null) return;
        s.way = way == null ? "" : way;
        s.x = x;
        s.y = y;
        s.z = z;
    }

    /** What is under and over one: earth, water, a roof or a tree. */
    public void under(UUID id, boolean earth, boolean wet, boolean roofed) {
        Soldier s = all.get(id);
        if (s == null) return;
        s.earth = earth;
        s.wet = wet;
        s.roofed = roofed;
    }

    /** The hour it is now. */
    public void hour(Hour h) {
        hour = h;
    }

    /** Somebody left the fight without falling: they are put away, or have got to where they ran. */
    public void left(UUID id) {
        all.remove(id);
    }

    /** Somebody fell. One who was running counts again. */
    public void fell(UUID id, UUID by, boolean shot) {
        Soldier s = all.remove(id);
        if (s == null) return;
        if (!s.runs) gone[side(s)]++;
        blood = Math.max(0, blood);
        CourageTuning t = CourageTuning.now();
        double n = s.matters();
        lose(s, n * (shot ? t.shotLoses() : t.fallLoses()));
        gain(s, by == null ? null : all.get(by), n * (shot ? t.shotGains() : t.fallGains()));
    }

    /** Heart given to a whole side, a bell or a horn, or taken from it if it is less than nothing. */
    public void hearten(boolean attacks, double heart) {
        for (Soldier s : all.values()) if (s.attacks == attacks && !s.runs) {
            s.nerve = Math.min(Fear.MOST, s.nerve + heart / resists(s));
            s.breaks &= s.nerve <= 0;
            if (heart < 0) empties(s);
        }
    }

    /** One second. Returns who has turned to run in it. */
    public List<Soldier> second() {
        CourageTuning t = CourageTuning.now();
        List<Soldier> out = new ArrayList<>();
        if (blood >= 0) blood++;
        boolean tired = blood > BreedTuning.now(Key.PACK_EVEN_AFTER) && Math.abs(share(0) - share(1)) <= EVEN;
        for (Soldier s : List.copyOf(all.values())) {
            if (s.runs) continue;
            boolean tires = tired && s.breed.is(WayOfLife.PACK) && beside(s, !s.attacks, FIGHTS, 1);
            if (tires && !s.breaks) {
                s.nerve -= BreedTuning.now(Key.PACK_EVEN) / resists(s);
                empties(s);
            }
            if (s.breaks) {
                s.runs = true;
                s.breaks = false;
                gone[side(s)]++;
                out.add(s);
                lose(s, s.matters() * t.routLoses() * (s.breed.is(WayOfLife.HERD) ? BreedTuning.now(Key.HERD_RUNS) : 1));
                gain(s, null, s.matters() * t.routGains());
            } else if (!tires && s.nerve < s.heart / 2) s.nerve = Math.min(s.heart / 2, s.nerve + t.mends());
        }
        return out;
    }

    private double share(int side) {
        return Math.min(1, gone[side] / (double) came[side]);
    }

    private static int side(Soldier s) {
        return s.attacks ? 0 : 1;
    }

    private static double resists(Soldier s) {
        return Fear.resists(s.tier) * (s.hero ? HERO : 1);
    }

    private void lose(Soldier f, double n) {
        double more = 1 + CourageTuning.now().gone() * share(side(f));
        List<Soldier> who = new ArrayList<>();
        near(f, f.attacks, who);
        if (!f.way.isEmpty()) some(all.values().stream().filter(o -> o.attacks == f.attacks && o.way.equals(f.way)).toList(), who);
        for (Soldier o : who) shake(o, n * more * LOSS);
    }

    private void gain(Soldier f, Soldier by, double n) {
        List<Soldier> who = new ArrayList<>();
        if (by != null && by.attacks != f.attacks && !by.runs) who.add(by);
        near(f, !f.attacks, who);
        if (by != null && by.attacks != f.attacks && !by.way.isEmpty()) some(all.values().stream().filter(o -> o.attacks == by.attacks && o.way.equals(by.way)).toList(), who);
        for (Soldier o : who) shake(o, -n);
    }

    private void near(Soldier at, boolean attacks, List<Soldier> who) {
        double far = CourageTuning.now().near();
        some(all.values().stream().filter(o -> o != at && o.attacks == attacks && o.off(at) <= far).toList(), who);
    }

    private void some(Collection<Soldier> of, List<Soldier> who) {
        int most = (int) Math.round(CourageTuning.now().sees());
        List<Soldier> left = new ArrayList<>(of);
        left.removeIf(o -> o.runs || who.contains(o));
        while (who.size() < most && !left.isEmpty()) who.add(left.remove(luck.nextInt(left.size())));
    }

    private void shake(Soldier s, double n) {
        s.nerve = Math.min(Fear.MOST, s.nerve - n * (n > 0 ? costs(s) : gains(s)) * Fear.weighs(came[side(s)]) / resists(s));
        empties(s);
    }

    /** What becomes of one with no courage left: a tank never runs, nor does a herd that is at home. */
    private static void empties(Soldier s) {
        if (s.nerve > 0) return;
        if (s.breed.is(WayOfLife.TANK)) s.nerve = 0;
        else if (s.breed.is(WayOfLife.HERD) && !s.attacks) s.nerve = 1;
        else s.breaks = true;
    }

    /** What a loss costs this one of what it would anybody, as {@link Fear} has it on a battlefield. */
    private double costs(Soldier s) {
        if (!s.breed.known()) return 1;
        Key way = switch (s.breed.way()) {
            case HERD -> beside(s, s.attacks, BESIDE, 3) ? Key.HERD_CLOSE : Key.HERD_ALONE;
            case STALKER -> blood <= BreedTuning.now(Key.STALKER_LASTS) ? Key.STALKER_SURPRISE : Key.STALKER_LATER;
            case WING -> s.roofed || beside(s, !s.attacks, BESIDE, 2) ? Key.WING_PINNED : Key.WING_FREE;
            case BURROWER -> s.earth && !s.wet ? Key.BURROWER_EARTH : Key.BURROWER_STONE;
            case SCHOOL -> s.wet ? Key.SCHOOL_WATER : Key.SCHOOL_DRY;
            case SCAVENGER -> share(side(s)) > share(1 - side(s)) ? Key.SCAVENGER_BEHIND : null;
            case PACK, TANK -> null;
        };
        return (1 + BreedTuning.now(Key.WARY_OFF) * hour.off(s.breed.waking())) * (way == null ? 1 : BreedTuning.now(way));
    }

    private double gains(Soldier s) {
        return s.breed.is(WayOfLife.PACK) ? BreedTuning.now(Key.PACK_GAINS) : s.breed.is(WayOfLife.SCAVENGER) && share(side(s)) < share(1 - side(s)) ? BreedTuning.now(Key.SCAVENGER_AHEAD) : 1;
    }

    /** Whether at least so many of a side who still fight are so near one. */
    private boolean beside(Soldier s, boolean attacks, double far, int many) {
        int n = 0;
        for (Soldier o : all.values()) if (o != s && o.attacks == attacks && !o.runs && o.off(s) < far && ++n == many) return true;
        return false;
    }
}
