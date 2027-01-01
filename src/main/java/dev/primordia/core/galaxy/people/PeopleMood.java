package dev.primordia.core.galaxy.people;

import dev.primordia.core.faction.Memories;
import dev.primordia.core.faction.Memory;
import dev.primordia.core.galaxy.people.PlanetPeople.Bond;
import dev.primordia.core.galaxy.people.PlanetPeople.Tie;
import dev.primordia.core.social.Reputation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * A camp's mood toward a team (docs/planet-peoples.md, "Mood"): the sum of what it remembers of the team, read in the
 * five bands every meter in the game is read in. Pure. Mood and memories are a team's; everything else about a camp is
 * the planet's.
 */
public final class PeopleMood {
    private PeopleMood() {}

    /** The five bands. Players read them as everywhere else: Hostile, Wary, Neutral, Friendly and Allied ({@link Reputation.Band}); these older names are only code's. */
    public enum Band {
        HATED, DISLIKED, NEUTRAL, LIKED, FRIENDLY;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public boolean atLeast(Band b) {
            return ordinal() >= b.ordinal();
        }

        public static Band of(int mood) {
            return values()[Reputation.band(mood).ordinal()];
        }
    }

    /** A camp's mood toward a team, -100 to 100. */
    public static int mood(Camp c, String team) {
        return Memories.total(0, c.of(team).values());
    }

    public static Band band(Camp c, String team) {
        return Band.of(mood(c, team));
    }

    /** A people after an event, and how far it moved the camp's mood. */
    public record Result(PlanetPeople people, double added) {}

    /**
     * A camp remembers an event of {@code kind} by {@code team}, as far as the kind's row allows. Good done to a camp is
     * half as bad a memory with every camp it feuds with (side-taking). A camp that feared the team stops when its mood
     * is back at Neutral.
     *
     * @param size 1 for most; a gift's food worth, or for {@link PeopleMemory#TOOK_SIDES} the good it answers
     */
    public static Result remember(PlanetPeople p, int camp, String team, String kind, double size, long day) {
        if (camp < 0 || camp >= p.camps().size()) return new Result(p, 0);
        double[] added = {0};
        PlanetPeople out = p.camp(camp, c -> c.with(e -> {
            Map<String, Memory> m = e.memories.computeIfAbsent(team, k -> new java.util.LinkedHashMap<>());
            added[0] = Memories.add(m, kind, PeopleMemory.row(kind), size, day, "").added();
            if (m.isEmpty()) e.memories.remove(team);
        }));
        out = calm(out, camp, team);
        if (added[0] > 0 && !kind.equals(PeopleMemory.TOOK_SIDES))
            for (Bond b : p.bonds())
                if (b.tie() == Tie.FEUD && b.has(camp)) {
                    int other = b.other(camp);
                    out = remember(out, other, team, PeopleMemory.TOOK_SIDES, added[0] / 2, day).people();
                }
        return new Result(out, added[0]);
    }

    /** A camp no longer fears a team whose mood toward it is back at Neutral or better. */
    static PlanetPeople calm(PlanetPeople p, int camp, String team) {
        Camp c = p.camps().get(camp);
        if (!c.fears(team) || !band(c, team).atLeast(Band.NEUTRAL)) return p;
        return p.camp(camp, x -> x.with(e -> e.feared.remove(team)));
    }

    /**
     * A dawn: every memory fades by its row. A team with nobody online keeps its good memories (nobody loses what they
     * did nothing to lose, so no mood fades toward Hated while they are away); grudges fade all the same.
     */
    public static PlanetPeople fade(PlanetPeople p, Set<String> online, long day) {
        List<Camp> camps = new ArrayList<>();
        for (Camp c : p.camps()) {
            camps.add(c.with(e -> {
                for (var it = e.memories.entrySet().iterator(); it.hasNext(); ) {
                    var t = it.next();
                    Set<String> fed = new HashSet<>();
                    t.getValue().forEach((k, m) -> {
                        if (m.day() >= day) fed.add(k);
                    });
                    Memories.fade(t.getValue(), PeopleMemory::row, online.contains(t.getKey()), fed);
                    if (t.getValue().isEmpty()) it.remove();
                }
            }));
        }
        PlanetPeople out = p.withCamps(camps);
        if (out.cities().isPresent()) {
            Cities all = out.cities().get();
            for (City c : all.cities())
                for (String team : List.copyOf(c.memories().keySet())) {
                    Map<String, Memory> m = new java.util.LinkedHashMap<>(c.of(team));
                    Set<String> fed = new HashSet<>();
                    m.forEach((k, x) -> { if (x.day() >= day) fed.add(k); });
                    if (Memories.fade(m, PeopleMemory::row, online.contains(team), fed)) all = all.city(c.index(), x -> x.withMemories(team, m));
                }
            out = out.withCities(all);
        }
        for (int i = 0; i < out.camps().size(); i++)
            for (String team : List.copyOf(out.camps().get(i).feared())) out = calm(out, i, team);
        return out;
    }

    /**
     * The floor between teams: a camp at Liked or better with any other team, not at war with this one, can't be
     * emptied of young or have its totem and huts harmed by this team. (Fights never take a camp below
     * {@link PeopleRules#FLOOR} for anyone.) The raid still happens and still pays.
     */
    public static boolean shielded(Camp c, String team, BiPredicate<String, String> atWar) {
        for (String other : c.memories().keySet())
            if (!other.equals(team) && band(c, other).atLeast(Band.LIKED) && !atWar.test(team, other)) return true;
        return false;
    }

    /** Whether every camp of the planet is Friendly with the team: the people convert to it. */
    public static boolean allFriendly(PlanetPeople p, String team) {
        if (p.camps().isEmpty()) return false;
        for (Camp c : p.camps()) if (!p.grown(c.index()) && !band(c, team).atLeast(Band.FRIENDLY)) return false;
        return true;
    }

    /**
     * The bands a team has newly reached at a camp and is owed the reward of (Liked: the part and the map marks;
     * Friendly: a member may join), lowest first. The camp is then marked rewarded up to its band now; a band is
     * rewarded once, even if the mood falls and climbs again.
     */
    public static List<Band> owed(Camp c, String team) {
        int had = c.rewarded().getOrDefault(team, Band.NEUTRAL.ordinal());
        Band now = band(c, team);
        List<Band> out = new ArrayList<>();
        for (Band b : Band.values()) if (b.ordinal() > had && b.ordinal() <= now.ordinal() && b.atLeast(Band.LIKED)) out.add(b);
        return out;
    }

    public static Camp rewardedTo(Camp c, String team) {
        int now = band(c, team).ordinal();
        if (now <= c.rewarded().getOrDefault(team, Band.NEUTRAL.ordinal())) return c;
        return c.with(e -> e.rewarded.put(team, now));
    }

    /** Folds what a camp remembers of an old key into a new one (a player who joined a team or a town). */
    public static PlanetPeople rekey(PlanetPeople p, String from, String to) {
        if (from.equals(to)) return p;
        List<Camp> camps = new ArrayList<>();
        boolean changed = false;
        for (Camp c : p.camps()) {
            boolean has = c.memories().containsKey(from) || c.met().containsKey(from) || c.feared().contains(from)
                    || c.crew().contains(from) || c.rewarded().containsKey(from) || c.seen().contains(from) || c.need().paid().contains(from);
            if (!has) {
                camps.add(c);
                continue;
            }
            changed = true;
            camps.add(c.with(e -> {
                Map<String, Memory> old = e.memories.remove(from);
                if (old != null) {
                    Map<String, Memory> into = e.memories.computeIfAbsent(to, k -> new java.util.LinkedHashMap<>());
                    // Kind by kind, the stronger of the two stands: neither side's deeds count twice.
                    old.forEach((k, m) -> into.merge(k, m, (a, b) -> Math.abs(a.value()) >= Math.abs(b.value()) ? a : b));
                }
                Camp.Meeting how = e.met.remove(from);
                if (how != null) e.met.putIfAbsent(to, how);
                if (e.feared.remove(from) && !e.feared.contains(to)) e.feared.add(to);
                if (e.crew.remove(from) && !e.crew.contains(to)) e.crew.add(to);
                Integer r = e.rewarded.remove(from);
                if (r != null) e.rewarded.merge(to, r, Math::max);
                e.taught.replaceAll(x -> x.startsWith(from + "|") ? to + x.substring(from.length()) : x);
                if (e.seen.remove(from) && !e.seen.contains(to)) e.seen.add(to);
                if (e.need.paid().contains(from)) {
                    List<String> paid = new ArrayList<>(e.need.paid());
                    paid.remove(from);
                    if (!paid.contains(to)) paid.add(to);
                    Need n = e.need;
                    e.need = new Need(n.kind(), n.since(), n.other(), n.item(), n.progress(), n.metDay(), paid);
                }
            }));
        }
        PlanetPeople out = p.withCamps(camps);
        if (p.cities().isPresent()) {
            Cities all = p.cities().get();
            for (City c : all.cities()) {
                boolean dealt = c.book().deals().containsKey(from) || c.book().tribute().containsKey(from);
                if (!c.memories().containsKey(from) && !c.seen().contains(from) && !dealt) continue;
                changed = true;
                Map<String, Memory> into = new java.util.LinkedHashMap<>(c.of(to));
                c.of(from).forEach((k, m) -> into.merge(k, m, (a, b) -> Math.abs(a.value()) >= Math.abs(b.value()) ? a : b));
                all = all.city(c.index(), x -> (x.seen().contains(from) ? x.seenBy(to) : x).withMemories(to, into).withMemories(from, Map.of())
                        .withBook(x.book().rekey(from, to)));
            }
            out = out.withCities(all);
        }
        if (!changed) return p;
        if (out.allies().contains(from)) out = out.withAllies(replace(out.allies(), from, to));
        return out;
    }

    private static List<String> replace(List<String> l, String from, String to) {
        List<String> out = new ArrayList<>();
        for (String s : l) {
            String x = s.equals(from) ? to : s;
            if (!out.contains(x)) out.add(x);
        }
        return out;
    }
}
