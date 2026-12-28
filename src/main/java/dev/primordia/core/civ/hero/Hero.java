package dev.primordia.core.civ.hero;

import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;

import java.util.Comparator;
import java.util.UUID;

/**
 * Somebody with a name who goes with a player: their kin or a companion (docs/heroes.md). Never a troop and never counted among
 * them. Its body is a creature like any other, kept where creatures are kept. Immutable; its rules are {@link HeroRules}.
 *
 * @param id     the creature's own id
 * @param owner  the player it follows, whatever town or team they are in
 * @param name   what it is called, for when its creature isn't loaded
 * @param sheet  what it has learnt, as a player's is
 * @param fought how good a fighter it was in a world from before there were three skills for that, until its body is seen ({@link #settled})
 * @param pay    credits a day that its player's town owes it, before the world's money scale, or 0 for one who came for nothing
 * @param unpaid dawns in a row without it
 * @param duty   what they do away from their player
 * @param setOut how many troops they last set out with, for one who leads a party
 * @param heart  what they make of what their player's town does
 */
public record Hero(UUID id, UUID owner, Kind kind, String name, Sheet sheet, double fought, int pay, int unpaid, Duty duty, int setOut, HeroHeart heart) {
    public enum Kind {
        /** The player's own species, hatched at their Totem. */
        KIN,
        COMPANION
    }

    public Hero {
        fought = fought > 0 ? Math.min(fought, Skill.TOP) : 0;
        if (name == null) name = "";
        if (heart.temper() == null) heart = heart.with(HeroHeart.Temper.of(id));
    }

    public static Hero named(UUID id, UUID owner, Kind kind, String name) {
        return new Hero(id, owner, kind, name, Sheet.NONE, 0, 0, 0, Duty.NONE, 0, HeroHeart.NONE);
    }

    /** How far they have come in a skill. The three ways of fighting are one thing to a hero: the best of them. */
    public double value(Skill s) {
        return s.fights() ? Skill.FIGHTING.stream().mapToDouble(sheet::value).reduce(fought, Math::max) : sheet.value(s);
    }

    /** 0 to {@link Skill#TOP}. */
    public int level(Skill s) {
        return Sheet.level(value(s));
    }

    /** The way of fighting they are best at, and for one who can't fight yet the one their body is made for. */
    public Skill fights(Skill body) {
        return Skill.FIGHTING.stream().filter(s -> sheet.value(s) > 0).max(Comparator.comparingDouble(sheet::value)).orElse(body);
    }

    /** With what they knew of fighting before it was three skills put to the one their body is made for. */
    public Hero settled(Skill body) {
        return fought == 0 ? this : new Hero(id, owner, kind, name, sheet.with(body, Math.max(fought, sheet.value(body))), 0, pay, unpaid, duty, setOut, heart);
    }

    public Hero with(Sheet s) {
        return s.equals(sheet) ? this : new Hero(id, owner, kind, name, s, fought, pay, unpaid, duty, setOut, heart);
    }

    public Hero withSkill(Skill s, double value) {
        return with(sheet.with(s, value));
    }

    public Hero called(String n) {
        return n.equals(name) ? this : new Hero(id, owner, kind, n, sheet, fought, pay, unpaid, duty, setOut, heart);
    }

    public Hero withPay(int credits, int dawnsWithout) {
        return new Hero(id, owner, kind, name, sheet, fought, credits, dawnsWithout, duty, setOut, heart);
    }

    public Hero on(Duty d) {
        return d.equals(duty) ? this : new Hero(id, owner, kind, name, sheet, fought, pay, unpaid, d, setOut, heart);
    }

    public Hero withSetOut(int troops) {
        return troops == setOut ? this : new Hero(id, owner, kind, name, sheet, fought, pay, unpaid, duty, troops, heart);
    }

    public Hero with(HeroHeart h) {
        return h.equals(heart) ? this : new Hero(id, owner, kind, name, sheet, fought, pay, unpaid, duty, setOut, h);
    }

    /** They came for pay, and can go again. */
    public boolean hired() {
        return pay != 0;
    }

    /** Whether they do anything for their player beyond being there. Kin and friends who have had enough don't leave, but they won't help. */
    public boolean helps() {
        return hired() || heart.level() > -2;
    }
}
