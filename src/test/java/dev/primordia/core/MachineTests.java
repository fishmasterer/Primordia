package dev.primordia.core;

import dev.primordia.core.civ.rival.RivalCityLayout.Wall;
import dev.primordia.core.civ.war.ForceDoor;
import dev.primordia.core.civ.war.MachineRules;
import dev.primordia.core.civ.war.MachineTuning;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** War vehicles in a siege: what they are worth, how people on foot take them, and the Hall's doors. */
final class MachineTests {
    private MachineTests() {}

    private static void check(String name, boolean ok) {
        CivTests.check("machines: " + name, ok);
    }

    private static boolean is(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    static void run() {
        check("each adds less than the one before", is(MachineRules.strength(24, 1), 28.8) && is(MachineRules.strength(24, 2), 32.4) && is(MachineRules.strength(24, 3), 34.8) && is(MachineRules.strength(24, 4), 36));
        check("a fifth adds nothing", MachineRules.strength(24, 9) == MachineRules.strength(24, 4));
        check("machines without soldiers are worth nothing", MachineRules.strength(0, 4) == 0 && MachineRules.strength(-3, 4) == 0);
        check("at a village there is nothing for them to break", MachineRules.working(4, Wall.NONE) == 0 && MachineRules.working(4, Wall.PALISADE) == 2 && MachineRules.working(7, Wall.STONE) == 4 && MachineRules.working(1, Wall.STONE) == 1);
        check("against 20 one brings 30 alone and 25 with a ram", MachineRules.bring(20, 0, 1.5) == 30 && MachineRules.bring(20, 1, 1.5) == 25 && MachineRules.strength(25, 1) >= 30);
        check("at home three crewed ones count, 4 Defenders each", MachineRules.atHome(0) == 0 && MachineRules.atHome(2) == 8 && MachineRules.atHome(7) == 12);

        // A street from north to south, a house across it with an arch 5 wide, and a yard behind: the doors are round the corner in there.
        dev.primordia.core.civ.war.EngineWay.Ground town = (x, z, from) -> z >= 10 && z <= 16 && Math.abs(x) > 2 || Math.abs(x) > 12 || z < 0 || z > 30 ? dev.primordia.core.civ.war.EngineWay.NONE : z > 20 ? 1 : 0;
        var way = dev.primordia.core.civ.war.EngineWay.plan(town, 2.8, 0.5, 0, 1.5, 9.5, 24.5, 4);
        check("a ram goes under the arch, in the middle of it, and up a step to the doors", way != null && way.spots().stream().allMatch(s -> s.z() < 9 || s.z() > 17 || Math.abs(s.x()) <= 1) && way.spots().getLast().y() == 1 && Math.hypot(way.spots().getLast().x() - 9, way.spots().getLast().z() - 24) <= 4);
        var bend = way == null ? null : way.next(0.5, 12.5);
        check("and cuts no corner", bend != null && bend.z() > 12 && Math.abs(0.5 + bend.x() * Math.min(1, 6.0 / (bend.z() - 12)) - 0.5) <= 1.2 && way.left(0.5, 1.5) > way.left(0.5, 12.5));
        check("one too wide for it has no way", dev.primordia.core.civ.war.EngineWay.plan(town, 5.8, 0.5, 0, 1.5, 9.5, 24.5, 4) == null);

        var alone = new ForceDoor(20, 0, 20, Wall.STONE);
        check("the card says how many soldiers to bring", alone.way() == dev.primordia.core.civ.rival.WayIn.SHUT && alone.bring() == 30 && alone.lines().size() == 1);
        var iron = new ForceDoor(0, 4, 20, Wall.STONE);
        check("four machines and nobody on foot are shut out", iron.way() == dev.primordia.core.civ.rival.WayIn.SHUT && iron.lines().getFirst().contains("must be beaten by people") && iron.lines().size() == 1);
        var both = new ForceDoor(25, 1, 20, Wall.STONE);
        check("a ram makes 25 as good as 30", both.way() == dev.primordia.core.civ.rival.WayIn.HALF && both.sure() == 34 && both.lines().getLast().contains("20% more"));
        var card = new dev.primordia.core.civ.rival.Doors(20, 25, 1, 50, 0);
        check("the place card counts as the city's card does", card.way(dev.primordia.core.civ.rival.Bar.FORCE) == both.way() && card.needed(false) == both.sure() && card.needed(true) == both.bring());
        check("a village has nothing for one to break", new ForceDoor(5, 3, 5, Wall.NONE).army() == 5 && new ForceDoor(5, 3, 5, Wall.NONE).lines().getLast().contains("count for nothing"));
        check("all it says of Force is found by its first word", java.util.stream.Stream.of(alone, iron, both).allMatch(d -> d.lines().stream().allMatch(l -> l.startsWith("Force"))));
        check("crewed vehicles at home stand before the wall", dev.primordia.core.civ.war.CityDefence.of(30, 0, 0, 0, 0, 0, Wall.PALISADE, 2).sum() == 48);

        // A vehicle that goes south (yaw 0) at the origin, 1.6 wide, and people 0.6 wide.
        double half = 1.1;
        double[] by = MachineRules.aside(0.3, 2, 0, half);
        check("somebody ahead steps to the side they are nearer to", by != null && is(by[1], 0) && 0.3 + by[0] > half);
        by = MachineRules.aside(-0.3, 2, 0, half);
        check("to the other side as well", by != null && -0.3 + by[0] < -half);
        check("nobody behind it, beside it or far ahead moves", MachineRules.aside(0, -1, 0, half) == null && MachineRules.aside(1.5, 2, 0, half) == null && MachineRules.aside(0, 4.5, 0, half) == null);
        by = MachineRules.aside(-2, 0.2, 90, half);
        check("and the same when it goes west", by != null && is(by[0], 0) && 0.2 + by[1] > half);

        check("four beside it keep everybody off", MachineRules.climbOn(4, 0) == 0 && MachineRules.climbOn(3, 0) == 3 && MachineRules.climbOn(3, 2) == 1 && MachineRules.climbOn(0, 5) == 0);
        check("an open cart with two aboard goes in 22 seconds", is(MachineRules.boarding(2, false, false), 22));
        check("a closed cabin with four in it takes near a minute", is(MachineRules.boarding(4, true, false), 58));
        double plain = MachineRules.boarding(4, false, false), plated = MachineRules.boarding(4, false, true);
        check("plates slow it a little, a cabin a lot", plated > plain && plated < 1.25 * plain && plated < MachineRules.boarding(4, true, false));
        check("one alone takes three times as long for the crew", is(MachineRules.onCrew(1, false, false) * 3, MachineRules.onCrew(3, false, false)) && MachineRules.onCrew(6, false, false) == MachineRules.onCrew(3, false, false));

        check("a camp's ram falls short at stone only, and not with plates, a machine that pins or a breach", MachineRules.fallsShort(true, false, 0, false) && !MachineRules.fallsShort(false, false, 0, false)
                && !MachineRules.fallsShort(true, true, 0, false) && !MachineRules.fallsShort(true, false, 1, false) && !MachineRules.fallsShort(true, false, 0, true));

        check("eight inside and four in the gateway hold it while fewer than four guards are about", MachineRules.held(8, 4, 3, 20) && !MachineRules.held(7, 4, 3, 20) && !MachineRules.held(8, 3, 3, 20) && !MachineRules.held(8, 4, 4, 20));
        check("with the last guard gone whoever is inside holds it", MachineRules.held(1, 0, 0, 0) && !MachineRules.held(0, 0, 0, 0));

        double lost = 0;
        int blows = 0;
        for (; lost < 1; blows++) lost = MachineRules.struckDoors(lost, 20);
        check("the Hall's doors take twenty blows of a ram", blows == 20 && MachineRules.doorsLeft(lost) == 0 && MachineRules.doorsLeft(0.9999) == 1);
        check("Force stands at 60 with the last defender beaten, and the doors are the rest", MachineRules.force(0, 0) == 0 && MachineRules.force(0.5, 0) == 30 && MachineRules.force(0.99, 1) < 60 && MachineRules.force(1, 0) == 60 && MachineRules.force(1, 0.5) == 80 && MachineRules.force(1, 1) == 100);

        var problems = new ArrayList<String>();
        var t = MachineTuning.read(Map.of("escort", 6.0, "nonsense", 1.0), problems);
        check("a pack's numbers are read by name", t.escort() == 6 && t.boarders() == 3 && problems.size() == 1);
        try (var in = MachineTests.class.getResourceAsStream("/data/primordia/civ_tuning.json")) {
            var o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonObject("siege_machines");
            var section = new HashMap<String, Double>();
            o.entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            problems.clear();
            check("the mod's own file says the usual numbers", MachineTuning.read(section, problems).equals(MachineTuning.USUAL) && problems.isEmpty() && section.size() == MachineTuning.class.getRecordComponents().length);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
