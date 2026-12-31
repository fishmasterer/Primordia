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
import dev.primordia.neoforge.voyage.headquarters.HqTownsfolk;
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
    private static final String TALK = "envoy_talk!", GIFT = "envoy_gift:", NEWS = "envoy_news", BYE = "envoy_bye!";

    /** A player speaks to an empire's envoy at their door: the first time their town meets that empire, and after that what a hail is for, and gifts. */
    public static void envoy(ServerPlayer p, HqVisits.Here h, Entity m, String empire) {
        Town town = Voyage.town(p).orElse(null);
        Empire e = Empires.get(empire).orElse(null);
        if (e == null) return;
        if (town == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.headquarters.envoy_says", e.name(), Empires.get(h.empire()).map(Empire::name).orElse("?"));
            return;
        }
        if (EmpireRealms.Data.get(p.server).contact(town.id(), empire).isEmpty()) {
            EmpireHails.meet(p, town.id(), empire, e, EmpireDeeds.SPOKE);
            Notify.bar(p, Notify.Tone.NEWS, "voyage.row.met", e.name());
        }
        var r = Empires.relation(p.server, town.id(), empire);
        send(p, h, m, town, empire, e, Notify.text("voyage.envoy.says." + (r.stance() == Stance.WAR ? "war" : r.stance() == Stance.ALLIED ? "ally" : r.meter() < 0 ? "cold" : r.meter() < dev.primordia.core.voyage.headquarters.HqRules.OWN ? "plain" : "warm"), e.name()));
    }

    private static void send(ServerPlayer p, HqVisits.Here h, Entity m, Town town, String empire, Empire e, Component said) {
        var r = Empires.relation(p.server, town.id(), empire);
        List<Component> notes = List.of(Notify.text("voyage.folk.standing", r.meter(), Notify.text("voyage.folk.stance." + r.stance().name().toLowerCase(java.util.Locale.ROOT))));
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        acts.add(new CityTalkPayload.Action(TALK, Notify.text("voyage.envoy.talk").getString(), Notify.text("voyage.envoy.talk_hint").getString(), true));
        if (EmpireRules.takesGifts(e, r.stance())) for (int i = 0; i < 2; i++) {
            int sum = EmpireDeals.giftPrice(p.server, empire, e, i), left = EmpireDeals.giftsLeft(p.server, town.id(), empire, e)[i];
            boolean can = Money.balance(p) >= sum && left > 0;
            acts.add(new CityTalkPayload.Action(GIFT + i, Notify.text(i == 0 ? "voyage.envoy.gift_small" : "voyage.envoy.gift_fair", Money.text(sum)).getString(),
                    (left <= 0 ? Notify.text("voyage.envoy.gift_enough") : can ? Notify.text("voyage.envoy.gift_hint") : Notify.text("voyage.empire.no_money", Money.text(sum))).getString(), can));
        }
        acts.add(new CityTalkPayload.Action(NEWS, Notify.text("voyage.envoy.news").getString(), Notify.text("voyage.envoy.news_hint", e.name()).getString(), true));
        acts.add(new CityTalkPayload.Action(BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component title = m.getCustomName() == null ? Notify.text("voyage.empire.envoy_name", e.name()) : m.getCustomName();
        if (!Net.send(p, new CityTalkPayload(m.getId(), "headquarters:" + h.star(), title, said, notes, acts))) p.sendSystemMessage(said);
    }

    /** A button on an envoy's talk was pressed: checked again here. */
    private static boolean envoyAct(ServerPlayer p, Entity m, String action) {
        if (!action.equals(TALK) && !action.equals(NEWS) && !action.equals(BYE) && !action.startsWith(GIFT)) return false;
        HqVisits.Here h = HqVisits.here(p).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        String empire = h == null ? null : HqVisits.speaksFor(h, m).orElse(null);
        Empire e = empire == null ? null : Empires.get(empire).orElse(null);
        if (e == null || town == null || action.equals(BYE) || !HqVisits.open(p, h.empire(), HqPlace.ROW)) return true;
        if (action.equals(TALK)) Net.send(p, new VoyagePayloads.Envoy(Empires.screen(p, Talks.CALL + empire))); // what is said there needs no ship by their star
        else if (action.equals(NEWS)) send(p, h, m, town, empire, e, HqTownsfolk.wants(p, empire));
        else {
            EmpireDeals.gift(p, town.id(), empire, e, action.endsWith("0") ? 0 : 1);
            envoy(p, h, m, empire);
        }
        return true;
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
        if (envoyAct(p, e, action)) return true;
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

    /** Gives an envoy the smallest gift. */
    public static void forTestsGift(ServerPlayer p, Entity envoy) {
        act(p, envoy, GIFT + 0);
    }

    public static void forTestsPress(ServerPlayer p, Entity keeper) {
        act(p, keeper, EMBASSY);
    }
}
