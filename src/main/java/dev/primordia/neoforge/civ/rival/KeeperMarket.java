package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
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
 * One crate of a city's speciality at a time, from its keeper or a stall on the road to it, at the price its stock makes
 * ({@link CityMarket}). Everything else a city has is on the Market screen ({@link MarketDesk}).
 */
public final class KeeperMarket {
    private KeeperMarket() {}

    /** The keeper's line on what it sells you and for how much. */
    static String offer(MinecraftServer server, RivalCity c, Town t) {
        OptionalInt price = price(server, c, t);
        String good = RivalCityWorld.itemName(c.speciality());
        if (price.isEmpty()) return MarketRules.trades(RivalCities.relation(server, c, t)) ? "It has no " + good + " left to sell." : "It won't sell to " + t.name() + ".";
        return MarketRules.LOT + " " + good + " for " + Money.text(price.getAsInt()).getString() + " (it has " + left(server, c) + " crates).";
    }

    static int left(MinecraftServer server, RivalCity c) {
        return CityMarket.of(server, c, null).good(c.speciality()).whole();
    }

    static OptionalInt price(MinecraftServer server, RivalCity c, Town t) {
        return CityMarket.of(server, c, t.id()).asks(t);
    }

    /** Buys one crate from the player's purse, if the keeper sells and has one. */
    public static boolean buy(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        OptionalInt price = price(server, c, t);
        if (price.isEmpty()) {
            p.displayClientMessage(Component.literal(offer(server, c, t)).withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.speciality()));
        if (item == Items.AIR) return false;
        if (!Money.pay(p, price.getAsInt(), MoneyRules.MARKET)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(price.getAsInt()));
            return false;
        }
        ItemStack goods = new ItemStack(item, MarketRules.LOT);
        if (!p.getInventory().add(goods)) p.drop(goods, false);
        CityMarket.of(server, c, t.id()).moved(c.speciality(), -1);
        Markets.pay(server, c, price.getAsInt());
        Markets.bought(server, c, t.id(), c.speciality(), 1);
        p.level().playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.6f, 1.2f);
        Notify.news(p, Notify.Tone.HINT, "civ.keeper_market.bought_left", MarketRules.LOT, RivalCityWorld.itemName(c.speciality()), Money.text(price.getAsInt()), left(server, c));
        return true;
    }
}
