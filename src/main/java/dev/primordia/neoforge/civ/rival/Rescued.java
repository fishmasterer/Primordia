package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CrowdTalk;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.Thanks;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.faction.Side;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Thanks for help on the road ({@link Thanks}, docs/thanks.md). Who was in danger is asked before the fight
 * ({@link dev.primordia.neoforge.civ.war.Roamers#threatens}); here is what becomes of it once the player has won.
 */
public final class Rescued {
    private Rescued() {}

    /** Those a town saved thank it, each in their way. A city at war with it, or that somebody else holds, doesn't. */
    public static void thank(MinecraftServer server, Town t, String by, List<Thanks.Saved> saved) {
        for (Thanks.Saved s : saved) RivalCityData.get(server).get(s.city()).filter(c -> CityRequests.deals(server, c, t)).ifPresent(c -> thank(server, t, by, c, s));
    }

    private static void thank(MinecraftServer server, Town t, String by, RivalCity c, Thanks.Saved s) {
        TownNames.did(server, t.id(), TownName.Deed.RESCUED);
        Thanks.Kind k = s.kind();
        long day = WorldClock.day(server);
        int had = Thanks.had(o -> RivalCities.progress(server, c.id(), t.id(), Thanks.ROUTE, o.id()), day);
        boolean held = CityRequests.holds(server, c, t), again = RivalCities.progress(server, c.id(), t.id(), Thanks.ROUTE, k.id()) == Thanks.kept(day);
        int warmer = held ? Thanks.more(Thanks.loyalty(k.city), Thanks.loyalty(had)) : Thanks.more(k.city, had);
        if (warmer == 0) {
            // thanked today already
        } else if (held) RivalCities.addLoyalty(server, c.id(), t.id(), warmer, LoyaltySource.REQUEST, false);
        else warmer = RivalCities.warm(server, c.id(), t.id(), warmer, Notify.text("civ.thanks.why." + k.id()).getString());
        boolean person = k.who != null && !again;
        if (person) CityVoices.lean(server, c.id(), t.id(), k.who, k.person);
        RivalTribe tribe = k.tribe > 0 ? RivalSavedData.get(server).get(s.place()).orElse(null) : null;
        int tribeHad = tribe == null ? 0 : Thanks.tribeHad(RivalCities.progress(server, c.id(), t.id(), Thanks.TRIBES, tribe.id().toString()), day);
        int closer = tribe == null ? 0 : Thanks.more(k.tribe, tribeHad);
        if (closer > 0) {
            Relations.change(server, Side.tribe(t.id()), Side.tribe(tribe.id()), closer);
            RivalCities.putProgress(server, c.id(), t.id(), Thanks.TRIBES, tribe.id().toString(), Thanks.tribeKept(day, k.tribe));
        }
        RivalCities.putProgress(server, c.id(), t.id(), Thanks.ROUTE, k.id(), Thanks.kept(day));
        RealmBench.note("thanked for a " + k.id(), warmer);
        List<UUID> members = RivalCities.members(server, t);
        Notify.newsAll(server, members, Notify.Tone.NEWS, "civ.thanks." + k.id(), by, tribe == null ? c.name() : tribe.name(), c.name());
        Component who = k.who != null ? CityVoices.title(server, c, k.who) : Component.literal(tribe == null ? c.name() : tribe.name());
        Notify.newsAll(server, members, Notify.Tone.NOTE, "civ.thanks." + (warmer > 0 ? held ? "loyal" : "likes" : person || closer > 0 ? "also" : "again"), who, c.name(), warmer);
    }

    /** What people in the street of a city say to somebody of a town that saved one of theirs. */
    static List<CrowdTalk.Line> lines(MinecraftServer server, RivalCity c, Town t) {
        List<CrowdTalk.Line> out = new ArrayList<>();
        for (Thanks.Kind k : Thanks.Kind.values())
            if (Thanks.spokenOf(RivalCities.progress(server, c.id(), t.id(), Thanks.ROUTE, k.id()), WorldClock.day(server))) out.add(new CrowdTalk.Line("saved." + k.id(), t.name()));
        return out;
    }
}
