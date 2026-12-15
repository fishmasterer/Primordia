package dev.primordia.core.genome;

import dev.primordia.core.editor.EditSession;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;

import java.util.List;
import java.util.function.Supplier;

/** The creature editor's rules for the generic {@link EditSession}: the same checks the server runs on save. */
public record GenomeEditRules(PartLookup parts, Supplier<GenomeValidator.PlayerContext> player)
        implements EditSession.Rules<Genome> {
    @Override
    public List<EditSession.Problem> check(Genome before, Genome after) {
        return GenomeValidator.validate(before, after, parts, player.get()).stream()
                .map(v -> new EditSession.Problem(v.code(), v.message())).toList();
    }

    @Override
    public int cost(Genome before, Genome after) {
        return StatCalculator.editCost(before, after, parts);
    }
}
