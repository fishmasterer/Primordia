package dev.primordia.neoforge.species;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.GenomeDefPayload;
import dev.primordia.neoforge.network.Net;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sends creature designs by reference. A creature entity syncs only a 64-bit content key of its genome; the
 * genome itself goes to each client once, the first time that client sees a creature with it. Twenty members
 * of one species cost one genome on the wire, not twenty, and every client-side cache (rig, look, keyframes)
 * can key on the same long.
 *
 * <p>Keys are content hashes, so an alpha that carries an extra part simply has its own key, and a species
 * whose body evolves gets a new one. The species registry stays the source of truth for which species a
 * creature belongs to ({@code genome.id()}); this class only moves bodies over the network.
 */
@EventBusSubscriber(modid = Primordia.MODID)
public final class GenomeSync {
    private GenomeSync() {}

    /** Keys each online player's client has already been sent. Server thread only. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, LongSet>> SENT = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: what each client was sent this session

    /** The content key of an encoded genome: never 0 (0 means "no genome"). */
    public static long key(CompoundTag tag) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(512);
            NbtIo.write(tag, new DataOutputStream(bytes));
            byte[] d = MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray());
            long k = 0;
            for (int i = 0; i < 8; i++) k = (k << 8) | (d[i] & 0xFF);
            return k == 0 ? 1 : k;
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Sends a creature's genome to a player unless their client already has it. */
    public static void ensureSent(ServerPlayer player, CreatureEntity creature) {
        ensureSent(player, creature.genomeKey(), creature.genomeTag());
    }

    /** Sends a design by key and encoded genome, if this player's client doesn't have it yet (Remains use it too). */
    public static void ensureSent(ServerPlayer player, long key, CompoundTag tag) {
        if (key == 0 || tag == null || tag.isEmpty()) return;
        LongSet sent = SENT.get().computeIfAbsent(player.getUUID(), u -> new LongOpenHashSet());
        if (sent.contains(key)) return;
        if (Net.send(player, new GenomeDefPayload(key, tag))) sent.add(key);
    }

    /** A tracked creature changed body: send the new design to everyone who can see it and lacks it. */
    public static void changed(CreatureEntity creature) {
        for (ServerPlayer p : creature.watchers()) ensureSent(p, creature);
    }

    /** How many designs this player's client has been sent (tests and debug). */
    public static int sentCount(ServerPlayer player) {
        LongSet s = SENT.get().get(player.getUUID());
        return s == null ? 0 : s.size();
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent e) {
        SENT.get().remove(e.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        SENT.get().clear();
    }
}
