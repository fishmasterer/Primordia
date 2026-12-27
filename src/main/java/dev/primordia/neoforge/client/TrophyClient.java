package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Trophies;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.RoomView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** The pennants and plates on the walls of the ship this player is inside ({@link Trophies}), as the server told of them. {@link RoomDress} draws them. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class TrophyClient {
    private TrophyClient() {}

    /** What hangs on one side of a block, with its faces by the models they were made from. */
    record Seen(Trophies.Hung hung, Map<Object, List<BakedQuad>> faces) {}

    /** Read by the threads that draw chunks, so it is only ever swapped whole. */
    private static volatile Map<BlockPos, List<Seen>> walls = Map.of();

    public static void told(int plot, Trophies all) {
        Map<BlockPos, List<Seen>> was = walls, now = new HashMap<>();
        if (plot > 0) {
            Rooms.Corner c = Rooms.corner(plot);
            for (Trophies.Hung h : all.hung()) now.computeIfAbsent(new BlockPos(c.x() + h.at().x(), c.y() + h.at().y(), c.z() + h.at().z()), k -> new ArrayList<>()).add(new Seen(h, new ConcurrentHashMap<>()));
        }
        now.replaceAll((k, v) -> List.copyOf(v));
        walls = Map.copyOf(now);
        for (var m : List.of(was, now)) for (BlockPos p : m.keySet())
            Minecraft.getInstance().levelRenderer.setBlocksDirty(p.getX(), p.getY(), p.getZ(), p.getX(), p.getY(), p.getZ());
    }

    static List<Seen> at(BlockPos at) {
        return walls.getOrDefault(at, List.of());
    }

    /** What is said of the pennant or the plate that is looked at, if one is. */
    static Optional<Component> line(BlockHitResult hit) {
        for (Seen s : at(hit.getBlockPos())) {
            if (hit.getDirection() != RoomView.way(s.hung.side())) continue;
            int i = s.hung.pennant() ? 0 : Trophies.plate(hit.getLocation().y - hit.getBlockPos().getY());
            if (i >= s.hung.things().size()) return Optional.empty();
            Trophies.Thing t = s.hung.things().get(i);
            return Optional.of(t.ally() ? Component.translatable("primordia.ui.voyage.look.pennant", t.name()) : Component.translatable("primordia.ui.voyage.look.plate", t.name(), t.day()));
        }
        return Optional.empty();
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        walls = Map.of();
    }
}
