package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.ConquestRules;
import dev.primordia.core.civ.rival.ConquestRules.Member;
import dev.primordia.core.civ.rival.ConquestRules.Stage;
import dev.primordia.core.civ.rival.ConquestRules.Status;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The towns in the conquest of the world (docs/conquest.md): joining and leaving it, which places nobody may attack, and winning it.
 * What a town entered with is always safe. What it conquered is safe while its players are away, but not for more than a week.
 */
public final class ConquestTowns {
    private ConquestTowns() {}

    /** A town's last time on is written down again once it has grown by this much, in milliseconds. */
    private static final long NOTED = 600_000;

    static void register() {
        WorldClock.every(200, ConquestTowns::tick);
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** What is known of a town that is in it now. */
    public static Optional<Member> member(MinecraftServer server, UUID town) {
        ConquestRules.Conquest c = Conquest.state(server);
        return c.open() ? c.towns().stream().filter(m -> m.in() && m.town().equals(town)).findFirst() : Optional.empty();
    }

    public static boolean in(MinecraftServer server, UUID town) {
        return member(server, town).isPresent();
    }

    /** Whether nobody of a town in it has been on for so long that its conquests are open to everybody. */
    public static boolean gone(MinecraftServer server, UUID town) {
        return member(server, town).filter(m -> m.gone(System.currentTimeMillis())).isPresent() && !on(server, town);
    }

    /** Whether a town that is in it now entered with this place, and still holds it. */
    static boolean entered(MinecraftServer server, UUID place) {
        return RivalActs.holder(server, place).flatMap(t -> member(server, t.id())).filter(m -> m.entered().contains(place)).isPresent();
    }

    private static boolean on(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town).filter(t -> RivalMinds.on(server, t)).isPresent();
    }

    /** Why a town may not attack a place, raid its tribes or win it over, for a player; empty if it may, as far as the conquest goes. */
    public static Optional<Component> refusal(MinecraftServer server, UUID town, UUID place) {
        if (!Conquest.open(server)) return Optional.empty();
        RivalCityData data = RivalCityData.get(server);
        Town holder = RivalActs.holder(server, place).filter(h -> !h.id().equals(town)).orElse(null);
        // A castle belongs to the stage that its lord's city does.
        UUID city = data.get(place).filter(RivalCity::castle).flatMap(c -> data.lord(place)).orElse(place);
        boolean own = data.atlas(town).contains(city);
        boolean stage = holder != null && !in(server, holder.id())
                || TownSavedData.get(server).all().stream().anyMatch(t -> !t.id().equals(town) && !in(server, t.id()) && data.atlas(t.id()).contains(city));
        boolean away = holder != null && in(server, holder.id()) && !on(server, holder.id()) && !gone(server, holder.id());
        return switch (ConquestRules.touch(data.conquest(place), in(server, town), own, stage, holder != null && entered(server, place), away)) {
            case OK -> Optional.empty();
            case NOT_IN -> Optional.of(Notify.text("civ.conquest.no.not_in"));
            case STAGE -> Optional.of(Notify.text("civ.conquest.no.stage"));
            case HOME -> Optional.of(Notify.text("civ.conquest.no.home", holder.name()));
            case AWAY -> Optional.of(Notify.text("civ.conquest.no.away", holder.name(), ConquestRules.AWAY_DAYS));
        };
    }

    // ---- joining ----------------------------------------------------------------------------------------------------

    /** The map was just opened: the town that did is in it, and every town is told. */
    static void opened(MinecraftServer server) {
        ConquestRules.Conquest c = Conquest.state(server);
        Town by = c.by().flatMap(TownSavedData.get(server)::get).orElse(null);
        if (by == null) return;
        enter(server, by);
        server.getPlayerList().broadcastSystemMessage(Notify.text("civ.conquest.opened", by.name(), c.count(false), c.count(true), c.empires().size()), false);
        for (Town t : TownSavedData.get(server).all())
            if (!t.id().equals(by.id())) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.conquest.not_yours");
    }

    /** Why this player can't bring their town into it now, or empty. */
    public static Optional<Component> joinRefusal(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        if (!PrimordiaConfig.get(PrimordiaConfig.CONQUEST) || !Conquest.open(server)) return Optional.of(Notify.text("civ.conquest.no.closed"));
        if (!t.leader().equals(p.getUUID())) return Optional.of(Notify.text("civ.conquest.no.leader"));
        if (in(server, t.id())) return Optional.of(Notify.text("civ.conquest.no.in"));
        if (Voyage.hasPad(server, t.id())) return Optional.of(Notify.text("civ.conquest.no.pad"));
        if (!Spire.raised(server, t.id())) return Optional.of(Notify.text("civ.conquest.no.unfinished"));
        long wait = left(server, t.id()).map(m -> m.again() - WorldClock.day(server)).orElse(0L);
        return wait > 0 ? Optional.of(Notify.text("civ.conquest.no.again", wait)) : Optional.empty();
    }

    private static Optional<Member> left(MinecraftServer server, UUID town) {
        return Conquest.state(server).towns().stream().filter(m -> !m.in() && m.town().equals(town)).findFirst();
    }

    public static boolean join(ServerPlayer p, Town t) {
        if (joinRefusal(p, t).isPresent()) return false;
        enter(p.server, t);
        tell(p.server, "civ.conquest.joined", t.name());
        return true;
    }

    private static void enter(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<UUID> holds = data.places().stream().map(RivalCity::id).filter(id -> !data.conquest(id) && RivalActs.holder(server, id).filter(h -> h.id().equals(t.id())).isPresent()).toList();
        put(server, new Member(t.id(), WorldClock.day(server), holds, -1, -1, System.currentTimeMillis()));
        know(server, t.id());
        RealmWars.sorted(server);
    }

    /** Its cities are on the Atlas of a town that is in it. */
    private static void know(MinecraftServer server, UUID town) {
        RivalCityData data = RivalCityData.get(server);
        List<UUID> known = data.atlas(town);
        for (UUID id : data.conquest()) if (!known.contains(id) && data.get(id).filter(c -> !c.castle()).isPresent()) data.addToAtlas(town, id);
    }

    private static void put(MinecraftServer server, Member m) {
        Conquest.Data.get(server).update(c -> {
            List<Member> all = new ArrayList<>(c.towns().stream().filter(x -> !x.town().equals(m.town())).toList());
            all.add(m);
            return c.joinedBy(all);
        });
    }

    // ---- leaving ----------------------------------------------------------------------------------------------------

    public static Optional<Component> leaveRefusal(ServerPlayer p, Town t) {
        Member m = member(p.server, t.id()).orElse(null);
        if (m == null) return Optional.of(Notify.text("civ.conquest.no.not_in"));
        if (!t.leader().equals(p.getUUID())) return Optional.of(Notify.text("civ.conquest.no.leader"));
        long wait = m.joined() + ConquestRules.STAY_DAYS - WorldClock.day(p.server);
        return wait > 0 ? Optional.of(Notify.text("civ.conquest.no.stay", wait)) : Optional.empty();
    }

    /** The town leaves: it keeps what it entered with and gives back every place it conquered. */
    public static boolean leave(ServerPlayer p, Town t) {
        if (leaveRefusal(p, t).isPresent()) return false;
        leaves(p.server, t);
        return true;
    }

    private static void leaves(MinecraftServer server, Town t) {
        tell(server, "civ.conquest.left", t.name());
        RivalCityData data = RivalCityData.get(server);
        Member m = member(server, t.id()).orElseThrow();
        for (UUID id : List.copyOf(data.conquest())) if (!m.entered().contains(id)) RivalCities.leave(server, id, t.id(), 0, "you left the conquest");
        put(server, m.leaves(WorldClock.day(server)));
        data.offAtlas(t.id(), data.conquest());
        RealmWars.sorted(server);
    }

    // ---- the way to space -------------------------------------------------------------------------------------------

    /** Whether a Launch Pad would take this town out of the conquest: it is in it, and its side hasn't won. */
    private static boolean atStake(MinecraftServer server, Town t) {
        return in(server, t.id()) && Conquest.state(server).winner().filter(w -> TownSides.id(server, w).equals(TownSides.id(server, t.id()))).isEmpty();
    }

    /** What keeps a player from placing their town's Launch Pad now: it takes the town out of the conquest, so the leader alone does it, and is asked twice. */
    public static Optional<Component> padRefusal(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        if (!atStake(server, t)) return Optional.empty();
        if (!t.leader().equals(p.getUUID())) return Optional.of(Notify.text("civ.conquest.no.pad_leader"));
        if (asked(p, PAD)) {
            ASKED.get().remove(p.getUUID());
            return Optional.empty();
        }
        ASKED.get().put(p.getUUID(), new Asked(PAD, p.level().getGameTime()));
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> holds = data.places().stream().filter(c -> RivalActs.holder(server, c.id()).filter(h -> h.id().equals(t.id())).isPresent()).toList();
        long castles = holds.stream().filter(RivalCity::castle).count();
        return Optional.of(Notify.text("civ.conquest.sure_pad", holds.size() - castles, castles, back(server, t)));
    }

    /** How many places a town would give back if it left now. */
    private static long back(MinecraftServer server, Town t) {
        Member m = member(server, t.id()).orElseThrow();
        return RivalCityData.get(server).conquest().stream().filter(id -> !m.entered().contains(id) && RivalActs.holder(server, id).filter(h -> h.id().equals(t.id())).isPresent()).count();
    }

    /** A town's Launch Pad stands: it is out of the conquest, whenever it joined. */
    public static void padPlaced(MinecraftServer server, Town t) {
        if (!atStake(server, t)) return;
        long back = back(server, t);
        leaves(server, t);
        Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.conquest.left_for_space", back);
    }

    /** News for the towns in it, and nobody else. */
    private static void tell(MinecraftServer server, String key, Object... args) {
        for (Member m : Conquest.state(server).towns())
            if (m.in()) TownSavedData.get(server).get(m.town()).ifPresent(t -> Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, key, args));
    }

    // ---- the leader's choice ----------------------------------------------------------------------------------------

    /** The buttons' target on the Towns page: begin the search, open the map, join it and leave it. */
    public static final String ASK = "ask", OPEN = "open", JOIN = "join", LEAVE = "leave";
    /** Asked twice like those, but by placing the Launch Pad. */
    private static final String PAD = "pad";
    /** A second press within this many ticks accepts. */
    private static final int CONFIRM_TICKS = 600;
    /** Days a town may keep a planned map to itself before another may plan its own. */
    private static final int KEEP_DAYS = 3;

    private record Asked(String what, long at) {}

    private static final ServerScoped<Map<UUID, Asked>> ASKED = ServerScoped.perPlayer(HashMap::new); // memory-only: which leader was just asked

    /** One button on the Towns page: what it does, its words, and whether it can be pressed. */
    public record Choice(String what, Component label, Component hint, boolean enabled) {}

    /** What the conquest offers this player's town now. Nothing before its Civilization stage is over. */
    public static Optional<Choice> choice(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        ConquestRules.Conquest c = Conquest.state(server);
        boolean leads = t.leader().equals(p.getUUID()), on = PrimordiaConfig.get(PrimordiaConfig.CONQUEST);
        if (c.open()) {
            if (in(server, t.id())) return Optional.of(button(p, LEAVE, leaveRefusal(p, t)));
            return on && Spire.raised(server, t.id()) ? Optional.of(button(p, JOIN, joinRefusal(p, t))) : Optional.empty();
        }
        if (!on || !Spire.raised(server, t.id())) return Optional.empty();
        Optional<Component> leader = !leads ? Optional.of(Notify.text("civ.conquest.no.leader")) : Voyage.hasPad(server, t.id()) ? Optional.of(Notify.text("civ.conquest.no.pad")) : Optional.empty();
        if (c.stage() == Stage.NONE || free(server, c, t)) return Optional.of(button(p, ASK, leader.or(() -> Conquest.here(server, t) ? Optional.empty() : Optional.of(Notify.text("civ.conquest.no.dimension")))));
        String by = c.by().flatMap(TownSavedData.get(server)::get).map(Town::name).orElse("?");
        if (c.by().filter(t.id()::equals).isEmpty()) return Optional.of(button(p, ASK, Optional.of(Notify.text("civ.conquest.no.theirs", by))));
        if (c.stage() == Stage.PLANNING) return Optional.of(button(p, OPEN, Optional.of(Notify.text("civ.conquest.looking", c.count(false), c.count(true)))));
        return Optional.of(button(p, OPEN, leader.or(() -> c.enough() ? Optional.empty() : Optional.of(Notify.text("civ.conquest.no.room", c.count(false), ConquestRules.LEAST)))));
    }

    private static Choice button(ServerPlayer p, String what, Optional<Component> no) {
        return new Choice(what, Notify.text("civ.conquest." + what + (no.isEmpty() && asked(p, what) ? "_sure" : "")), no.orElseGet(() -> Notify.text("civ.conquest." + what + "_tip")), no.isEmpty());
    }

    /** Whether a map another town planned and never opened may be planned anew by this one. */
    private static boolean free(MinecraftServer server, ConquestRules.Conquest c, Town t) {
        Town by = c.by().flatMap(TownSavedData.get(server)::get).orElse(null);
        return by == null || !by.id().equals(t.id()) && WorldClock.day(server) - c.began() >= KEEP_DAYS || by.id().equals(t.id()) && c.stage() == Stage.READY && !c.enough();
    }

    private static boolean asked(ServerPlayer p, String what) {
        Asked a = ASKED.get().get(p.getUUID());
        return a != null && a.what().equals(what) && p.level().getGameTime() - a.at() <= CONFIRM_TICKS;
    }

    /** The button was pressed. The search begins at once, as nothing comes of it by itself; everything else is asked twice. Returns whether it was done. */
    public static boolean press(ServerPlayer p, String what) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        Choice c = t == null ? null : choice(p, t).orElse(null);
        if (c == null || !c.what().equals(what)) return false;
        if (!c.enabled()) {
            Notify.bar(p, c.hint());
            return false;
        }
        if (what.equals(ASK)) {
            Conquest.dismiss(server);
            if (!Conquest.ask(server, t)) return false;
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.conquest.asked");
            return true;
        }
        if (!asked(p, what)) {
            ASKED.get().put(p.getUUID(), new Asked(what, p.level().getGameTime()));
            ConquestRules.Conquest now = Conquest.state(server);
            Notify.news(p, Notify.Tone.NEWS, "civ.conquest.sure_" + what, now.count(false), now.count(true));
            return false;
        }
        ASKED.get().remove(p.getUUID());
        return switch (what) {
            case OPEN -> {
                boolean open = Conquest.begin(server);
                if (!open) Notify.news(p, Notify.Tone.NOTE, "civ.conquest.no.room", Conquest.state(server).count(false), ConquestRules.LEAST);
                yield open;
            }
            case JOIN -> join(p, t);
            case LEAVE -> leave(p, t);
            default -> false;
        };
    }

    /** The search is over: its town is told what there is room for. */
    static void planned(MinecraftServer server) {
        ConquestRules.Conquest c = Conquest.state(server);
        c.by().flatMap(TownSavedData.get(server)::get).ifPresent(t -> {
            if (c.enough()) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.conquest.ready", c.count(false), c.count(true));
            else Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.conquest.no.room", c.count(false), ConquestRules.LEAST);
        });
    }

    // ---- as it goes -------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        ConquestRules.Conquest c = Conquest.state(server);
        if (!c.open()) return;
        long now = System.currentTimeMillis();
        for (Member m : c.towns()) {
            if (!m.in() || !on(server, m.town())) continue;
            if (now - m.lastOn() > NOTED) put(server, m.on(now));
            know(server, m.town()); // places that were mended since
        }
        if (c.stage() == Stage.OPEN) won(server);
    }

    /** The side that holds every city and castle of the conquest, if one does. */
    static Optional<UUID> winner(MinecraftServer server) {
        UUID side = null;
        Map<UUID, Integer> holds = new LinkedHashMap<>();
        for (ConquestRules.Place p : Conquest.state(server).places()) {
            if (p.status() != Status.STANDS) continue;
            Town t = RivalActs.holder(server, RivalCities.idOf(p.seed())).orElse(null);
            if (t == null || !in(server, t.id())) return Optional.empty();
            UUID of = TownSides.id(server, t.id());
            if (side != null && !side.equals(of)) return Optional.empty();
            side = of;
            holds.merge(t.id(), 1, Integer::sum);
        }
        return holds.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey);
    }

    private static void won(MinecraftServer server) {
        Town t = winner(server).flatMap(TownSavedData.get(server)::get).orElse(null);
        if (t == null) return;
        Conquest.Data.get(server).update(c -> c.wonBy(t.id(), WorldClock.day(server)));
        server.getPlayerList().broadcastSystemMessage(Notify.text("civ.conquest.won", t.name()).withStyle(ChatFormatting.GOLD), false);
        for (UUID id : RivalCities.members(server, t)) {
            ServerPlayer m = server.getPlayerList().getPlayer(id);
            if (m == null) continue;
            m.connection.send(new ClientboundSetTitlesAnimationPacket(10, 80, 20));
            m.connection.send(new ClientboundSetTitleTextPacket(Notify.text("civ.conquest.title").withStyle(ChatFormatting.GOLD)));
            m.connection.send(new ClientboundSetSubtitleTextPacket(Notify.text("civ.conquest.title_of", t.name())));
            ItemStack banner = banner(t);
            if (!m.getInventory().add(banner)) m.drop(banner, false);
        }
    }

    /** What the winners take home: a banner with their town's name. */
    private static ItemStack banner(Town t) {
        ItemStack out = new ItemStack(Items.YELLOW_BANNER);
        out.set(DataComponents.CUSTOM_NAME, Notify.text("civ.conquest.banner", t.name()).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.GOLD)));
        out.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return out;
    }

    /** Whether a town won it, for its title. */
    public static boolean conqueror(MinecraftServer server, UUID town) {
        return Conquest.state(server).winner().filter(town::equals).isPresent();
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    public static void forTestsEnter(MinecraftServer server, Town t) {
        enter(server, t);
    }

    /** As if nobody of a town had been on since then. */
    public static void forTestsLastOn(MinecraftServer server, UUID town, long time) {
        Member m = member(server, town).orElseThrow();
        put(server, new Member(m.town(), m.joined(), m.entered(), m.left(), m.again(), time));
    }

    public static void forTestsJoined(MinecraftServer server, UUID town, long day) {
        Member m = member(server, town).orElseThrow();
        put(server, new Member(m.town(), day, m.entered(), m.left(), m.again(), m.lastOn()));
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}
