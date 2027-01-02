package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.journal.Journal;
import dev.primordia.core.journal.SpeciesRecord;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.progress.CreatureGoals.Bond;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.social.Social;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The creature-stage loop on the server (0.12.0): the HUD goal tracker, the ready-to-evolve nudge, species
 * milestones (Allied or Dominated) and gifts from Allied species. Rules live in {@link CreatureGoals}.
 */
public final class LoopGoals {
    private LoopGoals() {}

    /** Players told they can evolve, so the nudge comes once each time it becomes true. */
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> nudged = dev.primordia.neoforge.util.ServerScoped.of(() -> ConcurrentHashMap.newKeySet()); // memory-only: a hint shown once per change
    /** World day of each player's last Allied gift. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> lastGift = dev.primordia.neoforge.util.ServerScoped.of(() -> new ConcurrentHashMap<>()); // memory-only: once a day; a restart may allow one more that day

    /** True while the player's stage has creature goals (the stage rule from the tide pool work). */
    public static boolean inCreatureStage(Player p) {
        return dev.primordia.neoforge.stage.Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.CREATURE_GOALS);
    }

    // ---- tracker --------------------------------------------------------------------------------------------

    public static CreatureGoals.Snapshot snapshot(ServerPlayer p) {
        EvolutionData d = Evolution.get(p);
        Journal j = Journals.get(p);
        int met = 0, bonded = 0;
        CreatureGoals.SpeciesStep nearest = null;
        double best = -1;
        for (SpeciesRecord r : j.species().values()) {
            met++;
            if (r.parsedBond() != Bond.NONE) { bonded++; continue; }
            double prog = CreatureGoals.bondProgress(r.befriended(), r.hunted());
            if (prog > best) {
                best = prog;
                nearest = new CreatureGoals.SpeciesStep(r.name(), r.befriended(), r.hunted());
            }
        }
        var g = d.goals();
        boolean fromTidePool = d.stages().completed().contains("tide_pool");
        return new CreatureGoals.Snapshot(d.level(), d.lifetimeDna(), d.dna(), affordableParts(p, d), !p.getData(Primordia.HOME).isEmpty(),
                met, bonded, nearest, g.alphaSpecies().size(), g.apexDealt(), g.hasLair(), fromTidePool);
    }

    /** The stage's own goal, pinned above the chores: the Tribe's town, Civilization's rival cities and Voyage's Kiln. */
    public static java.util.Optional<CreatureGoals.Goal> stage(ServerPlayer p) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(p)) return java.util.Optional.of(dev.primordia.neoforge.moment.Watching.day(p));
        if (inCreatureStage(p)) return java.util.Optional.empty();
        if (dev.primordia.core.stage.Stage.CIVILIZATION.equals(dev.primordia.neoforge.stage.Stages.current(p))) {
            // Civilization's own line: every rival city won, then the last banner. It goes once the stage is done.
            if (dev.primordia.neoforge.stage.Stages.readyToEnter(p)) return java.util.Optional.empty();
            var town = ownTribeFirst(p) ? java.util.Optional.<dev.primordia.core.civ.Town>empty() : dev.primordia.neoforge.civ.Towns.teamTown(p);
            if (town.isPresent()) return dev.primordia.neoforge.civ.Towns.stageGoal(p.server, town.get().id());
        }
        // Voyage has its own line (the Waymarks, then the Kiln), never the Tribe's, which would send a pilot back to win rival tribes.
        if (dev.primordia.core.stage.Stage.VOYAGE.equals(dev.primordia.neoforge.stage.Stages.current(p))) return dev.primordia.neoforge.voyage.Voyage.stageGoal(p);
        return FoundingSteps.stageGoal(p);
    }

    /**
     * Whether the player lives in a teammate's town but leads a tribe of their own that is no town yet: their goals are
     * that tribe's, since the town's are its leader's to chase.
     */
    static boolean ownTribeFirst(ServerPlayer p) {
        return dev.primordia.neoforge.civ.Towns.ledBy(p).isEmpty() && dev.primordia.neoforge.tribe.Tribes.leadsTribe(p);
    }

    /**
     * The teammate's town, else tribe, that a player lives in while they lead none of their own and are in the Tribe
     * or Civilization stage. Such a player moves on with it (stage.TeamStages), and the tracker says so.
     */
    public static java.util.Optional<String> livesIn(ServerPlayer p) {
        String stage = dev.primordia.neoforge.stage.Stages.current(p);
        if (!dev.primordia.core.stage.Stage.TRIBE.equals(stage) && !dev.primordia.core.stage.Stage.CIVILIZATION.equals(stage)) return java.util.Optional.empty();
        if (dev.primordia.neoforge.tribe.Tribes.leadsTribe(p) || dev.primordia.neoforge.civ.Towns.ledBy(p).isPresent()) return java.util.Optional.empty();
        var town = dev.primordia.neoforge.civ.Towns.teamTown(p);
        if (town.isPresent()) return town.map(dev.primordia.core.civ.Town::name);
        return dev.primordia.neoforge.tribe.Tribes.teamTribe(p).map(dev.primordia.core.tribe.Tribe::name);
    }

    /**
     * The tracker's lines. A player living in a teammate's tribe or town reads whose goals these are first, and their
     * own way last: a tribe of their own, which their team's is allied with (multiplayer audit, decision 3).
     */
    public static List<CreatureGoals.Goal> goals(ServerPlayer p) {
        List<CreatureGoals.Goal> goals = stageGoals(p);
        if (!dev.primordia.neoforge.form.Forms.isEvolved(p)) return goals;
        var asked = dev.primordia.neoforge.vanilla.VillagerAsks.goal(p);
        if (asked.isPresent()) {
            goals = new ArrayList<>(goals);
            goals.add(0, asked.get());
        }
        java.util.Optional<String> home = livesIn(p);
        if (home.isEmpty()) return goals;
        List<CreatureGoals.Goal> out = new ArrayList<>();
        out.add(new CreatureGoals.Goal(Notify.text("progress.loop_goals.follower_lives", home.get()).getString(), 0, 0));
        out.addAll(goals);
        out.add(new CreatureGoals.Goal(Notify.text("progress.loop_goals.follower_own").getString(), 0, 0));
        return out;
    }

    static List<CreatureGoals.Goal> stageGoals(ServerPlayer p) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(p)) return Onboarding.goals(p);
        if (dev.primordia.core.stage.Stage.VOYAGE.equals(dev.primordia.neoforge.stage.Stages.current(p))
                || dev.primordia.neoforge.stage.Stages.readyToEnter(p)
                && dev.primordia.core.stage.Stage.CIVILIZATION.equals(dev.primordia.neoforge.stage.Stages.current(p))) {
            var goals = new java.util.ArrayList<>(dev.primordia.neoforge.voyage.Voyage.goals(p));
            dev.primordia.neoforge.voyage.PostHints.goal(p).ifPresent(g -> goals.add(0, g));
            return goals;
        }
        if (dev.primordia.core.stage.Stage.CIVILIZATION.equals(dev.primordia.neoforge.stage.Stages.current(p)) && !ownTribeFirst(p)) {
            var town = dev.primordia.neoforge.civ.Towns.teamTown(p);
            if (town.isPresent()) {
                List<CreatureGoals.Goal> usual = new ArrayList<>(dev.primordia.neoforge.civ.rival.CityAsks.goals(p.server, town.get().id()));
                usual.addAll(dev.primordia.neoforge.civ.Towns.goals(p.server, town.get().id()));
                List<CreatureGoals.Goal> steps = dev.primordia.neoforge.civ.CivLessons.goals(p, town.get(), usual);
                if (!steps.isEmpty()) return steps;
                return dev.primordia.neoforge.civ.Skyfall.goal(p, town.get().id()).map(List::of).orElse(steps);
            }
        }
        if (!inCreatureStage(p)) return FoundingSteps.tribeGoals(p);
        if (dev.primordia.neoforge.stage.Stages.readyToEnter(p)) return FoundingSteps.foundingGoals(p);
        return CreatureGoals.goals(snapshot(p));
    }

    /**
     * Parts found since the player last evolved at the Nest, not on their body, that their DNA could pay for now.
     * Parts already seen in the editor at a save don't count, so the hint clears once you evolve.
     */
    static int affordableParts(ServerPlayer p, EvolutionData d) {
        Set<String> worn = new HashSet<>(d.goals().seenParts());
        p.getData(Primordia.FORM).genome().ifPresent(g -> g.parts().forEach(pl -> worn.add(pl.partId())));
        int n = 0;
        for (String id : d.unlockedParts()) {
            if (worn.contains(id)) continue;
            var def = PartDataLoader.INSTANCE.get(id);
            if (def.isPresent() && def.get().cost() > 0 && def.get().cost() <= d.dna()) n++;
        }
        return n;
    }

    // ---- ticks (every 2 seconds, from Goals.tick) ------------------------------------------------------------

    static void tick(ServerPlayer p) {
        if (!inCreatureStage(p)) return;
        int ready = affordableParts(p, Evolution.get(p));
        if (ready == 0) nudged.get().remove(p.getUUID());
        else if (nudged.get().add(p.getUUID())) {
            Notify.event(p, "creature", "progress.loop_goals.have_dna_for_visit", ready, (ready == 1 ? " new part" : " new parts"));
            p.playNotifySound(PrimordiaSounds.INSTINCT_CHIME.get(), SoundSource.PLAYERS, 1.0f, 1.2f);
        }
        allyGift(p);
    }

    /** An Allied species near you leaves a small gift once a day. */
    static void allyGift(ServerPlayer p) {
        long day = dev.primordia.neoforge.clock.WorldClock.day(p.server);
        if (lastGift.get().getOrDefault(p.getUUID(), -1L) == day) return;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class,
                p.getBoundingBox().inflate(CreatureGoals.GIFT_RANGE), c -> c.isAlive() && !c.isTame() && c.aboard() == null && bond(p, c) == Bond.ALLIED)) {
            lastGift.get().put(p.getUUID(), day);
            Progression.giveDna(p, CreatureGoals.GIFT_DNA, "gift from the " + c.getName().getString());
            p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                    c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 6, 0.3, 0.2, 0.3, 0);
            return;
        }
    }

    // ---- milestones -----------------------------------------------------------------------------------------

    /** This player's bond with the creature's species. */
    public static Bond bond(Player p, CreatureEntity c) {
        if (!(p instanceof ServerPlayer sp)) return Bond.NONE;
        return bond(sp, Social.species(c));
    }

    /** The player's settled bond with a species, by species id. */
    public static Bond bond(ServerPlayer p, String species) {
        if (species == null || species.isEmpty()) return Bond.NONE;
        SpeciesRecord r = Journals.get(p).species().get(species);
        return r == null ? Bond.NONE : r.parsedBond();
    }

    /** After a befriend or a hunt has been journaled: settle a milestone if one was just reached. */
    public static void checkMilestone(ServerPlayer p, CreatureEntity c) {
        if (!inCreatureStage(p)) return;
        String species = Social.species(c);
        if (species.isEmpty()) return;
        SpeciesRecord r = Journals.get(p).species().get(species);
        if (r == null) return;
        Bond before = r.parsedBond(), after = CreatureGoals.bond(before, r.befriended(), r.hunted());
        if (after == before) return;
        Journals.update(p, j -> j.withBond(species, after, dev.primordia.neoforge.clock.WorldClock.day(p.server)));
        String name = r.name().isEmpty() ? c.speciesName() : r.name();
        dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("progress.loop_goals.are_now", name, after.displayName).withStyle(ChatFormatting.GOLD)
                .append(Component.literal(after == Bond.ALLIED ? "They won't attack you and may bring gifts."
                        : "They fear you and flee.").withStyle(ChatFormatting.GRAY)));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 0.8f, 1.0f);
        if (after == Bond.ALLIED) {
            int now = dev.primordia.neoforge.faction.Relations.standing(p, species);
            if (now < 70) dev.primordia.neoforge.faction.Relations.changeStanding(p, species, 70 - now);
        }
        Progression.giveDna(p, CreatureGoals.BOND_DNA, after.displayName.toLowerCase() + " the " + name);
        StudyLadders.reach(p, species, name, dev.primordia.core.progress.StudyLadder.Rung.BOND);
        giveSpeciesPart(p, c);
        Progression.learnPattern(p, c.genome());
        int bonded = bondedCount(p);
        String perk = dev.primordia.core.progress.Instincts.collectionPerk(bonded);
        if (!perk.isEmpty()) Notify.event(p, "creature", "progress.loop_goals.species_bonded_gain", bonded, perk);
    }

    /** Species this player has Allied or Dominated. */
    public static int bondedCount(ServerPlayer p) {
        int n = 0;
        for (SpeciesRecord r : Journals.get(p).species().values()) if (r.parsedBond() != Bond.NONE) n++;
        return n;
    }

    /** One of the species' parts the player doesn't have yet, as a Genetic Sample. */
    static boolean giveSpeciesPart(ServerPlayer p, CreatureEntity c) {
        if (c.genome().isEmpty()) return false;
        Set<String> have = Evolution.get(p).unlockedParts();
        List<String> missing = new ArrayList<>();
        c.genome().get().parts().forEach(pl -> {
            if (Progression.bodiesTeach(pl.partId()) && !have.contains(pl.partId()) && !missing.contains(pl.partId())) missing.add(pl.partId());
        });
        if (missing.isEmpty()) return false;
        Samples.give(p, missing.get(p.getRandom().nextInt(missing.size())), null);
        return true;
    }

    /** Cleared between game tests. */
    public static void reset() {
        nudged.get().clear();
        lastGift.get().clear();
    }
}
