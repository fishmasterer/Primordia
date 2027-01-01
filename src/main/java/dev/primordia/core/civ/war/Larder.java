package dev.primordia.core.civ.war;

import dev.primordia.core.battle.Hour;
import dev.primordia.core.people.BodyNeeds;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

import java.util.Locale;

/**
 * What a besieged city lives on, by what its people eat and how they live (docs/sieges.md, "What it eats"): grazers have pasture inside their
 * walls, meat-eaters' herds are soon gone, and burrowers bring food in under the ground until somebody digs up their tunnel. Pure.
 */
public enum Larder {
    /** A bit of everything: the days of {@link BlockadeRules#store}. */
    STORES,
    PASTURE, MEAT, TUNNEL;

    /** What pasture and a diet of meat make of a city's days of food, and the fewest a city of meat-eaters has. */
    static final double GRAZES = 1.5, HUNTS = 0.6;
    static final int LEAST = 2;
    /** For how long somebody who digs has to be at work in the camp before they come on a tunnel: a quarter of a day. */
    public static final int FINDS = 6000;
    /** What a people of the night needs of the usual strength to come out in the dark, and by day when it should be asleep. */
    static final double DARK = 0.7, DAY = 1.25;

    public static Larder of(BodyNeeds b) {
        if (b.way() == WayOfLife.BURROWER) return TUNNEL;
        return b.diet() == Diet.CARNIVORE ? MEAT : b.diet() == Diet.HERBIVORE && !b.cold() && b.home().buildable() ? PASTURE : STORES;
    }

    /** For how many days a city has food, of what it would have with plain stores. */
    public int days(int stores) {
        return switch (this) {
            case PASTURE -> (int) Math.ceil(stores * GRAZES);
            case MEAT -> Math.max(LEAST, (int) Math.round(stores * HUNTS));
            default -> stores;
        };
    }

    /** How many times as much stronger than usual than the besiegers a garrison wants to be at this hour before it comes out. */
    public static double dares(Rhythm waking, Hour hour) {
        return waking != Rhythm.NOCTURNAL || hour == Hour.TWILIGHT ? 1 : hour == Hour.NIGHT ? DARK : DAY;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Larder parse(String id) {
        for (Larder l : values()) if (l.id().equals(id)) return l;
        return STORES;
    }
}
