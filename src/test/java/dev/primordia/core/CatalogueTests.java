package dev.primordia.core;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.ShareCode;
import dev.primordia.core.journal.Catalogue;
import dev.primordia.core.journal.Catalogue.Card;
import dev.primordia.core.journal.Catalogue.Kind;
import dev.primordia.core.journal.Catalogue.Refusal;
import dev.primordia.core.journal.Catalogue.Shared;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Dependency-free checks for the journal's Catalogue. Run with {@code ./gradlew catalogueTests}. */
public final class CatalogueTests {
    private static int passed, failed;

    public static void main(String[] args) {
        kinds();
        remembering();
        listing();
        codes();
        shelf();
        System.out.println("Catalogue tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Card card(Kind k, String look, String name, String maker, boolean made) {
        return new Card(k, Catalogue.idOf(k, look), name, maker, "Hush", 3, look, made);
    }

    static void kinds() {
        check("every kind is found by its id", java.util.Arrays.stream(Kind.values()).allMatch(k -> Kind.byId(k.id).equals(Optional.of(k))));
        check("an unknown kind is nothing", Kind.byId("teapot").isEmpty());
        check("one design is one id, two designs two", Catalogue.idOf(Kind.SHIP, "abc").equals(Catalogue.idOf(Kind.SHIP, "abc"))
                && !Catalogue.idOf(Kind.SHIP, "abc").equals(Catalogue.idOf(Kind.SHIP, "abd")) && !Catalogue.idOf(Kind.SHIP, "abc").equals(Catalogue.idOf(Kind.VEHICLE, "abc")));
    }

    static void remembering() {
        Card first = card(Kind.SHIP, "a", "Dart", "Ash", false);
        Map<String, Card> known = Catalogue.remember(Map.of(), first, Set.of());
        check("a card is kept as it was first met", Catalogue.remember(known, card(Kind.SHIP, "a", "Dart", "Birch", false), Set.of()) == known);
        check("unless it turns out to be theirs", Catalogue.remember(known, card(Kind.SHIP, "a", "Dart", "Me", true), Set.of()).get(first.id()).made());
        Card mine = card(Kind.SHIP, "mine", "Mine", "Me", true), liked = card(Kind.SHIP, "liked", "Liked", "Ash", false);
        Set<String> favourites = Set.of(liked.id());
        known = Catalogue.remember(Catalogue.remember(Map.of(), mine, favourites), liked, favourites);
        for (int i = 0; i < Catalogue.KEEP + 20; i++) known = Catalogue.remember(known, card(Kind.SHIP, "s" + i, "S" + i, "", false), favourites);
        check("no more than " + Catalogue.KEEP + " of a kind", known.size() == Catalogue.KEEP);
        check("the ones they made and like stay, the oldest others go", known.containsKey(mine.id()) && known.containsKey(liked.id())
                && !known.containsKey(Catalogue.idOf(Kind.SHIP, "s0")) && known.containsKey(Catalogue.idOf(Kind.SHIP, "s" + (Catalogue.KEEP + 19))));
        check("another kind has its own room", Catalogue.remember(known, card(Kind.VEHICLE, "v", "V", "", false), favourites).size() == Catalogue.KEEP + 1);
        Card worn = new Card(Kind.OUTFIT, "outfit:ash", "", "Ash", "", 1, "red", false), changed = new Card(Kind.OUTFIT, "outfit:ash", "", "Ash", "", 2, "blue", false);
        Map<String, Card> outfits = Catalogue.remember(Catalogue.remember(Map.of(), worn, Set.of()), changed, Set.of());
        check("one outfit for each wearer, as last seen", outfits.size() == 1 && outfits.get("outfit:ash").equals(changed));
        Set<String> f = Set.of();
        for (int i = 0; i < Catalogue.FAVOURITES + 5; i++) f = Catalogue.toggle(f, "x" + i);
        check("favourites have a limit, and one can always be taken off", f.size() == Catalogue.FAVOURITES && Catalogue.toggle(f, "x0").size() == Catalogue.FAVOURITES - 1);
    }

    static void listing() {
        Card a = card(Kind.SHIP, "a", "Zephyr", "Ash", false), b = card(Kind.SHIP, "b", "\u00c9mile", "Birch", true), c = card(Kind.CREATURE, "c", "Yak", "", false);
        List<Card> all = List.of(a, b, c);
        check("by kind, then name", Catalogue.show(all, null, false, Set.of(), "").equals(List.of(c, b, a)));
        check("one kind", Catalogue.show(all, Kind.CREATURE, false, Set.of(), "").equals(List.of(c)));
        check("only favourites", Catalogue.show(all, null, true, Set.of(a.id()), "").equals(List.of(a)));
        check("by name, however it is typed", Catalogue.show(all, null, false, Set.of(), "emILE").equals(List.of(b)));
        check("by maker and place, every word", Catalogue.show(all, null, false, Set.of(), "ash hush").equals(List.of(a)));
        check("nothing for nonsense", Catalogue.show(all, null, false, Set.of(), "qqq").isEmpty());
    }

    static void codes() {
        Genome g = LookPreview.starter(Paint.DEFAULT);
        check("a creature's code round-trips", ShareCode.encode(ShareCode.apply(ShareCode.encode(g), g).orElseThrow()).equals(ShareCode.encode(g)));
        ShipLayout l = ShipLayout.starter(Hull.HAULER).withName("Long Walk");
        check("a ship's too, name and all", ShipLayout.decode(l.encode()).orElseThrow().equals(l));
        VehicleDesign v = new VehicleDesign("Hopper", VehiclePart.SKIFF, List.of(), dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT);
        check("and a vehicle's", VehicleDesign.decode(v.encode()).orElseThrow().equals(v));
    }

    static void shelf() {
        Card mine = card(Kind.SHIP, "a", "Dart", "Me", true), seen = card(Kind.SHIP, "b", "Other", "Ash", false);
        check("a design they made may be shared", Catalogue.refusal(true, mine, "me", List.of(), Long.MAX_VALUE).isEmpty());
        check("not with the shelf off", Catalogue.refusal(false, mine, "me", List.of(), Long.MAX_VALUE).equals(Optional.of(Refusal.OFF)));
        check("not someone else's, nor one they haven't got", Catalogue.refusal(true, seen, "me", List.of(), Long.MAX_VALUE).equals(Optional.of(Refusal.NOT_YOURS))
                && Catalogue.refusal(true, null, "me", List.of(), Long.MAX_VALUE).equals(Optional.of(Refusal.NOT_YOURS)));
        check("not a building", Catalogue.refusal(true, card(Kind.BUILDING, "h", "House", "Me", true), "me", List.of(), Long.MAX_VALUE).equals(Optional.of(Refusal.NO_DESIGN)));
        check("not twice", Catalogue.refusal(true, mine, "me", List.of(new Shared(mine, "you")), Long.MAX_VALUE).equals(Optional.of(Refusal.ALREADY)));
        check("not two in a minute", Catalogue.refusal(true, mine, "me", List.of(), Catalogue.SHARE_EVERY - 1).equals(Optional.of(Refusal.TOO_SOON)));
        List<Shared> full = new ArrayList<>();
        for (int i = 0; i < Catalogue.SHARED_EACH; i++) full.add(new Shared(card(Kind.SHIP, "f" + i, "F", "Me", true), "me"));
        check("not past their share", Catalogue.refusal(true, mine, "me", full, Long.MAX_VALUE).equals(Optional.of(Refusal.FULL)));
        check("which is nobody else's", Catalogue.refusal(true, mine, "you", full, Long.MAX_VALUE).isEmpty());
        List<Shared> crowd = new ArrayList<>();
        crowd.add(new Shared(card(Kind.SHIP, "few", "Few", "Few", true), "few"));
        for (int i = 1; i < Catalogue.SHELF; i++) crowd.add(new Shared(card(Kind.SHIP, "c" + i, "C", "", true), "p" + i % 11));
        List<Shared> next = Catalogue.shelve(crowd, new Shared(mine, "me"));
        check("a full shelf drops the oldest of whoever has the most", next.size() == Catalogue.SHELF && next.getFirst().owner().equals("few")
                && next.getLast().card().equals(mine) && !next.contains(crowd.get(1)));
        Shared s = new Shared(mine, "me");
        check("the owner or an operator takes it down, nobody else", Catalogue.mayRemove(s, "me", false) && Catalogue.mayRemove(s, "you", true) && !Catalogue.mayRemove(s, "you", false));
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
