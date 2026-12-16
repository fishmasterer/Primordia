package dev.primordia.neoforge.stage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * A player's progress through the stages: which they've finished, and each stage's own progress record. The
 * stage they are in now is {@code PlayerForm.stage}. A new stage adds its own record here as one more optional
 * field (for example {@code tribe}), so earlier saves still load with its default.
 *
 * @param completed ids of finished stages (see {@link dev.primordia.core.stage.Stage})
 * @param creature  creature-stage progress
 * @param lineage   one row per finished stage, for the Lineage page and the next stage's mark (0.17)
 */
public record StageProgress(Set<String> completed, CreatureProgress creature, List<LineageEntry> lineage) {
    public static final StageProgress NEW = new StageProgress(Set.of(), CreatureProgress.NEW, List.of());

    public static final Codec<StageProgress> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().<Set<String>>xmap(Set::copyOf, List::copyOf).optionalFieldOf("completed", Set.of()).forGetter(StageProgress::completed),
            CreatureProgress.CODEC.optionalFieldOf("creature", CreatureProgress.NEW).forGetter(StageProgress::creature),
            LineageEntry.CODEC.listOf().optionalFieldOf("lineage", List.of()).forGetter(StageProgress::lineage)
    ).apply(i, StageProgress::new));

    public StageProgress {
        completed = Set.copyOf(completed);
        lineage = List.copyOf(lineage);
    }

    public StageProgress(Set<String> completed, CreatureProgress creature) {
        this(completed, creature, List.of());
    }

    public boolean finished(String stage) {
        return completed.contains(stage);
    }

    public StageProgress withCompleted(Set<String> c) {
        return new StageProgress(c, creature, lineage);
    }

    public StageProgress updateCreature(UnaryOperator<CreatureProgress> change) {
        return new StageProgress(completed, change.apply(creature), lineage);
    }

    /** Adds a Lineage row unless that stage already has one (the first finish is the one history keeps). */
    public StageProgress withLineage(LineageEntry e) {
        if (lineage.stream().anyMatch(x -> x.stage().equals(e.stage()))) return this;
        List<LineageEntry> out = new java.util.ArrayList<>(lineage);
        out.add(e);
        return new StageProgress(completed, creature, out);
    }
}
