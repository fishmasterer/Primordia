package dev.primordia.neoforge.util;

import dev.primordia.core.util.Scoped;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.function.Supplier;

/**
 * Server-side state that lives as long as the running server, and no longer: the one place for what used to be a
 * static map, set or list in a server class. Made lazily for each {@code MinecraftServer}, dropped on
 * {@link ServerStoppedEvent}, so a second world opened in the same game starts empty. The {@link #perPlayer} variant
 * (a map keyed by player id, or a set of them) also drops a player's entry when they log out.
 *
 * <pre>
 *   private static final ServerScoped&lt;Map&lt;UUID, Raid&gt;&gt; active = ServerScoped.of(HashMap::new);
 *   ...
 *   active.get().put(id, raid);
 * </pre>
 *
 * Each field says in a comment whether it is memory-only by design or should be saved. A build check
 * ({@code FoundationTests.noStaticServerState}) fails if a server class gains a static mutable collection outside one.
 */
public final class ServerScoped<T> {
    private final Scoped<T> scoped;

    private ServerScoped(Scoped<T> scoped) {
        this.scoped = scoped;
    }

    public static <T> ServerScoped<T> of(Supplier<T> fresh) {
        return new ServerScoped<>(Scoped.of(fresh));
    }

    public static <T> ServerScoped<T> perPlayer(Supplier<T> fresh) {
        return new ServerScoped<>(Scoped.perPlayer(fresh));
    }

    /** The value for the running server (a single shared one where no server runs, as on a remote client). */
    public T get() {
        return scoped.get(ServerLifecycleHooks.getCurrentServer());
    }

    public boolean isEmpty() {
        return scoped.isEmpty();
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> Scoped.stopped());
        // Last, so other logout handlers still see the player's entries (a Spawnling's mate is found and sent away).
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
                (PlayerEvent.PlayerLoggedOutEvent e) -> Scoped.left(e.getEntity().getUUID()));
    }
}
