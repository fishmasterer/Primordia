package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.Party;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownSheets;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What a town's fund pays in wages at the next dawn, and the warning the day before when it can't. The warning comes once for
 * each shortfall: not again until a dawn has paid everyone and the next one is covered too.
 */
public final class Payroll {
    private static final ServerScoped<Set<UUID>> TOLD = ServerScoped.of(HashSet::new); // memory-only: told again after a restart

    private Payroll() {}

    public static void register() {
        WorldClock.every(200, server -> TownSavedData.get(server).all().forEach(t -> watch(server, t)));
    }

    /** Everyone the town pays at the next dawn: its garrison, its parties, the garrisons of the cities it holds and hired heroes. */
    public static int tomorrow(MinecraftServer server, Town t) {
        int n = HeldCities.due(Garrisons.of(server, t.id()).roster().stacks()) + HeldCities.payroll(server, t) + Heroes.payroll(server, t);
        for (Party p : Armies.all(server)) if (p.town().equals(t.id())) n += HeldCities.due(p.roster().stacks());
        return n;
    }

    /** What a town's army is worth in wages, whether or not it pays any: what a ruler it serves goes by. */
    public static int worth(MinecraftServer server, Town t) {
        int n = HeldCities.wages(Garrisons.of(server, t.id()).roster().stacks()) + Heroes.payroll(server, t);
        for (Party p : Armies.all(server)) if (p.town().equals(t.id())) n += HeldCities.wages(p.roster().stacks());
        return n;
    }

    /** Whether the fund, with what comes in before the wages are paid, won't be enough for them at the next dawn. */
    public static boolean isShort(MinecraftServer server, Town t) {
        int wages = tomorrow(server, t), fund = Money.fund(server, t.id());
        return fund < wages && fund + TownSheets.beforeWages(server, t) < wages;
    }

    /** Tells a town's members who are here that tomorrow's wages aren't covered. Troops who went without today have had their own message. */
    public static void watch(MinecraftServer server, Town t) {
        List<UUID> members = RivalCities.members(server, t);
        if (TOLD.get().contains(t.id()) || members.stream().allMatch(id -> server.getPlayerList().getPlayer(id) == null)) return;
        if (Garrisons.unpaid(server, t.id()) > 0 || !isShort(server, t)) return;
        TOLD.get().add(t.id());
        Notify.eventAll(server, members, "town", "civ.garrison.short", t.name());
    }

    /** After a dawn's wages: the shortfall is over when all were paid and tomorrow is covered. */
    static void dawn(MinecraftServer server, Town t, boolean paid) {
        if (!paid) TOLD.get().add(t.id());
        else if (!isShort(server, t)) TOLD.get().remove(t.id());
    }

    static void forget(UUID town) {
        TOLD.get().remove(town);
    }

    /** Whether a town was told of the shortfall it is in. For tests. */
    public static boolean told(UUID town) {
        return TOLD.get().contains(town);
    }
}
