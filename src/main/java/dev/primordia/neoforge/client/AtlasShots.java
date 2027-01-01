package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.AtlasRace;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.WarMaps;
import dev.primordia.neoforge.civ.war.WorldSight;
import dev.primordia.neoforge.network.AtlasNationPayload;
import dev.primordia.neoforge.network.OpenAtlasPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * {@code -Pshots=atlas}: a town founded in fresh, natural land, a walk to three of its rival cities, one of them won, and
 * then the Atlas: as it opens, dragged and zoomed with the game's own mouse input, beside a city, in the smallest window,
 * with its wars, from as far off as it goes, with lords on the roads, and with a world as full as it can get.
 */
final class AtlasShots {
    private AtlasShots() {}

    /** One client tick; the walk visits a spot every {@link #STAY} ticks so the land round it loads and is read. */
    static final int STAY = 60, LEGS = 24;

    /** Runs the scene; true once it is over. */
    static boolean run(Minecraft mc, int tick) {
        int walked = 260 + STAY * LEGS;
        if (tick == 20) {
            mc.getWindow().setWindowed(1280, 720);
            mc.options.guiScale().set(3);
            mc.options.renderDistance().set(8);
            mc.resizeDisplay();
            server(mc, p -> { // another scene may have founded one before
                if (RivalCities.townOf(p.server, p.getUUID()).isEmpty()) p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4), "primordia test stage civilization");
            });
        }
        if (tick == 200) server(mc, p -> RivalCities.townOf(p.server, p.getUUID()).ifPresent(t -> RivalCities.ensureRing(p.server, t)));
        if (tick >= 260 && tick < walked && (tick - 260) % STAY == 0) {
            int leg = (tick - 260) / STAY;
            server(mc, p -> walk(p, leg));
        }
        if (tick == walked) server(mc, AtlasShots::win);
        if (tick == walked + 20) server(mc, Atlas::open);
        int t = tick - walked;
        if (t < 100) return false;
        if (!(mc.screen instanceof AtlasScreen)) return t > 200;
        AtlasScreen s = (AtlasScreen) mc.screen;
        double x = s.width / 2.0, y = s.height / 2.0;
        switch (t) {
            case 100 -> DevShots.shot(mc, "atlas-1-open");
            case 105 -> { for (int i = 0; i < 4; i++) s.mouseScrolled(x, y, 0, 1); }
            case 125 -> {
                s.mouseClicked(x, y, 0);
                s.mouseDragged(x - 40, y - 20, 0, -40, -20);
                s.mouseReleased(x - 40, y - 20, 0);
            }
            case 170 -> DevShots.shot(mc, "atlas-2-closer");
            case 175 -> s.show(true);
            case 188 -> s.show(1);
            case 220 -> DevShots.shot(mc, "atlas-3-walk");
            case 222 -> s.show(-1);
            case 250 -> DevShots.shot(mc, "atlas-3-beside");
            case 255 -> small(mc, true);
            case 290 -> DevShots.shot(mc, "atlas-4-beside-small");
            case 295 -> s.show(false);
            case 340 -> DevShots.shot(mc, "atlas-5-small");
            case 345 -> small(mc, false);
            case 350 -> server(mc, p -> {
                WarMaps.pin(p, p.getBlockX() + 150, p.getBlockZ() - 120, "Siege here at dusk");
                Atlas.open(p, true);
            });
            case 420 -> DevShots.shot(mc, "atlas-6-war");
            case 425 -> { for (int i = 0; i < 12; i++) s.mouseScrolled(x, y, 0, -1); }
            case 500 -> DevShots.shot(mc, "atlas-7-far");
            case 505 -> AtlasScreen.open(roads(s.shown()));
            case 560 -> DevShots.shot(mc, "atlas-8-lords");
            case 565 -> AtlasScreen.open(crowded(s.shown()));
            case 570 -> { for (int i = 0; i < 12; i++) s.mouseScrolled(x, y, 0, -1); }
            case 660 -> DevShots.shot(mc, "atlas-9-crowded");
            case 665 -> small(mc, true);
            case 700 -> {
                DevShots.shot(mc, "atlas-10-crowded-small");
                org.slf4j.LoggerFactory.getLogger("Primordia").info("Shots: the crowded Atlas at {} frames a second", mc.getFps());
            }
            case 705 -> {
                small(mc, false);
                AtlasScreen.open(nations(roads(s.shown())));
            }
            case 710 -> s.show(up(s.shown()));
            case 760 -> DevShots.shot(mc, "atlas-11-nation");
            case 765 -> small(mc, true);
            case 800 -> DevShots.shot(mc, "atlas-12-nation-small");
            case 805 -> {
                small(mc, false);
                return true;
            }
            default -> {}
        }
        return false;
    }

    private static final int[] COLOURS = {0xB03A3A, 0x3E6EC8, 0x3E8E4E, 0xD09030, 0x7A4AA8, 0x2E9A9A, 0xC85A8A, 0x8A8A40};

    /** As if lords, an army, robbers and traders were on the roads round the Hall, a city besieged, and every city that is met being won by somebody. */
    private static OpenAtlasPayload roads(OpenAtlasPayload a) {
        int x = a.hallX(), z = a.hallZ();
        List<WorldSight.Seen> out = List.of(
                new WorldSight.Seen(WorldSight.Kind.LORD, "Varrow of Garhaven", COLOURS[1], x + 130, z + 40, x + 400, z - 100, 34, "Keeping the road to Oxley. 34 can fight."),
                new WorldSight.Seen(WorldSight.Kind.ARMY, "Isolde, Ruler of Marrowmere", COLOURS[0], x - 150, z + 60, x, z, 180, "Marching on your town. 180 can fight.", true),
                new WorldSight.Seen(WorldSight.Kind.ROBBERS, "Robbers from Fenside", 0x4A4038, x + 40, z + 150, x + 40, z + 150, 6, "Waiting by the road to Garhaven. 6 can fight."),
                new WorldSight.Seen(WorldSight.Kind.CARAVAN, "Caravan of Garhaven", COLOURS[1], x - 40, z - 130, x, z, 4, "Going to your town to trade. 4 can fight.", true));
        List<WorldSight.Siege> sieges = a.cities().stream().filter(OpenAtlasPayload.City::met).limit(1)
                .map(c -> new WorldSight.Siege(c.x(), c.z(), COLOURS[0], "Isolde of Marrowmere besieges " + c.name() + ". They are building engines.")).toList();
        // Each met city is being won in another way: one of yours by a rival, the others by you.
        List<OpenAtlasPayload.City> cities = new ArrayList<>();
        for (var c : a.cities()) {
            int n = cities.size();
            boolean yours = c.held().isEmpty();
            cities.add(!c.met() ? c : new OpenAtlasPayload.City(c.name(), true, c.x(), c.z(), c.ring(), c.size(), c.relation(), c.loyalty(), c.loyaltyCap(), c.bars(), c.held(), c.colour(), c.card(), c.feeling(), c.progress(),
                    List.of(new AtlasRace.Lead(Bar.values()[n % 3], 70 - 20 * (n % 3), yours ? a.town() : "Marrowmere", yours ? 0xE8B838 : COLOURS[0], yours)), n % 2 == 0 ? "" : "Restless", c.people()));
        }
        return with(a, a.radius(), cities, a.tribes(), new WorldSight.Sight(out, sieges));
    }

    /** As if two nations held the cities that are met. */
    private static OpenAtlasPayload nations(OpenAtlasPayload a) {
        var tally = new AtlasRace.Tally(10, List.of(new AtlasRace.Nation(a.town(), 0xE8B838, 2, 100, true), new AtlasRace.Nation("Marrowmere", COLOURS[0], 3, -30, false), new AtlasRace.Nation("Garhaven", COLOURS[1], 2, 45, false)));
        return new OpenAtlasPayload(a.town(), a.hallX(), a.hallZ(), a.reach(), a.radius(), a.youX(), a.youZ(), a.youYaw(), a.cities(), a.posts(), a.nodes(), a.towns(), a.routes(), a.springs(), a.roads(), a.tribes(), a.wrecks(), a.realms(), a.land(), a.sheet(), tally, a.war(), false);
    }

    /** As if Marrowmere sat in the first city that is met and meant to buy the next. */
    private static AtlasNationPayload up(OpenAtlasPayload a) {
        var met = a.cities().stream().filter(OpenAtlasPayload.City::met).limit(3).toList();
        var seat = met.get(0);
        boolean first = met.size() < 2;
        int x = first ? a.hallX() : met.get(1).x(), z = first ? a.hallZ() : met.get(1).z();
        List<AtlasNationPayload.Place> places = new ArrayList<>(List.of(new AtlasNationPayload.Place(seat.x(), seat.z(), AtlasNationPayload.Role.SEAT)));
        if (met.size() > 2) places.add(new AtlasNationPayload.Place(met.get(2).x(), met.get(2).z(), AtlasNationPayload.Role.FRIEND));
        return new AtlasNationPayload("Marrowmere", COLOURS[0], places, "Isolde", Bar.TRADE,
                java.util.Optional.of(new AtlasNationPayload.Move(seat.x(), seat.z(), x, z, first ? a.town() : met.get(1).name(), first, 60, 2, true, AtlasNationPayload.Why.GROW)));
    }

    /** As if the world were as full as it can get: 53 cities, 273 tribes, 67 castles and 40 lords. */
    private static OpenAtlasPayload crowded(OpenAtlasPayload a) {
        var luck = new java.util.Random(7);
        var like = a.cities().stream().filter(OpenAtlasPayload.City::met).findFirst().orElse(a.cities().get(0));
        int wide = 4500;
        List<OpenAtlasPayload.City> cities = new ArrayList<>(a.cities());
        String[] sizes = {"village", "town", "city"};
        while (cities.size() < 53) cities.add(new OpenAtlasPayload.City("Farhaven " + cities.size(), cities.size() % 4 != 0, a.hallX() + luck.nextInt(-wide, wide), a.hallZ() + luck.nextInt(-wide, wide), 200,
                sizes[cities.size() % 3], luck.nextInt(-80, 80), 0, 100, like.bars(), "", COLOURS[cities.size() % COLOURS.length], like.card(), like.feeling(), like.progress(), like.leads(), "", like.people()));
        List<OpenAtlasPayload.TribeMark> tribes = new ArrayList<>(a.tribes());
        while (tribes.size() < 273) tribes.add(new OpenAtlasPayload.TribeMark("Tribe " + tribes.size(), a.hallX() + luck.nextInt(-wide, wide), a.hallZ() + luck.nextInt(-wide, wide), COLOURS[tribes.size() % COLOURS.length], "calm", "A free tribe."));
        for (int i = 0; i < 67; i++) tribes.add(new OpenAtlasPayload.TribeMark("Castle " + i, a.hallX() + luck.nextInt(-wide, wide), a.hallZ() + luck.nextInt(-wide, wide), COLOURS[i % COLOURS.length], dev.primordia.core.civ.rival.AtlasView.CASTLE, "It stands alone."));
        List<WorldSight.Seen> lords = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            int x = a.hallX() + luck.nextInt(-wide, wide), z = a.hallZ() + luck.nextInt(-wide, wide);
            lords.add(new WorldSight.Seen(i % 5 == 0 ? WorldSight.Kind.ARMY : WorldSight.Kind.LORD, "Lord " + i, COLOURS[i % COLOURS.length], x, z, a.hallX(), a.hallZ(), 30, "On the road. 30 can fight."));
        }
        return with(a, wide, cities, tribes, new WorldSight.Sight(lords, a.war().sight().sieges()));
    }

    private static OpenAtlasPayload with(OpenAtlasPayload a, int radius, List<OpenAtlasPayload.City> cities, List<OpenAtlasPayload.TribeMark> tribes, WorldSight.Sight sight) {
        var w = a.war();
        return new OpenAtlasPayload(a.town(), a.hallX(), a.hallZ(), a.reach(), Math.max(radius, a.radius()), a.youX(), a.youZ(), a.youYaw(), cities, a.posts(), a.nodes(), a.towns(), a.routes(), a.springs(), a.roads(), tribes, a.wrecks(),
                a.realms(), a.land(), a.sheet(), a.tally(), new OpenAtlasPayload.War(w.nations(), w.due(), w.members(), w.pins(), w.bands(), sight), a.onWar());
    }

    /** The smallest window there is, and back. */
    private static void small(Minecraft mc, boolean on) {
        mc.getWindow().setWindowed(on ? 640 : 1280, on ? 480 : 720);
        mc.options.guiScale().set(on ? 2 : 3);
        mc.resizeDisplay();
    }

    /** Eight steps out to each of the first three cities. */
    private static void walk(ServerPlayer p, int leg) {
        var town = RivalCities.townOf(p.server, p.getUUID()).orElseThrow();
        var data = RivalCityData.get(p.server);
        var city = data.get(data.atlas(town.id()).get(leg / 8)).orElseThrow();
        double t = (leg % 8 + 1) / 8.0;
        int x = (int) (town.hall().x() + (city.x() - town.hall().x()) * t), z = (int) (town.hall().z() + (city.z() - town.hall().z()) * t);
        p.serverLevel().getChunk(x >> 4, z >> 4);
        p.teleportTo(x + 0.5, p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 20, z + 0.5);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        RivalCities.meet(p);
    }

    private static void win(ServerPlayer p) {
        var town = RivalCities.townOf(p.server, p.getUUID()).orElseThrow();
        var data = RivalCityData.get(p.server);
        var first = data.atlas(town.id()).get(0);
        data.put(data.standing(first, town.id(), 0).won(new dev.primordia.core.civ.rival.CityStanding.Held(
                dev.primordia.core.civ.rival.HeldKind.PARTNER, 0, false, true), 70));
        p.teleportTo(town.hall().x() + 60.5, p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, town.hall().x() + 60, town.hall().z()) + 5, town.hall().z() + 0.5);
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> act) {
        var server = mc.getSingleplayerServer();
        var me = mc.player.getUUID();
        server.execute(() -> act.accept(server.getPlayerList().getPlayer(me)));
    }
}
