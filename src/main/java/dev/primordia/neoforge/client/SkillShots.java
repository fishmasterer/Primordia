package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.Skill.Attribute;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.SkillPagePayload;
import dev.primordia.neoforge.network.SkillPagePayload.Person;
import dev.primordia.neoforge.network.TracksPayload;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The skill page as a player sees it ({@code -Pshots=skills}): each stage's place, a hero's, other sizes of window, the line for a point and tracks on the ground. */
final class SkillShots {
    private SkillShots() {}

    private static final int STEP = 40;

    /** One picture: the size of the window, the stage, whose page and which skill is chosen. */
    private record View(String name, int w, int h, int scale, String stage, int who, @Nullable Skill skill) {}

    private static final List<View> VIEWS = List.of(
            new View("town", 1708, 960, 4, Stage.CIVILIZATION, 0, Skill.LEADING), new View("nest", 1708, 960, 4, Stage.CREATURE, 0, Skill.BUILDING), new View("attribute", 1708, 960, 4, Stage.CIVILIZATION, 0, null), new View("camp", 1708, 960, 4, Stage.TRIBE, 0, Skill.SHOOTING),
            new View("hero", 1708, 960, 4, Stage.CIVILIZATION, 1, Skill.HEALING), new View("full-hd", 1920, 1080, 4, Stage.CIVILIZATION, 0, Skill.CLAWS), new View("small", 854, 480, 2, Stage.CIVILIZATION, 0, Skill.SCOUTING),
            new View("other-body", 1708, 960, 3, Stage.TRIBE, 2, null),
            new View("talents", 1708, 960, 4, Stage.CIVILIZATION, 0, Skill.LEADING), new View("talents-hero", 1920, 1080, 4, Stage.CIVILIZATION, 1, Skill.HEALING), new View("talents-small", 854, 480, 2, Stage.CIVILIZATION, 0, Skill.LEADING),
            new View("talents-techniques", 1708, 960, 4, Stage.CIVILIZATION, 1, Skill.TAIL), new View("talents-claws", 1708, 960, 4, Stage.CIVILIZATION, 0, Skill.CLAWS), new View("talents-techniques-small", 854, 480, 2, Stage.CIVILIZATION, 1, Skill.TAIL),
            new View("talents-shooting", 1708, 960, 4, Stage.CIVILIZATION, 0, Skill.SHOOTING), new View("talents-running", 1708, 960, 4, Stage.CIVILIZATION, 0, Skill.RUNNING), new View("talents-evading-small", 854, 480, 2, Stage.CIVILIZATION, 0, Skill.EVADING));

    static boolean run(Minecraft mc, int t) {
        if (t < 60) return false;
        int n = (t - 60) / STEP, at = (t - 60) % STEP;
        if (n < VIEWS.size()) {
            View v = VIEWS.get(n);
            if (at == 0) {
                size(mc, v.w, v.h, v.scale);
                mc.getToasts().clear();
                SkillScreen s = SkillScreen.dev(page(v.stage), v.who, v.skill);
                mc.setScreen(s);
                if (v.name.equals("attribute")) s.dev(Skill.Attribute.CUNNING);
                if (v.name.startsWith("talents")) s.devTalents();
            }
            if (at == STEP - 2) DevShots.shot(mc, "skills-" + (n + 1) + "-" + v.name);
            return false;
        }
        if (n > VIEWS.size()) return true;
        if (at == 0) {
            size(mc, 1708, 960, 4);
            mc.setScreen(null);
            var p = mc.player;
            p.setYRot(0);
            p.setXRot(28);
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            TracksClient.set(new TracksPayload(List.of(new TracksPayload.Print(p.getX() + 1, p.getZ() + 3, -70, 14, 0x7A2A1E, TracksPayload.PRINTS, "By its prints: 10\u201316 went by. 3\u20137 hours ago. They were slow. The best of them is of tier 2. Robbers."))));
            ClientSkills.set(Sheet.NONE);
            ClientSkills.set(Sheet.NONE.with(Skill.SCOUTING, 41.2).with(Skill.RUNNING, 12));
        }
        if (at == STEP - 2) {
            DevShots.shot(mc, "skills-" + (n + 1) + "-tracks");
            LogUtils.getLogger().info("SKILLS: done");
        }
        return false;
    }

    private static SkillPagePayload page(String stage) {
        Genome you = stage.equals(Stage.CIVILIZATION) ? with(EditorShots.sample(), "quill_back", "detail_tail_club") : EditorShots.sample(), vessa = with(DevShots.wearing("mouth_crusher", "body_fur", "leg_stout"), "detail_tail_club");
        Map<Skill, Double> knows = new EnumMap<>(Skill.class);
        double[] far = {118, 48, 12, 47.4, 44, 20, 103, 48, 19, 52, 156.6, 24, 9, 6, 158};
        double part = stage.equals(Stage.CREATURE) ? 0.3 : 1;
        for (Skill s : Skill.values()) knows.put(s, far[s.ordinal()] * part);
        List<Skill> open = Arrays.stream(Skill.values()).filter(s -> Stage.order(stage) >= Stage.order(s.opens)).toList();
        Sheet hers = new Sheet(Map.of(Skill.LEADING, 156.4, Skill.TAIL, 102.3, Skill.TRADING, 24.8, Skill.HEALING, 183.2, Skill.SCOUTING, 123.6), Sheet.Today.NONE,
                new Growth(Growth.needs(17) + 40_000, Map.of(Attribute.CHARM, 2, Attribute.WITS, 3), Map.of(Skill.LEADING, 4, Skill.TAIL, 3, Skill.HEALING, 5, Skill.SCOUTING, 4), Set.of("body", "young", "work", "friend"), true), Set.of(Talent.CLEAN_BANDAGES, Talent.GOOD_HEALTH, Talent.DAILY_DRILL));
        Growth yours = new Growth(Growth.needs(18) + 30_000, Map.of(Attribute.STRENGTH, 2, Attribute.TOUGHNESS, 1, Attribute.CUNNING, 1, Attribute.CHARM, 3), Map.of(Skill.CLAWS, 3, Skill.TAIL, 1, Skill.RUNNING, 1, Skill.EVADING, 1, Skill.SCOUTING, 3, Skill.TACTICS, 1, Skill.BEFRIENDING, 1, Skill.LEADING, 4, Skill.HEALING, 4), Set.of("a", "b", "c", "d"), false),
                young = new Growth(Growth.needs(3) + 400, Map.of(Attribute.STRENGTH, 1), Map.of(Skill.CLAWS, 2, Skill.BUILDING, 1), Set.of("a"), false);
        return new SkillPagePayload(stage, List.of(new Person(new UUID(1, 1), "Rusk", you, new Sheet(knows, Sheet.Today.NONE, stage.equals(Stage.CIVILIZATION) ? yours : young, stage.equals(Stage.CIVILIZATION) ? Set.of(Talent.BOLD_START, Talent.STAND_FIRM, Talent.CLEAN_BANDAGES) : Set.of()), open, stage.equals(Stage.CIVILIZATION) ? List.of() : List.of(Skill.SHOOTING)),
                new Person(new UUID(1, 2), "Vessa", vessa, hers, List.of(Skill.LEADING, Skill.TAIL, Skill.TRADING, Skill.PROVIDING, Skill.HEALING, Skill.SCOUTING), List.of()),
                new Person(new UUID(1, 3), "Tarn", dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(new UUID(1, 3)), hers.with(Skill.SHOOTING, 60), List.of(Skill.SHOOTING, Skill.LEADING, Skill.SCOUTING), List.of())));
    }

    private static Genome with(Genome g, String... parts) {
        Genome out = g;
        for (String id : parts) out = GenomeEdits.addPart(out, PartDataLoader.INSTANCE.get("primordia:" + id).orElseThrow());
        return out;
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }
}
