package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The tribes that packed up their camp ({@link TribeMove#pack}), in world data {@code primordia_tribe_moves}: from the packing
 * until the last hut is set out at the new camp. A tribe that isn't moving has no entry.
 */
final class TribeMoves extends WorldStore<Map<UUID, TribeMoves.Move>> {
    static final String NAME = "primordia_tribe_moves";

    /**
     * One move.
     *
     * @param underway whether the Totem is still packed; after that the huts are set out one by one
     * @param from     where the Totem stood, from which the huts keep their places
     * @param huts     the orders of the packed huts not yet set out again
     */
    record Move(boolean underway, BlockPos from, List<UUID> huts) {
        static final Codec<Move> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.flag("Underway").forGetter(Move::underway),
                BlockPos.CODEC.fieldOf("From").forGetter(Move::from),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID), "Huts", List.of()).forGetter(Move::huts)).apply(i, Move::new));
    }

    private static final Codec<Map<UUID, Move>> CODEC = WorldCodecs.map(WorldCodecs.UUID_TEXT, Move.CODEC);
    static final Kind<Map<UUID, Move>, TribeMoves> KIND = WorldStore.kind(NAME, SaveFormats.TRIBE_MOVES, CODEC, Map::of, TribeMoves::new);

    private TribeMoves(Map<UUID, Move> moves) {
        super(KIND, moves);
    }

    static Map<UUID, Move> all(MinecraftServer server) { return KIND.get(server).get(); }

    static Optional<Move> of(MinecraftServer server, UUID tribe) { return Optional.ofNullable(all(server).get(tribe)); }

    static void put(MinecraftServer server, UUID tribe, Move m) { KIND.get(server).update(all -> WorldCodecs.with(all, tribe, m)); }

    static void end(MinecraftServer server, UUID tribe) {
        if (all(server).containsKey(tribe)) KIND.get(server).update(all -> WorldCodecs.without(all, tribe));
    }
}
