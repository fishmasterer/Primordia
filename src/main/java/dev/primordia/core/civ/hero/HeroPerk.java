package dev.primordia.core.civ.hero;

import dev.primordia.core.skill.Skill;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** One of the two things a hero may choose at 150 and at 250 in a skill. A choice stands for good. */
public enum HeroPerk {
    MORE_TENTS(Skill.LEADING, 150, HeroGift.TROOPS, 8),
    DRILLMASTER(Skill.LEADING, 150, HeroGift.LEARN, 0.20),
    GREAT_CAMP(Skill.LEADING, 250, HeroGift.TROOPS, 16),
    BELOVED(Skill.LEADING, 250, HeroGift.MORALE, 10),

    HARD_HITTER(Skill.CLAWS, 150, HeroGift.DAMAGE, 0.15),
    THICK_HIDE(Skill.CLAWS, 150, HeroGift.HEALTH, 0.15),
    CHAMPION(Skill.CLAWS, 250, HeroGift.DAMAGE, 0.25),
    UNBROKEN(Skill.CLAWS, 250, HeroGift.HEALTH, 0.25),

    HAGGLER(Skill.TRADING, 150, HeroGift.HIRE, 0.10),
    SELLER(Skill.TRADING, 150, HeroGift.SELL, 0.05),
    PAYMASTER(Skill.TRADING, 250, HeroGift.HIRE, 0.15),
    MERCHANT(Skill.TRADING, 250, HeroGift.SELL, 0.10),

    FAIR_HAND(Skill.PROVIDING, 150, HeroGift.LOYALTY, 1),
    BOOKKEEPER(Skill.PROVIDING, 150, HeroGift.INCOME, 0.10),
    PEACEKEEPER(Skill.PROVIDING, 250, HeroGift.LOYALTY, 2),
    MONEYMAKER(Skill.PROVIDING, 250, HeroGift.INCOME, 0.20),

    WOUND_BINDER(Skill.HEALING, 150, HeroGift.MEND, 0.10),
    QUICK_RETURN(Skill.HEALING, 150, HeroGift.RECOVER, 1),
    FIELD_HEALER(Skill.HEALING, 250, HeroGift.MEND, 0.20),
    LIFESAVER(Skill.HEALING, 250, HeroGift.SPARE, 0.25),

    PATHFINDER(Skill.SCOUTING, 150, HeroGift.PACE, 0.05),
    KEEN_EYES(Skill.SCOUTING, 150, HeroGift.SIGHT, 16),
    TRAILBLAZER(Skill.SCOUTING, 250, HeroGift.PACE, 0.10),
    FAR_SIGHT(Skill.SCOUTING, 250, HeroGift.SIGHT, 16);

    /** What it is a talent of. Whoever is good at any of the three ways of fighting may have those of {@link Skill#CLAWS}. */
    public final Skill skill;
    /** The level of the skill it is offered at. */
    public final int at;
    public final HeroGift gives;
    public final double amount;

    HeroPerk(Skill skill, int at, HeroGift gives, double amount) {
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
    public static List<HeroPerk> pair(Skill skill, int at) {
        Skill of = skill.fights() ? Skill.CLAWS : skill;
        return Arrays.stream(values()).filter(p -> p.skill == of && p.at == at).toList();
    }
}
