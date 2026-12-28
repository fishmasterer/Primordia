package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.fight.BoardRules;
import dev.primordia.core.voyage.ship.Bursts;
import dev.primordia.core.voyage.ship.Inside;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The burst panels in the rooms of players' ships ({@link Bursts}): each stands for a system the ship has power knocked out of, for
 * as long as it has. Only rooms with someone in them have any. The ship alone knows what is out; a panel is only how its wall looks,
 * so nothing of this is saved, and one a crash left behind closes the next time its rooms are looked after.
 */
public final class BurstPanels {
    private BurstPanels() {}

    /** The burst panels of each plot. */
    private static final ServerScoped<Map<Integer, Map<PowerSystem, BlockPos>>> burst = ServerScoped.of(HashMap::new); // memory-only: follows the ship

    /** Players fixing a panel: which, the ticks held and the tick of their last use. */
    private record Fixing(BlockPos at, int held, long last) {}

    private static final ServerScoped<Map<UUID, Fixing>> fixing = ServerScoped.perPlayer(HashMap::new); // memory-only: seconds

    static void register() {
        WorldClock.every(10, server -> {
            ServerLevel in = Interiors.level(server);
            java.util.Set<Integer> plots = new java.util.HashSet<>(burst.get().keySet());
            for (ServerPlayer p : in.players()) if (Interiors.plotOf(p) > 0 && !Boarding.hostile(Interiors.plotOf(p))) plots.add(Interiors.plotOf(p));
            for (int plot : plots) {
                look(server, plot);
                for (BlockPos at : burst.get().getOrDefault(plot, Map.of()).values()) smoulder(in, at);
            }
        });
    }

    /** Has the panels of a plot's rooms agree with what is out on its ship. */
    static void look(MinecraftServer server, int plot) {
        ServerLevel in = Interiors.level(server);
        Rooms.Shell shell = Interiors.shellOf(server, plot);
        boolean anyone = in.players().stream().anyMatch(p -> Interiors.plotOf(p) == plot);
        ShipEntity ship = anyone ? Interiors.body(server, plot).orElse(null) : null;
        Map<PowerSystem, BlockPos> now = burst.get().get(plot);
        if (now == null) {
            if (!anyone) return;
            burst.get().put(plot, now = new EnumMap<>(PowerSystem.class));
            for (Rooms.Spot s : shell.all(Rooms.Piece.WALL)) close(in, plot, shell, Interiors.place(plot, s)); // left by a crash
        }
        for (PowerSystem sys : PowerSystem.values()) {
            BlockPos at = now.get(sys);
            boolean out = ship != null && ship.knocked(sys) > 0;
            if (at != null && (!out || !(in.getBlockState(at).getBlock() instanceof Interiors.WallBlock))) {
                now.remove(sys);
                close(in, plot, shell, at);
            } else if (at != null) open(in, at); // redrawn as someone came in
            else if (out) {
                Rooms.Corner c = Rooms.corner(plot);
                java.util.List<Rooms.Spot> taken = now.values().stream().map(b -> new Rooms.Spot(b.getX() - c.x(), b.getY() - c.y(), b.getZ() - c.z())).toList();
                Optional<BlockPos> next = Bursts.panel(ship.design(), shell, sys, taken, s -> in.getBlockState(Interiors.place(plot, s)).isAir()).map(s -> Interiors.place(plot, s));
                if (next.isEmpty()) continue; // no wall is free: it mends itself all the same
                now.put(sys, next.get());
                open(in, next.get());
                in.playSound(null, next.get(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.7f, 1.6f);
                for (ServerPlayer p : in.players()) if (Interiors.plotOf(p) == plot) Notify.bar(p, Notify.Tone.DANGER, "voyage.inside.burst." + sys.id());
            }
        }
        if (!anyone) burst.get().remove(plot);
    }

    /** Sparks and smoke, so that it is found from across the room. */
    private static void smoulder(ServerLevel in, BlockPos at) {
        BlockState s = in.getBlockState(at);
        if (!(s.getBlock() instanceof Interiors.WallBlock)) return;
        Vec3 front = Vec3.atCenterOf(at).relative(s.getValue(Interiors.PanelBlock.FACING), 0.65);
        in.sendParticles(ParticleTypes.ELECTRIC_SPARK, front.x, front.y, front.z, 4, 0.2, 0.2, 0.2, 0.15);
        in.sendParticles(ParticleTypes.SMOKE, front.x, front.y + 0.2, front.z, 3, 0.15, 0.1, 0.15, 0.01);
        if (in.random.nextInt(3) == 0) in.playSound(null, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.15f, 1.8f);
    }

    private static void open(ServerLevel in, BlockPos at) {
        BlockState s = in.getBlockState(at);
        if (s.getBlock() instanceof Interiors.WallBlock && s.getValue(Interiors.WallBlock.DETAIL) != Inside.Detail.BURST) in.setBlock(at, s.setValue(Interiors.WallBlock.DETAIL, Inside.Detail.BURST), Interiors.QUIET);
    }

    /** Puts a wall back as its room has it, if it is loaded; going in draws the rooms again otherwise. */
    private static void close(ServerLevel in, int plot, Rooms.Shell shell, BlockPos at) {
        if (!in.isLoaded(at)) return;
        BlockState s = in.getBlockState(at);
        if (!(s.getBlock() instanceof Interiors.WallBlock) || s.getValue(Interiors.WallBlock.DETAIL) != Inside.Detail.BURST) return;
        Rooms.Corner c = Rooms.corner(plot);
        Inside.Look look = shell.looks().get(new Rooms.Spot(at.getX() - c.x(), at.getY() - c.y(), at.getZ() - c.z()));
        in.setBlock(at, s.setValue(Interiors.WallBlock.DETAIL, look == null ? Inside.Detail.NONE : look.detail()), Interiors.QUIET);
    }

    /** Someone uses a burst panel, which holding Use does again and again. After {@link Bursts#FIX_TICKS} of it the system has its power back. */
    static void use(ServerPlayer p, BlockPos at) {
        int plot = Interiors.plotOf(p);
        PowerSystem sys = burst.get().getOrDefault(plot, Map.of()).entrySet().stream().filter(e -> e.getValue().equals(at)).map(Map.Entry::getKey).findFirst().orElse(null);
        ShipEntity ship = Interiors.body(p.server, plot).orElse(null);
        if (sys == null || ship == null || p.isSpectator()) return;
        boolean free = p.hasInfiniteMaterials() || AddOns.has(ship, dev.primordia.core.voyage.ship.AddOn.FUSE_BOX);
        if (!free && iron(p.getInventory()) < 0 && iron(ship.bay()) < 0) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.burst.iron");
            return;
        }
        ServerLevel in = p.serverLevel();
        long now = in.getGameTime();
        Fixing f = fixing.get().get(p.getUUID());
        int held = f != null && f.at().equals(at) ? BoardRules.held(f.held(), f.last(), now) : 0;
        if (held < Bursts.FIX_TICKS) {
            fixing.get().put(p.getUUID(), new Fixing(at.immutable(), held, now));
            Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.burst.fixing", held * 100 / Bursts.FIX_TICKS);
            Vec3 front = Vec3.atCenterOf(at).relative(in.getBlockState(at).getValue(Interiors.PanelBlock.FACING), 0.6);
            in.sendParticles(ParticleTypes.ELECTRIC_SPARK, front.x, front.y, front.z, 3, 0.15, 0.15, 0.15, 0.05);
            if (held % 12 < 4) in.playSound(null, at, SoundEvents.COPPER_HIT, SoundSource.BLOCKS, 0.6f, 1.3f);
            return;
        }
        fixing.get().remove(p.getUUID());
        if (!free) {
            // Their own first, then the hold's: whoever helps doesn't have to fetch it.
            Container from = iron(p.getInventory()) >= 0 ? p.getInventory() : ship.bay();
            from.removeItem(iron(from), Bursts.INGOTS);
            from.setChanged();
        }
        ship.fix(sys);
        look(p.server, plot);
        in.playSound(null, at, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.4f, 1.4f);
        for (ServerPlayer o : in.players()) if (Interiors.plotOf(o) == plot) told(o, sys);
        for (var e : ship.getPassengers()) if (e instanceof ServerPlayer o) told(o, sys);
    }

    private static void told(ServerPlayer p, PowerSystem sys) {
        Notify.bar(p, Notify.Tone.NEWS, "voyage.inside.burst.fixed", Component.translatable("primordia.ui.voyage.burst." + sys.id()));
    }

    /** The first slot with iron ingots, or -1. */
    private static int iron(Container c) {
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.IRON_INGOT)) return i;
        return -1;
    }

    /** One of the panels that are burst in a plot, if any is: always the same one while it is. */
    static Optional<BlockPos> first(int plot) {
        return burst.get().getOrDefault(plot, Map.of()).values().stream().findFirst();
    }

    /** Where the panel of a system stands burst in a plot, for tests. */
    public static Optional<BlockPos> forTestsAt(MinecraftServer server, int plot, PowerSystem sys) {
        look(server, plot);
        return Optional.ofNullable(burst.get().getOrDefault(plot, Map.of()).get(sys));
    }
}
