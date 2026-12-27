package dev.primordia.core.civ.hero;

import java.util.Locale;
import java.util.Optional;

/** What a hero gets better at by doing it (docs/heroes.md). Each gives a little of one thing from the first point on. */
public enum HeroSkill {
    LEADING(HeroGift.TROOPS, 10),
    FIGHTING(HeroGift.DAMAGE, 0.20),
    TRADING(HeroGift.HIRE, 0.10),
    GOVERNING(HeroGift.LOYALTY, 2),
    HEALING(HeroGift.MEND, 0.20),
    SCOUTING(HeroGift.PACE, 0.10);

    public final HeroGift gives;
    /** What it gives at {@link HeroRules#TOP}, and the same share of it below. */
    public final double atTop;

    HeroSkill(HeroGift gives, double atTop) {
        this.gives = gives;
        this.atTop = atTop;
    }

    /** What it is saved as, and its key in the lang file. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<HeroSkill> byId(String id) {
        for (HeroSkill s : values()) if (s.id().equals(id)) return Optional.of(s);
        return Optional.empty();
    }
}
