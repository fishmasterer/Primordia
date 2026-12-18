package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CivGuide;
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
 * their moment comes, and a journal mark keeps them from coming back.
 */
public final class CivHints {
    private CivHints() {}

    /** Ticks between two hints: the longest a toast stays, and a second more, so one never replaces another unread. */
    public static final int GAP_TICKS = (int) (dev.primordia.core.text.Notice.MAX_MS / 50) + 20;

    private static final ServerScoped<Map<UUID, Deque<Notify.Toast>>> waiting = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: hints not yet shown; a hint lost to a restart is still in the Journal's guide
    private static final ServerScoped<Map<UUID, Long>> nextAt = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: when the next hint may show

    public static void register() {
        NeoForge.EVENT_BUS.addListener(CivHints::tick);
    }

    /**
     * Adds a hint to the player's line: a toast titled {@code civ.hints.<id>.title} with the message {@code key}
     * under it and {@code icon} beside it. It shows when the ones before it have had their time.
     */
    public static void queue(ServerPlayer p, String id, net.minecraft.world.level.ItemLike icon, String key, Object... args) {
        waiting.get().computeIfAbsent(p.getUUID(), k -> new ArrayDeque<>())
                .add(Notify.Toast.of("civ.guide").title("civ.hints." + id + ".title").detail(Notify.text(key, args)).icon(icon));
    }

    /** How many hints wait for this player (game tests). */
    public static int waiting(ServerPlayer p) {
        Deque<Notify.Toast> q = waiting.get().get(p.getUUID());
        return q == null ? 0 : q.size();
    }

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isSpectator() || !p.isAlive()) return;
        if (p.tickCount % 20 != 0) return;
        if (p.tickCount % 100 == 0) check(p);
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

    private static net.minecraft.world.level.ItemLike icon(CivGuide.Hint h) {
        return switch (h) {
            case BUILD -> TownBuildings.TOWN_BLUEPRINT.get();
            case WEALTH -> net.minecraft.world.item.Items.EMERALD;
            case CHEER -> Cheer.CHEER.get();
            case EXPLORE, WAYS, LOYALTY -> dev.primordia.neoforge.civ.rival.Atlas.stack().getItem();
            case WON -> net.minecraft.world.item.Items.WHITE_BANNER;
            case SPIRE -> Spire.SPIRE_STONE_ITEM.get();
        };
    }

    /** Cleared between game tests. */
    public static void reset() {
        waiting.get().clear();
        nextAt.get().clear();
    }
}
