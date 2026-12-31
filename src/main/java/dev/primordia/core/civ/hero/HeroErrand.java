package dev.primordia.core.civ.hero;

import dev.primordia.core.civ.rival.Bar;

import java.util.Locale;
import java.util.Optional;

/** What a hero can be sent to a city to do for some days, one for each way a city is won or lost (docs/heroes.md, "Sent to a city"). Pure. */
public enum HeroErrand {
    /** Brings goods from the town, a delivery a day. */
    TRADE(Duty.Kind.TRADE, Bar.TRADE),
    /** Plays for its people on a stage vehicle of the town's. */
    PERFORM(Duty.Kind.PERFORM, Bar.SWAY),
    /** Stands among the Defenders of a city the town holds. */
    KEEP(Duty.Kind.KEEP, Bar.FORCE);

    public final Duty.Kind duty;
    public final Bar bar;

    HeroErrand(Duty.Kind duty, Bar bar) {
        this.duty = duty;
        this.bar = bar;
    }

    public String id() { return duty.id(); }

    /** What a duty is of these; nothing for any other. */
    public static Optional<HeroErrand> of(Duty.Kind k) {
        for (HeroErrand e : values()) if (e.duty == k) return Optional.of(e);
        return Optional.empty();
    }

    /** How good a hero of this skill is at it: crates a day, the share of a vehicle somebody plays on, or Defenders. */
    public double worth(int skill) {
        ErrandTuning t = ErrandTuning.now();
        return (switch (this) {
            case TRADE -> t.crates();
            case PERFORM -> t.perform();
            case KEEP -> t.defenders();
        }).at(skill);
    }

    /** How many heroes a town with so many cities, its first counted, may have out at once. */
    public static int most(int cities) {
        ErrandTuning t = ErrandTuning.now();
        return cities >= t.third() ? 3 : cities >= t.second() ? 2 : cities >= t.first() ? 1 : 0;
    }

    /** Whether a day at a city that thinks this of the town ends badly, for a throw from 0 to 1. Nobody turns on a hero where the town is liked. */
    public static boolean cutShort(int standing, double thrown) { return standing < 0 && thrown < ErrandTuning.now().cutShort(); }

    @Override
    public String toString() { return name().toLowerCase(Locale.ROOT); }
}
