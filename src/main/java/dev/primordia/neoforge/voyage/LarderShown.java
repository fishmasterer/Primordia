package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.LarderShelf;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tells each player inside a ship what its Larder holds, for the display on the Larder's door: the names and counts of
 * {@link LarderShelf} and nothing more. Sent to those inside that ship only, once a second at most and only when it has
 * changed from what that player was last shown.
 */
final class LarderShown {
    private LarderShown() {}

    /** What each player was shown last. */
    private static final ServerScoped<Map<UUID, LarderShelf>> shown = ServerScoped.perPlayer(HashMap::new); // memory-only: shown again

    static void register() {
        WorldClock.everyPlayer(20, p -> {
            int plot = p.level().dimension() == Interiors.KEY ? Interiors.plotOf(p) : 0;
            if (plot <= 0) {
                shown.get().remove(p.getUUID());
                return;
            }
            LarderShelf now = shelf(Voyage.Data.get(p.server).rooms(plot).larder());
            if (!now.equals(shown.get().put(p.getUUID(), now))) Net.send(p, new VoyagePayloads.Larder(now));
        });
    }

    static LarderShelf shelf(List<ItemStack> larder) {
        List<String> items = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (ItemStack st : larder) {
            items.add(st.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(st.getItem()).toString());
            counts.add(st.getCount());
        }
        return LarderShelf.of(items, counts);
    }
}
