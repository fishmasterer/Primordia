package dev.primordia.core.civ.hero;

import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.ToDoubleFunction;

/** How heroes learn, what they may choose, how many follow a player, and what they give. Pure. None of the numbers is playtested. */
public final class HeroRules {
    private HeroRules() {}

    /** What a hero can be good at so far, in the order their page shows it, with {@link Skill#CLAWS} for whichever way they fight. */
    public static final List<Skill> SKILLS = List.of(Skill.LEADING, Skill.CLAWS, Skill.TRADING, Skill.PROVIDING, Skill.HEALING, Skill.SCOUTING);
    /** The levels at which a skill offers a choice. */
    public static final List<Integer> CHOICES = List.of(150, 250);
    /** The experience a third of a skill's level takes is this times its square. */
    private static final int STEEP = 5;
    /** What a day of steady use teaches, and the most a day teaches: 150 takes about 12 such days and 300 about 50. */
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

    /** The experience it takes in all to bring a skill this far. */
    public static double experience(double value) {
        return STEEP * value * value / 9;
    }

    /** How far a skill comes with so much more experience. */
    public static double after(double value, double experience) {
        return Math.min(Skill.TOP, 3 * Math.sqrt((experience(value) + Math.max(0, experience)) / STEEP));
    }

    /** How good a fighter somebody is on a battlefield, as a troop's tier: a foot soldier at first, and one more every 75 of what they fight with. */
    public static int tier(int fighting) {
        return 1 + Math.max(0, Math.min(Skill.TOP, fighting)) / 75;
    }

    /** How much of what was just done still teaches today, after so much already did. */
    public static int learns(int experience, int today) {
        return Math.max(0, Math.min(experience, MOST_A_DAY - today));
    }

    /** After something taught a hero this much experience of a skill on a day, which may teach no more of it. */
    public static Hero learnt(Hero h, Skill s, int experience, long day) {
        int n = learns(experience, h.sheet().today().of(s, day));
        return n == 0 || h.sheet().value(s) >= Skill.TOP ? h : h.with(h.sheet().learnt(s, after(h.sheet().value(s), n), n, day));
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

    /** What somebody for hire has already learnt: two skills they are known for. {@code body} is the way of fighting theirs is made for. */
    public static Sheet wanderer(long seed, Skill body) {
        SplittableRandom r = new SplittableRandom(seed);
        int first = r.nextInt(SKILLS.size()), second = (first + 1 + r.nextInt(SKILLS.size() - 1)) % SKILLS.size();
        Skill one = SKILLS.get(first), other = SKILLS.get(second);
        return Sheet.NONE.with(one.fights() ? body : one, 3 * (20 + r.nextInt(16))).with(other.fights() ? body : other, 3 * (10 + r.nextInt(11)));
    }

    /** What hiring them costs, before the world's money scale. */
    public static int price(Sheet knows) {
        return 200 + (int) (5 * knows.skills().values().stream().mapToDouble(v -> v).sum() / 3);
    }

    /** What more is paid for goods sold: never for the part that was bought in the same city that day, or buying and selling back would pay. */
    public static int bonus(long gets, long bought, double share) {
        return (int) Math.floor(Math.max(0, gets - bought) * share);
    }

    // ---- choices ----------------------------------------------------------------------------------------------------

    /** What a hero may choose from now, the lowest level first: each entry two perks of which one can be had. */
    public static List<List<HeroPerk>> open(Hero h) {
        List<List<HeroPerk>> out = new ArrayList<>();
        for (int at : CHOICES) for (Skill s : SKILLS) {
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

    /** What the points of somebody's skills add to something, before any talent: the same for a player as for a hero (docs/skills.md). */
    public static double points(ToDoubleFunction<Skill> of, HeroGift g) {
        return switch (g) {
            case TROOPS -> Math.floor(of.applyAsDouble(Skill.LEADING) / 4);
            case MORALE -> 0.1 * of.applyAsDouble(Skill.LEADING);
            case DAMAGE -> Skill.FIGHTING.stream().mapToDouble(s -> SkillRules.damage(s, of.applyAsDouble(s))).max().orElse(0);
            case MEND -> 0.01 * of.applyAsDouble(Skill.HEALING);
            case RECOVER -> 0.005 * of.applyAsDouble(Skill.HEALING);
            case LOYALTY -> 2 * of.applyAsDouble(Skill.PROVIDING) / Skill.TOP;
            case INCOME -> 0.0005 * of.applyAsDouble(Skill.PROVIDING);
            case PACE -> 0.10 * of.applyAsDouble(Skill.SCOUTING) / Skill.TOP;
            default -> 0;
        };
    }

    /** What one hero's skills and perks add to something. */
    public static double gives(Hero h, HeroGift g) {
        double n = points(h::level, g);
        for (HeroPerk p : h.perks()) if (p.gives == g) n += p.amount;
        return Math.min(g.most, n);
    }

    /** What those who are with a party add to something: the best of them, never the sum. What a governor gives counts for no party. */
    public static double best(Collection<Hero> with, HeroGift g) {
        return g.governs() ? 0 : with.stream().mapToDouble(h -> gives(h, g)).max().orElse(0);
    }

    /** The troops a party may have, with those who go with it. */
    public static int troops(int most, Collection<Hero> with) {
        return troops(most, best(with, HeroGift.TROOPS));
    }

    /** The same, when the best of those with it adds so many. */
    public static int troops(int most, double more) {
        return Math.max(most, Math.min(MOST_TROOPS, most + (int) more));
    }

    /** What a hero's blow does more: less against another player's side in peace. */
    public static double damage(Hero h, boolean spares) {
        double n = gives(h, HeroGift.DAMAGE);
        return spares ? Math.min(PLAYER_DAMAGE, n) : n;
    }
}
