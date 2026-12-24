package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.RivalSpoils;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;
import java.util.UUID;

/**
 * Hands over what a won rival gives ({@link RivalSpoils}): a paid Hut Stake and a beaded Hide piece, to the tribe's chief.
 * What is owed is saved ({@link RivalSavedData#oweSpoils}) until the chief is online to take it.
 */
public final class Spoils {
    private Spoils() {}

    /** The hut this rival would hand over to its tribe now, if the tribe has room for one. */
    public static Optional<HutKind> hut(MinecraftServer server, RivalTribe r) {
        var huts = TribeSavedData.get(server).get(r.tribe()).map(t -> TribeWorkData.get(server).of(t).huts()).orElse(java.util.List.of());
        return RivalSpoils.hut(r.diet(), r.seed(), k -> huts.stream().filter(h -> h.kind() == k).count() < k.limit());
    }

    /** The rival card's line on it, before the win: "Axe Rack, Fang Bead". */
    static String preview(MinecraftServer server, RivalTribe r) {
        if (r.won()) return "";
        String bead = Outfits.beadItem(RivalSpoils.bead(r.diet())).getDescription().getString();
        return hut(server, r).map(k -> k.title() + ", " + bead).orElse(bead);
    }

    /** Gives every chief who is online what their won rivals still owe them. */
    public static void check(MinecraftServer server) {
        RivalSavedData data = RivalSavedData.get(server);
        for (UUID id : data.spoilsOwed()) {
            Optional<RivalTribe> r = data.get(id);
            Optional<Tribe> t = r.flatMap(x -> TribeSavedData.get(server).get(x.tribe()));
            if (t.isEmpty()) {
                data.spoilsGiven(id);
                continue;
            }
            ServerPlayer chief = server.getPlayerList().getPlayer(t.get().chief());
            if (chief != null && chief.isAlive()) give(chief, t.get(), r.get());
        }
    }

    private static void give(ServerPlayer chief, Tribe t, RivalTribe r) {
        RivalSavedData.get(chief.server).spoilsGiven(r.id());
        Optional<HutKind> hut = hut(chief.server, r);
        if (hut.isPresent()) {
            ItemStack stake = new ItemStack(TribeHuts.HUT_STAKE.get());
            stake.set(TribeHuts.STAKE.get(), new TribeHuts.Stake(hut.get().id(), t.id(), 0, 0, true));
            chief.getInventory().placeItemBackInInventory(stake);
            Notify.news(chief, Notify.Tone.NEWS, "tribe.spoils.hut", r.name(), hut.get().title());
        } else {
            Tribes.storeFood(chief.server, t.id(), RivalSpoils.FOOD_INSTEAD);
            Notify.news(chief, Notify.Tone.NEWS, "tribe.spoils.food", RivalSpoils.FOOD_INSTEAD);
        }
        ItemStack worn = new ItemStack(Outfits.pieces().get(RivalSpoils.piece(r.index())).get());
        worn.set(Outfits.BEAD.get(), new Outfits.Bead(RivalSpoils.bead(r.diet()), RivalSpoils.grade(r.size())));
        var name = worn.getHoverName();
        chief.getInventory().placeItemBackInInventory(worn);
        Notify.news(chief, Notify.Tone.NEWS, "tribe.spoils.outfit", name);
    }
}
