package dev.primordia.api.event;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

import java.util.Optional;
import java.util.UUID;

/**
 * Money came into or went out of one purse: a player's, or a town's fund. Posted on the server thread once it has
 * happened, so it can't be changed. When one player pays another, or pays into their town's fund, it is posted for each side.
 */
public final class MoneyEvent extends Event {
    private final MinecraftServer server;
    private final UUID player, town;
    private final int amount, balance;
    private final String reason;

    private MoneyEvent(MinecraftServer server, UUID player, UUID town, int amount, String reason, int balance) {
        this.server = server;
        this.player = player;
        this.town = town;
        this.amount = amount;
        this.reason = reason;
        this.balance = balance;
    }

    public static MoneyEvent ofPlayer(MinecraftServer server, UUID player, int amount, String reason, int balance) {
        return new MoneyEvent(server, player, null, amount, reason, balance);
    }

    public static MoneyEvent ofTown(MinecraftServer server, UUID town, int amount, String reason, int balance) {
        return new MoneyEvent(server, null, town, amount, reason, balance);
    }

    public MinecraftServer getServer() { return server; }

    /** Whose purse it was, or empty for a town's fund. */
    public Optional<UUID> getPlayer() { return Optional.ofNullable(player); }

    /** Which town's fund it was, or empty for a player's purse. */
    public Optional<UUID> getTown() { return Optional.ofNullable(town); }

    /** What came in, or below 0 what went out. */
    public int getAmount() { return amount; }

    /** What it was for: "spice_sold", "licence" and so on ({@code core.money.MoneyRules}). */
    public String getReason() { return reason; }

    /** What the purse or fund holds now. */
    public int getBalance() { return balance; }
}
