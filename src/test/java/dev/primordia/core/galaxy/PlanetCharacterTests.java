package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Ecology;
import dev.primordia.core.galaxy.PlanetCharacter.Grade;
import dev.primordia.core.galaxy.PlanetCharacter.Place;
import dev.primordia.core.galaxy.PlanetCharacter.Spin;
import dev.primordia.core.galaxy.PlanetCharacter.Tech;
import dev.primordia.core.galaxy.PlanetCharacter.WeatherKind;
import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.wild.PlanetNatives;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Dependency-free checks for planet character (docs/generated-planets.md, "Character"): every deck, where peoples
 * live, planets saved before characters, and the upgrade. Run with {@code ./gradlew characterTests}.
 */
public final class PlanetCharacterTests {
    private static int passed, failed;

    public static void main(String[] args) {
        Galaxy g = Galaxy.generate(42, 300);
        List<Star> near = g.stars().stream().filter(s -> s.turn() >= 0).sorted(Comparator.comparingInt(Star::turn)).limit(48).toList();
        List<Star> stars = new ArrayList<>();
        List<List<PlanetRecipe>> rolled = new ArrayList<>();
        for (Star s : near) {
            stars.add(s);
            rolled.add(StarPlanets.roll(s).subList(0, s.planets().size())); // those the decks are dealt by; the worlds added later are measured by PlanetVarietyTest
        }
        turns(g);
        tech(stars, rolled);
        days(stars, rolled);
        skies(stars, rolled);
        weather(stars, rolled);
        hazards(stars, rolled);
        places(rolled);
        life(rolled);
        settings(stars);
        none(rolled);
        upgrade(rolled);
        System.out.println("Planet character tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void turns(Galaxy g) {
        List<Star> with = g.stars().stream().filter(s -> !s.planets().isEmpty()).sorted(Comparator.comparingInt(Star::turn)).toList();
        boolean counted = true, out = true;
        int planets = 0, living = 0;
        double last = -1;
        for (Star s : with) {
            counted &= s.turn() == planets && s.living() == living;
            double d = s.distance(g.home());
            out &= d >= last;
            last = d;
            planets += s.planets().size();
            living += (int) s.planets().stream().filter(p -> PlanetLives.alive(p.seed())).count();
        }
        check("a star's turn counts the planets nearer home, and its living count the living ones", counted);
        check("turns go out from home", out);
        check("a star with no planets has no turn", g.stars().stream().filter(s -> s.planets().isEmpty()).allMatch(s -> s.turn() == -1 && s.living() == -1));
        check("whether a planet lives is known from its seed", g.stars().stream().flatMap(s -> s.planets().stream()).limit(200)
                .allMatch(p -> PlanetLives.alive(p.seed()) == !PlanetLives.roll(p.seed(), Climate.MILD, List.of(), false).isNone()));
    }

    static void tech(List<Star> stars, List<List<PlanetRecipe>> rolled) {
        Map<Tech, Integer> count = new EnumMap<>(Tech.class);
        boolean onePerStar = true, peopleMatch = true, livingOnly = true;
        int living = 0;
        for (List<PlanetRecipe> star : rolled) {
            onePerStar &= star.stream().filter(r -> r.character().tech().peopled()).count() <= 1;
            for (PlanetRecipe r : star) {
                count.merge(r.character().tech(), 1, Integer::sum);
                peopleMatch &= r.character().tech().peopled() == r.character().people().isPresent();
                livingOnly &= r.life().isNone() == (r.character().tech() == Tech.NONE);
                if (!r.life().isNone()) living++;
            }
        }
        int tribes = count.getOrDefault(Tech.TRIBE, 0), cities = count.getOrDefault(Tech.CITY, 0) + count.getOrDefault(Tech.NATIONS, 0);
        check("at most one peopled planet a star", onePerStar);
        check("peopled planets and only they have a people", peopleMatch);
        check("dead planets are NONE and living ones are wild or peopled", livingOnly);
        double share = (tribes + cities) / (double) living;
        check("about one living planet in four or five has people (" + (tribes + cities) + " of " + living + ")", share > 0.15 && share < 0.32);
        check("tribes outnumber cities about two to one (" + tribes + " to " + cities + ")", tribes >= cities && cities >= 1);
        check("both cities and nations are dealt", count.getOrDefault(Tech.CITY, 0) >= 1 && count.getOrDefault(Tech.NATIONS, 0) >= 1);

        // The deck alone, on made-up stars of one living planet each: the pattern of each eight.
        long alive = 0;
        for (long s = 1; !PlanetLives.alive(s); s++) alive = s + 1;
        if (alive == 0) alive = 1;
        List<Tech> deck = new ArrayList<>();
        for (int i = 0; i < 24; i++) deck.add(PlanetCharacters.tech(new Star(i, 0, 0, "", Star.Kind.YELLOW, Star.Role.NONE, -1, List.of(new Star.Stub(0, 2, alive)), i, i), 1));
        int longest = 0, run = 0;
        for (Tech t : deck) {
            run = t.peopled() ? 0 : run + 1;
            longest = Math.max(longest, run);
        }
        check("every four living planets out from home bring one people: " + deck, deck.stream().filter(Tech::peopled).count() == 6 && longest <= 3);
        check("of each three peoples one has cities, cities and nations by turns", deck.stream().filter(t -> t == Tech.CITY || t == Tech.NATIONS).count() == 2
                && deck.contains(Tech.CITY) && deck.contains(Tech.NATIONS));
        check("no people where the share is nothing", PlanetCharacters.tech(new Star(0, 0, 0, "", Star.Kind.YELLOW, Star.Role.NONE, -1, List.of(new Star.Stub(0, 2, alive)), 2, 2), 0) == Tech.WILD);
    }

    static void days(List<Star> stars, List<List<PlanetRecipe>> rolled) {
        Set<Integer> lengths = new HashSet<>();
        int red = 0, locked = 0;
        boolean others = true, lockedLength = true;
        Set<Spin> spins = new HashSet<>();
        for (int s = 0; s < stars.size(); s++) for (PlanetRecipe r : rolled.get(s)) {
            var day = r.character().day();
            if (StarPairs.lightOf(stars.get(s)) == Star.Kind.RED) { // a red star, or a double red dwarf
                red++;
                if (day.locked()) {
                    locked++;
                    spins.add(day.spin());
                    lockedLength &= day.length() == PlanetCharacter.Day.HOME;
                }
            } else {
                others &= !day.locked();
                lengths.add(day.length());
            }
        }
        check("only red-lit stars' planets are locked", others);
        check("about half a red star's planets are locked (" + locked + " of " + red + ")", red == 0 || Math.abs(locked - red / 2.0) <= red / 4.0 + 1);
        check("locked worlds stand at dusk, at night or at noon: " + spins, locked == 0 || spins.size() >= 2);
        check("a locked world keeps the home day's length", lockedLength);
        check("every day length comes round: " + lengths, lengths.containsAll(PlanetCharacters.DAYS));
    }

    static void skies(List<Star> stars, List<List<PlanetRecipe>> rolled) {
        boolean binary = true, giantFar = true, most = true;
        int planets = 0, rings = 0, giants = 0;
        Map<Integer, Integer> moons = new java.util.TreeMap<>();
        for (int s = 0; s < stars.size(); s++) for (int i = 0; i < rolled.get(s).size(); i++) {
            var sky = rolled.get(s).get(i).character().sky();
            planets++;
            binary &= sky.secondSun() == (stars.get(s).kind() == Star.Kind.BINARY);
            giantFar &= sky.giant().isEmpty() || stars.get(s).planets().get(i).orbit() > PlanetCharacters.GIANT_ORBIT;
            most &= sky.moons().size() <= PlanetCharacter.Sky.MOST_MOONS;
            if (sky.ring().kind() != PlanetCharacter.RingKind.NONE) rings++;
            if (sky.giant().isPresent()) giants++;
            moons.merge(sky.moons().size(), 1, Integer::sum);
        }
        check("a second sun on every planet of a binary star and no other", binary);
        check("only planets beyond the third orbit circle a giant (" + giants + ")", giantFar);
        check("three moons at most: " + moons, most && moons.keySet().containsAll(List.of(0, 1, 2, 3)));
        check("about one planet in five has a ring (" + rings + " of " + planets + ")", Math.abs(rings - planets / 5.0) <= planets / 10.0 + 1);
        // Within five planets of each other, no two skies are the same, by the deck alone.
        boolean apart = true;
        for (int a = 0; a < 40; a++) for (int b = a + 1; b < a + 5; b++)
            apart &= !PlanetCharacters.SKY_DECK.get(a % 10).equals(PlanetCharacters.SKY_DECK.get(b % 10));
        check("no two planets within five of each other are dealt the same moons and ring", apart);
    }

    static void weather(List<Star> stars, List<List<PlanetRecipe>> rolled) {
        boolean airless = true, fits = true, aurora = true, share = true;
        Set<WeatherKind> seen = new HashSet<>();
        int airy = 0, clear = 0;
        for (int s = 0; s < stars.size(); s++) for (int i = 0; i < rolled.get(s).size(); i++) {
            PlanetRecipe r = rolled.get(s).get(i);
            var w = r.character().weather();
            Climate c = StarPlanets.climate(stars.get(s).kind(), stars.get(s).planets().get(i));
            seen.add(w.kind());
            share &= w.kind() == WeatherKind.CLEAR ? w.share() == 0 : w.share() >= 0.15 && w.share() <= PlanetCharacter.Weather.MOST;
            if (r.airless()) {
                airless &= w.equals(PlanetCharacter.Weather.CLEAR);
                continue;
            }
            airy++;
            if (w.kind() == WeatherKind.CLEAR) clear++;
            fits &= w.kind() == WeatherKind.CLEAR || switch (c) {
                case MOLTEN -> w.kind() == WeatherKind.ASH;
                case HOT -> List.of(WeatherKind.DUST, WeatherKind.ASH, WeatherKind.THUNDER).contains(w.kind());
                case MILD -> List.of(WeatherKind.RAIN, WeatherKind.FOG, WeatherKind.THUNDER).contains(w.kind());
                case COLD -> List.of(WeatherKind.SNOW, WeatherKind.FOG).contains(w.kind());
            };
            aurora &= !w.aurora() || c == Climate.COLD;
        }
        check("no weather without air", airless);
        check("weather from air by heat", fits);
        check("aurora only on cold worlds", aurora);
        check("clear weather never happens, other weather some of the time", share);
        check("about one airy planet in four is clear (" + clear + " of " + airy + ")", Math.abs(clear - airy / 4.0) <= airy / 8.0 + 1);
        check("most kinds of weather come round: " + seen, seen.size() >= 5);
    }

    static void hazards(List<Star> stars, List<List<PlanetRecipe>> rolled) {
        boolean never2 = true, firstKind = true, molten = true, dark = true;
        Map<String, Integer> dealt = new java.util.TreeMap<>();
        for (int s = 0; s < stars.size(); s++) for (int i = 0; i < rolled.get(s).size(); i++) {
            PlanetRecipe r = rolled.get(s).get(i);
            Star star = stars.get(s);
            Climate c = StarPlanets.climate(star.kind(), star.planets().get(i));
            never2 &= r.hazards().size() <= 1;
            r.hazards().forEach(h -> dealt.merge(h, 1, Integer::sum));
            if (PlanetCharacters.firstLiving(star, i)) firstKind &= r.hazards().isEmpty() || r.airless();
            if (c == Climate.MOLTEN && !r.airless() && !PlanetCharacters.firstLiving(star, i)) molten &= r.hazards().equals(List.of(Hazard.HEAT.id));
            if (r.character().day().spin() == Spin.NIGHT && !r.airless() && !PlanetCharacters.firstLiving(star, i)) dark &= r.hazards().equals(List.of(Hazard.DARK.id));
            // What lives there keeps its hazard off, where any family does.
            if (!r.life().isNone() && !r.hazards().isEmpty()) {
                var covers = PlanetFamily.byId(r.life().family()).map(f -> f.covers).orElse(null);
                boolean any = java.util.Arrays.stream(PlanetFamily.values()).anyMatch(f -> f.covers != null && f.covers.id.equals(r.hazards().get(0)));
                if (any) check("the life of " + r.name() + " keeps off its " + r.hazards().get(0), covers != null && covers.id.equals(r.hazards().get(0)));
            }
        }
        check("never two hazards on a planet", never2);
        check("no hazard on the first living planet out from home", firstKind);
        check("heat on every molten world with air", molten);
        check("dark on every world locked at night", dark);
        check("heat, cold, pressure or dark are dealt as well as no air: " + dealt, dealt.keySet().stream().filter(h -> !h.equals(Hazard.NO_AIR.id)).count() >= 2);
        // Off: only what the look gave.
        Star some = stars.stream().filter(s -> s.turn() > 10).findFirst().orElseThrow();
        boolean off = true;
        for (PlanetRecipe r : StarPlanets.roll(some, new PlanetCharacters.Deal(false, 1, false))) off &= r.hazards().isEmpty() || r.hazards().equals(List.of(Hazard.NO_AIR.id));
        check("planetHazards off deals none", off);
    }

    static void places(List<List<PlanetRecipe>> rolled) {
        boolean clearOf = true, level = true, inside = true, sizes = true, apart = true, first = true, nations = true, body = true, coat = true;
        int peoples = 0;
        for (List<PlanetRecipe> star : rolled) for (PlanetRecipe r : star) {
            var people = r.character().people();
            if (people.isEmpty()) continue;
            peoples++;
            Tech tech = r.character().tech();
            List<Place> places = people.get().places();
            Ground ground = new Ground(r.script());
            for (Place p : places) {
                inside &= Math.hypot(p.x(), p.z()) <= PeoplePlaces.FROM_MIDDLE;
                for (var pad : r.script().pads()) clearOf &= Math.hypot(pad.x() - p.x(), pad.z() - p.z()) >= PeoplePlaces.FROM_PAD;
                for (Site s : r.sites()) clearOf &= Math.hypot(s.x() - p.x(), s.z() - p.z()) >= PeoplePlaces.FROM_SITE + s.kind().radius;
                if (r.life().apex()) clearOf &= Math.hypot(r.life().lairX() - p.x(), r.life().lairZ() - p.z()) >= PeoplePlaces.FROM_LAIR;
                level &= PeoplePlaces.level(r, ground, p.x(), p.z(), p.size(), tech == Tech.TRIBE ? PeoplePlaces.CAMP_LEVEL : dev.primordia.core.civ.rival.RivalCityLayout.FOOTPRINT_RANGE);
                sizes &= p.size() == (tech == Tech.TRIBE ? PeoplePlaces.CAMP : PeoplePlaces.city());
                for (Place o : places) if (o != p) apart &= Math.hypot(o.x() - p.x(), o.z() - p.z()) >= (tech == Tech.TRIBE ? PeoplePlaces.CAMP_NEAR : PeoplePlaces.CITY_APART);
            }
            switch (tech) {
                case TRIBE -> {
                    sizes &= places.size() <= PeoplePlaces.CAMPS_MOST;
                    var pad = r.script().pads().get(0);
                    double d = Math.hypot(pad.x() - places.get(0).x(), pad.z() - places.get(0).z());
                    first &= d >= PeoplePlaces.FIRST_NEAR - 1 && d <= PeoplePlaces.FIRST_FAR + 1;
                    nations &= places.stream().allMatch(p -> p.nation() == 0);
                }
                case CITY -> sizes &= places.size() == 1 && places.get(0).nation() == 0;
                case NATIONS -> {
                    long n = places.stream().map(Place::nation).distinct().count();
                    nations &= places.size() >= PeoplePlaces.CITIES_FEWEST && places.size() <= PeoplePlaces.CITIES_MOST && n >= 2 && n <= PeoplePlaces.NATIONS_MOST;
                }
                default -> {}
            }
            body &= PlanetNatives.HANDS.contains(people.get().body());
            coat &= people.get().coat() >= 0 && people.get().coat() < dev.primordia.core.wild.Coats.ALL.size();
        }
        check("peoples were dealt to test (" + peoples + ")", peoples >= 5);
        check("places are well inside the edge", inside);
        check("places are clear of pads, sites and the lair", clearOf);
        check("places are on level dry ground", level);
        check("camps and cities are their size, and as many as a tech has", sizes);
        check("a people's places are apart", apart);
        check("a tribe's first camp is a walk from the first pad", first);
        check("nations hold the cities of a nations world, and only there", nations);
        check("a people wears a body with hands", body);
        check("a people's coat is one of the coats", coat);
        // Every placed people is the same twice.
        PlanetRecipe some = rolled.stream().flatMap(List::stream).filter(r -> r.character().people().isPresent()).findFirst().orElseThrow();
        check("the same places every time", PeoplePlaces.roll(some, some.character().tech(), some.character().people().get().seed()).equals(some.character().people().get().places()));
    }

    static void life(List<List<PlanetRecipe>> rolled) {
        boolean giant = true, eco = true, dead = true;
        Map<Grade, Integer> grades = new EnumMap<>(Grade.class);
        Set<Ecology> ecologies = new HashSet<>();
        int living = 0, plain = 0, giants = 0;
        for (List<PlanetRecipe> star : rolled) for (PlanetRecipe r : star) {
            PlanetCharacter c = r.character();
            if (r.life().isNone()) {
                dead &= c.grade() == Grade.FAIR && !c.giant() && c.ecology() == Ecology.PLAIN;
                continue;
            }
            living++;
            grades.merge(c.grade(), 1, Integer::sum);
            ecologies.add(c.ecology());
            if (c.ecology() == Ecology.PLAIN) plain++;
            if (c.giant()) giants++;
            giant &= !c.giant() || !r.life().apex() && !c.tech().peopled();
            eco &= switch (c.ecology()) {
                case SEA -> r.sea();
                case NIGHT -> !c.day().locked();
                case GARDEN -> !c.tech().peopled();
                default -> true;
            };
        }
        check("dead planets are fair, plain, with no giant", dead);
        check("every grade is dealt, fair the most: " + grades, grades.size() == 3 && grades.get(Grade.FAIR) >= grades.get(Grade.POOR));
        check("a roaming giant never beside an apex or a people (" + giants + " of " + living + ")", giant && giants >= 1);
        check("an odd ecology only where it fits", eco);
        check("most living planets are plain (" + plain + " of " + living + "), and odd ones come round: " + ecologies, plain >= living / 2 && ecologies.size() >= 3);
    }

    static void settings(List<Star> stars) {
        Star peopled = stars.stream().filter(s -> PlanetCharacters.tech(s, 1).peopled()).filter(s -> StarPlanets.roll(s).stream().anyMatch(r -> r.character().tech().peopled()))
                .findFirst().orElseThrow();
        check("an empire's star has no people of its own", StarPlanets.roll(peopled, new PlanetCharacters.Deal(true, 1, true)).stream().noneMatch(r -> r.character().tech().peopled()));
        check("a share of nothing gives no people", StarPlanets.roll(peopled, new PlanetCharacters.Deal(false, 0, true)).stream().noneMatch(r -> r.character().tech().peopled()));
        check("dealing changes nothing about the ground", StarPlanets.roll(peopled).get(0).script().equals(StarPlanets.roll(peopled, new PlanetCharacters.Deal(true, 0, true)).get(0).script()));
    }

    static void none(List<List<PlanetRecipe>> rolled) {
        PlanetRecipe living = rolled.stream().flatMap(List::stream).filter(r -> !r.life().isNone()).findFirst().orElseThrow();
        PlanetRecipe dead = rolled.stream().flatMap(List::stream).filter(r -> r.life().isNone()).findFirst().orElseThrow();
        PlanetRecipe oldLiving = strip(living), oldDead = strip(dead);
        PlanetCharacter c = oldLiving.character();
        check("a recipe saved before characters has none dealt", oldLiving.dealt().isEmpty());
        check("and reads as wild with a home day, an empty sky, clear, fair, no giant and plain",
                c.tech() == Tech.WILD && c.people().isEmpty() && c.day().equals(PlanetCharacter.Day.HOME_DAY) && c.sky().equals(PlanetCharacter.Sky.EMPTY)
                        && c.weather().equals(PlanetCharacter.Weather.CLEAR) && c.grade() == Grade.FAIR && !c.giant() && c.ecology() == Ecology.PLAIN);
        check("a dead one reads as NONE", oldDead.character().tech() == Tech.NONE);
        boolean bad = false;
        try {
            new PlanetCharacter(Tech.TRIBE, Optional.empty(), PlanetCharacter.Day.HOME_DAY, PlanetCharacter.Sky.EMPTY, PlanetCharacter.Weather.CLEAR, Grade.FAIR, false, Ecology.PLAIN);
        } catch (IllegalArgumentException e) {
            bad = true;
        }
        check("a tribe world without a people is refused", bad);
    }

    static void upgrade(List<List<PlanetRecipe>> rolled) {
        PlanetRecipe fresh = rolled.stream().flatMap(List::stream).filter(r -> r.character().tech().peopled()).findFirst().orElseThrow();
        PlanetRecipe saved = strip(fresh).withHazards(List.of()); // as it was saved, before hazards were dealt
        PlanetCharacter up = PlanetCharacters.upgrade(saved, fresh.character());
        check("an old planet gains its people, day, sky and weather",
                up.tech().peopled() && up.day().equals(fresh.character().day()) && up.sky().equals(fresh.character().sky()) && up.weather().equals(fresh.character().weather()));
        check("but not a grade, a giant or an ecology", up.grade() == Grade.FAIR && !up.giant() && up.ecology() == Ecology.PLAIN);
        check("and its hazards and ground stay as they were", saved.withCharacter(up).hazards().equals(saved.hazards()) && saved.withCharacter(up).script().equals(saved.script()));
        for (Spin spin : List.of(Spin.NIGHT, Spin.DUSK, Spin.NOON)) {
            PlanetCharacter locked = fresh.character().withDay(new PlanetCharacter.Day(PlanetCharacter.Day.HOME, spin));
            check("a kept planet is never given a sun standing at " + spin, PlanetCharacters.upgrade(saved, locked).day().equals(PlanetCharacter.Day.HOME_DAY));
        }
        // A made planet under a double red dwarf, saved before the lock reached such stars: whatever its star deals it
        // now, its kept recipe's day stands, and an upgrade never gives it a standing sun.
        int rr = 0;
        while (StarPairs.of(rr, 3, 4).primary() != Star.Kind.RED) rr++;
        Star reds = new Star(rr, 3, 4, "Reds", Star.Kind.BINARY, Star.Role.NONE, -1, List.of(), 0, -1);
        int lockedAt = 0;
        while (!PlanetCharacters.day(reds, lockedAt).locked()) lockedAt++;
        PlanetRecipe made = fresh.withCharacter(fresh.character().withDay(new PlanetCharacter.Day(30_000, Spin.TURNING)));
        PlanetCharacter dealtNow = fresh.character().withDay(PlanetCharacters.day(reds, lockedAt));
        check("a made planet keeps its turning day under a double red dwarf", made.character().day().equals(new PlanetCharacter.Day(30_000, Spin.TURNING))
                && dealtNow.day().locked() && !PlanetCharacters.upgrade(saved, dealtNow).day().locked());
        PlanetCharacter longDay = fresh.character().withDay(new PlanetCharacter.Day(48_000, Spin.TURNING));
        check("but keeps a dealt length", PlanetCharacters.upgrade(saved, longDay).day().length() == 48_000);
        PlanetRecipe deadSaved = strip(fresh).withLife(PlanetRecipe.Life.NONE);
        check("an old dead planet gains no people", PlanetCharacters.upgrade(deadSaved, fresh.character()).tech() == Tech.NONE);
        check("the upgrade is the same twice", up.equals(PlanetCharacters.upgrade(saved, fresh.character())));

        PlanetCharacter c = fresh.character();
        List<Place> places = c.people().orElseThrow().places();
        check("dropping every place leaves a wild planet", PlanetCharacters.without(c, p -> false).tech() == Tech.WILD);
        check("dropping none changes nothing", PlanetCharacters.without(c, p -> true).equals(c));
        if (places.size() > 1) check("dropping one keeps the rest", PlanetCharacters.without(c, p -> p != places.get(0)).people().orElseThrow().places().size() == places.size() - 1);
        PlanetCharacter nations = c.withPeople(Tech.NATIONS, Optional.of(new PlanetCharacter.People(1, "ape", 0,
                List.of(new Place(0, 0, 0, 30, 0), new Place(400, 0, 0, 30, 1), new Place(0, 400, 0, 30, 0)))));
        check("a nations world left with one nation has a city's tech", PlanetCharacters.without(nations, p -> p.nation() == 0).tech() == Tech.CITY);
    }

    /** A recipe as it was saved before characters and dealt hazards. */
    static PlanetRecipe strip(PlanetRecipe r) {
        return new PlanetRecipe(r.id(), r.name(), r.seed(), r.archetype(), r.gravity(), r.hazards(), r.seaLevel(), r.fluid(), r.palette(), r.skyColor(), r.fogColor(),
                r.ground(), r.script(), r.life(), r.kind(), r.sites());
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            if (System.getenv("CHARACTER_VERBOSE") != null) System.out.println("ok   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }
}
