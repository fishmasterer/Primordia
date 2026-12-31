package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.headquarters.ExchangeRules;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.OwnRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.headquarters.CapitalBlocks;
import dev.primordia.neoforge.voyage.headquarters.HeadquartersData;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Selling spice at a headquarters: its Exchange, and the Floor of a Trader's ({@link ExchangeRules}). It is sold out of the ship's hold, as at a post. */
public final class HqMarket {
    private HqMarket() {}

    private static final String SELL = "headquarters_sell:", FLOOR = "headquarters_floor", GOODS = "headquarters_goods", BLOCKS = "headquarters_blocks:", BUY = "headquarters_buy:";
    static final String BYE = "headquarters_bye" + CityTalkPayload.CLOSES;
    /** In blocks: the ship may stand this far off, at its berth or on its pad. */
    private static final double NEAR = 260;
    private static final int MOST = 64;

    /** An Exchange's name where posts have theirs, in what each remembers of its sales. */
    private static String place(String empire) {
        return "exchange|" + empire;
    }

    /** Whether what a sale was made at is an Exchange, and no post. */
    static boolean exchange(String place) {
        return place.startsWith("exchange|");
    }

    /** The hold a player trades from: of the ship they are in, or of their own near by. Null without one. */
    @javax.annotation.Nullable
    public static ShipEntity hold(ServerPlayer p) {
        return Cargo.shipOf(p).or(() -> Voyage.Data.get(p.server).ship(p.getUUID()).flatMap(r -> Voyage.findBody(p.server, r)).filter(s -> s.level() == p.level() && s.distanceTo(p) <= NEAR)).orElse(null);
    }

    private static int lots(ShipEntity hold, Spice s) {
        return hold == null ? 0 : Math.min(MOST, Cargo.count(hold, Empires.item(s)) / SpiceRules.LOT);
    }

    /** What the best post an empire has pays for a spice today. */
    private static int best(MinecraftServer server, UUID town, String empire, Spice s) {
        int best = 0;
        for (var e : EmpireRealms.land(server).entrySet()) if (e.getValue().equals(empire)) best = Math.max(best, Empires.pays(server, town, Galaxies.STAR + e.getKey(), s));
        for (var e : Empires.owners(server).entrySet()) if (e.getValue().equals(empire)) best = Math.max(best, Empires.pays(server, town, e.getKey(), s));
        return best;
    }

    /** Whether this keeper buys: the Exchange's, and a Trader's Floor's. */
    public static boolean buys(HqVisits.Here h, HqPlace place) {
        return place == HqPlace.EXCHANGE || place == HqPlace.OWN && h.kind() == HqKind.TRADER;
    }

    /** What a keeper who buys says, with today's prices. */
    public static void talk(ServerPlayer p, HqVisits.Here h, HqPlace place, Entity keeper) {
        Town town = Voyage.town(p).orElse(null);
        if (town == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_town");
            return;
        }
        ShipEntity hold = hold(p);
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        if (hold == null) notes.add(Notify.text("voyage.exchange.no_ship"));
        Component said;
        if (place == HqPlace.EXCHANGE) {
            said = Notify.text("voyage.exchange.said");
            for (Spice s : Spice.values()) {
                int n = lots(hold, s), glut = Empires.glut(p.server, place(h.empire()), s);
                String name = Component.translatable(Empires.item(s).getDescriptionId()).getString();
                acts.add(new CityTalkPayload.Action(SELL + s.id, Notify.text("voyage.exchange.sell", name, Money.text(ExchangeRules.pays(s.base, glut))).getString(),
                        (n == 0 ? Notify.text("voyage.exchange.none", SpiceRules.LOT) : Notify.text("voyage.exchange.sell_hint", n * SpiceRules.LOT, Money.text(ExchangeRules.pays(s.base, glut, n)))).getString(), n > 0));
            }
            if (dev.primordia.neoforge.voyage.people.CityVisits.keeps(keeper).isPresent()) acts.add(new CityTalkPayload.Action(GOODS, Notify.text("voyage.exchange.goods").getString(), Notify.text("voyage.exchange.goods_hint").getString(), true));
            if (!CapitalBlocks.goods(h.kind()).isEmpty()) acts.add(new CityTalkPayload.Action(BLOCKS + 0, Notify.text("voyage.exchange.blocks").getString(), Notify.text("voyage.exchange.blocks_hint").getString(), true));
        } else {
            long rest = rest(p.server, town.id(), h.empire());
            said = Notify.text(rest > 0 ? "voyage.exchange.floor_shut" : "voyage.exchange.floor_said", rest);
            int all = 0;
            for (Spice s : Spice.values()) {
                int n = lots(hold, s);
                if (n == 0) continue;
                int worth = ExchangeRules.floor(s, best(p.server, town.id(), h.empire(), s)), pays = ExchangeRules.pays(worth, Empires.glut(p.server, place(h.empire()), s), n);
                all += pays;
                notes.add(Notify.text("voyage.exchange.floor_row", n * SpiceRules.LOT, Component.translatable(Empires.item(s).getDescriptionId()), Money.text(pays)));
            }
            acts.add(new CityTalkPayload.Action(FLOOR, Notify.text("voyage.exchange.floor_sell", Money.text(all)).getString(),
                    Notify.text(all == 0 ? "voyage.exchange.none" : "voyage.exchange.floor_hint", all == 0 ? SpiceRules.LOT : OwnRules.REST).getString(), all > 0 && rest == 0));
        }
        acts.add(new CityTalkPayload.Action(BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component title = keeper.getCustomName() == null ? HqVisits.name(h.kind(), place) : keeper.getCustomName();
        if (!Net.send(p, new CityTalkPayload(keeper.getId(), "headquarters:" + h.star(), title, said, notes, acts))) p.sendSystemMessage(said);
    }

    /** What the city is built of, for sale, a few kinds at a time. */
    private static void blocks(ServerPlayer p, HqVisits.Here h, Entity keeper, int page) {
        List<Item> all = CapitalBlocks.goods(h.kind());
        int pages = Math.ceilDiv(all.size(), ExchangeRules.BLOCKS_SHOWN), on = Math.floorMod(page, Math.max(1, pages));
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        for (int i = on * ExchangeRules.BLOCKS_SHOWN; i < Math.min(all.size(), (on + 1) * ExchangeRules.BLOCKS_SHOWN); i++)
            acts.add(new CityTalkPayload.Action(BUY + i, Component.translatable(all.get(i).getDescriptionId()).getString(), Notify.text("voyage.exchange.blocks_buy", ExchangeRules.BLOCKS, Money.text(ExchangeRules.BLOCKS_PRICE)).getString(),
                    Money.balance(p) >= ExchangeRules.BLOCKS_PRICE));
        if (pages > 1) acts.add(new CityTalkPayload.Action(BLOCKS + (on + 1) % pages, Notify.text("voyage.exchange.blocks_more").getString(), Notify.text("voyage.exchange.blocks_page", on + 1, pages).getString(), true));
        acts.add(new CityTalkPayload.Action(BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component title = keeper.getCustomName() == null ? HqVisits.name(h.kind(), HqPlace.EXCHANGE) : keeper.getCustomName(), said = Notify.text("voyage.exchange.blocks_said");
        if (!Net.send(p, new CityTalkPayload(keeper.getId(), "headquarters:" + h.star(), title, said, List.of(), acts))) p.sendSystemMessage(said);
    }

    private static void blocks(ServerPlayer p, HqVisits.Here h, Entity keeper, String action) {
        boolean buys = action.startsWith(BUY);
        int n = EmpireHails.index(action.substring((buys ? BUY : BLOCKS).length()));
        List<Item> all = CapitalBlocks.goods(h.kind());
        if (n < 0 || n >= all.size()) return;
        if (buys && Money.pay(p, ExchangeRules.BLOCKS_PRICE, MoneyRules.TRADE)) {
            ItemStack bought = new ItemStack(all.get(n), ExchangeRules.BLOCKS);
            if (!p.getInventory().add(bought)) p.drop(bought, false);
        }
        blocks(p, h, keeper, buys ? n / ExchangeRules.BLOCKS_SHOWN : n);
    }

    private static long rest(MinecraftServer server, UUID town, String empire) {
        return OwnRules.rest(HqKind.TRADER, HeadquartersData.get(server).used(town, empire), WorldClock.day(server));
    }

    /** A button on a keeper's talk was pressed: checked again here. Whether it was one. */
    public static boolean act(ServerPlayer p, Entity e, String action) {
        if (!action.startsWith(SELL) && !action.equals(FLOOR) && !action.equals(GOODS) && !action.equals(BYE) && !action.startsWith(BLOCKS) && !action.startsWith(BUY)) return false;
        if (action.equals(BYE)) return true;
        if (action.equals(GOODS)) {
            if (HqVisits.here(p).filter(h -> HqVisits.open(p, h.empire(), HqPlace.EXCHANGE)).isPresent()) dev.primordia.neoforge.voyage.people.CityVisits.goods(p, e);
            return true;
        }
        HqVisits.Here h = HqVisits.here(p).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        HqPlace place = action.equals(FLOOR) ? HqPlace.OWN : HqPlace.EXCHANGE;
        if (h == null || town == null || !buys(h, place) || HqVisits.keeps(h, e).filter(place::equals).isEmpty() || !HqVisits.open(p, h.empire(), place)) return true;
        if (action.startsWith(BLOCKS) || action.startsWith(BUY)) {
            blocks(p, h, e, action);
            return true;
        }
        ShipEntity hold = hold(p);
        if (hold == null) return true;
        if (place == HqPlace.EXCHANGE) Spice.byId(action.substring(SELL.length())).ifPresent(s -> sell(p, town.id(), h.empire(), hold, s, s.base));
        else if (rest(p.server, town.id(), h.empire()) == 0) {
            boolean any = false;
            for (Spice s : Spice.values()) any |= sell(p, town.id(), h.empire(), hold, s, ExchangeRules.floor(s, best(p.server, town.id(), h.empire(), s)));
            if (any) HeadquartersData.get(p.server).use(town.id(), h.empire(), WorldClock.day(p.server));
        }
        talk(p, h, place, e);
        return true;
    }

    private static boolean sell(ServerPlayer p, UUID town, String empire, ShipEntity hold, Spice s, int worth) {
        int n = lots(hold, s);
        Empire e = Empires.get(empire).orElse(null);
        if (n == 0 || e == null) return false;
        String at = place(empire);
        int glut = Empires.glut(p.server, at, s);
        Empires.Data.get(p.server).glut.put(Empires.key(at, s.id), new long[]{SpiceRules.glutAfterSale(glut, n), WorldClock.day(p.server)});
        Homes.sold(p, town, empire, s.id, n);
        Empires.sold(p, town, empire, e, at, hold, s, n, ExchangeRules.pays(worth, glut, n));
        return true;
    }

    /** Whether a yard keeps something for its headquarters: what is class C, where there is one and the player isn't in it. */
    static boolean elsewhere(ServerPlayer p, UUID town, String empire, dev.primordia.core.voyage.ship.ShipClass c) {
        return c == dev.primordia.core.voyage.ship.ShipClass.C && Commissions.inPerson(p.server, town, empire) && HqVisits.here(p).filter(h -> h.empire().equals(empire)).isEmpty();
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsBuy(ServerPlayer p, Entity keeper, int block) {
        act(p, keeper, BUY + block);
    }

    public static void forTestsSell(ServerPlayer p, Entity keeper, Spice s) {
        act(p, keeper, SELL + s.id);
    }
}
