package dev.primordia.core.journal;

import dev.primordia.core.genome.Genome;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The journal's Rulers tab: every rival civilization a town has met, and whoever leads the cities it has met. It holds only what the
 * town knows, so nothing on it gives a rumour away: what it hasn't met is only a number.
 */
public record RulersPage(List<Realm> realms, List<Leader> leaders) {
    public static final RulersPage NONE = new RulersPage(List.of(), List.of());

    public RulersPage {
        realms = List.copyOf(realms);
        leaders = List.copyOf(leaders);
    }

    public boolean isEmpty() { return realms.isEmpty() && leaders.isEmpty(); }

    /** One tile of the shelf. */
    public sealed interface Entry permits Realm, Leader {
        String id();

        String name();
    }

    /** What a place is to whoever holds it. */
    public enum Kind { CAPITAL, CITY, CASTLE }

    /** A city or castle somebody holds. {@code leader} is the id of who has it, or "" if that is nobody the town knows. */
    public record Place(String name, Kind kind, String leader) {}

    /** Somebody a side is at war with. {@code id} is the page to go to, or "" for none; {@code you} if it is the reader's own side. */
    public record Foe(String name, String id, boolean you) {}

    /** The wars of a side: the enemies the town knows of, and how many it hasn't met. */
    public record Wars(List<Foe> foes, int unmet) {
        public static final Wars NONE = new Wars(List.of(), 0);

        public Wars {
            foes = List.copyOf(foes);
        }

        public boolean isEmpty() { return foes.isEmpty() && unmet == 0; }
    }

    /**
     * A civilization.
     *
     * @param colour 0xRRGGBB
     * @param fallen no city is left to it
     * @param ruler  the id of who rules it, or "" while the town hasn't met its capital
     * @param places the cities and castles of it the town knows, its capital first
     * @param unmet  how many more cities it has
     * @param lost   the cities towns took from it, of those the town knows
     * @param friends whom it has a trade agreement with, and {@code allies} who comes to its help
     * @param agreed what stands between it and the town, in a sentence, or ""
     */
    public record Realm(String id, String name, int colour, boolean fallen, String ruler, List<Place> places, int unmet, List<String> lost, Wars wars, List<String> friends,
                        List<String> allies, String agreed) implements Entry {
        public Realm {
            places = places.stream().sorted(Comparator.comparing(Place::kind)).toList();
            lost = List.copyOf(lost);
            friends = List.copyOf(friends);
            allies = List.copyOf(allies);
        }
    }

    /** Where a leader is. */
    public enum Whereabouts { HOME, ROADS, HIDING }

    /**
     * Whoever leads a city.
     *
     * @param id       their city's id: an heir takes over the page with the city
     * @param rules    the name of the civilization they rule, or "" for a lord
     * @param city     the city they sit in
     * @param realm    the id of their civilization, or "" if their city stands alone
     * @param temper   what their city likes and minds, a {@code RivalTrait}'s name and its description
     * @param body     their people's body, if it is known, and {@code dress} what they wear ({@code Dress.pack})
     * @param relation what they think of the town, -100 to 100, and {@code why} the reasons in words
     * @param since    the day they took over, or -1 for a city's first
     * @param family   whether they are of the family of the one before
     * @param house    what their family has made of itself
     */
    public record Leader(String id, String name, String rules, String city, String realm, String temper, String likes, String species, Optional<Genome> body, int dress,
                         int relation, List<String> why, List<String> agreed, List<Place> places, Wars wars, Whereabouts at, long since, boolean family, House house) implements Entry {
        public Leader {
            why = List.copyOf(why);
            agreed = List.copyOf(agreed);
            places = List.copyOf(places);
        }

        public boolean ruler() { return !rules.isEmpty(); }
    }

    /**
     * A leader's family (docs/clans.md).
     *
     * @param landless whether it has no city: it lives at its ruler's
     * @param sway     what its word weighs on its own side
     */
    public record House(boolean landless, int sway) {}

    /** The shelf: each civilization with its ruler and then its lords, whoever stands alone after them, and the fallen last. */
    public List<Entry> shelf() {
        List<Entry> out = new ArrayList<>();
        Comparator<Leader> order = Comparator.comparing((Leader l) -> !l.ruler()).thenComparing(Leader::name);
        for (Realm r : realms) {
            if (r.fallen()) continue;
            out.add(r);
            leaders.stream().filter(l -> l.realm().equals(r.id())).sorted(order).forEach(out::add);
        }
        leaders.stream().filter(l -> realms.stream().noneMatch(r -> !r.fallen() && r.id().equals(l.realm()))).sorted(order).forEach(out::add);
        realms.stream().filter(Realm::fallen).forEach(out::add);
        return out;
    }

    /** Where the page with this id is on the shelf, or -1. */
    public int row(String id) {
        List<Entry> all = shelf();
        for (int i = 0; i < all.size(); i++) if (!id.isEmpty() && all.get(i).id().equals(id)) return i;
        return -1;
    }

    public Optional<Realm> realm(String id) { return realms.stream().filter(r -> r.id().equals(id)).findFirst(); }

    public Optional<Leader> leader(String id) { return leaders.stream().filter(l -> l.id().equals(id)).findFirst(); }

    /** Who leads the city with this name, for the links from the town's own page. */
    public Optional<Leader> of(String city) { return leaders.stream().filter(l -> l.city().equals(city)).findFirst(); }
}
