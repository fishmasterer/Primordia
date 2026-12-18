package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.TownSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.OptionalInt;

/**
 * The market keeper sells its city's speciality for emeralds (living-won-cities-design.md part 1): a few lots a day
 * to each town, at a price set by how the town stands with the city. Kept in the town's standing under "market".
 */
public final class KeeperMarket {
    private KeeperMarket() {}

    static final String ROUTE = "market", DAY = "day", SOLD = "sold";

    /** Lots left for a town today. */
    public static int left(MinecraftServer server, RivalCity c, Town t) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        CityStanding s = RivalCityData.get(server).standing(c.id(), t.id(), online);
        return MarketRules.left(s.progress(ROUTE, DAY), s.progress(ROUTE, SOLD), online);
    }

    /** The keeper's line on what it sells you and for how much. */
    static String offer(MinecraftServer server, RivalCity c, Town t) {
        OptionalInt price = price(server, c, t);
        if (price.isEmpty()) return "It won't sell to " + t.name() + ".";
        int left = left(server, c, t);
        String lot = MarketRules.lotSize(c.speciality()) + " " + RivalCityWorld.itemName(c.speciality());
        return left == 0 ? "Sold out of " + RivalCityWorld.itemName(c.speciality()) + " for you today."
                : "Use me with emeralds to buy " + lot + " for " + price.getAsInt() + " (" + left + " left today).";
    }

    static OptionalInt price(MinecraftServer server, RivalCity c, Town t) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        CityStanding s = RivalCityData.get(server).standing(c.id(), t.id(), online);
        return MarketRules.price(RivalCities.relation(server, c, t), s.held().map(CityStanding.Held::kind));
    }

    /** Buys one lot with the emeralds in hand, if the keeper sells and has a lot left. */
    public static boolean buy(ServerPlayer p, RivalCity c, Town t, ItemStack emeralds) {
        MinecraftServer server = p.server;
        OptionalInt price = price(server, c, t);
        if (price.isEmpty()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.keeper_market.won_t_trade_with", c.name(), t.name());
            return false;
        }
        if (left(server, c, t) == 0) {
            p.displayClientMessage(Component.literal(offer(server, c, t)).withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        if (!emeralds.is(Items.EMERALD) || emeralds.getCount() < price.getAsInt()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.keeper_market.lot_costs_emeralds", price.getAsInt());
            return false;
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.speciality()));
        if (item == Items.AIR) return false;
        emeralds.shrink(price.getAsInt());
        ItemStack goods = new ItemStack(item, MarketRules.lotSize(c.speciality()));
        if (!p.getInventory().add(goods)) p.drop(goods, false);
        long online = TownSavedData.get(server).onlineDays(t.id());
        RivalCityData data = RivalCityData.get(server);
        CityStanding s = data.standing(c.id(), t.id(), online);
        int sold = s.progress(ROUTE, DAY) == online ? s.progress(ROUTE, SOLD) : 0;
        data.put(s.withProgress(ROUTE, DAY, (int) online).withProgress(ROUTE, SOLD, sold + 1));
        p.level().playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.6f, 1.2f);
        Notify.news(p, Notify.Tone.HINT, "civ.keeper_market.bought_for_emeralds_left", MarketRules.lotSize(c.speciality()), RivalCityWorld.itemName(c.speciality()), price.getAsInt(), left(server, c, t));
        return true;
    }

    /**
     * The keeper buys a Keepsake for emeralds (creature loot, step 4). A city your town holds pays by how it joined:
     * Coin cities take anything at a fair rate, Blade cities want Taken fangs, claws and horns, Lantern cities Given
     * feathers and glands. Rarer creatures' pieces are worth more everywhere.
     */
    public static int buyKeepsake(ServerPlayer p, RivalCity c, Town t, ItemStack held) {
        var d = dev.primordia.neoforge.remains.KeepsakeItem.data(held);
        if (d == null) return 0;
        int price = dev.primordia.core.remains.KeepsakeUses.cityPrice(mark(p.server, c, t), d.family(), d.parsedStamp(), d.parsedRank());
        held.shrink(1);
        ItemStack pay = new ItemStack(Items.EMERALD, price);
        if (!p.getInventory().add(pay)) p.drop(pay, false);
        Notify.news(p, Notify.Tone.NEWS, "remains.keeper.bought", c.name(),
                dev.primordia.core.remains.Keepsakes.title(dev.primordia.neoforge.progress.Progression.prettyPart(d.part()), d.speciesName()), price);
        return price;
    }

    /** How this town holds the city: Coin, Lantern or Blade, or NONE if it doesn't (or holds it by charter or joining). */
    public static dev.primordia.core.remains.KeepsakeUses.CityMark mark(MinecraftServer server, RivalCity c, Town t) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        var held = RivalCityData.get(server).standing(c.id(), t.id(), online).held();
        if (held.isEmpty()) return dev.primordia.core.remains.KeepsakeUses.CityMark.NONE;
        return switch (dev.primordia.core.civ.SpireRules.mark(held.get().kind())) {
            case COIN -> dev.primordia.core.remains.KeepsakeUses.CityMark.COIN;
            case LANTERN -> dev.primordia.core.remains.KeepsakeUses.CityMark.LANTERN;
            case BLADE -> dev.primordia.core.remains.KeepsakeUses.CityMark.BLADE;
            case PLAIN -> dev.primordia.core.remains.KeepsakeUses.CityMark.NONE;
        };
    }
}
