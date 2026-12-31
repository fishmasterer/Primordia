package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.neoforge.entity.CompanionRecall;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A ship's bay door as a doorway that is seen and walked through, while it stands open ({@link ShipDoor}). Whoever comes near
 * one they may use <em>watches</em> it: they are sent the blocks, the changes and the bodies of its other side, into a copy on
 * their client that is never the world they are in, and when they walk through, the server sees it from where they are and
 * takes them there. Nothing of it is saved, and a watch ends the tick its door is no longer open.
 *
 * <p>A docked ship's hatch is such a doorway too ({@link Pass}): from the rooms of one ship into another's, or onto the floor of a
 * berth. Both sides of it may lie in the one world that holds all rooms, so not every walk through a doorway changes worlds.
 *
 * <p>Design and its review: {@code docs/ship-interiors.md}, "The doorway".
 */
public final class Doorways {
    private Doorways() {}

    /** How many chunks are sent in a tick at most, and how many may be on their way and not yet read. */
    private static final int A_TICK = 2, UNREAD = 8;
    /** How many bodies are sent of the far side at most, from how far round its doorway, and every how many ticks. */
    private static final int BODIES = 24, BODIES_EVERY = 2;
    private static final double BODIES_WITHIN = 32;
    /** Every how many ticks doorways are looked for, and their tickets renewed. */
    private static final int LOOK = 10;
    /** A step between two ticks longer than this is no walk through a doorway. */
    private static final double STRIDE = 4;
    /** How far in from the wall's face someone stands who walks into a door that takes them through with the screen dark. */
    private static final double PRESSED = 1.34;
    private static final DoorPayloads.Ask USUAL = new DoorPayloads.Ask(true, 2, true);

    /** What stands open before a player: neither, the bay door of the rooms they are in, or their hatch. */
    public static final int NOTHING = 0, DOOR = 1, HATCH = 2;
    /** Set by this game's own client: what of the rooms it is in lets it through. A server never reads it. */
    public static volatile int clientOpen;
    /** What is open in the rooms being built by {@link #meshing}, which alone sets and reads it. */
    public static volatile int farOpen;
    /** Set by this game's own client: the thread that builds what is seen through a doorway, to which no door is in the way. */
    public static volatile Thread meshing;

    /** What kind of doorway a block is of. */
    private static int kind(net.minecraft.world.level.block.state.BlockState s) {
        return s.is(Interiors.DOOR.get()) ? DOOR : s.is(Interiors.HATCH.get()) ? HATCH : NOTHING;
    }

    /** Whether a block is of the door or hatch that stands open to this game's own client. */
    public static boolean openHere(net.minecraft.world.level.block.state.BlockState s) {
        return clientOpen != NOTHING && clientOpen == kind(s);
    }

    /** Whether a door or hatch of a ship's rooms is drawn open where this is asked: on this game's own client, also by the threads that draw chunks. */
    public static boolean drawnOpen(net.minecraft.world.level.block.state.BlockState s) {
        return Thread.currentThread() == meshing ? farOpen == kind(s) : openHere(s);
    }

    /** Takes someone who walked through to where that put them, with all that goes with it. */
    public interface Step {
        void go(ServerPlayer p, double[] to, float yaw);
    }

    /**
     * An open way that isn't a landed ship's bay door: a docked ship's hatch, the door of a ship that is boarded, or a berth. It is
     * always walked outward: {@code there} is turned about, so that out of here is into there.
     *
     * @param key       what it belongs to: a watch ends when that changes
     * @param far       the world it leads to, and {@code plot} the rooms there, or 0 for none
     * @param ship      the ship seen from outside on the other side or this, or 0
     * @param hereOpen  what stands open on this side, {@link #DOOR}, {@link #HATCH} or {@link #NOTHING}; {@code farOpen} on the other
     */
    public record Pass(Object key, ShipDoor.Frame here, ShipDoor.Frame there, ResourceKey<Level> far, int plot, int ship, int hereOpen, int farOpen, Step step) {
        boolean same(Pass o) {
            return key.equals(o.key) && here.equals(o.here) && there.equals(o.there) && far == o.far && plot == o.plot;
        }
    }

    /** The open way by a player, if there is one, and nothing stands in it. */
    private static Optional<Pass> pass(ServerPlayer p) {
        return Boarding.pass(p).or(() -> Docking.pass(p)).filter(x -> {
            ServerLevel far = p.server.getLevel(x.far);
            return far != null && (x.hereOpen == NOTHING || clear(p.level(), x.here, -1.7, -1.02)) && (x.farOpen == NOTHING || clear(far, x.there, 1.02, 1.7));
        });
    }

    /** A player at a doorway. */
    private static final class Watch {
        int view, plot, shipId, unread;
        UUID ship;
        /** Whether they are in the rooms, looking out. */
        boolean inside, fade;
        /** The open way it is, or null for a landed ship's bay door. */
        @Nullable Pass pass;
        ShipDoor.Frame here, there;
        ResourceKey<Level> near, far;
        DoorPayloads.Ask ask;
        /** Where they were a tick ago. */
        @Nullable double[] last;
        /** Whether they walked through while the wait after their last step still ran. */
        boolean owed;
        final ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
        final LongOpenHashSet sent = new LongOpenHashSet();
        /** What each body over there was last said to look like and to wear, as it was sent. */
        final Map<Integer, byte[]> data = new HashMap<>(), worn = new HashMap<>();
    }

    private static final ServerScoped<Map<UUID, Watch>> watches = ServerScoped.perPlayer(HashMap::new); // memory-only: a doorway is found again within half a second
    private static final ServerScoped<Map<UUID, DoorPayloads.Ask>> asks = ServerScoped.perPlayer(HashMap::new); // memory-only: each client says it again on joining
    private static final ServerScoped<Map<UUID, Integer>> stepped = ServerScoped.perPlayer(HashMap::new); // memory-only: half a second
    private static final ServerScoped<Map<UUID, DoorPayloads.Here>> told = ServerScoped.perPlayer(HashMap::new); // memory-only: said again on coming in
    private static final ServerScoped<int[]> counts = ServerScoped.of(() -> new int[2]); // memory-only: numbers that tell one view and one step from the next

    static void payloads(net.neoforged.neoforge.network.registration.PayloadRegistrar r) {
        r.playToClient(DoorPayloads.Here.TYPE, DoorPayloads.Here.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DoorView.here(msg)));
        r.playToClient(DoorPayloads.View.TYPE, DoorPayloads.View.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DoorView.view(msg)));
        r.playToClient(DoorPayloads.Stay.TYPE, DoorPayloads.Stay.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DoorView.stay(msg)));
        r.playToClient(DoorPayloads.Shut.TYPE, DoorPayloads.Shut.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DoorView.shut(msg)));
        r.playToClient(DoorPayloads.Far.TYPE, DoorPayloads.Far.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DoorView.far(msg)));
        r.playToClient(DoorPayloads.Bodies.TYPE, DoorPayloads.Bodies.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DoorView.bodies(msg)));
        r.playToClient(DoorPayloads.Go.TYPE, DoorPayloads.Go.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DoorView.go(msg)));
        r.playToServer(DoorPayloads.Ask.TYPE, DoorPayloads.Ask.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) ask(p, msg);
        }));
        r.playToServer(DoorPayloads.Sell.TYPE, DoorPayloads.Sell.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Hulks.decide(p, msg.hulk(), Hulks.Choice.SELL);
        }));
        r.playToServer(DoorPayloads.Got.TYPE, DoorPayloads.Got.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) got(p, msg);
        }));
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel() instanceof ServerLevel level) closed(level);
        });
    }

    // ---- where a ship's doorways are ----------------------------------------------------------------------------

    /** A ship's doorway on its hull and the one in the wall of its rooms. */
    record Frames(ShipDoor.Frame hull, ShipDoor.Frame wall) {}

    /** Both doorways of a ship that has rooms drawn in a plot, or empty for one without a ramp or a way in. */
    static Optional<Frames> frames(MinecraftServer server, ShipEntity ship, int plot) {
        Rooms.Entry in = plot <= 0 ? null : Interiors.shellOf(server, plot).entry();
        if (in == null || ship.model().ramps().isEmpty()) return Optional.empty();
        Rooms.Corner c = Rooms.corner(plot);
        return Optional.of(new Frames(ShipDoor.placed(ShipDoor.onHull(ship.model().ramps().get(0)), ship.getX(), ship.getY(), ship.getZ(), ship.getYRot()),
                ShipDoor.inWall(c.x() + in.x(), c.y() + in.y(), c.z() + in.z(), in.yaw())));
    }

    /**
     * Whether a ship's doorway stands open, or why not: the ship's own state ({@link Interiors#doorState}), and that nothing
     * stands in the way on either side of it.
     */
    static ShipDoor.State state(MinecraftServer server, ShipEntity ship, int plot) {
        ShipDoor.State of = Interiors.doorState(ship);
        if (!of.open()) return of;
        Optional<Frames> f = frames(server, ship, plot);
        if (f.isEmpty()) return ShipDoor.State.NONE;
        return clear(ship.level(), f.get().hull, 0.1, 0.8) && clear(Interiors.level(server), f.get().wall, -1.7, -1.02) ? ShipDoor.State.OPEN : ShipDoor.State.BLOCKED;
    }

    /** Whether no block stands in the way before a doorway, from so far out of it to so far. */
    private static boolean clear(Level level, ShipDoor.Frame f, double from, double to) {
        double[] a = f.at(from, -0.6, 0.1), b = f.at(to, 0.6, 1.85);
        // A doorway that stands askew is looked at a little narrower, so that its own jambs are never in the way.
        boolean askew = Math.abs(f.ox()) > 0.01 && Math.abs(f.oz()) > 0.01;
        AABB box = askew ? AABB.ofSize(new Vec3((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2), 0.9, 1.75, 0.9) : new AABB(a[0], a[1], a[2], b[0], b[1], b[2]);
        return !level.getBlockCollisions(null, box).iterator().hasNext();
    }

    // ---- who walks through a door block -------------------------------------------------------------------------

    /** Whether a block of the door in a ship's rooms lets this player through just now. */
    public static boolean passable(Player player, BlockPos pos) {
        var state = player.level().getBlockState(pos);
        if (player.level().isClientSide) return openHere(state);
        Watch w = watches.get().get(player.getUUID());
        return w != null && w.inside && !w.fade && kind(state) == (w.pass == null ? DOOR : w.pass.hereOpen) && w.plot == Rooms.plotAt(pos.getX(), pos.getZ());
    }

    /** Whether someone stands in the passage through an open door, where no room is. */
    static boolean inDoorway(ServerPlayer p) {
        Watch w = watches.get().get(p.getUUID());
        return w != null && w.inside && !w.fade && w.here.out(p.getX(), p.getZ()) <= 0.3 && w.here.holds(p.getX(), p.getY(), p.getZ(), 0.2);
    }

    // ---- the clock ----------------------------------------------------------------------------------------------

    static void ask(ServerPlayer p, DoorPayloads.Ask ask) {
        asks.get().put(p.getUUID(), new DoorPayloads.Ask(ask.see(), Math.max(1, Math.min(4, ask.chunks())), ask.bodies()));
    }

    static void got(ServerPlayer p, DoorPayloads.Got got) {
        Watch w = watches.get().get(p.getUUID());
        if (w != null && w.view == got.view()) w.unread = Math.max(0, w.unread - Math.max(0, got.chunks()));
    }

    private static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        boolean look = now % LOOK == 0;
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
            Watch w = watches.get().get(p.getUUID());
            if (w != null && !holds(server, p, w, look)) {
                end(p, w);
                w = null;
            }
            if (look) {
                if (w == null) w = consider(server, p);
                here(server, p);
            }
            if (w == null) continue;
            if (look) keep(server, w);
            if (cross(server, p, w, now)) continue;
            if (w.fade) continue;
            feed(server, p, w);
            if (w.ask.bodies() && now % BODIES_EVERY == 0) bodies(server, p, w);
        }
        watches.get().keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
    }

    /** Whether a watch still stands: its player there and near, its ship open, both worlds still there, and nothing asked otherwise since. */
    private static boolean holds(MinecraftServer server, ServerPlayer p, Watch w, boolean look) {
        if (!p.isAlive() || p.isSpectator() || p.level().dimension() != w.near || server.getLevel(w.far) == null) return false;
        if (!w.ask.equals(asks.get().getOrDefault(p.getUUID(), USUAL))) return false;
        if (w.here.apart(p.getX(), p.getY(), p.getZ()) > ShipDoor.FAR) return false;
        if (w.pass != null) return look ? pass(p).filter(w.pass::same).isPresent() : Boarding.pass(p).or(() -> Docking.pass(p)).filter(w.pass::same).isPresent();
        ShipEntity ship = ship(server, w);
        // Whether something has come to stand in the doorway is looked at only now and then: it reads blocks on both sides.
        return ship != null && (look ? state(server, ship, w.plot) : Interiors.doorState(ship)).open() && (w.inside || Interiors.refusal(p, ship).isEmpty());
    }

    @Nullable
    private static ShipEntity ship(MinecraftServer server, Watch w) {
        ServerLevel at = server.getLevel(w.inside ? w.far : w.near);
        return at != null && at.getEntity(w.ship) instanceof ShipEntity s && s.isAlive() ? s : null;
    }

    private static void end(ServerPlayer p, Watch w) {
        watches.get().remove(p.getUUID(), w);
        Net.send(p, new DoorPayloads.Shut(w.view));
    }

    /** A world closes: nobody watches into it or from it any more, and nothing here holds on to it. */
    private static void closed(ServerLevel level) {
        MinecraftServer server = level.getServer();
        for (var e : List.copyOf(watches.get().entrySet())) {
            Watch w = e.getValue();
            if (w.near != level.dimension() && w.far != level.dimension()) continue;
            watches.get().remove(e.getKey());
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null) Net.send(p, new DoorPayloads.Shut(w.view));
        }
    }

    /** Tells whoever is in a ship's rooms where its door is and whether it is open, when that has changed. */
    private static void here(MinecraftServer server, ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        if (plot <= 0 || dev.primordia.core.voyage.fight.BoardRules.hostilePlot(plot)) {
            told.get().remove(p.getUUID());
            return;
        }
        Rooms.Entry in = Interiors.shellOf(server, plot).entry();
        if (in == null) return;
        Rooms.Corner c = Rooms.corner(plot);
        ShipDoor.State state = Interiors.body(server, plot).map(s -> state(server, s, plot)).orElse(ShipDoor.State.FLYING);
        DoorPayloads.Here now = new DoorPayloads.Here(ShipDoor.inWall(c.x() + in.x(), c.y() + in.y(), c.z() + in.z(), in.yaw()), state.ordinal(), Boarding.pass(p).isPresent() ? DoorPayloads.Here.SHIP : Docking.leads(p, plot));
        if (!now.equals(told.get().put(p.getUUID(), now))) Net.send(p, now);
    }

    /** Looks for a doorway near a player who watches none, and has them watch it. */
    @Nullable
    private static Watch consider(MinecraftServer server, ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p.isSleeping()) return null;
        Pass way = pass(p).orElse(null);
        if (way != null && way.here.apart(p.getX(), p.getY(), p.getZ()) <= ShipDoor.NEAR) return start(server, p, way);
        if (Interiors.is(p.level())) {
            int plot = Interiors.plotOf(p);
            if (plot <= 0 || dev.primordia.core.voyage.fight.BoardRules.hostilePlot(plot)) return null;
            ShipEntity ship = Interiors.body(server, plot).orElse(null);
            if (ship == null || !state(server, ship, plot).open()) return null;
            Frames f = frames(server, ship, plot).orElseThrow();
            return f.wall.apart(p.getX(), p.getY(), p.getZ()) > ShipDoor.NEAR ? null : start(server, p, ship, plot, true, f);
        }
        ShipEntity best = null;
        double least = ShipDoor.NEAR;
        for (ShipEntity ship : p.serverLevel().getEntitiesOfClass(ShipEntity.class, p.getBoundingBox().inflate(ShipDoor.NEAR + 16), s -> s.getClass() == ShipEntity.class && s.isAlive())) {
            if (ship.model().ramps().isEmpty() || !Interiors.doorState(ship).open()) continue;
            double far = ShipDoor.placed(ShipDoor.onHull(ship.model().ramps().get(0)), ship.getX(), ship.getY(), ship.getZ(), ship.getYRot()).apart(p.getX(), p.getY(), p.getZ());
            if (far > least || Interiors.refusal(p, ship).isPresent()) continue;
            least = far;
            best = ship;
        }
        if (best == null) return null;
        int plot = ready(server, best);
        if (plot <= 0 || !state(server, best, plot).open()) return null;
        return start(server, p, best, plot, false, frames(server, best, plot).orElseThrow());
    }

    /**
     * The plot of a ship's rooms once they are there to be seen, or 0 while they are still on their way: they are loaded first
     * and only then drawn, so that walking up to a ship never stops the server for its rooms.
     */
    private static int ready(MinecraftServer server, ShipEntity ship) {
        ShipRecord r = ShipTools.record(ship).map(x -> Interiors.plotted(server, x)).orElse(null);
        if (r == null) return 0;
        int plot = r.plot();
        ServerLevel rooms = Interiors.level(server);
        boolean all = true;
        for (ChunkPos c : Interiors.chunksOf(plot, r.design())) {
            if (rooms.getChunkSource().getChunkNow(c.x, c.z) != null) continue;
            Jumps.hold(rooms, c.getMiddleBlockPosition(Rooms.corner(plot).y()));
            all = false;
        }
        if (!all) return 0;
        return Interiors.prepare(server, ship, r);
    }

    private static Watch start(MinecraftServer server, ServerPlayer p, ShipEntity ship, int plot, boolean inside, Frames f) {
        Watch w = new Watch();
        w.ship = ship.getUUID();
        w.shipId = ship.getId();
        w.plot = plot;
        w.inside = inside;
        w.here = inside ? f.wall : f.hull;
        w.there = inside ? f.hull : f.wall;
        w.near = p.level().dimension();
        w.far = inside ? ship.level().dimension() : Interiors.KEY;
        begin(server, p, w, inside ? DOOR : NOTHING, inside ? NOTHING : DOOR);
        if (!w.fade) queue(server, w, ship);
        keep(server, w);
        return w;
    }

    private static Watch start(MinecraftServer server, ServerPlayer p, Pass way) {
        Watch w = new Watch();
        w.pass = way;
        w.shipId = way.ship;
        w.plot = Interiors.plotOf(p);
        w.inside = true;
        w.here = way.here;
        w.there = way.there;
        w.near = p.level().dimension();
        w.far = way.far;
        begin(server, p, w, way.hereOpen, way.farOpen);
        if (!w.fade) queue(server, w, null);
        keep(server, w);
        return w;
    }

    private static void begin(MinecraftServer server, ServerPlayer p, Watch w, int hereOpen, int farOpen) {
        w.view = ++counts.get()[0];
        w.ask = asks.get().getOrDefault(p.getUUID(), USUAL);
        w.fade = !w.ask.see();
        ServerLevel far = server.getLevel(w.far);
        watches.get().put(p.getUUID(), w);
        Net.send(p, new DoorPayloads.View(w.view, w.inside, w.here, w.there, w.far.location(), far.dimensionTypeRegistration().unwrapKey().orElseThrow().location(),
                BiomeManager.obfuscateSeed(far.getSeed()), w.shipId, w.fade, hereOpen, farOpen));
    }

    /** Which chunks of the far side to send, the nearest to what the doorway looks at first. */
    private static void queue(MinecraftServer server, Watch w, @Nullable ShipEntity ship) {
        List<ChunkPos> all = new ArrayList<>();
        double[] ahead = w.there.at(w.inside ? 12 : -4, 0, 0);
        if (w.pass != null && w.pass.plot != 0) all.addAll(Interiors.chunksOf(server, w.pass.plot));
        else if (w.inside) {
            // All round the ship for two chunks, and as far again the way the door faces: what is behind the ship is behind the doorway.
            ChunkPos by = new ChunkPos(BlockPos.containing(w.there.x(), w.there.y(), w.there.z())), on = further(w);
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
                ChunkPos c = new ChunkPos(by.x + x, by.z + z);
                if (c.getChessboardDistance(by) <= Math.min(2, w.ask.chunks()) || w.ask.chunks() > 2 && c.getChessboardDistance(by) <= w.ask.chunks() && c.getChessboardDistance(on) <= 2) all.add(c);
            }
        } else if (ship != null) ShipTools.record(ship).ifPresent(r -> all.addAll(Interiors.chunksOf(w.plot, r.design())));
        all.sort(Comparator.comparingDouble(c -> c.getMiddleBlockPosition(0).distToCenterSqr(ahead[0], 0, ahead[2])));
        w.queue.addAll(all);
    }

    /** The chunk two chunks on from a doorway on a hull, the way it faces. */
    private static ChunkPos further(Watch w) {
        double[] on = w.there.at(32, 0, 0);
        return new ChunkPos(BlockPos.containing(on[0], on[1], on[2]));
    }

    /** Keeps the far side loaded while it is watched, with tickets that run out by themselves. */
    private static void keep(MinecraftServer server, Watch w) {
        ServerLevel far = server.getLevel(w.far);
        if (far == null || w.fade) return;
        Jumps.hold(far, BlockPos.containing(w.there.x(), w.there.y(), w.there.z()));
        if (w.inside && w.ask.chunks() > 2 && (w.pass == null || w.pass.plot == 0)) Jumps.hold(far, further(w).getMiddleBlockPosition((int) w.there.y()));
    }

    private static <T extends Packet<?>> byte[] bytes(ServerPlayer p, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T packet) {
        RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(), p.registryAccess(), p.connection.getConnectionType());
        try {
            codec.encode(b, packet);
            byte[] out = new byte[b.readableBytes()];
            b.readBytes(out);
            return out;
        } finally {
            b.release();
        }
    }

    /** Sends some of the chunks still owed, as fast as the client reads them and never many in a tick. Only chunks that are there: none is made for it. */
    private static void feed(MinecraftServer server, ServerPlayer p, Watch w) {
        ServerLevel far = server.getLevel(w.far);
        for (int n = 0, tried = w.queue.size(); n < A_TICK && tried > 0 && w.unread < UNREAD && !w.queue.isEmpty(); tried--) {
            ChunkPos c = w.queue.poll();
            LevelChunk chunk = far.getChunkSource().getChunkNow(c.x, c.z);
            if (chunk == null) {
                w.queue.add(c); // on its way: the ticket has asked for it
                continue;
            }
            byte[] data = bytes(p, ClientboundLevelChunkWithLightPacket.STREAM_CODEC, new ClientboundLevelChunkWithLightPacket(chunk, far.getLightEngine(), null, null));
            n++;
            if (data.length > DoorPayloads.Far.MOST) continue; // too much for one message: the far land's own model stands there
            w.sent.add(c.toLong());
            w.unread++;
            Net.send(p, new DoorPayloads.Far(w.view, DoorPayloads.Far.CHUNK, data));
        }
    }

    // ---- what changes over there --------------------------------------------------------------------------------

    /** Whether anyone watches into a world, so that its changes are worth looking at. */
    public static boolean watched(ServerLevel level) {
        if (watches.isEmpty()) return false;
        for (Watch w : watches.get().values()) if (w.far == level.dimension() && !w.fade) return true;
        return false;
    }

    /**
     * A chunk is about to tell its own watchers what changed in it this tick ({@code ChunkHolderMixin}): whoever sees it through a
     * doorway is told the same, in the game's own packets. Nothing of the chunk's is taken or cleared here.
     */
    public static void changed(ServerLevel level, LevelChunk chunk, ShortSet[] blocks, BitSet sky, BitSet block, LevelLightEngine light) {
        MinecraftServer server = level.getServer();
        long at = chunk.getPos().toLong();
        List<DoorPayloads.Far> out = null;
        for (var e : watches.get().entrySet()) {
            Watch w = e.getValue();
            if (w.far != level.dimension() || w.fade || !w.sent.contains(at)) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) continue;
            if (out == null) out = changes(p, level, chunk, blocks, sky, block, light);
            for (DoorPayloads.Far one : out) Net.send(p, new DoorPayloads.Far(w.view, one.kind(), one.data()));
        }
    }

    private static List<DoorPayloads.Far> changes(ServerPlayer p, ServerLevel level, LevelChunk chunk, ShortSet[] blocks, BitSet sky, BitSet block, LevelLightEngine light) {
        List<DoorPayloads.Far> out = new ArrayList<>();
        for (int j = 0; j < blocks.length; j++) {
            ShortSet set = blocks[j];
            if (set == null || set.isEmpty()) continue;
            var packet = new ClientboundSectionBlocksUpdatePacket(SectionPos.of(chunk.getPos(), level.getSectionYFromSectionIndex(j)), set, chunk.getSection(j));
            out.add(new DoorPayloads.Far(0, DoorPayloads.Far.BLOCKS, bytes(p, ClientboundSectionBlocksUpdatePacket.STREAM_CODEC, packet)));
            packet.runUpdates((pos, state) -> {
                BlockEntity be = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
                if (be != null && be.getUpdatePacket() instanceof ClientboundBlockEntityDataPacket data)
                    out.add(new DoorPayloads.Far(0, DoorPayloads.Far.BLOCK_ENTITY, bytes(p, ClientboundBlockEntityDataPacket.STREAM_CODEC, data)));
            });
        }
        if (!sky.isEmpty() || !block.isEmpty())
            out.add(new DoorPayloads.Far(0, DoorPayloads.Far.LIGHT, bytes(p, ClientboundLightUpdatePacket.STREAM_CODEC, new ClientboundLightUpdatePacket(chunk.getPos(), light, sky, block))));
        return out;
    }

    /** Whom to send of the far side: the doorway's own ship first, whoever else crowds round it, then the nearest. The boxes a body is hit by are no bodies. */
    private static List<Entity> seen(ServerLevel far, Vec3 at, int ship, ServerPlayer p) {
        List<Entity> all = far.getEntities((Entity) null, new AABB(at, at).inflate(BODIES_WITHIN),
                e -> e.isAlive() && !e.isSpectator() && e != p && !(e instanceof net.neoforged.neoforge.entity.PartEntity<?>));
        all.sort(Comparator.comparingDouble(e -> e.getId() == ship ? -1 : e.distanceToSqr(at)));
        return all.size() > BODIES ? all.subList(0, BODIES) : all;
    }

    /** Who is over there: the nearest to the doorway, as they stand this tick, with their looks and what they wear when that has changed. */
    private static void bodies(MinecraftServer server, ServerPlayer p, Watch w) {
        ServerLevel far = server.getLevel(w.far);
        Vec3 at = new Vec3(w.there.x(), w.there.y(), w.there.z());
        List<Entity> seen = seen(far, at, w.shipId, p);
        List<DoorPayloads.Body> out = new ArrayList<>(seen.size());
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        for (Entity e : seen) {
            ids.add(e.getId());
            // Read, never taken: the body's own watchers are still owed whatever is new (its dirty marks stay as they are).
            var values = e.getEntityData().getNonDefaultValues();
            byte[] data = values == null ? new byte[0] : bytes(p, ClientboundSetEntityDataPacket.STREAM_CODEC, new ClientboundSetEntityDataPacket(e.getId(), values));
            byte[] worn = new byte[0];
            if (e instanceof LivingEntity living) {
                List<com.mojang.datafixers.util.Pair<EquipmentSlot, ItemStack>> has = new ArrayList<>();
                for (EquipmentSlot slot : EquipmentSlot.values()) if (!living.getItemBySlot(slot).isEmpty()) has.add(com.mojang.datafixers.util.Pair.of(slot, living.getItemBySlot(slot).copy()));
                if (!has.isEmpty()) worn = bytes(p, ClientboundSetEquipmentPacket.STREAM_CODEC, new ClientboundSetEquipmentPacket(e.getId(), has));
            }
            boolean sameData = Arrays.equals(data, w.data.put(e.getId(), data)), sameWorn = Arrays.equals(worn, w.worn.put(e.getId(), worn));
            out.add(new DoorPayloads.Body(e.getId(), e.getUUID(), BuiltInRegistries.ENTITY_TYPE.getId(e.getType()), e instanceof Player player ? player.getGameProfile().getName() : "",
                    e.getX(), e.getY(), e.getZ(), e.getYRot(), e.getXRot(), e.getYHeadRot(), e.onGround(), sameData ? new byte[0] : data, sameWorn ? new byte[0] : worn));
        }
        w.data.keySet().retainAll(ids);
        w.worn.keySet().retainAll(ids);
        Net.send(p, new DoorPayloads.Bodies(w.view, out));
    }

    // ---- walking through ----------------------------------------------------------------------------------------

    /** Looks whether a watcher walked through their doorway since the last tick, and takes them through. Whether they went. */
    private static boolean cross(MinecraftServer server, ServerPlayer p, Watch w, int now) {
        double[] at = {p.getX(), p.getY(), p.getZ()}, last = w.last;
        w.last = at;
        if (last == null || Math.abs(at[0] - last[0]) + Math.abs(at[2] - last[2]) > STRIDE) return false;
        // A door that takes them through with the screen dark is solid: whoever walks into it has gone as far as they can.
        ShipDoor.Frame line = w.fade && w.inside ? new ShipDoor.Frame(w.here.x() - w.here.ox() * PRESSED, w.here.y(), w.here.z() - w.here.oz() * PRESSED, w.here.ox(), w.here.oz()) : w.here;
        // A crossing that came too soon after the last still stands while they are past the line, and is taken when the wait is over.
        boolean past = w.inside ? line.out(at[0], at[2]) > 0 : line.out(at[0], at[2]) < 0;
        if (!line.crossed(last, at, w.inside) && !(w.owed && past)) {
            w.owed &= past;
            return false;
        }
        w.owed = false;
        if (p.isPassenger()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.door.riding");
            return stays(p, w);
        }
        if (p.isSleeping()) return stays(p, w);
        if (now - stepped.get().getOrDefault(p.getUUID(), -ShipDoor.AGAIN) < ShipDoor.AGAIN) {
            w.owed = true;
            return false;
        }
        if (w.pass != null) return through(server, p, w, at, now);
        ShipEntity ship = ship(server, w);
        if (ship == null || !state(server, ship, w.plot).open()) return stays(p, w);
        stepped.get().put(p.getUUID(), now);
        watches.get().remove(p.getUUID());
        List<CreatureEntity> pack = companions(p);
        if (w.fade) {
            // As doors always took anyone through: dark, to where the door puts them, and light again.
            Net.send(p, new DoorPayloads.Shut(w.view));
            Rides.through(p, Optional.empty(), () -> {
                if (w.inside ? Interiors.plotOf(p) == w.plot && Interiors.leave(p, false) : ship.isAlive() && p.level() == ship.level() && Interiors.enter(p, ship)) follow(server, p, ship, w, pack);
            });
            return true;
        }
        double[] to = w.here.lands(w.there, at[0], at[1], at[2]);
        float yaw = w.here.yaw(w.there, p.getYRot());
        Net.send(p, new DoorPayloads.Go(++counts.get()[1], w.view, w.far.location()));
        if (w.inside) Interiors.stepOut(p, ship, to, yaw);
        else Interiors.stepIn(p, ship, w.plot, to, yaw);
        follow(server, p, ship, w, pack);
        // The way back is watched from the same tick, so what is behind them is sent at once.
        Watch back = consider(server, p);
        here(server, p);
        if (back != null) back.last = null;
        return true;
    }

    /** Takes a watcher through an open way that isn't a landed ship's door. Whether they went. */
    private static boolean through(MinecraftServer server, ServerPlayer p, Watch w, double[] at, int now) {
        Pass way = pass(p).filter(w.pass::same).orElse(null);
        ServerLevel far = server.getLevel(w.far);
        if (way == null || far == null) return stays(p, w);
        stepped.get().put(p.getUUID(), now);
        watches.get().remove(p.getUUID());
        List<CreatureEntity> pack = Boarding.crossing(p, way.plot, companions(p));
        double[] to = w.here.lands(w.there, at[0], at[1], at[2]);
        float yaw = w.here.yaw(w.there, p.getYRot());
        Vec3 by = vec(w.there.at(1.5, 0, 0));
        java.util.function.Consumer<Pass> go = open -> {
            open.step.go(p, to, yaw);
            for (CreatureEntity c : pack) if (c.isAlive() && !c.isRemoved()) CompanionRecall.bring(c, far, BlockPos.containing(by));
        };
        if (w.fade) {
            Net.send(p, new DoorPayloads.Shut(w.view));
            // Set down clear of the door's own blocks, which are solid with the screen dark.
            to[0] = by.x;
            to[1] = by.y;
            to[2] = by.z;
            Rides.through(p, Optional.empty(), () -> {
                // It may have shut while the screen went dark.
                if (p.level().dimension() == w.near && Interiors.plotOf(p) == w.plot) pass(p).filter(way::same).ifPresent(go);
            });
            return true;
        }
        Net.send(p, new DoorPayloads.Go(++counts.get()[1], w.view, w.far.location()));
        go.accept(way);
        Watch back = consider(server, p);
        here(server, p);
        if (back != null) back.last = null;
        return true;
    }

    private static Vec3 vec(double[] a) {
        return new Vec3(a[0], a[1], a[2]);
    }

    /** Tells a watcher who walked into their doorway that it won't take them, so that nothing holds them there. Always false. */
    private static boolean stays(ServerPlayer p, Watch w) {
        if (!w.fade) Net.send(p, new DoorPayloads.Stay(w.view));
        return false;
    }

    /**
     * The companions that go through a doorway with their owner: theirs that travel with them and are near and on their feet. One
     * too big for the doorway stays, and they are told.
     */
    private static List<CreatureEntity> companions(ServerPlayer p) {
        List<CreatureEntity> out = new ArrayList<>();
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(ShipDoor.FAR),
                c -> c.isAlive() && !c.isDowned() && !c.isVehicle() && !c.isPassenger() && p.getUUID().equals(c.getOwnerUUID()) && c.travelsWithOwner())) {
            if (c.getBbWidth() > ShipDoor.WIDE - 0.1 || c.getBbHeight() > ShipDoor.HIGH) Notify.bar(p, Notify.Tone.NOTE, "voyage.board.too_big", c.getDisplayName());
            else out.add(c);
        }
        return out;
    }

    /**
     * Brings a player's companions after them, in the tick they went through, so that none is ever alone on the other side. They
     * arrive where the door has always put anyone, never in the doorway, whose blocks are solid to them.
     */
    private static void follow(MinecraftServer server, ServerPlayer p, ShipEntity ship, Watch w, List<CreatureEntity> pack) {
        if (pack.isEmpty() || p.level().dimension() != w.far) return;
        Vec3 at;
        if (w.inside) at = ship.step(p);
        else {
            Rooms.Entry in = Interiors.shellOf(server, w.plot).entry();
            Rooms.Corner c = Rooms.corner(w.plot);
            at = in == null ? p.position() : new Vec3(c.x() + in.x(), c.y() + in.y(), c.z() + in.z());
        }
        for (CreatureEntity c : pack) if (c.isAlive() && !c.isRemoved()) CompanionRecall.bring(c, p.serverLevel(), BlockPos.containing(at));
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    /** Looks for doorways and walks whoever has gone through one, now. */
    public static void forTestsTick(MinecraftServer server) {
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
            Watch w = watches.get().get(p.getUUID());
            if (w != null && !holds(server, p, w, true)) {
                end(p, w);
                w = null;
            }
            if (w == null) w = consider(server, p);
            here(server, p);
            if (w != null) cross(server, p, w, server.getTickCount());
        }
    }

    /** Whether a player watches a doorway, and from inside the ship. */
    public static Optional<Boolean> forTestsWatches(ServerPlayer p) {
        return Optional.ofNullable(watches.get().get(p.getUUID())).map(w -> w.inside);
    }

    /** The doorway on a ship's hull, where it stands. */
    public static ShipDoor.Frame forTestsHull(ShipEntity ship) {
        return ShipDoor.placed(ShipDoor.onHull(ship.model().ramps().get(0)), ship.getX(), ship.getY(), ship.getZ(), ship.getYRot());
    }

    /** Whom a watcher is sent of the far side. */
    public static List<Entity> forTestsBodies(ServerPlayer p) {
        Watch w = watches.get().get(p.getUUID());
        return w == null ? List.of() : seen(p.server.getLevel(w.far), new Vec3(w.there.x(), w.there.y(), w.there.z()), w.shipId, p);
    }

    /** The doorway a player watches, on its other side. */
    public static Optional<ShipDoor.Frame> forTestsFar(ServerPlayer p) {
        return Optional.ofNullable(watches.get().get(p.getUUID())).map(w -> w.there);
    }

    /** Whether a ship's doorway stands open, with nothing in it. */
    public static ShipDoor.State forTestsState(ShipEntity ship, int plot) {
        return state(ship.getServer(), ship, plot);
    }

    /** The doorway a player watches, where they are. */
    public static Optional<ShipDoor.Frame> forTestsDoor(ServerPlayer p) {
        return Optional.ofNullable(watches.get().get(p.getUUID())).map(w -> w.here);
    }

    /** How many chunks of the far side a watcher has been sent, and how many are still owed. */
    public static int[] forTestsSent(ServerPlayer p) {
        Watch w = watches.get().get(p.getUUID());
        return w == null ? new int[2] : new int[]{w.sent.size(), w.queue.size()};
    }

    public static void forTestsAsk(ServerPlayer p, boolean see, int chunks) {
        ask(p, new DoorPayloads.Ask(see, chunks, true));
    }

    /** Lets a player go through again at once. */
    public static void forTestsRested(ServerPlayer p) {
        stepped.get().remove(p.getUUID());
    }
}
