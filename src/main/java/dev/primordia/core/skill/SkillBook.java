package dev.primordia.core.skill;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Every player's {@link Sheet} in a world. A hero's is in their own record.
 *
 * @param adopted whether what an older version kept elsewhere (trade rank, carving skill) has been brought in
 */
public record SkillBook(Map<UUID, Sheet> sheets, boolean adopted) {
    public static final SkillBook EMPTY = new SkillBook(Map.of(), false);

    public SkillBook {
        sheets = Map.copyOf(sheets);
    }

    public Sheet of(UUID player) {
        return sheets.getOrDefault(player, Sheet.NONE);
    }

    public SkillBook with(UUID player, UnaryOperator<Sheet> change) {
        Sheet was = of(player), now = change.apply(was);
        if (now.equals(was)) return this;
        Map<UUID, Sheet> all = new HashMap<>(sheets);
        all.put(player, now);
        return new SkillBook(all, adopted);
    }

    /** With what an older version kept of one skill, by player. Whoever knows more already keeps that. */
    public SkillBook adopt(Skill skill, Map<UUID, Double> values) {
        SkillBook out = this;
        for (var e : values.entrySet()) out = out.with(e.getKey(), s -> s.best(Sheet.NONE.with(skill, e.getValue())));
        return out;
    }

    public SkillBook asAdopted() {
        return adopted ? this : new SkillBook(sheets, true);
    }
}
