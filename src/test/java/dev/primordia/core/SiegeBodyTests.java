package dev.primordia.core;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.SiegeBody;
import dev.primordia.core.part.StatCalculator;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Which bodies climb a city's wall and which ram its gate ({@link SiegeBody}). */
final class SiegeBodyTests {
    private SiegeBodyTests() {}

    private static void check(String name, boolean ok) {
        CivTests.check("siege bodies: " + name, ok);
    }

    static void run() {
        crossing();
        int all = 0, climb = 0, ram = 0, both = 0, heavy = 0;
        for (int row = 0; row < 12; row++) for (int i = 0; i < 40; i++) {
            Genome g = RealParts.species(7, row, i);
            CreatureProfile p = StatCalculator.profile(g, RealParts.PARTS);
            boolean c = p.abilities().contains(Abilities.CLIMB), r = p.abilities().contains(Abilities.RAM);
            all++;
            if (c) climb++;
            if (r) ram++;
            if (c && r) both++;
            if (SiegeBody.heavy(g)) heavy++;
        }
        String mix = climb + " climb, " + ram + " ram, " + both + " do both, " + heavy + " are heavy, of " + all;
        check("wild species are a mix: " + mix, climb > all / 5 && ram > all / 5 && climb < all * 2 / 3 && ram < all * 2 / 3 && climb + ram - both < all * 9 / 10);

        Genome plain = body(1.2, 0.4, "leg_stout", "leg_stout");
        check("a plain body does neither", climb(plain) == 0 && ram(plain) == 0);
        check("claws climb and horns ram", climb(body(1.2, 0.4, "leg_stout", "arm_claw")) == 1 && ram(body(1.2, 0.4, "leg_stout", "horns_ram")) == 1);
        check("six legs climb without claws", climb(body(1.2, 0.4, "leg_stout", "leg_stout", "leg_stout")) == 1);
        check("a heavy body rams without horns, and six legs don't carry it up", ram(body(3, 0.5, "leg_stout", "leg_stout", "leg_stout")) == 1 && climb(body(3, 0.5, "leg_stout", "leg_stout", "leg_stout")) == 0);
        check("but claws do", climb(body(3, 0.5, "leg_stout", "arm_claw")) == 1);
        check("a very light one rams nothing with horns", ram(body(0.6, 0.2, "leg_stout", "horns_ram")) == 0);
        check("a heavy one with horns is both", SiegeBody.both(body(3, 0.5, "leg_stout", "horns_ram"), RealParts.PARTS) && !SiegeBody.both(body(3, 0.5, "leg_stout"), RealParts.PARTS) && !SiegeBody.both(body(1.2, 0.4, "horns_ram"), RealParts.PARTS));
    }

    /** Fliers and diggers at a wall, and what a city has against them. */
    private static void crossing() {
        var how = java.util.Arrays.stream(new String[]{"swoopers", "delvers", "lurkers", "sand_levy"}).map(id -> dev.primordia.core.civ.war.WallCross.How.of(dev.primordia.core.civ.war.Troop.byId(id).orElseThrow().role())).toList();
        check("fliers go over, diggers under, and nobody else: " + how, how.equals(java.util.Arrays.asList(dev.primordia.core.civ.war.WallCross.How.OVER, dev.primordia.core.civ.war.WallCross.How.UNDER, null, null)));
        var answers = java.util.Arrays.stream(dev.primordia.core.people.WayOfLife.values()).map(dev.primordia.core.civ.war.WallCross::answer).toList();
        check("every answer to wings is some people's: " + answers, answers.containsAll(List.of(dev.primordia.core.civ.war.WallCross.Answer.values())) && dev.primordia.core.civ.war.WallCross.answer(null) == dev.primordia.core.civ.war.WallCross.Answer.NETS);
        check("earth all the way, or with one stone in it, can be dug", dev.primordia.core.civ.war.WallCross.dug(20, d -> true) && dev.primordia.core.civ.war.WallCross.dug(20, d -> d != 10));
        check("a seam of rock can't", !dev.primordia.core.civ.war.WallCross.dug(20, d -> d < 8 || d > 12));
        check("a net takes its time", !dev.primordia.core.civ.war.WallCross.throwsNet(100, 101) && dev.primordia.core.civ.war.WallCross.throwsNet(-10_000, 0));
        // A line opens to a body with the part for it, and only to that.
        for (String id : List.of("swoopers", "delvers")) {
            var troop = dev.primordia.core.civ.war.Troop.byId(id).orElseThrow();
            Genome without = body(1.2, 0.4, "leg_stout", "leg_stout"), with = body(1.2, 0.4, "leg_stout", part(troop));
            check(id + " need the part", !dev.primordia.core.civ.war.TroopTypes.of(without, RealParts.PARTS, "desert").serves(troop) && dev.primordia.core.civ.war.TroopTypes.of(with, RealParts.PARTS, "desert").serves(troop));
        }
    }

    /** A part that gives what a line asks of a body. */
    private static String part(dev.primordia.core.civ.war.Troop t) {
        String can = t.root().body().getFirst().can();
        return RealParts.ALL.values().stream().filter(p -> p.abilities().contains(can)).map(p -> p.id().substring(p.id().indexOf(':') + 1)).sorted().findFirst().orElseThrow();
    }

    private static int climb(Genome g) {
        return StatCalculator.profile(g, RealParts.PARTS).level(Abilities.CLIMB);
    }

    private static int ram(Genome g) {
        return StatCalculator.profile(g, RealParts.PARTS).level(Abilities.RAM);
    }

    /** A body so long and so thick, with pairs of these parts. */
    private static Genome body(double length, double radius, String... parts) {
        List<PartPlacement> on = new ArrayList<>();
        for (int i = 0; i < parts.length; i++) on.add(new PartPlacement("primordia:" + parts[i], 0.2 + 0.25 * i, 90, Vec3.ZERO, 1, true));
        return new Genome(Genome.CURRENT_FORMAT, new UUID(1, 2), "Test", new UUID(3, 4), List.of(new SpineSegment(0, radius, 0), new SpineSegment(0.5, radius, 0), new SpineSegment(1, radius, 0)), length, on, Paint.DEFAULT, 1, 0);
    }
}
