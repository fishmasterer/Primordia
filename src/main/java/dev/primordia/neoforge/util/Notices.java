package dev.primordia.neoforge.util;

import com.mojang.serialization.Codec;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Messages kept for a player who is not here to read them, shown in chat when they next log in
 * ({@code primordia_notices}). Used when the world closes on something that ends without them: a festival that broke
 * up, a raid the guards settled. A player keeps at most {@value #KEEP}; older ones drop off.
 */
public final class Notices extends WorldStore<Map<UUID, List<Component>>> {
    public static final String NAME = "primordia_notices";
    static final int KEEP = 10;

    static final Codec<Map<UUID, List<Component>>> CODEC = WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.list(ComponentSerialization.CODEC));
    public static final Kind<Map<UUID, List<Component>>, Notices> KIND = WorldStore.kind(NAME, SaveFormats.NOTICES, CODEC, Map::of, Notices::new);
    public static final Factory<Notices> FACTORY = KIND.factory();

    private Notices(Map<UUID, List<Component>> waiting) {
        super(KIND, waiting);
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) deliver(p);
        });
    }

    /** Keeps {@code msg} for each player in {@code players}, to read at their next login. */
    public static void later(MinecraftServer server, Collection<UUID> players, Component msg) {
        KIND.get(server).update(m -> {
            Map<UUID, List<Component>> out = m;
            for (UUID id : players) {
                List<Component> list = WorldCodecs.plus(out.getOrDefault(id, List.of()), msg);
                if (list.size() > KEEP) list = List.copyOf(list.subList(list.size() - KEEP, list.size()));
                out = WorldCodecs.with(out, id, list);
            }
            return out;
        });
    }

    /** What is waiting for a player. */
    public static List<Component> waiting(MinecraftServer server, UUID player) {
        return KIND.get(server).get().getOrDefault(player, List.of());
    }

    /** Shows a player what was kept for them, and forgets it. */
    public static void deliver(ServerPlayer p) {
        List<Component> mine = waiting(p.server, p.getUUID());
        if (mine.isEmpty()) return;
        KIND.get(p.server).update(m -> WorldCodecs.without(m, p.getUUID()));
        mine.forEach(p::sendSystemMessage);
    }
}
