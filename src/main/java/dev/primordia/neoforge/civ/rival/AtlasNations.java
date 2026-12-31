package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.MoveRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalMove;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.network.AtlasNationPayload;
import dev.primordia.neoforge.network.AtlasNationPayload.Move;
import dev.primordia.neoforge.network.AtlasNationPayload.Place;
import dev.primordia.neoforge.network.AtlasNationPayload.Role;
import dev.primordia.neoforge.network.AtlasNationPayload.Why;
import dev.primordia.neoforge.network.Net;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What the Atlas shows of a rival nation that is chosen in its list (docs/atlas.md): its cities, its friends and its enemy, and its next move once that is told. */
public final class AtlasNations {
    private AtlasNations() {}

    public static void look(ServerPlayer p, String name, int colour) {
        view(p, name, colour).ifPresent(v -> Net.send(p, v));
    }

    /** Empty for a nation the player's town hasn't met. */
    public static Optional<AtlasNationPayload> view(ServerPlayer p, String name, int colour) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        if (t == null) return Optional.empty();
        Map<UUID, List<RivalCity>> nations = nations(server, t);
        for (var e : nations.entrySet())
            if (Races.name(server, e.getKey()).filter(name::equals).isPresent() && Atlas.colour(server, e.getKey()) == colour) return Optional.of(of(server, t, e.getKey(), nations));
        return Optional.empty();
    }

    /** The rival nations a town knows, each with those of its cities it has met. The same ones as in {@link Atlas#tally}. */
    private static Map<UUID, List<RivalCity>> nations(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        Map<UUID, List<RivalCity>> out = new LinkedHashMap<>();
        for (UUID id : data.stageAtlas(t.id())) {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || FreeCities.is(server, id) || RivalActs.holder(server, id).isPresent() || RivalActs.absorbedAway(server, id, t.id()) && RivalActs.Data.get(server).absorbedBy(id).flatMap(by -> RivalActs.holder(server, by)).isPresent()
                    || !c.dim().equals(t.hall().dim()) || !Civilizations.knows(data, id, t)) continue;
            out.computeIfAbsent(Races.nation(server, id), k -> new ArrayList<>()).add(c);
        }
        return out;
    }

    private static AtlasNationPayload of(MinecraftServer server, Town t, UUID nation, Map<UUID, List<RivalCity>> all) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> cities = all.get(nation);
        UUID seat = Civilizations.seat(server, cities.get(0).id());
        RivalCity capital = cities.stream().filter(c -> c.id().equals(seat)).findFirst().orElse(null);
        List<Place> places = new ArrayList<>();
        for (RivalCity c : cities) places.add(new Place(c.x(), c.z(), c == capital ? Role.SEAT : Role.CITY));
        // Whoever it trades with by agreement is its friend, and its nemesis its enemy: one place for each, if the town has met them.
        UUID nemesis = RivalMinds.nemesis(server, seat).orElse(null);
        boolean you = t.id().equals(nemesis);
        if (you) places.add(new Place(t.hall().x(), t.hall().z(), Role.ENEMY));
        all.forEach((other, theirs) -> {
            if (other.equals(nation)) return;
            UUID head = Civilizations.seat(server, theirs.get(0).id());
            RivalCity at = theirs.stream().filter(c -> c.id().equals(head)).findFirst().orElse(theirs.get(0));
            if (nemesis != null && (nemesis.equals(head) || nemesis.equals(other))) places.add(new Place(at.x(), at.z(), Role.ENEMY));
            else if (TradeAgreements.between(server, TradeAgreements.land(server, seat), TradeAgreements.land(server, head)).isPresent()) places.add(new Place(at.x(), at.z(), Role.FRIEND));
        });
        // What isn't told yet stays untold.
        Optional<RivalPlans.Under> under = RivalPlans.against(server, t.id()).stream().filter(u -> u.nation().equals(nation) && u.stage() != RivalMove.Stage.EYES).findFirst();
        Bar way = under.map(RivalPlans.Under::way).orElseGet(() -> data.get(seat).flatMap(c -> RivalMinds.leaning(server, c)).map(MoveRules::way).orElse(Bar.TRADE));
        Optional<Move> move = under.flatMap(u -> data.get(u.from()).flatMap(from -> {
            boolean first = u.target().equals(t.id());
            RivalCity to = data.get(u.target()).orElse(null);
            if (!first && to == null) return Optional.empty();
            int points = data.race(u.target()).lead(u.way()).filter(l -> l.who().equals(nation)).map(CityRace.Lead::points).orElse(0);
            Why why = you ? Why.NEMESIS : RivalCities.relation(server, from, t) < 0 ? Why.DISLIKE : Why.GROW;
            return Optional.of(new Move(from.x(), from.z(), first ? t.hall().x() : to.x(), first ? t.hall().z() : to.z(), first ? t.name() : to.name(), first, points, u.days(), u.days() > MoveRules.WARNING, why));
        }));
        return new AtlasNationPayload(Races.name(server, nation).orElse("?"), Atlas.colour(server, nation), places, capital == null ? "" : Leaders.name(server, seat), way, move);
    }
}
