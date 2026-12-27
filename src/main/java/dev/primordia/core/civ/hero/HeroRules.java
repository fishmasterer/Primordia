package dev.primordia.core.civ.hero;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;

/** How heroes learn, what they may choose, how many follow a player, and what they give. Pure. None of the numbers is playtested. */
public final class HeroRules {
    private HeroRules() {}

    /** The best a skill gets, and the levels at which it offers a choice. */
    public static final int TOP = 100;
    public static final List<Integer> CHOICES = List.of(50, 100);
    /** Points for a level are this times its square. */
    private static final int STEEP = 5;
    public static final int MOST_POINTS = STEEP * TOP * TOP;
    /** What a day of steady use teaches, and the most a day teaches: 50 takes about 12 such days and 100 about 50. */
    public static final int DAY = 1_000, MOST_A_DAY = 1_500;
    /** How many follow somebody nobody has heard of; each rank of their name adds one of each. */
    public static final int KIN = 1, COMPANIONS = 3;
    /** The most a hero's own blows gain against another player's side, unless the two are at war. */
    public static final double PLAYER_DAMAGE = 0.20;
    /** The most troops a party ever has, whatever adds to it. */
    public static final int MOST_TROOPS = 170;
    /** With death turned on, a hero who is knocked out dies this often. */
    public static final double DIES = 0.1;

    // ---- learning ---------------------------------------------------------------------------------------------------

    public static int level(int points) {
        return (int) Math.min(TOP, Math.sqrt(Math.max(0, points) / (double) STEEP));
    }

    /** How good a fighter somebody of this Fighting is on a battlefield, as a troop's tier: a foot soldier at first, and one more every 25. */
    public static int tier(int fighting) {
        return 1 + Math.max(0, Math.min(TOP, fighting)) / 25;
    }

    /** The points at which a level is reached. */
    public static int pointsFor(int level) {
        return STEEP * level * level;
    }

    /** How far it is from one level to the next, 0 to 1. */
    public static double progress(int points) {
        int at = level(points);
        return at >= TOP ? 1 : (points - pointsFor(at)) / (double) (pointsFor(at + 1) - pointsFor(at));
    }

    /** How much of what was just done still teaches today, after so much already did. */
    public static int learns(int points, int today) {
        return Math.max(0, Math.min(points, MOST_A_DAY - today));
    }

    /** What a blow teaches: for the health it really took. */
    public static int blow(double damage) {
        return (int) Math.round(5 * Math.max(0, damage));
    }

    /** What a day at the head of so many troops teaches. */
    public static int led(int troops) {
        return DAY * Math.min(troops, 16) / 16;
    }

    /** What a day's care for so many hurt teaches. */
    public static int healed(int hurt) {
        return Math.min(DAY, 150 * hurt);
    }

    /** What so many blocks on the road teach. */
    public static int walked(double blocks) {
        return (int) Math.round(blocks / 2);
    }

    /** What a trade over this many credits, before the world's money scale, teaches. */
    public static int traded(double credits) {
        return (int) Math.round(Math.max(0, credits) / 2);
    }

    // ---- for hire ---------------------------------------------------------------------------------------------------

    /** What one who was hired is paid a day, and the dawns without after which they leave. */
    public static final int PAY = 20, PATIENCE = 3;
    /** How many days somebody waits at a city's Playhouse before another comes. */
    public static final int STAYS = 7;

    /** Which of those stays a day of the world is in. */
    public static long time(long day) {
        return Math.floorDiv(day, STAYS);
    }

    /** What somebody for hire has already learnt: two skills they are known for. */
    public static Map<HeroSkill, Integer> wanderer(long seed) {
        SplittableRandom r = new SplittableRandom(seed);
        HeroSkill[] all = HeroSkill.values();
        int first = r.nextInt(all.length), second = (first + 1 + r.nextInt(all.length - 1)) % all.length;
        Map<HeroSkill, Integer> out = new EnumMap<>(HeroSkill.class);
        out.put(all[first], pointsFor(20 + r.nextInt(16)));
        out.put(all[second], pointsFor(10 + r.nextInt(11)));
        return out;
    }

    /** What hiring them costs, before the world's money scale. */
    public static int price(Map<HeroSkill, Integer> points) {
        return 200 + 5 * points.values().stream().mapToInt(HeroRules::level).sum();
    }

    /** What more is paid for goods sold: never for the part that was bought in the same city that day, or buying and selling back would pay. */
    public static int bonus(long gets, long bought, double share) {
        return (int) Math.floor(Math.max(0, gets - bought) * share);
    }

    // ---- choices ----------------------------------------------------------------------------------------------------

    /** What a hero may choose from now, the lowest level first: each entry two perks of which one can be had. */
    public static List<List<HeroPerk>> open(Hero h) {
        List<List<HeroPerk>> out = new ArrayList<>();
        for (int at : CHOICES) for (HeroSkill s : HeroSkill.values()) {
            List<HeroPerk> pair = HeroPerk.pair(s, at);
            if (h.level(s) >= at && pair.stream().noneMatch(h.perks()::contains)) out.add(pair);
        }
        return out;
    }

    /** The hero with a perk, or empty if it isn't theirs to choose. */
    public static Optional<Hero> choose(Hero h, HeroPerk perk) {
        return open(h).stream().anyMatch(p -> p.contains(perk)) ? Optional.of(h.withPerk(perk)) : Optional.empty();
    }

    // ---- how many ---------------------------------------------------------------------------------------------------

    /** How many of a kind may follow a player whose name has this rank. */
    public static int most(Hero.Kind kind, int rank) {
        return (kind == Hero.Kind.KIN ? KIN : COMPANIONS) + Math.max(0, rank);
    }

    /** How many more may. */
    public static int room(Collection<Hero> own, Hero.Kind kind, int rank) {
        return Math.max(0, most(kind, rank) - (int) own.stream().filter(h -> h.kind() == kind).count());
    }

    // ---- what they give ---------------------------------------------------------------------------------------------

    /** What one hero's skills and perks add to something. */
    public static double gives(Hero h, HeroGift g) {
        double n = 0;
        for (HeroSkill s : HeroSkill.values()) if (s.gives == g) n += s.atTop * h.level(s) / TOP;
        for (HeroPerk p : h.perks()) if (p.gives == g) n += p.amount;
        return Math.min(g.most, n);
    }

    /** What those who are with a party add to something: the best of them, never the sum. What a governor gives counts for no party. */
    public static double best(Collection<Hero> with, HeroGift g) {
        return g.governs() ? 0 : with.stream().mapToDouble(h -> gives(h, g)).max().orElse(0);
    }

    /** The troops a party may have, with those who go with it. */
    public static int troops(int most, Collection<Hero> with) {
        return Math.max(most, Math.min(MOST_TROOPS, most + (int) best(with, HeroGift.TROOPS)));
    }

    /** What a hero's blow does more: less against another player's side in peace. */
    public static double damage(Hero h, boolean spares) {
        double n = gives(h, HeroGift.DAMAGE);
        return spares ? Math.min(PLAYER_DAMAGE, n) : n;
    }
}
