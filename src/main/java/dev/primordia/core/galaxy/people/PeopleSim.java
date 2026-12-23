package dev.primordia.core.galaxy.people;

import dev.primordia.core.galaxy.people.PlanetPeople.Bond;
import dev.primordia.core.galaxy.people.PlanetPeople.Tie;
import dev.primordia.core.galaxy.people.PeopleRules.Land;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * A planet's camps living through their dawns (docs/planet-peoples.md, "Daily life"), as numbers. One step a dawn while
 * a player is in the star system, and at most {@link PeopleRules#CATCH_UP} when someone comes back; never while nobody
 * is there. Every chance is seeded by planet and day.
 *
 * <p>A step, for each camp: members bring home what they gather (one a head), the land's plenty, fish if a sea is near
 * and a hunt where there are herds; feuds raid and friends send gifts; everyone eats one a head; with food over twice
 * the population there is a party and, below the camp's room, a baby; under half, a member is lost every other dawn.
 * Nothing takes a camp below {@link PeopleRules#FLOOR}.
 */
public final class PeopleSim {
    private PeopleSim() {}

    /** Food a day beyond what members gather and eat: the land's plenty, a sea's fish, a hunting party's catch. */
    public static final int PLENTY = 2, FISH = 2, HUNT = 3;
    /** A hunting party is three; a camp needs that many over the floor to send one. */
    public static final int PARTY_OF = 3;
    /** A store holds at most this many days of food a head. */
    public static final int STORE_DAYS = 4;
    /** A birth eats this much of the store. */
    public static final int BIRTH = 3;
    /** A feud's raid every this many dawns, carrying home a third of the store up to {@link #RAID_TAKE}; a gift party every {@link #GIFT_EVERY}, of {@link #GIFT}. */
    public static final int RAID_EVERY = 3, RAID_TAKE = 6, RAID_PARTY = 4, GIFT_EVERY = 4, GIFT = 4;
    /** A young one grows up every this many dawns; harm mends by {@link #MEND} a dawn, and every {@link #HARM_PER_HUT} of it is a hut down. */
    public static final int GROW = 4, MEND = 2, HARM_PER_HUT = 10;
    /** A camp below {@link PeopleRules#FEWEST} that isn't hungry regrows a head every this many dawns, beyond its births. */
    public static final int REGROW = 2;

    /** What a dawn needs to know beyond the record: what each camp lives on, who is online, what needs the planet allows. */
    public record World(List<Land> lands, Set<String> online, List<PeopleNeeds.Options> needs) {
        public World {
            lands = List.copyOf(lands);
            online = Set.copyOf(online);
            needs = List.copyOf(needs);
        }

        public static World of(List<Land> lands) {
            return new World(lands, Set.of(), List.of());
        }

        PeopleNeeds.Options needs(int camp) {
            return camp < needs.size() ? needs.get(camp) : PeopleNeeds.Options.NONE;
        }
    }

    /** What happened on a dawn, for the game to show. */
    public record Event(Kind kind, int camp, int other, int amount) {
        public enum Kind { RAID, GIFT, PARTY, BIRTH, LOSS }
    }

    /** A people after some dawns, and what happened on the last of them. */
    public record Result(PlanetPeople people, List<Event> events, int steps) {}

    /**
     * Brings a people to {@code today}: one step for each dawn since it last lived, at most {@link PeopleRules#CATCH_UP}.
     * A people that never lived starts today with no steps.
     */
    public static Result catchUp(PlanetPeople p, long today, List<Land> lands) {
        return catchUp(p, today, World.of(lands));
    }

    public static Result catchUp(PlanetPeople p, long today, World w) {
        if (p.day() < 0) return new Result(p.withDay(today), List.of(), 0);
        long behind = today - p.day();
        if (behind <= 0) return new Result(p, List.of(), 0);
        int steps = (int) Math.min(PeopleRules.CATCH_UP, behind);
        List<Event> last = List.of();
        for (int i = steps - 1; i >= 0; i--) {
            Result r = dawn(p, today - i, w);
            p = r.people();
            last = r.events();
        }
        return new Result(p.withDay(today), last, steps);
    }

    /** One dawn, {@code day}, for every camp of a people. */
    public static Result dawn(PlanetPeople p, long day, List<Land> lands) {
        return dawn(p, day, World.of(lands));
    }

    /** One dawn, {@code day}, for every camp of a people, its memories and its needs. */
    public static Result dawn(PlanetPeople p, long day, World w) {
        List<Land> lands = w.lands();
        p = PeopleMood.fade(p, w.online(), day);
        SplittableRandom r = new SplittableRandom(p.seed() * 0x9E3779B97F4A7C15L + day);
        int n = p.camps().size();
        int[] pop = new int[n], food = new int[n];
        for (int i = 0; i < n; i++) {
            pop[i] = p.camps().get(i).population();
            food[i] = p.camps().get(i).food();
        }
        List<Event> events = new ArrayList<>();
        int[] born = new int[n];
        // By day: gathering (one a head, eaten again below), the land, the sea, the hunt.
        for (int i = 0; i < n; i++) {
            Land land = i < lands.size() ? lands.get(i) : new Land(false, false);
            food[i] += pop[i] + PLENTY + (land.sea() ? FISH : 0) + (land.herds() && pop[i] >= PeopleRules.FLOOR + PARTY_OF ? HUNT : 0);
        }
        // Camps deal with each other.
        for (int b = 0; b < p.bonds().size(); b++) {
            Bond bond = p.bonds().get(b);
            if (bond.tie() == Tie.FEUD) {
                for (int side = 0; side < 2; side++) {
                    int from = side == 0 ? bond.a() : bond.b(), to = bond.other(from);
                    if (Math.floorMod(day + from + b, RAID_EVERY) != 0) continue;
                    // A camp at the floor stops raiding and is left alone.
                    if (pop[from] <= PeopleRules.FLOOR || pop[to] <= PeopleRules.FLOOR) continue;
                    int take = Math.min(food[to] / 3, RAID_TAKE);
                    food[to] -= take;
                    food[from] += take;
                    // A fight at the fire: the smaller side may lose one.
                    int weaker = pop[from] < pop[to] ? from : to;
                    if (r.nextBoolean() && pop[weaker] > PeopleRules.FLOOR) pop[weaker]--;
                    events.add(new Event(Event.Kind.RAID, from, to, take));
                }
            } else if (bond.tie() == Tie.FRIENDS && Math.floorMod(day + b, GIFT_EVERY) == 0) {
                int rich = food[bond.a()] * pop[bond.b()] >= food[bond.b()] * pop[bond.a()] ? bond.a() : bond.b(), poor = bond.other(rich);
                if (food[rich] > 2 * pop[rich] && food[poor] < 2 * pop[poor]) {
                    food[rich] -= GIFT;
                    food[poor] += GIFT;
                    events.add(new Event(Event.Kind.GIFT, rich, poor, GIFT));
                }
            }
        }
        List<Camp> camps = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Camp c = p.camps().get(i);
            food[i] -= pop[i]; // each dawn the camp eats one a head
            int hungry = c.hungry();
            if (food[i] > 2 * pop[i]) {
                events.add(new Event(Event.Kind.PARTY, i, i, 0));
                if (pop[i] < c.room()) {
                    pop[i]++;
                    food[i] -= BIRTH;
                    born[i]++;
                    events.add(new Event(Event.Kind.BIRTH, i, i, 1));
                }
            }
            if (food[i] * 2 < pop[i]) {
                hungry++;
                if (hungry % 2 == 0 && pop[i] > PeopleRules.FLOOR) {
                    pop[i]--;
                    events.add(new Event(Event.Kind.LOSS, i, i, 1));
                }
            } else hungry = 0;
            // A camp beaten down to its floor regrows, a head every two dawns.
            if (hungry == 0 && pop[i] < PeopleRules.FEWEST && pop[i] < c.room() && Math.floorMod(day, REGROW) == 0) pop[i]++;
            food[i] = Math.max(0, Math.min(food[i], pop[i] * STORE_DAYS));
            int young = c.young() + born[i] - (Math.floorMod(day + i, GROW) == 0 ? 1 : 0);
            int harm = Math.max(0, c.harm() - MEND);
            int people = pop[i], store = food[i], h = hungry;
            camps.add(c.with(e -> {
                e.population = people;
                e.food = store;
                e.hungry = h;
                e.young = Math.max(0, young);
                e.harm = harm;
                // Huts and racks are mended as the harm is.
                e.huts = Math.max(0, PeopleRules.HUTS - harm / HARM_PER_HUT);
                if (harm == 0) e.tools = PeopleRules.TOOLS;
            }));
        }
        PlanetPeople out = p.withCamps(camps).withDay(day);
        for (int i = 0; i < n; i++) {
            Need need = PeopleNeeds.dawn(out, out.camps().get(i), day, w.needs(i));
            out = out.camp(i, c -> c.withNeed(need));
        }
        return new Result(out, events, 1);
    }
}
