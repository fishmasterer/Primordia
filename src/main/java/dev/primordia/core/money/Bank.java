package dev.primordia.core.money;

import dev.primordia.core.civ.TownRoles;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * All the money in a world: each player's purse, each town's fund and the emeralds changed today. It never changes in
 * place: every move gives the bank after it, or nothing if it isn't allowed, so no move can half happen.
 *
 * @param changed the day each player last changed emeralds, and how many they changed that day
 * @param told    players who have been told that Voyage's prices are no longer in emeralds, or never needed to be
 */
public record Bank(Map<UUID, Purse> purses, Map<UUID, TownFund> funds, Map<UUID, Changed> changed, Set<UUID> told) {
    public static final Bank EMPTY = new Bank(Map.of(), Map.of(), Map.of(), Set.of());

    public record Changed(long day, int emeralds) {}

    /** Who pays for something a town buys. */
    public enum Payer { FUND, PURSE }

    public Purse purse(UUID player) {
        return purses.getOrDefault(player, Purse.EMPTY);
    }

    public TownFund fund(UUID town) {
        return funds.getOrDefault(town, TownFund.EMPTY);
    }

    public Bank earn(UUID player, int n) {
        return with(player, purse(player).earn(n));
    }

    public Optional<Bank> pay(UUID player, int price) {
        return purse(player).pay(price).map(p -> with(player, p));
    }

    /** One player pays another. Refused if it isn't all there or wouldn't all fit. */
    public Optional<Bank> give(UUID from, UUID to, int n) {
        if (n <= 0 || from.equals(to) || purse(to).room() < n) return Optional.empty();
        return pay(from, n).map(b -> b.earn(to, n));
    }

    /** A member pays into their town's fund. */
    public Optional<Bank> payIn(UUID player, String name, UUID town, long day, int n) {
        if (n <= 0 || fund(town).purse().room() < n) return Optional.empty();
        return pay(player, n).map(b -> b.earnFund(town, day, name, n, MoneyRules.FUND));
    }

    /** A town's leader pays from its fund into a member's purse, their own included. Refused if it wouldn't all fit. */
    public Optional<Bank> payOut(UUID town, TownRoles.Rank acting, String who, UUID member, String to, long day, int n) {
        if (purse(member).room() < n) return Optional.empty();
        return fund(town).payOut(acting, day, who, to, n).map(f -> withFund(town, f).earn(member, n));
    }

    public Bank earnFund(UUID town, long day, String who, int n, String reason) {
        return withFund(town, fund(town).earn(day, who, n, reason));
    }

    /** The bank after a town paid for something by itself, such as its vehicles' upkeep. */
    public Optional<Bank> charge(UUID town, long day, String who, int price, String reason) {
        return fund(town).charge(day, who, price, reason).map(f -> withFund(town, f));
    }

    /**
     * Who pays for something that belongs to the town: its fund if this member may spend it and it holds the whole
     * price, else the member. Empty if neither can. A price is never split.
     */
    public Optional<Payer> payer(UUID player, TownRoles.Rank acting, UUID town, int price) {
        if (TownRoles.may(acting, TownRoles.Act.FUND) && fund(town).purse().canPay(price)) return Optional.of(Payer.FUND);
        return purse(player).canPay(price) ? Optional.of(Payer.PURSE) : Optional.empty();
    }

    /** The highest price a member could meet for their town. */
    public int reach(UUID player, TownRoles.Rank acting, UUID town) {
        return Math.max(purse(player).balance(), TownRoles.may(acting, TownRoles.Act.FUND) ? fund(town).balance() : 0);
    }

    /** The bank after a member bought something for the town, paid by {@link #payer}. */
    public Optional<Bank> payForTown(UUID player, String name, TownRoles.Rank acting, UUID town, long day, int price, String reason) {
        return payer(player, acting, town, price).flatMap(by -> by == Payer.PURSE ? pay(player, price)
                : fund(town).spend(acting, day, name, price, reason).map(f -> withFund(town, f)));
    }

    /** Emeralds a player may still change today, by the server's limit and what fits. */
    public int changeable(UUID player, long today, int limit) {
        Changed c = changed.getOrDefault(player, new Changed(today, 0));
        return Math.min(purse(player).room() / MoneyRules.EMERALD, MoneyRules.left(limit, c.day(), c.emeralds(), today));
    }

    /** A player changes emeralds, for {@link MoneyRules#EMERALD} each. Refused past the day's limit. */
    public Optional<Bank> change(UUID player, long today, int limit, int n) {
        if (n <= 0 || n > changeable(player, today, limit)) return Optional.empty();
        Changed c = changed.get(player);
        int before = c != null && c.day() == today ? c.emeralds() : 0;
        return Optional.of(new Bank(purses, funds, put(changed, player, new Changed(today, before + n)), told).earn(player, n * MoneyRules.EMERALD));
    }

    public Bank tell(UUID player) {
        if (told.contains(player)) return this;
        Set<UUID> next = new LinkedHashSet<>(told);
        next.add(player);
        return new Bank(purses, funds, changed, Collections.unmodifiableSet(next));
    }

    /** The bank without a player's money, and without a town's. For starting over. */
    public Bank without(UUID player, UUID town) {
        return new Bank(drop(purses, player), drop(funds, town), drop(changed, player), told);
    }

    private Bank with(UUID player, Purse p) {
        return p.equals(purse(player)) ? this : new Bank(put(purses, player, p), funds, changed, told);
    }

    private Bank withFund(UUID town, TownFund f) {
        return f.equals(fund(town)) ? this : new Bank(purses, put(funds, town, f), changed, told);
    }

    private static <V> Map<UUID, V> put(Map<UUID, V> m, UUID k, V v) {
        Map<UUID, V> out = new LinkedHashMap<>(m);
        out.put(k, v);
        return Collections.unmodifiableMap(out);
    }

    private static <V> Map<UUID, V> drop(Map<UUID, V> m, UUID k) {
        Map<UUID, V> out = new LinkedHashMap<>(m);
        out.remove(k);
        return Collections.unmodifiableMap(out);
    }
}
