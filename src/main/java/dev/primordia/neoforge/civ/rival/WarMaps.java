package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.WarMap;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.social.Reputation;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.PlayerSieges;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.civ.war.WorldSight;
import dev.primordia.neoforge.network.OpenAtlasPayload;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The war map ({@code docs/civilizations.md}): the Atlas's War page, which the Hall opens. It shows every civilization the town has
 * met, the sieges and raids that are due, where the members are, and the plans they pin on it, which the others hear of at once or
 * when they next log in. The heroes who lead a party are told there where to go ({@code Duties}).
 */
public final class WarMaps {
    private WarMaps() {}

    /** @param seen for each member, the first plan they haven't been shown */
    public record Board(int next, List<WarMap.Pin> pins, Map<UUID, Integer> seen) {
        static final Board EMPTY = new Board(1, List.of(), Map.of());

        public Board {
            pins = List.copyOf(pins);
            seen = Map.copyOf(seen);
        }
    }

    public static final class Data extends WorldStore<Map<UUID, Board>> {
        public static final String NAME = "primordia_war_maps";
        private static final Codec<WarMap.Pin> PIN = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("Id").forGetter(WarMap.Pin::id),
                Codec.STRING.fieldOf("Dim").forGetter(WarMap.Pin::dim),
                Codec.INT.fieldOf("X").forGetter(WarMap.Pin::x),
                Codec.INT.fieldOf("Z").forGetter(WarMap.Pin::z),
                Codec.STRING.fieldOf("Text").forGetter(WarMap.Pin::text),
                WorldCodecs.UUID.fieldOf("By").forGetter(WarMap.Pin::by),
                WorldCodecs.field(Codec.STRING, "ByName", "").forGetter(WarMap.Pin::byName)
        ).apply(i, WarMap.Pin::new));
        private static final Codec<Board> BOARD = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "Next", 1).forGetter(Board::next),
                WorldCodecs.field(WorldCodecs.list(PIN), "Pins", List.<WarMap.Pin>of()).forGetter(Board::pins),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT), "Seen", Map.<UUID, Integer>of()).forGetter(Board::seen)
        ).apply(i, Board::new));
        public static final Kind<Map<UUID, Board>, Data> KIND = WorldStore.kind(NAME, SaveFormats.WAR_MAPS, WorldCodecs.map(WorldCodecs.UUID_TEXT, BOARD), Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Board> boards) {
            super(KIND, boards);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        Board of(UUID town) {
            return get().getOrDefault(town, Board.EMPTY);
        }

        void put(UUID town, Board b) {
            update(m -> b.equals(m.get(town)) ? m : WorldCodecs.with(m, town, b));
        }

        public void forget(UUID town) {
            update(m -> m.containsKey(town) ? WorldCodecs.without(m, town) : m);
        }
    }

    /** The town is gone, and its plans with it. */
    public static void forget(MinecraftServer server, UUID town) {
        Data.get(server).forget(town);
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) greet(p);
        });
    }

    // ---- plans ------------------------------------------------------------------------------------------------------

    public static List<WarMap.Pin> pins(MinecraftServer server, UUID town) {
        return Data.get(server).of(town).pins();
    }

    /** The plans others pinned since this member last looked. */
    public static List<WarMap.Pin> unseen(MinecraftServer server, UUID town, UUID member) {
        Board b = Data.get(server).of(town);
        int from = b.seen().getOrDefault(member, 0);
        return b.pins().stream().filter(x -> x.id() >= from && !x.by().equals(member)).toList();
    }

    /** At login: how many plans are new, and the last of them. It says so again until the member has looked at the map. */
    static void greet(ServerPlayer p) {
        RivalCities.townOf(p.server, p.getUUID()).ifPresent(t -> {
            List<WarMap.Pin> fresh = unseen(p.server, t.id(), p.getUUID());
            if (fresh.isEmpty()) return;
            WarMap.Pin last = fresh.get(fresh.size() - 1);
            Notify.news(p, Notify.Tone.NEWS, "civ.war_map.waiting", fresh.size(), last.byName(), last.text());
        });
    }

    /** Ticks a member waits between two plans, as each is told to the whole town. */
    private static final int WAIT = 60;
    private static final ServerScoped<Map<UUID, Long>> LAST = ServerScoped.of(HashMap::new); // memory-only: when each member last pinned a plan

    /** A plan written on the screen: {@link #pin}, but not one right after another. */
    public static boolean write(ServerPlayer p, int x, int z, String written) {
        long now = p.server.overworld().getGameTime();
        Long last = LAST.get().get(p.getUUID());
        if (last != null && now - last < WAIT && now >= last) {
            Notify.news(p, Notify.Tone.NOTE, "civ.war_map.wait");
            return false;
        }
        if (!pin(p, x, z, written)) return false;
        LAST.get().put(p.getUUID(), now);
        return true;
    }

    /** Any member pins a plan at a place on the town's world, and the others who are on hear of it. */
    public static boolean pin(ServerPlayer p, int x, int z, String written) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        String text = WarMap.clean(written);
        if (t.isEmpty() || text.isEmpty() || Atlas.offWorld(p)) return false;
        Board b = Data.get(server).of(t.get().id());
        if (b.pins().size() >= WarMap.PINS) {
            Notify.news(p, Notify.Tone.NOTE, "civ.war_map.full", WarMap.PINS);
            return false;
        }
        var border = p.level().getWorldBorder();
        x = (int) Math.max(border.getMinX(), Math.min(border.getMaxX() - 1, x));
        z = (int) Math.max(border.getMinZ(), Math.min(border.getMaxZ() - 1, z));
        String by = p.getGameProfile().getName();
        Data.get(server).put(t.get().id(), new Board(b.next() + 1, WorldCodecs.plus(b.pins(), new WarMap.Pin(b.next(), t.get().hall().dim(), x, z, text, p.getUUID(), by)), b.seen()));
        Notify.newsAll(server, RivalCities.members(server, t.get()).stream().filter(m -> !m.equals(p.getUUID())).toList(), Notify.Tone.NEWS, "civ.war_map.pinned", by, x, z, text);
        return true;
    }

    /** Takes a plan down: the member who pinned it may, and the leader, stewards and the Marshal any of them. */
    public static boolean unpin(ServerPlayer p, int id) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) return false;
        Board b = Data.get(p.server).of(t.get().id());
        List<WarMap.Pin> left = b.pins().stream().filter(x -> x.id() != id || !mayRemove(p, t.get(), x)).toList();
        if (left.size() == b.pins().size()) return false;
        Data.get(p.server).put(t.get().id(), new Board(b.next(), left, b.seen()));
        return true;
    }

    private static boolean mayRemove(ServerPlayer p, Town t, WarMap.Pin x) {
        return x.by().equals(p.getUUID()) || Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER);
    }

    /** The member has the map open: every plan on it is known to them now. */
    public static void looked(ServerPlayer p) {
        RivalCities.townOf(p.server, p.getUUID()).ifPresent(t -> {
            Board b = Data.get(p.server).of(t.id());
            if (unseen(p.server, t.id(), p.getUUID()).isEmpty()) return;
            Map<UUID, Integer> seen = new HashMap<>(b.seen());
            seen.keySet().retainAll(RivalCities.members(p.server, t)); // whoever has left the town is dropped
            seen.put(p.getUUID(), b.next());
            Data.get(p.server).put(t.id(), new Board(b.next(), b.pins(), seen));
        });
    }

    // ---- what it shows ----------------------------------------------------------------------------------------------

    static OpenAtlasPayload.War view(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        String dim = t.hall().dim();
        List<OpenAtlasPayload.Fellow> fellows = new ArrayList<>();
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer o = server.getPlayerList().getPlayer(m);
            if (o != null && o != p && !o.isSpectator() && o.level().dimension().location().toString().equals(dim)) fellows.add(new OpenAtlasPayload.Fellow(o.getGameProfile().getName(), o.getBlockX(), o.getBlockZ()));
        }
        return new OpenAtlasPayload.War(nations(server, t, dim), due(server, t, dim), fellows,
                pins(server, t.id()).stream().filter(x -> x.dim().equals(dim)).map(x -> new OpenAtlasPayload.Pin(x.id(), x.x(), x.z(), x.text(), x.byName(), mayRemove(p, t, x))).toList(), bands(p, t, dim),
                sight(p, t));
    }

    /** What the town knows of the roads, and what this player alone has found on the ground. */
    private static WorldSight.Sight sight(ServerPlayer p, Town t) {
        WorldSight.Sight all = WorldSight.of(p.server, t);
        List<WorldSight.Seen> parties = new ArrayList<>(all.parties());
        parties.addAll(dev.primordia.neoforge.skill.Tracks.found(p, t.hall().dim()));
        parties.addAll(GapAsks.marks(p.server, t));
        return new WorldSight.Sight(parties, all.sieges());
    }

    /** The town's own parties: the players', and those their heroes lead. */
    private static List<OpenAtlasPayload.Band> bands(ServerPlayer p, Town t, String dim) {
        MinecraftServer server = p.server;
        List<OpenAtlasPayload.Band> out = new ArrayList<>();
        for (Party x : Armies.all(server)) {
            if (!x.town().equals(t.id()) || !x.dim().equals(dim)) continue;
            var hero = Captains.of(server, x).orElse(null);
            ServerPlayer leads = server.getPlayerList().getPlayer(x.leader().id());
            if (hero == null && leads == null) continue; // on its way home with nobody at its head
            out.add(new OpenAtlasPayload.Band(hero == null ? new UUID(0, 0) : hero.id(), hero == null ? leads.getGameProfile().getName() : hero.name(), (int) x.x(), (int) x.z(), Armies.number(server, x),
                    hero == null ? "" : x.state() == Party.State.HOME ? "returns" : hero.duty().kind().id(), hero != null && hero.owner().equals(p.getUUID())));
        }
        return out;
    }

    /** Every civilization the town has met a city of, those that still stand first. */
    private static List<OpenAtlasPayload.Nation> nations(MinecraftServer server, Town t, String dim) {
        RivalCityData data = RivalCityData.get(server);
        List<OpenAtlasPayload.Nation> out = new ArrayList<>(), gone = new ArrayList<>();
        for (Civilization c : Civilizations.all(server)) {
            if (!c.dim().equals(dim)) continue;
            List<RivalCity> met = known(data, c.cities(), t), lost = known(data, c.lost(), t);
            if (met.isEmpty() && lost.isEmpty() || c.members().size() + c.lost().size() < 2) continue;
            Optional<RivalCity> ruler = met.stream().filter(x -> x.id().equals(c.capital())).findFirst();
            RivalCity at = ruler.orElse(met.isEmpty() ? lost.get(0) : met.get(0));
            List<String> lines = WarMap.lines(ruler.map(RivalCity::name).orElse(""), met.stream().filter(x -> !x.id().equals(c.capital())).map(RivalCity::name).toList(),
                    c.members().size() - met.size() - (ruler.isEmpty() ? 1 : 0), lost.stream().map(RivalCity::name).toList(), c.fallen(), c.fallen() ? "" : stand(server, c, met, ruler, t));
            (c.fallen() ? gone : out).add(new OpenAtlasPayload.Nation(c.name(), c.colour(), at.x(), at.z(), lines));
        }
        out.addAll(gone);
        return out;
    }

    static List<RivalCity> known(RivalCityData data, List<UUID> cities, Town t) {
        return cities.stream().filter(id -> Civilizations.knows(data, id, t)).map(data::get).flatMap(Optional::stream).toList();
    }

    private static String stand(MinecraftServer server, Civilization c, List<RivalCity> met, Optional<RivalCity> ruler, Town t) {
        List<String> foes = dev.primordia.neoforge.civ.war.RealmWars.enemies(server, c.capital());
        String war = foes.isEmpty() ? "" : "At war with " + String.join(" and ", foes) + ". ";
        war += dev.primordia.neoforge.civ.war.RealmPacts.ally(server, c.capital()).map(a -> "Its ally is " + dev.primordia.neoforge.civ.war.RealmWars.name(server, a) + ". ").orElse("");
        List<String> partners = TradeAgreements.names(server, dev.primordia.neoforge.civ.war.RealmWars.side(server, c.capital()));
        if (!partners.isEmpty()) war += "It has a trade agreement with " + String.join(" and ", partners) + ". ";
        if (!met.isEmpty()) war += Notify.text("civ.war_map.way." + CityChain.way(server, met.get(0)).id()).getString() + " ";
        return war + toTown(server, c, met, ruler, t);
    }

    private static String toTown(MinecraftServer server, Civilization c, List<RivalCity> met, Optional<RivalCity> ruler, Town t) {
        String agreed = agreed(server, c, met, t);
        if (!agreed.isEmpty()) return agreed;
        return ruler.map(r -> "Its ruler feels " + Reputation.band(RivalCities.relation(server, r, t)).displayName.toLowerCase(java.util.Locale.ROOT) + " to you.").orElse("");
    }

    /** What stands between a civilization and a town, in a sentence, or "": a siege, a pact, a demand, a treaty. */
    static String agreed(MinecraftServer server, Civilization c, List<RivalCity> met, Town t) {
        for (RivalCity x : met) if (Sieges.on(server, x.id()).filter(s -> s.town.equals(t.id())).isPresent()) return "You besiege " + x.name() + ".";
        Optional<RivalCity> against = Dealings.pact(server, c.capital(), t.id());
        if (against.isPresent()) return "It stands with you against " + Civilizations.label(server, against.get()) + ".";
        if (Dealings.demanded(server, c.capital(), t.id()) > 0) return "It demands tribute.";
        if (Dealings.treaty(server, c.capital(), t.id())) return "A treaty stands.";
        if (Demands.named(server, t, c.capital())) return "You named it your enemy.";
        if (Demands.leftBe(server, c.capital(), t.id())) return "It paid you to leave it be.";
        return "";
    }

    /** The sieges and raids that are coming or under way, for the town and the cities it has met. */
    private static List<OpenAtlasPayload.Due> due(MinecraftServer server, Town t, String dim) {
        RivalCityData data = RivalCityData.get(server);
        List<OpenAtlasPayload.Due> out = new ArrayList<>();
        int hx = t.hall().x(), hz = t.hall().z();
        TownRaids.due(server, t).ifPresent(l -> out.add(new OpenAtlasPayload.Due(hx, hz, l)));
        for (Town o : TownSavedData.get(server).all()) {
            if (o.id().equals(t.id()) || !o.hall().dim().equals(dim)) continue;
            if (theirs(server, o.id(), t.id())) out.add(new OpenAtlasPayload.Due(hx, hz, siege(server, t, o)));
            if (theirs(server, t.id(), o.id())) out.add(new OpenAtlasPayload.Due(o.hall().x(), o.hall().z(), siege(server, o, t)));
        }
        for (Sieges.Siege s : Sieges.Data.get(server).all()) {
            Optional<RivalCity> c = data.get(s.city).filter(x -> x.dim().equals(dim) && Civilizations.knows(data, x.id(), t));
            if (c.isEmpty()) continue;
            String by = s.town.equals(t.id()) ? "" : TownSavedData.get(server).get(s.town).map(o -> " By " + o.name() + ".").orElse("");
            out.add(new OpenAtlasPayload.Due(c.get().x(), c.get().z(), Sieges.line(server, s) + by));
        }
        for (UUID id : data.atlas(t.id()))
            data.existing(id, t.id()).map(CityStanding::progress).map(m -> m.get(CityDealings.HIRED)).ifPresent(hired -> hired.forEach((on, paid) -> {
                Optional<RivalCity> by = data.get(id), target = data.get(UUID.fromString(on));
                if (paid > 0 && by.isPresent() && target.isPresent()) out.add(new OpenAtlasPayload.Due(target.get().x(), target.get().z(), by.get().name() + " raids " + target.get().name() + " for you at dawn."));
            }));
        return out;
    }

    private static boolean theirs(MinecraftServer server, UUID attacker, UUID defender) {
        return PlayerSieges.active(server, defender).filter(a -> a.attacker().equals(attacker)).isPresent()
                || PlayerSieges.pending(server, defender).filter(a -> a.attacker().equals(attacker)).isPresent();
    }

    private static String siege(MinecraftServer server, Town of, Town by) {
        return "Siege of " + of.name() + " by " + by.name() + (PlayerSieges.active(server, of.id()).isPresent() ? ": under way." : ": declared, for a dusk to come.");
    }
}
