package dev.primordia.core.money;

import dev.primordia.core.civ.TownRoles;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A town's own money. Any member pays in; only its leader and stewards spend it on what belongs to the
 * town, and its leader may pay some out to a member. Every move is written down with who made it, newest last.
 */
public record TownFund(Purse purse, List<Move> log) {
    /** Moves kept. */
    public static final int KEPT = 100;
    public static final TownFund EMPTY = new TownFund(Purse.EMPTY, List.of());

    /**
     * One move.
     *
     * @param day    the world's day
     * @param who    the player's name, or "" when nobody made it (a route's sale at dawn)
     * @param amount what came in, or below 0 what went out
     * @param reason one of {@link MoneyRules}' ids
     * @param to     the member it was paid out to, or ""
     */
    public record Move(long day, String who, int amount, String reason, String to) {
        public Move(long day, String who, int amount, String reason) {
            this(day, who, amount, reason, "");
        }
    }

    public TownFund {
        log = List.copyOf(log.size() > KEPT ? log.subList(log.size() - KEPT, log.size()) : log);
    }

    public int balance() {
        return purse.balance();
    }

    public TownFund earn(long day, String who, int n, String reason) {
        return moved(purse.earn(n), day, who, reason, "");
    }

    /** The fund after a member spent from it, or empty if their rank may not or it holds too little. */
    public Optional<TownFund> spend(TownRoles.Rank acting, long day, String who, int price, String reason) {
        if (!TownRoles.may(acting, TownRoles.Act.FUND)) return Optional.empty();
        return purse.pay(price).map(p -> moved(p, day, who, reason, ""));
    }

    /** The fund after the town itself paid for something at the dawn of a day or by a rule, or empty if it holds too little. */
    public Optional<TownFund> charge(long day, String who, int price, String reason) {
        return purse.pay(price).map(p -> moved(p, day, who, reason, ""));
    }

    /** The fund after its leader paid some out to a member, or empty if their rank may not or it holds too little. */
    public Optional<TownFund> payOut(TownRoles.Rank acting, long day, String who, String to, int n) {
        if (n <= 0 || !TownRoles.may(acting, TownRoles.Act.LEAD)) return Optional.empty();
        return purse.pay(n).map(p -> moved(p, day, who, MoneyRules.PAID_OUT, to));
    }

    private TownFund moved(Purse next, long day, String who, String reason, String to) {
        if (next.balance() == balance()) return this;
        List<Move> all = new ArrayList<>(log);
        int by = next.balance() - balance();
        Move last = all.isEmpty() ? null : all.getLast();
        // What the town earns or spends by itself is one line a day, so a Town Chest filling up doesn't push everything else off the list.
        if (last != null && who.isEmpty() && to.isEmpty() && last.day() == day && last.who().isEmpty() && last.to().isEmpty() && last.reason().equals(reason)
                && last.amount() > 0 == by > 0) all.set(all.size() - 1, new Move(day, who, last.amount() + by, reason, to));
        else all.add(new Move(day, who, by, reason, to));
        return new TownFund(next, all);
    }
}
