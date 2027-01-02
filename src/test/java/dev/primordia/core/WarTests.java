package dev.primordia.core;

import dev.primordia.core.civ.rival.OathRules;
import dev.primordia.core.civ.rival.TownWarRules;
import dev.primordia.core.civ.rival.WarRules;
import dev.primordia.core.civ.war.ArmyRules;
import dev.primordia.core.civ.rival.WarRules.Side;
import dev.primordia.core.civ.rival.WarPayRules;
import dev.primordia.core.civ.war.HeldTown;
import dev.primordia.core.civ.war.HeldTownRules;
import dev.primordia.core.civ.war.LordRaidRules;
import dev.primordia.core.civ.rival.WarPayment;
import dev.primordia.core.civ.rival.Wars;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.people.Chain;
import dev.primordia.core.people.People;
import dev.primordia.core.people.WarWays;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.wild.WildPool;

import java.util.List;
import java.util.Random;
import java.util.UUID;

/** War and peace between sides ({@link WarRules}): Bannerlord's sums, checked against its own worked cases. */
final class WarTests {
    private WarTests() {}

    private static void check(String name, boolean ok) {
        CivTests.check("war: " + name, ok);
    }

    private static boolean about(double a, double b) {
        return Math.abs(a - b) < 0.02;
    }

    static void run() {
        // Three civilizations of 3, 2 and 2 equal cities at full strength, each touching both others.
        Side large = new Side(3, 3), small = new Side(2, 2);
        double go = WarRules.war(large, small, 0, 0.5, 0, 0, 0);
        check("the large side weighs a small one at 0.88, and a third is enough", about(go, 0.88) && WarRules.declares(small, go));
        double never = WarRules.war(small, large, 0, 0.5, 0, 0, 0);
        check("a small side never goes for the large one", !WarRules.declares(large, never) && never < 0.1);
        double nearly = WarRules.war(small, small, 0, 0.5, 0, 0, 0);
        check("two equals not quite", about(nearly, 0.30) && !WarRules.declares(small, nearly));
        check("until one has lost some troops", WarRules.declares(new Side(2, 1.6), WarRules.war(small, new Side(2, 1.6), 0, 0.5, 0, 0, 0)));
        check("the large side at war with one small one leaves the other alone", WarRules.war(large, small, 2, 0.5, 0, 0, 0) < 0);
        check("no shared border, no war", !WarRules.declares(small, WarRules.war(large, small, 0, 0, 100, 0, 0)));
        check("a lone neighbour is gone for even by one a little weaker", WarRules.declares(new Side(2, 2), WarRules.war(new Side(2, 1.8), new Side(2, 2), 0, 1, 0, 0, 0)));
        check("the small are bold and the large careful: at equal strength, twice the land doesn't go where half does",
                !WarRules.declares(new Side(2, 3), WarRules.war(new Side(4, 3), new Side(2, 3), 0, 0.5, 0, 0, 0))
                        && WarRules.declares(new Side(4, 3), WarRules.war(new Side(2, 3), new Side(4, 3), 0, 0.5, 0, 0, 0)));
        check("dislike tips two equals over, and counts for little against one much stronger",
                WarRules.declares(small, WarRules.war(small, small, 0, 0.5, 100, 0, 0)) && WarRules.war(small, new Side(6, 6), 0, 0.5, 100, 0, 0) - WarRules.war(small, new Side(6, 6), 0, 0.5, 0, 0, 0) < 0.02);
        check("a cautious ruler sees more risk in a war that looks bad, a bold one less in a win that looks good",
                WarRules.war(small, large, 0, 0.5, 0, 0, 1) < never && WarRules.war(large, small, 0, 0.5, 0, 1, 0) < go);

        // The tally.
        check("only a lead counts, and never more than 750", WarRules.tally(-5, 40, 0, 2, 0) == 0 && WarRules.tally(400, 40, 2, 1, 9) == WarRules.MOST);
        check("a quarter of their troops is 31, one of their three cities 333", about(WarRules.tally(10, 40, 0, 2, 0), 31.25) && about(WarRules.tally(0, 40, 1, 2, 0), 333.33));
        check("an even war feels half as risky, a losing one more and more", WarRules.going(100, 100) == 0.5 && WarRules.going(0, 300) > 1.4 && WarRules.going(300, 0) == 1);
        check("a quiet war tires after its first dawns", WarRules.tired(5, 0, 80) == 1 && WarRules.tired(8, 2, 80) < 0.2 && WarRules.tired(8, 80, 80) == 1);

        // Peace: equal sides, half the border shared (1.3 either way).
        Side even = new Side(2, 2);
        double young = WarRules.peace(even, even, 0, 1.3, 0, 1, WarRules.going(0, 0));
        check("an even war under five dawns goes on", !WarRules.wantsPeace(even, young));
        double old = WarRules.peace(even, even, 0, 1.3, 0, 0.1, WarRules.going(0, 0));
        check("a quiet old one ends", WarRules.wantsPeace(even, old));
        Side weak = new Side(2, 2), strong = new Side(2, 3);
        check("the weaker side that is behind wants out, the stronger that is ahead doesn't",
                WarRules.wantsPeace(weak, WarRules.peace(weak, strong, 0, 1.3, 0, 1, WarRules.going(0, 200))) && !WarRules.wantsPeace(strong, WarRules.peace(strong, weak, 0, 1.3, 0, 1, WarRules.going(200, 0))));
        Side crushed = new Side(1, 0.5), crusher = new Side(5, 5);
        double plea = WarRules.peace(crushed, crusher, 0, 1.3, 0, 1, WarRules.going(0, 400)), theirs = WarRules.peace(crusher, crushed, 0, 1.3, 0, 1, WarRules.going(400, 0));
        check("one who is crushing a small side refuses its plea, until the war is old", WarRules.wantsPeace(crushed, plea) && !WarRules.granted(crushed, crusher, plea, theirs, 10) && WarRules.granted(crushed, crusher, plea, theirs, WarRules.EARLY + 1));
        check("two sides of a size let each other go", WarRules.granted(weak, strong, 0.5, -0.5, 10));
        walls();
        armies();
        towns();
        oaths();
        winOver();
        payments();
        heldTowns();
        lordRaids();
        dawns();
        waysAtDawn();
        dawnsOfPeoples();
    }

    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);

    /** Dawn after dawn for civilizations of 3, 2 and 2 cities, each touching both others: how many wars there are, and that they end. */
    /** Players as a side: weighed like any other, but only while they may be, with a day's warning, and peace is theirs to answer. */
    private static void lordRaids() {
        check("no lord comes to a town in its first days", !LordRaidRules.may(TownWarRules.YOUNG - 1, -1, -1, -1) && LordRaidRules.may(TownWarRules.YOUNG, -1, -1, -1));
        check("nor in its safe days, nor the same side too soon, nor twice on one day", !LordRaidRules.may(10, 11, -1, -1) && !LordRaidRules.may(10, -1, 12, -1) && !LordRaidRules.may(10, -1, -1, 10) && LordRaidRules.may(10, 10, 10, 9));
        check("a lord dares it at twice the guards", LordRaidRules.dares(40, 20) && !LordRaidRules.dares(39, 20));
    }

    private static void heldTowns() {
        check("a town is held 20 days played at most", HeldTownRules.left(10, 10) == HeldTownRules.DAYS && !HeldTownRules.over(29, 10) && HeldTownRules.over(30, 10));
        check("both are told 5 days before", HeldTownRules.warns(25, 10) && !HeldTownRules.warns(24, 10) && !HeldTownRules.warns(26, 10));
        check("bought back for 10 days of its income", HeldTownRules.price(120) == 1200 && HeldTownRules.price(-5) == 0);
        check("who is left stays, up to what the town could post, and at least one", HeldTownRules.garrison(40, 25) == 25 && HeldTownRules.garrison(7, 25) == 7 && HeldTownRules.garrison(0, 0) == 1);
        check("those who hold it fall for good", new HeldTown(A, B, B, 3, 24).fewer(18).troops() == 6);
    }

    private static void payments() {
        check("level or ahead pays nothing, a little behind pays the least", WarPayRules.share(100, 100) == 0 && WarPayRules.share(300, 100) == 0 && WarPayRules.share(100, 100 + WarRules.EVEN) == 0.05);
        check("5, 10 and 15 percent by how far behind", WarPayRules.share(0, 200) == 0.05 && WarPayRules.share(0, 400) == 0.10 && WarPayRules.share(0, WarRules.MOST) == 0.15);
        check("a day's sum is that share of the income, times the rate", WarPayRules.daily(1000, 0.15) == Math.round(1000 * 0.15 * WarPayRules.RATE) && WarPayRules.daily(1000, 0) == 0 && WarPayRules.daily(0, 0.15) == 0);
        check("something owed is never nothing", WarPayRules.daily(10, 0.05) == 1);
        WarPayment p = new WarPayment(A, B, 40, WarPayRules.DAYS, 0);
        check("the rest is the sum for the dawns left", p.rest() == 40 * WarPayRules.DAYS && p.paid().left() == WarPayRules.DAYS - 1 && p.paid().rest() == 40 * (WarPayRules.DAYS - 1));
        check("a missed dawn is still owed", p.miss().left() == p.left() && !WarPayRules.broken(p.miss()) && WarPayRules.broken(p.miss().miss()));
        check("it runs between its two, either way", p.between(B, A) && !p.between(A, C));
    }

    /** A town in a ruler's service ({@code OathRules}). */
    private static void oaths() {
        UUID town = new UUID(9, 1), other = new UUID(9, 2);
        OathRules.Oath o = new OathRules.Oath(town, A, 3, 3, 0);
        java.util.function.Predicate<UUID> players = x -> x.equals(town) || x.equals(other);
        Wars.State wars = Wars.State.NONE.with(new Wars.War(B, A, 2, 100, 0, 0, 0, 0, 0, 0)).with(new Wars.War(A, other, 2, 100, 0, 0, 0, 0, 0, 0)).with(new Wars.War(town, C, 1, 100, 0, 0, 0, 0, 0, 0));
        OathRules.Follow f = OathRules.follow(wars, o, players, 5);
        check("a sworn town joins its ruler's war on his side, from today", f.join().size() == 1 && f.join().get(0).a().equals(B) && f.join().get(0).b().equals(town) && f.join().get(0).began() == 5);
        check("it is never set against another town of players", f.join().stream().noneMatch(w -> w.has(other)));
        check("a war its ruler does not have is over for it", f.leave().equals(List.of(C)));
        Wars.State joined = wars.with(f.join().get(0)).peace(town, C, 5);
        OathRules.Follow done = OathRules.follow(joined, o, players, 5);
        check("then there is nothing more to do", done.join().isEmpty() && done.leave().isEmpty());
        OathRules.Follow peace = OathRules.follow(joined.peace(A, B, 6), o, players, 6);
        check("his peace is its peace", peace.join().isEmpty() && peace.leave().equals(List.of(B)));
        check("a ruler who thinks well of a town at peace with everybody takes its oath", OathRules.refusal(true, false, false, false, 0, OathRules.STANDING).isEmpty());
        check("not one who rules nothing", OathRules.refusal(false, false, false, false, 0, 50).orElseThrow() == OathRules.No.NOT_RULER);
        check("not from a town at war", OathRules.refusal(true, false, true, false, 0, 50).orElseThrow() == OathRules.No.AT_WAR);
        check("not from one with allies", OathRules.refusal(true, false, false, true, 0, 50).orElseThrow() == OathRules.No.ALLIES);
        check("not from one he thinks little of", OathRules.refusal(true, false, false, false, 0, OathRules.STANDING - 1).orElseThrow() == OathRules.No.STANDING);
        OathRules.Sworn s = OathRules.Sworn.NONE.with(o);
        check("an oath is kept by the town", s.of(town).isPresent() && s.of(other).isEmpty());
        OathRules.Sworn left = s.without(town, 10);
        check("a town that broke its oath waits before it swears again", left.of(town).isEmpty() && left.wait(town, 10) == OathRules.WAIT && left.wait(town, 10 + OathRules.WAIT) == 0
                && OathRules.refusal(true, false, false, false, left.wait(town, 12), 50).orElseThrow() == OathRules.No.WAIT);
        check("one whose ruler is gone does not", s.without(town, -1).wait(town, 10) == 0);
        check("the wait is forgotten when it is over", left.tidy(10 + OathRules.WAIT).left().isEmpty() && left.tidy(11).left().size() == 1);
        check("a side that goes by another name is still served", s.renamed(A, C).of(town).orElseThrow().ruler().equals(C));
        check("the pay is half the wages", OathRules.pay(100) == 50 && OathRules.pay(0) == 0);
        check("pay for enemies struck down stops at the day's most", OathRules.heads(3, 0) == 3 * OathRules.HEAD && OathRules.heads(1000, 0) == OathRules.HEADS_A_DAY && OathRules.heads(5, OathRules.HEADS_A_DAY) == 0);
        check("and starts again the next day", o.paid(3, 50).paid(3, 20).heads() == 70 && o.paid(3, 50).paid(4, 20).heads() == 20);
    }

    /** Winning a lord over ({@code WinOverRules}). */
    private static void winOver() {
        check("a lord who thinks ill of a town never says yes", dev.primordia.core.civ.roam.WinOverRules.chance(-1, false, dev.primordia.core.civ.rival.RivalTrait.MERCHANT) == 0
                && dev.primordia.core.civ.roam.WinOverRules.odds(0) == 0);
        double plain = dev.primordia.core.civ.roam.WinOverRules.chance(40, false, dev.primordia.core.civ.rival.RivalTrait.BUILDER);
        check("what he thinks of it counts most", about(plain, 0.38) && dev.primordia.core.civ.roam.WinOverRules.chance(80, false, dev.primordia.core.civ.rival.RivalTrait.BUILDER) > plain);
        check("one at war with the town is harder", about(dev.primordia.core.civ.roam.WinOverRules.chance(40, true, dev.primordia.core.civ.rival.RivalTrait.BUILDER), plain - 0.2));
        check("a Martial one holds to his word, a Merchant can be bought", dev.primordia.core.civ.roam.WinOverRules.chance(40, false, dev.primordia.core.civ.rival.RivalTrait.MARTIAL) < plain
                && dev.primordia.core.civ.roam.WinOverRules.chance(40, false, dev.primordia.core.civ.rival.RivalTrait.MERCHANT) > plain);
        check("one beaten at their own contest listens: ten in a hundred more, and never more than the most", about(dev.primordia.core.civ.roam.WinOverRules.chance(40, false, dev.primordia.core.civ.rival.RivalTrait.BUILDER, true), plain + 0.1)
                && dev.primordia.core.civ.roam.WinOverRules.chance(100, false, dev.primordia.core.civ.rival.RivalTrait.MERCHANT, true) == dev.primordia.core.civ.roam.WinOverRules.MOST && dev.primordia.core.civ.roam.WinOverRules.chance(-1, false, dev.primordia.core.civ.rival.RivalTrait.BUILDER, true) == 0);
        check("it is never certain and, for one who thinks no ill, never hopeless", dev.primordia.core.civ.roam.WinOverRules.chance(100, false, dev.primordia.core.civ.rival.RivalTrait.MERCHANT) == dev.primordia.core.civ.roam.WinOverRules.MOST
                && dev.primordia.core.civ.roam.WinOverRules.chance(0, true, dev.primordia.core.civ.rival.RivalTrait.MARTIAL) == dev.primordia.core.civ.roam.WinOverRules.LEAST);
        check("the player is told slim, fair or good", dev.primordia.core.civ.roam.WinOverRules.odds(0.1) == 1 && dev.primordia.core.civ.roam.WinOverRules.odds(0.4) == 2 && dev.primordia.core.civ.roam.WinOverRules.odds(0.7) == 3);
        check("he is never free, and a greater lord costs more", dev.primordia.core.civ.roam.WinOverRules.price(0) > 0 && dev.primordia.core.civ.roam.WinOverRules.price(5) > dev.primordia.core.civ.roam.WinOverRules.price(1));
        check("a lord who has led a while, is free and unasked can be asked", dev.primordia.core.civ.roam.WinOverRules.refusal(false, 10, -1, false, false, true, 1000, 500).isEmpty());
        check("never a ruler", dev.primordia.core.civ.roam.WinOverRules.refusal(true, 100, -1, false, false, true, 1000, 500).orElseThrow() == dev.primordia.core.civ.roam.WinOverRules.No.RULER);
        check("not one who has just taken over", dev.primordia.core.civ.roam.WinOverRules.refusal(false, 9, -1, false, false, true, 1000, 500).orElseThrow() == dev.primordia.core.civ.roam.WinOverRules.No.NEW);
        check("not one who said no days ago, but later again", dev.primordia.core.civ.roam.WinOverRules.refusal(false, 50, 4, false, false, true, 1000, 500).orElseThrow() == dev.primordia.core.civ.roam.WinOverRules.No.ASKED
                && dev.primordia.core.civ.roam.WinOverRules.refusal(false, 50, 5, false, false, true, 1000, 500).isEmpty());
        check("not one at a siege or who holds captives", dev.primordia.core.civ.roam.WinOverRules.refusal(false, 50, -1, true, false, true, 1000, 500).orElseThrow() == dev.primordia.core.civ.roam.WinOverRules.No.BUSY
                && dev.primordia.core.civ.roam.WinOverRules.refusal(false, 50, -1, false, true, true, 1000, 500).orElseThrow() == dev.primordia.core.civ.roam.WinOverRules.No.CAPTIVES);
        check("not by one with no room or too little money", dev.primordia.core.civ.roam.WinOverRules.refusal(false, 50, -1, false, false, false, 1000, 500).orElseThrow() == dev.primordia.core.civ.roam.WinOverRules.No.FULL
                && dev.primordia.core.civ.roam.WinOverRules.refusal(false, 50, -1, false, false, true, 499, 500).orElseThrow() == dev.primordia.core.civ.roam.WinOverRules.No.POOR);
        check("his troops come as far as there is room", dev.primordia.core.civ.roam.WinOverRules.troops(30, 16) == 16 && dev.primordia.core.civ.roam.WinOverRules.troops(5, 16) == 5 && dev.primordia.core.civ.roam.WinOverRules.troops(5, 0) == 0);
    }

    private static void towns() {
        // The large side of 3 cities next to a town with one city, as strong as a small side. (4 sides, so that 3 cities are not more than half.)
        List<Wars.Realm> realms = List.of(new Wars.Realm(A, 3, 3, 60, 3, 0, 0), new Wars.Realm(B, 3, 2, 40, 2, 0, 0), new Wars.Realm(C, 2, 2, 40, 2, 0, 0));
        boolean[] open = {false}, still = {false};
        Wars.Towns towns = new Wars.Towns() {
            @Override public boolean is(UUID side) { return side.equals(B); }
            @Override public boolean open(UUID by, UUID town) { return open[0]; }
            @Override public boolean still(Wars.War w) { return still[0]; }
        };
        java.util.function.ToDoubleBiFunction<UUID, UUID> border = (x, y) -> x.equals(C) || y.equals(C) ? 0 : 1;
        Wars.Dawn d = Wars.dawn(Wars.State.NONE, realms, border, (x, y) -> 0, (x, y) -> 1, towns, 10, () -> 0);
        check("nobody declares war on players who are spared or away", d.state().wars().isEmpty());
        open[0] = true;
        d = Wars.dawn(Wars.State.NONE, realms, border, (x, y) -> 0, (x, y) -> 1, towns, 10, () -> 0);
        Wars.War w = d.state().war(A, B).orElse(null);
        check("on players who may be, it is declared by the same sum, and begins a dawn later", w != null && w.a().equals(A) && w.began() == 10 + TownWarRules.WARNING
                && d.events().equals(List.of(new Wars.Event(Wars.Event.Kind.WAR, A, B))));
        check("players weigh nothing at dawn themselves", Wars.dawn(Wars.State.NONE, List.of(realms.get(1), new Wars.Realm(C, 1, 0.2, 4, 1, 0, 0)), (x, y) -> 1, (x, y) -> 0, (x, y) -> 1, towns, 10, () -> 0).state().wars().isEmpty());
        // A war the large side is losing badly: it wants peace, and the players are asked.
        Wars.State lost = Wars.State.NONE.with(new Wars.War(A, B, 0, 100, 60, 0, 0, 2, 0, 0));
        List<Wars.Realm> weak = List.of(new Wars.Realm(A, 1, 0.3, 6, 1, 0, 0), new Wars.Realm(B, 5, 5, 100, 4, 0, 0));
        d = Wars.dawn(lost, weak, (x, y) -> 1, (x, y) -> 0, (x, y) -> 1, towns, 60, () -> 0);
        check("a side that wants peace with players offers it, and the war goes on until they answer", d.state().war(A, B).isPresent() && d.events().equals(List.of(new Wars.Event(Wars.Event.Kind.OFFER, A, B))));
        check("asked by the players, it grants that peace", Wars.grants(lost, weak, lost.wars().get(0), weak.get(1), weak.get(0), (x, y) -> 1, (x, y) -> 0, 60));
        List<Wars.Realm> strong = List.of(new Wars.Realm(A, 5, 5, 100, 4, 0, 0), new Wars.Realm(B, 2, 0.3, 6, 1, 0, 0));
        Wars.State winning = Wars.State.NONE.with(new Wars.War(A, B, 0, 100, 0, 5, 0, 0, 0, 0));
        check("one that is winning early refuses players as it would anyone", !Wars.grants(winning, strong, winning.wars().get(0), strong.get(1), strong.get(0), (x, y) -> 1, (x, y) -> 0, 5));
        still[0] = true;
        check("a war that stands still is not weighed", Wars.dawn(lost, weak, (x, y) -> 1, (x, y) -> 0, (x, y) -> 1, towns, 60, () -> 0).events().isEmpty());
        check("a day it stood still is no day of it", lost.wars().get(0).later().began() == 1);
        // What spares players.
        check("a war stands still once all have been away 10 minutes", TownWarRules.still(TownWarRules.AWAY, -1) && !TownWarRules.still(TownWarRules.AWAY - 1, -1) && !TownWarRules.still(0, -1));
        check("but not in the day after they declared it themselves", !TownWarRules.still(TownWarRules.AWAY, TownWarRules.OWN - 1) && TownWarRules.still(TownWarRules.AWAY, TownWarRules.OWN));
        check("no war on a town in its first 3 days, with nobody on, or spared", !TownWarRules.open(true, 2, false) && TownWarRules.open(true, 3, false) && !TownWarRules.open(false, 30, false) && !TownWarRules.open(true, 30, true));
        check("the reason told is strength, then border, then land", TownWarRules.reason(3, 2, 0.9) == TownWarRules.Reason.STRENGTH && TownWarRules.reason(2, 2, 0.5) == TownWarRules.Reason.BORDER
                && TownWarRules.reason(2, 2, 0.2) == TownWarRules.Reason.LAND);
        // Their troops in a rival city's hands.
        check("a city lets captives go after 20 days, and their town is reminded 5 days before", !dev.primordia.core.civ.war.CityCaptiveRules.letGo(29, 10) && dev.primordia.core.civ.war.CityCaptiveRules.letGo(30, 10)
                && dev.primordia.core.civ.war.CityCaptiveRules.warns(25, 10) && !dev.primordia.core.civ.war.CityCaptiveRules.warns(24, 10) && dev.primordia.core.civ.war.CityCaptiveRules.left(12, 10) == 18);
        dev.primordia.core.civ.war.Squad six = dev.primordia.core.civ.war.Squad.levies(UUID.randomUUID(), 6, UUID.randomUUID(), new dev.primordia.core.claim.Claimant("city", UUID.randomUUID()));
        check("their ransom is what as many recruits cost to hire, not the half a city pays for captives", dev.primordia.core.civ.war.CityCaptiveRules.ransom(new dev.primordia.core.civ.war.Roster(List.of(six)))
                == 6 * dev.primordia.core.civ.war.SquadTuning.now().price(1) && dev.primordia.core.civ.war.CityCaptiveRules.ransom(six) > dev.primordia.core.civ.war.CaptiveRules.ransom(six));
        check("only the leader or the Marshal starts a war by a siege", dev.primordia.core.civ.TownRoles.Act.START_WAR.needs == dev.primordia.core.civ.TownRoles.Rank.LEADER
                && dev.primordia.core.civ.TownRoles.Act.START_WAR.office == dev.primordia.core.civ.TownRoles.Office.MARSHAL);
        check("refused, a town asks again after 2 dawns", TownWarRules.mayAsk(5, -1) && !TownWarRules.mayAsk(5, 4) && TownWarRules.mayAsk(6, 4));
    }

    private static void walls() {
        Wars.War w = new Wars.War(A, B, 0, 100, 0, 0, 0, 0, 0, 0);
        Wars.State at = Wars.State.NONE.with(w);
        Wars.Realm us = new Wars.Realm(A, 2, 2, 40, 2, 0, 0), field = new Wars.Realm(B, 2, 2, 0, 40, 2, 0, 0), behind = new Wars.Realm(B, 2, 2, 2, 40, 2, 0, 0);
        check("an enemy behind walls is less to be afraid of: peace with them is worth less", Wars.peace(at, List.of(us, behind), w, us, behind, (a, b) -> 1, (a, b) -> 0, 10) < Wars.peace(at, List.of(us, field), w, us, field, (a, b) -> 1, (a, b) -> 0, 10));
        Wars.Dawn d = Wars.dawn(at, List.of(us, field), (a, b) -> 0, (a, b) -> 0, 1, () -> 0);
        check("two that no longer border each other make peace as soon as either weighs it", d.state().wars().isEmpty() && d.events().size() == 1 && d.events().get(0).kind() == Wars.Event.Kind.PEACE);
    }

    private static void armies() {
        check("an army is gathered for a siege worth 0.2 with everyone, by chance, certain from 1", ArmyRules.gathers(0.5, 0, 0.49) && !ArmyRules.gathers(0.5, 0, 0.5) && !ArmyRules.gathers(0.2, 0, 0) && ArmyRules.gathers(1.2, 0, 0.99));
        check("where a lord could do it alone the army still wins the tie", ArmyRules.gathers(0.6, 0.6, 0.1) && !ArmyRules.gathers(0.5, 0.6, 0.1));
        check("a party is called when over six tenths full and fed", ArmyRules.fit(19, 30, 2, 2) && !ArmyRules.fit(18, 30, 3, 2) && !ArmyRules.fit(30, 30, 1, 2));
        check("seven tenths of a side's lords may be in armies, rounded up", ArmyRules.room(2, 0) == 2 && ArmyRules.room(3, 0) == 3 && ArmyRules.room(10, 3) == 4 && ArmyRules.room(2, 2) == 0);
        check("for three days the leader waits for nine tenths of the strength", !ArmyRules.setsOut(89, 100, 1000) && ArmyRules.setsOut(91, 100, 1000) && !ArmyRules.setsOut(80, 100, ArmyRules.WAITS));
        check("then for three quarters, and a hundredth less each hour: half is enough a day later", ArmyRules.setsOut(76, 100, ArmyRules.WAITS + 1) && !ArmyRules.setsOut(60, 100, ArmyRules.WAITS + 10 * ArmyRules.HOUR)
                && ArmyRules.setsOut(51, 100, ArmyRules.WAITS + 25 * ArmyRules.HOUR) && ArmyRules.setsOut(1, 100, ArmyRules.WAITS + 80 * ArmyRules.HOUR));
        check("a day takes 2.6 off the cohesion with one lord joined, 2.9 with two, more if some starve", about(ArmyRules.fall(1, 0, 0), 2.625) && about(ArmyRules.fall(2, 0, 0), 2.875) && ArmyRules.fall(2, 1, 1) > ArmyRules.fall(2, 0, 0));
        check("so an army lasts about 25 days", (ArmyRules.COHESION - ArmyRules.BREAKS) / ArmyRules.fall(2, 0, 0) > 23 && (ArmyRules.COHESION - ArmyRules.BREAKS) / ArmyRules.fall(1, 0, 0) < 28);
        check("under 40 it wants less, and under 30 it breaks up unless it is besieging", ArmyRules.will(50) == 1 && about(ArmyRules.will(20), 0.5) && ArmyRules.will(10) == 0 && ArmyRules.breaks(29, false) && !ArmyRules.breaks(31, false)
                && !ArmyRules.breaks(5, true) && ArmyRules.breaks(0.1, true));
        check("more than half of it starving ends it", ArmyRules.starves(2, 3) && !ArmyRules.starves(1, 2));
        java.util.UUID a = java.util.UUID.randomUUID(), b = java.util.UUID.randomUUID(), c = java.util.UUID.randomUUID();
        var army = new dev.primordia.core.civ.war.LordArmy(a, List.of(b, c), List.of(), java.util.UUID.randomUUID(), a, 0, 0, false, 100, 0);
        check("the called join one by one, and one who is gone is no longer of it", army.has(b) && !army.isJoined(b) && army.join(b).isJoined(b) && army.join(b).join(b).joined().size() == 1 && !army.join(b).without(b).has(b)
                && army.join(java.util.UUID.randomUUID()).joined().isEmpty());
    }

    private static void dawns() {
        List<Wars.Realm> realms = List.of(new Wars.Realm(A, 3, 3, 60, 3, 0, 0), new Wars.Realm(B, 2, 2, 40, 2, 0, 0), new Wars.Realm(C, 2, 2, 40, 2, 0, 0));
        int worlds = 400, by10 = 0, by30 = 0, most = 0, largeBegan = 0, smallOnLarge = 0, ended = 0, twoAtOnce = 0;
        for (int seed = 0; seed < worlds; seed++) {
            Random r = new Random(seed);
            Wars.State state = Wars.State.NONE;
            for (int day = 1; day <= 30; day++) {
                Wars.Dawn d = Wars.dawn(state, realms, (x, y) -> 0.5, (x, y) -> 0, day, r::nextDouble);
                state = d.state();
                for (Wars.Event e : d.events()) {
                    if (e.kind() == Wars.Event.Kind.PEACE) ended++;
                    else {
                        if (day <= 10) by10++;
                        by30++;
                        if (e.by().equals(A)) largeBegan++;
                        else if (e.with().equals(A)) smallOnLarge++;
                    }
                }
                most = Math.max(most, state.wars().size());
                if (state.of(A).size() > 1) twoAtOnce++;
            }
        }
        System.out.printf(java.util.Locale.ROOT, "War dawns, 3/2/2 cities, %d worlds: %.2f wars begun by day 10, %.2f by day 30, %.2f ended by day 30, most at once %d%n", worlds, by10 / (double) worlds, by30 / (double) worlds, ended / (double) worlds, most);
        check("the large side begins the wars, and a small one never goes for it", largeBegan == by30 && smallOnLarge == 0 && by30 > 0);
        check("it goes to war nearly as soon as it may: most worlds have one by day 10", by10 >= worlds * 0.9);
        check("it never fights both small sides at once", twoAtOnce == 0 && most == 1);
        check("a war in which nothing happens ends, and whoever made peace rests five dawns: no more than three in thirty days", ended > 0 && by30 <= worlds * 3);
        // With cities changing hands: one who holds half of all there are begins nothing.
        List<Wars.Realm> grown = List.of(new Wars.Realm(A, 4, 4, 80, 4, 0, 0), new Wars.Realm(B, 1, 1, 20, 1, 0, 0), new Wars.Realm(C, 2, 2, 40, 2, 0, 0));
        boolean any = false;
        for (int seed = 0; seed < 50; seed++) {
            Random r = new Random(seed);
            Wars.State state = Wars.State.NONE;
            for (int day = 1; day <= 30; day++) {
                Wars.Dawn d = Wars.dawn(state, grown, (x, y) -> 0.5, (x, y) -> 0, day, r::nextDouble);
                state = d.state();
                any |= d.events().stream().anyMatch(e -> e.kind() == Wars.Event.Kind.WAR && e.by().equals(A));
            }
        }
        check("a side with half of all the cities begins no war", !any);
        Wars.War w = new Wars.War(A, B, 1, 100, 0, 0, 0, 0, 0, 0).with(B, 10, 0, 0).with(A, 0, 1, 2);
        check("a war counts what each side lost, took and raided", w.lostB() == 10 && w.tookA() == 1 && w.raidsA() == 2 && w.tally(A, 40, 1) > 500 && w.tally(B, 60, 3) == 0);
        Wars.State made = Wars.State.NONE.with(w).peace(A, B, 9);
        check("peace ends it and no new war may begin for five dawns", made.wars().isEmpty() && made.truce(B, A, 13) && !made.truce(A, B, 14));
    }

    /** Each way of life in a dawn of its own: A is the larger of three and would begin a war with either. */
    private static void waysAtDawn() {
        List<Wars.Realm> realms = List.of(new Wars.Realm(A, 3, 3, 60, 3, 0, 0), new Wars.Realm(B, 2, 2, 40, 2, 0, 0), new Wars.Realm(C, 2, 2, 40, 2, 0, 0));
        check("as anybody, the larger begins it", begins(realms, WayOfLife.WING, Chain.Link.NONE, 0, false, () -> 0));
        check("a tank doesn't, nor a scrounger", !begins(realms, WayOfLife.TANK, Chain.Link.NONE, 0, true, () -> 0) && !begins(realms, WayOfLife.SCAVENGER, Chain.Link.HUNTED, 90, true, () -> 0));
        check("a herd does only when it was struck, or for its hunter", !begins(realms, WayOfLife.HERD, Chain.Link.NONE, 90, false, () -> 0) && begins(realms, WayOfLife.HERD, Chain.Link.NONE, 0, true, () -> 0)
                && begins(realms, WayOfLife.HERD, Chain.Link.HUNTED, 41, false, () -> 0) && !begins(realms, WayOfLife.HERD, Chain.Link.HUNTED, 39, false, () -> 0));
        check("a hidden hunter does half as often", begins(realms, WayOfLife.STALKER, Chain.Link.NONE, 0, false, () -> 0.42) && !begins(realms, WayOfLife.STALKER, Chain.Link.NONE, 0, false, () -> 0.43) && begins(realms, WayOfLife.PACK, Chain.Link.NONE, 0, false, () -> 0.43));
        List<Wars.Realm> equal = List.of(new Wars.Realm(A, 2, 2, 60, 2, 0, 0), new Wars.Realm(B, 2, 2, 40, 2, 0, 0));
        check("a pack begins one on its prey that it wouldn't on an equal", begins(equal, WayOfLife.PACK, Chain.Link.HUNTS, 0, false, () -> 0) && !begins(equal, WayOfLife.PACK, Chain.Link.NONE, 0, false, () -> 0) && !begins(equal, WayOfLife.WING, Chain.Link.HUNTS, 0, false, () -> 0));

        // Three weak neighbours, one of them at war already: twice as likely for a pack.
        UUID d = new UUID(0, 9);
        List<Wars.Realm> many = List.of(new Wars.Realm(A, 5, 9, 60, 5, 0, 0), new Wars.Realm(B, 2, 2, 40, 2, 0, 0), new Wars.Realm(C, 2, 2, 40, 2, 0, 0), new Wars.Realm(d, 2, 2, 40, 2, 0, 0));
        Wars.State busy = Wars.State.NONE.with(new Wars.War(C, d, 1, 80, 0, 0, 0, 0, 0, 0));
        int[] on = new int[2];
        for (WayOfLife w : List.of(WayOfLife.PACK, WayOfLife.WING)) for (int i = 0; i < 1000; i++) {
            double at = (i + 0.5) / 1000;
            int[] n = {0};
            Wars.Dawn dawn = Wars.dawn(busy, many, (x, y) -> x.equals(A) ? 1 : 0, (x, y) -> 0, (x, y) -> 1, Wars.Towns.NONE, peoples(w, Chain.Link.NONE, false), 2, () -> n[0]++ == 1 ? at : 0);
            if (dawn.events().stream().anyMatch(e -> e.kind() == Wars.Event.Kind.WAR && e.with().equals(B))) on[w == WayOfLife.PACK ? 0 : 1]++;
        }
        check("a pack goes for the quiet neighbour one time in five, others one in three", Math.abs(on[0] - 200) <= 1 && Math.abs(on[1] - 333) <= 1);

        // A long and idle war: everybody else has had enough of it, a tank before its twentieth dawn has not.
        List<Wars.Realm> even = List.of(new Wars.Realm(A, 2, 2, 40, 2, 0, 0), new Wars.Realm(B, 2, 2, 40, 2, 0, 0));
        Wars.State war = Wars.State.NONE.with(new Wars.War(A, B, 1, 80, 0, 0, 0, 0, 0, 0));
        check("others make peace in an idle war", peace(war, even, WayOfLife.WING, 18));
        check("with a tank there is none before the twentieth dawn", !peace(war, even, WayOfLife.TANK, 20) && peace(war, even, WayOfLife.TANK, 21));
        check("nor for players who ask it", !Wars.grants(war, even, war.wars().get(0), even.get(1), even.get(0), (x, y) -> 0.5, (x, y) -> 0, peoples(WayOfLife.TANK, Chain.Link.NONE, false), 20)
                && Wars.grants(war, even, war.wars().get(0), even.get(1), even.get(0), (x, y) -> 0.5, (x, y) -> 0, peoples(WayOfLife.TANK, Chain.Link.NONE, false), 21));
        Wars.War robbed = new Wars.War(A, B, 1, 80, 0, 0, 0, 1, 0, 0), robs = new Wars.War(A, B, 1, 80, 0, 0, 1, 0, 0, 0);
        check("a herd that lost a city wants peace less than others would", Wars.peace(war, even, robbed, even.get(0), even.get(1), (x, y) -> 0.5, (x, y) -> 0, WayOfLife.HERD, 15) < Wars.peace(war, even, robbed, even.get(0), even.get(1), (x, y) -> 0.5, (x, y) -> 0, WayOfLife.WING, 15));
        check("but not one that took one", Wars.peace(war, even, robs, even.get(0), even.get(1), (x, y) -> 0.5, (x, y) -> 0, WayOfLife.HERD, 15) == Wars.peace(war, even, robs, even.get(0), even.get(1), (x, y) -> 0.5, (x, y) -> 0, WayOfLife.WING, 15));
    }

    private static Wars.Peoples peoples(WayOfLife way, Chain.Link link, boolean struck) {
        return new Wars.Peoples() {
            @Override public WayOfLife way(UUID side) { return way; }
            @Override public Chain.Link link(UUID us, UUID them) { return link; }
            @Override public boolean struck(UUID us, UUID by) { return struck; }
        };
    }

    private static boolean begins(List<Wars.Realm> realms, WayOfLife way, Chain.Link link, double dislike, boolean struck, java.util.function.DoubleSupplier luck) {
        return Wars.dawn(Wars.State.NONE, realms, (x, y) -> x.equals(A) ? 0.5 : 0, (x, y) -> dislike, (x, y) -> 1, Wars.Towns.NONE, peoples(way, link, struck), 1, luck).events().stream().anyMatch(e -> e.kind() == Wars.Event.Kind.WAR && e.by().equals(A));
    }

    private static boolean peace(Wars.State war, List<Wars.Realm> realms, WayOfLife way, long day) {
        return !Wars.dawn(war, realms, (x, y) -> 0.5, (x, y) -> 0, (x, y) -> 1, Wars.Towns.NONE, peoples(way, Chain.Link.NONE, false), day, () -> 0).events().isEmpty();
    }

    private static final class Tally {
        final java.util.EnumMap<WayOfLife, Integer> sides = new java.util.EnumMap<>(WayOfLife.class), began = new java.util.EnumMap<>(WayOfLife.class);
        int by10, by30, ended, most, quiet;

        String line(String what, int worlds) {
            return String.format(java.util.Locale.ROOT, "%s, %d worlds: %.2f wars begun by day 10, %.2f by day 30, %.2f ended by day 30, most at once %d, %.0f%% of worlds without one",
                    what, worlds, by10 / (double) worlds, by30 / (double) worlds, ended / (double) worlds, most, 100.0 * quiet / worlds);
        }
    }

    /** The same 400 worlds, each side a people drawn from a new world's 5,200: who picks a fight is then up to its body. */
    private static void dawnsOfPeoples() {
        List<Chain.Kin> all = new java.util.ArrayList<>();
        for (long world = 1; world <= 100; world++) for (int row = 0; row < dev.primordia.core.WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++)
            all.add(Chain.Kin.of(People.Body.of(PeopleTests.people(world, row, i, WildPool.THIRD), RealParts.PARTS), Dwelling.LAND));
        int worlds = 400;
        Tally before = worlds(all, worlds, false, true), t = worlds(all, worlds, true, true), calm = worlds(all, worlds, true, false);
        System.out.println(before.line("War dawns with the game's own dislike, 3/2/2 cities, no bodies", worlds));
        System.out.println(t.line("War dawns of peoples", worlds));
        System.out.println(calm.line("War dawns of peoples who never raid each other", worlds));
        StringBuilder table = new StringBuilder("  Begun by way of life (share of sides, share of the wars begun):");
        for (WayOfLife w : WayOfLife.values()) table.append(String.format(java.util.Locale.ROOT, " %s %.1f%% %.1f%%;", w.id(), 100.0 * t.sides.getOrDefault(w, 0) / (3 * worlds), 100.0 * t.began.getOrDefault(w, 0) / Math.max(1, t.by30)));
        System.out.println(table);
        check("with bodies the world does not go quiet: a war in most worlds by day 10, two by day 30", t.by10 >= 0.7 * worlds && t.by30 >= 2 * worlds);
        check("nor does it if nobody ever raids", calm.by10 >= 0.7 * worlds && calm.by30 >= 2 * worlds);
        check("nor is it always at war", t.by30 <= 4 * worlds && t.ended >= t.by30 / 2);
        check("no tank or scrounger ever began one", !t.began.containsKey(WayOfLife.TANK) && !t.began.containsKey(WayOfLife.SCAVENGER));
        check("packs begin more than their share, and herds less", t.began.get(WayOfLife.PACK) / (double) t.by30 > 1.2 * t.sides.get(WayOfLife.PACK) / (3.0 * worlds)
                && t.began.getOrDefault(WayOfLife.HERD, 0) / (double) t.by30 < t.sides.get(WayOfLife.HERD) / (3.0 * worlds));
        java.util.EnumMap<Chain.Link, Integer> links = new java.util.EnumMap<>(Chain.Link.class);
        Random r = new Random(5);
        for (int i = 0; i < 20_000; i++) links.merge(Chain.between(all.get(r.nextInt(all.size())), all.get(r.nextInt(all.size()))), 1, Integer::sum);
        System.out.println("Chain between two land peoples of 20,000 pairs: " + links);
    }

    /** What the game's rivals hold against a side for being one, and for its size ({@code RivalMinds.opinion}). */
    private static double sized(List<Wars.Realm> realms, UUID side) {
        int cities = realms.stream().filter(r -> r.id().equals(side)).findFirst().orElseThrow().cities();
        return -dev.primordia.core.civ.rival.RivalAims.ofRival(cities, 0) * dev.primordia.core.civ.CivTuning.now().bars().opinionStep();
    }

    private static Tally worlds(List<Chain.Kin> all, int worlds, boolean bodies, boolean raids) {
        Tally out = new Tally();
        List<Wars.Realm> realms = List.of(new Wars.Realm(A, 3, 3, 60, 3, 0, 0), new Wars.Realm(B, 2, 2, 40, 2, 0, 0), new Wars.Realm(C, 2, 2, 40, 2, 0, 0));
        for (int seed = 0; seed < worlds; seed++) {
            Random r = new Random(seed);
            java.util.Map<UUID, Chain.Kin> kin = new java.util.HashMap<>();
            for (Wars.Realm side : realms) {
                Chain.Kin k = all.get(new Random(seed * 31L + side.id().getLeastSignificantBits()).nextInt(all.size()));
                kin.put(side.id(), k);
                out.sides.merge(k.way(), 1, Integer::sum);
            }
            java.util.Map<java.util.Set<UUID>, Integer> fought = new java.util.HashMap<>();
            int[] day = {0};
            Wars.Peoples peoples = !bodies ? Wars.Peoples.NONE : new Wars.Peoples() {
                @Override public WayOfLife way(UUID side) { return kin.get(side).way(); }
                @Override public Chain.Link link(UUID us, UUID them) { return Chain.between(kin.get(us), kin.get(them)); }
                @Override public boolean struck(UUID us, UUID by) { return raids && day[0] - fought.getOrDefault(java.util.Set.of(us, by), -1000) <= WarWays.remembers(); }
            };
            Wars.State state = Wars.State.NONE;
            int began = 0;
            for (day[0] = 1; day[0] <= 30; day[0]++) {
                // At war, lords raid: whoever is at war has raided the other by its end.
                for (Wars.War w : state.wars()) if (day[0] > w.began()) fought.put(java.util.Set.of(w.a(), w.b()), day[0]);
                Wars.Dawn d = Wars.dawn(state, realms, (x, y) -> 0.5, (x, y) -> Math.max(0, sized(realms, y) - Chain.feels(peoples.link(x, y))), (x, y) -> 1, Wars.Towns.NONE, peoples, day[0], r::nextDouble);
                state = d.state();
                for (Wars.Event e : d.events()) {
                    if (e.kind() == Wars.Event.Kind.PEACE) out.ended++;
                    else {
                        began++;
                        if (day[0] <= 10) out.by10++;
                        out.by30++;
                        out.began.merge(kin.get(e.by()).way(), 1, Integer::sum);
                    }
                }
                out.most = Math.max(out.most, state.wars().size());
            }
            if (began == 0) out.quiet++;
        }
        return out;
    }
}
