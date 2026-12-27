package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Who is changing a vehicle at which pad: one player at a time. Their editor says every second or two that it is still open
 * ({@code Action.EDIT}), and players near by are told who works there and what is on the pad now. Nothing here is trusted:
 * a design from the editor is only shown to others, never built.
 */
final class Benches {
    private Benches() {}

    /** How long a pad stays somebody's once their editor is silent, and how far off others are told of it. */
    private static final int SILENT = 100, NEAR = 32;

    private record Bench(UUID worker, String name, String design, long heard) {}

    /** By Workshop. */
    private static final ServerScoped<Map<GlobalPos, Bench>> benches = ServerScoped.of(HashMap::new); // memory-only: an open screen is never saved

    private static GlobalPos key(ServerPlayer p, BlockPos workshop) {
        return GlobalPos.of(p.level().dimension(), workshop.immutable());
    }

    /** The name of somebody else who works at this pad now. */
    static Optional<String> other(ServerPlayer p, BlockPos workshop) {
        return Optional.ofNullable(benches.get().get(key(p, workshop))).filter(b -> !b.worker().equals(p.getUUID()) && p.server.getTickCount() - b.heard() <= SILENT).map(Bench::name);
    }

    /** A player's editor is open at this pad, with a design on it, or "" for the same as before. One who comes second is told who was first. */
    static void work(ServerPlayer p, BlockPos workshop, String design) {
        GlobalPos key = key(p, workshop);
        Bench b = benches.get().get(key);
        if (other(p, workshop).isPresent()) {
            Net.send(p, new WorkshopPayloads.Bench(workshop, b.name(), b.design()));
            return;
        }
        boolean same = b != null && b.worker().equals(p.getUUID()) && (design.isEmpty() || design.equals(b.design()));
        Bench now = new Bench(p.getUUID(), p.getGameProfile().getName(), same ? b.design() : design, p.server.getTickCount());
        benches.get().put(key, now);
        if (!same) tell(p.server, key, now.worker(), now.name(), now.design());
    }

    static void leave(ServerPlayer p, BlockPos workshop) {
        GlobalPos key = key(p, workshop);
        Bench b = benches.get().get(key);
        if (b == null || !b.worker().equals(p.getUUID())) return;
        benches.get().remove(key);
        tell(p.server, key, b.worker(), "", "");
    }

    /** Those who went without a word are gone. */
    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0 || benches.get().isEmpty()) return;
        benches.get().entrySet().removeIf(e -> {
            if (server.getTickCount() - e.getValue().heard() <= SILENT) return false;
            tell(server, e.getKey(), e.getValue().worker(), "", "");
            return true;
        });
    }

    private static void tell(MinecraftServer server, GlobalPos at, UUID but, String name, String design) {
        ServerLevel level = server.getLevel(at.dimension());
        if (level == null) return;
        for (ServerPlayer p : level.players())
            if (!p.getUUID().equals(but) && p.distanceToSqr(at.pos().getCenter()) <= NEAR * NEAR) Net.send(p, new WorkshopPayloads.Bench(at.pos(), name, design));
    }
}
