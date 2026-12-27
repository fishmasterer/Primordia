package dev.primordia.core.civ.hero;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** One of the two things a hero may choose at 50 and at 100 in a skill. A choice stands for good. */
public enum HeroPerk {
    MORE_TENTS(HeroSkill.LEADING, 50, HeroGift.TROOPS, 8),
    DRILLMASTER(HeroSkill.LEADING, 50, HeroGift.LEARN, 0.20),
    GREAT_CAMP(HeroSkill.LEADING, 100, HeroGift.TROOPS, 16),
    BELOVED(HeroSkill.LEADING, 100, HeroGift.MORALE, 10),

    HARD_HITTER(HeroSkill.FIGHTING, 50, HeroGift.DAMAGE, 0.15),
    THICK_HIDE(HeroSkill.FIGHTING, 50, HeroGift.HEALTH, 0.15),
    CHAMPION(HeroSkill.FIGHTING, 100, HeroGift.DAMAGE, 0.25),
    UNBROKEN(HeroSkill.FIGHTING, 100, HeroGift.HEALTH, 0.25),

    HAGGLER(HeroSkill.TRADING, 50, HeroGift.HIRE, 0.10),
    SELLER(HeroSkill.TRADING, 50, HeroGift.SELL, 0.05),
    PAYMASTER(HeroSkill.TRADING, 100, HeroGift.HIRE, 0.15),
    MERCHANT(HeroSkill.TRADING, 100, HeroGift.SELL, 0.10),

    FAIR_HAND(HeroSkill.GOVERNING, 50, HeroGift.LOYALTY, 1),
    BOOKKEEPER(HeroSkill.GOVERNING, 50, HeroGift.INCOME, 0.10),
    PEACEKEEPER(HeroSkill.GOVERNING, 100, HeroGift.LOYALTY, 2),
    MONEYMAKER(HeroSkill.GOVERNING, 100, HeroGift.INCOME, 0.20),

    WOUND_BINDER(HeroSkill.HEALING, 50, HeroGift.MEND, 0.10),
    QUICK_RETURN(HeroSkill.HEALING, 50, HeroGift.RECOVER, 1),
    FIELD_HEALER(HeroSkill.HEALING, 100, HeroGift.MEND, 0.20),
    LIFESAVER(HeroSkill.HEALING, 100, HeroGift.SPARE, 0.25),

    PATHFINDER(HeroSkill.SCOUTING, 50, HeroGift.PACE, 0.05),
    KEEN_EYES(HeroSkill.SCOUTING, 50, HeroGift.SIGHT, 16),
    TRAILBLAZER(HeroSkill.SCOUTING, 100, HeroGift.PACE, 0.10),
    FAR_SIGHT(HeroSkill.SCOUTING, 100, HeroGift.SIGHT, 16);

    public final HeroSkill skill;
    /** The level of the skill it is offered at. */
    public final int at;
    public final HeroGift gives;
    public final double amount;

    HeroPerk(HeroSkill skill, int at, HeroGift gives, double amount) {
        this.skill = skill;
        this.at = at;
        this.gives = gives;
        this.amount = amount;
    }

    /** What it is saved as, and its key in the lang file. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<HeroPerk> byId(String id) {
        for (HeroPerk p : values()) if (p.id().equals(id)) return Optional.of(p);
        return Optional.empty();
    }

    /** The two that a skill offers at a level. */
    public static List<HeroPerk> pair(HeroSkill skill, int at) {
        return Arrays.stream(values()).filter(p -> p.skill == skill && p.at == at).toList();
    }
}
