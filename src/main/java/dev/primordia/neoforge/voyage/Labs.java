package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.progress.StudyLadder;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Lab ({@link RoomKind#LAB}): surveys a player makes while it is their ship pay {@link SurveyRules#LAB_MORE} more DNA
 * (paid with the first, so never twice), and its study bench reads the creatures aboard. Using the bench tells where each
 * came from and how the survey of that world stands, and starts a study of the first one not studied yet: stay at the
 * bench {@link #STUDY_SECONDS} seconds and its species' Journal page opens the field notes a first befriending opens.
 * A study pays no DNA, and it never surveys: the lens is still used on the world itself.
 */
public final class Labs {
    private Labs() {}

    /** How long a study takes, at the bench, and how near it to stay. */
    public static final int STUDY_SECONDS = 30;
    public static final double NEAR = 3;

    /** A study under way. */
    record Study(int plot, String species, String name, String from, long began) {}

    private static final ServerScoped<Map<UUID, Study>> studies = ServerScoped.perPlayer(HashMap::new); // memory-only: a restart only means starting again
    /** When each study was last kept up at the bench: a gap means its student went away, and it starts again. */
    private static final ServerScoped<Map<UUID, Long>> kept = ServerScoped.perPlayer(HashMap::new); // memory-only

    /** Whether the ship a player came in has a working Lab: the one they ride or stand in, else their own close by. */
    static boolean helps(ServerPlayer p) {
        return Cargo.shipOf(p).map(s -> s.stats().has(RoomKind.LAB)).orElse(false);
    }

    /** A creature aboard, read: its species if it is a wild one of its world's, else empty. */
    private record Read(Specimens.Specimen specimen, Optional<String> species, List<String> ids) {}

    private static Read read(ServerPlayer p, Specimens.Specimen s) {
        var planet = Planets.get(s.from());
        if (planet.isEmpty()) return new Read(s, Optional.empty(), List.of());
        Optional<String> species = EntityType.create(s.entity(), p.serverLevel()).filter(e -> e instanceof CreatureEntity).map(e -> (CreatureEntity) e)
                .filter(c -> !c.isTame()).flatMap(CreatureEntity::genome).map(g -> g.id().toString());
        List<String> ids = PlanetLife.speciesIds(p.serverLevel(), planet.get());
        return new Read(s, species.filter(ids::contains), ids);
    }

    private static boolean studied(ServerPlayer p, String species) {
        var r = Journals.get(p).species().get(species);
        return r != null && StudyLadder.aboard(r.study());
    }

    /** The study bench: a line for each creature aboard, and a study of the first not studied yet. */
    static void study(ServerPlayer p, ShipEntity ship) {
        Study running = studies.get().get(p.getUUID());
        if (running != null && away(p)) {
            studies.get().remove(p.getUUID());
            running = null;
        }
        if (running != null) {
            long left = STUDY_SECONDS - (p.serverLevel().getGameTime() - running.began()) / 20;
            Notify.bar(p, Notify.Tone.NOTE, "voyage.lab.studying", running.name(), Math.max(1, left));
            return;
        }
        List<Specimens.Specimen> aboard = Specimens.aboard(ship);
        if (aboard.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.lab.none", Math.round(SurveyRules.LAB_MORE * 100));
            return;
        }
        Read next = null;
        for (Specimens.Specimen s : aboard) {
            Read r = read(p, s);
            String world = Planets.get(s.from()).map(dev.primordia.core.voyage.Planet::name).orElse("?");
            if (r.ids().isEmpty()) Notify.chat(p, Notify.Tone.NOTE, "voyage.lab.no_world", s.name());
            else if (r.species().isEmpty()) Notify.chat(p, Notify.Tone.NOTE, "voyage.lab.tame", s.name());
            else {
                Set<String> firsts = PlanetLife.firsts(p, s.from());
                int n = SurveyRules.surveyed(firsts, r.ids());
                if (n >= r.ids().size()) Notify.chat(p, Notify.Tone.NOTE, "voyage.lab.done", s.name(), world);
                else Notify.chat(p, Notify.Tone.NOTE, "voyage.lab.specimen", s.name(), world, n, r.ids().size());
                if (next == null && !studied(p, r.species().get())) next = r;
            }
        }
        if (next == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.lab.all_studied");
            return;
        }
        studies.get().put(p.getUUID(), new Study(Interiors.plotOf(p), next.species().get(), next.specimen().name(), next.specimen().from(), p.serverLevel().getGameTime()));
        kept.get().put(p.getUUID(), p.serverLevel().getGameTime());
        Notify.bar(p, Notify.Tone.NEWS, "voyage.lab.begin", next.specimen().name(), STUDY_SECONDS);
    }

    /** Once a second for each player inside a ship: a study goes on while they stay at the bench, and ends when it is done. */
    static void second(ServerPlayer p, int plot, boolean lab) {
        Study s = studies.get().get(p.getUUID());
        if (s == null) return;
        if (s.plot() != plot || !lab || away(p) || !Interiors.near(p, plot, Rooms.Piece.STUDY_BENCH, NEAR)) {
            studies.get().remove(p.getUUID());
            Notify.bar(p, Notify.Tone.NOTE, "voyage.lab.stopped", s.name());
            return;
        }
        kept.get().put(p.getUUID(), p.serverLevel().getGameTime());
        if (p.serverLevel().getGameTime() - s.began() < STUDY_SECONDS * 20L) return;
        studies.get().remove(p.getUUID());
        if (!stillAboard(p, s)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.lab.stopped", s.name());
            return;
        }
        finish(p, s);
    }

    /** Whether a creature of the study's species is still aboard the ship: one that left takes the study with it. */
    private static boolean stillAboard(ServerPlayer p, Study s) {
        return Cargo.shipOf(p).map(ship -> Specimens.aboard(ship).stream().anyMatch(sp -> read(p, sp).species().filter(s.species()::equals).isPresent())).orElse(false);
    }

    /** Whether the study's student has been away from the bench for more than a moment since it was last kept up. */
    private static boolean away(ServerPlayer p) {
        Long last = kept.get().get(p.getUUID());
        return last == null || p.serverLevel().getGameTime() - last > 50;
    }

    private static void finish(ServerPlayer p, Study s) {
        if (Journals.get(p).species().get(s.species()) == null) Journals.met(p, s.species(), s.name());
        Journals.update(p, j -> j.studyAboard(s.species()));
        Notify.news(p, Notify.Tone.NEWS, "voyage.lab.studied", s.name());
        NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.SPECIES_STUDIED, s.from() + "|" + s.species()));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static boolean forTestsHelps(ServerPlayer p) {
        return helps(p);
    }

    public static boolean forTestsStudying(ServerPlayer p) {
        return studies.get().containsKey(p.getUUID());
    }

    /** Finishes a study under way now, as if its time had passed at the bench. */
    public static void forTestsFinish(ServerPlayer p) {
        Study s = studies.get().remove(p.getUUID());
        if (s != null) finish(p, s);
    }

    /** Starts a study of a species as the bench would, without a creature aboard. */
    public static void forTestsBegin(ServerPlayer p, String species, String name, String from) {
        studies.get().put(p.getUUID(), new Study(Interiors.plotOf(p), species, name, from, p.serverLevel().getGameTime()));
        kept.get().put(p.getUUID(), p.serverLevel().getGameTime());
    }

    public static void forTestsSecond(ServerPlayer p, int plot, boolean lab) {
        second(p, plot, lab);
    }

    public static void forTestsForget(ServerPlayer p) {
        studies.get().remove(p.getUUID());
    }
}
