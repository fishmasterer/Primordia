package dev.primordia.core;

import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.WallCatch;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.core.skill.TechniqueRules.Yields;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static dev.primordia.core.CivTests.check;

/** What techniques are and do (docs/skills.md, "Techniques"), as far as it can be told without the game. Run by {@link CivTests}. */
final class TechniqueTests {
    private TechniqueTests() {}

    static void run() {
        offered();
        links();
        sizes();
        turning();
        heavy();
        noWeaker();
        drops();
        catches();
        damage();
    }

    /** What holds for every skill whose talents are techniques, however many follow. */
    private static void offered() {
        List<Skill> all = Arrays.stream(Skill.values()).filter(Talent::techniques).toList();
        check("Tail and horns has techniques", all.contains(Skill.TAIL));
        check("and so has Claws and jaws", all.contains(Skill.CLAWS));
        for (Skill s : all) {
            for (int at : Talent.LEVELS) {
                List<Talent> row = Talent.offers(s, at);
                long taught = row.stream().filter(t -> t.kind == Talent.Kind.TAUGHT).count(), last = row.stream().filter(t -> t.kind == Talent.Kind.LAST).count();
                check(s + " at " + at + " offers techniques only", row.stream().allMatch(Talent::technique));
                check(s + " at " + at + (at == Skill.TOP ? " offers the last one" : " offers one for them and one they teach"), at == Skill.TOP ? row.size() == 1 && last == 1 : row.size() == 2 && taught == 1 && last == 0);
            }
        }
        check("a technique has no number", Arrays.stream(Talent.values()).filter(Talent::technique).allMatch(t -> t.amount == 0 && t.gives.most == 0));
        check("a skill has techniques or numbers, never both", Arrays.stream(Talent.values()).allMatch(t -> t.technique() == Talent.techniques(t.skill)));
        check("no id of before is used again", Arrays.stream(Talent.values()).noneMatch(t -> Talent.BEFORE_TAIL_TECHNIQUES.contains(t.id()) || Talent.BEFORE_CLAWS_TECHNIQUES.contains(t.id()))
                && Talent.BEFORE_TAIL_TECHNIQUES.size() == 11 && Talent.BEFORE_CLAWS_TECHNIQUES.size() == 11);
        boolean some = true;
        for (Skill s : all) for (int at : Talent.LEVELS) if (at < Skill.TOP) some &= !Talent.offers(s, at, true).isEmpty();
        check("what a hero has no use for is a player's alone, and never both of a pair", some && Talent.NOT_FOR_HEROES.stream().allMatch(t -> t.technique() && t.kind != Talent.Kind.TAUGHT && !Talent.offers(t.skill, t.at, true).contains(t) && Talent.offers(t.skill, t.at, false).contains(t)));
    }

    private static void links() {
        Set<Talent> both = Set.of(Talent.SWEEP_AND_GORE, Talent.SKID_SLAM);
        Set<Kind> tusks = Set.of(Kind.TAIL_SLAM, Kind.GORE_SWEEP, Kind.CHARGE), horns = Set.of(Kind.TAIL_SLAM, Kind.CHARGE), slam = Set.of(Kind.TAIL_SLAM), charge = Set.of(Kind.CHARGE);
        check("a slam goes on into a gore with tusks", TechniqueRules.follows(Kind.TAIL_SLAM, both, tusks, slam).equals(Optional.of(Kind.GORE_SWEEP)));
        check("and into a charge without", TechniqueRules.follows(Kind.TAIL_SLAM, both, horns, slam).equals(Optional.of(Kind.CHARGE)));
        check("but not with neither", TechniqueRules.follows(Kind.TAIL_SLAM, both, slam, slam).isEmpty());
        check("nor for one who hasn't learnt it", TechniqueRules.follows(Kind.TAIL_SLAM, Set.of(Talent.SKID_SLAM, Talent.TRIP), tusks, slam).isEmpty());
        check("a charge goes on into a slam", TechniqueRules.follows(Kind.CHARGE, both, horns, charge).equals(Optional.of(Kind.TAIL_SLAM)));
        check("but not without a tail for it", TechniqueRules.follows(Kind.CHARGE, both, charge, charge).isEmpty());
        check("nor for one who hasn't learnt that", TechniqueRules.follows(Kind.CHARGE, Set.of(Talent.SWEEP_AND_GORE), horns, charge).isEmpty());
        check("no move comes twice in a chain", TechniqueRules.follows(Kind.CHARGE, both, horns, horns).isEmpty() && TechniqueRules.follows(Kind.TAIL_SLAM, both, horns, horns).isEmpty() && TechniqueRules.follows(Kind.TAIL_SLAM, both, tusks, tusks).isEmpty());
        check("a link has so long to land, and nearly twice that for an old hunter", TechniqueRules.linkTicks(both) == TechniqueRules.LINK_TICKS && TechniqueRules.linkTicks(Set.of(Talent.RAKE, Talent.OLD_HUNTER)) == TechniqueRules.LINK_TICKS_OLD_HUNTER
                && TechniqueRules.LINK_TICKS_OLD_HUNTER > 1.7 * TechniqueRules.LINK_TICKS && TechniqueRules.LINK_TICKS_OLD_HUNTER < 2 * TechniqueRules.LINK_TICKS);
        for (Kind k : Kind.values()) if (k != Kind.TAIL_SLAM && k != Kind.CHARGE) check("nothing follows " + k, TechniqueRules.follows(k, both, tusks, Set.of(k)).isEmpty());
    }

    private static void sizes() {
        double mine = TechniqueRules.size(0.9, 1.4);
        check("a smaller one falls", TechniqueRules.yields(mine, mine / 2, false, false) == Yields.FALLS);
        check("so does one as big, and a little over", TechniqueRules.yields(mine, mine, false, false) == Yields.FALLS && TechniqueRules.yields(mine, mine * TechniqueRules.AS_BIG, false, false) == Yields.FALLS);
        check("a bigger one stands", TechniqueRules.yields(mine, mine * (TechniqueRules.AS_BIG + 0.01), false, false) == Yields.STANDS);
        check("one with a stagger bar is staggered, whatever its size", TechniqueRules.yields(mine, mine / 2, true, false) == Yields.STAGGERS && TechniqueRules.yields(mine, mine * 9, true, true) == Yields.STAGGERS);
        check("a boss without one stands, however small", TechniqueRules.yields(mine, mine / 2, false, true) == Yields.STANDS);
    }

    private static double off(float a, float b) { return Math.abs(Math.IEEEremainder(a - b, 360)); }

    private static void turning() {
        float most = TechniqueRules.CHARGE_TURN;
        check("a charge turns so far a tick and no more", TechniqueRules.turned(0, 90) == most && TechniqueRules.turned(0, -90) == -most);
        check("it stops where they look", TechniqueRules.turned(10, 12) == 12 && TechniqueRules.turned(12, 12) == 12);
        check("the short way round, past south", off(TechniqueRules.turned(178, -178), -178) < 1e-3 && off(TechniqueRules.turned(-175, 170), -175 - most) < 1e-3);
        boolean steady = true;
        for (float runs = -540; runs <= 540; runs += 37) for (float looks = -540; looks <= 540; looks += 41) {
            float now = TechniqueRules.turned(runs, looks);
            steady &= Math.abs(now - runs) <= most + 1e-3 && off(now, looks) <= Math.max(0, off(runs, looks) - most) + 1e-2;
        }
        check("from anywhere to anywhere", steady);
    }

    private static MoveRules.Body body(Kind... moves) { return new MoveRules.Body(List.of(moves), MoveRules.Sides.PLAIN); }

    /** Points of Tail and horns make its moves come oftener where they made them hit harder: over a fight that is never less than it was. */
    private static void noWeaker() {
        boolean never = true;
        for (int v = 0; v <= Skill.TOP; v++) {
            double was = (1 + 0.0016 * v) * (1 + 0.0006 * v), is = (1 + SkillRules.PRACTISED) / SkillRules.rest(v);
            if (is < was) never = false;
        }
        check("no points of Tail and horns are worth less over a fight than they were", never);
        check("at 300 the wait is three fifths", Math.abs(SkillRules.rest(300) - 1 / 1.63) < 1e-9 && SkillRules.rest(0) == 1);
    }

    /** Whether a bite comes out of a fall or a pounce ({@link Talent#DROP_BITE}). */
    private static void drops() {
        double fell = TechniqueRules.DROP_FALL, fast = TechniqueRules.DROP_SPEED;
        check("a bite out of a fall drops", TechniqueRules.drops(false, fell, 0, false) && !TechniqueRules.drops(false, fell - 0.01, 0, false));
        check("and one out of a pounce", TechniqueRules.drops(false, 0, fast, false) && !TechniqueRules.drops(false, 0, fast - 0.01, false));
        check("never on the ground", !TechniqueRules.drops(true, 9, 9, false) && !TechniqueRules.drops(true, 9, 9, true));
        check("a Lunge is fast by itself, so it takes a fall", !TechniqueRules.drops(false, 0, 9, true) && TechniqueRules.drops(false, fell, 9, true));
    }

    /** Catching a wall, hanging on it and leaping off ({@link Talent#WALL_CATCH}). */
    private static void catches() {
        check("in the air, against a wall", TechniqueRules.catches(false, true, false, 0.3, false));
        check("not from the ground, in the open, in water or sneaking", !TechniqueRules.catches(true, true, false, 0.3, false) && !TechniqueRules.catches(false, false, false, 0.3, false)
                && !TechniqueRules.catches(false, true, true, 0.3, false) && !TechniqueRules.catches(false, true, false, 0.3, true));
        check("nor out of a long fall", TechniqueRules.catches(false, true, false, TechniqueRules.CATCH_FASTEST, false) && !TechniqueRules.catches(false, true, false, TechniqueRules.CATCH_FASTEST + 0.01, false));

        WallCatch w = new WallCatch();
        check("it doesn't on the way up", tick(w, true, 0.3, false, false) == WallCatch.Does.NOTHING && tick(w, false, -0.1, false, false) == WallCatch.Does.NOTHING);
        check("it catches the wall on the way down", tick(w, true, -0.1, false, true) == WallCatch.Does.CATCHES && w.on());
        int hung = 1;
        while (tick(w, true, 0, false, true) == WallCatch.Does.HANGS) hung++;
        check("Jump still down from before doesn't leap, and it lets go after its time: " + hung, hung == TechniqueRules.CATCH_TICKS && !w.on());
        check("once in the air and no more", tick(w, true, -0.1, false, false) == WallCatch.Does.NOTHING);
        ground(w);
        check("again after it stood", tick(w, true, -0.1, false, false) == WallCatch.Does.CATCHES);
        check("Jump leaps off", tick(w, true, 0, false, true) == WallCatch.Does.LEAPS && !w.on());
        check("and then the next wall can be caught", tick(w, true, 0.4, false, false) == WallCatch.Does.NOTHING && tick(w, true, -0.1, false, false) == WallCatch.Does.CATCHES);
        check("Sneak drops, and it doesn't catch again", tick(w, true, 0, true, false) == WallCatch.Does.NOTHING && !w.on() && tick(w, true, -0.1, false, false) == WallCatch.Does.NOTHING);
        ground(w);
        tick(w, true, -0.1, false, false);
        check("a wall that is gone holds nobody", tick(w, false, 0, false, false) == WallCatch.Does.NOTHING && !w.on());
        ground(w);
        tick(w, true, -0.1, false, false);
        check("nor does one hold somebody who can't", w.tick(new WallCatch.Tick(false, false, true, false, 0, false, false)) == WallCatch.Does.NOTHING && !w.on());
    }

    private static WallCatch.Does tick(WallCatch w, boolean wall, double up, boolean sneaks, boolean jump) { return w.tick(new WallCatch.Tick(true, false, wall, false, up, sneaks, jump)); }

    private static void ground(WallCatch w) { w.tick(new WallCatch.Tick(true, true, false, false, 0, false, false)); }

    private static void heavy() {
        var horned = body(Kind.TAIL_SLAM, Kind.CHARGE);
        check("a tail weapon goes before horns", HeavyMoves.of(horned, false, false, false) == Kind.TAIL_SLAM);
        check("until they know how to slam out of a charge", HeavyMoves.of(horned, false, false, true) == Kind.CHARGE);
        check("with something behind them it is still the tail", HeavyMoves.of(horned, true, false, true) == Kind.TAIL_SLAM);
        check("stout legs give way to it too", HeavyMoves.of(body(Kind.STOMP, Kind.TAIL_SLAM, Kind.CHARGE), false, false, true) == Kind.CHARGE);
        check("tusks don't", HeavyMoves.of(body(Kind.GORE_SWEEP, Kind.TAIL_SLAM, Kind.CHARGE), false, false, true) == Kind.GORE_SWEEP);
        check("and it takes horns and a tail", HeavyMoves.of(body(Kind.TAIL_SLAM), false, false, true) == Kind.TAIL_SLAM && HeavyMoves.of(body(Kind.STOMP, Kind.CHARGE), false, false, true) == Kind.STOMP && HeavyMoves.of(body(), false, false, true) == null);
        check("who holds back still stuns", HeavyMoves.of(body(Kind.STUN_SWEEP, Kind.TAIL_SLAM, Kind.CHARGE), false, true, true) == Kind.STUN_SWEEP);
    }

    private static void damage() {
        for (double x : new double[]{0, 1, 50, 99.5, 300}) check("points of Tail and horns add no damage: " + x, SkillRules.damage(Skill.TAIL, x) == SkillRules.PRACTISED);
        for (double x : new double[]{0, 1, 50, 99.5, 300}) check("nor do points of Claws and jaws: " + x, SkillRules.damage(Skill.CLAWS, x) == SkillRules.PRACTISED);
        check("a hero who fights with their claws has what a practised body has", HeroRules.points(s -> s == Skill.CLAWS ? 10 : 0, Boon.DAMAGE) == SkillRules.PRACTISED);
        check("nor does one who knows no way of fighting", HeroRules.points(s -> s.fights() ? 0 : 200, Boon.DAMAGE) == 0);
        check("one who fights with their tail has it", HeroRules.points(s -> s == Skill.TAIL ? 1 : 0, Boon.DAMAGE) == SkillRules.PRACTISED);
    }
}
