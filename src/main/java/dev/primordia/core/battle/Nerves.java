package dev.primordia.core.battle;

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
 * weighs by the size of the whole side, since only a few hold each way in. Pure: the caller says where everybody is, once a second.
 */
public final class Nerves {
    /** A hero feels everything by so much less than a soldier of the same tier. */
    private static final double HERO = 1.5;
    /** What is lost weighs so much more here than on a battlefield: with a tenth of a side at each way in, few see any one fall. */
    private static final double LOSS = 1.5;
    /** What a party or a garrison has when nothing is wrong, and how much of what it has more or less each of them feels. */
    private static final double MORALE = 50, OF_MORALE = 0.5;

    /** One who can lose heart. */
    public static final class Soldier {
        public final UUID id;
        public final boolean attacks;
        final int tier;
        final boolean hero;
        double nerve, heart, x, y, z;
        String way = "";
        boolean breaks, runs;

        private Soldier(UUID id, boolean attacks, int tier, boolean hero) {
            this.id = id;
            this.attacks = attacks;
            this.tier = tier;
            this.hero = hero;
        }

        public boolean runs() {
            return runs;
        }

        public double nerve() {
            return nerve;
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
        Soldier s = new Soldier(id, attacks, tier, hero);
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

    /** Somebody left the fight without falling: they are put away, or have got to where they ran. */
    public void left(UUID id) {
        all.remove(id);
    }

    /** Somebody fell. One who was running counts again. */
    public void fell(UUID id, UUID by, boolean shot) {
        Soldier s = all.remove(id);
        if (s == null) return;
        if (!s.runs) gone[side(s)]++;
        CourageTuning t = CourageTuning.now();
        double n = s.matters();
        lose(s, n * (shot ? t.shotLoses() : t.fallLoses()));
        gain(s, by == null ? null : all.get(by), n * (shot ? t.shotGains() : t.fallGains()));
    }

    /** Heart given to a whole side: a bell, a horn. */
    public void hearten(boolean attacks, double heart) {
        for (Soldier s : all.values()) if (s.attacks == attacks && !s.runs) {
            s.nerve = Math.min(Fear.MOST, s.nerve + heart / resists(s));
            s.breaks &= s.nerve <= 0;
        }
    }

    /** One second. Returns who has turned to run in it. */
    public List<Soldier> second() {
        CourageTuning t = CourageTuning.now();
        List<Soldier> out = new ArrayList<>();
        for (Soldier s : List.copyOf(all.values())) {
            if (s.runs) continue;
            if (s.breaks) {
                s.runs = true;
                s.breaks = false;
                gone[side(s)]++;
                out.add(s);
                lose(s, s.matters() * t.routLoses());
                gain(s, null, s.matters() * t.routGains());
            } else if (s.nerve < s.heart / 2) s.nerve = Math.min(s.heart / 2, s.nerve + t.mends());
        }
        return out;
    }

    private static int side(Soldier s) {
        return s.attacks ? 0 : 1;
    }

    private static double resists(Soldier s) {
        return Fear.resists(s.tier) * (s.hero ? HERO : 1);
    }

    private void lose(Soldier f, double n) {
        double more = 1 + CourageTuning.now().gone() * Math.min(1, gone[side(f)] / (double) came[side(f)]);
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
        s.nerve = Math.min(Fear.MOST, s.nerve - n * Fear.weighs(came[side(s)]) / resists(s));
        if (s.nerve <= 0) s.breaks = true;
    }
}
