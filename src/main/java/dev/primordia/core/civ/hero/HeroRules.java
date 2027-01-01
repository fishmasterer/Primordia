package dev.primordia.core.civ.hero;

import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TalentRules;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.ToDoubleFunction;

/** How heroes learn, what they may choose, how many follow a player, and what they give. Pure. None of the numbers is playtested. */
public final class HeroRules {
    private HeroRules() {}

    /** What a hero can be good at, in the order their page shows it, with {@link Skill#CLAWS} for whichever way they fight. */
    public static final List<Skill> SKILLS = List.of(Skill.LEADING, Skill.CLAWS, Skill.TRADING, Skill.PROVIDING, Skill.HEALING, Skill.SCOUTING,
            Skill.TACTICS, Skill.LOOTING, Skill.BEFRIENDING, Skill.BUILDING);
    /** What a day of steady use teaches, in raw experience. */
    public static final int DAY = 2_400;
    /** What a hero was before they had a name, each of which gave them an attribute and a focus point, as a player's stages do: the body they were born with first. */
    private static final List<String> PAST = List.of("body", "young", "work", "friend");
    /** How many follow somebody nobody has heard of; each rank of their name adds one of each. */
    public static final int KIN = 1, COMPANIONS = 3;
    /** The most a hero's own blows gain against another player's side, unless the two are at war. */
    public static final double PLAYER_DAMAGE = 0.20;
    /** The most troops a party ever has, whatever adds to it. */
    public static final int MOST_TROOPS = 170;
    /** With death turned on, a hero who is knocked out dies this often. */
    public static final double DIES = 0.1;

    // ---- learning ---------------------------------------------------------------------------------------------------

    /** How good a fighter somebody is on a battlefield, as a troop's tier: a foot soldier at first, and one more every 75 of what they fight with. */
    public static int tier(int fighting) {
        return 1 + Math.max(0, Math.min(Skill.TOP, fighting)) / 75;
    }

    /** After something taught a hero this much experience of a skill, by the sums a player learns by. */
    public static Hero learnt(Hero h, Skill s, int experience, long day, double speed) {
        return h.with(SkillRules.learnt(h.sheet(), s, experience, false, day, speed * (1 + gives(h, Boon.LESSONS)) * (h.heart().level() > 0 ? 1 + HeroHeart.KEEN : 1)));
    }

    /**
     * A hero with the points their past gave them, and with all of theirs placed unless their player does that. {@code fights} is how
     * they fight.
     */
    public static Hero grown(Hero h, Skill fights) {
        Sheet s = h.sheet().begun();
        Growth g = s.growth();
        for (String from : PAST) g = g.given(from, from.equals(PAST.getFirst()) ? Optional.of(new Growth.Gift(fights.attribute, fights)) : Optional.empty());
        if (!g.byHand()) g = g.placed(skills(fights), k -> s.value(k) + (k == fights ? 10 : 0));
        return h.with(s.with(g));
    }

    /** Whether {@link #grown} would change anything. */
    public static boolean grows(Hero h) {
        Growth g = h.sheet().growth();
        return g.gifts().isEmpty() || !g.byHand() && (g.spareFocus() > 0 || g.spareAttributes() > 0);
    }

    /** What a hero can learn, with the way they fight. */
    public static List<Skill> skills(Skill fights) {
        return SKILLS.stream().map(s -> s.fights() ? fights : s).toList();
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
        return (int) Math.round(Math.max(0, credits) * 2);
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

    /** How many days whoever waits on a day of the world still stays, that day too. */
    public static int left(long day) {
        return STAYS - Math.floorMod(day, STAYS);
    }

    /** The two skills somebody for hire is known for, the better one first. */
    public static List<Skill> known(Sheet knows) {
        return knows.skills().entrySet().stream().filter(e -> e.getValue() > 0).sorted(Map.Entry.<Skill, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey).toList();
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

    /** What a hero who fights like this may choose from now, the lowest level first: each entry the talents of which one can be had. */
    public static List<List<Talent>> open(Hero h, Skill fights) {
        return TalentRules.open(skills(fights), h::level, true, h.sheet().talents());
    }

    /** The hero with a talent, or empty if it isn't theirs to choose. */
    public static Optional<Hero> choose(Hero h, Skill fights, Talent talent) {
        return TalentRules.choose(h.sheet(), skills(fights), h::level, true, talent).map(h::with);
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
    public static double points(ToDoubleFunction<Skill> of, Boon g) {
        return switch (g) {
            case TROOPS -> Math.floor(of.applyAsDouble(Skill.LEADING) / 4);
            case MORALE -> 0.1 * of.applyAsDouble(Skill.LEADING);
            case DAMAGE -> fights(of).map(s -> SkillRules.damage(s, of.applyAsDouble(s))).orElse(0.0);
            case BLOWS -> SkillRules.blow(of.applyAsDouble(Skill.TACTICS));
            case LOOT -> SkillRules.loot(of.applyAsDouble(Skill.LOOTING));
            case STANDING -> SkillRules.standing(of.applyAsDouble(Skill.BEFRIENDING));
            case MEND -> 0.01 * of.applyAsDouble(Skill.HEALING);
            case RECOVER -> 0.005 * of.applyAsDouble(Skill.HEALING);
            case LOYALTY -> 2 * of.applyAsDouble(Skill.PROVIDING) / Skill.TOP;
            case INCOME -> 0.0005 * of.applyAsDouble(Skill.PROVIDING);
            default -> 0;
        };
    }

    /** The way of fighting somebody knows most of, if they know any: a hero has only one. */
    public static Optional<Skill> fights(ToDoubleFunction<Skill> of) {
        return Skill.FIGHTING.stream().filter(s -> of.applyAsDouble(s) > 0).max(java.util.Comparator.comparingDouble(of::applyAsDouble));
    }

    /** What one hero's skills and talents add to something. */
    public static double gives(Hero h, Boon g) {
        // Their level counts for any way of fighting, but what it adds is that of the one they learnt it in.
        double n = points(s -> s.fights() && h.fights(s) != s ? 0 : h.level(s), g);
        return Math.min(g.most, n + TalentRules.gives(h.sheet().talents(), g));
    }

    /** What those who are with a party add to something: the best of them, never the sum. What is only for themselves or for a place counts for no party. */
    public static double best(Collection<Hero> with, Boon g) {
        return !g.shared() ? 0 : with.stream().mapToDouble(h -> gives(h, g)).max().orElse(0);
    }

    /** The troops a party may have, with those who go with it. */
    public static int troops(int most, Collection<Hero> with) {
        return troops(most, best(with, Boon.TROOPS));
    }

    /** The same, when the best of those with it adds so many. */
    public static int troops(int most, double more) {
        return Math.max(most, Math.min(MOST_TROOPS, most + (int) more));
    }

    /** What a hero's blow does more: less against another player's side in peace. */
    public static double damage(Hero h, boolean spares) {
        return damage(gives(h, Boon.DAMAGE), spares);
    }

    /** The same for so much more. */
    public static double damage(double n, boolean spares) {
        return spares ? Math.min(PLAYER_DAMAGE, n) : n;
    }
}
