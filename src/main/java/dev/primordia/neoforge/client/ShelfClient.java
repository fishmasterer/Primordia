package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.FindShelf;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Side;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Shelves;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** The shelf of finds of the ship this player is inside ({@link FindShelf}), as the server told of it. {@link RoomDress} draws it. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ShelfClient {
    private ShelfClient() {}

    /** One niche and the globes in it, with their faces once they were drawn. */
    record Filled(Side side, List<FindShelf.World> worlds, Map<TextureAtlasSprite, List<BakedQuad>> faces) {}

    /** Read by the threads that draw chunks, so it is only ever swapped whole. */
    private static volatile Map<BlockPos, Filled> niches = Map.of();

    public static void told(int plot, FindShelf shelf) {
        Map<BlockPos, Filled> was = niches, now = new HashMap<>();
        if (plot > 0) {
            Rooms.Corner c = Rooms.corner(plot);
            for (int i = 0; i < shelf.niches().size(); i++) {
                FindShelf.Niche n = shelf.niches().get(i);
                int from = Math.min(shelf.worlds().size(), i * FindShelf.EACH), to = Math.min(shelf.worlds().size(), from + FindShelf.EACH);
                now.put(new BlockPos(c.x() + n.at().x(), c.y() + n.at().y(), c.z() + n.at().z()), new Filled(n.side(), shelf.worlds().subList(from, to), new ConcurrentHashMap<>()));
            }
        }
        niches = Map.copyOf(now);
        for (var all : List.of(was, now)) for (BlockPos p : all.keySet())
            Minecraft.getInstance().levelRenderer.setBlocksDirty(p.getX(), p.getY(), p.getZ(), p.getX(), p.getY(), p.getZ());
    }

    @Nullable
    static Filled at(BlockPos at) {
        return niches.get(at);
    }

    /** The world whose globe is looked at. */
    private static Optional<FindShelf.World> looked(BlockHitResult hit) {
        Filled n = niches.get(hit.getBlockPos());
        int slot = n == null ? -1 : Shelves.slot(n.side(), hit);
        return slot >= 0 && slot < n.worlds().size() ? Optional.of(n.worlds().get(slot)) : Optional.empty();
    }

    /** What is said of the globe that is looked at, if one is. */
    static Optional<Component> line(Minecraft mc, BlockHitResult hit) {
        return looked(hit).map(w -> Component.translatable("primordia.ui.voyage.look.globe", mc.options.keyUse.getTranslatedKeyMessage(),
                w.name().isEmpty() ? Component.translatable("primordia.ui.voyage.look.globe.home") : w.name()));
    }

    /** Opens the Journal on the world whose globe was used. Whether there was one. */
    public static boolean use(BlockHitResult hit) {
        Optional<FindShelf.World> w = looked(hit);
        w.ifPresent(x -> JournalScreen.requestWorld(x.id()));
        return w.isPresent();
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        niches = Map.of();
    }
}
