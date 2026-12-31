package dev.primordia.core.civ.war;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.rival.RivalCityLayout.Wall;
import dev.primordia.core.civ.rival.WayIn;

import java.util.ArrayList;
import java.util.List;

/**
 * What stands between a town's army and a city by Force, in words that say what to do about it: how many soldiers to bring, what the machines
 * among them are worth, and that machines alone take nothing (docs/sieges.md, "Machines and people"). Pure.
 *
 * @param soldiers  everybody the town could send on foot
 * @param machines  its war vehicles
 * @param defenders the city's
 */
public record ForceDoor(double soldiers, int machines, int defenders, Wall wall) {
    /** How many of the machines have something to break there. */
    public int working() {
        return MachineRules.working(machines, wall);
    }

    /** What the army counts for. */
    public double army() {
        return MachineRules.strength(soldiers, working());
    }

    public WayIn way() {
        return WayIn.force(army(), defenders);
    }

    /** The fewest soldiers with whom it is half open, with the machines there are. */
    public int bring() {
        return Math.max(1, MachineRules.bring(defenders, working(), CivTuning.now().bars().defenders().half()));
    }

    /** The fewest with whom it is open. */
    public int sure() {
        return Math.max(1, MachineRules.bring(defenders, working(), CivTuning.now().bars().defenders().open()));
    }

    /** In a few words, short enough to stand under the bar. */
    public String brief() {
        return switch (way()) {
            case OPEN -> "Open. Your soldiers can take it";
            case HALF -> "Half open. " + sure() + " soldiers open it";
            case SHUT -> soldiers <= 0 ? "Shut. You bring no soldiers" : "Shut. Bring " + bring() + " soldiers";
        };
    }

    /** All there is to say, a sentence each. The first begins with "Force", by which the Atlas finds it. */
    public List<String> lines() {
        List<String> out = new ArrayList<>();
        out.add(switch (way()) {
            case OPEN -> "Force is open: your soldiers are enough against its " + defenders + " Defenders.";
            case HALF -> "Force is half open. " + sure() + " soldiers open it.";
            case SHUT -> soldiers <= 0 ? "Force is shut. Its " + defenders + " Defenders must be beaten by people, and you bring none." : "Force is shut. Bring " + bring() + " soldiers against its " + defenders + " Defenders.";
        });
        if (machines > 0 && soldiers > 0) out.add(wall == Wall.NONE ? "Force: war vehicles count for nothing there, because nothing is built there to break."
                : "Force: " + working() + (working() == 1 ? " war vehicle makes" : " war vehicles make") + " your soldiers count for " + Math.round(100 * (MachineRules.strength(1, working()) - 1)) + "% more.");
        return out;
    }
}
