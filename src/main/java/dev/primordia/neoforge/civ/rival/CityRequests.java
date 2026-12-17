package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.RequestRules;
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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Citizens' requests in the cities a town holds (living-won-cities-design.md part 3). Each online day one working
 * citizen asks for a few of one thing from their trade; hand it to them in person for loyalty and a lot of the city's
 * speciality. Shown at the Hall, on the Town Hall ledger, and by the citizen. Kept in the standing under "request".
 */
public final class CityRequests {
    private CityRequests() {}

    static final String ROUTE = "request", FILLED = "filled";

    /** Today's request in a city the town holds, if it is still open. */
    public static Optional<Today> today(MinecraftServer server, RivalCity c, Town t) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        CityStanding s = RivalCityData.get(server).standing(c.id(), t.id(), online);
        if (!s.holds() || !RequestRules.open(s.progress(ROUTE, FILLED), online)) return Optional.empty();
        Optional<CitySize> size = RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).filter(z -> z != CitySize.VILLAGE);
        if (size.isEmpty()) return Optional.empty();
        List<Map.Entry<String, String>> jobs = RivalCityWorld.jobs(c, size.get());
        return RequestRules.today(c.id().getLeastSignificantBits(), online, jobs.stream().map(Map.Entry::getValue).toList())
                .map(r -> new Today(jobs.get(r.worker()).getKey(), r));
    }

    /** Today's open request: the ward its citizen works in, and what they ask. */
    public record Today(String ward, RequestRules.Request request) {}

    static String words(Today d, RivalCity c) {
        var a = d.request().ask();
        return d.request().job() + " of " + c.name() + " asks for " + a.count() + " " + RivalCityWorld.itemName(a.item());
    }

    /** The line the Hall gives, if a request is open. */
    static Optional<String> line(MinecraftServer server, RivalCity c, Town t) {
        return today(server, c, t).map(d -> words(d, c) + ". Hand it to them by day.");
    }

    /** A short note for the Town Hall ledger. */
    static Optional<String> note(MinecraftServer server, RivalCity c, Town t) {
        return today(server, c, t).map(d -> d.request().job() + " wants " + d.request().ask().count() + " "
                + RivalCityWorld.itemName(d.request().ask().item()));
    }

    /** A working citizen used: fill today's request if it is theirs and you carry it; otherwise they say their trade. */
    static void workerUsed(ServerPlayer p, UUID city, String ward, ItemStack held) {
        Optional<RivalCity> found = RivalCityData.get(p.server).get(city);
        if (found.isEmpty()) return;
        RivalCity c = found.get();
        RivalCities.meet(p);
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        Optional<Today> d = town.flatMap(t -> today(p.server, c, t)).filter(x -> x.ward().equals(ward));
        if (d.isEmpty()) {
            p.sendSystemMessage(Component.literal("Busy at work in " + c.name() + ".").withStyle(ChatFormatting.GRAY));
            return;
        }
        fill(p, c, town.get(), d.get(), held);
    }

    /** Hands the request over from {@code held}, if it is the right thing in the right number. */
    public static boolean fill(ServerPlayer p, RivalCity c, Town t, Today d, ItemStack held) {
        var ask = d.request().ask();
        Item want = BuiltInRegistries.ITEM.get(ResourceLocation.parse(ask.item()));
        if (held.getItem() != want || held.getCount() < ask.count()) {
            p.sendSystemMessage(Component.literal(words(d, c) + ".").withStyle(ChatFormatting.GOLD));
            return false;
        }
        MinecraftServer server = p.server;
        held.shrink(ask.count());
        long online = TownSavedData.get(server).onlineDays(t.id());
        RivalCityData data = RivalCityData.get(server);
        data.put(data.standing(c.id(), t.id(), online).withProgress(ROUTE, FILLED, (int) online + 1));
        int got = RivalCities.addLoyalty(server, c.id(), t.id(), RequestRules.LOYALTY, LoyaltySource.REQUEST, false);
        Item spec = BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.speciality()));
        if (spec != Items.AIR) {
            ItemStack gift = new ItemStack(spec, MarketRules.lotSize(c.speciality()));
            if (!p.getInventory().add(gift)) p.drop(gift, false);
        }
        p.level().playSound(null, p.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.7f, 1.0f);
        p.sendSystemMessage(Component.literal(d.request().job() + " of " + c.name() + " thanks you" + (got > 0 ? ": loyalty +" + got + "," : ",") + " and "
                + MarketRules.lotSize(c.speciality()) + " " + RivalCityWorld.itemName(c.speciality()) + ".").withStyle(ChatFormatting.YELLOW));
        return true;
    }
}
