package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.Relation;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Where the people of the town that holds a city have placed or broken a block in it (docs/city-look.md, "Building in a city you hold").
 * The city's own work, when it is mended, takes another look or grows, leaves those places as they are, also where a block was taken away.
 * What besiegers break isn't kept: that is put right.
 */
public final class CityHands {
    private CityHands() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (BlockEvent.EntityPlaceEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level)) return;
            if (e instanceof BlockEvent.EntityMultiPlaceEvent many) note(p, level, many.getReplacedBlockSnapshots().stream().map(BlockSnapshot::getPos).toList());
            else note(p, level, List.of(e.getPos()));
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (BlockEvent.BreakEvent e) -> {
            if (e.getPlayer() instanceof ServerPlayer p && e.getLevel() instanceof ServerLevel level) note(p, level, whole(level, e.getPos(), e.getState()));
        });
    }

    /** A door, a tall plant or a bed goes with its other half. */
    private static List<BlockPos> whole(ServerLevel level, BlockPos at, BlockState s) {
        if (!s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && !s.hasProperty(BlockStateProperties.BED_PART)) return List.of(at);
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(at), java.util.Arrays.stream(Direction.values()).map(at::relative).filter(o -> level.getBlockState(o).is(s.getBlock()))).toList();
    }

    private static void note(ServerPlayer p, ServerLevel level, List<BlockPos> at) {
        for (BlockPos pos : at)
            Claims.ownerAt(p.server, level.dimension(), pos).filter(o -> o.kind().equals(Claimant.CITY) && RivalCities.holder(p.server, o.id()).isPresent()
                    && Claims.buildRelation(p.server, p.getUUID(), o) == Relation.MEMBER).ifPresent(o -> Data.get(p.server).add(o.id(), pos));
    }

    /** Whether its holders changed this very block. */
    public static boolean touched(MinecraftServer server, UUID city, BlockPos at) {
        return in(server, city, at.getX(), at.getZ()).contains(at.asLong());
    }

    /** Whether they changed anything above or below this spot. */
    public static boolean column(MinecraftServer server, UUID city, int x, int z) {
        for (long l : in(server, city, x, z)) if (BlockPos.getX(l) == x && BlockPos.getZ(l) == z) return true;
        return false;
    }

    /** As if a holder had changed this block. */
    public static void forTestsTouch(MinecraftServer server, UUID city, BlockPos at) {
        Data.get(server).add(city, at);
    }

    private static Set<Long> in(MinecraftServer server, UUID city, int x, int z) {
        return Data.get(server).get().getOrDefault(city, Map.of()).getOrDefault(ChunkPos.asLong(x >> 4, z >> 4), Set.of());
    }

    /** Each city's places by chunk, so that one more block copies little. */
    public static final class Data extends WorldStore<Map<UUID, Map<Long, Set<Long>>>> {
        public static final String NAME = "primordia_city_hands";
        private static final Codec<Map<Long, Set<Long>>> PLACES = Codec.LONG_STREAM.xmap(
                s -> s.boxed().collect(Collectors.groupingBy(l -> ChunkPos.asLong(BlockPos.getX(l) >> 4, BlockPos.getZ(l) >> 4), Collectors.toUnmodifiableSet())),
                m -> m.values().stream().flatMap(Set::stream).mapToLong(Long::longValue).sorted());
        static final Codec<Map<UUID, Map<Long, Set<Long>>>> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, PLACES), "Cities", Map.<UUID, Map<Long, Set<Long>>>of()).codec();
        public static final Kind<Map<UUID, Map<Long, Set<Long>>>, Data> KIND = WorldStore.kind(NAME, SaveFormats.CITY_HANDS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Map<Long, Set<Long>>> m) {
            super(KIND, m);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        void add(UUID city, BlockPos at) {
            if (get().getOrDefault(city, Map.of()).getOrDefault(ChunkPos.asLong(at), Set.of()).contains(at.asLong())) return;
            update(m -> {
                Map<Long, Set<Long>> chunks = new HashMap<>(m.getOrDefault(city, Map.of()));
                Set<Long> here = new HashSet<>(chunks.getOrDefault(ChunkPos.asLong(at), Set.of()));
                here.add(at.asLong());
                chunks.put(ChunkPos.asLong(at), here);
                return WorldCodecs.with(m, city, chunks);
            });
        }

        void remove(UUID city) {
            if (get().containsKey(city)) update(m -> WorldCodecs.without(m, city));
        }
    }
}
