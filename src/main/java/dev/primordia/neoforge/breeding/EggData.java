package dev.primordia.neoforge.breeding;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;

/**
 * What a creature egg holds: the hatchling's body (already mixed and mutated when the egg was laid), the
 * parents' names, anything special about it in words, and the element it is born to (a {@code Dwelling} id, "" for land).
 */
public record EggData(Genome genome, String parents, List<String> notes, String born) {
    public EggData(Genome genome, String parents, List<String> notes) { this(genome, parents, notes, ""); }

    public EggData {
        notes = List.copyOf(notes);
    }

    public static final Codec<EggData> CODEC = RecordCodecBuilder.create(i -> i.group(
            GenomeCodecs.GENOME.fieldOf("genome").forGetter(EggData::genome),
            Codec.STRING.optionalFieldOf("parents", "").forGetter(EggData::parents),
            Codec.STRING.listOf().optionalFieldOf("notes", List.of()).forGetter(EggData::notes),
            Codec.STRING.optionalFieldOf("born", "").forGetter(EggData::born)
    ).apply(i, EggData::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, EggData> STREAM = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    /** Shell colour (the body's base) and spot colour (its accent), for tinting. */
    public int shell() { return genome.paint().base(); }

    public int spots() { return genome.paint().accent(); }
}
