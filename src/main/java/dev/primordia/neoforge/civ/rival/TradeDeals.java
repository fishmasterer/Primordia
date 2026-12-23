package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TradeContracts;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.TownSavedData;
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
 * Trade's contracts and buyout (civilization-win-routes.md 2.1 steps 4 and 5) on top of {@link TradeRoutes}: a city
 * offers a job at loyalty 25, 50 and 75; each leaves a reward; with relation +50 and loyalty 75 the town can buy the
 * city at its market, or keep delivering to 100 and it joins for free.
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
                Optional<Integer> tier = TradeContracts.due(s.loyalty(), get(server, cityId, town.id(), TradeContracts.DONE), false, online,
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
            if (done(server, cityId, town.id(), 2) && running) {
                var towns = TownSavedData.get(server);
                towns.putLedger(town.id(), towns.ledger(town.id()).receive(Resource.WEALTH, TradeContracts.CARAVAN_WEALTH));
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
        long online = TownSavedData.get(server).onlineDays(town.id());
        put(server, cityId, town.id(), TradeContracts.DONE, get(server, cityId, town.id(), TradeContracts.DONE) | TradeContracts.bit(c.tier()));
        if (!c.late(online)) put(server, cityId, town.id(), TradeContracts.ON_TIME, get(server, cityId, town.id(), TradeContracts.ON_TIME) + 1);
        clear(server, cityId, town.id());
        RivalCities.addRelation(server, cityId, town.id(), 5, "a contract kept");
        String name = RivalCityData.get(server).get(cityId).map(RivalCity::name).orElse("The city");
        tell(server, town, Notify.text("civ.trade_deals.contract_kept", name, TradeContracts.reward(c.tier()).text, (c.tier() == 3 ? " Talk to its market keeper to sign the buyout." : "")), ChatFormatting.GOLD);
    }

    // ---- at the keeper --------------------------------------------------------------------------------------------

    /** Sneak-use on an open route: pay a shortage, or sign the buyout. */
    static void sign(ServerPlayer p, RivalCity c, Town town) {
        var server = p.server;
        Optional<TradeContracts.Contract> cur = current(server, c.id(), town.id());
        TownSavedData towns = TownSavedData.get(server);
        if (cur.isPresent() && cur.get().kind() == TradeContracts.Kind.SHORTAGE) {
            Resource r = Resource.valueOf(cur.get().item());
            var ledger = towns.ledger(town.id());
            if (ledger.amount(r) < cur.get().need()) {
                Notify.bar(p, Notify.Tone.DANGER, "civ.trade_deals.stockpile_holds_shortage_needs", ledger.amount(r), r.name().toLowerCase(), cur.get().need());
                return;
            }
            towns.putLedger(town.id(), ledger.spend(Map.of(r, (long) cur.get().need())));
            complete(server, c.id(), town, cur.get());
            return;
        }
        buyout(p, c, town);
    }

    /** Buys the city at its market: it joins the town as a Partner. Returns whether it did. */
    public static boolean buyout(ServerPlayer p, RivalCity c, Town town) {
        var server = p.server;
        TownSavedData towns = TownSavedData.get(server);
        long online = towns.onlineDays(town.id());
        int loyalty = RivalCityData.get(server).standing(c.id(), town.id(), online).loyalty();
        long price = TradeContracts.price(c.level(), get(server, c.id(), town.id(), TradeContracts.ON_TIME));
        var ledger = towns.ledger(town.id());
        int relation = RivalCities.relation(server, c, town);
        Optional<TradeContracts.Refusal> no = TradeContracts.buyoutRefusal(done(server, c.id(), town.id(), 3), relation, loyalty,
                ledger.amount(Resource.WEALTH), price, RivalCities.heldByAnotherNotAtWar(server, c.id(), town.id()));
        if (no.isPresent()) {
            p.displayClientMessage(Component.literal(switch (no.get()) { // a refusal: the action bar
                case NOT_OFFERED -> c.name() + " isn't for sale yet: keep its three contracts first, or deliver until it joins at 100.";
                case HELD -> "Another town holds " + c.name() + ". It won't join you unless you are at war with them.";
                case RELATION -> "The buyout needs relation +" + TradeContracts.BUYOUT_RELATION + "; it is " + relation + ".";
                case LOYALTY -> "The buyout needs loyalty " + TradeContracts.BUYOUT_LOYALTY + "; it is " + loyalty + ".";
                case WEALTH -> "The buyout costs " + price + " wealth; your stockpile holds " + ledger.amount(Resource.WEALTH) + ".";
            }).withStyle(ChatFormatting.RED), true);
            return false;
        }
        towns.putLedger(town.id(), ledger.spend(Map.of(Resource.WEALTH, price)));
        boolean joined = RivalCities.join(server, c.id(), town.id(), HeldKind.PARTNER, Math.max(loyalty, TradeContracts.BUYOUT_LOYALTY));
        if (!joined) {
            towns.putLedger(town.id(), towns.ledger(town.id()).receive(Resource.WEALTH, price));
            return false;
        }
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 1, 1);
        return true;
    }

    /** What the keeper says about contracts and the buyout. */
    static Optional<String> status(MinecraftServer server, RivalCity c, Town town) {
        long online = TownSavedData.get(server).onlineDays(town.id());
        Optional<TradeContracts.Contract> cur = current(server, c.id(), town.id());
        if (cur.isPresent()) return Optional.of(TradeContracts.describe(cur.get(), online, RivalCityWorld::itemName));
        if (done(server, c.id(), town.id(), 3))
            return Optional.of("The buyout: " + TradeContracts.price(c.level(), get(server, c.id(), town.id(), TradeContracts.ON_TIME))
                    + " wealth, with relation +" + TradeContracts.BUYOUT_RELATION + " and loyalty " + TradeContracts.BUYOUT_LOYALTY + ". Sign it with me.");
        return Optional.empty();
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
