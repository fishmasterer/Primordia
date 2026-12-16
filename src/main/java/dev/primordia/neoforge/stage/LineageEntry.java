package dev.primordia.neoforge.stage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.neoforge.data.GenomeCodecs;

import java.util.Optional;

/**
 * One row of the Lineage page as saved (0.17): the finished stage, its mark, the numbers that earned it, the
 * in-game day, the generation and the body at that moment, so the page can draw it later.
 */
public record LineageEntry(String stage, String mark, String detail, long day, int generation, Optional<Genome> body) {
    public static final Codec<LineageEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("stage").forGetter(LineageEntry::stage),
            Codec.STRING.fieldOf("mark").forGetter(LineageEntry::mark),
            Codec.STRING.optionalFieldOf("detail", "").forGetter(LineageEntry::detail),
            Codec.LONG.optionalFieldOf("day", 0L).forGetter(LineageEntry::day),
            Codec.INT.optionalFieldOf("generation", 1).forGetter(LineageEntry::generation),
            GenomeCodecs.GENOME.optionalFieldOf("body").forGetter(LineageEntry::body)
    ).apply(i, LineageEntry::new));

    public Optional<LineageRules.Row> row() {
        return LineageRules.Mark.parse(mark).map(m -> new LineageRules.Row(stage, m, detail, day, generation));
    }
}
