package dev.primordia.neoforge.civ.field;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.LootRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/** What a won fight brings (docs/loot.md): captives, and the money and food of the fallen, all of it theirs as the fight ends. */
public final class AfterBattle {
    private AfterBattle() {}

    /**
     * A fight is won, and what its squads learnt is written down.
     *
     * @param down   the foes who lie knocked out
     * @param fallen all foes who fell, those too
     */
    static void won(MinecraftServer server, FieldForce won, Collection<Captured.Down> down, Collection<Captured.Down> fallen) {
        if (!(won.ledger() instanceof FieldLedger.Own own)) return;
        Captured.won(server, won, down);
        Party p = Armies.get(server, own.party().id()).orElse(null);
        if (p == null) return;
        // An army made up for a try has nothing, and between players there is only what was theirs: captives.
        Map<Integer, Integer> tiers = new HashMap<>();
        for (Captured.Down d : fallen) if (d.force().ledger() != null && !(d.force().ledger() instanceof FieldLedger.Own)) tiers.merge(d.unit().troop().tier(), d.n(), Integer::sum);
        int money = CivTuning.money(LootRules.money(tiers)), food = LootRules.food(tiers.values().stream().mapToInt(i -> i).sum());
        if (money > 0) Money.earnFund(server, p.town(), money, MoneyRules.LOOT);
        if (food > 0) Armies.feed(server, p.id(), food);
        ServerPlayer leader = server.getPlayerList().getPlayer(p.leader().id());
        if (money > 0 && leader != null) Notify.event(leader, "town", "civ.loot.found", Money.text(money), food);
    }

    public static void forTestsWon(MinecraftServer server, FieldForce won, Collection<Captured.Down> down) {
        won(server, won, down, down);
    }
}
