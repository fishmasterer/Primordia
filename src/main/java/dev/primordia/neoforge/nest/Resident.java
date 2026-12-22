package dev.primordia.neoforge.nest;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

import java.util.Optional;
import java.util.UUID;

/**
 * One creature living at a Nest, as the Nest remembers it: enough to show it, and to work out what it does, while it
 * isn't loaded. The Nest saves these and the {@link NestLedger} keeps a copy. {@code body} is empty for one saved
 * before bodies were kept, until it is next loaded near the Nest.
 */
public record Resident(UUID id, String name, Optional<Genome> body) {
    public static Resident of(CreatureEntity c) {
        return new Resident(c.getUUID(), c.getName().getString(), c.genome());
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", id);
        t.putString("Name", name);
        body.flatMap(b -> GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, b).result()).ifPresent(b -> t.put("Body", b));
        return t;
    }

    public static Resident load(CompoundTag t) {
        return new Resident(t.hasUUID("Id") ? t.getUUID("Id") : new UUID(0, 0), t.getString("Name"),
                t.contains("Body") ? GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, t.get("Body")).result() : Optional.empty());
    }
}
