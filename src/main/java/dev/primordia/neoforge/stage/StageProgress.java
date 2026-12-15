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
 */
public record StageProgress(Set<String> completed, CreatureProgress creature) {
    public static final StageProgress NEW = new StageProgress(Set.of(), CreatureProgress.NEW);

    public static final Codec<StageProgress> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().<Set<String>>xmap(Set::copyOf, List::copyOf).optionalFieldOf("completed", Set.of()).forGetter(StageProgress::completed),
            CreatureProgress.CODEC.optionalFieldOf("creature", CreatureProgress.NEW).forGetter(StageProgress::creature)
    ).apply(i, StageProgress::new));

    public StageProgress {
        completed = Set.copyOf(completed);
    }

    public boolean finished(String stage) {
        return completed.contains(stage);
    }

    public StageProgress withCompleted(Set<String> c) {
        return new StageProgress(c, creature);
    }

    public StageProgress updateCreature(UnaryOperator<CreatureProgress> change) {
        return new StageProgress(completed, change.apply(creature));
    }
}
