package dev.primordia.core.civ.folk;

import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.TribeMember;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Who of a tribe become its town's first soldiers on the day it is founded (docs/squads.md, "Your tribe's fighters"): its guards, and its hunters
 * after them while there is room among the free guard. The last hunter goes on hunting. Pure.
 */
public final class FirstSoldiers {
    private FirstSoldiers() {}

    /**
     * @param most how many the free guard holds
     * @param able whether somebody could be a soldier: grown, no hero, and with a body that suits a troop
     */
    public static List<TribeMember> pick(List<TribeMember> members, int most, Predicate<TribeMember> able) {
        List<TribeMember> out = new ArrayList<>();
        for (TribeMember m : members) if (out.size() < most && m.kin() && m.role().equals(Roles.GUARD) && able.test(m)) out.add(m);
        long hunters = members.stream().filter(m -> m.role().equals(Roles.HUNTER)).count();
        for (TribeMember m : members)
            if (out.size() < most && hunters > 1 && m.kin() && m.role().equals(Roles.HUNTER) && able.test(m)) {
                out.add(m);
                hunters--;
            }
        return out;
    }
}
