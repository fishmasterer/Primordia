package dev.primordia.neoforge.civ.field;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.LootRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.AfterBattlePayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a won fight brings (docs/loot.md): captives, the money and food of the fallen, and the screen that tells its leader of it and
 * of what it cost. All of it is theirs as the fight ends; the screen comes once they stand in the world again.
 */
public final class AfterBattle {
    private AfterBattle() {}

    /** What each leader has yet to be shown. */
    private static final ServerScoped<Map<UUID, AfterBattlePayload>> TOLD = ServerScoped.perPlayer(HashMap::new); // memory-only: what it brought is theirs already

    /**
     * A fight is won, and what its squads learnt is written down.
     *
     * @param down   the foes who lie knocked out
     * @param fallen all foes who fell, those too
     */
    static void won(MinecraftServer server, FieldForce won, Collection<Captured.Down> down, Collection<Captured.Down> fallen) {
        if (!(won.ledger() instanceof FieldLedger.Own own)) return;
        Captives got = Captured.won(server, won, down);
        Party p = Armies.get(server, own.party().id()).orElse(null);
        if (p == null) return;
        // An army made up for a try has nothing, and between players there is only what was theirs: captives.
        Map<Integer, Integer> tiers = new HashMap<>();
        for (Captured.Down d : fallen) if (d.force().ledger() != null && !(d.force().ledger() instanceof FieldLedger.Own)) tiers.merge(d.unit().troop().tier(), d.n(), Integer::sum);
        int fell = fallen.stream().mapToInt(Captured.Down::n).sum(), money = CivTuning.money(LootRules.money(tiers)), food = LootRules.food(tiers.values().stream().mapToInt(i -> i).sum());
        if (money > 0) Money.earnFund(server, p.town(), money, MoneyRules.LOOT);
        if (food > 0) Armies.feed(server, p.id(), food);
        if (won.ledger() == null || tiers.isEmpty() && got.isEmpty()) return;
        ServerPlayer leader = server.getPlayerList().getPlayer(p.leader().id());
        if (money > 0 && leader != null) Notify.event(leader, "town", "civ.loot.found", Money.text(money), food);
        TOLD.get().put(p.leader().id(), report(server, own.party(), p, got, fell, money, food));
    }

    private static AfterBattlePayload report(MinecraftServer server, Party before, Party now, Captives got, int fell, int money, int food) {
        long day = Garrisons.day(server, now.town());
        List<AfterBattlePayload.Line> lines = new ArrayList<>();
        Map<UUID, Genome> bodies = new LinkedHashMap<>();
        for (Squad was : before.roster().stacks()) {
            Optional<Squad> is = now.roster().stack(was.id());
            int left = is.map(Squad::size).orElse(0), hurt = is.map(s -> s.size() - s.fit(day)).orElse(0) - (was.size() - was.fit(day));
            lines.add(new AfterBattlePayload.Line(was, Math.max(0, was.size() - left), Math.max(0, hurt), Math.max(0, is.map(SquadRules::raises).orElse(0) - SquadRules.raises(was)), Math.max(0, is.map(Squad::xp).orElse(0) - was.xp())));
            Garrisons.look(server, was).ifPresent(b -> bodies.put(was.species(), b));
        }
        for (Squad s : got.all().stacks()) Garrisons.look(server, s).ifPresent(b -> bodies.putIfAbsent(s.species(), b));
        var town = TownSavedData.get(server).get(now.town());
        return new AfterBattlePayload(town.map(t -> t.name()).orElse(""), lines, got, fell, money, food,
                RosterRules.morale(Armies.morale(server, now.withSpirit(RosterRules.spirit(now.spirit(), true)))), town.map(t -> Garrisons.colour(server, t)).orElse(0x3F6FD8), List.copyOf(bodies.values()));
    }

    /** Shows everyone what they have yet to see, once they are off the field and on their feet. */
    static void tick(MinecraftServer server) {
        TOLD.get().entrySet().removeIf(e -> {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !p.isAlive() || p.isChangingDimension() || p.level() instanceof FieldLevel || Fields.phase(p).isPresent() || Meetings.fightsHere(p.getUUID())) return false;
            Net.send(p, e.getValue());
            return true;
        });
    }

    /** Tests: what somebody has yet to be shown. */
    public static Optional<AfterBattlePayload> forTestsTold(UUID player) {
        return Optional.ofNullable(TOLD.get().get(player));
    }

    public static void forTestsWon(MinecraftServer server, FieldForce won, Collection<Captured.Down> down) {
        won(server, won, down, down);
    }
}
