package dev.primordia.neoforge.stage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.progress.Crowns;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/**
 * A teammate may found a tribe and a town of their own (teams and alliances, option C), and need not: one who leads
 * none lives in a teammate's and moves on with it. A teammate who has finished the Creature stage themselves enters
 * the Tribe stage with the team's tribe (when they say so, while they could still be King of creatures), finishes it when the tribe does, enters Civilization with the team's town
 * and Voyage with its Launch Pad. Nobody skips the Creature stage,
 * and a chief who joined a team with a tribe of their own finishes that tribe's stage first.
 */
public final class TeamStages {
    private TeamStages() {}

    /** How often players are brought up to their team, in ticks. */
    static final int CHECK_TICKS = 40;
    /** How often somebody going for the crown hears that their team's tribe waits: three days. */
    private static final int WAITS_EVERY = 72_000;
    private static final String WAITS = "team_tribe_waits";

    static void register() {
        WorldClock.everyPlayer(CHECK_TICKS, TeamStages::follow);
    }

    /** Moves the player on as far as their team is. Safe to call at any time; changes nothing for a team of one. */
    public static void follow(ServerPlayer p) {
        String stage = Stages.current(p);
        if (Stage.order(stage) < Stage.order(Stage.CREATURE) || Stage.VOYAGE.equals(stage)) return;
        Optional<Tribe> tribe = Tribes.teamTribe(p);
        if (Stage.CREATURE.equals(stage) && tribe.isPresent() && Stages.readyToEnter(p)) {
            // Moving on closes King of creatures for this life, so whoever has begun it is told and says when (docs/crowns.md).
            if (!Crowns.atStake(p)) Stages.enter(p, Stage.TRIBE);
            else if (WorldClock.tryCooldown(p.server, WAITS, p.getUUID(), WAITS_EVERY)) Notify.news(p, Notify.Tone.NOTE, "stage.team_stages.tribe_waits", tribe.get().name());
        }
        Optional<Town> town = Towns.teamTown(p);
        if (Stage.TRIBE.equals(Stages.current(p))) {
            if (!Stages.readyToEnter(p) && !Tribes.leadsTribe(p)
                    && (town.isPresent() || tribe.filter(t -> Tribes.readyForTown(p.server, t.chief())).isPresent()))
                Stages.completeCurrent(p);
            if (town.isPresent() && Stages.enter(p, Stage.CIVILIZATION))
                Transitions.title(p, net.minecraft.network.chat.Component.literal(town.get().name()).withStyle(ChatFormatting.GOLD),
                        Notify.text("stage.team_stages.team_town"));
        }
        dev.primordia.neoforge.voyage.Voyage.followTown(p);
    }

    /** What a player with a team's tribe or town reads when they finish a stage, in place of "ready to found". */
    static Optional<MutableComponent> completionLine(ServerPlayer p, String stage) {
        if (Stage.CREATURE.equals(stage))
            // Where the crown is still open, follow() says that the tribe waits.
            return Crowns.atStake(p) ? Optional.empty() : Tribes.teamTribe(p).map(t -> Notify.text("stage.team_stages.creature_done", t.name()));
        if (!Stage.TRIBE.equals(stage)) return Optional.empty();
        Optional<Town> town = Towns.teamTown(p);
        if (town.isPresent()) return Optional.of(Notify.text("stage.team_stages.tribe_done_town", town.get().name()));
        return Tribes.leadsTribe(p) ? Optional.empty() : Tribes.teamTribe(p).map(t -> Notify.text("stage.team_stages.tribe_done", t.name()));
    }
}
