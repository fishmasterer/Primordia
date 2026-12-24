package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.money.Money;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.Map;
import java.util.UUID;

/**
 * What a town owns: goods in its stockpile ({@link TownSavedData#ledger}) and money in its fund ({@link Money}). As in
 * Spore a town has one money. The {@link Resource#WEALTH} that rival cities, posts and wellsprings still count in is
 * treasure, and becomes money the moment it reaches a town.
 */
public final class TownStores {
    private TownStores() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    public static void register(net.neoforged.bus.api.IEventBus game) {
        game.addListener((ServerStartedEvent e) -> fold(e.getServer()));
    }

    /** Goods come to a town: treasure as money into its fund for {@code reason}, anything else into its stockpile. */
    public static void add(MinecraftServer server, UUID town, Resource r, long n, String reason) {
        if (n <= 0) return;
        if (r == Resource.WEALTH) {
            Money.earnFund(server, town, RivalCityRules.worth(n), reason);
            return;
        }
        TownSavedData data = TownSavedData.get(server);
        data.putLedger(town, data.ledger(town).receive(r, n));
    }

    /** Materials and money come back to a town, for something it sold or called off. */
    public static void refund(MinecraftServer server, UUID town, long materials, int money) {
        add(server, town, Resource.MATERIALS, materials, MoneyRules.SOLD);
        Money.earnFund(server, town, money, MoneyRules.SOLD);
    }

    /** Whether a member can buy something for this many materials from the town's stockpile and this much money. */
    public static boolean affords(ServerPlayer p, UUID town, int materials, int money) {
        return TownSavedData.get(p.server).ledger(town).amount(Resource.MATERIALS) >= materials && Money.reach(p, town) >= money;
    }

    /** A member buys something for the town: materials from its stockpile, money from its fund or else their purse. Nothing is taken if either is short. */
    public static boolean spend(ServerPlayer p, UUID town, int materials, int money, String reason) {
        if (!affords(p, town, materials, money) || money > 0 && !Money.payForTown(p, town, money, reason)) return false;
        TownSavedData data = TownSavedData.get(p.server);
        data.putLedger(town, data.ledger(town).spend(Map.of(Resource.MATERIALS, (long) materials)));
        return true;
    }

    /** The wealth a town saved before there was one money becomes money in its fund, once. */
    public static void fold(MinecraftServer server) {
        TownSavedData data = TownSavedData.get(server);
        for (var t : data.all()) {
            var ledger = data.ledger(t.id());
            long wealth = ledger.amount(Resource.WEALTH);
            if (wealth <= 0) continue;
            data.putLedger(t.id(), ledger.receive(Resource.WEALTH, -wealth));
            Money.earnFund(server, t.id(), RivalCityRules.worth(wealth), MoneyRules.TREASURY);
            LOG.info("{} wealth of {} is money in its fund now", wealth, t.name());
        }
    }
}
