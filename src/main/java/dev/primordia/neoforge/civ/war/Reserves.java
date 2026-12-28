package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.Squad;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * The part of a large garrison that waits behind its walls during an assault (docs/sieges.md, "Reserves"): only so many defenders have a place
 * in the world at a time, and as they fall or run the others come up from the streets to the same line. Whoever they step in for is carried off.
 */
final class Reserves {
    /** So many come up at once, and ticks until the next do: whoever fell lies there for a moment first. */
    private static final int AT_ONCE = 6, EVERY = 5 * SiegeRules.SECOND;

    /** Ticks since any came up. */
    private int since;

    /** Somewhere a guard was posted as the assault began. */
    private record Place(GuardRules.Line line, SiegeRules.Gate gate, net.minecraft.core.BlockPos post) {}

    private final List<Place> places = new ArrayList<>();
    /** How many of the garrison and of its militia wait to step in. */
    private int guards, militia;
    /** Those who were carried off, to be written down with the others who fell. */
    final List<Squad> carried = new ArrayList<>();

    /** A new garrison is on its lines: everybody of the city who has no post there waits. */
    void wait(int guards, int militia) {
        this.guards = guards;
        this.militia = militia;
    }

    void placed(GuardRules.Line line, SiegeRules.Gate side, net.minecraft.core.BlockPos post) {
        places.add(new Place(line, side, post));
    }

    int left() {
        return guards + militia;
    }

    /** One second: the next come up while fewer than {@code most} fight. */
    void tick(ServerLevel level, RivalCity c, Sieges.Geo g, Sieges.Night n, int most) {
        since += SiegeRules.SECOND;
        if (left() == 0 || places.isEmpty() || since < EVERY) return;
        since = 0;
        int up = CityGuards.fighting(level, n).size();
        for (int i = 0; i < AT_ONCE && left() > 0 && up + i < most; i++) {
            boolean soldier = guards > 0;
            GuardRules.Line line = soldier && lacks(level, n, GuardRules.Line.WALL) ? GuardRules.Line.WALL : g.walled() ? GuardRules.Line.GATE : GuardRules.Line.SQUARE;
            List<Place> of = places.stream().filter(p -> p.line == line).toList();
            Place p = (of.isEmpty() ? places : of).get(level.random.nextInt(of.isEmpty() ? places.size() : of.size()));
            CityGuards.carryOff(level, n);
            CityGuards.comesUp(level, c, g, n, p.gate, line, p.post, soldier);
            if (soldier) guards--; else militia--;
        }
    }

    private boolean lacks(ServerLevel level, Sieges.Night n, GuardRules.Line line) {
        return CityGuards.on(level, n, line) < places.stream().filter(p -> p.line == line).count();
    }
}
