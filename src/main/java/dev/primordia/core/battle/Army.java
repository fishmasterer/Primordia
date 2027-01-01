package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldSide;

import java.util.ArrayList;
import java.util.List;

/** One side of a battle. */
public final class Army {
    /** The one that chose the fight attacks; the one that was caught may wait. */
    public final boolean attacks;
    public final FieldSide home;
    public final int id;
    final Plan.Nature nature;
    final List<Group> groups = new ArrayList<>();
    final List<Fighter> fighters = new ArrayList<>();
    /** The players or the rival leader at its head; the first says when it begins and what its plan is. */
    final List<Fighter> leaders = new ArrayList<>();
    Commander commander;
    Sight sight;
    Army enemy;
    /** Whether most of those who are left have run. Those who haven't fight on. */
    boolean broken;
    /** A side with no groups in its mind: each goes for whoever is nearest, as creatures did before there was any of this. */
    final boolean mob;
    /** A side whose soldiers fight as they did before {@link Melee} and {@link Fear}: a blow every so often. For comparing. */
    boolean timed;
    /** Ticks between its blows then: 30 as it was, or {@link Melee#EVEN} for as many as the others strike. */
    int timer = 30;

    Army(int id, FieldSide home, boolean attacks, Plan.Nature nature, boolean mob) {
        this.id = id;
        this.home = home;
        this.attacks = attacks;
        this.nature = nature;
        this.mob = mob;
        timed = mob;
        if (mob) timer = Melee.EVEN;
    }

    public List<Group> groups() {
        return groups;
    }

    public List<Fighter> fighters() {
        return fighters;
    }

    /** The first of those who lead it, or null. */
    public Fighter leader() {
        return leaders.isEmpty() ? null : leaders.getFirst();
    }

    public List<Fighter> leaders() {
        return leaders;
    }

    public boolean broken() {
        return broken;
    }

    public Plan plan() {
        return commander == null ? null : commander.plan();
    }

    /** What the side's bar shows: the nerve of its groups, by how many came in each. */
    public double nerve() {
        double n = 0, all = 0;
        for (Group g : groups) {
            n += g.nerve() * g.came();
            all += g.came();
        }
        return all == 0 ? 0 : n / all;
    }

    /** Whether it fights beside its own city or town. */
    boolean defendsHome;
    /** Whether the fight has gone neither way for so long that a pack tires of it. */
    boolean tired;

    /** How many of it still wait off the field, and what the two sides' strength adds to everyone's courage at the start. */
    int waiting;
    double odds;

    /** Says how many of this side wait for a place on the field. While any do it isn't beaten, and its losses are weighed against them too. */
    public void reserve(int n) {
        waiting = Math.max(0, n);
    }

    /** What those who wait are worth: as much as the rest who came, each. */
    double waitingPower() {
        double n = 0, came = 0;
        for (Group g : groups) {
            n += g.came() * g.worth();
            came += g.came();
        }
        return came == 0 ? 0 : waiting * n / came;
    }

    /** Whether anyone of it holds yet, beside who leads it. */
    boolean stands() {
        for (Group g : groups) if (g.fights() || !g.coming.isEmpty() || !g.slipped.isEmpty()) return true;
        return waiting > 0;
    }

    /** How much of it has fallen or run, of 1. */
    double gone() {
        double here = waiting, came = waiting;
        for (Group g : groups) {
            here += g.count() + g.coming.size() + g.slipped.size();
            came += g.came();
        }
        return came == 0 ? 0 : 1 - here / came;
    }

    public int up() {
        int n = 0;
        for (Fighter f : fighters) if (f.up()) n++;
        return n;
    }

    double strength() {
        double n = 0;
        for (Group g : groups) if (g.fights()) n += g.strength() * (0.5 + g.nerve() / 200);
        return n;
    }

    /** Its power still standing: each by its wage. */
    double power(java.util.function.Predicate<Group> sort) {
        double n = 0;
        for (Group g : groups) if (g.fights() && sort.test(g)) n += g.count() * g.worth();
        return n;
    }

    /** How much of its number is of this sort. */
    double part(java.util.function.Predicate<Group> sort) {
        double n = 0, all = 0;
        for (Group g : groups) if (g.fights()) {
            all += g.count();
            if (sort.test(g)) n += g.count();
        }
        return all == 0 ? 0 : n / all;
    }

    /** Fighters who fell to a shot. */
    int shotDown;

    /** The most of them that have been under fire at once, so far. */
    private double firePeak;
    /** Ticks after a shot hit one that it still counts as under fire, and between two looks. */
    private static final int UNDER_FIRE = 200, LOOKS = 60;

    /** Sees who is under fire. A shield keeps one out of the count, and a volley isn't forgotten. */
    void fire(int now) {
        if (now % LOOKS != 0) return;
        double hit = 0, up = 0;
        for (Group g : groups) for (Fighter f : g.standing) {
            up++;
            if (now - f.shotAt < UNDER_FIRE && !f.has(Troop.Trait.SHIELDED)) hit++;
        }
        if (up > 0) firePeak = Math.max(firePeak, hit / up);
    }

    /** How badly it is shot at: those who stand by that peak, and those shot dead, of all who stand or fell. */
    double underFire() {
        double up = 0, dead = 0;
        for (Group g : groups) {
            up += g.count();
            for (Fighter f : g.all) if (f.fallen) dead++;
        }
        return Math.max(0.05, Math.min(1, (up * firePeak + shotDown) / Math.max(1, up + dead)));
    }

    /** Groups that make the line: shock troops do where there is nobody else for it, and so on down. */
    boolean line(Group g) {
        if (g.type == Troop.Group.LINE) return true;
        for (Group o : groups) if (o.type == Troop.Group.LINE && o.fights()) return false;
        if (g.type == Troop.Group.SHOCK) return true;
        for (Group o : groups) if (o.type == Troop.Group.SHOCK && o.fights()) return false;
        return !g.fast();
    }

    /** Whether the fight is as good as won, and what is left of it is the chase. */
    boolean enemyMostlyBroken() {
        int stand = 0;
        for (Group g : enemy.groups) if (g.fights()) stand += g.count();
        return enemy.broken || stand * 4 < enemy.fighters.size();
    }
}
