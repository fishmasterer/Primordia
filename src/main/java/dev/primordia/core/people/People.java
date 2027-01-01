package dev.primordia.core.people;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.social.SocialRules;
import dev.primordia.core.social.Taste;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

import java.util.Set;

/**
 * A people is its wild species, grown up: how it lives, when it is awake and what it likes, all worked out from its body and
 * never saved. The same body gives the same answer everywhere. See {@code docs/peoples.md}.
 */
public record People(WayOfLife way, Rhythm waking, Taste taste) {
    /*
     * The thresholds, measured on 5,200 peoples of land cities (100 worlds, 13 kinds of land) drawn from a new world's parts. PeopleTests prints the table:
     * pack 27.2%, herd 18.4%, scavenger 18.0%, tank 16.5%, wing 9.7%, stalker 5.3%, burrower 4.9%, school 0% (they live in the sea).
     */
    /** A body is armoured with at least this much defence, if that is also no less than its attack and {@link #ARMOUR_SHARE} of its health. */
    public static final double ARMOURED = 6;
    public static final double ARMOUR_SHARE = 0.4;
    /** A hunter strikes from hiding if its attack is this many times its defence or more, and its health is {@link #FRAIL} or less. */
    public static final double STRIKES = 1.5;
    public static final double FRAIL = 12;
    /** What eats both hunts in a pack if its attack is above its defence by this much. */
    public static final double FIERCE = 1;

    /** What of a body the rules go by. */
    public record Body(Diet diet, Stats stats, Set<String> abilities, boolean legs) {
        public Body {
            abilities = Set.copyOf(abilities);
        }

        public static Body of(Genome g, PartLookup parts) {
            CreatureProfile p = StatCalculator.profile(g, parts);
            return new Body(Diet.of(g, parts), p.stats(), p.abilities(),
                    g.parts().stream().anyMatch(x -> parts.get(x.partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent()));
        }

        boolean has(String ability) { return abilities.contains(ability); }

        boolean armoured() {
            return stats.defence() >= ARMOURED && stats.defence() >= stats.attack() && stats.defence() >= ARMOUR_SHARE * stats.health();
        }
    }

    /** The people of a species, with the home of the city it lives in ({@link Dwelling#LAND} where there is none to go by). */
    public static People of(Genome g, PartLookup parts, Dwelling home) {
        Body b = Body.of(g, parts);
        // The seed and the powers are those of any creature of the species (ImpressEncounter.taste), so its cities like what it likes.
        return of(b, home, Taste.generate(g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits(), SocialRules.powers(g, parts), b.diet()));
    }

    public static People of(Body b, Dwelling home, Taste taste) {
        WayOfLife way = way(b, home);
        return new People(way, waking(b, way), taste);
    }

    /** How a body lives. The first rule that fits is the one. */
    static WayOfLife way(Body b, Dwelling home) {
        boolean stealth = b.has(Abilities.STEALTH), hunter = b.diet() == Diet.CARNIVORE;
        if (home == Dwelling.WATER || !b.legs() && (b.has(Abilities.SWIM) || b.has(Abilities.GILLS)))
            return !hunter ? WayOfLife.SCHOOL : stealth ? WayOfLife.STALKER : WayOfLife.PACK;
        if (b.has(Abilities.GLIDE)) return WayOfLife.WING;
        if (b.has(Abilities.DIG) || home == Dwelling.UNDERGROUND) return WayOfLife.BURROWER;
        double attack = b.stats().attack(), defence = b.stats().defence();
        if (hunter) return stealth || attack >= STRIKES * defence && b.stats().health() <= FRAIL ? WayOfLife.STALKER : WayOfLife.PACK;
        if (b.armoured()) return WayOfLife.TANK;
        if (b.diet() != Diet.OMNIVORE) return WayOfLife.HERD;
        return attack >= defence + FIERCE ? WayOfLife.PACK : WayOfLife.SCAVENGER;
    }

    /** When a people is awake. */
    static Rhythm waking(Body b, WayOfLife way) {
        return b.has(Abilities.NIGHT_EYES) ? Rhythm.NOCTURNAL : way == WayOfLife.STALKER ? Rhythm.CREPUSCULAR : Rhythm.DIURNAL;
    }
}
