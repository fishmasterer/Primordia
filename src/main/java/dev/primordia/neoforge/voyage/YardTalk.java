package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The keeper of a headquarters' Yard: rebuilds the ship a guest came in, there and then, and sells what its empire's maker makes. */
public final class YardTalk {
    private YardTalk() {}

    static final String FIT = "yard_fit!", SHOP = "yard_shop!", BYE = "yard_bye!";

    public static void talk(ServerPlayer p, HqVisits.Here h, Entity keeper) {
        if (h.taken()) {
            WonYard.talk(p, h, keeper);
            return;
        }
        List<CityTalkPayload.Action> acts = new ArrayList<>(List.of(fit(p), new CityTalkPayload.Action(SHOP, Notify.text("voyage.yard.shop").getString(), Notify.text("voyage.yard.shop_hint").getString(), true),
                new CityTalkPayload.Action(BYE, Notify.text("voyage.commission.bye").getString(), "", true)));
        Component title = keeper.getCustomName() == null ? HqVisits.name(h.kind(), HqPlace.YARD) : keeper.getCustomName(), said = Notify.text("voyage.yard.said");
        if (!Net.send(p, new CityTalkPayload(keeper.getId(), "headquarters:" + h.star(), title, said, List.of(), acts))) p.sendSystemMessage(said);
    }

    /** The button that opens the Shipyard, or says why it can't. */
    static CityTalkPayload.Action fit(ServerPlayer p) {
        Optional<String> no = refused(p);
        return new CityTalkPayload.Action(FIT, Notify.text("voyage.yard.fit").getString(), Notify.text(no.orElse("voyage.yard.fit_hint")).getString(), no.isEmpty());
    }

    /** Why the player's own ship can't be rebuilt here just now, as a message. */
    private static Optional<String> refused(ServerPlayer p) {
        ShipEntity ship = Voyage.Data.get(p.server).ship(p.getUUID()).flatMap(r -> Voyage.findBody(p.server, r)).orElse(null);
        return ship == null || !HqVisits.lies(p, ship) ? Optional.of("voyage.yard.no_ship") : Optional.empty();
    }

    /** A button on that talk was pressed: checked again here. Whether it was one of these. */
    public static boolean act(ServerPlayer p, Entity keeper, String action) {
        if (!action.equals(FIT) && !action.equals(SHOP) && !action.equals(BYE)) return false;
        HqVisits.Here h = HqVisits.here(p).orElse(null);
        BlockPos post = HqVisits.yard(p).orElse(null);
        if (h == null || post == null || HqVisits.keeps(h, keeper).filter(HqPlace.YARD::equals).isEmpty()) return true;
        if (action.equals(SHOP) && !h.taken()) Empires.open(p, Galaxies.STAR + h.star());
        if (!action.equals(FIT)) return true;
        Optional<String> no = refused(p);
        if (no.isPresent()) Notify.bar(p, Notify.Tone.NOTE, no.get());
        else Voyage.openEditor(p, post, p.getUUID(), "", true);
        return true;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Builds the player's ship to this layout at the Yard they stand in. */
    public static boolean forTestsBuild(ServerPlayer p, dev.primordia.core.voyage.ship.ShipLayout to) {
        return Voyage.build(p, HqVisits.yard(p).orElseThrow(), p.getUUID(), to.encode(), false);
    }
}
