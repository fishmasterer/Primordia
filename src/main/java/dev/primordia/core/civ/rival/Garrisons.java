package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.claim.Claimant;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A rival city's guards as squads (docs/city-sheet.md). For now the count of guards a city's size gives it
 * ({@link RivalCity#guardsAtMost}) leads and its squads follow, so that whoever still asks for the count meets the same
 * guards. Pure.
 */
public final class Garrisons {
    private Garrisons() {}

    /** The rank a city of this level gives its {@code nth} squad: Levies in a village, Guards from level 2, a squad of Veterans first from level 4; a Martial city is one better, but only one of level 5 has Elites. */
    public static Squad.Rank rank(int level, RivalTrait trait, int nth) {
        int r = level < 2 ? 0 : level < 4 || nth > 0 ? 1 : 2;
        return Squad.Rank.values()[Math.min(level >= 5 ? 3 : 2, r + (trait == RivalTrait.MARTIAL ? 1 : 0))];
    }

    /**
     * {@code have} made to fit its city: {@code guards} members in all, {@code down} of them hurt until {@code until}, no
     * squad below the rank the city gives. New members fill the last squad before another is raised, and the last to come
     * are the first to go, so a squad keeps what it has learnt. Those who are down were at home: a squad that is out has
     * none of them. What it lost in the field ({@link CityRoster#wounds}) comes on top.
     */
    static List<Squad> fit(CityRoster of, UUID city, UUID species, RivalTrait trait, int level, int guards, int down, long until) {
        List<Squad> have = of.garrison(), out = new ArrayList<>();
        int most = SquadTuning.now().size(), left = Math.max(0, guards);
        for (int i = 0; left > 0; i++) {
            boolean last = i >= have.size() - 1;
            int n = Math.min(left, last ? most : have.get(i).size());
            List<Long> back = i < have.size() ? of.wounds().getOrDefault(have.get(i).id(), List.of()) : List.of();
            Squad.Rank least = rank(level, trait, i);
            if (i < have.size()) {
                Squad s = have.get(i);
                boolean raised = s.rank().compareTo(least) < 0;
                out.add(new Squad(s.id(), raised ? least : s.rank(), raised ? Optional.empty() : s.troop(), n, back, s.species(), s.home(),
                        raised ? 0 : s.xp(), s.unpaid()));
            } else {
                // What troop it is comes from its people's body, which isn't known here: it is left to be worked out.
                out.add(new Squad(newId(city, out, have), least, Optional.empty(), n, back, species, new Claimant(Claimant.CITY, city), 0, 0));
            }
            left -= n;
        }
        int hurt = Math.max(0, down);
        for (int i = 0; i < out.size() && hurt > 0; i++) {
            Squad s = out.get(i);
            if (of.out(s.id())) continue;
            int laidUp = Math.min(s.size() - s.hurt().size(), hurt);
            List<Long> back = new ArrayList<>(Collections.nCopies(laidUp, until));
            back.addAll(s.hurt());
            out.set(i, new Squad(s.id(), s.rank(), s.troop(), s.size(), back, s.species(), s.home(), s.xp(), s.unpaid()));
            hurt -= laidUp;
        }
        return List.copyOf(out);
    }

    /** The first of the city's ids that none of these squads has. */
    private static UUID newId(UUID city, List<Squad> out, List<Squad> have) {
        for (int n = 0; ; n++) {
            UUID id = id(city, n);
            if (out.stream().noneMatch(s -> s.id().equals(id)) && have.stream().noneMatch(s -> s.id().equals(id))) return id;
        }
    }

    /** The same squad has the same id however often a city from before there were squads is loaded. */
    private static UUID id(UUID city, int nth) {
        return UUID.nameUUIDFromBytes((city + "#" + nth).getBytes(StandardCharsets.UTF_8));
    }
}
