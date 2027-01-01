package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.ClaimNodes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.AtlasRace;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.ClaimPosts;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.network.OpenAtlasPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The Atlas (rival cities foundation design): a held map of the town's world. It shows everything and orders
 * nothing. The first comes with the Town Hall; more are crafted from a map and a compass. Only a town's members can
 * read one.
 */
public final class Atlas {
    private Atlas() {}

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredItem<AtlasItem> ATLAS = ITEMS.register("atlas", () -> new AtlasItem(new Item.Properties().stacksTo(1)));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        AtlasLands.register();
        WarMaps.register();
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(ATLAS.get());
        });
    }

    public static ItemStack stack() {
        return new ItemStack(ATLAS.get());
    }

    static final String NO_TOWN = "The Atlas maps a town's world. Found a town, or join one, to read it.";

    /** Opens the map for a member of a town. */
    public static void open(ServerPlayer p) {
        open(p, false);
    }

    /** @param war whether it opens on the War page */
    public static void open(ServerPlayer p, boolean war) {
        if (offWorld(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.atlas.not_here");
            return;
        }
        Optional<OpenAtlasPayload> view = view(p);
        if (view.isEmpty()) {
            p.displayClientMessage(Component.literal(NO_TOWN).withStyle(ChatFormatting.RED), true);
            return;
        }
        dev.primordia.neoforge.network.Net.send(p, war ? view.get().onWar(true) : view.get());
        if (war) WarMaps.looked(p);
    }

    /** What the Atlas shows a player: their town's map, or empty if they belong to no town. */
    public static Optional<OpenAtlasPayload> view(ServerPlayer p) {
        Optional<Town> found = RivalCities.townOf(p.server, p.getUUID());
        if (found.isEmpty()) return Optional.empty();
        Town t = found.get();
        var server = p.server;
        RivalCityData data = RivalCityData.get(server);
        TownSavedData towns = TownSavedData.get(server);
        long online = towns.onlineDays(t.id()), today = WorldClock.day(server);
        String dim = t.hall().dim();
        int hx = t.hall().x(), hz = t.hall().z();
        Map<String, String> names = new HashMap<>();
        for (String g : RivalCityRules.GOODS) names.put(g, RivalCityWorld.itemName(g));

        List<OpenAtlasPayload.City> cities = new ArrayList<>();
        List<OpenAtlasPayload.Route> routes = new ArrayList<>();
        List<int[]> points = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> oc = data.get(id);
            if (oc.isEmpty() || !oc.get().dim().equals(dim)) continue;
            RivalCity c = oc.get();
            CityStanding s = data.standing(id, t.id(), online);
            points.add(new int[]{c.x(), c.z()});
            if (!s.met()) {
                int[] at = AtlasView.rumourCentre(id, c.x(), c.z());
                cities.add(new OpenAtlasPayload.City(c.name(), false, at[0], at[1], AtlasView.RUMOUR_WIDTH, "", 0, 0, 0, dev.primordia.core.civ.rival.Bars.NONE, "", c.colour(),
                        List.of("Rumoured: somewhere in this ring. Come within " + RivalCityRules.MEET_RANGE + " blocks to meet it."), List.of(), List.of(), List.of(), "", new net.minecraft.nbt.CompoundTag()));
                continue;
            }
            routes.add(new OpenAtlasPayload.Route(c.name(), TradeRoutes.isOpen(server, id, t.id()), TradeRoutes.book(server, c, t)));
            int relation = RivalCities.relation(server, c, t);
            boolean blocked = RivalCities.heldByAnother(server, id, t.id());
            CitySheet sheet = CitySheet.of(c, today, Safety.of(server, c));
            boolean known = CitySheet.known(s, relation, online);
            int colour = Civilizations.colour(server, c);
            AtlasView.Cap cap = AtlasView.loyaltyCap(relation, blocked);
            cities.add(new OpenAtlasPayload.City(c.name(), true, c.x(), c.z(), 2 * c.reach(), c.size().displayName.toLowerCase(), relation,
                    s.footing(), cap.value(), s.bars(), s.held().map(h -> h.kind().name().toLowerCase()).orElse(""), colour,
                    free(server, id, dealings(server, c, t, force(server, c, t, s, AtlasView.card(c, s, hx, hz, relation, blocked, names,
                            known ? sheet.lines() : sheet.rough())))),
                    RivalCities.feeling(server, c, t), AtlasView.progress(s, relation, blocked, Races.others(server, id, t.id())), leads(server, id, t), mood(sheet), CityPeople.tag(server, c, t, known)));
        }

        List<OpenAtlasPayload.Post> posts = new ArrayList<>();
        for (ClaimNodes.Post post : towns.posts(t.id())) {
            if (!post.dim().equals(dim)) continue;
            int left = (int) Math.max(0, ClaimNodes.FADE_DAYS - (online - post.lastVisit()));
            posts.add(new OpenAtlasPayload.Post(post.x(), post.z(), post.kind().displayName,
                    ClaimNodes.dailyYield(post.kind(), post.distanceTo(hx, hz)), left));
            points.add(new int[]{post.x(), post.z()});
        }
        List<OpenAtlasPayload.Node> nodes = new ArrayList<>();
        for (RivalCityData.Node n : data.nodes(t.id()))
            if (n.dim().equals(dim)) nodes.add(new OpenAtlasPayload.Node(n.x(), n.z(), ClaimNodes.Kind.byId(n.kind()).map(k -> k.displayName).orElse(n.kind())));
        List<OpenAtlasPayload.OtherTown> others = new ArrayList<>();
        for (UUID other : data.metTowns(t.id()))
            towns.get(other).filter(o -> o.hall().dim().equals(dim)).ifPresent(o -> {
                var stance = Relations.get(server, Side.town(t.id()), Side.town(o.id())).stance();
                others.add(new OpenAtlasPayload.OtherTown(o.name(), o.hall().x(), o.hall().z(), reach(server, o), stance.name().toLowerCase()));
                points.add(new int[]{o.hall().x(), o.hall().z()});
            });
        // Wellsprings near this town's world: within its cities' reach of the Hall.
        List<OpenAtlasPayload.Spring> springs = new ArrayList<>();
        double far = 0;
        for (int[] pt : points) far = Math.max(far, Math.hypot(pt[0] - hx, pt[1] - hz));
        for (var s : WellspringWorld.Data.get(server).all()) {
            if (!s.dim().equals(dim) || s.distanceTo(hx, hz) > far + dev.primordia.core.civ.Wellsprings.SPACING) continue;
            boolean yours = s.state() == dev.primordia.core.civ.Wellsprings.State.TOWN ? t.id().equals(s.who())
                    : s.state() == dev.primordia.core.civ.Wellsprings.State.CITY && RivalActs.holder(server, s.who()).filter(h -> h.id().equals(t.id())).isPresent();
            springs.add(new OpenAtlasPayload.Spring(s.x(), s.z(), s.kind().displayName, yours ? "yours" : s.state().name().toLowerCase(),
                    WellspringWorld.line(server, s, t), WellspringWorld.stores() ? s.caveMark() : ""));
            points.add(new int[]{s.x(), s.z()});
        }
        List<OpenAtlasPayload.Road> roads = dev.primordia.neoforge.civ.road.Roads.atlas(server, t);
        boolean here = p.level().dimension().location().toString().equals(dim);
        if (here) points.add(new int[]{p.getBlockX(), p.getBlockZ()});
        List<OpenAtlasPayload.TribeMark> tribes = new ArrayList<>();
        List<OpenAtlasPayload.TribeMark> strangers = tribes(server, t, p.getUUID(), dim, tribes, points);
        villages(server, t, dim, tribes);
        castles(server, t, dim, tribes, points);
        List<OpenAtlasPayload.Wreck> wrecks = dev.primordia.neoforge.civ.vehicle.Wrecks.marks(p, dim).stream()
                .map(w -> new OpenAtlasPayload.Wreck(w.pos().getX(), w.pos().getZ(), w.name(), Notify.text("civ.vehicles.wreck.line", w.days()).getString())).toList();
        for (var w : wrecks) points.add(new int[]{w.x(), w.z()});
        int radius = AtlasView.radius(hx, hz, points);
        // Other chiefs' tribes don't stretch the map: they show only when they fall inside it.
        for (var m : strangers) if (Math.max(Math.abs(m.x() - hx), Math.abs(m.z() - hz)) <= radius) tribes.add(m);
        return Optional.of(new OpenAtlasPayload(t.name(), hx, hz, reach(server, t), radius, here ? p.getBlockX() : hx, here ? p.getBlockZ() : hz,
                p.getYRot(), cities, posts, nodes, others, sortedRoutes(routes), springs, roads, tribes, wrecks, realms(server, t, dim),
                AtlasLands.view(server, t, dim, radius, known(cities, posts, tribes, roads)), sheet(server, t).lines(), tally(server, t),
                WarMaps.view(p, t), false));
    }

    /** How far a player's town goes from its Hall, to the outside of its wall. */
    private static int reach(net.minecraft.server.MinecraftServer server, Town t) {
        return dev.primordia.core.civ.TownWall.half(dev.primordia.core.civ.TownWall.ring(dev.primordia.neoforge.civ.Towns.size(server, t)));
    }

    /** The town's own city sheet: its guards stand by themselves, and no citizens arm beside them. */
    static CitySheet sheet(net.minecraft.server.MinecraftServer server, Town t) {
        return new CitySheet(Moods.foodDays(server, t), Moods.enabled() ? (int) Math.round(Moods.of(server, t.id()).mood()) : CitySheet.NONE,
                dev.primordia.neoforge.civ.war.Garrisons.defence(server, t).guards(), 0, CitySheet.NONE, 0);
    }

    /** Places the town already knows, as {x, z, blocks round it}, for land its members crossed before the Atlas kept any. */
    static List<int[]> known(List<OpenAtlasPayload.City> cities, List<OpenAtlasPayload.Post> posts, List<OpenAtlasPayload.TribeMark> tribes,
                             List<OpenAtlasPayload.Road> roads) {
        List<int[]> out = new ArrayList<>();
        for (var c : cities) if (c.met()) out.add(new int[]{c.x(), c.z(), 96});
        for (var m : tribes) if (!m.kind().equals(AtlasView.TRIBE_OTHER)) out.add(new int[]{m.x(), m.z(), 64});
        for (var post : posts) out.add(new int[]{post.x(), post.z(), 48});
        for (var r : roads) for (int i = 0; i < r.xs().size(); i += 4) out.add(new int[]{r.xs().get(i), r.zs().get(i), 32});
        return out;
    }

    /**
     * The nations whose borders the map draws: the town with every city that answers to it, other towns it has met with
     * theirs, and each civilization or city alone. Only met cities show one, so a border gives no rumour away.
     */
    static List<dev.primordia.core.civ.rival.atlas.Realm> realms(net.minecraft.server.MinecraftServer server, Town t, String dim) {
        RivalCityData data = RivalCityData.get(server);
        TownSavedData towns = TownSavedData.get(server);
        long online = towns.onlineDays(t.id());
        Map<UUID, Integer> numbers = new HashMap<>();
        List<dev.primordia.core.civ.rival.atlas.Realm> out = new ArrayList<>();
        List<Town> halls = new ArrayList<>(List.of(t));
        for (UUID other : data.metTowns(t.id())) towns.get(other).filter(o -> o.hall().dim().equals(dim)).ifPresent(halls::add);
        for (Town h : halls) out.add(new dev.primordia.core.civ.rival.atlas.Realm(h.hall().x(), h.hall().z(),
                dev.primordia.core.civ.rival.AtlasLand.reach("city"), numbers.computeIfAbsent(h.id(), k -> numbers.size()), colour(server, h)));
        for (UUID id : data.citiesOf(t.id())) {
            Optional<RivalCity> found = data.get(id).filter(c -> c.dim().equals(dim));
            if (found.isEmpty() || !data.standing(id, t.id(), online).met()) continue;
            RivalCity c = found.get();
            UUID nation = Civilizations.seat(server, id);
            int colour = Civilizations.colour(server, c);
            Optional<Town> holder = RivalActs.holder(server, id);
            if (holder.isPresent()) {
                nation = holder.get().id();
                colour = colour(server, holder.get());
            }
            out.add(new dev.primordia.core.civ.rival.atlas.Realm(c.x(), c.z(), dev.primordia.core.civ.rival.AtlasLand.reach(c.size().displayName.toLowerCase()),
                    numbers.computeIfAbsent(nation, k -> numbers.size()), colour));
        }
        return out;
    }

    /** A town's colour on the map: the one its Hall and banners wear. */
    public static int colour(net.minecraft.server.MinecraftServer server, Town t) {
        return net.minecraft.world.item.DyeColor.byName(dev.primordia.neoforge.civ.TownLooks.now(server, t).colour(), net.minecraft.world.item.DyeColor.YELLOW)
                .getTextureDiffuseColor() & 0xFFFFFF;
    }

    // ---- the race for the cities ------------------------------------------------------------------------------------

    /** The colour of whoever leads somewhere or holds a city, by the id they do it by ({@link Races#nation}). */
    static int colour(net.minecraft.server.MinecraftServer server, UUID who) {
        Optional<Town> town = TownSavedData.get(server).get(who);
        if (town.isPresent()) return colour(server, town.get());
        for (var c : Civilizations.all(server)) if (c.id().equals(who)) return c.colour() & 0xFFFFFF;
        return RivalCityData.get(server).get(who).map(c -> Civilizations.colour(server, c) & 0xFFFFFF).orElse(0x9A9A90);
    }

    /** Who leads which way of winning a city. */
    public static List<AtlasRace.Lead> leads(net.minecraft.server.MinecraftServer server, UUID city, Town t) {
        List<AtlasRace.Lead> out = new ArrayList<>();
        RivalCityData.get(server).race(city).leads().forEach((bar, l) -> Races.name(server, l.who()).ifPresent(name ->
                out.add(new AtlasRace.Lead(bar, l.points(), name, colour(server, l.who()), l.who().equals(t.id())))));
        return out;
    }

    /** Its people's mood in a word where it is low: the card tells it of any city that is met. */
    private static String mood(CitySheet sheet) {
        if (sheet.order() < 0) return "";
        var band = dev.primordia.core.civ.mood.TownMood.band(sheet.order());
        return band.ordinal() < dev.primordia.core.civ.mood.TownMood.Band.RESTLESS.ordinal() ? "" : band.displayName;
    }

    /**
     * Who holds the cities that count toward the end of the stage, the same ones as for the {@link dev.primordia.neoforge.civ.Union}.
     * A nation is only named once the town has met a city of it; the cities of the others are counted and no more.
     */
    static AtlasRace.Tally tally(net.minecraft.server.MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        TownSavedData towns = TownSavedData.get(server);
        Map<UUID, Integer> held = new java.util.LinkedHashMap<>();
        Map<UUID, RivalCity> met = new HashMap<>();
        held.put(t.id(), 0);
        int total = 0;
        for (UUID id : data.stageAtlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty() || FreeCities.is(server, id)) continue;
            total++;
            UUID flies = RivalActs.Data.get(server).absorbedBy(id).filter(by -> RivalActs.holder(server, by).isPresent()).orElse(id); // it answers to whoever has the city that took it in
            UUID who = RivalActs.holder(server, flies).map(Town::id).orElseGet(() -> Races.nation(server, flies));
            held.merge(who, 1, Integer::sum);
            // How a nation feels is how its ruler does, if the town has met them.
            if (Civilizations.knows(data, id, t) && (!met.containsKey(who) || Civilizations.isSeat(server, id))) met.put(who, c.get());
        }
        List<AtlasRace.Nation> out = new ArrayList<>();
        held.forEach((who, cities) -> {
            boolean yours = who.equals(t.id());
            if (!yours && !met.containsKey(who)) return;
            int standing = yours ? 100 : towns.get(who).isPresent() ? switch (Relations.get(server, Side.town(t.id()), Side.town(who)).stance()) { case WAR -> -100; case ALLIED -> 100; default -> 0; }
                    : RivalCities.relation(server, met.get(who), t);
            Races.name(server, who).ifPresent(name -> out.add(new AtlasRace.Nation(name, colour(server, who), cities, standing, yours)));
        });
        return new AtlasRace.Tally(total, out);
    }

    /**
     * The tribes on this world: the town's own (a tribe whose chief is in the town, or the viewer's own) and the rival
     * camps near them go into {@code out} and stretch the map through {@code points}; other chiefs' tribes are
     * returned, to be shown only if they fall inside the map.
     */
    static List<OpenAtlasPayload.TribeMark> tribes(net.minecraft.server.MinecraftServer server, Town t, UUID viewer, String dim,
                                                   List<OpenAtlasPayload.TribeMark> out, List<int[]> points) {
        List<OpenAtlasPayload.TribeMark> strangers = new ArrayList<>();
        var rivals = dev.primordia.neoforge.tribe.RivalSavedData.get(server);
        for (dev.primordia.core.tribe.Tribe tribe : dev.primordia.neoforge.tribe.TribeSavedData.get(server).all()) {
            if (!tribe.totem().dim().equals(dim)) continue;
            boolean ours = tribe.has(viewer) || tribe.chief().equals(t.leader())
                    || dev.primordia.neoforge.team.Teams.allied(server, t.leader(), tribe.chief());
            String kind = ours ? AtlasView.TRIBE_YOURS : AtlasView.TRIBE_OTHER;
            var mark = new OpenAtlasPayload.TribeMark(tribe.name(), tribe.totem().x(), tribe.totem().z(),
                    dev.primordia.neoforge.tribe.TribeView.colour(tribe), kind, AtlasView.tribeLine(kind, "", tribe.population(), true));
            if (!ours) {
                strangers.add(mark);
                continue;
            }
            out.add(mark);
            points.add(new int[]{mark.x(), mark.z()});
            for (dev.primordia.core.tribe.RivalTribe r : rivals.of(tribe.id())) {
                if (!r.camp().dim().equals(dim) || dev.primordia.neoforge.tribe.Rivals.landless(r)) continue;
                String mood = dev.primordia.core.tribe.RivalRules.mood(dev.primordia.neoforge.tribe.Rivals.meter(server, r)).name();
                String rk = AtlasView.rivalKind(r.won(), mood);
                out.add(new OpenAtlasPayload.TribeMark(r.name(), r.camp().x(), r.camp().z(), r.colour() & 0xFFFFFF, rk,
                        AtlasView.tribeLine(rk, tribe.name(), r.members() + 1, r.totemStanding())));
                points.add(new int[]{r.camp().x(), r.camp().z()});
            }
        }
        return strangers;
    }

    /** The tribes of each city the town has met or holds. They stand round it, so they never stretch the map. */
    private static void villages(net.minecraft.server.MinecraftServer server, Town t, String dim, List<OpenAtlasPayload.TribeMark> out) {
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id())) {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || !c.dim().equals(dim) || data.existing(id, t.id()).filter(s -> s.met() || s.holds()).isEmpty()) continue;
            for (dev.primordia.core.tribe.RivalTribe r : dev.primordia.neoforge.tribe.Villages.of(server, id)) {
                if (dev.primordia.neoforge.tribe.Rivals.landless(r)) continue;
                String gives = dev.primordia.neoforge.tribe.Villages.gives(server, r) ? dev.primordia.neoforge.tribe.Villages.good(server, r.id()).map(RivalCityWorld::itemName).orElse("").toLowerCase(java.util.Locale.ROOT) : "";
                out.add(new OpenAtlasPayload.TribeMark(r.name(), r.camp().x(), r.camp().z(), c.colour() & 0xFFFFFF, AtlasView.TRIBE_VILLAGE, AtlasView.villageLine(c.name(), r.members() + 1, gives)));
            }
        }
    }

    /** The castles the town knows: those its members came upon, and those of any lord whose city it has met. */
    private static void castles(net.minecraft.server.MinecraftServer server, Town t, String dim, List<OpenAtlasPayload.TribeMark> out, List<int[]> points) {
        RivalCityData data = RivalCityData.get(server);
        for (RivalCity c : data.castles()) {
            Optional<RivalCity> lord = data.lord(c.id()).flatMap(data::get);
            if (!c.dim().equals(dim) || !Civilizations.knows(data, c.id(), t) && lord.filter(l -> Civilizations.knows(data, l.id(), t)).isEmpty()) continue;
            Optional<Town> holder = RivalActs.holder(server, c.id());
            boolean yours = holder.filter(h -> h.id().equals(t.id())).isPresent();
            out.add(new OpenAtlasPayload.TribeMark(c.name(), c.x(), c.z(), yours ? colour(server, t) : Civilizations.colour(server, c) & 0xFFFFFF, AtlasView.CASTLE,
                    AtlasView.castleLine(yours, holder.map(Town::name).orElse(""), lord.map(RivalCity::name).orElse(""), lord.map(l -> Civilizations.label(server, l)).orElse(""))));
            points.add(new int[]{c.x(), c.z()});
        }
    }

    /** Open routes first, then the rest, each by name. */
    static List<OpenAtlasPayload.Route> sortedRoutes(List<OpenAtlasPayload.Route> routes) {
        List<OpenAtlasPayload.Route> out = new ArrayList<>(routes);
        out.sort(java.util.Comparator.comparing((OpenAtlasPayload.Route r) -> !r.open()).thenComparing(OpenAtlasPayload.Route::city));
        return out;
    }

    /**
     * Whether the player is on another planet: the Atlas maps the town's home world only, and its nodes and Claim
     * Posts belong there (a planet's ground is all ore, so a survey there would find a cave anywhere).
     */
    static boolean offWorld(ServerPlayer p) {
        return dev.primordia.neoforge.voyage.Planets.at(p.level()).isPresent();
    }

    /** Sneak-use: survey the ground here as a Claim Post would; a hit is marked for the whole town. */
    public static Optional<ClaimNodes.Kind> survey(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) {
            p.displayClientMessage(Component.literal(NO_TOWN).withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }
        if (offWorld(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.atlas.no_survey_here");
            return Optional.empty();
        }
        ServerLevel level = p.serverLevel();
        BlockPos at = p.blockPosition();
        ClaimNodes.Survey s = ClaimPosts.survey(level, at);
        Optional<ClaimNodes.Kind> kind = ClaimNodes.classify(s);
        if (kind.isEmpty()) {
            p.displayClientMessage(Component.literal(ClaimNodes.missing(s)).withStyle(ChatFormatting.GRAY), true);
            return kind;
        }
        RivalCityData.get(p.server).addNode(t.get().id(), new RivalCityData.Node(level.dimension().location().toString(), at.getX(), at.getZ(), kind.get().id));
        level.playSound(null, at, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.event(p, "town", "civ.atlas.found_marked_on_town", kind.get().displayName, ClaimNodes.dailyYield(kind.get(), Math.hypot(at.getX() - t.get().hall().x(), at.getZ() - t.get().hall().z())), kind.get().good.name().toLowerCase());
        return kind;
    }

    /** What stands between the town's army and the city goes at the end of its card, while the town doesn't hold it. */
    private static List<String> force(net.minecraft.server.MinecraftServer server, RivalCity c, Town t, CityStanding s, List<String> card) {
        if (s.holds()) return card;
        List<String> out = new ArrayList<>(card);
        out.addAll(dev.primordia.neoforge.civ.war.Defences.against(server, t, c.id()).lines());
        return out;
    }

    /** What the town and the city have agreed goes at the top of its card. */
    static List<String> dealings(net.minecraft.server.MinecraftServer server, RivalCity c, Town t, List<String> card) {
        List<String> out = new ArrayList<>(Dealings.lines(server, c, t));
        out.addAll(card);
        return out;
    }

    /** A free city's card opens with who holds it and how (research 13.5). */
    static List<String> free(net.minecraft.server.MinecraftServer server, UUID city, List<String> card) {
        if (!FreeCities.is(server, city)) return card;
        List<String> out = new ArrayList<>();
        out.add(FreeCities.cardLine(server, city));
        out.addAll(card);
        return out;
    }
}
