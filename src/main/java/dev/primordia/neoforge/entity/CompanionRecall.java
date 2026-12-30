package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.companion.Order;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Calling lost companions back from anywhere (the Cobblemon audit: a companion left behind in a far chunk, another
 * dimension or a pit was gone for good). Whistling at the sky with none of your pack in earshot calls every
 * companion that travels with you (following or hunting, no job) to your side, wherever it is. Its chunk is held
 * loaded until it arrives. Ones told to stay, living at your Nest or working keep their place.
 */
public final class CompanionRecall {
    private CompanionRecall() {}

    /** How long a recall waits for a far companion's chunk to load, ticks. */
    public static final int WAIT_TICKS = 100;
    /** Whistling for lost companions works at most this often, ticks (30 s). */
    public static final int COOLDOWN_TICKS = 600;

    private record Pending(UUID owner, UUID entity, String name, ServerLevel level, ChunkPos chunk, long until, boolean trip,
                           @javax.annotation.Nullable net.minecraft.core.GlobalPos to) {}

    private static final dev.primordia.neoforge.util.ServerScoped<List<Pending>> pending = dev.primordia.neoforge.util.ServerScoped.of(() -> new ArrayList<>()); // memory-only: a recall needs its owner online, so the world closing ends it and lets its chunks go (see register)

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        // Forced chunks are saved with the world: let them go before it closes, or they stay loaded for good.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> reset());
    }

    /**
     * Calls back every travelling companion of {@code p} that is out of earshot. Returns how many were called
     * (0: none lost, or the whistle is resting).
     */
    public static int recall(ServerPlayer p) {
        if (p.level() instanceof dev.primordia.neoforge.civ.field.FieldLevel || dev.primordia.neoforge.arena.ArenaLevel.borrowed(p.level())) return 0; // none can come to a battlefield or an arena
        if (!dev.primordia.neoforge.clock.WorldClock.tryCooldown(p.server, "companion_recall", p.getUUID(), COOLDOWN_TICKS)) {
            Notify.bar(p, Notify.Tone.NOTE, "entity.companion_recall.whistle_needs_moment_before");
            return -1;
        }
        double near = dev.primordia.neoforge.progress.BoneWhistleItem.RANGE;
        int n = 0;
        var seen = new java.util.HashSet<UUID>();
        // Loaded but far (or in another dimension): straight to you.
        for (ServerLevel level : p.server.getAllLevels()) {
            for (CreatureEntity c : level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(CreatureEntity.class),
                    c -> c.isAlive() && c.isOwnedBy(p) && c.travelsWithOwner())) {
                seen.add(c.getUUID());
                if (c.level() == p.level() && c.distanceTo(p) <= near) continue;
                bring(c, p);
                n++;
            }
        }
        // Unloaded: hold its chunk loaded, and bring it when it appears.
        var roster = dev.primordia.neoforge.ownership.OwnershipData.get(p.server).roster();
        long now = p.server.overworld().getGameTime();
        for (var e : roster.byOwner(dev.primordia.core.ownership.Owner.player(p.getUUID()))) {
            if (seen.contains(e.entity()) || !travels(e.data())) continue;
            ServerLevel level = levelOf(p.server, e.dimension());
            if (level == null) continue;
            ChunkPos chunk = new ChunkPos(net.minecraft.core.BlockPos.containing(e.x(), e.y(), e.z()));
            level.setChunkForced(chunk.x, chunk.z, true);
            pending.get().add(new Pending(p.getUUID(), e.entity(), e.name(), level, chunk, now + WAIT_TICKS, false, null));
            n++;
        }
        if (n > 0) {
            Notify.bar(p, Notify.Tone.NEWS, "entity.companion_recall.whistle_for_lost_companions", n);
            p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS, 1.0f, 1.6f);
        }
        return n;
    }

    /**
     * Holds the chunk of a companion loaded that a trip left behind, until it is there; then it joins its owner by the rules of
     * {@link LostCompanions}. Does nothing if it is waited for already.
     */
    static void fetch(ServerPlayer p, dev.primordia.core.ownership.Roster.Entry<net.minecraft.nbt.CompoundTag> e, ServerLevel level) {
        if (pending.get().stream().anyMatch(w -> w.entity().equals(e.entity()))) return;
        ChunkPos chunk = new ChunkPos(net.minecraft.core.BlockPos.containing(e.x(), e.y(), e.z()));
        level.setChunkForced(chunk.x, chunk.z, true);
        pending.get().add(new Pending(p.getUUID(), e.entity(), e.name(), level, chunk, p.server.overworld().getGameTime() + WAIT_TICKS, true, null));
    }

    /**
     * Holds the chunk of a creature loaded until it is there, then brings it to {@code to}: a tribe's member left at an old
     * camp. The chief {@code p} has to stay in the game for it. Does nothing if it is waited for already.
     */
    public static void send(ServerPlayer p, dev.primordia.core.ownership.Roster.Entry<net.minecraft.nbt.CompoundTag> e, net.minecraft.core.GlobalPos to) {
        ServerLevel level = levelOf(p.server, e.dimension());
        if (level == null || pending.get().stream().anyMatch(w -> w.entity().equals(e.entity()))) return;
        ChunkPos chunk = new ChunkPos(net.minecraft.core.BlockPos.containing(e.x(), e.y(), e.z()));
        level.setChunkForced(chunk.x, chunk.z, true);
        pending.get().add(new Pending(p.getUUID(), e.entity(), e.name(), level, chunk, p.server.overworld().getGameTime() + WAIT_TICKS, false, to));
    }

    /** A saved companion that goes with its owner: following or hunting, no job, not a group's. */
    public static boolean travels(net.minecraft.nbt.CompoundTag tag) {
        if (tag == null) return false;
        var saved = CreatureRecord.summary(tag);
        if (dev.primordia.core.ownership.Owner.parse(saved.groupOwner()).filter(dev.primordia.core.ownership.Owner::isGroup).isPresent()) return false;
        Order o = Order.parse(saved.order());
        dev.primordia.core.work.Job job = dev.primordia.core.work.Job.parse(saved.job());
        return o.inPack() && o != Order.STAY && job == dev.primordia.core.work.Job.NONE;
    }

    static ServerLevel levelOf(MinecraftServer server, String dimension) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(dimension)) return l;
        return null;
    }

    /** Next to its owner, downed or not (a downed one still needs feeding to get up). */
    private static void bring(CreatureEntity c, ServerPlayer p) {
        bring(c, p.serverLevel(), p.blockPosition());
    }

    /** By a place, in whatever world it is: as a companion is brought to its owner. */
    public static void bring(CreatureEntity c, net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos by) {
        c.setTarget(null);
        c.hold(null);
        c.getNavigation().stop();
        c.fallDistance = 0;
        var at = Unstick.landing(level, c, by, 1, false, Integer.MAX_VALUE); // called on purpose: land by the place, whatever stands there
        double x = at == null ? by.getX() + 0.5 : at.getX() + 0.5, y = at == null ? by.getY() : at.getY(), z = at == null ? by.getZ() + 0.5 : at.getZ() + 0.5;
        c.teleportTo(level, x, y, z, java.util.Set.of(), c.getYRot(), c.getXRot());
    }

    private static void tick(MinecraftServer server) {
        if (pending.get().isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (Iterator<Pending> it = pending.get().iterator(); it.hasNext(); ) {
            Pending w = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(w.owner());
            var found = w.level().getEntity(w.entity());
            boolean done = p == null || found != null || now >= w.until();
            if (w.to() != null) {
                ServerLevel there = server.getLevel(w.to().dimension());
                if (p != null && there != null && found instanceof CreatureEntity c && c.isAlive()) bring(c, there, w.to().pos());
            } else if (w.trip()) {
                if (p != null && found instanceof CreatureEntity c && c.isAlive()) LostCompanions.fetched(c, p);
            } else if (p != null && found instanceof CreatureEntity c && c.isAlive()) bring(c, p);
            else if (p != null && found == null && now >= w.until())
                Notify.bar(p, Notify.Tone.NOTE, "entity.companion_recall.couldn_t_hear", w.name());
            if (!done) continue;
            it.remove();
            if (pending.get().stream().noneMatch(o -> o.level() == w.level() && o.chunk().equals(w.chunk())))
                w.level().setChunkForced(w.chunk().x, w.chunk().z, false);
        }
    }

    /** For tests: how many companions a recall is still waiting for. */
    public static int forTestsWaiting() {
        return pending.get().size();
    }

    /** For tests: waits for a companion in a chunk, as a recall does. */
    public static void forTestsWait(ServerPlayer p, UUID entity, ServerLevel level, ChunkPos chunk) {
        level.setChunkForced(chunk.x, chunk.z, true);
        pending.get().add(new Pending(p.getUUID(), entity, "test", level, chunk, p.server.overworld().getGameTime() + WAIT_TICKS, false, null));
    }

    /** Cleared between game tests, and when the world closes. */
    public static void reset() {
        for (Pending w : pending.get()) w.level().setChunkForced(w.chunk().x, w.chunk().z, false);
        pending.get().clear();
    }
}
