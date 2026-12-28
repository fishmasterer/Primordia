package dev.primordia.core.lineage;

import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.lineage.LineageRules.Mark;
import dev.primordia.core.progress.StageGoals.Style;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.ChiefPower;
import dev.primordia.core.voyage.StagePower;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What each finished stage gave the player, for the Journal's Your past page. The gifts themselves are ruled elsewhere (marks in
 * {@link LineageRules}, points in {@link Growth#past}, {@link ChiefPower}, {@link TownStyle}, {@link StagePower}); this only gathers
 * them by the stage they came from and says which of them are at work. Pure.
 */
public final class YourPast {
    private YourPast() {}

    /** The kinds of gift, and what {@link Gift#id} is for each: ABILITY a {@link Style}, POINTS an attribute, the others their own ids. */
    public enum Kind { ABILITY, POINTS, TOWN_STYLE, MARK, CHIEF_POWER, STAGE_POWER }

    /** Whether it stays, works only now, is over, or is still to come. */
    public enum When { KEPT, NOW, OVER, LATER }

    /** One gift. {@code focus} is the skill that got the focus point, for POINTS; both are empty where the player places them. */
    public record Gift(Kind kind, String id, String focus, When when) {
        Gift(Kind kind, String id, When when) { this(kind, id, "", when); }
    }

    /**
     * The player now.
     *
     * @param stage the stage they are in
     * @param style how they played the Creature stage, NONE to go by its mark
     * @param town  their town's style, if they have one
     * @param diet  what their tribe's body eats, or their own
     * @param chief whether they lead a tribe that isn't a town yet
     * @param space whether they have been in Space, where the stage powers begin
     */
    public record Now(String stage, Style style, Optional<TownStyle> town, Diet diet, boolean chief, boolean space) {}

    /** Everything one finished stage gave, what lasts first. {@code fights} is the fighting skill of the body they had then. */
    public static List<Gift> gifts(String stage, Mark mark, Skill fights, Now now) {
        List<Gift> out = new ArrayList<>();
        Path path = Path.of(mark);
        if (stage.equals(Stage.VOYAGE)) return List.of(new Gift(Kind.MARK, mark.name(), When.KEPT));
        Style style = now.style != Style.NONE ? now.style : Style.parse(mark.name());
        if (stage.equals(Stage.CREATURE) && style != Style.NONE) out.add(new Gift(Kind.ABILITY, style.name(), When.KEPT));
        Optional<Growth.Gift> points = Growth.past(stage, path, fights);
        out.add(new Gift(Kind.POINTS, points.map(g -> g.attribute().id()).orElse(""), points.map(g -> g.focus().id()).orElse(""), When.KEPT));
        if (stage.equals(Stage.TRIBE)) out.add(new Gift(Kind.TOWN_STYLE, now.town.orElseGet(() -> style(mark)).name(), When.KEPT));
        // Civilization's marks only say what its stage power does, and that is listed by itself.
        if (!stage.equals(Stage.CIVILIZATION)) {
            int since = Stage.order(now.stage) - Stage.order(stage);
            out.add(new Gift(Kind.MARK, mark.name(), since == 1 ? When.NOW : since > 1 ? When.OVER : When.LATER));
        }
        When chief = now.chief ? When.NOW : Stage.order(now.stage) > Stage.order(Stage.TRIBE) ? When.OVER : When.LATER;
        if (stage.equals(Stage.TIDE_POOL)) out.add(new Gift(Kind.CHIEF_POWER, ChiefPower.diet(Optional.of(mark), now.diet).id(), chief));
        if (stage.equals(Stage.CREATURE)) out.add(new Gift(Kind.CHIEF_POWER, ChiefPower.path(style).id(), chief));
        StagePower.of(stage, path).ifPresent(p -> out.add(new Gift(Kind.STAGE_POWER, p.id(), now.space ? When.KEPT : When.LATER)));
        return List.copyOf(out);
    }

    private static TownStyle style(Mark tribe) {
        for (TownStyle s : TownStyle.values()) if (LineageRules.townMark(s) == tribe) return s;
        return TownStyle.MERCANTILE;
    }
}
