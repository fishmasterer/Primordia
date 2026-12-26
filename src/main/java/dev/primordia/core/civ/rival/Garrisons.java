package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.war.GuardRules;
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

    /** The rank a city of this level gives its {@code nth} squad: Levies in a village, Guards from level 2, a squad of Veterans first from level 4; a Martial city is one better. */
    public static Squad.Rank rank(int level, RivalTrait trait, int nth) {
        int r = level < 2 ? 0 : level < 4 || nth > 0 ? 1 : 2;
        return Squad.Rank.values()[Math.min(Squad.Rank.values().length - 1, r + (trait == RivalTrait.MARTIAL ? 1 : 0))];
    }

    /**
     * {@code have} made to fit its city: {@code guards} members in all, {@code down} of them hurt until {@code until}, no
     * squad below the rank the city gives. New members fill the last squad before another is raised, and the last to come
     * are the first to go, so a squad keeps its fights and its drill.
     */
    public static List<Squad> fit(List<Squad> have, UUID city, UUID species, RivalTrait trait, int level, int guards, int down, long until) {
        int most = SquadTuning.now().size(), left = Math.max(0, guards), hurt = Math.max(0, down);
        List<Squad> out = new ArrayList<>();
        for (int i = 0; left > 0; i++) {
            boolean last = i >= have.size() - 1;
            int n = Math.min(left, last ? most : have.get(i).size());
            int laidUp = Math.min(n, hurt);
            List<Long> back = Collections.nCopies(laidUp, until);
            Squad.Rank least = rank(level, trait, i);
            if (i < have.size()) {
                Squad s = have.get(i);
                boolean raised = s.rank().compareTo(least) < 0;
                out.add(new Squad(s.id(), raised ? least : s.rank(), Optional.of(s.kind().orElse(kind(city, i))), n, back, s.species(), s.home(),
                        raised ? 0 : s.wins(), raised ? 0 : s.drill(), s.unpaid()));
            } else {
                Squad s = Squad.trained(newId(city, out, have), least, kind(city, i), n, species, new Claimant(Claimant.CITY, city));
                out.add(new Squad(s.id(), s.rank(), s.kind(), n, back, s.species(), s.home(), 0, 0, 0));
            }
            left -= n;
            hurt -= laidUp;
        }
        return List.copyOf(out);
    }

    /** The kinds take turns, from one the city's id picks, so a large garrison has them all. */
    private static GuardRules.Kit kind(UUID city, int nth) {
        GuardRules.Kit[] kinds = GuardRules.Kit.values();
        return kinds[Math.floorMod(city.hashCode() + nth, kinds.length)];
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
