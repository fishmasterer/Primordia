package dev.primordia.core.journal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The journal's Catalogue (Spore's Sporepedia): a card for everything a player has met or made, and the server's shared
 * shelf. Pure rules: what a card is, which ones a filter shows, how many are kept, and who may share what. The game
 * side ({@code neoforge/data/Catalogues}) makes the cards; only what the player has met or made is ever sent to them.
 */
public final class Catalogue {
    private Catalogue() {}

    /** What a card is about, in the order the kinds are listed. Ids are saved: never rename. */
    public enum Kind {
        CREATURE("creature", true), OUTFIT("outfit", false), HUT("hut", false), BUILDING("building", false), VEHICLE("vehicle", true), SHIP("ship", true),
        PLANET("planet", false), STAR("star", false), EMPIRE("empire", false), RELIC("relic", false);

        public final String id;
        /** Whether a design of this kind has a share code, so it can be copied and put on the shelf. */
        public final boolean design;

        Kind(String id, boolean design) {
            this.id = id;
            this.design = design;
        }

        /** Whether it is met among the stars rather than on the ground. */
        public boolean space() { return this == SHIP || this == PLANET || this == STAR || this == RELIC; }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return Optional.of(k);
            return Optional.empty();
        }
    }

    /** One number or word on a card: a lang key suffix under {@code primordia.ui.journal.catalogue.fact.} and its value. */
    public record Fact(String key, String value) {}

    /**
     * One card.
     *
     * @param id    its key: the kind and what it is ("ship:3f9a...", "planet:primordia:hush")
     * @param maker who made it, or runs it, or was there first; "" when nobody did
     * @param where where it was met: a planet's or star's name, or "@" and a dimension's id; "" when it doesn't matter
     * @param day   the world day it was met, or -1
     * @param look  what to draw, by kind: a share code, a blueprint's id, a relic's id, a star's kind, colours
     * @param made  whether this player made it, so may share it
     */
    public record Card(Kind kind, String id, String name, String maker, String where, long day, String look, boolean made, List<Fact> facts) {
        public Card {
            name = name == null ? "" : name;
            maker = maker == null ? "" : maker;
            where = where == null ? "" : where;
            look = look == null ? "" : look;
            facts = facts == null ? List.of() : List.copyOf(facts);
            day = Math.max(-1, day);
        }

        public Card(Kind kind, String id, String name, String maker, String where, long day, String look, boolean made) {
            this(kind, id, name, maker, where, day, look, made, List.of());
        }

        public Card withLook(String l) {
            return new Card(kind, id, name, maker, where, day, l, made, facts);
        }

        public Card withFacts(List<Fact> f) {
            return new Card(kind, id, name, maker, where, day, look, made, f);
        }
    }

    /** A card's id from what it looks like, so the same design met twice is one card. */
    public static String idOf(Kind kind, String look) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < look.length(); i++) h = (h ^ look.charAt(i)) * 0x100000001b3L;
        return kind.id + ":" + Long.toHexString(h);
    }

    // ---- what is remembered ------------------------------------------------------------------------------------

    /** Cards of one kind remembered for one player. Things the world keeps by itself (planets, species) aren't counted. */
    public static final int KEEP = 60;
    public static final int FAVOURITES = 100;

    /**
     * The remembered cards with one more. A card already there stays as it was first met, unless the player has since
     * turned out to be its maker, or it is an outfit and its wearer has changed. Past {@link #KEEP} of a kind the oldest that is neither made by them nor a favourite goes; when all are,
     * the new one is not kept, unless they made it.
     */
    public static Map<String, Card> remember(Map<String, Card> known, Card card, Set<String> favourites) {
        Card old = known.get(card.id());
        // An outfit's card is its wearer's: it changes with what they wear.
        if (old != null && (card.kind() == Kind.OUTFIT ? old.look().equals(card.look()) : old.made() || !card.made())) return known;
        Map<String, Card> out = new LinkedHashMap<>(known);
        out.put(card.id(), card);
        if (old != null || out.values().stream().filter(c -> c.kind() == card.kind()).count() <= KEEP) return out;
        Optional<Card> drop = known.values().stream().filter(c -> c.kind() == card.kind() && !c.made() && !favourites.contains(c.id())).findFirst();
        if (drop.isEmpty() && card.made()) drop = known.values().stream().filter(c -> c.kind() == card.kind() && !favourites.contains(c.id())).findFirst();
        if (drop.isEmpty()) return known;
        out.remove(drop.get().id());
        return out;
    }

    /** The favourites with this one turned on or off. A new one past {@link #FAVOURITES} is refused. */
    public static Set<String> toggle(Set<String> favourites, String id) {
        Set<String> out = new HashSet<>(favourites);
        if (!out.remove(id)) {
            if (out.size() >= FAVOURITES) return favourites;
            out.add(id);
        }
        return Set.copyOf(out);
    }

    // ---- what the page shows -----------------------------------------------------------------------------------

    /**
     * The cards a filter shows, by kind and then name.
     *
     * @param kind  only this kind, or null for all
     * @param liked only the favourites
     * @param query words that must all be in the name, the maker or the place
     */
    public static List<Card> show(List<Card> cards, Kind kind, boolean liked, Set<String> favourites, String query) {
        String[] words = JournalSearch.fold(query).trim().split("\\s+");
        List<Card> out = new ArrayList<>();
        for (Card c : cards) {
            if (kind != null && c.kind() != kind || liked && !favourites.contains(c.id())) continue;
            String text = JournalSearch.fold(c.name() + " " + c.maker() + " " + c.where());
            boolean all = true;
            for (String w : words) all &= text.contains(w);
            if (all) out.add(c);
        }
        out.sort(Comparator.comparing(Card::kind).thenComparing(c -> JournalSearch.fold(c.name())).thenComparing(Card::id));
        return out;
    }

    // ---- the shared shelf --------------------------------------------------------------------------------------

    /** Designs one player may have on the shelf at once, and the ticks between two sharings. */
    public static final int SHARED_EACH = 20, SHARE_EVERY = 20 * 60;
    /** Designs on the whole server's shelf. */
    public static final int SHELF = 200;

    /** A design a player chose to share: its card as others see it, and whose it is. */
    public record Shared(Card card, String owner) {}

    public enum Refusal { OFF, NOT_YOURS, NO_DESIGN, ALREADY, FULL, TOO_SOON }

    /**
     * Why a player may not share a card, or nothing.
     *
     * @param card  the card as the server has it for this player, or null when it has none
     * @param since ticks since they last shared something
     */
    public static Optional<Refusal> refusal(boolean on, Card card, String player, List<Shared> shelf, long since) {
        if (!on) return Optional.of(Refusal.OFF);
        if (card == null || !card.made()) return Optional.of(Refusal.NOT_YOURS);
        if (!card.kind().design || card.look().isEmpty()) return Optional.of(Refusal.NO_DESIGN);
        if (shelf.stream().anyMatch(s -> s.card().id().equals(card.id()))) return Optional.of(Refusal.ALREADY);
        if (shelf.stream().filter(s -> s.owner().equals(player)).count() >= SHARED_EACH) return Optional.of(Refusal.FULL);
        return since < SHARE_EVERY ? Optional.of(Refusal.TOO_SOON) : Optional.empty();
    }

    /**
     * The shelf with one more on it. A full one makes room by dropping the oldest design of whoever has the most there, so
     * nobody's few are pushed out by somebody's many.
     */
    public static List<Shared> shelve(List<Shared> shelf, Shared s) {
        List<Shared> out = new ArrayList<>(shelf);
        out.add(s);
        while (out.size() > SHELF) {
            Map<String, Integer> each = new LinkedHashMap<>();
            for (Shared x : out) each.merge(x.owner(), 1, Integer::sum);
            int most = java.util.Collections.max(each.values());
            for (int i = 0; i < out.size(); i++) if (each.get(out.get(i).owner()) == most) {
                out.remove(i);
                break;
            }
        }
        return List.copyOf(out);
    }

    /** Whether a player may take a design off the shelf: their own, or anyone's for an operator. */
    public static boolean mayRemove(Shared s, String player, boolean operator) {
        return operator || s.owner().equals(player);
    }
}
