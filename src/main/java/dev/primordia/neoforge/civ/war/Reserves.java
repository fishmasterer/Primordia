package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * The part of a large garrison that waits behind its walls during an assault (docs/sieges.md, "Reserves"): only {@link GuardRules#AT_ONCE} of it
 * stand in the world at a time, and as they fall the others come up from the streets, to the same line or into the same wave. Whoever they
 * step in for is carried off, and out of this fight.
 */
final class Reserves {
    /** So many come up at once, and ticks until the next do: whoever fell lies there for a moment first. */
    private static final int AT_ONCE = 6, EVERY = 5 * SiegeRules.SECOND;

    /** Ticks since any came up. */
    private int since;

    /** Somewhere a guard was posted as the assault began. */
    private record Place(GuardRules.Line line, SiegeRules.Gate gate, net.minecraft.core.BlockPos post) {}

    private final List<Place> places = new ArrayList<>();
    /** How many wait to step in on the wall, at the ways in and in the square; from the second wave on they are one. */
    private int wall, gate, square;
    /** Those who were carried off, to be written down with the others who fell. */
    final List<Squad> carried = new ArrayList<>();

    /** A new garrison is on its lines: everybody of the city who has no post there waits. */
    void wait(GuardRules.Split more) {
        wall = more.wall();
        gate = more.gate();
        square = more.square();
    }

    void placed(GuardRules.Line line, SiegeRules.Gate side, net.minecraft.core.BlockPos post) {
        places.add(new Place(line, side, post));
    }

    int left() {
        return wall + gate + square;
    }

    /** How many of them belong to a wave: the square's own to the first, then half of all who are left, then the rest. */
    int forWave(int number) {
        int n = number == 1 ? square : number == 2 ? (left() + 1) / 2 : left();
        if (number == 1) square = 0;
        else {
            int rest = left() - n;
            wall = gate = 0;
            square = rest;
        }
        return n;
    }

    /** One second of the wall and the ways in, until the garrison is called to the square. */
    void tick(ServerLevel level, RivalCity c, Sieges.Geo g, Sieges.Night n) {
        since += SiegeRules.SECOND;
        if (n.wave != null && n.wave.number > 1 || since < EVERY) return;
        if (n.wave == null) since = 0; // else those of the wave come next, in the same second
        for (int i = 0; i < AT_ONCE && wall + gate > 0; i++) {
            GuardRules.Line line = gate > 0 && lacks(level, n, GuardRules.Line.GATE) ? GuardRules.Line.GATE : wall > 0 && lacks(level, n, GuardRules.Line.WALL) ? GuardRules.Line.WALL : null;
            if (line == null) return;
            List<Place> of = places.stream().filter(p -> p.line == line).toList();
            Place p = of.get(level.random.nextInt(of.size()));
            // One who fell back from the line still fights elsewhere: then nobody steps in until somebody has fallen.
            if (CityGuards.carryOff(level, n, line) == null && CityGuards.carryOff(level, n, null) == null && CityGuards.all(level, n).size() >= GuardRules.AT_ONCE) return;
            CityGuards.comesUp(level, c, g, n, p.gate, line, p.post);
            if (line == GuardRules.Line.GATE) gate--; else wall--;
        }
    }

    private boolean lacks(ServerLevel level, Sieges.Night n, GuardRules.Line line) {
        return CityGuards.on(level, n, line) < places.stream().filter(p -> p.line == line).count();
    }

    /** One second of a wave: those who wait for it come into the square, up to as many as it began with. */
    static void join(ServerLevel level, RivalCity c, Sieges.Geo g, Sieges.Night n, Storm.Wave w, int up) {
        if (n.reserves.since < EVERY && up > 0) return;
        n.reserves.since = 0;
        for (int i = 0; i < AT_ONCE && w.waits > 0 && up + i < w.began; i++) {
            CreatureEntity off = CityGuards.carryOff(level, n, null);
            if (off != null && w.members.remove(off.getUUID())) w.gone++;
            SiegeRules.Gate side = SiegeRules.Gate.values()[w.waits % 4];
            CreatureEntity e = CityGuards.comesUp(level, c, g, n, side, GuardRules.Line.SQUARE, CityGuards.squareSpot(level, g, side));
            w.waits--;
            if (e == null) continue;
            CityGuards.charge(level, e);
            w.members.add(e.getUUID());
        }
    }
}
