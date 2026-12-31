package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Envoys' Row at a headquarters: a word with an envoy is a town's first meeting with their empire, and its keeper has a room
 * for an ally's Embassy. That one has no building ({@link Embassies}): the town's own envoy is in it.
 */
public final class EnvoysRow {
    private EnvoysRow() {}

    private static final String EMBASSY = "headquarters_embassy";

    /** A player speaks to an empire's envoy at their door. */
    public static void envoy(ServerPlayer p, String empire, String host) {
        Town town = Voyage.town(p).orElse(null);
        Empire e = Empires.get(empire).orElse(null);
        if (e == null) return;
        if (town == null || EmpireRealms.Data.get(p.server).contact(town.id(), empire).isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.headquarters.envoy_says", e.name(), Empires.get(host).map(Empire::name).orElse("?"));
            return;
        }
        EmpireHails.meet(p, town.id(), empire, e, EmpireDeeds.SPOKE);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.row.met", e.name());
    }

    /** What the Row's keeper says. */
    public static void talk(ServerPlayer p, HqVisits.Here h, Entity keeper) {
        Town town = Voyage.town(p).orElse(null);
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        boolean has = town != null && EmpireRealms.Data.get(p.server).embassies.contains(Empires.key(town.id(), h.empire()));
        if (town != null && !has) {
            String no = refusal(p, town, h.empire()).orElse("");
            acts.add(new CityTalkPayload.Action(EMBASSY, Notify.text("voyage.row.open", Money.text(EmpireRules.EMBASSY_PRICE)).getString(),
                    Notify.text(no.isEmpty() ? "voyage.row.open_hint" : no, Money.text(EmpireRules.EMBASSY_PRICE)).getString(), no.isEmpty()));
        }
        acts.add(new CityTalkPayload.Action(HqMarket.BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component said = Notify.text(has ? "voyage.row.said_have" : "voyage.row.said"), title = keeper.getCustomName() == null ? HqVisits.name(h.kind(), HqPlace.ROW) : keeper.getCustomName();
        if (!Net.send(p, new CityTalkPayload(keeper.getId(), "headquarters:" + h.star(), title, said, List.of(), acts))) p.sendSystemMessage(said);
    }

    private static Optional<String> refusal(ServerPlayer p, Town town, String empire) {
        if (Empires.relation(p.server, town.id(), empire).stance() != Stance.ALLIED) return Optional.of("voyage.row.allies");
        return Money.balance(p) < EmpireRules.EMBASSY_PRICE ? Optional.of("voyage.empire.no_money") : Optional.empty();
    }

    /** The button on that talk was pressed. Whether it was. */
    public static boolean act(ServerPlayer p, Entity e, String action) {
        if (!action.equals(EMBASSY)) return false;
        HqVisits.Here h = HqVisits.here(p).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        if (h == null || town == null || HqVisits.keeps(h, e).filter(HqPlace.ROW::equals).isEmpty() || !HqVisits.open(p, h.empire(), HqPlace.ROW)) return true;
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        String key = Empires.key(town.id(), h.empire());
        if (!d.embassies.contains(key) && refusal(p, town, h.empire()).isEmpty() && Money.pay(p, EmpireRules.EMBASSY_PRICE, MoneyRules.EMBASSY)) {
            d.embassies.add(key);
            d.setDirty();
            Empires.tell(p.server, town.id(), Notify.Tone.NEWS, "voyage.hail.embassy", Empires.get(h.empire()).map(Empire::name).orElse("?"));
        }
        talk(p, h, e);
        return true;
    }

    /** The town whose envoy is in the room for one: of those with an Embassy with this empire, the first whose people's look is known. */
    public static Optional<UUID> guest(MinecraftServer server, String host) {
        String end = "|" + host;
        for (String key : EmpireRealms.Data.get(server).embassies) if (key.endsWith(end)) {
            UUID town = UUID.fromString(key.substring(0, key.length() - end.length()));
            if (body(server, town).isPresent()) return Optional.of(town);
        }
        return Optional.empty();
    }

    public static Optional<Genome> body(MinecraftServer server, UUID town) {
        return Tribes.body(server, town);
    }

    public static Component name(MinecraftServer server, UUID town) {
        return Notify.text("voyage.row.town_envoy", TownSavedData.get(server).get(town).map(Town::name).orElse("?"));
    }

    public static void forTestsPress(ServerPlayer p, Entity keeper) {
        act(p, keeper, EMBASSY);
    }
}
