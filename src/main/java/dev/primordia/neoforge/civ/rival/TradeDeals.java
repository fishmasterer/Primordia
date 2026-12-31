package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityPrice;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TradeContracts;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.money.Bank;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.money.Money;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Trade's contracts (civilization-win-routes.md 2.1 step 4) and buying a city ({@link CityPrice}) on top of
 * {@link TradeRoutes}: a city offers a job with its Trade bar at 25, 50 and 75, and each leaves a reward. With the bar
 * full, the town's leader or a steward may offer to buy the city at its market, once a day.
 */
public final class TradeDeals {
    private TradeDeals() {}

    /** Whether the town has kept the city's second contract, the Partnership: its crew then paves toward the town. */
    public static boolean partnership(MinecraftServer s, UUID city, UUID town) {
        return (get(s, city, town, TradeContracts.DONE) & TradeContracts.bit(2)) != 0;
    }

    static int get(MinecraftServer s, UUID city, UUID town, String k) {
        return TradeRoutes.get(s, city, town, k);
    }

    static void put(MinecraftServer s, UUID city, UUID town, String k, int v) {
        TradeRoutes.put(s, city, town, k, v);
    }

    /** The contract the city has on offer to the town now. */
    public static Optional<TradeContracts.Contract> current(MinecraftServer s, UUID city, UUID town) {
        int tier = get(s, city, town, TradeContracts.TIER);
        if (tier <= 0) return Optional.empty();
        TradeContracts.Kind kind = TradeContracts.Kind.values()[get(s, city, town, TradeContracts.KIND)];
        int code = get(s, city, town, TradeContracts.ITEM);
        String item = switch (kind) {
            case BULK, BIG_BULK -> RivalCityRules.GOODS.get(Math.floorMod(code, RivalCityRules.GOODS.size()));
            case SHORTAGE -> Resource.values()[code].name();
            case GRADE -> "";
        };
        return Optional.of(new TradeContracts.Contract(tier, kind, item, get(s, city, town, TradeContracts.NEED),
                get(s, city, town, TradeContracts.GOT), get(s, city, town, TradeContracts.DUE)));
    }

    static void store(MinecraftServer s, UUID city, UUID town, TradeContracts.Contract c) {
        int code = switch (c.kind()) {
            case BULK, BIG_BULK -> Math.max(0, RivalCityRules.GOODS.indexOf(c.item()));
            case SHORTAGE -> Resource.valueOf(c.item()).ordinal();
            case GRADE -> 0;
        };
        put(s, city, town, TradeContracts.TIER, c.tier());
        put(s, city, town, TradeContracts.KIND, c.kind().ordinal());
        put(s, city, town, TradeContracts.ITEM, code);
        put(s, city, town, TradeContracts.NEED, c.need());
        put(s, city, town, TradeContracts.GOT, c.got());
        put(s, city, town, TradeContracts.DUE, (int) c.due());
    }

    static void clear(MinecraftServer s, UUID city, UUID town) {
        put(s, city, town, TradeContracts.TIER, 0);
    }

    public static boolean done(MinecraftServer s, UUID city, UUID town, int tier) {
        return (get(s, city, town, TradeContracts.DONE) & TradeContracts.bit(tier)) != 0;
    }

    // ---- the day ----------------------------------------------------------------------------------------------

    /** At dawn for one town: contracts expire or are offered, and Partnerships' caravans pay. */
    public static void dayPass(MinecraftServer server, Town town) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(town.id());
        for (UUID cityId : data.atlas(town.id())) {
            if (!TradeRoutes.isOpen(server, cityId, town.id())) continue;
            Optional<RivalCity> c = data.get(cityId);
            if (c.isEmpty()) continue;
            CityStanding s = data.standing(cityId, town.id(), online);
            if (s.holds()) { clear(server, cityId, town.id()); continue; }
            Optional<TradeContracts.Contract> cur = current(server, cityId, town.id());
            if (cur.isPresent() && cur.get().late(online)) {
                clear(server, cityId, town.id());
                put(server, cityId, town.id(), TradeContracts.RETRY, (int) (online + TradeContracts.RETRY_DAYS));
                tell(server, town, Notify.text("civ.trade_deals.ran_out_time_will", c.get().name(), cur.get().kind().displayName.toLowerCase(), TradeContracts.RETRY_DAYS), ChatFormatting.GRAY);
                cur = Optional.empty();
            }
            if (cur.isEmpty()) {
                Optional<Integer> tier = TradeContracts.due(s.bar(Bar.TRADE), get(server, cityId, town.id(), TradeContracts.DONE), false, online,
                        get(server, cityId, town.id(), TradeContracts.RETRY));
                if (tier.isPresent()) {
                    TradeContracts.Contract offer = TradeContracts.offer(tier.get(), c.get().wants(),
                            TradeRoute.Grade.of(get(server, cityId, town.id(), TradeRoute.GRADE)), c.get().trait(), online);
                    store(server, cityId, town.id(), offer);
                    tell(server, town, Notify.text("civ.trade_deals.offers_contract", c.get().name(), TradeContracts.describe(offer, online, RivalCityWorld::itemName)), ChatFormatting.GOLD);
                }
            }
            boolean running = online - get(server, cityId, town.id(), TradeRoute.LAST_DELIVERY) < RivalCityRules.PARTNER_CUT_DAYS
                    && get(server, cityId, town.id(), TradeRoute.DELIVERIES) > 0;
            if (done(server, cityId, town.id(), 2) && running && !Dealings.paused(server, cityId, town.id())) {
                dev.primordia.neoforge.money.Money.earnFund(server, town.id(), dev.primordia.core.civ.CivTuning.money(TradeContracts.CARAVAN_MONEY), dev.primordia.core.money.MoneyRules.TRADE);
            }
        }
    }

    /** A delivery counted: a bulk order takes it if it is the good asked for. */
    static void delivered(MinecraftServer server, UUID cityId, Town town, String item) {
        Optional<TradeContracts.Contract> c = current(server, cityId, town.id());
        if (c.isEmpty() || (c.get().kind() != TradeContracts.Kind.BULK && c.get().kind() != TradeContracts.Kind.BIG_BULK) || !c.get().item().equals(item)) return;
        put(server, cityId, town.id(), TradeContracts.GOT, c.get().got() + TradeRoute.CRATE);
        if (c.get().got() + TradeRoute.CRATE >= c.get().need()) complete(server, cityId, town, c.get());
    }

    /** The route's grade went up: a grade contract may be met. */
    static void graded(MinecraftServer server, UUID cityId, Town town, int grade) {
        current(server, cityId, town.id()).filter(c -> c.kind() == TradeContracts.Kind.GRADE && grade >= c.need())
                .ifPresent(c -> complete(server, cityId, town, c));
    }

    static void complete(MinecraftServer server, UUID cityId, Town town, TradeContracts.Contract c) {
        put(server, cityId, town.id(), TradeContracts.DONE, get(server, cityId, town.id(), TradeContracts.DONE) | TradeContracts.bit(c.tier()));
        clear(server, cityId, town.id());
        RivalCities.warm(server, cityId, town.id(), 5, "a contract kept");
        String name = RivalCityData.get(server).get(cityId).map(RivalCity::name).orElse("The city");
        tell(server, town, Notify.text("civ.trade_deals.contract_kept", name, TradeContracts.reward(c.tier()).text), ChatFormatting.GOLD);
    }

    // ---- at the keeper --------------------------------------------------------------------------------------------

    /** Pays a shortage from the town's stockpile, if that is the contract on offer. */
    static void payShortage(ServerPlayer p, RivalCity c, Town town) {
        var server = p.server;
        Optional<TradeContracts.Contract> cur = current(server, c.id(), town.id()).filter(x -> x.kind() == TradeContracts.Kind.SHORTAGE);
        if (cur.isEmpty()) return;
        TownSavedData towns = TownSavedData.get(server);
        Resource r = Resource.valueOf(cur.get().item());
        var ledger = towns.ledger(town.id());
        if (ledger.amount(r) < cur.get().need()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.trade_deals.stockpile_holds_shortage_needs", ledger.amount(r), r.name().toLowerCase(), cur.get().need());
            return;
        }
        towns.putLedger(town.id(), ledger.spend(Map.of(r, (long) cur.get().need())));
        complete(server, c.id(), town, cur.get());
    }

    // ---- buying the city ------------------------------------------------------------------------------------------

    /** Whether the city's Trade bar is full, so that it can be bought. */
    static boolean forSale(MinecraftServer server, RivalCity c, Town town) {
        CityStanding s = RivalCityData.get(server).standing(c.id(), town.id(), TownSavedData.get(server).onlineDays(town.id()));
        return !s.holds() && s.bar(Bar.TRADE) >= RivalCityRules.JOIN && !RivalCities.closed(server, c.id(), town.id());
    }

    /** What the city wants of the town for itself. Nobody is told. */
    static double price(MinecraftServer server, RivalCity c, UUID town) {
        int cities = Civilizations.of(server, c.id()).map(n -> (int) n.cities().stream().filter(id -> RivalCities.holder(server, id).isEmpty()).count()).orElse(1);
        return CityPrice.price(c.buildings().size(), c.count(dev.primordia.core.civ.TownBuilding.WATCHTOWER), cities, paid(server, c.id(), town)) * GrandActs.priceShare(server, c.id(), town);
    }

    /** What the town's deliveries there have been paid in all. */
    private static int paid(MinecraftServer server, UUID city, UUID town) {
        int paid = get(server, city, town, CityPrice.PAID);
        return paid > 0 ? paid : (int) Math.round(get(server, city, town, TradeRoute.DELIVERIES) * CityPrice.CRATE_PAID * dev.primordia.core.civ.CivTuning.now().moneyScale());
    }

    /** The city's price fell for another reason than a delivery, so it hears again what it refused before. */
    public static void cheaper(MinecraftServer server, UUID city, UUID town) { put(server, city, town, CityPrice.REFUSED, 0); }

    /** A delivery was paid so much: the city's price falls, so what it refused before may do now. Called before the delivery is counted. */
    static void delivered(MinecraftServer server, UUID city, UUID town, int paid) {
        put(server, city, town, CityPrice.PAID, (int) Math.min(Integer.MAX_VALUE, (long) paid(server, city, town) + Math.max(0, paid)));
        put(server, city, town, CityPrice.REFUSED, 0);
    }

    /** Which offer the city refused last, or -1 if a delivery came since. */
    static int refused(MinecraftServer server, UUID city, UUID town) { return get(server, city, town, CityPrice.REFUSED) - 1; }

    /** Why this player can't make the city this offer for their town now, or empty. */
    public static Optional<CityPrice.Refusal> offerRefusal(ServerPlayer p, RivalCity c, Town town, int price) {
        var server = p.server;
        if (FreeCities.is(server, c.id())) return Optional.of(CityPrice.Refusal.FREE_CITY);
        if (RivalCities.closed(server, c.id(), town.id())) return Optional.of(CityPrice.Refusal.HELD);
        if (!forSale(server, c, town)) return Optional.of(CityPrice.Refusal.NOT_FULL);
        if (!Money.spends(p, town.id())) return Optional.of(CityPrice.Refusal.RANK);
        if (Money.payer(p, town.id(), price).isEmpty()) return Optional.of(CityPrice.Refusal.MONEY);
        return Optional.empty();
    }

    /** What a refusal says, on a button and on the action bar. */
    static Component words(CityPrice.Refusal no, RivalCity c, Town town, int price) {
        return switch (no) {
            case NOT_FULL -> Notify.text("civ.trade_deals.not_for_sale", c.name(), RivalCityRules.JOIN);
            case FREE_CITY -> Notify.text("civ.trade_deals.free_city", c.name());
            case HELD -> Notify.text("civ.trade_deals.answers_elsewhere", c.name());
            case RANK -> Notify.text("civ.trade_deals.rank", town.name());
            case MONEY -> Notify.text("civ.trade_deals.no_money", Money.text(price));
        };
    }

    /**
     * The town offers to buy the city: {@code pick} is which of {@link CityPrice#offers}. A sale is paid from the town's
     * fund (or the buyer's own purse) and the city joins as a Partner. A refusal costs no money, but the bar falls back.
     * Returns the city's answer, or empty if the offer couldn't be made.
     */
    public static Optional<CityPrice.Answer> offer(ServerPlayer p, RivalCity c, Town town, int pick) {
        var server = p.server;
        List<Integer> offers = CityPrice.offers();
        if (pick < 0 || pick >= offers.size()) return Optional.empty();
        int price = offers.get(pick);
        Optional<CityPrice.Refusal> no = offerRefusal(p, c, town, price);
        if (no.isPresent()) {
            p.displayClientMessage(words(no.get(), c, town, price).copy().withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }
        double wants = price(server, c, town.id());
        CityPrice.Answer answer = CityPrice.answer(price, wants);
        GrandActs.offered(server, c.id(), town.id());
        List<RivalCity> partners = CityPrice.partners(price, wants) == 0 ? List.of() : partners(server, c);
        if (answer.sold && !buy(p, c, town, price)) return Optional.empty();
        if (!answer.sold) {
            put(server, c.id(), town.id(), CityPrice.REFUSED, pick + 1);
            RivalCities.setBar(server, c.id(), town.id(), Bar.TRADE, dev.primordia.core.civ.rival.MoveTuning.now().after(), "an offer it refused");
        }
        int by = CityPrice.standing(price, wants);
        if (by != 0) RivalCities.warm(server, c.id(), town.id(), by, answer.sold ? "a generous price" : "a poor offer");
        for (RivalCity o : partners) RivalCities.warm(server, o.id(), town.id(), CityPrice.partners(price, wants), "you were generous to a city it trades with");
        if (answer.sold) p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 1, 1);
        return Optional.of(answer);
    }

    /** One city of each nation that this city's nation trades with. */
    private static List<RivalCity> partners(MinecraftServer server, RivalCity c) {
        RivalActs.Data acts = RivalActs.Data.get(server);
        List<UUID> own = Civilizations.of(server, c.id()).map(dev.primordia.core.civ.rival.Civilization::cities).orElse(List.of(c.id()));
        Map<UUID, RivalCity> out = new java.util.LinkedHashMap<>();
        for (RivalCity o : RivalCityData.get(server).all())
            if (!own.contains(o.id()) && RivalActs.free(server, o.id()) && own.stream().anyMatch(id -> acts.trades(id, o.id()))) out.putIfAbsent(Races.nation(server, o.id()), o);
        return List.copyOf(out.values());
    }

    /** Pays for the city and joins it to the town as a Partner. If it can't join after all, the money goes back where it came from. */
    private static boolean buy(ServerPlayer p, RivalCity c, Town town, int price) {
        Optional<Bank.Payer> by = Money.payer(p, town.id(), price);
        if (by.isEmpty() || !Money.payForTown(p, town.id(), price, MoneyRules.CITY)) return false;
        if (RivalCities.join(p.server, c.id(), town.id(), HeldKind.PARTNER, RivalCityRules.JOIN)) return true;
        if (by.get() == Bank.Payer.FUND) Money.earnFund(p.server, town.id(), price, MoneyRules.CITY);
        else Money.earn(p, price, MoneyRules.CITY);
        p.displayClientMessage(words(CityPrice.Refusal.HELD, c, town, price).copy().withStyle(ChatFormatting.RED), true);
        return false;
    }

    /** Which offer would do, for a town that kept the city's third contract, or -1. */
    static int hint(MinecraftServer server, RivalCity c, Town town) { return done(server, c.id(), town.id(), 3) ? CityPrice.enough(price(server, c, town.id())) : -1; }

    /** What the keeper says about contracts, and about buying the city. */
    static Optional<String> status(MinecraftServer server, RivalCity c, Town town) {
        long online = TownSavedData.get(server).onlineDays(town.id());
        List<String> out = new java.util.ArrayList<>();
        current(server, c.id(), town.id()).ifPresent(x -> out.add(TradeContracts.describe(x, online, RivalCityWorld::itemName)));
        if (forSale(server, c, town)) {
            out.add(c.name() + " can be bought. Your leader or a steward may make an offer.");
            int would = hint(server, c, town);
            if (would >= 0) out.add("Between us, " + Money.number(CityPrice.offers().get(would)) + " would do it.");
        }
        return out.isEmpty() ? Optional.empty() : Optional.of(String.join(" ", out));
    }

    /** A trading post's crews bring back a little of the city's speciality on a day they delivered. */
    static void tradingPost(MinecraftServer server, RivalCity c, Town town, List<Container> stores) {
        if (!done(server, c.id(), town.id(), 1) || TradeRoutes.doneToday(server, c.id(), town.id()) == 0) return;
        ResourceLocation rl = ResourceLocation.tryParse(c.speciality());
        if (rl == null) return;
        ItemStack left = new ItemStack(BuiltInRegistries.ITEM.get(rl), TradeContracts.POST_ITEMS);
        for (Container ct : stores) {
            for (int i = 0; i < ct.getContainerSize() && !left.isEmpty(); i++) {
                ItemStack s = ct.getItem(i);
                if (s.isEmpty()) { ct.setItem(i, left.copy()); left.setCount(0); }
                else if (ItemStack.isSameItemSameComponents(s, left) && s.getCount() < s.getMaxStackSize()) {
                    int k = Math.min(left.getCount(), s.getMaxStackSize() - s.getCount());
                    s.grow(k);
                    left.shrink(k);
                }
            }
            ct.setChanged();
        }
    }

    static void tell(MinecraftServer server, Town town, Component text, ChatFormatting style) {
        for (UUID m : RivalCities.members(server, town)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) dev.primordia.neoforge.util.Notify.news(p, text.copy().withStyle(style)); // kept on the News page
        }
    }
}
