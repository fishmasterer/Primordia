package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownHallBlock;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The insides of ships ({@code docs/ship-interiors.md}). They are rooms in a world of their own ({@link Rooms}), so whoever
 * is inside travels with the ship without being moved. The rule above all: nobody is ever stuck or lost inside, and nothing
 * left inside goes without the wreck saying so.
 */
public final class Interiors {
    private Interiors() {}

    private static final ResourceLocation NAME = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "aboard");
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, NAME);

    /** The shell. Nobody breaks, moves or blows up any of it, and it has no items. */
    public static final DeferredBlock<Block> WALL = Voyage.BLOCKS.register("ship_wall", () -> new Block(shell()));
    public static final DeferredBlock<Block> LAMP = Voyage.BLOCKS.register("ship_lamp", () -> new Block(shell().lightLevel(s -> 15)));
    public static final DeferredBlock<DoorBlock> DOOR = Voyage.BLOCKS.register("ship_door", () -> new DoorBlock(shell()));

    /** How long a ship that isn't loaded is waited for at the door, in ticks. */
    private static final int WAIT = 100;
    private static final int FLOAT = 20 * 240;

    /**
     * What is known of a plot apart from the ship's record.
     *
     * @param owner whose ship it is
     * @param dim   where the ship was last seen
     */
    record Plot(UUID owner, String dim, BlockPos pos) {
        CompoundTag write(int n) {
            CompoundTag t = new CompoundTag();
            t.putInt("Plot", n);
            t.putUUID("Owner", owner);
            t.putString("Dim", dim);
            t.putLong("Pos", pos.asLong());
            return t;
        }

        static Plot read(CompoundTag t) {
            return new Plot(t.getUUID("Owner"), t.getString("Dim"), BlockPos.of(t.getLong("Pos")));
        }
    }

    /** Players at the door of a ship that is still loading, and the tick they are taken home instead. */
    private static final ServerScoped<Map<UUID, Integer>> waiting = ServerScoped.perPlayer(HashMap::new); // memory-only: a few seconds; use the door again

    private static BlockBehaviour.Properties shell() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).noLootTable()
                .pushReaction(PushReaction.BLOCK).isValidSpawn((s, l, p, t) -> false);
    }

    static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent e) -> open(e.getServer()));
        WorldClock.everyPlayer(20, Interiors::second);
        WorldClock.everyPlayer(5, p -> {
            if (waiting.get().containsKey(p.getUUID())) leave(p, false);
        });
        // The game sends every player the overworld's border, wherever they are.
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> border(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> border(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (is(e.getEntity().level()) && e.getEntity() instanceof Player && e.getSource().getEntity() instanceof Player by && by != e.getEntity()) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerSetSpawnEvent e) -> {
            if (e.getSpawnLevel() == KEY) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.PortalSpawnEvent e) -> {
            if (e.getLevel() instanceof Level l && is(l)) e.setCanceled(true);
        });
        // The shell stays whole even for a player in creative.
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof Level l && is(l) && isShell(e.getState())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (!(e.getLevel() instanceof Level l) || !is(l)) return;
            BlockPos at = e.getPos();
            if (Rooms.pieceAt(at.getX(), at.getY(), at.getZ()) == Rooms.Piece.FREE && !(e.getPlacedBlock().getBlock() instanceof TownHallBlock)) return;
            e.setCanceled(true);
            if (e.getEntity() instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.not_here");
        });
    }

    private static boolean isShell(BlockState s) {
        return s.is(WALL.get()) || s.is(LAMP.get()) || s.is(DOOR.get());
    }

    /** Opens the world of rooms as the server starts, before anyone can log in to it. */
    private static void open(MinecraftServer server) {
        if (server.getLevel(KEY) != null) return;
        var reg = server.registryAccess();
        var type = reg.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(ResourceKey.<DimensionType>create(Registries.DIMENSION_TYPE, NAME));
        var biome = reg.lookupOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, NAME));
        Deep.openLevel(server, KEY, new LevelStem(type, new FlatLevelSource(new FlatLevelGeneratorSettings(Optional.empty(), biome, List.of()))));
    }

    public static boolean is(Level level) {
        return level != null && level.dimension() == KEY;
    }

    private static ServerLevel level(MinecraftServer server) {
        return java.util.Objects.requireNonNull(server.getLevel(KEY), "The ships' insides aren't open");
    }

    private static void border(Player player) {
        if (player instanceof ServerPlayer p && is(p.level())) p.connection.send(new ClientboundInitializeBorderPacket(p.serverLevel().getWorldBorder()));
    }

    // ---- who is where -----------------------------------------------------------------------------------------

    /** The plot someone stands in, or 0 if they are not inside a ship. */
    public static int plotOf(Entity e) {
        return is(e.level()) ? Rooms.plotAt(e.getBlockX(), e.getBlockZ()) : 0;
    }

    /** Whether anyone is inside the ship with this plot. */
    static boolean anyone(MinecraftServer server, int plot) {
        return plot > 0 && server.getPlayerList().getPlayers().stream().anyMatch(p -> plotOf(p) == plot);
    }

    /** Whether the ship round someone inside is in this world: then it has to stay open. */
    public static boolean shipIn(ServerLevel level) {
        Voyage.Data d = null;
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            int n = plotOf(p);
            if (n == 0) continue;
            if (d == null) d = Voyage.Data.get(level.getServer());
            Plot x = d.plots.get(n);
            if (x != null && x.dim().equals(Voyage.dim(level)) && ship(d, n).isPresent()) return true;
        }
        return false;
    }

    /** The ship round a plot, if it is out in the world and whole. */
    private static Optional<ShipRecord> ship(Voyage.Data d, int plot) {
        return Optional.ofNullable(d.plots.get(plot)).flatMap(x -> d.ship(x.owner())).filter(r -> r.plot() == plot && !r.wrecked());
    }

    private static void seen(Voyage.Data d, int plot, UUID owner, ShipEntity ship) {
        Plot now = new Plot(owner, Voyage.dim(ship.level()), ship.blockPosition());
        if (!now.equals(d.plots.put(plot, now))) d.setDirty();
    }

    // ---- in and out -------------------------------------------------------------------------------------------

    /** Takes a player inside a ship they may board, from the ground or from their seat. Whether they went. */
    public static boolean enter(ServerPlayer p, ShipEntity ship) {
        Optional<String> no = Voyage.strangerRefusal(p, ship);
        Optional<ShipRecord> rec = ShipTools.record(ship);
        if (no.isEmpty() && (rec.isEmpty() || rec.get().design().of(dev.primordia.core.voyage.ship.ModuleKind.BAY_DOOR).isEmpty())) no = Optional.of("voyage.inside.no_door");
        if (no.isPresent() || !p.isAlive() || p.isSleeping()) {
            no.ifPresent(key -> Notify.bar(p, Notify.Tone.DANGER, key));
            return false;
        }
        Voyage.Data d = Voyage.Data.get(p.server);
        ShipRecord r = rec.get();
        if (r.plot() == 0) d.putShip(r = r.withPlot(++d.lastPlot));
        seen(d, r.plot(), r.owner(), ship);
        shell(p.server, r.plot());
        if (p.isPassenger()) {
            ShipTools.release(p);
            p.stopRiding();
        }
        toDoor(p, r.plot());
        Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.in", r.design().name());
        return true;
    }

    private static void toDoor(ServerPlayer p, int plot) {
        double[] at = Rooms.entry(plot);
        p.teleportTo(level(p.server), at[0], at[1], at[2], 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    /** Draws a plot's shell where it isn't there yet. What players put inside is never touched. */
    private static void shell(MinecraftServer server, int plot) {
        ServerLevel level = level(server);
        Rooms.Corner c = Rooms.corner(plot);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = 0; y < Rooms.HIGH; y++) for (int x = 0; x < Rooms.WIDE; x++) for (int z = 0; z < Rooms.LONG; z++) {
            Block b = switch (Rooms.piece(x, y, z)) {
                case WALL -> WALL.get();
                case LIGHT -> LAMP.get();
                case DOOR -> DOOR.get();
                case FREE -> null;
            };
            at.set(c.x() + x, c.y() + y, c.z() + z);
            if (b != null && !level.getBlockState(at).is(b)) level.setBlockAndUpdate(at, b.defaultBlockState());
        }
    }

    /**
     * Takes someone out by the door: beside the ship if it stands, to a free seat if it flies. A ship that isn't loaded is
     * waited for a few seconds, and if it can't be found they come out at its owner's pad.
     *
     * @param home whether they asked to go to the pad whatever the ship does
     */
    public static boolean leave(ServerPlayer p, boolean home) {
        int plot = plotOf(p);
        if (plot == 0) {
            waiting.get().remove(p.getUUID());
            return false;
        }
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<ShipRecord> r = ship(d, plot);
        if (home || r.isEmpty()) return toPad(p, d.plots.get(plot), home ? "voyage.inside.to_pad" : "voyage.inside.ship_gone");
        Optional<ShipEntity> body = Voyage.findBody(p.server, r.get());
        if (body.isEmpty()) {
            int now = p.server.getTickCount();
            Integer until = waiting.get().putIfAbsent(p.getUUID(), now + WAIT);
            if (until == null) Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.waiting");
            else if (now >= until) return toPad(p, d.plots.get(plot), "voyage.inside.not_found");
            keep(p.server, d.plots.get(plot));
            return false;
        }
        waiting.get().remove(p.getUUID());
        ShipEntity ship = body.get();
        ServerLevel out = (ServerLevel) ship.level();
        if (ship.onGround() || ship.work() != null) {
            Vec3 at = ship.getDismountLocationForPassenger(p);
            p.teleportTo(out, at.x, at.y, at.z, ship.getYRot(), 0);
            p.resetFallDistance();
            return true;
        }
        if (ship.getPassengers().size() >= ship.stats().seats()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.no_seat");
            return false;
        }
        Jumps.hold(out, ship.blockPosition());
        p.teleportTo(out, ship.getX(), ship.getY() + 0.5, ship.getZ(), ship.getYRot(), 0);
        p.resetFallDistance();
        Jumps.seatSoon(p, ship.getUUID(), out, -1);
        return true;
    }

    /** Puts someone at the pad of the ship's owner, or home if there is none. */
    private static boolean toPad(ServerPlayer p, Plot plot, String why) {
        waiting.get().remove(p.getUUID());
        Optional<Voyage.Site> pad = plot == null ? Optional.empty()
                : RivalCities.townOf(p.server, plot.owner()).flatMap(t -> Voyage.Data.get(p.server).pad(t.id()));
        ServerLevel to = pad.map(s -> Jumps.level(p.server, s.dim())).orElse(null);
        if (to == null) Planets.sendHome(p);
        else p.teleportTo(to, pad.get().pos().getX() + 1.5, pad.get().pos().getY() + 1, pad.get().pos().getZ() + 0.5, p.getYRot(), 0);
        p.resetFallDistance();
        Notify.bar(p, Notify.Tone.NOTE, why);
        return true;
    }

    /** Keeps the place a ship was last seen loaded for a while, so that it goes on being there. */
    private static void keep(MinecraftServer server, Plot plot) {
        ServerLevel at = plot == null ? null : Jumps.level(server, plot.dim());
        if (at != null) Jumps.hold(at, plot.pos());
    }

    /** Once a second for each player inside a ship: the ship stays loaded, and nobody is left without one or outside the walls. */
    private static void second(ServerPlayer p) {
        int plot = plotOf(p);
        if (!is(p.level()) || !p.isAlive()) return;
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<ShipRecord> r = ship(d, plot);
        if (r.isEmpty()) {
            if (!p.isSpectator()) toPad(p, d.plots.get(plot), "voyage.inside.ship_gone");
            return;
        }
        UUID owner = r.get().owner();
        Voyage.findBody(p.server, r.get()).ifPresent(s -> seen(d, plot, owner, s));
        keep(p.server, d.plots.get(plot));
        Rooms.Corner c = Rooms.corner(plot);
        AABB room = new AABB(c.x(), c.y(), c.z(), c.x() + Rooms.WIDE, c.y() + Rooms.HIGH, c.z() + Rooms.LONG);
        if (!p.isSpectator() && !room.contains(p.getX(), p.getY() + 0.1, p.getZ())) toDoor(p, plot);
    }

    // ---- when the ship goes -----------------------------------------------------------------------------------

    /** The ship round a plot was destroyed: whoever is inside is put at the wreck, and what the containers held falls there. */
    static void wrecked(ServerLevel level, ShipEntity ship) {
        int plot = ShipTools.record(ship).map(ShipRecord::plot).orElse(0);
        if (plot == 0) return;
        for (ServerPlayer p : List.copyOf(level(level.getServer()).players())) {
            if (plotOf(p) != plot) continue;
            waiting.get().remove(p.getUUID());
            p.teleportTo(level, ship.getX(), ship.getY() + 0.5, ship.getZ(), p.getYRot(), 0);
            p.resetFallDistance();
            if (!Deep.is(level)) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, FLOAT, 0, false, false));
            Notify.bar(p, Notify.Tone.DANGER, "voyage.inside.wrecked");
        }
        for (BlockEntity be : List.copyOf(chunk(level.getServer(), plot).getBlockEntities().values())) {
            if (be instanceof Container c) for (int i = 0; i < c.getContainerSize(); i++) drop(ship, c.removeItemNoUpdate(i));
            else {
                var items = be.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), null);
                if (items != null) for (int i = 0; i < items.getSlots(); i++) drop(ship, items.extractItem(i, Integer.MAX_VALUE, false));
            }
            be.setChanged();
        }
    }

    private static void drop(ShipEntity ship, ItemStack s) {
        if (!s.isEmpty()) ship.spawnAtLocation(s, 0.5f);
    }

    private static net.minecraft.world.level.chunk.LevelChunk chunk(MinecraftServer server, int plot) {
        Rooms.Corner c = Rooms.corner(plot);
        return level(server).getChunk(c.x() >> 4, c.z() >> 4);
    }

    /** Why a ship can't be scrapped yet for what is inside it, as a message key, if it can't: a block, a creature or a thing. */
    static Optional<String> leftInside(MinecraftServer server, int plot) {
        if (plot == 0) return Optional.empty();
        if (anyone(server, plot)) return Optional.of("voyage.inside.someone");
        var chunk = chunk(server, plot);
        Rooms.Corner c = Rooms.corner(plot);
        for (BlockPos at : BlockPos.betweenClosed(c.x(), c.y(), c.z(), c.x() + Rooms.WIDE - 1, c.y() + Rooms.HIGH - 1, c.z() + Rooms.LONG - 1))
            if (Rooms.pieceAt(at.getX(), at.getY(), at.getZ()) == Rooms.Piece.FREE && !chunk.getBlockState(at).isAir()) return Optional.of("voyage.inside.not_empty");
        ServerLevel level = level(server);
        ChunkPos pos = chunk.getPos();
        // Things that aren't blocks come back from disk a moment after the ground does.
        if (!level.areEntitiesLoaded(pos.toLong())) {
            Jumps.hold(level, pos.getMiddleBlockPosition(Rooms.FLOOR));
            return Optional.of("voyage.inside.looking");
        }
        AABB room = new AABB(c.x(), c.y(), c.z(), c.x() + Rooms.WIDE, c.y() + Rooms.HIGH, c.z() + Rooms.LONG);
        return level.getEntities((Entity) null, room, e -> !(e instanceof Player)).isEmpty() ? Optional.empty() : Optional.of("voyage.inside.not_empty");
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** A plot's room round a player who need not have a ship. Spectators may stay. */
    public static void forTestsRoom(ServerPlayer p, int plot) {
        shell(p.server, plot);
        p.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        toDoor(p, plot);
    }

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    /** Gives up waiting for a ship at the door now. */
    public static void forTestsWaited(ServerPlayer p) {
        waiting.get().replaceAll((id, t) -> id.equals(p.getUUID()) ? 0 : t);
        leave(p, false);
    }

    public static boolean forTestsDoor(ServerPlayer p, ShipEntity ship, Vec3 clicked) {
        return ship.onDoor(p, clicked);
    }

    /** The way out. Sneaking goes to the owner's pad instead, so there is always one. */
    public static class DoorBlock extends Block {
        DoorBlock(Properties props) {
            super(props);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p) leave(p, p.isSecondaryUseActive());
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
