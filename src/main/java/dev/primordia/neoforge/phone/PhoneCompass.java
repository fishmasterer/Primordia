package dev.primordia.neoforge.phone;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Bearings.Mark;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.progress.GoalScent;
import dev.primordia.neoforge.progress.LoopGoals;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.PlanetCompass.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What the compass strip shows off the planets to somebody who plays on a phone (docs/phone.md, "The compass"): where their
 * next goal lies, and the way home to their town, camp and Nest. Others keep to the Goal Scent's rough directions.
 */
public final class PhoneCompass {
    private PhoneCompass() {}

    /** Homes nearer to each other than this are one mark: a Totem stands on or beside the Nest, a Hall in the camp. */
    private static final int SAME_PLACE = 32;

    private static final ServerScoped<Set<UUID>> phones = ServerScoped.perPlayer(HashSet::new); // memory-only: the game says it again on joining

    public static void here(ServerPlayer p, boolean on) {
        if (on) phones.get().add(p.getUUID());
        else phones.get().remove(p.getUUID());
    }

    public static boolean on(ServerPlayer p) {
        return phones.get().contains(p.getUUID());
    }

    public static List<Entry> marks(ServerPlayer p) {
        List<Entry> out = new ArrayList<>();
        String dim = p.level().dimension().location().toString();
        Towns.teamTown(p).filter(t -> t.hall().dim().equals(dim)).ifPresent(t -> home(out, Mark.HOME, t.name(), t.hall().x(), t.hall().z()));
        Tribes.teamTribe(p).filter(t -> t.totem().dim().equals(dim)).ifPresent(t -> home(out, Mark.HOME, t.name(), t.totem().x(), t.totem().z()));
        nest(p).ifPresent(at -> home(out, Mark.NEST, "", at.getX(), at.getZ()));
        goal(p, dim).ifPresent(g -> {
            out.removeIf(e -> e.x() == g.x() && e.z() == g.z());
            out.add(g);
        });
        return out;
    }

    private static void home(List<Entry> out, Mark mark, String name, int x, int z) {
        if (out.stream().noneMatch(e -> Math.hypot(e.x() - x, e.z() - z) < SAME_PLACE)) out.add(at(mark, name, x, z));
    }

    /** Heights would only make the strip be sent again as a creature or the player climbs. */
    private static Entry at(Mark mark, String name, int x, int z) {
        return new Entry(mark.ordinal(), name, x, 0, z);
    }

    /** The home Nest if it stands in this world, without loading the ground it is on. */
    private static Optional<BlockPos> nest(ServerPlayer p) {
        List<GlobalPos> home = p.getData(Primordia.HOME);
        return home.isEmpty() || home.getFirst().dimension() != p.level().dimension() || !NestLedger.has(p.server, home.getFirst()) ? Optional.empty()
                : Optional.of(home.getFirst().pos());
    }

    /** Where the player's next goal lies, if it has a place in this world that they know of. */
    private static Optional<Entry> goal(ServerPlayer p, String dim) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) return Optional.empty();
        var tracked = GoalScent.trackedTarget(p);
        if (tracked != null) return Optional.of(scent(tracked));
        if (LoopGoals.inCreatureStage(p)) {
            for (var g : LoopGoals.goals(p)) {
                if (g.where() == dev.primordia.core.progress.CreatureGoals.Where.NEST) {
                    var nest = nest(p);
                    if (nest.isPresent()) return nest.map(n -> at(Mark.GOAL, "your Nest", n.getX(), n.getZ()));
                    continue;
                }
                var t = GoalScent.targetFor(p, g);
                if (t != null) return Optional.of(scent(t));
            }
            return Optional.empty();
        }
        if (Stage.VOYAGE.equals(Stages.current(p))) return Optional.empty(); // what is next lies on other worlds
        var town = Towns.teamTown(p);
        // Somebody in a teammate's town who leads a tribe that is no town yet has that tribe's goals (LoopGoals).
        if (town.isPresent() && (Towns.ledBy(p).isPresent() || !Tribes.leadsTribe(p))) {
            var data = RivalCityData.get(p.server);
            UUID id = town.get().id();
            return data.atlas(id).stream().flatMap(c -> data.get(c).stream())
                    .filter(c -> c.dim().equals(dim) && data.existing(c.id(), id).filter(s -> s.met() && !s.holds()).isPresent() && !RivalCities.heldByAnother(p.server, c.id(), id))
                    .min(java.util.Comparator.comparingDouble(c -> Math.hypot(c.x() - town.get().hall().x(), c.z() - town.get().hall().z()))) // from the Hall, so that it doesn't change on the way
                    .map(c -> at(Mark.GOAL, c.name(), c.x(), c.z()));
        }
        return Tribes.teamTribe(p).flatMap(t -> Rivals.nextRival(p.server, t)).filter(r -> r.camp().dim().equals(dim) && !Rivals.landless(r))
                .map(r -> at(Mark.GOAL, r.name(), r.camp().x(), r.camp().z()));
    }

    private static Entry scent(GoalScent.Target t) {
        return at(Mark.GOAL, t.what(), t.pos().getX(), t.pos().getZ());
    }
}
