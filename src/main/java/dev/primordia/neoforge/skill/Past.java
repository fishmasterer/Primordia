package dev.primordia.neoforge.skill;

import dev.primordia.core.lineage.Path;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageFlow;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Deeds;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What the stages a player has behind them give their sheet: an attribute point and a focus point each, by the path they took, as
 * Bannerlord's questions about a childhood do (docs/skills.md, "Growing"). Each gives them once, also in a world that was past it already.
 */
public final class Past {
    private Past() {}

    /** Gives what is due and not given yet. Looked at each second, so it never matters how a stage was left behind. */
    public static void look(ServerPlayer p) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) return;
        Growth was = Skills.of(p.server, p.getUUID()).growth();
        if (was.gifts().containsAll(Philosophy.STAGES)) return;
        Set<String> done = Stages.progress(p).completed();
        int now = Stage.order(StageFlow.furthest(Stages.current(p), done));
        List<String> due = Philosophy.STAGES.stream().filter(s -> !was.gifts().contains(s) && (done.contains(s) || Stage.order(s) < now)).toList();
        if (due.isEmpty()) return;
        List<Path> paths = Deeds.paths(p);
        Skill fights = SkillParts.fights(Forms.genome(p), PartDataLoader.INSTANCE);
        List<Optional<Growth.Gift>> gifts = new ArrayList<>();
        for (String s : due) gifts.add(Growth.past(s, paths.get(Philosophy.STAGES.indexOf(s)), fights));
        Skills.change(p.server, p.getUUID(), x -> {
            Growth g = x.begun().growth();
            for (int i = 0; i < due.size(); i++) g = g.given(due.get(i), gifts.get(i));
            return x.with(g);
        });
        Growth g = Skills.of(p.server, p.getUUID()).growth();
        if (due.size() == 1 && gifts.getFirst().isPresent())
            Notify.event(p, "skill_level", "skill.past." + due.getFirst(), Notify.text("skill.attribute." + gifts.getFirst().get().attribute().id()), Notify.text("civ.heroes.skill." + gifts.getFirst().get().focus().id()));
        else Notify.event(p, "skill_level", "skill.past", g.level(), g.spareFocus(), g.spareAttributes());
    }
}
