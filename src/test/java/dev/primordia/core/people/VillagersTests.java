package dev.primordia.core.people;

import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.civ.rival.CityNeeds.Build;
import dev.primordia.core.civ.rival.CityNeeds.Reach;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.people.VillagerNeeds.Ask;
import dev.primordia.core.people.VillagerNeeds.Kind;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sense.Sense;
import dev.primordia.core.social.Reputation.Band;
import dev.primordia.core.wild.FoodChain;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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
        asks();
        suited();
        terms();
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

    // ---- what they ask ----------------------------------------------------------------------------------------------

    private static UUID place(int i) { return UUID.nameUUIDFromBytes(("place " + i).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }

    private static void asks() {
        check(CityNeeds.reaches(VillagerNeeds.FOLK).equals(List.of(Reach.DEEP, Reach.DARK)) && CityNeeds.loses(VillagerNeeds.FOLK), "by a city's own rules, a body with hands alone can't go deep or into the dark, and loses its own");
        Map<Kind, Integer> first = new EnumMap<>(Kind.class);
        int places = 4000, quiet = 0, deep = 0, same = 0;
        for (int i = 0; i < places; i++) {
            List<Ask> all = VillagerNeeds.draw(place(i), 7);
            check(all.equals(VillagerNeeds.draw(place(i), 7)), "everybody hears the same");
            if (all.isEmpty()) {
                quiet++;
                continue;
            }
            check(all.size() == 5 && all.stream().map(Ask::kind).distinct().count() == 4, "every kind is there to fall back on, and both grounds: " + all);
            first.merge(all.getFirst().kind(), 1, Integer::sum);
            Ask fetch = all.stream().filter(a -> a.kind() == Kind.FETCH).findFirst().orElseThrow();
            Reach r = CityNeeds.reach(fetch.target());
            check(r.things.contains(CityNeeds.item(fetch.target())), "a thing that lies there: " + fetch);
            if (r == Reach.DEEP) deep++;
            if (VillagerNeeds.draw(place(i), 8).equals(all)) same++;
        }
        check(Math.abs(quiet - places * (1 - VillagerNeeds.CHANCE)) < places * 0.04, "a quarter of them ask for nothing: " + quiet);
        int asked = places - quiet;
        for (Kind k : Kind.values()) check(Math.abs(first.get(k) - asked / 4.0) < asked * 0.04, "each kind as often as the next: " + first);
        check(Math.abs(deep - asked / 2.0) < asked * 0.05 && same < asked / 20, "both grounds as often, and the next days bring something else: " + deep + ", " + same);
        check(VillagerNeeds.window(0) == VillagerNeeds.window(1) && VillagerNeeds.window(1) != VillagerNeeds.window(2), "two played days to an ask");
        for (int n = -200; n <= 125; n++) check(VillagerNeeds.asks(n, 3) == (Villagers.band(n).ordinal() >= Band.NEUTRAL.ordinal()), "only from Neutral up: " + n);
        check(!VillagerNeeds.asks(50, 2), "two of them are no place");
    }

    private static Build body(Set<String> abilities, Set<Sense> senses) { return new Build(abilities, senses, true, false, false); }

    private static void suited() {
        Ask watch = new Ask(Kind.WATCH, ""), deep = new Ask(Kind.FETCH, "deep|minecraft:kelp"), dark = new Ask(Kind.FETCH, "dark|minecraft:glow_berries"), parcel = new Ask(Kind.PARCEL, ""), find = new Ask(Kind.FIND, "");
        List<Ask> all = List.of(watch, deep, dark, parcel, find);
        Build plain = body(Set.of(), Set.of(Sense.EYES));
        for (Ask a : all) check(!VillagerNeeds.suits(a).isEmpty() && !VillagerNeeds.suits(a, plain), "a plain body has nothing for it: " + a);
        Map<String, List<Ask>> suits = Map.of(Abilities.NIGHT_EYES, List.of(watch, dark), Abilities.GILLS, List.of(deep), Abilities.SWIM, List.of(deep), Abilities.DIG, List.of(dark), Abilities.SPRINT, List.of(parcel), Abilities.GLIDE, List.of(parcel));
        suits.forEach((ability, are) -> check(all.stream().filter(a -> VillagerNeeds.suits(a, body(Set.of(ability), Set.of()))).toList().equals(are), ability + " suits " + are));
        check(VillagerNeeds.suits(find, body(Set.of(), Set.of(Sense.NOSE))) && !VillagerNeeds.suits(watch, body(Set.of(), Set.of(Sense.NOSE))), "a nose finds who is lost");
        check(!CityNeeds.suits(Reach.DARK, body(Set.of(Abilities.DIG), Set.of())), "digging still counts for nothing when a city asks");
    }

    private static void terms() {
        for (Kind k : Kind.values()) {
            check(k.gossip >= 10 && k.gossip <= 15 && k.gossip > Villagers.WATCHED && k.gossip < Villagers.HELD_GOSSIP, "more than a night by itself, less than standing your ground: " + k);
            check(VillagerNeeds.guarded(k.gossip) < k.gossip && VillagerNeeds.guarded(k.emeralds) >= 2, "guarding is worth less: " + k);
        }
        check(VillagerNeeds.guarded(15) == 10 && VillagerNeeds.guarded(5) == 3, "two thirds");
        for (int n = -300; n <= 125; n++) {
            int after = n - VillagerNeeds.costs(n);
            check(n <= Villagers.HOSTILE ? after == n : after > Villagers.HOSTILE && n - after <= VillagerNeeds.LATE, "failing never makes anybody Hostile: " + n + " to " + after);
        }
        check(VillagerNeeds.costs(0) == 10 && VillagerNeeds.costs(-95) == 4, "ten, or what is left above Hostile");
        check(VillagerNeeds.parcelTime(1_000, 300) == 12_000 && VillagerNeeds.parcelTime(24_000 * 5 + 1_000, 300) == 12_000, "a parcel has until dusk");
        check(VillagerNeeds.parcelTime(12_000, 300) == 25_000 && VillagerNeeds.parcelTime(13_000, 300) == 24_000 && VillagerNeeds.parcelTime(20_000, 300) == 17_000, "or until the next, late in the day and at night");
        for (long t = 0; t < 24_000; t += 50) for (int far = VillagerNeeds.NEXT; far <= VillagerNeeds.REACH; far += 92) {
            long left = VillagerNeeds.parcelTime(t, far);
            check((t + left) % 24_000 == Villagers.DUSK && left >= far / VillagerNeeds.SLOW * 20, "always time enough for the slowest: " + t + ", " + far);
        }
        for (long t = 0; t < 24_000; t += 50) {
            long dusk = Math.floorMod(Villagers.DUSK - t, 24_000L);
            check(dusk + Villagers.DAWN - Villagers.DUSK + 100 <= VillagerNeeds.TIME, "a whole night fits in the time there is, from " + t);
        }
        check(VillagerNeeds.teaches(0) && !VillagerNeeds.teaches(1), "the first of each kind teaches");
    }
}
