package dev.primordia.core;

import dev.primordia.core.civ.rival.Pacts;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.people.Chain;
import dev.primordia.core.people.Chain.Kin;
import dev.primordia.core.people.Chain.Link;
import dev.primordia.core.people.ChainTuning;
import dev.primordia.core.people.GiftFood;
import dev.primordia.core.people.Greeting;
import dev.primordia.core.people.Greeting.How;
import dev.primordia.core.people.WarWays;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.Taste;
import dev.primordia.core.wild.WildPool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Peoples in the food chain ({@link Chain}), how they go to war for it ({@link WarWays}), and what they make of a greeting and a gift. */
final class ChainTests {
    private ChainTests() {}

    private static void check(String name, boolean ok) {
        CivTests.check("chain: " + name, ok);
    }

    private static Kin kin(Diet diet, double health, WayOfLife way) {
        return new Kin(diet, health, way, Dwelling.LAND);
    }

    private static boolean both(Kin a, Kin b, Link l) {
        return Chain.between(a, b) == l && Chain.between(b, a) == l.turned();
    }

    static void run() {
        Kin pack = kin(Diet.CARNIVORE, 10, WayOfLife.PACK), stalker = kin(Diet.CARNIVORE, 10, WayOfLife.STALKER);
        check("a hunter preys on what is up to half as large again", both(stalker, kin(Diet.HERBIVORE, 15, WayOfLife.HERD), Link.HUNTS) && both(stalker, kin(Diet.HERBIVORE, 15.1, WayOfLife.HERD), Link.NONE));
        check("a pack on more than twice its size", both(pack, kin(Diet.HERBIVORE, 22.5, WayOfLife.HERD), Link.HUNTS) && both(pack, kin(Diet.HERBIVORE, 22.6, WayOfLife.HERD), Link.NONE));
        check("nobody preys on a tank", both(pack, kin(Diet.HERBIVORE, 5, WayOfLife.TANK), Link.NONE));
        check("only who eats nothing but meat preys on others", both(kin(Diet.OMNIVORE, 30, WayOfLife.PACK), kin(Diet.HERBIVORE, 10, WayOfLife.HERD), Link.NONE));
        check("two hunters who could take each other are rivals", both(pack, stalker, Link.RIVALS) && both(pack, pack, Link.RIVALS));
        check("a large hunter preys on a small one", both(pack, kin(Diet.CARNIVORE, 4, WayOfLife.STALKER), Link.HUNTS));
        check("two of one diet and one land are rivals", both(kin(Diet.HERBIVORE, 10, WayOfLife.HERD), kin(Diet.HERBIVORE, 40, WayOfLife.TANK), Link.RIVALS));
        check("plants and both don't get in each other's way", both(kin(Diet.HERBIVORE, 10, WayOfLife.HERD), kin(Diet.OMNIVORE, 10, WayOfLife.SCAVENGER), Link.NONE));
        Kin sea = new Kin(Diet.HERBIVORE, 40, WayOfLife.SCHOOL, Dwelling.WATER), caves = new Kin(Diet.HERBIVORE, 40, WayOfLife.BURROWER, Dwelling.UNDERGROUND);
        check("land, sea and caves are apart, whatever they eat", both(sea, caves, Link.APART) && both(sea, kin(Diet.HERBIVORE, 10, WayOfLife.HERD), Link.APART) && both(caves, kin(Diet.OMNIVORE, 10, WayOfLife.PACK), Link.APART));
        check("who lives in the air lives over the land", both(new Kin(Diet.HERBIVORE, 10, WayOfLife.WING, Dwelling.AIR), kin(Diet.HERBIVORE, 10, WayOfLife.HERD), Link.RIVALS));
        check("but a hunter finds its prey there too", both(new Kin(Diet.CARNIVORE, 40, WayOfLife.PACK, Dwelling.WATER), kin(Diet.HERBIVORE, 10, WayOfLife.HERD), Link.HUNTS));
        List<Kin> all = new ArrayList<>();
        for (long world = 1; world <= 10; world++) for (int i = 0; i < 4; i++) all.add(Kin.of(dev.primordia.core.people.People.Body.of(PeopleTests.people(world, 0, i, WildPool.THIRD), RealParts.PARTS), Dwelling.LAND));
        boolean turned = true;
        for (Kin a : all) for (Kin b : all) turned &= Chain.between(a, b) == Chain.between(b, a).turned();
        check("from the other side it is always the same, turned round", turned);

        check("what each thinks of the other", Chain.feels(Link.HUNTED) == -20 && Chain.feels(Link.HUNTS) == -10 && Chain.feels(Link.RIVALS) == -10 && Chain.feels(Link.APART) == 10 && Chain.feels(Link.NONE) == 0);
        check("its hunter looks a quarter stronger", Chain.fear(Link.HUNTED) == 1.25 && Chain.fear(Link.HUNTS) == 1 && Chain.fear(Link.RIVALS) == 1);
        for (Link l : Link.values()) if (l != Link.NONE) check("there are words for " + l, CivTests.LANG.contains("\"primordia.ui.its_people.chain." + l.id() + "\""));
        for (WayOfLife w : WayOfLife.values()) check("the war map has words for " + w, CivTests.LANG.contains("\"primordia.msg.civ.war_map.way." + w.id() + "\""));
        tuning();
        fear();
        wars();
        greetings();
        gifts();
    }

    private static void tuning() {
        List<String> problems = new ArrayList<>();
        Map<String, Double> m = new LinkedHashMap<>(Map.of("to_hunter", -35.0, "nonsense", 1.0));
        ChainTuning t = ChainTuning.read(m, problems);
        check("the file changes a number, keeps the rest and names what it doesn't know", t.of(ChainTuning.Key.TO_HUNTER) == -35 && t.of(ChainTuning.Key.TO_PREY) == -10 && problems.equals(List.of("unknown chain number nonsense")));
        ChainTuning.use(t);
        check("and it counts from then on", Chain.feels(Link.HUNTED) == -35);
        ChainTuning.use(ChainTuning.USUAL);
        try (var in = ChainTests.class.getResourceAsStream("/data/primordia/civ_tuning.json")) {
            Map<String, Double> section = new LinkedHashMap<>();
            com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonObject("chain").entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            ChainTuning file = ChainTuning.read(section, problems);
            check("the file that ships holds every number, at its usual value", problems.size() == 1 && section.size() == ChainTuning.Key.values().length
                    && java.util.Arrays.stream(ChainTuning.Key.values()).allMatch(k -> file.of(k) == ChainTuning.USUAL.of(k)));
        } catch (java.io.IOException e) {
            check("the file reads", false);
        }
    }

    private static void fear() {
        UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3);
        List<Pacts.Side> equal = List.of(new Pacts.Side(a, 2.4), new Pacts.Side(b, 2), new Pacts.Side(c, 2));
        // 1.4 for half the border, 0.4, and 1.2 times as strong: 3.1, which is enough. A little less, and only its prey fears it.
        List<Pacts.Side> near = List.of(new Pacts.Side(a, 2), new Pacts.Side(b, 2), new Pacts.Side(c, 2));
        check("an equal is nobody to fear", Pacts.feared(near.get(1), near, (x, y) -> 0.5).isEmpty() && Pacts.feared(equal.get(1), equal, (x, y) -> 0.5).isPresent());
        check("unless it could eat you", Pacts.feared(near.get(1), near, (x, y) -> 0.5, (x, y) -> y.equals(a) ? 1.25 : 1).filter(t -> t.by().equals(a)).isPresent());
        Pacts.World plain = new Pacts.World() {
            @Override public double border(UUID us, UUID them) { return 0.5; }
            @Override public double opinion(UUID us, UUID them) { return 0; }
            @Override public boolean war(UUID x, UUID y) { return false; }
            @Override public boolean trade(UUID x, UUID y) { return false; }
        }, afraid = new Pacts.World() {
            @Override public double border(UUID us, UUID them) { return 0.5; }
            @Override public double opinion(UUID us, UUID them) { return 10; }
            @Override public boolean war(UUID x, UUID y) { return false; }
            @Override public boolean trade(UUID x, UUID y) { return false; }
            @Override public double fear(UUID us, UUID them) { return them.equals(a) ? 1.25 : 1; }
        };
        check("two who are hunted by the same neighbour stand together", Pacts.worth(near.get(1), near.get(2), near, plain) < 0 && Pacts.worth(near.get(1), near.get(2), near, afraid) >= Pacts.ENOUGH);
    }

    private static void wars() {
        for (WayOfLife w : List.of(WayOfLife.TANK, WayOfLife.SCAVENGER)) for (Link l : Link.values()) check(w + " never begins a war: " + l, !WarWays.begins(w, l, 100, true));
        for (WayOfLife w : List.of(WayOfLife.PACK, WayOfLife.STALKER, WayOfLife.WING, WayOfLife.BURROWER)) check(w + " needs no reason but the sum", WarWays.begins(w, Link.NONE, 0, false));
        for (WayOfLife w : List.of(WayOfLife.HERD, WayOfLife.SCHOOL)) {
            check(w + " begins none by itself", !WarWays.begins(w, Link.NONE, 100, false) && !WarWays.begins(w, Link.HUNTS, 100, false) && !WarWays.begins(w, Link.RIVALS, 90, false));
            check(w + " does against who struck it", WarWays.begins(w, Link.NONE, 0, true));
            check(w + " does against its hunter, if it dislikes it enough", WarWays.begins(w, Link.HUNTED, 41, false) && !WarWays.begins(w, Link.HUNTED, 40, false));
        }
        check("a blow is remembered for ten dawns", WarWays.remembers() == 10);
        check("a pack goes for its prey sooner, and for who is fighting already", WarWays.enough(WayOfLife.PACK, Link.HUNTS) == 0.8 && WarWays.enough(WayOfLife.PACK, Link.RIVALS) == 1 && WarWays.enough(WayOfLife.STALKER, Link.HUNTS) == 1
                && WarWays.eyes(WayOfLife.PACK, true) == 2 && WarWays.eyes(WayOfLife.PACK, false) == 1 && WarWays.eyes(WayOfLife.WING, true) == 1);
        check("a stalker's war goes ahead half as often", WarWays.chance(WayOfLife.STALKER) == 0.5 && WarWays.chance(WayOfLife.PACK) == 1);
        check("a tank hears of peace from the twentieth dawn", !WarWays.hearsOfPeace(WayOfLife.TANK, 19) && WarWays.hearsOfPeace(WayOfLife.TANK, 20) && WarWays.hearsOfPeace(WayOfLife.HERD, 0));
        check("a herd that lost a city in the war tires less", Math.abs(WarWays.tired(WayOfLife.HERD, 0.5, true) - 0.65) < 1e-9 && WarWays.tired(WayOfLife.HERD, 0.5, false) == 0.5 && WarWays.tired(WayOfLife.PACK, 0.5, true) == 0.5);
    }

    private static void greetings() {
        Taste taste = new Taste(List.of(Display.CALL, Display.GLOW), Display.FLARE, 4, "minecraft:beef");
        check("a display they like, as strong as theirs", Greeting.judge(taste, Display.CALL, 4) == How.LIKED && Greeting.worth(How.LIKED) == 3);
        check("one they like, but weak", Greeting.judge(taste, Display.GLOW, 3) == How.WEAK && Greeting.worth(How.WEAK) == 1);
        check("one that says nothing to them, and none at all", Greeting.judge(taste, Display.DANCE, 6) == How.PLAIN && Greeting.worth(How.PLAIN) == 0 && Greeting.judge(taste, null, 0) == How.SILENT && Greeting.worth(How.SILENT) == 0);
        check("one they dislike, however well it is done", Greeting.judge(taste, Display.FLARE, 6) == How.DISLIKED && Greeting.worth(How.DISLIKED) == -3);
        check("a display the body doesn't have is none", Greeting.judge(taste, Display.CALL, 0) == How.SILENT);
        check("the mood they stand in is answered by what they like", taste.likes(Greeting.mood(taste)) && dev.primordia.core.anim.BodyTalk.mood(Greeting.mood(taste)).answer().equals(java.util.Optional.of(Greeting.mood(taste))));
        check("once in three days", Greeting.due(0, 0) && !Greeting.due(Greeting.kept(0), 0) && !Greeting.due(Greeting.kept(5), 7) && Greeting.due(Greeting.kept(5), 8));
        for (How h : How.values()) check("there are words for a greeting that is " + h, CivTests.LANG.contains("\"primordia.msg.civ.greet.how." + h.id() + "\""));
        for (Display d : Display.values()) check("and for " + d, CivTests.LANG.contains("\"primordia.msg.civ.greet.mood." + d.name().toLowerCase(java.util.Locale.ROOT) + "\"") && CivTests.LANG.contains("\"primordia.msg.civ.greet.display." + d.name().toLowerCase(java.util.Locale.ROOT) + "\""));
    }

    private static void gifts() {
        Taste beef = new Taste(List.of(Display.CALL, Display.GLOW), Display.FLARE, 4, "minecraft:beef"), apples = new Taste(List.of(Display.CALL, Display.GLOW), Display.FLARE, 4, "minecraft:apple");
        check("their favourite food counts double", GiftFood.counts("minecraft:beef", Diet.CARNIVORE, beef) == 2 && GiftFood.counts("minecraft:apple", Diet.HERBIVORE, apples) == 2);
        check("other food they eat counts for what it is worth", GiftFood.counts("minecraft:cod", Diet.CARNIVORE, beef) == 1 && GiftFood.counts("minecraft:wheat", Diet.HERBIVORE, apples) == 1 && GiftFood.counts("minecraft:wheat", Diet.OMNIVORE, beef) == 1);
        check("what they can't eat counts for nothing", GiftFood.counts("minecraft:wheat", Diet.CARNIVORE, beef) == 0 && GiftFood.counts("minecraft:bread", Diet.CARNIVORE, beef) == 0 && GiftFood.counts("minecraft:porkchop", Diet.HERBIVORE, apples) == 0);
        check("anything else is a gift to anybody", GiftFood.counts("minecraft:iron_ingot", Diet.CARNIVORE, beef) == 1 && GiftFood.counts("minecraft:leather", Diet.HERBIVORE, apples) == 1);
        check("a body with no mouth minds nothing", GiftFood.counts("minecraft:beef", Diet.NONE, apples) == 1);
        List<String> beside = GiftFood.beside(dev.primordia.core.civ.rival.RivalCityRules.GOODS);
        check("every favourite can be given, if the market deals in it or not", beside.contains("minecraft:apple") && beside.contains("minecraft:bread") && beside.contains("minecraft:mutton") && !beside.contains("minecraft:beef") && !beside.contains("minecraft:cod"));
    }
}
