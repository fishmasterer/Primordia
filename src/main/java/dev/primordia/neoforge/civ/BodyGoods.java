package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.Town;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.people.BodyGood;
import dev.primordia.core.tribe.JobBodies;
import dev.primordia.core.tribe.JobBodies.Plan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.tribe.JobBodyData;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a town's workers grow on their own bodies ({@link BodyGood}, docs/city-prices.md, "What your workers grow"): each dawn it goes into the chests
 * and barrels at the town's Market, or else by its Hall, and what there is no room for waits. From there crews and players carry it to market.
 */
public final class BodyGoods {
    private BodyGoods() {}

    /** How far from the Hall a chest may stand, for a town with no Market. */
    private static final int NEAR_HALL = 10;

    /** The body a town's workers have: the one its chief shaped for them, or else the chief's own. */
    public static Optional<Genome> worker(MinecraftServer server, UUID town) {
        return TribeSavedData.get(server).get(town).flatMap(t -> Optional.ofNullable(t.copy().body()))
                .map(chief -> JobBodyData.of(server, town).body(Optional.of(Plan.WORKER), chief));
    }

    /** Those of the town's own line who work in that body. */
    static int workers(Tribe t) {
        return (int) t.members().stream().filter(m -> m.kin() && Plan.of(m.role()).filter(Plan.WORKER::equals).isPresent()).count();
    }

    /** A town's dawn. Returns the items put away. */
    public static int dawn(MinecraftServer server, Town town) {
        Markets.Data data = Markets.Data.get(server);
        Map<String, Integer> waits = new java.util.TreeMap<>(data.grown(town.id()));
        Optional<BodyGood> good = worker(server, town.id()).flatMap(BodyGood::of);
        int today = good.map(g -> g.day(TribeSavedData.get(server).get(town.id()).map(BodyGoods::workers).orElse(0))).orElse(0);
        if (today > 0) waits.merge(good.get().item(), today, Integer::sum);
        if (waits.isEmpty()) return 0;
        List<Container> stores = stores(server, town);
        int put = 0;
        for (Map.Entry<String, Integer> e : waits.entrySet()) {
            int n = e.getValue();
            while (n > 0 && !stores.isEmpty() && TownTrade.put(stores, e.getKey(), Math.min(n, 16))) {
                put += Math.min(n, 16);
                n -= Math.min(n, 16);
            }
            e.setValue(Math.min(n, BodyGood.WAITS));
        }
        boolean waited = !data.grown(town.id()).isEmpty();
        waits.values().removeIf(n -> n <= 0);
        data.putGrown(town.id(), waits);
        if (today > 0 && put > 0) Notify.eventAll(server, RivalCities.members(server, town), "town", "civ.body_goods.grew", today, RivalCityWorld.itemName(good.get().item()));
        else if (!waited && !waits.isEmpty()) Notify.eventAll(server, RivalCities.members(server, town), "town", "civ.body_goods.waits", RivalCityWorld.itemName(waits.keySet().iterator().next()));
        return put;
    }

    /** Where it goes. Never into a Town Chest: that would turn it into something else. */
    private static List<Container> stores(MinecraftServer server, Town town) {
        List<Container> at = TradeRoutes.marketStores(server, town);
        if (at.isEmpty()) at = RivalCities.level(server, town.hall().dim())
                .map(l -> Building.containers(l, new BlockPos(town.hall().x(), town.hall().y(), town.hall().z()), NEAR_HALL)).orElse(List.of());
        return at.stream().filter(c -> !(c instanceof TownChestBlockEntity)).toList();
    }
}
