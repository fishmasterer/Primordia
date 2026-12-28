package dev.primordia.core;

import dev.primordia.core.civ.TownRoles.Rank;
import dev.primordia.core.money.Bank;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.money.Purse;
import dev.primordia.core.money.TownFund;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.ship.HangarRules;
import dev.primordia.core.voyage.ship.Makers;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Yards;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/** Dependency-free checks for the purse and the town fund. Run with {@code ./gradlew moneyTests}. */
public final class MoneyTests {
    private static int passed, failed;

    private static final UUID ANN = new UUID(3, 1), BO = new UUID(3, 2), CY = new UUID(3, 3), TOWN = new UUID(4, 1), OTHER = new UUID(4, 2);

    public static void main(String[] args) throws Exception {
        purse();
        fund();
        whoPays();
        emeralds();
        starting();
        noneFromNothing();
        yards();
        counters();
        name();
        System.out.println("Money tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void purse() {
        Purse five = new Purse(5);
        check("a purse pays what it holds and no more", five.pay(5).equals(Optional.of(Purse.EMPTY)) && five.pay(6).isEmpty() && five.pay(0).equals(Optional.of(five)));
        check("a price below 0 is no way to earn", five.pay(-1).isEmpty() && five.pay(Integer.MIN_VALUE).isEmpty());
        check("a full purse holds no more", new Purse(Purse.MAX - 1).earn(Integer.MAX_VALUE).balance() == Purse.MAX && new Purse(Purse.MAX).earn(1).balance() == Purse.MAX);
        check("nothing makes one below 0", throwsOn(() -> new Purse(-1)) && throwsOn(() -> five.earn(-1)) && throwsOn(() -> new Purse(Purse.MAX + 1)));
        check("a damaged save is brought into range", Purse.of(-7).equals(Purse.EMPTY) && Purse.of(Integer.MAX_VALUE).balance() == Purse.MAX);
        Bank b = Bank.EMPTY.earn(ANN, 50);
        check("one player pays another", b.give(ANN, BO, 20).map(x -> x.purse(ANN).balance() == 30 && x.purse(BO).balance() == 20).orElse(false));
        check("not more than they have, not nothing, not less than nothing, not themselves",
                b.give(ANN, BO, 51).isEmpty() && b.give(ANN, BO, 0).isEmpty() && b.give(ANN, BO, -5).isEmpty() && b.give(ANN, ANN, 5).isEmpty());
        check("nor into a purse it won't fit in, so none is lost", b.earn(BO, Purse.MAX - 10).give(ANN, BO, 11).isEmpty());
    }

    static void fund() {
        Bank b = Bank.EMPTY.earn(CY, 40).payIn(CY, "Cy", TOWN, 7, 30).orElseThrow();
        check("anyone pays in", b.purse(CY).balance() == 10 && b.fund(TOWN).balance() == 30 && b.fund(OTHER).balance() == 0);
        check("but not more than they have", b.payIn(CY, "Cy", TOWN, 7, 11).isEmpty() && b.payIn(CY, "Cy", TOWN, 7, 0).isEmpty() && b.payIn(CY, "Cy", TOWN, 7, -30).isEmpty());
        TownFund f = b.fund(TOWN);
        check("a citizen can't spend it", f.spend(Rank.CITIZEN, 8, "Cy", 1, MoneyRules.STAR).isEmpty());
        check("a steward and the leader can", f.spend(Rank.STEWARD, 8, "Bo", 30, MoneyRules.STAR).isPresent() && f.spend(Rank.LEADER, 8, "Ann", 30, MoneyRules.STAR).isPresent());
        check("not more than it holds, nor less than nothing", f.spend(Rank.LEADER, 8, "Ann", 31, MoneyRules.STAR).isEmpty() && f.spend(Rank.LEADER, 8, "Ann", -1, MoneyRules.STAR).isEmpty());
        TownFund spent = f.spend(Rank.LEADER, 8, "Ann", 12, MoneyRules.EMBASSY).orElseThrow();
        check("every move is written down with who made it", spent.log().equals(List.of(new TownFund.Move(7, "Cy", 30, MoneyRules.FUND), new TownFund.Move(8, "Ann", -12, MoneyRules.EMBASSY))));
        Bank out = b.payOut(TOWN, Rank.LEADER, "Ann", BO, "Bo", 9, 12).orElseThrow();
        check("the leader pays a member out of it, and it makes no money", out.purse(BO).balance() == 12 && out.fund(TOWN).balance() == 18 && total(out) == total(b));
        check("written down with who and to whom", out.fund(TOWN).log().get(1).equals(new TownFund.Move(9, "Ann", -12, MoneyRules.PAID_OUT, "Bo")));
        check("nobody else may, nor more than it holds, nor nothing, nor into a purse it won't fit in", b.payOut(TOWN, Rank.STEWARD, "Bo", BO, "Bo", 9, 1).isEmpty()
                && b.payOut(TOWN, Rank.LEADER, "Ann", ANN, "Ann", 9, 31).isEmpty() && b.payOut(TOWN, Rank.LEADER, "Ann", ANN, "Ann", 9, 0).isEmpty()
                && b.payOut(TOWN, Rank.LEADER, "Ann", ANN, "Ann", 9, -5).isEmpty() && b.earn(ANN, Purse.MAX).payOut(TOWN, Rank.LEADER, "Ann", ANN, "Ann", 9, 1).isEmpty());
        TownFund full = TownFund.EMPTY;
        for (int i = 1; i <= TownFund.KEPT + 20; i++) full = full.earn(i, "", 1, MoneyRules.ROUTE);
        check("the newest moves are kept", full.log().size() == TownFund.KEPT && full.log().get(TownFund.KEPT - 1).day() == TownFund.KEPT + 20 && full.balance() == TownFund.KEPT + 20);
    }

    static void whoPays() {
        Bank b = Bank.EMPTY.earn(ANN, 50).earnFund(TOWN, 1, "", 100, MoneyRules.ROUTE);
        check("the fund pays for a steward", b.payer(ANN, Rank.STEWARD, TOWN, 80).equals(Optional.of(Bank.Payer.FUND)));
        check("a citizen pays from their own purse", b.payer(ANN, Rank.CITIZEN, TOWN, 40).equals(Optional.of(Bank.Payer.PURSE)) && b.payer(ANN, Rank.CITIZEN, TOWN, 80).isEmpty());
        check("a price is never split", b.payer(ANN, Rank.LEADER, TOWN, 101).isEmpty() && b.payForTown(ANN, "Ann", Rank.LEADER, TOWN, 1, 120, MoneyRules.STAR).isEmpty());
        check("the purse pays when the fund is short", b.earn(ANN, 100).payForTown(ANN, "Ann", Rank.LEADER, TOWN, 1, 120, MoneyRules.STAR)
                .map(x -> x.purse(ANN).balance() == 30 && x.fund(TOWN).balance() == 100).orElse(false));
        check("the reach is what they could meet", b.reach(ANN, Rank.LEADER, TOWN) == 100 && b.reach(ANN, Rank.CITIZEN, TOWN) == 50);
    }

    static void emeralds() {
        int limit = MoneyRules.EMERALDS_A_DAY;
        Bank b = Bank.EMPTY.change(ANN, 3, limit, 40).orElseThrow();
        check("an emerald changes into 50", b.purse(ANN).balance() == 40 * MoneyRules.EMERALD && MoneyRules.EMERALD == 50 && b.changeable(ANN, 3, limit) == limit - 40);
        check("a limit last counted on a later day, as in a world from when sleep moved it on, starts afresh", Bank.EMPTY.change(ANN, 400, limit, limit).orElseThrow().changeable(ANN, 12, limit) == limit);
        check("not past the day's limit", b.change(ANN, 3, limit, limit - 39).isEmpty() && b.change(ANN, 3, limit, limit - 40).isPresent());
        check("the limit is each player's own", b.changeable(BO, 3, limit) == limit);
        check("and new each day", b.changeable(ANN, 4, limit) == limit);
        check("a limit of 0 shuts it, and so does one lowered below what was changed", b.changeable(BO, 3, 0) == 0 && b.changeable(ANN, 3, 10) == 0);
        check("no more than the purse has room for", Bank.EMPTY.earn(ANN, Purse.MAX - 99).changeable(ANN, 3, limit) == 1);
        check("no way back", b.change(ANN, 3, limit, -40).isEmpty());
    }

    static void starting() {
        Bank b = Bank.EMPTY.earn(ANN, 9).earn(BO, 9).earnFund(TOWN, 1, "", 9, MoneyRules.ROUTE).earnFund(OTHER, 1, "", 9, MoneyRules.ROUTE).tell(ANN);
        Bank after = b.without(ANN, TOWN);
        check("starting over empties one player's purse and one town's fund", after.purse(ANN).balance() == 0 && after.fund(TOWN).balance() == 0
                && after.purse(BO).balance() == 9 && after.fund(OTHER).balance() == 9);
        check("the notice is given once", after.told().contains(ANN) && b.tell(ANN) == b && !b.told().contains(BO));
    }

    /** The Shipyard's balance test, for money: any order of buying, selling, paying and scrapping makes only what was earned. */
    static void noneFromNothing() {
        Random rnd = new Random(31);
        UUID[] who = {ANN, BO, CY}, towns = {TOWN, OTHER};
        Rank[] ranks = Rank.values();
        List<ShipLayout> ships = Yards.offers(5, "empire", Makers.ids().stream().filter(m -> Makers.get(m).orElseThrow().sold()).findFirst().orElseThrow(), 0x336699);
        Bank b = Bank.EMPTY;
        long earned = 0, spent = 0;
        boolean exact = true, logged = true, scrap = true;
        for (int i = 0; i < 1500; i++) {
            UUID p = who[rnd.nextInt(who.length)], q = who[rnd.nextInt(who.length)], t = towns[rnd.nextInt(towns.length)];
            Rank r = ranks[rnd.nextInt(ranks.length)];
            int n = rnd.nextInt(260) - 20;
            Optional<Bank> next;
            long in = 0, out = 0;
            switch (rnd.nextInt(10)) {
                case 0 -> { in = Math.max(0, n); next = Optional.of(b.earn(p, (int) in)); }
                case 1 -> next = b.give(p, q, n);
                case 2 -> next = b.payIn(p, "p", t, i, n);
                case 3 -> { out = n; next = b.payForTown(p, "p", r, t, i, n, MoneyRules.STAR); }
                case 4 -> { in = (long) n * MoneyRules.EMERALD; next = b.change(p, i / 50, 64, n); }
                case 5 -> { in = Math.max(0, n / 2); next = Optional.of(b.earnFund(t, i, "", (int) in, MoneyRules.ROUTE)); }
                case 6 -> {
                    ShipLayout l = ships.get(rnd.nextInt(ships.size()));
                    out = Yards.shipPrice(l);
                    next = b.pay(p, (int) out);
                    // Bought and scrapped straight away: neither money nor an item comes back.
                    scrap &= HangarRules.scrap(ShipRecord.fresh(p, l).withOwed(ShipCost.of(l))).isEmpty();
                }
                case 7 -> { out = Yards.LICENCE; next = b.pay(p, Yards.LICENCE); }
                case 8 -> next = b.payOut(t, r, "p", q, "q", i, n);
                default -> { out = n; next = b.pay(p, n); }
            }
            if (next.isPresent()) {
                earned += in;
                spent += out;
                b = next.get();
            }
            exact &= total(b) == earned - spent;
            for (UUID x : towns) if (b.fund(x).log().size() < TownFund.KEPT) logged &= b.fund(x).log().stream().mapToInt(TownFund.Move::amount).sum() == b.fund(x).balance();
        }
        check("1500 moves in any order make no money", exact && earned > 0 && spent > 0);
        check("a town's list adds up to its fund", logged);
        check("a bought ship scraps for nothing", scrap);
    }

    private static long total(Bank b) {
        return b.purses().values().stream().mapToLong(Purse::balance).sum() + b.funds().values().stream().mapToLong(TownFund::balance).sum();
    }

    /** Every ship of every maker: what is bought can't be taken apart for its items. */
    static void yards() {
        boolean none = true;
        int seen = 0;
        for (String maker : Makers.ids()) for (int seed = 0; seed < 20; seed++) for (ShipLayout l : Yards.offers(seed, "empire" + seed, maker, 0x336699)) {
            ShipRecord r = ShipRecord.fresh(ANN, l).withOwed(ShipCost.of(l));
            none &= HangarRules.scrap(r).isEmpty();
            seen++;
        }
        check("no ship on sale is worth buying to scrap (" + seen + ")", none && seen > 100);
    }

    /** Buying a post's own spice and selling it back at the same counter always loses. */
    static void counters() {
        boolean loses = true;
        for (Spice s : Spice.values()) for (long day = 0; day < 200; day++) for (int glut = 0; glut <= SpiceRules.GLUT_MAX; glut++) for (boolean allied : new boolean[]{false, true})
            loses &= SpiceRules.asks(s, allied) > SpiceRules.pays(s, s.planet, Optional.of(s), 77, day, glut, allied);
        check("nothing is made at one counter", loses);
    }

    /** The money's name is a placeholder: it stands in the lang file once, so choosing another is one change. */
    static void name() throws Exception {
        List<String> uses = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of("src/main/resources/assets/primordia/lang/en_us.json"))) if (line.toLowerCase(java.util.Locale.ROOT).contains("credit")) uses.add(line.strip());
        check("the money's name is written once: " + uses, uses.size() == 1 && uses.get(0).startsWith("\"primordia.ui.money.name\""));
    }

    private static boolean throwsOn(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            return;
        }
        failed++;
        System.out.println("FAIL: " + name);
    }
}
