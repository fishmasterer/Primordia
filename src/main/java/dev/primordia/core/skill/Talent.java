package dev.primordia.core.skill;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What a player or a hero may choose as a skill grows (docs/skills.md, "Talents"): one of two at 50, 100, 150, 200 and 250, and one more at
 * 300. Each is one {@link Boon} and one number, and never code of its own. A choice stands for good. The first of two is for whoever takes
 * it, and the second for their people.
 */
public enum Talent {
    BOLD_START(Skill.LEADING, 50, Boon.EDGE, 0.05),
    DAILY_DRILL(Skill.LEADING, 50, Boon.DRILL, 2),
    KIND_JAILER(Skill.LEADING, 100, Boon.WILLING, 0.50),
    STAND_FIRM(Skill.LEADING, 100, Boon.MORALE, 5),
    FIRST_IN_LINE(Skill.LEADING, 150, Boon.GUARD, 0.05),
    MORE_TENTS(Skill.LEADING, 150, Boon.TROOPS, 8),
    SHARED_LESSONS(Skill.LEADING, 200, Boon.LESSONS, 0.10),
    DRILLMASTER(Skill.LEADING, 200, Boon.LEARN, 0.20),
    BELOVED(Skill.LEADING, 250, Boon.MORALE, 10),
    GREAT_CAMP(Skill.LEADING, 250, Boon.TROOPS, 16),
    BORN_LEADER(Skill.LEADING, 300, Boon.TROOPS, 30),

    HARD_HITTER(Skill.CLAWS, 150, Boon.DAMAGE, 0.15),
    THICK_HIDE(Skill.CLAWS, 150, Boon.HEALTH, 0.15),
    CHAMPION(Skill.CLAWS, 250, Boon.DAMAGE, 0.25),
    UNBROKEN(Skill.CLAWS, 250, Boon.HEALTH, 0.25),

    GOOD_CUSTOMER(Skill.TRADING, 50, Boon.BUY, 0.10),
    FAIR_WAGES(Skill.TRADING, 50, Boon.WAGES, 0.05),
    SECOND_SHOP(Skill.TRADING, 100, Boon.WORKSHOPS, 1),
    TRADE_WINDS(Skill.TRADING, 100, Boon.CARAVAN, 0.15),
    SELLER(Skill.TRADING, 150, Boon.SELL, 0.05),
    HAGGLER(Skill.TRADING, 150, Boon.HIRE, 0.10),
    SHOP_KEEPER(Skill.TRADING, 200, Boon.WORKS, 0.25),
    QUIET_DEALS(Skill.TRADING, 200, Boon.WAGES, 0.10),
    MERCHANT(Skill.TRADING, 250, Boon.SELL, 0.10),
    PAYMASTER(Skill.TRADING, 250, Boon.HIRE, 0.15),
    KNOWN_EVERYWHERE(Skill.TRADING, 300, Boon.BUY, 0.30),

    HEARTY_EATER(Skill.PROVIDING, 50, Boon.FEAST, 0.20),
    CAREFUL_PACKER(Skill.PROVIDING, 50, Boon.FOOD, 0.10),
    GREEN_FINGERS(Skill.PROVIDING, 100, Boon.CROPS, 0.10),
    PLAIN_LIVING(Skill.PROVIDING, 100, Boon.WAGES, 0.05),
    BOOKKEEPER(Skill.PROVIDING, 150, Boon.INCOME, 0.10),
    FAIR_HAND(Skill.PROVIDING, 150, Boon.LOYALTY, 1),
    HARVEST_HOME(Skill.PROVIDING, 200, Boon.CROPS, 0.15),
    FIELD_KITCHEN(Skill.PROVIDING, 200, Boon.FOOD, 0.15),
    MONEYMAKER(Skill.PROVIDING, 250, Boon.INCOME, 0.20),
    PEACEKEEPER(Skill.PROVIDING, 250, Boon.LOYALTY, 2),
    WELL_KEPT(Skill.PROVIDING, 300, Boon.WAGES, 0.20),

    QUICK_HEALER(Skill.HEALING, 50, Boon.HEAL, 0.15),
    CLEAN_BANDAGES(Skill.HEALING, 50, Boon.MEND, 0.10),
    GOOD_HEALTH(Skill.HEALING, 100, Boon.HEALTH, 0.05),
    HEALERS_TENT(Skill.HEALING, 100, Boon.MEND, 0.15),
    QUICK_RETURN(Skill.HEALING, 150, Boon.RECOVER, 1),
    WOUND_BINDER(Skill.HEALING, 150, Boon.MEND, 0.10),
    STRONG_BLOOD(Skill.HEALING, 200, Boon.HEAL, 0.25),
    SOFT_BEDS(Skill.HEALING, 200, Boon.RECOVER, 0.50),
    LIFESAVER(Skill.HEALING, 250, Boon.SPARE, 0.25),
    FIELD_HEALER(Skill.HEALING, 250, Boon.MEND, 0.20),
    MASTER_HEALER(Skill.HEALING, 300, Boon.MEND, 0.50),

    STRONG_PICKS(Skill.BUILDING, 50, Boon.DIG, 0.03),
    ROPES_AND_POLES(Skill.BUILDING, 50, Boon.ENGINES, 0.10),
    LONG_ARMS(Skill.BUILDING, 100, Boon.REACH, 0.50),
    GOOD_CARPENTERS(Skill.BUILDING, 100, Boon.BUILD, 0.12),
    DEEP_DIGGER(Skill.BUILDING, 150, Boon.DIG, 0.05),
    HEAVY_STONES(Skill.BUILDING, 150, Boon.WALLS, 0.25),
    SURE_FOOTING(Skill.BUILDING, 200, Boon.FALL, 0.25),
    BIG_CREWS(Skill.BUILDING, 200, Boon.BUILD, 0.18),
    HIGH_SCAFFOLDS(Skill.BUILDING, 250, Boon.REACH, 1),
    ENGINE_MAKER(Skill.BUILDING, 250, Boon.ENGINES, 0.25),
    MASTER_BUILDER(Skill.BUILDING, 300, Boon.BUILD, 0.30),

    PATHFINDER(Skill.SCOUTING, 150, Boon.PACE, 0.05),
    KEEN_EYES(Skill.SCOUTING, 150, Boon.SIGHT, 16),
    TRAILBLAZER(Skill.SCOUTING, 250, Boon.PACE, 0.10),
    FAR_SIGHT(Skill.SCOUTING, 250, Boon.SIGHT, 16);

    /** The levels of a skill at which there is something to choose. */
    public static final List<Integer> LEVELS = List.of(50, 100, 150, 200, 250, 300);

    /** What it is a talent of. A hero who is good at any of the three ways of fighting may have those of {@link Skill#CLAWS}. */
    public final Skill skill;
    /** The level of the skill it is offered at. */
    public final int at;
    public final Boon gives;
    public final double amount;

    Talent(Skill skill, int at, Boon gives, double amount) {
        this.skill = skill;
        this.at = at;
        this.gives = gives;
        this.amount = amount;
    }

    /** What it is saved as, and its key in the lang file. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Talent> byId(String id) {
        for (Talent p : values()) if (p.id().equals(id)) return Optional.of(p);
        return Optional.empty();
    }

    /** What a skill offers at a level: two, or one at the top, or none where it has none yet. */
    public static List<Talent> offers(Skill skill, int at) {
        Skill of = skill.fights() ? Skill.CLAWS : skill;
        return Arrays.stream(values()).filter(p -> p.skill == of && p.at == at).toList();
    }
}
