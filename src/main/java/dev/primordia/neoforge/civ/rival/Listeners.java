package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A city's chief stands still and looks at whoever talks to them. The server isn't told when a screen closes, but nobody walks with one
 * open: the chief listens until the player has moved off, and for {@link #MOST} at the longest. Without this they strolled out of earshot
 * ({@link CityTalk#REACH}) in the middle of a bargain, and the offer was never heard (playtest 28 Dec).
 */
final class Listeners {
    private Listeners() {}

    /** How far a player may drift, as in water, and still be talking; and how long a chief waits for somebody who says nothing, in ticks. */
    private static final double DRIFT = 3;
    private static final int MOST = 20 * 60 * 10;

    private record Talk(ServerLevel level, int listener, Vec3 at, long until) {}

    private static final ServerScoped<Map<UUID, Talk>> talks = ServerScoped.perPlayer(HashMap::new); // memory-only: a screen that is open

    static void register() {
        WorldClock.every(1, Listeners::tick);
    }

    /** A page of this chief's opened for a player. */
    static void listen(ServerPlayer p, Entity chief) {
        if (chief instanceof Mob) talks.get().put(p.getUUID(), new Talk(p.serverLevel(), chief.getId(), p.position(), WorldClock.now(p.server) + MOST));
    }

    /** Whether somebody is talking to them now. */
    static boolean listens(Entity e) {
        return talks.get().values().stream().anyMatch(t -> t.listener == e.getId() && t.level == e.level());
    }

    private static void tick(MinecraftServer server) {
        if (talks.get().isEmpty()) return;
        long now = WorldClock.now(server);
        talks.get().entrySet().removeIf(x -> {
            Talk t = x.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(x.getKey());
            if (p == null || !p.isAlive() || p.level() != t.level || now >= t.until || p.position().distanceTo(t.at) > DRIFT) return true;
            if (!(t.level.getEntity(t.listener) instanceof Mob m) || !m.isAlive() || Sieges.onDuty(m)) return true;
            m.getNavigation().stop();
            m.getLookControl().setLookAt(p);
            return false;
        });
    }
}
