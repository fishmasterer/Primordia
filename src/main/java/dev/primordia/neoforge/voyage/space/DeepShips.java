package dev.primordia.neoforge.voyage.space;

import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * World data {@code primordia_deep}: where each pilot's ship was last flown in the Deep, so a pad can bring it back with
 * its cargo when nobody is near it. A place counts only while the ship's body is still the one it was written for:
 * landing and warping make a new one.
 */
public final class DeepShips extends SavedData {
    public static final String NAME = "primordia_deep";
    public static final Factory<DeepShips> FACTORY = new Factory<>(DeepShips::new, DeepShips::load, null);

    private record Left(UUID body, BlockPos at) {}

    private final Map<UUID, Left> left = new LinkedHashMap<>();

    public static DeepShips get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    Optional<BlockPos> at(UUID owner, UUID body) {
        return Optional.ofNullable(left.get(owner)).filter(l -> l.body().equals(body)).map(Left::at);
    }

    void put(UUID owner, UUID body, BlockPos at) {
        Left now = new Left(body, at.immutable());
        if (!now.equals(left.put(owner, now))) setDirty();
    }

    /** Whether any pilot's ship was last left at a place like this. */
    public boolean any(java.util.function.Predicate<BlockPos> where) {
        return left.values().stream().anyMatch(l -> where.test(l.at()));
    }

    void forget(UUID owner) {
        if (left.remove(owner) != null) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        left.forEach((owner, s) -> {
            CompoundTag e = new CompoundTag();
            e.putUUID("Owner", owner);
            e.putUUID("Body", s.body());
            e.putLong("At", s.at().asLong());
            l.add(e);
        });
        tag.put("Ships", l);
        return Versioned.stamp(tag, SaveFormats.DEEP);
    }

    static DeepShips load(CompoundTag saved, HolderLookup.Provider reg) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.DEEP);
        DeepShips d = new DeepShips();
        for (Tag t : tag.getList("Ships", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            d.left.put(e.getUUID("Owner"), new Left(e.getUUID("Body"), BlockPos.of(e.getLong("At"))));
        }
        return d;
    }
}
