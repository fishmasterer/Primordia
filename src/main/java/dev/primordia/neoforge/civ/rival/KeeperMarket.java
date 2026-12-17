package dev.primordia.neoforge.civ.rival;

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
import net.minecraft.sounds.SoundEvents;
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
            p.sendSystemMessage(Component.literal(c.name() + " won't trade with " + t.name() + ".").withStyle(ChatFormatting.RED));
            return false;
        }
        if (left(server, c, t) == 0) {
            p.sendSystemMessage(Component.literal(offer(server, c, t)).withStyle(ChatFormatting.GRAY));
            return false;
        }
        if (!emeralds.is(Items.EMERALD) || emeralds.getCount() < price.getAsInt()) {
            p.sendSystemMessage(Component.literal("A lot costs " + price.getAsInt() + " emeralds.").withStyle(ChatFormatting.GRAY));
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
        p.level().playSound(null, p.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.6f, 1.2f);
        p.sendSystemMessage(Component.literal("Bought " + MarketRules.lotSize(c.speciality()) + " " + RivalCityWorld.itemName(c.speciality())
                + " for " + price.getAsInt() + " emeralds (" + left(server, c, t) + " left today).").withStyle(ChatFormatting.YELLOW));
        return true;
    }
}
