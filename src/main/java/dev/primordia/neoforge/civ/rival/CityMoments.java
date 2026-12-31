package dev.primordia.neoforge.civ.rival;

import dev.primordia.api.event.CityEvent;
import dev.primordia.core.civ.Anthem;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.Dress;
import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.LightRing;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Anthems;
import dev.primordia.neoforge.civ.TownLooks;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.CityMomentPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tells players who are there that a city has changed hands, so that they see it happen (docs/city-moments.md). It only looks on: the city is
 * won or lost, and saved, before anything here is sent, and nothing a player does with the scene changes that. Cities that join a town in the
 * same tick, as a last act's do, make one scene and not one each.
 */
public final class CityMoments {
    private CityMoments() {}

    /** How near a member has to be to see it. */
    public static final double NEAR = 64;
    /** Ticks a player's game may wait for a quiet moment to begin, and what a scene takes with some to spare. */
    private static final int WAITS = 20 * 20 + 40;

    private record Offer(long until, int takes) {}

    /** @param quiet whether the end of the stage is shown instead of it */
    private record Won(UUID town, UUID city, Bar way, String was, boolean quiet) {}

    private record Lost(UUID city, UUID town, UUID by, Bar way, String was) {}

    private static final class State {
        final List<Won> won = new ArrayList<>();
        final List<Lost> lost = new ArrayList<>();
        /** The scene each player may begin, and until when nothing hurts them. */
        final Map<UUID, Offer> offered = new HashMap<>();
        final Map<UUID, Long> safe = new HashMap<>();
        int scenes, falls; // sent in all, for tests
    }

    private static final ServerScoped<State> STATE = ServerScoped.of(State::new); // memory-only: seconds long

    static void register() {
        NeoForge.EVENT_BUS.addListener((CityEvent.Joined e) -> joined(e.getServer(), e.getCity(), e.getTown(), e.kind));
        NeoForge.EVENT_BUS.addListener((CityEvent.Left e) -> {
            if (e.takenBy != null && !e.bar.isEmpty()) lost(e.getServer(), e.getCity(), e.getTown(), e.takenBy, Bar.valueOf(e.bar)); // one that rebelled or was let go is nobody's prize
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (LivingIncomingDamageEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
            if (safe(p)) e.setCanceled(true);
        });
        WorldClock.every(1, CityMoments::tick);
    }

    private static void joined(MinecraftServer server, UUID city, UUID town, String kind) {
        Bar way = HeldKind.byId(kind).flatMap(Bar::of).orElse(null); // one that came with its neighbours, or by charter, has no scene
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        if (way == null || c == null || c.castle()) return;
        STATE.get().won.add(new Won(town, city, way, level(server, c).map(l -> flies(l, c)).orElse(""), false));
    }

    /**
     * The cities this town has won in this tick have no scene of their own, because its stage ends with them ({@link dev.primordia.neoforge.civ.Endings}).
     * Whoever lost one still sees it fall.
     * @return the dye each of them flew
     */
    public static Map<UUID, String> quiet(UUID town) {
        Map<UUID, String> out = new HashMap<>();
        STATE.get().won.replaceAll(w -> {
            if (!w.town.equals(town)) return w;
            out.put(w.city, w.was);
            return new Won(w.town, w.city, w.way, w.was, true);
        });
        return out;
    }

    private static void tick(MinecraftServer server) {
        State s = STATE.get();
        List<Won> won = List.copyOf(s.won);
        List<Lost> lost = List.copyOf(s.lost);
        s.won.clear();
        s.lost.clear();
        if (!won.isEmpty()) {
            won.stream().filter(w -> !w.quiet).map(Won::town).distinct().forEach(t -> show(server, t, won.stream().filter(w -> !w.quiet && w.town.equals(t)).toList()));
        }
        for (Lost l : lost) falls(server, l, won);
        long now = WorldClock.now(server);
        s.offered.values().removeIf(o -> now > o.until);
        s.safe.values().removeIf(until -> now > until);
    }

    // ---- won ----------------------------------------------------------------------------------------------------------------

    /** Each member sees the city they are in. After a last act, one who is in none of them sees the light go out over the land. */
    private static void show(MinecraftServer server, UUID town, List<Won> won) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (t == null) return;
        boolean many = won.size() > 1;
        List<ServerPlayer> members = RivalCities.members(server, t).stream().map(server.getPlayerList()::getPlayer).filter(p -> p != null && p.isAlive() && !p.isSpectator()).toList();
        Map<ServerPlayer, Won> sees = new HashMap<>();
        for (ServerPlayer p : members)
            won.stream().filter(w -> away(server, w.city, p) <= NEAR).min(Comparator.comparingDouble(w -> away(server, w.city, p))).ifPresent(w -> sees.put(p, w));
        for (Won w : won) {
            RivalCity c = RivalCityData.get(server).get(w.city).orElse(null);
            List<ServerPlayer> there = sees.entrySet().stream().filter(e -> e.getValue() == w).map(Map.Entry::getKey).sorted(Comparator.comparingDouble(p -> away(server, w.city, p))).toList();
            if (c == null || there.isEmpty()) continue;
            CityMomentPayload m = scene(server, t, c, w, many, there);
            for (ServerPlayer p : there) {
                offer(p, CityBeats.LENGTH);
                STATE.get().scenes++;
                Net.send(p, m);
            }
        }
        if (many) for (ServerPlayer p : members) if (!sees.containsKey(p))
            Net.send(p, new CityMomentPayload(CityMomentPayload.ALL, LightRing.Light.of(won.get(0).way).ordinal(), p.getBlockX(), p.getBlockY() - 1, p.getBlockZ(), (float) NEAR, true, "", t.name(), "", "", -1,
                    t.id(), tune(server, t), List.of(), List.of(), 0));
    }

    private static CityMomentPayload scene(MinecraftServer server, Town t, RivalCity c, Won w, boolean many, List<ServerPlayer> there) {
        List<Genome> heroes = there.stream().map(Forms::genome).flatMap(Optional::stream).limit(CityMomentPayload.MOST).toList();
        List<Genome> people = SpeciesRegistry.get(server).find(c.species()).map(s -> s.body()).stream().toList();
        String now = PrimordiaConfig.get(PrimordiaConfig.TOWN_LOOKS) ? TownLooks.now(server, t).colour() : w.was;
        return new CityMomentPayload(CityMomentPayload.WON, LightRing.Light.of(w.way).ordinal(), c.x(), c.y(), c.z(), far(c), many, c.name(), t.name(), w.was, now, rgb(now),
                t.id(), tune(server, t), heroes, people, Dress.pack(Dress.Job.RULER, c.colour(), Civilizations.look(server, c.id())));
    }

    // ---- lost ---------------------------------------------------------------------------------------------------------------

    /**
     * The nation {@code by}, a town or a rival civilization, has taken a city of the town's: the light runs through its streets, and their colour
     * goes up behind it. Everyone who is there sees it and keeps the controls, but for those who took it, who see that they won.
     */
    public static void lost(MinecraftServer server, UUID city, UUID town, UUID by, Bar way) {
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        if (c == null || !c.placed() || c.castle()) return;
        level(server, c).ifPresent(l -> STATE.get().lost.add(new Lost(city, town, by, way, flies(l, c))));
    }

    /** At the end of the tick, when whoever took it has it. */
    private static void falls(MinecraftServer server, Lost l, List<Won> won) {
        RivalCity c = RivalCityData.get(server).get(l.city).orElse(null);
        Town t = TownSavedData.get(server).get(l.town).orElse(null);
        ServerLevel level = c == null || !c.placed() ? null : level(server, c).orElse(null);
        if (t == null || level == null) return;
        String now = PrimordiaConfig.get(PrimordiaConfig.TOWN_LOOKS) ? TownSavedData.get(server).get(l.by).map(h -> TownLooks.now(server, h).colour())
                .orElseGet(() -> CityKit.nearestColour(Civilizations.all(server).stream().filter(n -> n.id().equals(l.by)).findFirst().map(n -> n.colour()).orElseGet(() -> Civilizations.colour(server, c)))) : l.was;
        CityMomentPayload m = new CityMomentPayload(CityMomentPayload.LOST, LightRing.Light.of(l.way).ordinal(), c.x(), c.y(), c.z(), far(c), false, c.name(), t.name(), l.was, now, rgb(now),
                t.id(), tune(server, t), List.of(), List.of(), 0);
        List<UUID> winners = won.stream().filter(w -> w.city.equals(l.city) && !w.town.equals(l.town)).flatMap(w -> TownSavedData.get(server).get(w.town).stream()).flatMap(w -> RivalCities.members(server, w).stream()).toList();
        for (ServerPlayer p : level.players()) if (away(server, l.city, p) <= NEAR + 32 && !winners.contains(p.getUUID())) {
            STATE.get().falls++;
            Net.send(p, m);
        }
    }

    // ---- who watches --------------------------------------------------------------------------------------------------------

    /** A scene of so many seconds is sent to this player: once it begins nothing hurts them for that long. The space stage's use it too. */
    public static void offer(ServerPlayer p, double seconds) {
        STATE.get().offered.put(p.getUUID(), new Offer(WorldClock.now(p.server) + WAITS, (int) (seconds * 20) + 20));
    }

    /** A player's game says that its scene begins, or is over. */
    public static void watches(ServerPlayer p, boolean on) {
        State s = STATE.get();
        if (!on) {
            s.safe.remove(p.getUUID());
            return;
        }
        Offer o = s.offered.remove(p.getUUID());
        if (o != null) s.safe.put(p.getUUID(), WorldClock.now(p.server) + o.takes);
    }

    /** Whether nothing hurts this player, because their screen shows a scene. */
    public static boolean safe(ServerPlayer p) { return STATE.get().safe.getOrDefault(p.getUUID(), -1L) >= WorldClock.now(p.server); }

    /** For tests: whether one was offered to this player and not begun yet. */
    public static boolean forTestsOffered(ServerPlayer p) { return STATE.get().offered.containsKey(p.getUUID()); }

    public static int forTestsScenes() { return STATE.get().scenes; }

    public static int forTestsFalls() { return STATE.get().falls; }

    // ---- of a city ----------------------------------------------------------------------------------------------------------

    private static double away(MinecraftServer server, UUID city, ServerPlayer p) {
        return RivalCityData.get(server).get(city).filter(c -> c.placed() && c.dim().equals(p.level().dimension().location().toString()))
                .map(c -> Math.hypot(p.getX() - c.x() - 0.5, p.getZ() - c.z() - 0.5)).orElse(Double.MAX_VALUE);
    }

    public static float far(RivalCity c) { return Math.clamp(c.reach() + 6, 40, 70); }

    private static String tune(MinecraftServer server, Town t) { return Anthems.on() ? Anthems.of(server, t.id()).map(Anthem::encode).orElse("") : ""; }

    /** The dye a city's banners are in now. */
    private static String flies(ServerLevel level, RivalCity c) { return c.placed() ? TownForms.kit(CityLooks.pieces(level, c).get(0)).hi() : ""; }

    private static int rgb(String dye) {
        net.minecraft.world.item.DyeColor d = net.minecraft.world.item.DyeColor.byName(dye, null);
        return d == null ? -1 : d.getTextureDiffuseColor() & 0xFFFFFF;
    }

    private static Optional<ServerLevel> level(MinecraftServer server, RivalCity c) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(c.dim())) return Optional.of(l);
        return Optional.empty();
    }
}
