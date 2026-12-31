package dev.primordia.core;

import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.anim.Personality;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.LivedThrough;
import dev.primordia.core.companion.Nature;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.companion.SenseRules;
import dev.primordia.core.companion.SenseRules.Danger;
import dev.primordia.core.companion.SenseRules.Sense;
import dev.primordia.core.companion.Stalk;
import dev.primordia.core.companion.Stalk.Phase;
import dev.primordia.core.companion.Stalk.Seen;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.FoodChain;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Dependency-free checks for companions that read their owner: natures, the stalk, what they live through. Run with {@code ./gradlew stalkTests}. */
public final class StalkTests {
    private static int passed, failed;

    /** A pack's strolls keep out of its owner's view, by the way they really walk. */
    private static void view() {
        check("a stroll past behind the owner is fine", !CompanionRules.crossesView(0, -2, -2, 2, -2));
        check("one through the view isn't", CompanionRules.crossesView(0, -3, 0, 3, 3));
        check("nor one that ends there", CompanionRules.crossesView(0, 3, -1, 2, 3));
        check("one that is in it may walk out, but not stay", !CompanionRules.crossesView(0, 1, 2, 2, -1) && CompanionRules.crossesView(0, 1, 2, -1, 2));
        check("a wall that turns a walk into the view counts", !CompanionRules.crossesView(0, 3, -0.4, 7, 3) && CompanionRules.crossesView(0, 3, -0.4, 3, 1, 3, 2.7));
    }

    /** Each sense notices what another misses, so a second one is worth having. */
    private static void senses() {
        var eyes = EnumSet.of(Sense.EYES);
        var night = EnumSet.of(Sense.NIGHT_EYES);
        var ears = EnumSet.of(Sense.EARS);
        var open = new Danger(12, 0, 30, true, 15);
        var dark = new Danger(12, 0, 30, true, 4);
        var behind = new Danger(12, 0, 170, true, 15);
        var walled = new Danger(12, 0, 30, false, 15);
        check("eyes see what is in the open", SenseRules.notices(eyes, 14, 14, open).equals(Optional.of(Sense.EYES)));
        check("but not in the dark, behind them or beyond a wall", SenseRules.notices(eyes, 14, 14, dark).isEmpty() && SenseRules.notices(eyes, 14, 14, behind).isEmpty() && SenseRules.notices(eyes, 14, 14, walled).isEmpty());
        check("sharp eyes see something in the dark", SenseRules.notices(eyes, 26, 26, dark).isPresent());
        check("night eyes see in the dark, not through walls", SenseRules.notices(night, 14, 14, dark).equals(Optional.of(Sense.NIGHT_EYES)) && SenseRules.notices(night, 14, 14, walled).isEmpty());
        check("ears hear all round, in the dark and through walls", SenseRules.notices(ears, 14, 14, dark).isPresent() && SenseRules.notices(ears, 14, 14, behind).isPresent() && SenseRules.notices(ears, 14, 14, walled).isPresent());
        check("but not far off", SenseRules.notices(ears, 32, 32, new Danger(20, 0, 30, true, 15)).isEmpty() && SenseRules.notices(eyes, 32, 32, new Danger(20, 0, 30, true, 15)).isPresent());
        check("nor in a cave below", SenseRules.notices(ears, 14, 14, new Danger(10, -9, 30, false, 0)).isEmpty());
        check("both together catch either", SenseRules.notices(EnumSet.of(Sense.EYES, Sense.EARS), 14, 14, walled).equals(Optional.of(Sense.EARS)));
        check("a body without them notices nothing", SenseRules.notices(EnumSet.noneOf(Sense.class), 32, 32, open).isEmpty());
        check("an owner needs no showing what is before them", SenseRules.ownerSees(20, 20, true, 15) && !SenseRules.ownerSees(20, 90, true, 15) && !SenseRules.ownerSees(20, 20, false, 15) && !SenseRules.ownerSees(20, 20, true, 4));
        check("parts give their senses", sense("eyes_basic").equals(Optional.of(Sense.EYES)) && sense("eyes_slit").equals(Optional.of(Sense.NIGHT_EYES)) && sense("ears_long").equals(Optional.of(Sense.EARS))
                && sense("ear_plates").equals(Optional.of(Sense.EARS)) && sense("antennae").equals(Optional.of(Sense.EARS)) && sense("chin_barbels").equals(Optional.of(Sense.EARS)) && sense("mouth_basic").isEmpty());
    }

    private static Optional<Sense> sense(String part) { return SenseRules.of(RealParts.PARTS.get("primordia:" + part).orElseThrow()); }

    public static void main(String[] args) {
        view();
        senses();
        naturesFitBodies();
        whoGoesInWhen();
        readingAStalk();
        endingAStalk();
        places();
        livedThrough();
        herdsTurn();
        System.out.println("Stalk tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static CreatureProfile body(double health, double speed, double attack, double defence, double sees, String... abilities) {
        return new CreatureProfile(new Stats(health, speed, attack, defence, sees, 0.42), Set.of(abilities), 0, true);
    }

    static void naturesFitBodies() {
        var bulwark = body(26, 0.18, 3, 12, 12);
        var grazer = body(10, 0.27, 1, 3, 8, Abilities.SPRINT);
        var cat = body(22, 0.27, 5, 7, 11);
        var watcher = body(10, 0.18, 1, 3, 16);
        for (long seed = 0; seed < 200; seed++) {
            check("a big armoured body is bold and patient", Nature.of(bulwark, Diet.OMNIVORE, false, seed).temperament() == Personality.LAZY);
            check("a small quick grazer is wary and restless", Nature.of(grazer, Diet.HERBIVORE, false, seed).temperament() == Personality.SKITTISH);
            check("a quick hunter is bold and restless", Nature.of(cat, Diet.CARNIVORE, false, seed).temperament() == Personality.PLAYFUL);
            check("a small slow one that sees far is curious", Nature.of(watcher, Diet.HERBIVORE, false, seed).temperament() == Personality.CURIOUS);
        }
        var plain = body(14, 0.222, 2, 6, 11);
        EnumSet<Personality> seen = EnumSet.noneOf(Personality.class);
        for (long seed = 0; seed < 200; seed++) seen.add(Nature.of(plain, Diet.OMNIVORE, false, seed).temperament());
        check("a plain body may be any of them", seen.size() == 4);
        check("the same one is the same every time", Nature.of(plain, Diet.OMNIVORE, false, 7).equals(Nature.of(plain, Diet.OMNIVORE, false, 7)));
        check("an alpha is bolder", Nature.of(plain, Diet.OMNIVORE, true, 7).bold() > Nature.of(plain, Diet.OMNIVORE, false, 7).bold());
    }

    private static Nature.Moment at(int since, boolean danger, boolean away, boolean another, boolean alone) {
        return new Nature.Moment(since, danger, away, another, alone);
    }

    static void whoGoesInWhen() {
        check("a playful one goes at once", Nature.goesIn(Personality.PLAYFUL, at(0, false, false, false, false), false));
        check("a lazy one a beat late", !Nature.goesIn(Personality.LAZY, at(5, false, false, false, false), false) && Nature.goesIn(Personality.LAZY, at(12, false, false, false, false), false));
        check("a curious one waits for an opening", !Nature.goesIn(Personality.CURIOUS, at(10, false, false, false, false), false) && Nature.goesIn(Personality.CURIOUS, at(0, false, true, false, false), false));
        check("a skittish one waits for another", !Nature.goesIn(Personality.SKITTISH, at(20, false, false, false, false), false) && Nature.goesIn(Personality.SKITTISH, at(5, false, false, true, false), false));
        check("but not when there is no other", Nature.goesIn(Personality.SKITTISH, at(15, false, false, false, true), false));
        for (Personality p : Personality.values()) {
            check(p + " never leaves its owner in danger", Nature.goesIn(p, at(0, true, false, false, false), true));
            check(p + " goes in in the end", Nature.goesIn(p, at(Nature.LONGEST_WAIT, false, false, false, false), false) && Nature.goesIn(p, at(Nature.LONGEST_WAIT + 20, false, false, false, false), true));
            check(p + " hangs back from what hurt it", !Nature.goesIn(p, at(10, false, true, true, false), true));
        }
    }

    private static final Seen STALKS = new Seen(true, false, true, 14, true, false, false);

    private static Stalk holding() {
        Stalk s = new Stalk();
        for (int i = 0; i < 4; i++) s.tick(STALKS, 5);
        return s;
    }

    static void readingAStalk() {
        Stalk s = new Stalk();
        for (int i = 0; i < 3; i++) check("not before a second", s.tick(STALKS, 5) == Phase.NONE);
        check("after a second they hold", s.tick(STALKS, 5) == Phase.HOLD);
        s = new Stalk();
        for (int i = 0; i < 20; i++) s.tick(new Seen(false, false, true, 14, true, false, false), 5);
        check("standing is no stalk", s.phase() == Phase.NONE);
        for (int i = 0; i < 20; i++) s.tick(new Seen(true, false, false, 14, true, false, false), 5);
        check("nor is crouching to work", s.phase() == Phase.NONE);
        for (int i = 0; i < 20; i++) s.tick(i % 3 == 0 ? new Seen(true, false, false, 14, true, false, false) : STALKS, 5);
        check("a glance isn't either", s.phase() == Phase.NONE);
        s = holding();
        for (int i = 0; i < 2400; i++) s.tick(new Seen(true, false, false, 14, true, false, false), 5);
        check("they wait however long, though the owner looks round", s.phase() == Phase.HOLD);
        check("a strike sends them in", s.tick(new Seen(true, false, true, 3, true, true, false), 5) == Phase.STRIKE && s.struckFor() == 0);
        check("and stands though the prey turns on the owner", s.tick(new Seen(false, true, true, 3, true, false, true), 5) == Phase.STRIKE);
        check("until it is dead", s.tick(new Seen(false, false, false, 3, false, false, false), 5) == Phase.NONE);
    }

    static void endingAStalk() {
        Stalk s = holding();
        Seen up = new Seen(false, false, true, 14, true, false, false);
        for (int i = 0; i < 7; i++) s.tick(up, 5);
        check("a moment on their feet is nothing", s.phase() == Phase.HOLD);
        check("two seconds is the end", s.tick(up, 5) == Phase.NONE);
        check("sprinting ends it", holding().tick(new Seen(true, true, true, 14, true, false, false), 5) == Phase.NONE);
        check("walking off ends it", holding().tick(new Seen(true, false, false, 22, true, false, false), 5) == Phase.NONE);
        check("prey that bolts is let go", holding().tick(new Seen(true, false, true, 33, true, false, false), 5) == Phase.NONE);
        s = holding();
        check("an attack ends it", s.tick(new Seen(true, false, true, 14, true, false, true), 5) == Phase.NONE);
        for (int i = 0; i < 20; i++) s.tick(STALKS, 5);
        check("and they stay up until the owner has stood", s.phase() == Phase.NONE);
        s.tick(up, 5);
        for (int i = 0; i < 4; i++) s.tick(STALKS, 5);
        check("then read them again", s.phase() == Phase.HOLD);
        s.called();
        for (int i = 0; i < 20; i++) s.tick(STALKS, 5);
        check("a whistle order holds too", s.phase() == Phase.NONE);
    }

    private static double angle(double[] at, double ox, double oz) {
        return Math.toDegrees(Math.acos((at[0] * ox + at[1] * oz) / Math.hypot(at[0], at[1]) / Math.hypot(ox, oz)));
    }

    static void places() {
        double ox = 9, oz = 12; // 15 off
        for (Personality p : Personality.values()) for (int slot = 0; slot < 4; slot++) {
            double[] runner = Stalk.spot(Place.CIRCLE, p, false, false, slot, ox, oz), front = Stalk.spot(Place.FRONT, p, false, false, slot, ox, oz),
                    far = Stalk.spot(Place.FAR, p, false, false, slot, ox, oz), side = Stalk.spot(Place.FLANK, p, false, false, slot, ox, oz);
            check(p + " runner on the far side", angle(runner, ox, oz) > 85);
            check(p + " bruiser beside its owner", Math.hypot(front[0] - ox, front[1] - oz) < 4);
            check(p + " healer well back", Math.hypot(far[0], far[1]) > 20);
            check(p + " striker to the side", angle(side, ox, oz) > 40 && angle(side, ox, oz) < 100);
            check(p + " never on top of the prey", Math.hypot(side[0], side[1]) >= 4);
        }
        double[] a = Stalk.spot(Place.FLANK, Personality.LAZY, false, false, 0, ox, oz), b = Stalk.spot(Place.FLANK, Personality.LAZY, false, false, 1, ox, oz);
        check("two strikers take a side each", Math.hypot(a[0] - b[0], a[1] - b[1]) > 10);
        double[] soft = Stalk.spot(Place.FLANK, Personality.LAZY, true, false, 0, ox, oz), shy = Stalk.spot(Place.FLANK, Personality.LAZY, false, true, 0, ox, oz);
        check("padded feet creep closest", Math.hypot(soft[0], soft[1]) < Math.hypot(a[0], a[1]));
        check("one that was hurt by it keeps further off", Math.hypot(shy[0], shy[1]) > Math.hypot(a[0], a[1]));
        // Round to the far side, never through the herd.
        double x = ox, z = oz;
        double[] to = Stalk.spot(Place.CIRCLE, Personality.LAZY, false, false, 0, ox, oz);
        int legs = 0;
        double least = 99;
        while (Math.hypot(x - to[0], z - to[1]) > 0.1 && legs++ < 10) {
            double[] n = Stalk.leg(x, z, to[0], to[1]);
            for (double t = 0; t <= 1; t += 0.1) least = Math.min(least, Math.hypot(x + (n[0] - x) * t, z + (n[1] - z) * t));
            x = n[0];
            z = n[1];
        }
        check("it gets there in a few legs", legs <= 5);
        check("and keeps wide of the prey, " + least, least > 10);
        check("looking at it", !Stalk.looksAway(0, 0, 5) && Stalk.looksAway(0, 0, -5));
    }

    static void livedThrough() {
        LivedThrough l = new LivedThrough();
        check("nothing yet", l.save().isEmpty() && l.shift(-0.5, 0) == 0);
        l.won("minecraft:zombie");
        check("a win makes a wary one bolder", l.shift(-0.5, 0) > 0 && l.shift(0.5, 0) == 0);
        for (int i = 0; i < 100; i++) l.won("minecraft:zombie");
        check("up to a point", l.shift(-0.5, 0) <= LivedThrough.MOST);
        l.knockedOut("minecraft:zombie", 1000);
        check("a knock-out shakes any of them", l.shift(0.5, 1001) < 0 && l.shift(0.5, 1000 + LivedThrough.SHAKEN_TICKS) == 0);
        check("and leaves a mark", l.marked("minecraft:zombie"));
        LivedThrough back = LivedThrough.load(l.save());
        check("it is remembered", back.save().equals(l.save()) && back.marks().equals(l.marks()) && back.shift(-1, 1001) == l.shift(-1, 1001));
        l.won("minecraft:pig");
        check("beating something else changes nothing", l.marked("minecraft:zombie"));
        l.won("minecraft:zombie");
        l.won("minecraft:zombie");
        check("beating it wears the mark away", !l.marked("minecraft:zombie"));
        l.knockedOut(LivedThrough.FIRE, 0);
        for (String k : List.of("a", "b", "c")) l.knockedOut(k, 0);
        check("at most three marks, the oldest goes", l.marks().equals(Set.of("a", "b", "c")));
        l.knockedOut("", 0);
        check("a fall leaves none", l.marks().size() == 3);
        for (String bad : List.of("", "x", "1|", "a|b", "5|0|9=x|=y|2=ok|22", "|||")) LivedThrough.load(bad);
        check("junk is left out", LivedThrough.load("5|0|9=x|=y|2=ok|22").marks().equals(Set.of("ok")));
    }

    static void herdsTurn() {
        double[] on = FoodChain.fleePoint(0, 0, 0, -10, List.of());
        check("nobody in the way: straight off", Math.abs(on[0]) < 1e-6 && on[1] > 19);
        double[] t = FoodChain.fleePoint(0, 0, 0, -10, List.of(new double[] {1, 8}));
        check("it turns from one ahead, to the open side", t[0] < -5);
        t = FoodChain.fleePoint(0, 0, 0, -10, List.of(new double[] {-1, 8}));
        check("and to the other", t[0] > 5);
        on = FoodChain.fleePoint(0, 0, 0, -10, List.of(new double[] {0, -8}, new double[] {12, 4}));
        check("one behind or off to the side doesn't turn it", Math.abs(on[0]) < 1e-6);
        List<double[]> ring = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) ring.add(new double[] {6 * Math.cos(i * Math.PI / 6), 6 * Math.sin(i * Math.PI / 6)});
        on = FoodChain.fleePoint(0, 0, 0, -10, ring);
        check("hemmed in, it breaks out straight", Math.abs(on[0]) < 1e-6 && on[1] > 19);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
