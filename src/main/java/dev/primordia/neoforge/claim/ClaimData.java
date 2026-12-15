package dev.primordia.neoforge.claim;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.claim.ClaimPolicy;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Every land claim in the world ({@code data/primordia_claims.dat} in the overworld). Kept for all dimensions in
 * one file, so it answers for unloaded chunks and offline owners.
 *
 * <p>Saved as {@code Claims: [{Owner: "player/<uuid>", Dim: "minecraft:overworld", Chunks: [L; ...]}]} (chunks
 * packed like {@code ChunkPos.asLong}) and {@code Policies: [{Owner, Allies: [..], Outsiders: [..]}]}.
 */
public final class ClaimData extends SavedData {
    public static final String NAME = "primordia_claims";
    public static final Factory<ClaimData> FACTORY = new Factory<>(ClaimData::new, ClaimData::load, null);

    final ClaimMap map = new ClaimMap();

    public static ClaimData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public ClaimMap map() {
        return map;
    }

    static ClaimData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.CLAIMS);
        ClaimData d = new ClaimData();
        for (Tag t : tag.getList("Claims", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            var owner = Claimant.parse(c.getString("Owner"));
            if (owner.isEmpty()) continue;
            String dim = c.getString("Dim");
            for (long packed : c.getLongArray("Chunks")) d.map.claim(ChunkRef.unpack(dim, packed), owner.get(), 0);
        }
        for (Tag t : tag.getList("Policies", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Claimant.parse(c.getString("Owner")).ifPresent(o -> d.map.setPolicy(o,
                    new ClaimPolicy(actions(c.getList("Allies", Tag.TAG_STRING)), actions(c.getList("Outsiders", Tag.TAG_STRING)))));
        }
        return d;
    }

    private static Set<ClaimAction> actions(ListTag list) {
        EnumSet<ClaimAction> out = EnumSet.noneOf(ClaimAction.class);
        for (int i = 0; i < list.size(); i++) ClaimAction.byName(list.getString(i)).ifPresent(out::add);
        return out;
    }

    private static ListTag names(Set<ClaimAction> actions) {
        ListTag l = new ListTag();
        for (ClaimAction a : actions) l.add(StringTag.valueOf(a.name()));
        return l;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        // Group by owner and dimension so each group is one long array.
        Map<String, Map<Claimant, java.util.List<Long>>> groups = new HashMap<>();
        map.snapshot().forEach((dim, chunks) -> chunks.forEach((packed, owner) ->
                groups.computeIfAbsent(dim, k -> new HashMap<>()).computeIfAbsent(owner, k -> new java.util.ArrayList<>()).add(packed)));
        ListTag claims = new ListTag();
        groups.forEach((dim, byOwner) -> byOwner.forEach((owner, packed) -> {
            CompoundTag c = new CompoundTag();
            c.putString("Owner", owner.key());
            c.putString("Dim", dim);
            c.put("Chunks", new LongArrayTag(packed.stream().mapToLong(Long::longValue).sorted().toArray()));
            claims.add(c);
        }));
        tag.put("Claims", claims);
        ListTag policies = new ListTag();
        map.policies().forEach((owner, p) -> {
            CompoundTag c = new CompoundTag();
            c.putString("Owner", owner.key());
            c.put("Allies", names(p.allies()));
            c.put("Outsiders", names(p.outsiders()));
            policies.add(c);
        });
        tag.put("Policies", policies);
        return Versioned.stamp(tag, SaveFormats.CLAIMS);
    }
}
