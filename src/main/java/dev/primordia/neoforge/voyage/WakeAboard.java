package dev.primordia.neoforge.voyage;

import dev.primordia.core.claim.Relation;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Who dies near a ship with Quarters that is theirs to board, or inside it, wakes up beside its Ship's Nest and not at their Nest or
 * Landing Beacon. It sets no place to wake up: the next death is looked at anew. It is no way back into a fight with people: not
 * after another player or a creature of theirs killed them, and not from land of somebody they are no friend of.
 */
public final class WakeAboard {
    private WakeAboard() {}

    /** How far from a ship's hull a death still counts as near it, in blocks. */
    static final int NEAR = 96;

    /** The ship each will wake in, by its body. */
    private static final ServerScoped<Map<UUID, UUID>> ships = ServerScoped.of(HashMap::new); // memory-only: until the respawn; without it they wake where they always did

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) died(p, e.getSource());
        });
        // After the Landing Beacon and the Deep have had their say: this is nearer than either.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, (PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !e.isEndConquered()) wake(p);
        });
    }

    private static void died(ServerPlayer p, DamageSource by) {
        ships.get().remove(p.getUUID());
        if (byPlayer(p, by.getEntity()) || byPlayer(p, p.getKillCredit())) return;
        ship(p).ifPresent(s -> ships.get().put(p.getUUID(), s.getUUID()));
    }

    private static boolean byPlayer(ServerPlayer p, Entity by) {
        if (by instanceof OwnableEntity o && o.getOwnerUUID() != null) return !o.getOwnerUUID().equals(p.getUUID());
        return by instanceof Player && by != p;
    }

    /** The ship someone who dies here and now wakes in: the one round them, else the nearest that is nearer than their own place to wake up. */
    private static Optional<ShipEntity> ship(ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        if (plot > 0) return Interiors.shipAt(p.server, plot).filter(s -> takes(p, s));
        ServerLevel level = p.serverLevel();
        BlockPos at = p.blockPosition();
        if (Claims.ownerAt(p.server, level.dimension(), at).map(o -> Claims.relation(p.server, p.getUUID(), o)).filter(r -> r != Relation.MEMBER && r != Relation.ALLY).isPresent()) return Optional.empty();
        // Squared, as the way to a hull is.
        double nest = p.getRespawnPosition() != null && p.getRespawnDimension() == level.dimension() ? p.getRespawnPosition().distSqr(at) : Double.MAX_VALUE;
        return level.getEntitiesOfClass(ShipEntity.class, p.getBoundingBox().inflate(NEAR + 64), s -> s.distanceToHull(p.position()) <= Math.min(NEAR * NEAR, nest) && takes(p, s)).stream()
                .min(Comparator.comparingDouble(s -> s.distanceToHull(p.position())));
    }

    /** Whether a ship has a bed for them: whole, theirs to board and with Quarters. */
    private static boolean takes(ServerPlayer p, ShipEntity s) {
        return s.isAlive() && !s.crippled() && s.stats().has(RoomKind.QUARTERS) && Interiors.refusal(p, s).isEmpty();
    }

    private static void wake(ServerPlayer p) {
        UUID body = ships.get().remove(p.getUUID());
        if (body == null) return;
        for (ServerLevel l : p.server.getAllLevels()) {
            if (!(l.getEntity(body) instanceof ShipEntity s) || !takes(p, s) || !Interiors.enter(p, s)) continue;
            // From the ship and not from where they are: they aren't there yet, see below.
            int plot = ShipTools.record(s).orElseThrow().plot();
            Rooms.Corner c = Rooms.corner(plot);
            Interiors.shellOf(p.server, plot).all(Rooms.Piece.NEST).stream().findFirst().map(n -> new BlockPos(c.x() + n.x(), c.y() + n.y(), c.z() + n.z())).flatMap(n -> beside(p, n))
                    .ifPresent(at -> {
                        // The connection still moves the body that died, and this one only once the client answers.
                        p.moveTo(at.x, at.y, at.z, p.getYRot(), 0);
                        p.teleportTo(p.serverLevel(), at.x, at.y, at.z, p.getYRot(), 0);
                    });
            Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.woke", s.design().name());
            return;
        }
    }

    /** Where there is room to stand by the Ship's Nest. Without any, they stay by the door. */
    private static Optional<Vec3> beside(ServerPlayer p, BlockPos nest) {
        ServerLevel level = p.serverLevel();
        return BlockPos.withinManhattanStream(nest, 2, 0, 2).filter(at -> Interiors.pieceAt(p.server, at) == Rooms.Piece.FREE && Interiors.pieceAt(p.server, at.above()) == Rooms.Piece.FREE)
                .map(at -> new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5))
                .filter(v -> level.noCollision(p, p.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(v))).findFirst();
    }
}
