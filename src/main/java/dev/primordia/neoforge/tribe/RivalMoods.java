package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.RivalMoodsPayload;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Tells a player near a rival's Totem how that rival feels about their team's tribe, so the mark over it is right. */
public final class RivalMoods {
    private RivalMoods() {}

    /** Blocks from a rival's Totem within which its mark shows. */
    public static final int RANGE = 48;
    private static final ServerScoped<Map<UUID, RivalMoodsPayload>> last = ServerScoped.perPlayer(() -> new ConcurrentHashMap<>()); // memory-only: the last marks sent, so only changes are sent

    static void register() {
        WorldClock.everyPlayer(20, RivalMoods::sync);
    }

    private static void sync(ServerPlayer p) {
        RivalMoodsPayload now = build(p);
        RivalMoodsPayload before = last.get().get(p.getUUID()); // null after a login, respawn or dimension change: always send
        if (now.equals(before)) return;
        last.get().put(p.getUUID(), now);
        if (p.connection.hasChannel(now)) PacketDistributor.sendToPlayer(p, now);
    }

    /**
     * The marks {@code p} should see now: the mood of each rival their team's tribe faces, and over anyone else's
     * rival, whose it is and how the two get on.
     */
    public static RivalMoodsPayload build(ServerPlayer p) {
        Optional<Tribe> tribe = Tribes.teamTribe(p);
        List<RivalMoodsPayload.Mark> out = new ArrayList<>();
        String dim = p.level().dimension().location().toString();
        for (RivalTribe r : RivalSavedData.get(p.server).all()) {
            BlockPos at = new BlockPos(r.camp().x(), r.camp().y(), r.camp().z());
            if (!r.placed() || !r.totemStanding() || !r.camp().dim().equals(dim) || at.distSqr(p.blockPosition()) > (double) RANGE * RANGE) continue;
            if (out.size() >= RivalMoodsPayload.MAX) break;
            if (tribe.isPresent() && tribe.get().id().equals(r.tribe()))
                out.add(new RivalMoodsPayload.Mark(at, RivalRules.mood(Rivals.meter(p.server, r)), r.won()));
            else if (Rivals.keptOut(p, r)) {
                String owner = Rivals.ownerName(p.server, r);
                out.add(new RivalMoodsPayload.Mark(at, RivalRules.mood(Rivals.meter(p.server, r)), Rivals.sidesWith(p.server, r), owner.isEmpty() ? RivalMoodsPayload.Mark.SOMEONE : owner));
            }
        }
        return out.isEmpty() ? RivalMoodsPayload.EMPTY : new RivalMoodsPayload(List.copyOf(out));
    }
}
