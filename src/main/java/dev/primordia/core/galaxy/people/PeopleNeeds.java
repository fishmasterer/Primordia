package dev.primordia.core.galaxy.people;

import dev.primordia.core.galaxy.people.PlanetPeople.Bond;
import dev.primordia.core.galaxy.people.PlanetPeople.Tie;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A camp's needs (docs/planet-peoples.md, "Needs"): one at a time, by seed and by the camp's state. A hungry camp asks
 * for food; otherwise, one dawn in {@link #CHANCE}, it may ask to be rid of a beast, to make peace with a camp it feuds
 * with, to have a lost young one brought home, or for a plant of another region for its sick. Meeting a need is the
 * strongest good memory. Pure.
 */
public final class PeopleNeeds {
    private PeopleNeeds() {}

    /** One dawn in this many, a camp with no need may find one. */
    public static final int CHANCE = 3;

    /** What a planet offers a camp's needs: whether it has hunters to be a beast, and the plants of its other regions. */
    public record Options(boolean hunters, List<String> otherPlants) {
        public static final Options NONE = new Options(false, List.of());

        public Options {
            otherPlants = List.copyOf(otherPlants);
        }
    }

    /** Food a hungry camp asks for: a day's eating, one a head. */
    public static int hungerMet(Camp c) {
        return Math.max(1, c.population());
    }

    /**
     * What a camp asks for at the dawn of {@code day}: a met need is over, an open one stays (a need never fails), and a
     * camp with none may find one.
     */
    public static Need dawn(PlanetPeople p, Camp c, long day, Options o) {
        Need n = c.need();
        if (n.metDay() >= 0 && n.metDay() < day) n = Need.NONE;
        if (n.open()) return n;
        if (!n.none()) return n;
        if (c.food() < c.population()) return Need.of(Need.Kind.HUNGRY, day, -1, "");
        long r = PeopleRules.mix(p.seed() * 0x2545F4914F6CDD1DL + day * 31 + c.index());
        if (Math.floorMod(r, CHANCE) != 0) return Need.NONE;
        List<Need> can = new ArrayList<>();
        for (Bond b : p.bonds())
            if (b.tie() == Tie.FEUD && b.has(c.index())) {
                can.add(Need.of(Need.Kind.FEUD, day, b.other(c.index()), ""));
                break;
            }
        if (o.hunters()) can.add(Need.of(Need.Kind.BEAST, day, -1, ""));
        if (c.population() > PeopleRules.FLOOR) can.add(Need.of(Need.Kind.LOST, day, -1, ""));
        if (!o.otherPlants().isEmpty())
            can.add(Need.of(Need.Kind.SICK, day, -1, o.otherPlants().get((int) Math.floorMod(r >>> 8, (long) o.otherPlants().size()))));
        if (can.isEmpty()) return Need.NONE;
        return can.get((int) Math.floorMod(r >>> 16, (long) can.size()));
    }

    /**
     * A team brought what a camp's need asks: the first to do it meets it; another team that brings it the same day is
     * paid as well (both brought what was asked that dawn); anyone after that, nothing. Making peace turns the feud
     * between the two camps to wary. The people after it, if the team was paid.
     */
    public static Optional<PlanetPeople> meet(PlanetPeople p, int camp, String team, long day) {
        Camp c = p.camps().get(camp);
        Need n = c.need();
        if (n.none() || n.paid().contains(team) || (!n.open() && n.metDay() != day)) return Optional.empty();
        PlanetPeople out = p.camp(camp, x -> x.withNeed(n.metBy(team, day)));
        // Peace first, so the good done to one camp is no longer taken badly by the other.
        boolean peace = n.kind() == Need.Kind.FEUD && n.other() >= 0 && n.other() < p.camps().size();
        if (peace) out = out.withTie(camp, n.other(), Tie.WARY);
        out = PeopleMood.remember(out, camp, team, PeopleMemory.NEED_MET, 1, day).people();
        // The other camp is glad of the peace too.
        if (peace) out = PeopleMood.remember(out, n.other(), team, PeopleMemory.NEED_MET, 1, day).people();
        return Optional.of(out);
    }

    /**
     * Food brought to a hungry camp: it counts toward the need, which is met once {@link #hungerMet} is brought. A second
     * team the same day is paid only if it brings a full {@link #hungerMet} itself. The people after it (with the food in
     * the store either way).
     */
    public static PlanetPeople fed(PlanetPeople p, int camp, String team, int food, long day) {
        PlanetPeople out = p.camp(camp, c -> c.withFood(c.food() + food));
        Camp c = out.camps().get(camp);
        if (c.need().kind() != Need.Kind.HUNGRY) return out;
        if (c.need().open()) {
            int got = c.need().progress() + food;
            out = out.camp(camp, x -> x.withNeed(x.need().withProgress(got)));
            if (got < hungerMet(c)) return out;
        } else if (food < hungerMet(c)) return out;
        return meet(out, camp, team, day).orElse(out);
    }

    /** Whether a feud's peace gift may be carried: the team must be Liked at both camps. */
    public static boolean peaceAllowed(PlanetPeople p, int camp, String team) {
        Need n = p.camps().get(camp).need();
        if (n.kind() != Need.Kind.FEUD || !n.open() || n.other() < 0 || n.other() >= p.camps().size()) return false;
        return PeopleMood.band(p.camps().get(camp), team).atLeast(PeopleMood.Band.LIKED)
                && PeopleMood.band(p.camps().get(n.other()), team).atLeast(PeopleMood.Band.LIKED);
    }
}
