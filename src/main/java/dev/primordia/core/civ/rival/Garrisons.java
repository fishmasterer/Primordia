package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.claim.Claimant;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * A rival city's troops, squad by squad (docs/city-sheet.md). They are who they are: the dead and the captured are gone, and the
 * city fills their places from what its own voices offer ({@link #dawn}), up to the size it has room for
 * ({@link RivalCity#guardsAtMost}). Pure.
 */
public final class Garrisons {
    private Garrisons() {}

    /** Recruits each of a city's voices gives its garrison at a dawn, while it has room. */
    public static final int A_VOICE = 1;

    /** Recruits a city that no town holds takes at a dawn, all its voices together: its lords bring it others (docs/sieges.md). */
    public static final int A_DAWN = 1;

    /** Nobody joins on the day it lost a raid or a siege, nor for so many days after. */
    public static final int SHAKEN = 1;

    /** On how many of the last {@code days} dawns up to its {@link RivalCity#lastDay} its voices gave it recruits: none while it is still shaken. */
    public static int hiring(RivalCity c, int days) {
        return c.lastDefeatDay() < 0 ? days : (int) Math.max(0, Math.min(days, c.lastDay() - c.lastDefeatDay() - SHAKEN));
    }

    /** So many of a city's eights are its best: 8 troops, about half of a level 4 city's. */
    static final int BEST = 1;

    /** The rank a city of this level trains its {@code nth} eight to: Levies in a village, Guards from level 2, the {@link #BEST} first Veterans from level 4; a Martial city is one better, but only one of level 5 has Elites. */
    public static Squad.Rank rank(int level, RivalTrait trait, int nth) {
        int r = level < 2 ? 0 : level < 4 || nth >= BEST ? 1 : 2;
        return Squad.Rank.values()[Math.min(level >= 5 ? 3 : 2, r + (trait == RivalTrait.MARTIAL ? 1 : 0))];
    }

    /** As above; a castle trains its garrison one rank better than a city of its level. */
    public static Squad.Rank rank(int level, RivalTrait trait, int nth, boolean castle) {
        Squad.Rank r = rank(level, trait, nth);
        return castle ? Squad.Rank.values()[Math.min(level >= 5 ? 3 : 2, r.ordinal() + 1)] : r;
    }

    /**
     * A garrison of {@code size} at once, as a city is founded with: {@code have} with new members in the last squad before
     * another is raised, or without the last to come, and no squad below the rank the city trains it to.
     */
    static List<Squad> raised(List<Squad> have, UUID city, UUID species, RivalTrait trait, int level, boolean castle, int size) {
        List<Squad> out = new ArrayList<>();
        int most = SquadTuning.now().size(), left = Math.max(0, size);
        for (int i = 0; left > 0; i++) {
            Squad.Rank least = rank(level, trait, i, castle);
            int n = Math.min(left, i >= have.size() - 1 ? most : have.get(i).size());
            if (i < have.size()) {
                Squad s = have.get(i);
                boolean up = s.rank().compareTo(least) < 0;
                out.add(new Squad(s.id(), up ? least : s.rank(), up ? Optional.empty() : s.troop(), n, s.hurt(), s.species(), s.home(), up ? 0 : s.xp(), s.unpaid()));
            } else {
                // What troop it is comes from its people's body, which isn't known here: it is left to be worked out.
                out.add(Squad.trained(newId(city, out, have, List.of()), least, Optional.empty(), n, species, new Claimant(Claimant.CITY, city)));
            }
            left -= n;
        }
        return List.copyOf(out);
    }

    /** How many recruits it has room for. */
    public static int room(RivalCity c) {
        return Math.max(0, c.guardsAtMost() - c.roster().size());
    }

    /** With so many recruits who were given arms, as far as it fills its garrison by itself. */
    public static RivalCity armed(RivalCity c, int recruits) {
        int size = c.roster().size(), to = Math.max(size, Math.min(c.resting(), size + recruits));
        return c.withGarrison(raised(c.roster().garrison(), c.id(), c.species(), c.trait(), c.level(), c.castle(), to));
    }

    /**
     * The garrison {@code days} dawns later. Where nobody holds the city and it is at peace ({@code free}), some of those above what it
     * keeps by itself leave each dawn, the least trained first ({@link dev.primordia.core.civ.war.CityDefence#leave}). Otherwise
     * the recruits join, as far as there is room. Those at home drill, until they are as good as their city trains them.
     *
     * @param recruits whom its voices gave
     * @param next     what a troop of its people can become
     */
    public static List<Squad> dawn(RivalCity c, int days, boolean free, Collection<Troop> recruits, Function<Troop, List<Troop>> next) {
        List<Squad> now = new ArrayList<>(c.roster().garrison());
        int goes = 0, over = free ? c.roster().size() - c.resting() : 0;
        for (int d = 0; d < days; d++) goes += dev.primordia.core.civ.war.CityDefence.leave(over - goes);
        for (; goes > 0; goes--) {
            Squad least = now.stream().filter(s -> !c.roster().out(s.id())).min(java.util.Comparator.comparing(Squad::rank).thenComparing(Squad::size)).orElse(null);
            if (least == null) break;
            put(now, dev.primordia.core.civ.war.RosterRules.fewer(least, 1));
        }
        int room = room(c);
        for (Troop t : recruits) {
            if (room-- <= 0) break;
            join(c, now, Squad.trained(newId(c, now), Squad.Rank.at(t.tier()), Optional.of(t), 1, c.species(), new Claimant(Claimant.CITY, c.id())));
        }
        now.sort(java.util.Comparator.comparing(Squad::rank).reversed()); // the best are the first; those alike stay in order
        int before = 0;
        List<Squad> up = new ArrayList<>();
        for (Squad s : List.copyOf(now)) {
            Squad.Rank least = rank(c.level(), c.trait(), before / SquadTuning.now().size(), c.castle());
            before += s.size();
            if (c.roster().out(s.id()) || s.rank().compareTo(least) >= 0) continue;
            Squad taught = SquadRules.learnt(s, days * SquadTuning.now().drill() * s.size());
            if (taught.xp() < SquadRules.needs(s)) {
                put(now, taught);
                continue;
            }
            List<Troop> into = s.troop().map(next).orElse(List.of());
            if (s.troop().isPresent() && into.isEmpty()) continue; // the best its people can be
            Squad raised = new Squad(s.id(), s.rank().next(), Optional.empty(), s.size(), s.hurt(), s.species(), s.home(), 0, s.unpaid());
            up.add(into.isEmpty() ? raised : raised.withTroop(into.get(Math.floorMod(s.id().hashCode(), into.size()))));
            now.removeIf(x -> x.id().equals(s.id()));
        }
        for (Squad s : up) join(c, now, s);
        return List.copyOf(now);
    }

    /** Those of a city's squads that are at home, as one roster in which each kind is one stack. */
    public static Roster home(RivalCity c) {
        return Roster.NONE.with(c.roster().garrison().stream().filter(s -> !c.roster().out(s.id())).toList());
    }

    /** The garrison of a city whose squads at home are these from now on: every stack is split into squads again. */
    public static List<Squad> of(RivalCity c, Roster home, long today) {
        List<Squad> now = new ArrayList<>(c.roster().garrison().stream().filter(s -> c.roster().out(s.id())).toList());
        Roster left = home;
        for (Squad stack : home.stacks()) while (left.stack(stack.id()).isPresent()) {
            Roster.Split split = left.take(stack.id(), SquadTuning.now().size(), today);
            Squad s = split.taken().orElseThrow();
            now.add(new Squad(newId(c, now), s.rank(), s.troop(), s.size(), s.hurt(), s.species(), s.home(), s.xp(), s.unpaid()));
            left = split.left();
        }
        now.sort(java.util.Comparator.comparing(Squad::rank).reversed());
        return List.copyOf(now);
    }

    /** With more of its own, wherever they come from: they join a squad of their kind at home that has room for all of them, or are a new one. */
    public static List<Squad> with(RivalCity c, Collection<Squad> more) {
        List<Squad> now = new ArrayList<>(c.roster().garrison());
        for (Squad s : more) join(c, now, s);
        return List.copyOf(now);
    }

    private static void join(RivalCity c, List<Squad> to, Squad s) {
        for (Squad a : to) if (!c.roster().out(a.id()) && Roster.alike(a, s) && a.size() + s.size() <= SquadTuning.now().size()) {
            put(to, new Roster(List.of(a)).with(s).stacks().get(0));
            return;
        }
        to.add(to.stream().noneMatch(a -> a.id().equals(s.id())) ? s : new Squad(newId(c, to), s.rank(), s.troop(), s.size(), s.hurt(), s.species(), s.home(), s.xp(), s.unpaid()));
    }

    /** Puts a squad where the one of its id is; one with nobody in it goes. */
    private static void put(List<Squad> in, Squad s) {
        if (s.size() == 0) in.removeIf(x -> x.id().equals(s.id()));
        else in.replaceAll(x -> x.id().equals(s.id()) ? s : x);
    }

    /** An id for one more of its squads, which none of these has nor any it sent out. */
    private static UUID newId(RivalCity c, List<Squad> now) {
        return newId(c.id(), now, c.roster().garrison(), c.roster().army().map(CityArmy::squads).orElse(List.of()));
    }

    /** The first of the city's ids that none of these squads has. */
    private static UUID newId(UUID city, List<Squad> out, List<Squad> have, List<UUID> away) {
        for (int n = 0; ; n++) {
            UUID id = UUID.nameUUIDFromBytes((city + "#" + n).getBytes(StandardCharsets.UTF_8));
            if (out.stream().noneMatch(s -> s.id().equals(id)) && have.stream().noneMatch(s -> s.id().equals(id)) && !away.contains(id)) return id;
        }
    }
}
