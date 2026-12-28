package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.StudyLadder;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.ship.AddOn;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Globes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The Lab ({@link RoomKind#LAB}): surveys a player makes while it is their ship pay {@link SurveyRules#LAB_MORE} more DNA
 * (paid with the first, so never twice), and its study bench reads the creatures aboard. Its screen shows each with the world
 * it came from and how the survey of that world stands, and starts a study of the one picked: stay at the bench
 * {@link #STUDY_SECONDS} seconds and its species' Journal page opens the field notes a first befriending opens.
 * A study pays no DNA, and it never surveys: the lens is still used on the world itself.
 */
public final class Labs {
    private Labs() {}

    /** How long a study takes, at the bench, and with a Study Lens aboard, and how near it to stay. */
    public static final int STUDY_SECONDS = 30, LENS_SECONDS = 10;
    /** How often a Recorder with nothing to do looks for a creature to study, in seconds. */
    private static final int LOOKS = 5;
    public static final double NEAR = 3;

    /** A study under way. */
    record Study(int plot, String species, String name, String from, long began, int seconds) {}

    private static final ServerScoped<Map<UUID, Study>> studies = ServerScoped.perPlayer(HashMap::new); // memory-only: a restart only means starting again
    /** When each study was last kept up at the bench: a gap means its student went away, and it starts again. */
    private static final ServerScoped<Map<UUID, Long>> kept = ServerScoped.perPlayer(HashMap::new); // memory-only

    /** Whether the ship a player came in has a working Lab: the one they ride or stand in, else their own close by. */
    static boolean helps(ServerPlayer p) {
        return Cargo.shipOf(p).map(s -> s.stats().has(RoomKind.LAB)).orElse(false);
    }

    /** What the Lab aboard adds to a survey's pay. */
    static int more(ServerPlayer p, int dna) {
        return Cargo.shipOf(p).filter(s -> s.stats().has(RoomKind.LAB)).map(s -> SurveyRules.labMore(dna, AddOns.has(s, AddOn.SAMPLE_FRIDGE))).orElse(0);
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

    /** The most species, and species of one world, the bench shows. */
    private static final int SHOWN = 24, LIFE = 8;

    /** The study bench: opens its screen, or says how to fill the pens. */
    static void open(ServerPlayer p, ShipEntity ship) {
        if (Specimens.aboard(ship).stream().anyMatch(s -> genome(p, s).isPresent())) tell(p, ship, true);
        else Notify.bar(p, Notify.Tone.NOTE, "voyage.lab.none", Math.round((AddOns.has(ship, AddOn.SAMPLE_FRIDGE) ? SurveyRules.FRIDGE_MORE : SurveyRules.LAB_MORE) * 100));
    }

    private static Optional<Genome> genome(ServerPlayer p, Specimens.Specimen s) {
        return EntityType.create(s.entity(), p.serverLevel()).filter(e -> e instanceof CreatureEntity).flatMap(e -> ((CreatureEntity) e).genome());
    }

    /**
     * What the bench shows: one of each wild species aboard and everybody's own creatures, new ones first, and the worlds they are of
     * with all that lives there.
     */
    static CompoundTag tell(ServerPlayer p, ShipEntity ship, boolean opens) {
        CompoundTag t = new CompoundTag();
        List<CompoundTag> rows = new ArrayList<>();
        Map<String, CompoundTag> worlds = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (Specimens.Specimen s : Specimens.aboard(ship)) {
            Genome g = genome(p, s).orElse(null);
            if (g == null) continue;
            Read r = read(p, s);
            if (r.species().isPresent() && !seen.add(r.species().get())) continue;
            CompoundTag row = Ledgers.body(g, true);
            row.putString("Name", s.name());
            row.putString("Species", r.species().orElse(""));
            row.putBoolean("Studied", r.species().filter(id -> studied(p, id)).isPresent());
            if (!r.ids().isEmpty()) row.putString("World", s.from());
            rows.add(row);
        }
        rows.sort(Comparator.comparingInt(r -> r.getString("Species").isEmpty() ? 2 : r.getBoolean("Studied") ? 1 : 0));
        ListTag aboard = new ListTag();
        rows.stream().limit(SHOWN).forEach(aboard::add);
        for (Tag x : aboard) {
            String world = ((CompoundTag) x).getString("World");
            if (!world.isEmpty() && !worlds.containsKey(world)) worlds.put(world, world(p, world, seen));
        }
        ListTag all = new ListTag();
        all.addAll(worlds.values());
        t.put("Aboard", aboard);
        t.put("Worlds", all);
        Study now = running(p);
        if (now != null) {
            t.putString("Studying", now.species());
            t.putLong("Left", now.seconds() * 20L - (p.serverLevel().getGameTime() - now.began()));
        }
        t.putInt("Seconds", seconds(ship));
        t.putBoolean("Recorder", AddOns.has(ship, AddOn.RECORDER));
        if (opens) Interiors.table(p, Rooms.Piece.STUDY_BENCH).ifPresent(at -> t.put("Table", at));
        t.putBoolean("Open", opens);
        Net.send(p, new VoyagePayloads.Study(t));
        return t;
    }

    /** A world as the bench shows it: how it looks, and its species, one not surveyed and not aboard only as a shadow. */
    private static CompoundTag world(ServerPlayer p, String id, Set<String> aboard) {
        CompoundTag t = new CompoundTag();
        t.putString("Id", id);
        Planet planet = Planets.get(id).orElseThrow();
        t.putString("Name", planet.name());
        t.put("Face", Globes.face(p.server, id, p));
        Set<String> firsts = PlanetLife.firsts(p, id);
        List<Genome> life = PlanetLife.species(p.serverLevel(), planet);
        t.putInt("Found", SurveyRules.surveyed(firsts, life.stream().map(g -> g.id().toString()).toList()));
        t.putInt("Of", life.size());
        ListTag all = new ListTag();
        life.stream().limit(LIFE).forEach(g -> all.add(Ledgers.body(g, aboard.contains(g.id().toString()) || firsts.contains(SurveyRules.SPECIES + g.id()))));
        t.put("Life", all);
        return t;
    }

    private static Study running(ServerPlayer p) {
        Study s = studies.get().get(p.getUUID());
        if (s != null && away(p)) studies.get().remove(p.getUUID());
        return s != null && away(p) ? null : s;
    }

    /** Starts the study of a species aboard, in place of another under way. The screen hears how things stand either way. */
    static void begin(ServerPlayer p, String species) {
        int plot = Interiors.plotOf(p);
        ShipEntity ship = plot == 0 ? null : Interiors.body(p.server, plot).orElse(null);
        if (ship == null || !p.isAlive() || p.isSpectator() || !ship.stats().has(RoomKind.LAB) || !Interiors.near(p, plot, Rooms.Piece.STUDY_BENCH, NEAR)) return;
        Study now = running(p);
        if ((now == null || !now.species().equals(species)) && !studied(p, species)) start(p, plot, ship, species::equals);
        tell(p, ship, false);
    }

    private static int seconds(ShipEntity ship) {
        return AddOns.has(ship, AddOn.STUDY_LENS) ? LENS_SECONDS : STUDY_SECONDS;
    }

    /** Starts the study of the first creature aboard whose species is one of these. Whether there was one. */
    private static boolean start(ServerPlayer p, int plot, ShipEntity ship, Predicate<String> which) {
        for (Specimens.Specimen s : Specimens.aboard(ship)) {
            String species = read(p, s).species().filter(which).orElse(null);
            if (species == null) continue;
            studies.get().put(p.getUUID(), new Study(plot, species, s.name(), s.from(), p.serverLevel().getGameTime(), seconds(ship)));
            kept.get().put(p.getUUID(), p.serverLevel().getGameTime());
            return true;
        }
        return false;
    }

    /** Whether a Recorder studies for whoever is in this ship's rooms. */
    private static boolean records(ServerPlayer p, int plot, boolean lab) {
        return lab && Interiors.body(p.server, plot).filter(s -> AddOns.has(s, AddOn.RECORDER)).isPresent();
    }

    /** Once a second for each player inside a ship: a study goes on while they stay at the bench, and ends when it is done. A Recorder needs nobody there, and goes on to the next. */
    static void second(ServerPlayer p, int plot, boolean lab) {
        second(p, plot, lab, p.serverLevel().getGameTime() / 20 % LOOKS == 0);
    }

    private static void second(ServerPlayer p, int plot, boolean lab, boolean look) {
        Study s = studies.get().get(p.getUUID());
        boolean records = records(p, plot, lab);
        if (s == null) {
            if (records && look) Interiors.body(p.server, plot).filter(ship -> start(p, plot, ship, id -> !studied(p, id))).ifPresent(ship -> tell(p, ship, false));
            return;
        }
        if (s.plot() != plot || !lab || away(p) || !records && !Interiors.near(p, plot, Rooms.Piece.STUDY_BENCH, NEAR)) {
            stop(p, s);
            return;
        }
        kept.get().put(p.getUUID(), p.serverLevel().getGameTime());
        if (p.serverLevel().getGameTime() - s.began() < s.seconds() * 20L) return;
        if (!stillAboard(p, s)) {
            stop(p, s);
            return;
        }
        studies.get().remove(p.getUUID());
        finish(p, s);
        Interiors.body(p.server, plot).ifPresent(ship -> tell(p, ship, false));
    }

    private static void stop(ServerPlayer p, Study s) {
        studies.get().remove(p.getUUID());
        Notify.bar(p, Notify.Tone.NOTE, "voyage.lab.stopped", s.name());
        Interiors.body(p.server, s.plot()).ifPresent(ship -> tell(p, ship, false));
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

    public static CompoundTag forTestsTell(ServerPlayer p, ShipEntity ship) {
        return tell(p, ship, false);
    }

    public static void forTestsAsk(ServerPlayer p, String species) {
        begin(p, species);
    }

    /** Finishes a study under way now, as if its time had passed at the bench. */
    public static void forTestsFinish(ServerPlayer p) {
        Study s = studies.get().remove(p.getUUID());
        if (s != null) finish(p, s);
    }

    /** Starts a study of a species as the bench would, without a creature aboard. */
    public static void forTestsBegin(ServerPlayer p, String species, String name, String from) {
        studies.get().put(p.getUUID(), new Study(Interiors.plotOf(p), species, name, from, p.serverLevel().getGameTime(), STUDY_SECONDS));
        kept.get().put(p.getUUID(), p.serverLevel().getGameTime());
    }

    public static void forTestsSecond(ServerPlayer p, int plot, boolean lab) {
        second(p, plot, lab, true);
    }

    public static void forTestsForget(ServerPlayer p) {
        studies.get().remove(p.getUUID());
    }
}
