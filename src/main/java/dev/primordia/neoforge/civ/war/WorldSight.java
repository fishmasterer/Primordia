package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.war.LordArmy;
import dev.primordia.neoforge.civ.rival.Caravans;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.skill.Tracks;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What a town can know of the lords, armies, robbers and traders on the roads and of the sieges among its rivals, for the Atlas
 * (docs/atlas.md). It changes nothing. A town sees who is near one of its members, its Hall, a city or castle it holds or a party of its own;
 * it hears of sieges at cities it has met. A city it hasn't met is never named.
 */
public final class WorldSight {
    private WorldSight() {}

    /** How far off, in blocks, a party on the road is seen from a town or a city it holds. Players and parties see as far as their scouts do ({@link Tracks#sight}). */
    public static final int SEES = 200;

    public enum Kind { LORD, ARMY, ROBBERS, CARAVAN, TRACKS, HIDEOUT, PATROL }

    /**
     * A party on the road.
     *
     * @param colour its side's, 0xRRGGBB; {@code toX}, {@code toZ} is where it is going
     * @param line   what it is about, in words
     */
    public record Seen(Kind kind, String name, int colour, int x, int z, int toX, int toZ, int troops, String line) {}

    /** Rival lords who besiege a city that the town has met. */
    public record Siege(int x, int z, int colour, String line) {}

    public record Sight(List<Seen> parties, List<Siege> sieges) {}

    public static Sight of(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        String dim = t.hall().dim();
        long now = server.overworld().getGameTime();
        List<Eye> eyes = eyes(server, data, t, dim);
        List<LordArmy> armies = LordArmies.all(server);

        List<Siege> sieges = new ArrayList<>();
        for (LordSieges.Camp c : LordSieges.all(server)) {
            Optional<RivalCity> city = data.get(c.city()).filter(x -> x.dim().equals(dim) && knows(data, x.id(), t)), by = Clans.home(server, c.by());
            if (city.isEmpty() || by.isEmpty()) continue;
            String who = knows(data, Clans.place(server, by.get().id()), t) ? Notify.text("civ.sight.siege", Leaders.name(server, c.by()), by.get().name(), city.get().name()).getString()
                    : Notify.text("civ.sight.siege.unknown", city.get().name()).getString();
            sieges.add(new Siege(city.get().x(), city.get().z(), Civilizations.colour(server, by.get()), who + " " + Notify.text("civ.sight.stage." + (c.built() == 0 ? "camp" : c.built() > c.plan().size() ? "ready" : "engines")).getString()));
        }

        List<Seen> parties = new ArrayList<>();
        for (Roamer r : Roamers.all(server)) {
            if (r.cart() || !r.dim().equals(dim) || r.inside() > now || // tribes' carts are too many for the map
                     eyes.stream().noneMatch(e -> e.sees(server, dim, r))) continue;
            // Lords in an army stand with whoever leads it, and those before a city are its siege.
            Optional<LordArmy> army = r.lord() ? armies.stream().filter(a -> a.has(r.city())).findFirst() : Optional.empty();
            if (army.isPresent() && army.get().isJoined(r.city())) continue;
            if (r.lord() && LordSieges.on(server, r.purpose().target()).filter(c -> c.by().equals(r.city()) && knows(data, c.city(), t)).isPresent()) continue;
            boolean leads = army.isPresent() && army.get().leader().equals(r.city()) && !army.get().joined().isEmpty();
            int troops = Roamers.number(server, r);
            if (leads) for (Roamer o : Roamers.all(server)) if (o.lord() && army.get().isJoined(o.city())) troops += Roamers.number(server, o);
            Kind kind = r.caravan() ? Kind.CARAVAN : r.guards() ? Kind.PATROL : !r.lord() ? Kind.ROBBERS : leads ? Kind.ARMY : Kind.LORD;
            Optional<RivalCity> home = Clans.home(server, r.city());
            String key = "civ.sight." + kind.name().toLowerCase(java.util.Locale.ROOT);
            boolean known = knows(data, Clans.place(server, r.city()), t) || r.caravan() && Caravans.trade(server, r.id()).owner().isPresent();
            // Robbers are called after a free tribe, or after the city they are outcasts of.
            String name = known || kind == Kind.ROBBERS && home.filter(c -> c.name().equals(r.name())).isEmpty() ? Roamers.who(server, r).getString() : Notify.text(key).getString();
            String about = toldOf(server, data, r, t) ? Roamers.doing(server, r).getString() : Notify.text("civ.sight.road").getString();
            parties.add(new Seen(kind, name, kind == Kind.ROBBERS ? 0x4A4038 : home.map(c -> Civilizations.colour(server, c)).orElse(0x9A9A90), (int) r.x(), (int) r.z(),
                    (int) r.purpose().x(), (int) r.purpose().z(), troops, Notify.text("civ.sight.line", Character.toUpperCase(about.charAt(0)) + about.substring(1), troops).getString()));
        }
        return new Sight(parties, sieges);
    }

    /** Somebody who looks out: how far, and whether from a wall, where neither woods nor small numbers hide anyone. */
    private record Eye(double x, double z, double sight, boolean wall) {
        boolean sees(MinecraftServer server, String dim, Roamer r) {
            double far = Math.hypot(x - r.x(), z - r.z());
            return far <= sight && (wall || RivalCities.level(server, dim).filter(l -> Tracks.shows(l, r.x(), r.z(), Roamers.number(server, r), sight, far)).isPresent());
        }
    }

    /** Where the town looks out from. */
    private static List<Eye> eyes(MinecraftServer server, RivalCityData data, Town t, String dim) {
        List<Eye> out = new ArrayList<>();
        out.add(new Eye(t.hall().x(), t.hall().z(), SEES, true));
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null && !p.isSpectator() && p.level().dimension().location().toString().equals(dim)) out.add(new Eye(p.getX(), p.getZ(), Tracks.sight(p), false));
        }
        for (var x : Armies.all(server)) if (x.town().equals(t.id()) && x.dim().equals(dim)) out.add(new Eye(x.x(), x.z(), Tracks.sight(server, x), false));
        for (UUID id : data.atlas(t.id())) if (RivalActs.holder(server, id).filter(h -> h.id().equals(t.id())).isPresent()) data.get(id).filter(c -> c.dim().equals(dim)).ifPresent(c -> out.add(new Eye(c.x(), c.z(), SEES, true)));
        for (RivalCity c : data.castles()) if (c.dim().equals(dim) && RivalActs.holder(server, c.id()).filter(h -> h.id().equals(t.id())).isPresent()) out.add(new Eye(c.x(), c.z(), SEES, true));
        return out;
    }

    /** Whether what a party is about names no city the town hasn't met. */
    private static boolean toldOf(MinecraftServer server, RivalCityData data, Roamer r, Town t) {
        UUID target = r.purpose().target();
        if (data.get(target).isPresent()) return knows(data, target, t);
        return Roamers.get(server, target).filter(Roamer::lord).map(o -> knows(data, Clans.place(server, o.city()), t)).orElse(true);
    }

    private static boolean knows(RivalCityData data, UUID city, Town t) {
        return data.existing(city, t.id()).map(dev.primordia.core.civ.rival.CityStanding::met).orElse(false);
    }
}
