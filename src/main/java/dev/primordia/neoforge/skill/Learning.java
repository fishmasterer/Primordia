package dev.primordia.neoforge.skill;

import dev.primordia.api.event.CityEvent;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How players learn by doing (docs/skills.md). What teaches calls {@link #teach}, and once a second all of it goes on the sheet
 * together, so a fast fight is one change and not dozens.
 */
public final class Learning {
    private Learning() {}

    private static final int EVERY = 20;

    /** What a second taught: the mod's own acts and Minecraft's apart, for a day lets those teach less. */
    private static final class Lesson {
        final Map<Skill, Double> own = new EnumMap<>(Skill.class), minecraft = new EnumMap<>(Skill.class);
    }

    private static final ServerScoped<Map<UUID, Lesson>> LESSONS = ServerScoped.of(HashMap::new); // memory-only: a second long

    static void register() {
        WorldClock.everyPlayer(EVERY, p -> {
            Past.look(p);
            learn(p);
            Bearings.tell(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            learn(p);
            LESSONS.get().remove(p.getUUID());
        });
        BodySkills.register();
        Talents.register();
        Techniques.register();
        MinecraftActs.register();
        Tracks.register();
        NeoForge.EVENT_BUS.addListener((CityEvent.Met e) -> TownSavedData.get(e.getServer()).get(e.getTown())
                .ifPresent(t -> PartySkills.teach(e.getServer(), t.leader(), Skill.SCOUTING, ScoutRules.MET)));
    }

    /** Whether a skill is open to a player yet: closed ones are hidden and learn nothing. */
    public static boolean open(ServerPlayer p, Skill s) {
        if (dev.primordia.neoforge.arena.Scenes.watches(p)) return false; // whoever watches a fight has no part in it
        if (dev.primordia.neoforge.arena.ArenaLevel.is(p.level()) && !s.opens.equals(Stage.CREATURE)) return false; // nothing of a later stage works there
        return Forms.isEvolved(p) && !Stages.isSpawnling(p) && Stage.order(Stages.furthest(p)) >= Stage.order(s.opens);
    }

    /** A player did something themselves that teaches a skill. {@code minecraft} for what anybody can do without the mod. */
    public static void teach(ServerPlayer p, Skill s, double experience, boolean minecraft) {
        if (dev.primordia.neoforge.arena.TestFights.in(p)) return; // a test counts for nothing
        if (experience <= 0 || !Double.isFinite(experience) || p.isSpectator() || !open(p, s) || !SkillParts.has(s, Forms.fight(p))) return;
        Lesson l = LESSONS.get().computeIfAbsent(p.getUUID(), k -> new Lesson());
        (minecraft ? l.minecraft : l.own).merge(s, experience, Double::sum);
    }

    /** Also called by tests, which don't wait for the second to pass. */
    public static void learn(ServerPlayer p) {
        Lesson l = LESSONS.get().get(p.getUUID());
        if (l == null) return;
        long day = WorldClock.playedDay(p.server);
        double speed = Skills.speed() * (1 + Talents.own(p, Boon.LESSONS));
        Skills.change(p.server, p.getUUID(), s -> put(put(s, l.own, false, day, speed), l.minecraft, true, day, speed));
    }

    /** What is less than one of experience waits for the next second. */
    private static Sheet put(Sheet on, Map<Skill, Double> taught, boolean minecraft, long day, double speed) {
        for (var e : taught.entrySet()) {
            int whole = (int) Math.min(Integer.MAX_VALUE, e.getValue());
            if (whole == 0) continue;
            on = SkillRules.learnt(on, e.getKey(), whole, minecraft, day, speed);
            e.setValue(e.getValue() - whole);
        }
        return on;
    }
}
