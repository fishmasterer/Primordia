package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.GovernorRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.TownSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * The governor of each won city (research 13.1): it holds the city's loyalty and works to the focus its holder sets
 * at the city's Hall (sneak-use to change it). Kept in the city's standing under "gov".
 */
public final class Governors {
    private Governors() {}

    static final String ROUTE = "gov", FOCUS = "focus";

    public static boolean governed(CityStanding s, long online) {
        return s.held().map(h -> GovernorRules.governed(h.kind(), online - h.since())).orElse(false);
    }

    public static GovernorRules.Focus focus(CityStanding s) {
        return GovernorRules.Focus.of(s.progress(ROUTE, FOCUS));
    }

    public static void setFocus(MinecraftServer server, UUID city, UUID town, GovernorRules.Focus f) {
        RivalCities.putProgress(server, city, town, ROUTE, FOCUS, f.saved());
    }

    /** Whether a Defend governor holds the city for its holder today. */
    public static boolean defends(MinecraftServer server, UUID city, Town holder) {
        long online = TownSavedData.get(server).onlineDays(holder.id());
        return RivalCityData.get(server).existing(city, holder.id())
                .map(s -> s.holds() && GovernorRules.defends(focus(s), governed(s, online))).orElse(false);
    }

    /** One line on a held city's governor. */
    public static String line(CityStanding s, long online) {
        if (!s.holds()) return "";
        if (!governed(s, online)) {
            long left = s.held().get().since() + dev.primordia.core.civ.rival.RivalCityRules.UNREST_DAYS - online;
            return "No governor while it is in unrest (" + left + " more day" + (left == 1 ? "" : "s") + "): post 2 guards to hold it";
        }
        GovernorRules.Focus f = focus(s);
        return "Governor: " + f.displayName + " (" + f.does + "), +" + GovernorRules.keep(true) + " loyalty a day";
    }

    /** At a held city's Hall: the governor's line, and a sneak-use changes the focus. */
    static void hallUsed(ServerPlayer p, RivalCity c, Town t, CityStanding s, long online) {
        if (p.isShiftKeyDown() && governed(s, online)) {
            GovernorRules.Focus f = focus(s).next();
            setFocus(p.server, c.id(), t.id(), f);
            s = RivalCityData.get(p.server).existing(c.id(), t.id()).orElse(s);
        }
        p.sendSystemMessage(Component.literal(line(s, online) + (governed(s, online) ? ". Sneak-use the Hall to change its focus." : "."))
                .withStyle(ChatFormatting.AQUA));
    }

    public static void forTestsHallUsed(ServerPlayer p, RivalCity c, Town t, long online) {
        RivalCityData.get(p.server).existing(c.id(), t.id()).ifPresent(s -> hallUsed(p, c, t, s, online));
    }
}
