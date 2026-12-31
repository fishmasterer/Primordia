package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CivGuide;
import dev.primordia.core.civ.CivTopics;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Civilization stage's hints, one at a time. Founding used to send five lines to the action bar in the same tick,
 * so only the last was ever read (playtest, Dec 2026). Each hint is now a toast with a short title and the item it
 * is about, never a chat line; they wait in a line and show {@link #GAP_TICKS} apart, and the Journal's News page
 * keeps them. The one-off hints of {@link CivGuide#hints} are told the first time
 * their moment comes, and a journal mark keeps them from coming back. The larger systems ({@link CivTopics}) come after
 * these, one at a time: the next waits until the player has opened the page of the one before or done what it is about, and none but a
 * fight comes while an introduction to the first city ({@link CivLessons}) is open.
 */
public final class CivHints {
    private CivHints() {}

    /** Ticks between two hints: the longest a toast stays, and a second more, so one never replaces another unread. */
    public static final int GAP_TICKS = (int) (dev.primordia.core.text.Notice.MAX_MS / 50) + 20;

    private static final ServerScoped<Map<UUID, Deque<Notify.Toast>>> waiting = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: hints not yet shown; a hint lost to a restart is still in the Journal's guide
    private static final ServerScoped<Map<UUID, Long>> nextAt = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: when the next hint may show

    public static void register() {
        NeoForge.EVENT_BUS.addListener(CivHints::tick);
        NeoForge.EVENT_BUS.addListener(CivHints::boarded);
    }

    /**
     * Adds a hint to the player's line: a toast titled {@code civ.hints.<id>.title} with the message {@code key}
     * under it and {@code icon} beside it. It shows when the ones before it have had their time.
     */
    public static void queue(ServerPlayer p, String id, net.minecraft.world.level.ItemLike icon, String key, Object... args) {
        queue(p, Notify.text("civ.hints." + id + ".title"), icon, Notify.text(key, args));
    }

    /** The same with words of its own. */
    static void queue(ServerPlayer p, net.minecraft.network.chat.Component title, net.minecraft.world.level.ItemLike icon, net.minecraft.network.chat.Component says) {
        waiting.get().computeIfAbsent(p.getUUID(), k -> new ArrayDeque<>()).add(Notify.Toast.of("civ.guide").title(title).detail(says).icon(icon));
    }

    /** How many hints wait for this player (game tests). */
    public static int waiting(ServerPlayer p) {
        Deque<Notify.Toast> q = waiting.get().get(p.getUUID());
        return q == null ? 0 : q.size();
    }

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isSpectator() || !p.isAlive()) return;
        if (p.tickCount % 20 != 0) return;
        if (p.tickCount % 100 == 0) {
            check(p);
            topic(p);
        }
        showNext(p);
    }

    /** Shows the next waiting hint if the last one has had its time. Public for game tests. */
    public static boolean showNext(ServerPlayer p) {
        Deque<Notify.Toast> q = waiting.get().get(p.getUUID());
        if (q == null || q.isEmpty()) return false;
        long now = p.level().getGameTime();
        if (now < nextAt.get().getOrDefault(p.getUUID(), 0L)) return false;
        nextAt.get().put(p.getUUID(), now + GAP_TICKS);
        q.poll().send(p);
        return true;
    }

    /** The first time guards climb on one of the town's vehicles: why it happened, to each of its players who is here. The war's own line says it every time. */
    private static void boarded(dev.primordia.api.event.VehicleEvent.Boarded e) {
        var server = e.getVehicle().getServer();
        if (server == null || e.getTown() == null) return;
        TownSavedData.get(server).get(e.getTown()).ifPresent(t -> {
            for (UUID m : dev.primordia.neoforge.civ.rival.RivalCities.members(server, t)) {
                ServerPlayer p = server.getPlayerList().getPlayer(m);
                if (p == null || Journals.get(p).hasLearned(BOARDED)) continue;
                Journals.update(p, j -> j.learn(BOARDED));
                queue(p, "boarded", net.minecraft.world.item.Items.SHIELD, "civ.hints.boarded", dev.primordia.core.civ.war.MachineTuning.now().escort());
            }
        });
    }

    /** The journal's mark for it. */
    public static final String BOARDED = "hint:civ_boarded";

    /** Queues every one-off hint whose moment has come and that this leader hasn't been told. Public for game tests. */
    public static void check(ServerPlayer p) {
        if (!dev.primordia.core.stage.Stage.CIVILIZATION.equals(dev.primordia.neoforge.stage.Stages.current(p))) return;
        var town = Towns.ledBy(p);
        if (town.isEmpty()) return;
        var state = Towns.guide(p.server, town.get().id());
        if (state.isEmpty()) return;
        var journal = Journals.get(p);
        for (CivGuide.Hint h : CivGuide.hints(state.get())) {
            if (journal.hasLearned(h.mark())) continue;
            Journals.update(p, j -> j.learn(h.mark()));
            queue(p, h.id, icon(h), "civ.hints." + h.id);
        }
    }

    /** Brings in the next of the town's systems for this member once they are done with the last. */
    private static void topic(ServerPlayer p) {
        if (waiting(p) == 0 && dev.primordia.core.stage.Stage.CIVILIZATION.equals(dev.primordia.neoforge.stage.Stages.current(p))) introduce(p);
    }

    /** The system this player was told of and hasn't got to yet: its page is unread and its moment still holds. */
    static java.util.Optional<CivTopics> waits(ServerPlayer p, dev.primordia.core.civ.Town town) {
        var extras = Journals.get(p).extras();
        if (extras.unreadOf("page:") == 0) return java.util.Optional.empty();
        return CivTopics.waits(facts(p.server, town), page -> extras.isUnread(CivTopics.key(page)));
    }

    /**
     * Queues the next system whose moment has come and marks its Journal page as met and new. False if there is none, or if the one before
     * still waits for the player. Public for game tests.
     */
    public static boolean introduce(ServerPlayer p) {
        var journal = Journals.get(p);
        if (CivTopics.pages().stream().allMatch(page -> journal.hasLearned("page:" + page))) return false;
        var town = Towns.teamTown(p);
        if (town.isEmpty()) return false;
        boolean busy = CivLessons.open(p).isPresent() || waits(p, town.get()).isPresent();
        var next = CivTopics.next(facts(p.server, town.get()), page -> journal.hasLearned("page:" + page), busy);
        if (next.isEmpty()) return false;
        CivTopics t = next.get();
        Journals.update(p, j -> j.learn("page:" + t.page).withExtras(j.extras().markUnread(CivTopics.key(t.page))));
        queue(p, t.page, icon(t), "civ.hints." + t.page);
        return true;
    }

    private static CivTopics.Facts facts(net.minecraft.server.MinecraftServer server, dev.primordia.core.civ.Town town) {
        UUID id = town.id();
        int standing = (int) TownSavedData.get(server).buildings(id).stream().filter(b -> b.done() && !b.kind().civic()).count();
        var cities = Towns.guide(server, id).map(CivGuide.State::cities).orElse(java.util.List.of());
        return new CivTopics.Facts(town.level(), standing, Homes.of(server, id).stream().anyMatch(h -> h.living().isEmpty()),
                (int) cities.stream().filter(CivGuide.City::met).count(), cities.stream().anyMatch(CivGuide.City::routeOpen),
                dev.primordia.neoforge.civ.war.TownRaids.due(server, town).isPresent() || cities.stream().anyMatch(CivGuide.City::siege), !Crews.of(server, id).leaders().isEmpty(),
                TownSavedData.get(server).buildings(id).stream().anyMatch(b -> b.done() && b.kind() == dev.primordia.core.civ.TownBuilding.BARRACKS),
                dev.primordia.neoforge.civ.war.Garrisons.ready(server, id) > 0, canDemand(server, town), dev.primordia.neoforge.civ.rival.RivalCities.members(server, town).size(), Towns.size(server, town), machines(server, town), camp(server, town));
    }

    /** Whether war vehicles have something to do: a city is held, a Workshop stands and a city with a wall is met. */
    private static boolean machines(net.minecraft.server.MinecraftServer server, dev.primordia.core.civ.Town town) {
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        return data.held(town.id()) > 0 && TownSavedData.get(server).buildings(town.id()).stream().anyMatch(b -> b.done() && b.kind() == dev.primordia.core.civ.TownBuilding.WORKSHOP)
                && data.atlas(town.id()).stream().filter(c -> data.existing(c, town.id()).filter(s -> s.met()).isPresent()).flatMap(c -> data.get(c).stream()).anyMatch(c -> walled(server, c));
    }

    /** Whether it besieges a city with a wall. */
    private static boolean camp(net.minecraft.server.MinecraftServer server, dev.primordia.core.civ.Town town) {
        return dev.primordia.neoforge.civ.war.Sieges.Data.get(server).all().stream().filter(s -> s.town.equals(town.id()))
                .flatMap(s -> dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(s.city).stream()).anyMatch(c -> walled(server, c));
    }

    private static boolean walled(net.minecraft.server.MinecraftServer server, dev.primordia.core.civ.rival.RivalCity c) {
        return dev.primordia.neoforge.civ.rival.RivalCityWorld.wall(server, c) != dev.primordia.core.civ.rival.RivalCityLayout.Wall.NONE;
    }

    /** Whether the town could demand tribute of some city it has met. */
    private static boolean canDemand(net.minecraft.server.MinecraftServer server, dev.primordia.core.civ.Town town) {
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        return data.atlas(town.id()).stream().filter(c -> data.existing(c, town.id()).filter(s -> s.met()).isPresent())
                .flatMap(c -> data.get(c).stream()).anyMatch(c -> dev.primordia.neoforge.civ.rival.Demands.canDemand(server, c, town));
    }

    private static net.minecraft.world.level.ItemLike icon(CivTopics t) {
        return switch (t) {
            case CREWS -> net.minecraft.world.item.Items.IRON_PICKAXE;
            case CITY_SHEET -> dev.primordia.neoforge.civ.rival.Atlas.stack().getItem();
            case CITY_PRICES -> net.minecraft.world.item.Items.CHEST;
            case CIVILIZATIONS -> net.minecraft.world.item.Items.WHITE_BANNER;
            case WAR_MAP -> net.minecraft.world.item.Items.IRON_SWORD;
            case TOWNSFOLK -> net.minecraft.world.item.Items.WHITE_BED;
            case PLANNER, WARDS -> TownBuildings.TOWN_BLUEPRINT.get();
            case CREW_GOALS -> net.minecraft.world.item.Items.CLOCK;
            case SQUADS -> net.minecraft.world.item.Items.SHIELD;
            case SIEGE_VEHICLES -> net.minecraft.world.item.Items.IRON_AXE;
            case MARCH -> net.minecraft.world.item.Items.RED_BANNER;
            case MEETING -> net.minecraft.world.item.Items.GOAT_HORN;
            case HIDEOUTS -> net.minecraft.world.item.Items.CAMPFIRE;
            case SQUAD_UPGRADES -> net.minecraft.world.item.Items.ANVIL;
            case DEMANDS -> net.minecraft.world.item.Items.EMERALD;
            case OFFICES -> net.minecraft.world.item.Items.WRITABLE_BOOK;
            case GREAT_CITY -> Primordia.TOWN_HALL_ITEM.get();
        };
    }

    private static net.minecraft.world.level.ItemLike icon(CivGuide.Hint h) {
        return switch (h) {
            case WON -> net.minecraft.world.item.Items.WHITE_BANNER;
            case SPIRE -> Spire.SPIRE_STONE_ITEM.get();
        };
    }

    /** Cleared between game tests. */
    public static void reset() {
        waiting.get().clear();
        nextAt.get().clear();
        CivLessons.reset();
    }
}
