package dev.primordia.core.money;

import dev.primordia.core.civ.TownRoles;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A town's own money. Any member pays in; only its leader and stewards spend it, and only on what belongs to the
 * town. Every move is written down with who made it, newest last.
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
     */
    public record Move(long day, String who, int amount, String reason) {}

    public TownFund {
        log = List.copyOf(log.size() > KEPT ? log.subList(log.size() - KEPT, log.size()) : log);
    }

    public int balance() {
        return purse.balance();
    }

    public TownFund earn(long day, String who, int n, String reason) {
        return moved(purse.earn(n), day, who, reason);
    }

    /** The fund after a member spent from it, or empty if their rank may not or it holds too little. */
    public Optional<TownFund> spend(TownRoles.Rank acting, long day, String who, int price, String reason) {
        if (!TownRoles.may(acting, TownRoles.Act.FUND)) return Optional.empty();
        return purse.pay(price).map(p -> moved(p, day, who, reason));
    }

    private TownFund moved(Purse next, long day, String who, String reason) {
        if (next.balance() == balance()) return this;
        List<Move> all = new ArrayList<>(log);
        all.add(new Move(day, who, next.balance() - balance(), reason));
        return new TownFund(next, all);
    }
}
