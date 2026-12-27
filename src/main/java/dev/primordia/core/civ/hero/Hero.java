package dev.primordia.core.civ.hero;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Somebody with a name who goes with a player: their kin or a companion (docs/heroes.md). Never a troop and never counted among
 * them. Its body is a creature like any other, kept where creatures are kept. Immutable; its rules are {@link HeroRules}.
 *
 * @param id     the creature's own id
 * @param owner  the player it follows, whatever town or team they are in
 * @param name   what it is called, for when its creature isn't loaded
 * @param points what it has learnt in each skill, 0 where it isn't named
 * @param perks  what it chose
 * @param today  what it learnt on one day, for no day teaches more than so much
 * @param pay    credits a day that its player's town owes it, before the world's money scale, or 0 for one who came for nothing
 * @param unpaid dawns in a row without it
 * @param duty   what they do away from their player
 * @param setOut how many troops they last set out with, for one who leads a party
 */
public record Hero(UUID id, UUID owner, Kind kind, String name, Map<HeroSkill, Integer> points, Set<HeroPerk> perks, Today today, int pay, int unpaid, Duty duty, int setOut) {
    public enum Kind {
        /** The player's own species, hatched at their Totem. */
        KIN,
        COMPANION
    }

    /** What was learnt on one day of the world. */
    public record Today(long day, Map<HeroSkill, Integer> points) {
        public static final Today NONE = new Today(-1, Map.of());

        public Today {
            points = Map.copyOf(points);
        }

        public int of(HeroSkill s, long on) {
            return on == day ? points.getOrDefault(s, 0) : 0;
        }

        Today with(HeroSkill s, int n, long on) {
            Map<HeroSkill, Integer> p = new EnumMap<>(HeroSkill.class);
            if (on == day) p.putAll(points);
            p.merge(s, n, Integer::sum);
            return new Today(on, p);
        }
    }

    public Hero {
        EnumMap<HeroSkill, Integer> p = new EnumMap<>(HeroSkill.class);
        points.forEach((s, n) -> { if (n > 0) p.put(s, Math.min(n, HeroRules.MOST_POINTS)); });
        points = Collections.unmodifiableMap(p);
        EnumSet<HeroPerk> c = EnumSet.noneOf(HeroPerk.class);
        c.addAll(perks);
        perks = Collections.unmodifiableSet(c);
        if (name == null) name = "";
    }

    public static Hero named(UUID id, UUID owner, Kind kind, String name) {
        return new Hero(id, owner, kind, name, Map.of(), Set.of(), Today.NONE, 0, 0, Duty.NONE, 0);
    }

    public int points(HeroSkill s) {
        return points.getOrDefault(s, 0);
    }

    /** 0 to {@link HeroRules#TOP}. */
    public int level(HeroSkill s) {
        return HeroRules.level(points(s));
    }

    public Hero withPoints(HeroSkill s, int n) {
        Map<HeroSkill, Integer> p = new EnumMap<>(HeroSkill.class);
        p.putAll(points);
        p.put(s, n);
        return new Hero(id, owner, kind, name, p, perks, today, pay, unpaid, duty, setOut);
    }

    public Hero withPerk(HeroPerk perk) {
        Set<HeroPerk> c = EnumSet.of(perk);
        c.addAll(perks);
        return new Hero(id, owner, kind, name, points, c, today, pay, unpaid, duty, setOut);
    }

    public Hero called(String n) {
        return n.equals(name) ? this : new Hero(id, owner, kind, n, points, perks, today, pay, unpaid, duty, setOut);
    }

    /** After something taught it {@code n} points of a skill on this day. */
    public Hero learnt(HeroSkill s, int n, long day) {
        Hero h = withPoints(s, points(s) + n);
        return new Hero(id, owner, kind, name, h.points, perks, today.with(s, n, day), pay, unpaid, duty, setOut);
    }

    public Hero withPay(int credits, int dawnsWithout) {
        return new Hero(id, owner, kind, name, points, perks, today, credits, dawnsWithout, duty, setOut);
    }

    public Hero on(Duty d) {
        return d.equals(duty) ? this : new Hero(id, owner, kind, name, points, perks, today, pay, unpaid, d, setOut);
    }

    public Hero withSetOut(int troops) {
        return troops == setOut ? this : new Hero(id, owner, kind, name, points, perks, today, pay, unpaid, duty, troops);
    }
}
