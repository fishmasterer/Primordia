package dev.primordia.core.people;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.social.Reputation.Band;
import dev.primordia.core.wild.FoodChain;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

/** Who is prey to whom, and Minecraft's villagers as a people: their bands, food, contest, gifts and nights (docs/villagers.md). */
public final class VillagersTests {
    private VillagersTests() {}

    private static int passed, failed;

    public static void main(String[] args) {
        chain();
        people();
        bands();
        foods();
        fear();
        contest();
        gifts();
        nights();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    private static void chain() {
        for (Diet a : Diet.values()) for (Diet b : Diet.values())
            check(Chain.prey(a, 100, 1, b, 10) == (a == Diet.CARNIVORE && b != Diet.CARNIVORE), "only meat-eaters hunt, and not each other: " + a + ", " + b);
        for (int pack = 0; pack <= 5; pack++) for (double health = 2; health < 80; health += 1.5)
            check(Chain.prey(Diet.CARNIVORE, 10, pack, Diet.HERBIVORE, health) == FoodChain.takesOn(10, pack, health), "the food chain's own answer for a pack of " + pack + " and " + health);
        check(Chain.prey(Diet.CARNIVORE, 10, 1, Diet.HERBIVORE, 15) && !Chain.prey(Diet.CARNIVORE, 10, 1, Diet.HERBIVORE, 15.1), "one takes on one and a half times its health");
        check(!Chain.prey(Diet.CARNIVORE, 10, 1, Diet.OMNIVORE, 30) && Chain.prey(Diet.CARNIVORE, 10, 2, Diet.OMNIVORE, 30), "two take on what one leaves");
        check(Chain.prey(Diet.CARNIVORE, 10, 3, Diet.NONE, 45) && !Chain.prey(Diet.CARNIVORE, 10, 9, Diet.NONE, 46), "and no pack counts for more than three");
        check(!Chain.prey(Villagers.BODY, 3, Villagers.BODY), "by their bodies, villagers hunt nobody");
    }

    private static void people() {
        check(Villagers.PEOPLE.way() == WayOfLife.HERD && Villagers.PEOPLE.way().contest == Contest.STAND, "a herd, which respects standing your ground");
        check(Villagers.PEOPLE.waking() == Rhythm.DIURNAL, "awake by day");
        check(Villagers.awake(0) && Villagers.awake(24_000 * 7 + 11_999) && !Villagers.awake(12_000) && !Villagers.awake(18_000), "from sunrise until they go to bed");
    }

    private static void bands() {
        int[] starts = {-700, -100, -99, -1, 0, 14, 15, 39, 40, 125};
        Band[] are = {Band.HOSTILE, Band.HOSTILE, Band.WARY, Band.WARY, Band.NEUTRAL, Band.NEUTRAL, Band.FRIENDLY, Band.FRIENDLY, Band.ALLIED, Band.ALLIED};
        for (int i = 0; i < starts.length; i++) check(Villagers.band(starts[i]) == are[i], starts[i] + " is " + are[i]);
        check(Villagers.band(-0.1) == Band.WARY && Villagers.band(14.9) == Band.NEUTRAL, "an average is not rounded up");
    }

    private static void foods() {
        check(Villagers.food("plains").equals("minecraft:bread") && Villagers.food("savanna").equals("minecraft:bread"), "bread in the plains and the savanna");
        check(Villagers.food("desert").equals("minecraft:beetroot"), "beetroot in the desert");
        check(Villagers.food("snow").equals("minecraft:potato") && Villagers.food("taiga").equals("minecraft:potato"), "potatoes in the cold");
        check(Villagers.food("swamp").equals("minecraft:carrot") && Villagers.food("jungle").equals("minecraft:carrot"), "carrots in the wet");
        check(Villagers.food("somewhere_else").equals("minecraft:bread"), "bread anywhere else");
    }

    private static void fear() {
        check(Villagers.fears(Diet.CARNIVORE, 13.4) && !Villagers.fears(Diet.CARNIVORE, 13.3), "a small hunter frightens nobody");
        check(!Villagers.fears(Diet.OMNIVORE, 60) && !Villagers.fears(Diet.HERBIVORE, 60) && !Villagers.fears(Diet.NONE, 60), "nor does anybody who isn't one");
        check(Villagers.judges(Diet.CARNIVORE, 40, 0) && Villagers.judges(Diet.CARNIVORE, 40, 30) && !Villagers.judges(Diet.CARNIVORE, 40, -1), "never on top of a grudge");
        check(Villagers.band(-Villagers.FEAR) == Band.WARY, "fear lands in Wary");
        check(Villagers.band(-Villagers.FEAR - 25) == Band.WARY && Villagers.band(-Villagers.FEAR - 50) == Band.WARY, "with a blow or two on top of it still, so no golem strikes because of it");
        check(Villagers.runs(-3, 6000) && !Villagers.runs(-3, 15_000) && !Villagers.runs(0, 6000), "the herd runs by day, and only from somebody under Neutral");
    }

    /** How far a knockback moves a body on flat ground, by Minecraft's own steps for a player who doesn't walk. */
    private static double pushed(double strength) {
        double v = strength, up = Math.min(0.4, strength), x = 0, y = 0;
        boolean ground = true;
        for (int i = 0; i < 60; i++) {
            x += v;
            y += up;
            v *= ground ? 0.6 * 0.91 : 0.91;
            ground = y <= 0;
            if (ground) y = up = 0;
            up = (up - 0.08) * 0.98;
        }
        return x;
    }

    private static void contest() {
        double blocks = pushed(Villagers.shove(false));
        check(blocks > 2.7 && blocks < 3.3, "a shove is about three blocks: " + blocks);
        check(Math.abs(Villagers.shove(true) - Villagers.shove(false) / 2) < 1e-9, "a brace halves it");
        check(!Villagers.held(3 * blocks) && Villagers.held(3 * pushed(Villagers.shove(true))), "three shoves push out who does nothing, and a braced body keeps its ground: " + 3 * pushed(Villagers.shove(true)));
        int[] at = {20, 60, 100};
        int n = 0;
        for (int t = 0; t <= 400; t++) if (Villagers.shoveAt(t) >= 0) check(n < 3 && t == at[n] && Villagers.shoveAt(t) == n++, "a shove at " + t);
        check(n == 3 && Villagers.DECIDED == 130, "three of them, then it is decided");
        check(Villagers.held(4) && !Villagers.held(4.01), "four blocks of ground given");
        check(Math.abs(Villagers.given(-3, 0, -2, 0) - 3) < 1e-9 && Villagers.given(3, 0, -2, 0) == 0, "ground given is the way of the shove, and none the other way");
        check(Math.abs(Villagers.given(-3, 4, -1, 0) - 3) < 1e-9 && Math.abs(Villagers.given(3, 4, 0, 0) - 5) < 1e-9, "a step aside is no ground given, and on top of the golem any way is");
        check(Villagers.offers(-1) && Villagers.offers(-99) && !Villagers.offers(0) && !Villagers.offers(-100), "only the Wary ask for it");
        for (int was = -50; was < 0; was++) {
            int after = was + Villagers.HELD_GOSSIP;
            check(Villagers.band(after + Villagers.forgets(after)).ordinal() >= Band.NEUTRAL.ordinal(), "it lifts " + was + " to Neutral or better");
        }
        check(Villagers.forgets(-74) == 25 && Villagers.forgets(3) == 0, "and is worth 50 at the most");
    }

    private static void gifts() {
        int taken = 0;
        while (Villagers.takesGift(taken)) taken++;
        check(taken == 4, "four gifts a day");
        check(Villagers.GIFT >= 2, "Minecraft drops gossip under 2");
    }

    private static boolean night(Villagers.NightWatch w, long from, long to, int villagers) {
        boolean done = false;
        for (long t = from; t <= to; t += 20) done |= w.look(t, villagers);
        return done;
    }

    private static void nights() {
        long day = 24_000 * 3;
        check(night(new Villagers.NightWatch(), day + 12_000, day + 23_100, 3), "from dusk to dawn beside three");
        check(!night(new Villagers.NightWatch(), day + 12_000, day + 23_100, 2), "two are too few");
        check(!night(new Villagers.NightWatch(), day + 13_500, day + 23_100, 5), "who comes after dusk is too late");
        check(!night(new Villagers.NightWatch(), day + 12_000, day + 22_900, 5), "nothing before dawn");
        var w = new Villagers.NightWatch();
        night(w, day + 12_000, day + 18_000, 5);
        check(w.on(), "on watch");
        w.look(day + 18_020, 0);
        check(!night(w, day + 18_040, day + 23_100, 5), "who leaves in between hasn't watched");
        w = new Villagers.NightWatch();
        night(w, day + 12_000, day + 18_000, 5);
        check(!w.look(day + 24_000, 5) && !night(w, day + 24_020, day + 30_000, 5), "who sleeps hasn't");
        w = new Villagers.NightWatch();
        night(w, day + 12_000, day + 13_020, 5);
        w.lost(day + 13_030);
        check(!night(w, day + 13_040, day + 23_100, 5), "a villager lost is the night lost, even at its start");
        check(night(w, day + 23_120, day + 24_000 + 23_100, 5), "the next one counts again");
        check(!night(w, day + 24_000 + 23_120, day + 24_000 + 23_900, 5), "once a night");
    }
}
