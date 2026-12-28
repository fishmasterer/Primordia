package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.RequestRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.neoforge.civ.TownSavedData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Citizens' requests (living-won-cities-design.md part 3, docs/city-folk.md). Each online day one working citizen of a city asks a
 * town for a few of one thing from their trade; hand it to them in person ({@link CityFolk}) for a lot of the city's speciality, and
 * loyalty in a city the town holds or standing with one it doesn't. A held city's is also shown at the Hall and on the Town Hall
 * ledger. Kept in the standing under "request".
 */
public final class CityRequests {
    private CityRequests() {}

    static final String ROUTE = "request", FILLED = "filled";

    /** Today's request in a city the town holds, if it is still open. */
    public static Optional<Today> today(MinecraftServer server, RivalCity c, Town t) {
        return holds(server, c, t) ? wanted(server, c, t) : Optional.empty();
    }

    private static boolean holds(MinecraftServer server, RivalCity c, Town t) {
        return RivalCityData.get(server).existing(c.id(), t.id()).filter(CityStanding::holds).isPresent();
    }

    /** Whether a city's people ask anything of this town: not where it is hostile to it, or held by another. */
    static boolean deals(MinecraftServer server, RivalCity c, Town t) {
        return holds(server, c, t) || !RivalCities.heldByAnother(server, c.id(), t.id()) && RivalCities.relation(server, c, t) > RivalCityRules.HOSTILE;
    }

    /** The same in any city whose people would ask this town: its own, or one that nobody else holds and that isn't hostile to it. */
    public static Optional<Today> wanted(MinecraftServer server, RivalCity c, Town t) {
        if (!deals(server, c, t)) return Optional.empty();
        long online = TownSavedData.get(server).onlineDays(t.id());
        if (!RequestRules.open(RivalCities.progress(server, c.id(), t.id(), ROUTE, FILLED), online)) return Optional.empty();
        Optional<CitySize> size = RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).filter(z -> z != CitySize.VILLAGE);
        if (size.isEmpty()) return Optional.empty();
        List<Map.Entry<String, String>> jobs = RivalCityWorld.jobs(server, c, size.get());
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
    public static Optional<String> line(MinecraftServer server, RivalCity c, Town t) {
        return today(server, c, t).map(d -> words(d, c) + ". Hand it to them by day.");
    }

    /** A short note for the Town Hall ledger. */
    static Optional<String> note(MinecraftServer server, RivalCity c, Town t) {
        return today(server, c, t).map(d -> d.request().job() + " wants " + d.request().ask().count() + " "
                + RivalCityWorld.itemName(d.request().ask().item()));
    }

    private static boolean is(ItemStack s, Today d) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(d.request().ask().item());
    }

    /** How many of what is asked for the player carries. */
    static int carried(ServerPlayer p, Today d) {
        return ContainerHelper.clearOrCountMatchingItems(p.getInventory(), (ItemStack s) -> is(s, d), 0, true);
    }

    /** What filling it wins, for the button. */
    static Component reward(MinecraftServer server, RivalCity c, Town t) {
        return Notify.text(holds(server, c, t) ? "civ.city_requests.wins_loyalty" : "civ.city_requests.wins_standing", MarketRules.lotSize(c.speciality()), RivalCityWorld.itemName(c.speciality()),
                holds(server, c, t) ? RequestRules.LOYALTY : RequestRules.STANDING);
    }

    /** Hands it over from wherever in the bag it is. Returns whether there was enough. */
    static boolean give(ServerPlayer p, RivalCity c, Town t, Today d) {
        int count = d.request().ask().count();
        if (carried(p, d) < count) return false;
        ContainerHelper.clearOrCountMatchingItems(p.getInventory(), (ItemStack s) -> is(s, d), count, false);
        thank(p, c, t, d);
        return true;
    }

    /** Hands the request over from {@code held}, if it is the right thing in the right number. */
    public static boolean fill(ServerPlayer p, RivalCity c, Town t, Today d, ItemStack held) {
        var ask = d.request().ask();
        Item want = BuiltInRegistries.ITEM.get(ResourceLocation.parse(ask.item()));
        if (held.getItem() != want || held.getCount() < ask.count()) {
            Notify.news(p, Notify.Tone.NEWS, "civ.city_requests.sentence", words(d, c));
            return false;
        }
        held.shrink(ask.count());
        thank(p, c, t, d);
        return true;
    }

    /** It is filled: the city's thanks, and a lot of what it makes. */
    private static void thank(ServerPlayer p, RivalCity c, Town t, Today d) {
        MinecraftServer server = p.server;
        long online = TownSavedData.get(server).onlineDays(t.id());
        RivalCityData data = RivalCityData.get(server);
        data.put(data.standing(c.id(), t.id(), online).withProgress(ROUTE, FILLED, (int) online + 1));
        boolean holds = holds(server, c, t);
        int got = holds ? RivalCities.addLoyalty(server, c.id(), t.id(), RequestRules.LOYALTY, LoyaltySource.REQUEST, false)
                : RivalCities.warm(server, c.id(), t.id(), RequestRules.STANDING, Notify.text("civ.city_requests.why").getString());
        Item spec = BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.speciality()));
        if (spec != Items.AIR) {
            ItemStack gift = new ItemStack(spec, MarketRules.lotSize(c.speciality()));
            if (!p.getInventory().add(gift)) p.drop(gift, false);
        }
        p.level().playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.7f, 1.0f);
        Notify.news(p, Notify.Tone.HINT, "civ.city_requests.thanks", d.request().job(), c.name(), (got > 0 ? (holds ? ": loyalty +" : ": standing +") + got + "," : ","), MarketRules.lotSize(c.speciality()), RivalCityWorld.itemName(c.speciality()));
    }
}
