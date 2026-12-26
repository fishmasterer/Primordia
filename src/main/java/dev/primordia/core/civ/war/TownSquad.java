package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A player town's squad: the {@link Squad} and who is in it. Its size and its hurt always follow its members.
 *
 * @param barracks the plot of the Barracks that houses it ({@code CityPlan.Plot#key}), which stays when the building is raised
 * @param members  each member and the online day it is well again, 0 while it is
 * @param auto     whether citizens who suit it fill its empty places at dawn by themselves
 */
public record TownSquad(Squad squad, String barracks, Map<UUID, Long> members, boolean auto) {
    public TownSquad {
        members = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(members));
        squad = squad.withSize(members.size()).withHurt(members.values().stream().filter(back -> back > 0).toList());
    }

    public static TownSquad of(Squad squad, String barracks, Collection<UUID> who) {
        Map<UUID, Long> m = new LinkedHashMap<>();
        for (UUID id : who) if (m.size() < SquadTuning.now().size()) m.put(id, 0L);
        return new TownSquad(squad, barracks, m, true);
    }

    public TownSquad withAuto(boolean on) {
        return new TownSquad(squad, barracks, members, on);
    }

    public UUID id() {
        return squad.id();
    }

    /** The same members after something {@link SquadRules} did to the squad's rank, kind or pay. */
    public TownSquad with(Squad s) {
        return new TownSquad(s, barracks, members, auto);
    }

    public TownSquad join(UUID who) {
        if (squad.full() || members.containsKey(who)) return this;
        Map<UUID, Long> m = new LinkedHashMap<>(members);
        m.put(who, 0L);
        return new TownSquad(squad, barracks, m, auto);
    }

    public TownSquad without(Collection<UUID> who) {
        Map<UUID, Long> m = new LinkedHashMap<>(members);
        return m.keySet().removeAll(who) ? new TownSquad(squad, barracks, m, auto) : this;
    }

    /** Those of {@code fell} who are in this squad are out until {@code back}. */
    public TownSquad hurt(Collection<UUID> fell, long back) {
        Map<UUID, Long> m = new LinkedHashMap<>(members);
        m.replaceAll((id, was) -> fell.contains(id) ? Long.valueOf(Math.max(was, back)) : was);
        return new TownSquad(squad, barracks, m, auto);
    }

    /** A new day: whoever is well again serves again. */
    public TownSquad healed(long day) {
        Map<UUID, Long> m = new LinkedHashMap<>(members);
        m.replaceAll((id, back) -> back > day ? back : 0L);
        return m.equals(members) ? this : new TownSquad(squad, barracks, m, auto);
    }

    /** Whether this member can fight on {@code day}. */
    public boolean fit(UUID who, long day) {
        return members.containsKey(who) && members.get(who) <= day;
    }

    public List<UUID> fit(long day) {
        List<UUID> out = new ArrayList<>();
        members.forEach((id, back) -> { if (back <= day) out.add(id); });
        return out;
    }
}
