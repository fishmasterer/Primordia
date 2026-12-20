package dev.primordia.neoforge.nest;

import dev.primordia.core.companion.Order;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.CreatureRecord;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.NestKeeping;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The Nest's Creatures tab on the server: what it lists and the moves between pack, this Nest and storage. Every
 * move is checked again here: the player must stand by the Nest, own it to touch its residents, and have room where
 * the creature goes.
 */
public final class CreatureMoves {
    private CreatureMoves() {}

    /** Pack members within this many blocks of the player are listed (and can be moved). */
    public static final double PACK_RANGE = 16;
    /** The player must be this close to the Nest. */
    public static final double USE_RANGE = 8;

    /** Sends the Creatures tab for {@code nest}. False if the client can't show it. */
    public static boolean open(ServerPlayer p, NestBlockEntity nest) {
        ServerLevel level = p.serverLevel();
        List<Row> rows = new ArrayList<>();
        for (CreatureEntity c : pack(p)) rows.add(row(OpenCreaturesPayload.PACK, c));
        boolean owner = nest.isOwner(p);
        if (owner) {
            nest.residents().forEach((id, name) -> {
                if (level.getEntity(id) instanceof CreatureEntity c && c.isAlive()) {
                    Row r = row(OpenCreaturesPayload.NEST, c);
                    rows.add(new Row(r.place(), r.id(), r.name(), r.genome(), r.health(), true, nest.work(id).job()));
                }
                else rows.add(new Row(OpenCreaturesPayload.NEST, id, name, Optional.empty(), 1, false, nest.work(id).job()));
            });
        }
        for (CompoundTag t : CreatureStorage.get(p.server).of(p.getUUID())) rows.add(row(t));
        return Net.send(p, new OpenCreaturesPayload(nest.getBlockPos(), owner, CreatureEntity.packLimit(p), nest.residentCapacity(),
                CreatureStorage.CAPACITY, rows));
    }

    /** {@code p}'s pack members close enough to move. */
    static List<CreatureEntity> pack(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(PACK_RANGE),
                c -> inPack(p, c));
    }

    private static boolean inPack(ServerPlayer p, CreatureEntity c) {
        return c.isAlive() && c.isTame() && c.groupOwner().isEmpty() && c.isOwnedBy(p) && c.order().inPack()
                && c.distanceToSqr(p) <= PACK_RANGE * PACK_RANGE;
    }

    private static Row row(int place, CreatureEntity c) {
        return new Row(place, c.getUUID(), c.getName().getString(), c.genome(), c.getHealth() / Math.max(1, c.getMaxHealth()), true, "");
    }

    private static Row row(CompoundTag t) {
        var summary = CreatureRecord.summary(t);
        var genome = summary.genome().flatMap(g -> GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, g).result());
        String name = t.getString(CreatureEntity.TAG_GIVEN_NAME);
        if (name.isEmpty()) name = genome.map(dev.primordia.core.genome.Genome::name).orElse("?");
        return new Row(OpenCreaturesPayload.STORAGE, t.getUUID("UUID"), name, genome, -1, true, ""); // stored: health not shown
    }

    /** A move from the Creatures tab. Refusals are told on the action bar; the tab is sent again either way. */
    public static void move(ServerPlayer p, BlockPos pos, UUID id, int from, int to) {
        if ((from == to && from != OpenCreaturesPayload.NEST) || p.distanceToSqr(pos.getCenter()) > USE_RANGE * USE_RANGE) return;
        if (!(p.level().getBlockEntity(pos) instanceof NestBlockEntity nest) || !nest.mayUse(p)) return;
        String refusal = from == to ? nextJob(p, nest, id) : tryMove(p, nest, id, from, to);
        if (refusal != null) Notify.bar(p, Notify.Tone.DANGER, refusal);
        open(p, nest);
    }

    /** Gives a resident the next job its diet and the Nest's level allow. Returns null, or why it can't. */
    @Nullable
    public static String nextJob(ServerPlayer p, NestBlockEntity nest, UUID id) {
        if (!nest.isOwner(p)) return "nest.creatures.not_yours";
        if (!nest.hasResident(id)) return "nest.creatures.away";
        var w = nest.work(id);
        var next = dev.primordia.core.nest.NestJobs.next(dev.primordia.core.nest.NestJobs.Job.parse(w.job()), nest.nestLevel(), w.plants(), w.meat());
        nest.setJob(id, next);
        return null;
    }

    /** Does the move; returns null, or the lang key of why it can't be done. */
    @Nullable
    public static String tryMove(ServerPlayer p, NestBlockEntity nest, UUID id, int from, int to) {
        ServerLevel level = p.serverLevel();
        CreatureStorage storage = CreatureStorage.get(p.server);
        boolean toNest = to == OpenCreaturesPayload.NEST, toPack = to == OpenCreaturesPayload.PACK, toStorage = to == OpenCreaturesPayload.STORAGE;
        if ((from == OpenCreaturesPayload.NEST || toNest) && !nest.isOwner(p)) return "nest.creatures.not_yours";
        if (toPack && CreatureEntity.packSize(p) >= CreatureEntity.packLimit(p)) return "nest.creatures.pack_full";
        if (toStorage && !storage.hasRoom(p.getUUID())) return "nest.creatures.storage_full";
        if (toNest && nest.residentCount() >= nest.residentCapacity()) return "nest.creatures.nest_full";
        switch (from) {
            case OpenCreaturesPayload.PACK, OpenCreaturesPayload.NEST -> {
                if (!(level.getEntity(id) instanceof CreatureEntity c) || !c.isAlive()) return "nest.creatures.away";
                if (from == OpenCreaturesPayload.PACK && !inPack(p, c)) return "nest.creatures.away";
                if (from == OpenCreaturesPayload.NEST && (!nest.hasResident(id) || !c.isOwnedBy(p))) return "nest.creatures.away";
                if (toStorage) {
                    if (from == OpenCreaturesPayload.NEST) nest.removeResident(id);
                    CreatureStorage.store(p, c, false);
                } else if (toPack) {
                    c.setOrder(Order.FOLLOW); // leaving the Nest frees its place there
                    nest.removeResident(id);
                } else {
                    String why = NestKeeping.settle(nest, c);
                    if (why != null) return "nest.creatures.nest_full";
                }
                return null;
            }
            case OpenCreaturesPayload.STORAGE -> {
                if (!toPack && !toNest) return null;
                CreatureEntity c = CreatureStorage.release(p, id, level, nest.getBlockPos());
                if (c == null) return "nest.creatures.away";
                if (toNest && NestKeeping.settle(nest, c) != null) {
                    CreatureStorage.store(p, c, true); // can't happen after the room check, but never lose it
                    return "nest.creatures.nest_full";
                }
                return null;
            }
            default -> {
                return null;
            }
        }
    }
}
