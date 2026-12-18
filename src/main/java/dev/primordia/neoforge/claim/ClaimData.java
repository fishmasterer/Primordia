package dev.primordia.neoforge.claim;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.claim.ClaimPolicy;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.LongStream;

/**
 * Every land claim in the world ({@code data/primordia_claims.dat} in the overworld). Kept for all dimensions in
 * one file, so it answers for unloaded chunks and offline owners. Changed only through {@link Claims}.
 *
 * <p>Saved as {@code Claims: [{Owner: "player/<uuid>", Dim: "minecraft:overworld", Chunks: [L; ...]}]} (chunks
 * packed like {@code ChunkPos.asLong}) and {@code Policies: [{Owner, Allies: [..], Outsiders: [..]}]}.
 */
public final class ClaimData extends WorldStore<ClaimMap> {
    public static final String NAME = "primordia_claims";

    /** One owner's chunks in one dimension. */
    private record Group(Claimant owner, String dim, long[] chunks) {}

    private static final Codec<Claimant> OWNER = WorldCodecs.byId(Claimant::parse, Claimant::key, "claimant");

    private static final Codec<Group> GROUP = RecordCodecBuilder.create(i -> i.group(
            OWNER.fieldOf("Owner").forGetter(Group::owner),
            WorldCodecs.field(Codec.STRING, "Dim", "").forGetter(Group::dim),
            WorldCodecs.field(Codec.LONG_STREAM.xmap(LongStream::toArray, LongStream::of), "Chunks", new long[0]).forGetter(Group::chunks)
    ).apply(i, Group::new));

    /** Unknown action names are dropped, as the old loader did. */
    private static final Codec<Set<ClaimAction>> ACTIONS = WorldCodecs.list(WorldCodecs.byId(ClaimAction::byName, ClaimAction::name, "claim action"))
            .xmap(l -> l.isEmpty() ? EnumSet.noneOf(ClaimAction.class) : EnumSet.copyOf(l), List::copyOf);

    private static final Codec<Map<Claimant, ClaimPolicy>> POLICIES = WorldCodecs.keyed(OWNER.fieldOf("Owner"),
            RecordCodecBuilder.mapCodec(i -> i.group(
                    WorldCodecs.field(ACTIONS, "Allies", Set.of()).forGetter(ClaimPolicy::allies),
                    WorldCodecs.field(ACTIONS, "Outsiders", Set.of()).forGetter(ClaimPolicy::outsiders)
            ).apply(i, ClaimPolicy::new)));

    static final Codec<ClaimMap> CODEC = RecordCodecBuilder.<ClaimMap>create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(GROUP), "Claims", List.of()).forGetter(ClaimData::groups),
            WorldCodecs.field(POLICIES, "Policies", Map.of()).forGetter(ClaimMap::policies)
    ).apply(i, ClaimData::map));

    /** Groups by owner and dimension so each group is one long array. */
    private static List<Group> groups(ClaimMap map) {
        Map<String, Map<Claimant, List<Long>>> by = new HashMap<>();
        map.snapshot().forEach((dim, chunks) -> chunks.forEach((packed, owner) ->
                by.computeIfAbsent(dim, k -> new HashMap<>()).computeIfAbsent(owner, k -> new ArrayList<>()).add(packed)));
        List<Group> out = new ArrayList<>();
        by.forEach((dim, owners) -> owners.forEach((owner, packed) ->
                out.add(new Group(owner, dim, packed.stream().mapToLong(Long::longValue).sorted().toArray()))));
        return out;
    }

    private static ClaimMap map(List<Group> groups, Map<Claimant, ClaimPolicy> policies) {
        ClaimMap m = new ClaimMap();
        for (Group g : groups) for (long packed : g.chunks()) m.claim(ChunkRef.unpack(g.dim(), packed), g.owner(), 0);
        policies.forEach(m::setPolicy);
        return m;
    }

    public static final Kind<ClaimMap, ClaimData> KIND =
            WorldStore.kind(NAME, SaveFormats.CLAIMS, CODEC, ClaimMap::new, ClaimData::new).copyOnWrite(ClaimMap::copy);
    public static final Factory<ClaimData> FACTORY = KIND.factory();

    private ClaimData(ClaimMap map) {
        super(KIND, map);
    }

    public static ClaimData get(MinecraftServer server) {
        return KIND.get(server);
    }

    /** The claims, to read. Change them through {@link Claims}. */
    public ClaimMap map() {
        return get();
    }
}
