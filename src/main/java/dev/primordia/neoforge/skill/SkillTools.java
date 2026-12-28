package dev.primordia.neoforge.skill;

import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Skill;
import dev.primordia.neoforge.civ.war.Roamers;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** The Test menu's ways with skills (docs/test-tools.md). */
public final class SkillTools {
    private SkillTools() {}

    /** What the command offers: a number for all skills, one skill and a number, a level, or tracks to read. */
    public static final List<String> WHAT = Stream.concat(Stream.of("0", "100", "300", "level 10", "tracks"), Arrays.stream(Skill.values()).map(s -> s.id() + " 100")).toList();

    public static String act(ServerPlayer p, String what) {
        if (what.equals("tracks")) return tracks(p);
        String[] of = what.split(" ");
        Optional<Skill> one = Skill.byId(of[0]);
        int level;
        try {
            level = Math.clamp(Integer.parseInt(of[of.length - 1]), 0, Skill.TOP);
        } catch (NumberFormatException e) {
            return "Use a number, a skill and a number, or tracks";
        }
        if (of[0].equals("level")) {
            Skills.grow(p, g -> g.withRaw(Growth.needs(level)));
            return "You are level " + Skills.of(p.server, p.getUUID()).growth().level();
        }
        if (of.length > 1 && one.isEmpty()) return "There is no skill called " + of[0];
        Skills.change(p.server, p.getUUID(), s -> {
            for (Skill k : one.map(List::of).orElse(List.of(Skill.values()))) s = s.with(k, level);
            return s;
        });
        return one.map(s -> "Your " + s.id() + " is").orElse("All your skills are") + " at " + level;
    }

    /** Somebody went by here three hours ago: the nearest lord, or whoever else is on the road. */
    private static String tracks(ServerPlayer p) {
        var all = Roamers.all(p.server);
        if (all.isEmpty()) return "Nobody is on the roads. Bring a lord or robbers first";
        Tracks.forTestsTrack(p.server, all.getFirst(), p.getX(), p.getZ(), 3_000);
        Tracks.forTestsLook(p);
        return "Somebody went by here three hours ago";
    }
}
