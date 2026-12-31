package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.Anthem;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.Ending;
import dev.primordia.core.civ.SpireRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.Dress;
import dev.primordia.core.moment.EndingBeats;
import dev.primordia.core.moment.LightRing;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.rival.CityMoments;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.EndingPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Transitions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tells a town's members that its Civilization stage has ended (docs/city-moments.md): a scene for those who are there, light on the horizon for
 * those who are not, and a card for everyone, also for one who was away and comes back later. It only looks on: {@link Spire} has ended the
 * stage, and saved it, before anything here is sent.
 */
public final class Endings {
    private Endings() {}

    /** How near a member has to be to see it. */
    public static final double NEAR = 64;

    static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.WorldClockEvent.NewDay e) -> dev.primordia.neoforge.voyage.EndingGifts.dawn(e.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) back(p); });
    }

    /** How this town's stage ended, or empty while it goes on. A stage that ended before the game kept this is told by whether a last act was used. */
    public static Optional<Ending> of(MinecraftServer server, UUID town) {
        Spire.Data d = Spire.Data.get(server);
        if (!d.raised(town)) return Optional.empty();
        return Optional.of(Optional.ofNullable(d.endings.get(town)).orElseGet(() -> unraised(server, town)));
    }

    /** Whether it ended before the game kept how. Such a town is given nothing late for the way it did. */
    public static boolean old(MinecraftServer server, UUID town) {
        Spire.Data d = Spire.Data.get(server);
        return d.raised(town) && !d.endings.containsKey(town);
    }

    /** The colour of how a town's stage ended: of its last act's way, the pale gold of a union, or the town's own. */
    public static int colour(MinecraftServer server, Town t) {
        EndingPayload m = card(server, t, of(server, t.id()).orElse(Ending.EVERY_CITY)).payload();
        return m.light() >= 0 ? LightRing.Light.values()[m.light()].mid : m.ending().equals(Ending.UNION.id) ? EndingBeats.UNITED : m.rgb();
    }

    /** What it will be when the leader raises the last banner. */
    static Ending unraised(MinecraftServer server, UUID town) { return GrandActs.of(server, town).last().isPresent() ? Ending.LAST_ACT : Ending.EVERY_CITY; }

    /**
     * @param who    who raised the banner, called the act or made the union: everyone sees them at its foot
     * @param foot   the Spire Stone, or the Hall's block
     * @param taken  the cities a last act takes now, and the dye each flew
     * @param allies the cities that stand with it in a union
     */
    static void show(ServerPlayer who, Town t, Ending ending, ServerLevel level, BlockPos foot, boolean spire, Map<UUID, String> taken, List<UUID> allies) {
        MinecraftServer server = level.getServer();
        List<ServerPlayer> there = new ArrayList<>(), members = new ArrayList<>();
        for (UUID id : RivalCities.members(server, t)) {
            ServerPlayer m = server.getPlayerList().getPlayer(id);
            if (m == null) continue;
            members.add(m);
            if (m.isAlive() && !m.isSpectator() && m.level() == level && Math.sqrt(m.blockPosition().distSqr(foot)) <= NEAR) there.add(m);
        }
        List<ServerPlayer> cast = new ArrayList<>(there);
        cast.remove(who);
        cast.add(0, who);
        List<Genome> heroes = cast.stream().map(Forms::genome).flatMap(Optional::stream).limit(EndingPayload.HEROES).toList();
        Told scene = card(server, t, ending).as(EndingPayload.SCENE, foot, spire, heroes, cities(server, t, level), ending == Ending.UNION ? rulers(server, t, allies) : List.of(), Optional.empty());
        for (ServerPlayer m : members) {
            if (there.contains(m)) {
                CityMoments.offer(m, EndingBeats.LENGTH);
                Net.send(m, scene.payload());
                continue;
            }
            RivalCity in = taken.keySet().stream().map(id -> RivalCityData.get(server).get(id)).flatMap(Optional::stream)
                    .filter(c -> c.placed() && c.dim().equals(m.level().dimension().location().toString()) && away(m, c) <= NEAR).min(Comparator.comparingDouble(c -> away(m, c))).orElse(null);
            int how = m.level() != level ? EndingPayload.CARD : in != null ? EndingPayload.CITY : EndingPayload.FAR;
            Net.send(m, scene.as(how, foot, spire, List.of(), List.of(), List.of(),
                    Optional.ofNullable(in).map(c -> new EndingPayload.Here(c.x(), c.y(), c.z(), CityMoments.far(c), taken.get(c.id())))).payload());
        }
    }

    private static double away(ServerPlayer p, RivalCity c) { return Math.hypot(p.getX() - c.x() - 0.5, p.getZ() - c.z() - 0.5); }

    /** One who was away when it ended is told once. */
    private static void back(ServerPlayer p) {
        Spire.Data d = Spire.Data.get(p.server);
        for (UUID id : List.copyOf(d.absent.keySet())) {
            if (!d.absent.get(id).contains(p.getUUID())) continue;
            d.told(id, p.getUUID());
            Optional<Town> t = TownSavedData.get(p.server).get(id);
            Optional<Ending> how = of(p.server, id);
            if (t.isEmpty() || how.isEmpty() || !RivalCities.members(p.server, t.get()).contains(p.getUUID())) continue;
            Transitions.award(p, Spire.RAISED);
            Net.send(p, card(p.server, t.get(), how.get()).payload());
            if (Skyfall.Data.get(p.server).pending(id)) Spire.watchTheSky(p, d.stone(id).isPresent());
        }
    }

    private record Told(EndingPayload payload) {
        Told as(int how, BlockPos at, boolean spire, List<Genome> heroes, List<EndingPayload.City> cities, List<EndingPayload.Ruler> rulers, Optional<EndingPayload.Here> here) {
            EndingPayload m = payload;
            return new Told(new EndingPayload(how, m.ending(), m.act(), m.light(), at.getX(), at.getY(), at.getZ(), spire, m.town(), m.dye(), m.rgb(), m.townId(), m.tune(), heroes, cities, rulers, here));
        }
    }

    private static Told card(MinecraftServer server, Town t, Ending ending) {
        Optional<GrandAct> act = ending == Ending.LAST_ACT ? GrandActs.of(server, t.id()).last().map(GrandActs.Used::act) : Optional.empty();
        String dye = TownLooks.now(server, t).colour(), tune = Anthems.on() ? Anthems.of(server, t.id()).map(Anthem::encode).orElse("") : "";
        return new Told(new EndingPayload(EndingPayload.CARD, ending.id, act.map(a -> a.id).orElse(""), act.map(a -> LightRing.Light.of(a.route).ordinal()).orElse(-1), t.hall().x(), t.hall().y(), t.hall().z(), false,
                t.name(), dye, rgb(dye), t.id(), tune, List.of(), List.of(), List.of(), Optional.empty()));
    }

    /** Every city on the town's Atlas that lies on this world and stands with it. */
    private static List<EndingPayload.City> cities(MinecraftServer server, Town t, ServerLevel level) {
        return Spire.banners(server, t).stream().filter(b -> b.hook() == SpireRules.Hook.OWN || b.hook() == SpireRules.Hook.ALLIED).map(b -> RivalCityData.get(server).get(b.city())).flatMap(Optional::stream)
                .filter(c -> c.dim().equals(level.dimension().location().toString())).limit(EndingPayload.CITIES).map(c -> new EndingPayload.City(c.x(), c.z())).toList();
    }

    private static Optional<Town> holder(MinecraftServer server, UUID city) {
        return RivalCityData.get(server).standingsOf(city).stream().filter(CityStanding::holds).findFirst().flatMap(s -> TownSavedData.get(server).get(s.town()));
    }

    /** Who stands in the ring: one for each nation, city that stands alone, or allied town, whoever has most cities first. */
    static List<EndingPayload.Ruler> rulers(MinecraftServer server, Town t, List<UUID> allies) {
        Map<UUID, Integer> many = new LinkedHashMap<>();
        for (UUID id : allies) many.merge(holder(server, id).map(Town::id).orElseGet(() -> Civilizations.of(server, id).map(Civilization::capital).orElse(id)), 1, Integer::sum);
        List<EndingPayload.Ruler> out = new ArrayList<>();
        many.entrySet().stream().sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed()).forEach(e -> {
            if (out.size() < EndingPayload.RULERS) ruler(server, e.getKey(), e.getValue()).ifPresent(out::add);
        });
        return out;
    }

    private static Optional<EndingPayload.Ruler> ruler(MinecraftServer server, UUID id, int cities) {
        Optional<Town> town = TownSavedData.get(server).get(id);
        if (town.isPresent()) {
            ServerPlayer leader = server.getPlayerList().getPlayer(town.get().leader());
            String dye = TownLooks.now(server, town.get()).colour();
            return leader == null ? Optional.empty() : Forms.genome(leader).map(g -> new EndingPayload.Ruler(g, dye, rgb(dye), 0, cities));
        }
        RivalCity c = RivalCityData.get(server).get(id).orElse(null);
        if (c == null) return Optional.empty();
        int colour = Civilizations.colour(server, c);
        String dye = CityKit.nearestColour(colour);
        return SpeciesRegistry.get(server).find(c.species()).map(s -> new EndingPayload.Ruler(s.body(), dye, rgb(dye), Dress.pack(Dress.Job.RULER, colour, Civilizations.look(server, id)), cities));
    }

    /** Shows a town's leader at its Hall how an ending looks, and changes nothing. */
    public static void forShots(ServerPlayer p, Town t, String way) {
        BlockPos foot = Spire.foot(p.server, t);
        p.teleportTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 12.5);
        Optional<GrandAct> act = GrandAct.byId(way);
        List<UUID> some = Spire.banners(p.server, t).stream().map(Spire.Banner::city).toList();
        List<Genome> heroes = Forms.genome(p).stream().toList();
        List<EndingPayload.City> cities = some.stream().map(id -> RivalCityData.get(p.server).get(id)).flatMap(Optional::stream).map(c -> new EndingPayload.City(c.x(), c.z())).toList();
        EndingPayload m = card(p.server, t, act.isPresent() ? Ending.LAST_ACT : Ending.byId(way).orElseThrow()).as(EndingPayload.SCENE, foot, Spire.built(p.server, t), heroes, cities,
                way.equals(Ending.UNION.id) ? rulers(p.server, t, some) : List.of(), Optional.empty()).payload();
        CityMoments.offer(p, EndingBeats.LENGTH);
        Net.send(p, new EndingPayload(m.how(), m.ending(), act.map(a -> a.id).orElse(""), act.map(a -> LightRing.Light.of(a.route).ordinal()).orElse(-1), m.x(), m.y(), m.z(), m.spire(), m.town(), m.dye(), m.rgb(), m.townId(), m.tune(),
                m.heroes(), m.cities(), m.rulers(), m.here()));
    }

    private static int rgb(String dye) {
        net.minecraft.world.item.DyeColor d = net.minecraft.world.item.DyeColor.byName(dye, net.minecraft.world.item.DyeColor.WHITE);
        return d.getTextureDiffuseColor() & 0xFFFFFF;
    }
}
